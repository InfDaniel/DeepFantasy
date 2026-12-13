package story.runtime

import kotlinx.serialization.json.*
import story.contracts.*
import story.domain.*

fun Engine.command(p: String,op: String,b: JsonObject,request: String=id(),local: Boolean=false): JsonObject {
    val contract=Contract.op(op);val scope=contract.str("scope")
    checkGame(scope in listOf("R","W"),"ACCESS_DENIED")
    Contract.validate(contract.str("input"),b)
    val digest=hash(op+canonical(b))
    return db.tx {
        if(scope=="W") db.one("SELECT * FROM command_receipt WHERE principal_key=? AND command_id=?",p,request)?.let {
            checkGame(it.s("request_hash")==digest,"STALE")
            return@tx parse(it.s("result")).jsonObject
        }
        val out=dispatch(p,op,b,local)
        Contract.validate(contract.str("output"),out)
        if(scope=="W") db.run("INSERT INTO command_receipt VALUES(?,?,?,?,?,?)",id(),p,request,digest,out,now())
        out
    }
}
private fun Engine.dispatch(p: String,op: String,b: JsonObject,local: Boolean): JsonObject {
    val r=b.opt("room").orEmpty()
    return when(op) {
        "world.library" -> {
            val shelf=b.opt("shelf") ?: "ACTIVE"
            val entries=db.rows("""SELECT w.*,coalesce(s.archived,0) AS archived FROM world_version w LEFT JOIN world_shelf s ON w.id=s.world_id AND s.principal_id=?
                WHERE w.owner_id=? AND w.id NOT IN ('dock-en','dock-zh-CN') AND (? IS NULL OR content_language=?) AND w.id>? ORDER BY w.id""",p,p,b.opt("storyLanguage"),b.opt("storyLanguage"),b.opt("after") ?: "").filter {
                (shelf=="ALL" || (shelf=="ARCHIVED")== (it.n("archived")==1L)) && parse(it.s("preview")).jsonObject.str("title").contains(b.opt("query").orEmpty(),true)
            }.take(b.num("limit").coerceIn(1,64).toInt()).map { obj("id" to it.s("id"),"preview" to parse(it.s("preview")),"contentLanguage" to it.s("content_language"),"archived" to (it.n("archived")==1L),"canEdit" to (it.s("owner_id")==p)) }
            obj("versions" to entries,"drafts" to empty,"scripts" to empty,"next" to entries.lastOrNull()?.str("id"))
        }
        "world.manage" -> {
            val w=b.str("world");checkGame(b.str("action") in listOf("ARCHIVE","RESTORE"))
            checkGame(db.one("SELECT id FROM world_version WHERE id=? AND (owner_id=? OR id IN ('dock-en','dock-zh-CN'))",w,p)!=null,"ACCESS_DENIED")
            db.run("INSERT OR REPLACE INTO world_shelf VALUES(?,?,?)",p,w,if(b.str("action")=="ARCHIVE")1 else 0);obj()
        }
        "room.create" -> obj("room" to create(p,b,b.str("world")))
        "room.randomCreate" -> {
            val launch = id()
            val language = b.str("storyLanguage")
            val seed = if (activeProfile().s("adapter") == "FIXTURE") obj("sample" to random(3))
                else worldGenerationInput(language, p)
            val j = enqueue(null, "RANDOM_SETUP", launch, p, 0, JsonObject(b + seed + obj("worldOnly" to true)), settingsLanguage = language)
            db.run("INSERT INTO random_launch VALUES(?,?,?,?,1,?,NULL,?)",launch,p,b,hash(launch),j,now());obj("launch" to launch)
        }
        "room.randomStatus" -> {
            val launches=db.rows("""SELECT l.*,j.state,j.error FROM random_launch l JOIN model_job j ON j.id=l.job_id WHERE l.principal_id=? AND (? IS NULL OR l.id=?) ORDER BY l.created_ms DESC LIMIT 32""",p,b.opt("launch"),b.opt("launch")).map {
                val state=when { it["room_id"]!=null -> "READY";it["state"]=="BLOCKED" -> "BLOCKED";it["state"]=="LEASED" -> "GENERATING";else -> "QUEUED" }
                val fields=obj("launch" to it.s("id"),"settings" to parse(it.s("settings")),"state" to state,"room" to it["room_id"])
                if(state=="BLOCKED") JsonObject(fields + obj("reason" to (it["error"] ?: "MODEL_UNAVAILABLE"))) else fields
            };obj("launches" to launches,"next" to null)
        }
        "room.randomRetry" -> {
            val launch=db.one("SELECT * FROM random_launch WHERE id=? AND principal_id=? AND room_id IS NULL",b.str("launch"),p) ?: throw Rejected("STALE")
            db.run("UPDATE model_job SET state='QUEUED',retry_ms=NULL,error=NULL WHERE id=? AND state='BLOCKED'",launch.s("job_id"));obj("launch" to launch.s("id"))
        }
        "room.list" -> {
            val rows=db.rows("""SELECT r.*,w.preview FROM room r JOIN member m ON r.id=m.room_id JOIN world_version w ON w.id=r.world_id WHERE m.principal_id=? AND r.id>? ORDER BY r.id LIMIT ?""",p,b.opt("after") ?: "",b.num("limit").coerceIn(1,64))
            obj("rooms" to rows.map { obj("id" to it.s("id"),"title" to parse(it.s("preview")).jsonObject.str("title"),"mode" to it.s("mode"),"style" to it.s("style"),"lifecycle" to it.s("lifecycle"),"storyLanguage" to it.s("story_language"),"world" to it.s("world_id"),"setupMode" to it.s("setup_mode"),"canResume" to (it.s("lifecycle")!="ARCHIVED"),"canManage" to (it["owner_id"]==p)) })
        }
        "character.prepare" -> {
            val room=requireRoom(r,p);checkGame(room.s("setup_mode")=="STANDARD" && room.s("lifecycle")=="LOBBY")
            val seat=db.one("SELECT s.id,s.number FROM seat s JOIN member m ON m.id=s.member_id WHERE s.room_id=? AND m.principal_id=? AND s.state='RESERVED'",r,p) ?: throw Rejected("ACCESS_DENIED")
            if (b.str("source") == "RANDOM") {
                val pending = db.one("SELECT id FROM role_draft WHERE room_id=? AND seat_id=? AND review='PENDING'", r, seat.s("id"))
                if (pending != null) return obj("draft" to pending.s("id"))
                val draft = id()
                val previous = db.one("SELECT count(*) AS total FROM role_draft WHERE seat_id=? AND source='RANDOM'", seat.s("id"))!!.n("total")
                val spec = world(r)
                val input = obj("title" to spec.getValue("preview").jsonObject.str("title"),
                    "opening" to spec.getValue("anchor").jsonObject.getValue("established").jsonArray.getOrNull(1),
                    "seat" to seat.n("number"), "variation" to previous, "requestId" to id(),
                    "avoidNames" to (actors(r) + db.rows("SELECT card FROM role_draft WHERE seat_id=? AND source='RANDOM' AND review='PASS' ORDER BY rowid DESC LIMIT 6", seat.s("id")))
                        .map { parse(it.s("card")).jsonObject.str("name").trim() }.distinct())
                db.run("INSERT INTO role_draft VALUES(?,?,?,'RANDOM',NULL,?,0,'PENDING',NULL,NULL)", draft,r,seat.s("id"),card("", ""))
                val job = enqueue(r,"CHARACTER_GENERATE",draft,p,0,input)
                return obj("draft" to draft, "job" to job)
            }
            checkGame(b.str("source") == "CUSTOM")
            val c=b.getValue("card").jsonObject;Contract.validate("CharacterCard",c)
            checkGame(c.str("name").isNotBlank() && c.str("name").length<=80 && c.str("background").length<=1200)
            val draft=id()
            db.run("INSERT INTO role_draft VALUES(?,?,?,'CUSTOM',NULL,?,1,'PASS',NULL,NULL)",draft,r,seat.s("id"),c);obj("draft" to draft)
        }
        "character.readDraft" -> {
            val draft = db.one("""SELECT d.* FROM role_draft d JOIN seat s ON s.id=d.seat_id
                JOIN member m ON m.id=s.member_id WHERE d.id=? AND m.principal_id=?""", b.str("draft"), p) ?: throw Rejected("ACCESS_DENIED")
            obj("card" to parse(draft.s("card")), "revision" to draft.n("revision"), "review" to draft.s("review"), "reason" to draft["reason"])
        }
        "character.confirm" -> {
            val d=db.one("SELECT d.* FROM role_draft d JOIN seat s ON s.id=d.seat_id JOIN member m ON m.id=s.member_id WHERE d.id=? AND m.principal_id=? AND s.state='RESERVED'",b.str("draft"),p) ?: throw Rejected("ACCESS_DENIED")
            checkGame(d.n("revision")==b.num("revision"),"STALE")
            checkGame(d.s("review") == "PASS" && requireRoom(d.s("room_id"),p).s("lifecycle") == "LOBBY","STALE")
            val a=bindActor(d.s("room_id"),d.s("seat_id"),parse(d.s("card")).jsonObject,null)
            obj("actor" to a,"seat" to d.s("seat_id"),"effectiveRound" to 0)
        }
        "lobby.read" -> {
            val room=requireRoom(r,p);touch(r,p)
            val members = members(r)
            val draft = db.one("""SELECT d.id FROM role_draft d JOIN seat s ON d.seat_id=s.id JOIN member m ON s.member_id=m.id
                WHERE d.room_id=? AND m.principal_id=? AND s.state='RESERVED' AND d.source='RANDOM' ORDER BY d.rowid DESC LIMIT 1""",r,p)
            obj("myDraft" to draft?.get("id"), "preview" to world(r)["preview"],"members" to members,"capacity" to room.n("capacity"),"canStart" to (p==room["owner_id"] && readyToStart(room,members)),"storyLanguage" to room.s("story_language"),"setupMode" to room.s("setup_mode"),"revision" to room.n("revision"))
        }
        "room.start" -> obj("round" to start(r,p,b.num("revision")))
        "room.sync" -> {touch(r,p);clock(r);val view=view(r,p);obj("snapshot" to view,"events" to empty,"cursor" to view.num("cursor"))}
        "story.page" -> {
            requireRoom(r,p)
            val rows=history(r,p,b.num("limit").coerceIn(1,64).toInt(),b.opt("before"))
            val pieces=mutableListOf<JsonObject>();var size=256
            for(row in rows){val piece=piece(row);size+=piece.toString().toByteArray().size+1;if(size>60000)break;pieces.add(piece)}
            obj("pieces" to pieces,"next" to pieces.lastOrNull()?.opt("previous")?.let { pieces.last().str("id") })
        }
        "action.begin","action.submit","action.wait","action.hesitate" -> input(p,op,b)
        "action.status" -> {
            val x=point(b.str("point"),p);val i=db.one("SELECT * FROM action_input WHERE point_id=? AND revision=?",x.s("id"),x.n("revision"))
            obj("state" to x.s("status"),"revision" to x.n("revision"),"text" to i?.get("raw"),"reason" to i?.get("reason"),"hesitationCause" to i?.get("hesitation_cause"),"remainingMs" to remaining(x,now()))
        }
        "action.saveDraft","action.readDraft" -> {
            val pt=b.str("point");point(pt,p)
            val old=db.one("SELECT * FROM private_draft WHERE principal_id=? AND point_id=?",p,pt)
            if(op=="action.readDraft") obj("revision" to (old?.n("revision") ?: 0),"text" to old?.s("body").orEmpty())
            else {
                val rev=old?.n("revision") ?: 0;checkGame(rev==b.num("expectedRev"),"STALE");checkGame(b.str("text").toByteArray().size<=4096)
                db.run("INSERT OR REPLACE INTO private_draft VALUES(?,?,?,?,?,?)",old?.s("id") ?: id(),p,pt,rev+1,b.str("text"),now());obj("revision" to rev+1)
            }
        }
        "round.closeSubmissions" -> {
            val t=db.one("SELECT * FROM game_round WHERE id=?",b.str("round")) ?: throw Rejected("STALE")
            val room=requireRoom(t.s("room_id"),p);owner(room,p)
            checkGame(round(t.s("room_id"))?.s("id")==t.s("id"),"STALE")
            checkGame(room["pause"]==null && t.s("state")=="COLLECTING" && room.s("lifecycle")=="RUNNING","ROUND_LOCKED")
            db.run("UPDATE game_round SET submit_closed_ms=coalesce(submit_closed_ms,?) WHERE id=?",now(),t.s("id"));clock(t.s("room_id"));obj("closed" to true)
        }
        "ending.propose" -> propose(p,b)
        "ending.vote" -> vote(p,b)
        "job.retry" -> {
            val j=db.one("SELECT * FROM model_job WHERE id=?",b.str("job")) ?: throw Rejected("ACCESS_DENIED")
            owner(requireRoom(j.s("room_id"),p),p);checkGame(j.s("state")=="BLOCKED" && j.s("purpose")!="REVIEW","STALE")
            db.run("UPDATE model_job SET state='QUEUED',retry_ms=NULL,error=NULL WHERE id=?",j.s("id"));obj("job" to j.s("id"),"state" to "QUEUED")
        }
        else -> throw Rejected("UNSUPPORTED")
    }
}
fun Engine.members(r: String) = db.rows("""SELECT s.id,s.ready,p.nickname,p.id AS principal FROM seat s JOIN member m ON m.id=s.member_id JOIN principal p ON p.id=m.principal_id WHERE s.room_id=? ORDER BY s.number""",r).map { obj("seat" to it.s("id"),"nickname" to it.s("nickname"),"online" to ((seen[r+"/"+it.s("principal")] ?: Long.MIN_VALUE)>=now()-20000),"ready" to (it.n("ready")==1L)) }
fun Engine.view(r: String,p: String): JsonObject {
    val room=requireRoom(r,p);val seq=room.n("visible_seq")
    val t=round(r);val a=actors(r).find {it.s("principal_id")==p}
    val card=a?.let { parse(it.s("card")).jsonObject }
    val core = card?.let { c -> buildJsonObject {
        put("name", c.str("name"))
        c["age"]?.takeUnless { it == JsonNull }?.let { put("age", it) }
        c["gender"]?.takeUnless { it == JsonNull }?.let { put("gender", it) }
        if (c.getValue("startingItems").jsonArray.isNotEmpty()) put("equipment", c.getValue("startingItems"))
        val traits = c.getValue("traits").jsonArray
        if (c.str("background").isNotBlank() || traits.isNotEmpty()) {
            put("background", c.str("background"))
            put("traits", traits)
        }
    } }
    val summary=core?.get("equipment")?.jsonArray?.firstOrNull()?.let {obj("field" to "equipment","value" to it.jsonPrimitive.content)}
    val pt=if(t?.get("state")=="COLLECTING" && room.s("lifecycle")=="RUNNING" && a!=null) db.one("SELECT id FROM action_point WHERE actor_id=? AND round_id=?",a.s("id"),t.s("id"))?.let {
        val x=point(it.s("id"),p)
        val i=db.one("SELECT * FROM action_input WHERE point_id=? AND revision=?",x.s("id"),x.n("revision"))
        obj("id" to x.s("id"),"text" to x.s("prompt"),"revision" to x.n("revision"),"controlRev" to x.n("control_rev"),"status" to x.s("status"),"remainingMs" to remaining(x,now()),"window" to x.n("timer_epoch"),"ticket" to x.s("ticket"),"original" to i?.get("raw"),"reason" to i?.get("reason"))
    } else null
    val vote=db.one("SELECT * FROM ending_request WHERE room_id=? AND state='OPEN'",r)?.let {
        val votes=parse(it.s("votes")).jsonArray;val eligible=parse(it.s("eligible")).jsonArray
        obj("id" to it.s("id"),"seq" to it.n("seq"),"state" to "OPEN","yes" to votes.size,"total" to eligible.size,"myVote" to if(json(p) in votes)true else null,"canVote" to (json(p) in eligible && json(p) !in votes))
    }
    return obj("room" to r,"mode" to room.s("mode"),"style" to room.s("style"),"lifecycle" to room.s("lifecycle"),"phase" to room.s("phase"),"paused" to (room["pause"]!=null),"cursor" to seq,"visibleSeq" to seq,"activeRoundId" to t?.get("id"),"members" to members(r),"point" to pt,"current" to core,"summary" to summary,"pieces" to history(r,p,2,bound=seq).asReversed().map(::piece),"storyLanguage" to room.s("story_language"),"setupMode" to room.s("setup_mode"),"inferenceScope" to parse(room.s("inference_scope")),"endingRequest" to vote,"endingSuggested" to (room["ending_candidate"]!=null && room.n("head_seq")==seq),"submissionsClosed" to (t?.get("submit_closed_ms")!=null))
}
