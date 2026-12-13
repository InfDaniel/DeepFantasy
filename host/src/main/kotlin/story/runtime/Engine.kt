package story.runtime

import kotlinx.serialization.json.*
import story.agent.*
import story.contracts.*
import story.domain.*
import java.io.Closeable
import java.io.File
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

interface Secrets {
    fun get(name: String): String?
    fun put(name: String, value: String)
}
class Engine(dir: File, val secrets: Secrets, val model: Model = StoryModel(secrets::get),
    val now: ()->Long = System::currentTimeMillis, val random: (Int)->Int = SecureRandom()::nextInt) : Closeable {
    val db = Database(File(dir.apply { mkdirs() },"host.sqlite"),"host_v1.sql")
    val seen = ConcurrentHashMap<String,Long>()
    val operator: String
    init {
        db.tx {
            db.run("CREATE TABLE IF NOT EXISTS active_profile(room_id TEXT PRIMARY KEY REFERENCES room(id),profile_id TEXT NOT NULL REFERENCES model_profile(id)) STRICT")
            db.run("CREATE TABLE IF NOT EXISTS window_ticket(point_id TEXT PRIMARY KEY REFERENCES action_point(id),ticket TEXT NOT NULL) STRICT")
            db.run("CREATE TABLE IF NOT EXISTS model_attempt_result(job_id TEXT PRIMARY KEY REFERENCES model_job(id),result TEXT NOT NULL CHECK(json_valid(result))) STRICT")
            initMemory()
            db.run("UPDATE model_usage_call SET state='UNKNOWN' WHERE state='PENDING'")
            db.run("UPDATE model_job SET state='RETRY', lease_until=NULL WHERE state='LEASED'")
            // Older builds could block a solo turn on an unnecessary provider call.
            db.run("""UPDATE model_job SET state='QUEUED', retry_ms=NULL, error=NULL
                WHERE state='BLOCKED' AND error='MODEL_UNAVAILABLE' AND EXISTS (
                    SELECT 1 FROM room r JOIN game_round t ON t.room_id=r.id
                    WHERE r.id=model_job.room_id AND r.mode='SOLO' AND r.lifecycle='RUNNING'
                      AND (model_job.purpose='PLAN' AND t.state='LOCKED' AND model_job.subject=t.id
                        OR model_job.purpose='RESOLVE' AND t.state='RESOLVING'
                           AND (model_job.subject=t.id OR model_job.subject LIKE t.id||'/%'))
                )""")
            db.run("UPDATE room SET pause='RESTART' WHERE lifecycle IN ('RUNNING','SEALED') AND pause IS NULL")
            db.run("UPDATE ending_request SET state='CANCELLED' WHERE state='OPEN'")
        }
        operator = secrets.get("local-principal") ?: id().also { secrets.put("local-principal",it) }
        db.tx {
            db.run("INSERT OR IGNORE INTO principal VALUES(?,?,?)",operator,"Host",now())
            db.run("INSERT OR IGNORE INTO model_profile VALUES('fixture','FIXTURE','READY',0,'FIXTURE','','Story fixture',NULL,?,1,1)",obj("strictJson" to true,"contextTokens" to 8192,"maxOutputTokens" to 1400,"probeMs" to 0))
            if (db.one("SELECT id FROM model_profile WHERE active=1")==null) db.run("UPDATE model_profile SET active=1 WHERE id='fixture'")
        }
    }
    override fun close() = db.close()
    fun token(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })
    fun credential(p: String): JsonObject {
        val t=token(); val d=id()
        db.run("INSERT INTO device_auth VALUES(?,?,?,?,?,NULL)",d,p,hash(t),now(),now()+365L*86400000)
        return obj("principal" to p,"device" to d,"credential" to t)
    }
    fun authenticate(t: String) = db.one("SELECT principal_id FROM device_auth WHERE token_hash=? AND revoked_ms IS NULL AND expires_ms>?",hash(t),now())?.s("principal_id") ?: throw Rejected("AUTH_REQUIRED")
    fun requireRoom(r: String,p: String): Row = db.one("SELECT r.* FROM room r JOIN member m ON m.room_id=r.id WHERE r.id=? AND m.principal_id=?",r,p) ?: throw Rejected("ACCESS_DENIED")
    fun owner(r: Row,p: String) = checkGame(r["owner_id"]==p,"ACCESS_DENIED")
    fun requireModel(profile: Row = activeProfile()) { checkGame(profile.s("adapter") != "FIXTURE" || model !is StoryModel, "MODEL_REQUIRED") }
    fun activeProfile() = db.one("SELECT * FROM model_profile WHERE active=1")!!
    fun roomProfile(r: String) = db.one("SELECT p.* FROM model_profile p JOIN active_profile a ON a.profile_id=p.id WHERE a.room_id=?",r)!!
    fun language(r: String) = db.one("SELECT story_language FROM room WHERE id=?",r)!!.s("story_language")
    fun actors(r: String) = db.rows("SELECT a.*,m.principal_id,s.number,s.state AS seat_state FROM actor a JOIN seat s ON a.seat_id=s.id JOIN member m ON m.id=s.member_id WHERE a.room_id=? AND s.state IN ('ACTIVE','BOUND') ORDER BY s.number",r)
    fun live(r: String) = actors(r).map { it.s("principal_id") }.filter { (seen[r+"/"+it] ?: Long.MIN_VALUE) >= now()-20000 }.sorted()
    fun touch(r: String,p: String) {
        val row=requireRoom(r,p)
        val active = db.one("SELECT s.id FROM seat s JOIN member m ON m.id=s.member_id WHERE s.room_id=? AND m.principal_id=? AND s.state!='RETIRED'",r,p)!=null
        if (!active) return
        val k=r+"/"+p
        if ((seen.put(k,now()) ?: Long.MIN_VALUE)<now()-20000) cancelVote(r)
        if (row["pause"] in setOf("EMPTY","RESTART")) {
            db.run("UPDATE room SET pause=NULL WHERE id=?",r)
            db.run("UPDATE action_point SET checkpoint_ms=? WHERE round_id IN (SELECT id FROM game_round WHERE room_id=? AND state='COLLECTING')",now(),r)
        }
    }
    fun cancelVote(r: String) = db.run("UPDATE ending_request SET state='CANCELLED' WHERE room_id=? AND state='OPEN'",r)
    fun publishWorld(p: String,spec: JsonObject,world: String = id(),kind: String="MANUAL"): String {
        Contract.validate("WorldSpec",spec)
        val source=id()
        db.run("INSERT INTO source_asset VALUES(?,?,?,NULL,'AUTHOR',?)",source,p,kind,now())
        db.run("INSERT INTO world_version VALUES(?,?,1,?,?,?,?,?,?,?)",world,world,p,source,hash(canonical(spec)),spec.str("contentLanguage"),spec,spec["preview"],now())
        db.run("INSERT INTO world_shelf VALUES(?,?,0)",p,world)
        return world
    }
    fun scope(profile: Row) = obj("mode" to if(profile.n("local_only")==1L) "LOCAL" else "REMOTE","label" to (profile.s("endpoint").ifBlank { "Offline fixture" } + " " + profile.s("model")),"scopeVersion" to 1,
        "categories" to listOf("ACTION","CHARACTER","STORY_HISTORY","WORLD_MATERIAL","DIRECTOR_FACTS"))
    fun create(p: String,b: JsonObject,world: String,auto: Boolean=false,profile: Row=activeProfile()): String {
        val w=db.one("SELECT * FROM world_version WHERE id=? AND (owner_id=? OR id IN ('dock-en','dock-zh-CN'))",world,p) ?: throw Rejected("ACCESS_DENIED")
        checkGame(w.s("content_language")==b.str("storyLanguage"))
        val cap=b.num("capacity"); val min=b.num("minStart"); val mode=b.str("mode")
        checkGame(cap in 1..4 && (mode=="SOLO" && cap==1L && min==1L || mode=="MULTI" && min in 2..cap))
        val r=id(); val style=b.opt("style") ?: "COOP"
        db.run("INSERT INTO room(id,owner_id,world_id,script_id,mode,style,setup_mode,story_language,capacity,min_start,policy,next_limit_ms,inference_scope,lifecycle,phase,epoch,revision,head_seq,visible_seq,story_tick,rule_version) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,'LOBBY','LOBBY',1,1,0,0,0,'1')",
            r,p,world,b.opt("script"),mode,style,if(auto)"RANDOM_AUTO" else "STANDARD",b.str("storyLanguage"),cap,min,b["policy"],b.opt("limitMs"),scope(profile))
        db.run("INSERT INTO active_profile VALUES(?,?)",r,profile.s("id"))
        for(i in 0 until cap.toInt()) db.run("INSERT INTO seat(id,room_id,number,auto_template_key,state,ready) VALUES(?,?,?,?,'FREE',0)",id(),r,i,if(auto)"role-"+i else null)
        bindMember(r,p,false)
        return r
    }
    fun bindMember(r: String,p: String,backup: Boolean): Pair<String,String> {
        db.one("SELECT m.id,s.id AS seat FROM member m JOIN seat s ON s.member_id=m.id WHERE m.room_id=? AND m.principal_id=? AND s.state!='RETIRED'",r,p)?.let { return it.s("id") to it.s("seat") }
        val room=db.one("SELECT * FROM room WHERE id=? AND lifecycle='LOBBY'",r) ?: throw Rejected("ROUND_LOCKED")
        val seat=db.one("SELECT * FROM seat WHERE room_id=? AND state='FREE' ORDER BY number LIMIT 1",r) ?: throw Rejected("ROOM_FULL")
        val member=id()
        db.run("INSERT INTO member VALUES(?,?,?,?,?,0,NULL)",member,r,p,now(),obj("policyVersion" to 1,"acceptedMs" to now(),"allowPrivateBackup" to backup))
        db.run("UPDATE seat SET member_id=?,state='RESERVED' WHERE id=?",member,seat.s("id"))
        if(room.s("setup_mode")=="RANDOM_AUTO") {
            val spec=parse(db.one("SELECT spec FROM world_version WHERE id=?",room.s("world_id"))!!.s("spec")).jsonObject
            val role=spec.getValue("roles").jsonArray[seat.n("number").toInt()].jsonObject
            bindActor(r,seat.s("id"),role.getValue("card").jsonObject,role.str("key"))
        }
        seen[r+"/"+p]=now()
        return member to seat.s("id")
    }
    fun bindActor(r: String,seat: String,card: JsonObject,template: String?): String {
        Contract.validate("CharacterCard",card)
        checkGame(card.str("name").isNotBlank() && card.str("name").length<=80)
        checkGame(actors(r).none {
            parse(it.s("card")).jsonObject.str("name").trim().equals(card.str("name").trim(), ignoreCase = true)
        }, "CHARACTER_TAKEN")
        val actor=id()
        db.run("INSERT INTO actor(id,room_id,seat_id,template_key,card,location,controller,control_rev,life,ability,age_anchor,entered_tick) VALUES(?,?,?,?,?,'start','HUMAN',1,'ALIVE','ABLE',?,0)",actor,r,seat,template,card,obj("tick" to 0,"rule" to "world"))
        db.run("UPDATE seat SET state='BOUND',ready=1 WHERE id=?",seat)
        db.run("UPDATE room SET revision=revision+1 WHERE id=?",r)
        return actor
    }
    fun history(r: String,p: String,limit: Int=32,before: String?=null,bound: Long=Long.MAX_VALUE): List<Row> =
        db.rows("""SELECT u.*,g.prev_id,t.number FROM reader_grant g JOIN publication u ON u.id=g.pub_id JOIN game_round t ON t.id=u.round_id
        WHERE g.principal_id=? AND u.room_id=? AND u.state='PUBLISHED' AND u.to_seq<=? AND
        (? IS NULL OR u.rowid<(SELECT u2.rowid FROM publication u2 JOIN reader_grant g2 ON u2.id=g2.pub_id WHERE u2.id=? AND u2.room_id=? AND g2.principal_id=?))
        ORDER BY u.rowid DESC LIMIT ?""",p,r,bound,before,before,r,p,limit)
    fun piece(row: Row) = obj("id" to row.s("id"),"kind" to row.s("kind"),"round" to row.n("number"),"previous" to row["prev_id"],"text" to row.s("body"))
    fun publication(r: String,round: String,seq: Long,p: String,kind: String,text: String) {
        checkGame(text.isNotBlank() && text.toByteArray().size<=12000)
        val pub=id(); val prev=history(r,p,1).firstOrNull()?.s("id")
        db.run("INSERT INTO publication VALUES(?,?,?,?,?,?,?,?,?,'[]','PUBLISHED')",pub,r,round,seq,seq,kind,round+"/"+p+"/"+kind,hash(p),text)
        db.run("INSERT INTO reader_grant VALUES(?,?,?,?)",id(),pub,p,prev)
    }
    fun world(r: String) = parse(db.one("SELECT w.spec FROM world_version w JOIN room r ON r.world_id=w.id WHERE r.id=?",r)!!.s("spec")).jsonObject
    fun round(r: String) = db.one("SELECT * FROM game_round WHERE room_id=? AND state!='PUBLISHED' ORDER BY number DESC LIMIT 1",r)
    fun readyToStart(room: Row, members: List<JsonObject>) =
        members.size >= room.n("min_start") && members.all { it.flag("ready") }

    fun start(r: String,p: String,rev: Long): String {
        val room=requireRoom(r,p); owner(room,p)
        checkGame(room.s("lifecycle")=="LOBBY" && room.n("revision")==rev,"STALE")
        val cast=actors(r)
        checkGame(readyToStart(room, members(r)), "STALE")
        val opening=id(); val l=room.s("story_language")
        val spec = world(r)
        val background = spec.getValue("preview").jsonObject.str("synopsis")
        val scene = spec.getValue("anchor").jsonObject.getValue("established").jsonArray.getOrNull(1)?.jsonPrimitive?.contentOrNull
        db.run("INSERT INTO game_round(id,room_id,number,kind,state,base_seq,grace_ms,commit_seq) VALUES(?,?,0,'OPENING','PUBLISHED',0,2000,1)",opening,r)
        for(a in cast) {
            val clue=if(room.s("world_id").startsWith("dock-") && a.n("number")==0L) tr(l," 你在签收单背面见过四位数字：7314。"," You saw 7314 pencilled on the reverse of the receipt.") else ""
            val reader = a.s("principal_id")
            if (scene != null) publication(r, opening, 1, reader, "BROADCAST", background)
            publication(r,opening,1,reader,"PRIVATE",(scene ?: background)+clue)
        }
        db.run("UPDATE seat SET state='ACTIVE',entered_round=0 WHERE room_id=? AND state='BOUND'",r)
        db.run("UPDATE room SET lifecycle='RUNNING',head_seq=1,visible_seq=1,phase='COLLECTING' WHERE id=?",r)
        newRound(r,1,1)
        return opening
    }
    fun newRound(r: String,number: Long,seq: Long) {
        val room=db.one("SELECT * FROM room WHERE id=?",r)!!; val round=id(); val limit=room["next_limit_ms"]
        db.run("INSERT INTO game_round(id,room_id,number,kind,state,base_seq,limit_ms,grace_ms,model_profile_id) VALUES(?,?,?,'PLAYER','COLLECTING',?,?,2000,?)",round,r,number,seq,limit,roomProfile(r).s("id"))
        for(a in actors(r)) {
            val point=id()
            db.run("INSERT INTO action_point VALUES(?,?,?,?,?,'[]','OPEN',0,NULL,?,?,1,?,?)",point,round,a.s("id"),seq,
                tr(room.s("story_language"),"你打算怎么做？","What will you do?"),limit,if(limit==null)null else 2000,if(limit==null)"UNLIMITED" else "RUNNING",now())
            db.run("INSERT INTO window_ticket VALUES(?,?)",point,token())
        }
    }
}
