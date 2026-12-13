package story.runtime

import kotlinx.serialization.json.*
import story.contracts.*
import story.domain.*

fun Engine.point(point: String,p: String): Row = db.one("""SELECT x.*,t.room_id,t.state AS round_state,t.submit_closed_ms,t.grace_ms,t.limit_ms,
    a.control_rev,a.card,s.state AS seat_state,r.pause,r.story_language,r.lifecycle,r.world_id,k.ticket
    FROM action_point x JOIN game_round t ON t.id=x.round_id JOIN room r ON r.id=t.room_id JOIN actor a ON a.id=x.actor_id
    JOIN seat s ON s.id=a.seat_id JOIN member m ON m.id=s.member_id JOIN window_ticket k ON k.point_id=x.id
    WHERE x.id=? AND m.principal_id=?""",point,p) ?: throw Rejected("ACCESS_DENIED")

fun remaining(x: Row,now: Long): Long? = x["remaining_ms"]?.toLong()?.let {
    if(x["clock_state"]=="RUNNING") (it-(now-x.n("checkpoint_ms")).coerceAtLeast(0)).coerceAtLeast(0) else it
}
private fun Engine.validReservation(x: Row,b: JsonObject): Boolean {
    val res=db.one("SELECT * FROM submission WHERE id=? AND point_id=? AND revision=? AND state='RESERVED'",b.str("submission"),x.s("id"),b.num("revision")) ?: return false
    val close=x["submit_closed_ms"]?.toLong()
    val hard=(x["remaining_ms"]?.toLong() ?: Long.MAX_VALUE/2)+x.n("checkpoint_ms")+ (x["grace_left_ms"]?.toLong() ?: x.n("grace_ms"))
    return now()<minOf(hard,close?.plus(x.n("grace_ms")) ?: Long.MAX_VALUE) &&
        res.s("body_hash")==hash(b.opt("text") ?: "") && res.s("ticket_hash")==hash(b.opt("ticket") ?: "")
}
fun Engine.input(p: String,op: String,b: JsonObject): JsonObject {
    val x=point(b.str("point"),p); val r=x.s("room_id"); val rev=b.num("revision")
    checkGame(x.s("seat_state")=="ACTIVE" && x.s("lifecycle")=="RUNNING" && x["pause"]==null && x.s("round_state")=="COLLECTING","ROUND_LOCKED")
    checkGame(rev==x.n("revision")+1 && b.num("controlRev")==x.n("control_rev"),"STALE")
    val reserved=op=="action.submit" && validReservation(x,b)
    checkGame(x["submit_closed_ms"]==null || reserved,"ROUND_LOCKED")
    val left=remaining(x,now())
    if (op!="action.hesitate") {
        checkGame(b.num("window")==x.n("timer_epoch"),"STALE")
        if(left!=null) {
            checkGame(b.opt("ticket")==x.s("ticket"),"STALE")
            val sent=b.opt("sentMs")?.toLongOrNull() ?: throw Rejected("LATE")
            checkGame(sent>=0 && sent<x.n("limit_ms"),"LATE")
        }
    }
    checkGame(left==null || left>0 || reserved,"LATE")
    if(op=="action.begin") {
        db.run("INSERT INTO submission VALUES(?,?,?,?,?,?,?,?,?,'RESERVED')",b.str("submission"),x.s("id"),rev,b.str("hash"),hash(b.str("ticket")),b.num("window"),b.num("controlRev"),b.num("sentMs"),now())
        cancelVote(r);return obj("submission" to b.str("submission"))
    }
    if(op=="action.submit") {
        val text=b.str("text")
        checkGame(text.isNotBlank() && text.toByteArray().size<=4096)
        val reservation=db.one("SELECT id FROM submission WHERE point_id=? AND revision=? AND state='RESERVED'",x.s("id"),rev)
        checkGame(reservation==null || reserved,"STALE")
        if(reserved) db.run("UPDATE submission SET state='RECEIVED' WHERE id=?",b.str("submission"))
        cancelVote(r)
        val i=id(); val known=history(r,p,16,bound=x.n("base_seq")).asReversed().map { Memory(it.n("to_seq"),it.s("body")) }
        val dock=x.s("world_id").startsWith("dock-"); val actor=x.s("actor_id")
        val job=enqueue(r,"REVIEW",i,p,x.n("base_seq"),obj("actor" to actor,"text" to text,"card" to parse(x.s("card")),
            "knownCode" to (dock && known.any { "7314" in it.body })),known)
        supersede(x)
        db.run("INSERT INTO action_input VALUES(?,?,?,?,'HUMAN',NULL,?,'PENDING',NULL,NULL,?)",i,x.s("id"),rev,x.n("control_rev"),text,job)
        db.run("UPDATE action_point SET revision=?,status='CHECKING',chosen_id=NULL,remaining_ms=?,clock_state='FROZEN',checkpoint_ms=? WHERE id=?",rev,left,now(),x.s("id"))
        return obj("input" to i,"status" to "PENDING")
    }
    cancelVote(r)
    val wait=op=="action.wait"
    val id=ready(x,if(wait) "WAIT" else "HESITATION",if(wait)null else "VOLUNTARY")
    maybeLock(r)
    return if(wait)obj("input" to id,"ready" to true) else obj("ready" to true)
}
private fun Engine.supersede(x: Row) {
    db.run("UPDATE action_point SET chosen_id=NULL,status='OPEN' WHERE id=?",x.s("id"))
    db.run("UPDATE action_input SET status='SUPERSEDED' WHERE point_id=? AND status IN ('PENDING','PASS')",x.s("id"))
}
fun Engine.ready(x: Row,source: String,cause: String?): String {
    val i=id();val rev=x.n("revision")+1
    supersede(x)
    val l=x.s("story_language")
    db.run("INSERT INTO action_input VALUES(?,?,?,?,?,?,?,'PASS',NULL,NULL,NULL)",i,x.s("id"),rev,x.n("control_rev"),source,cause,if(source=="HESITATION")hesitation(l) else localizedPrompt(l, "WAIT"))
    db.run("UPDATE action_point SET chosen_id=?,revision=?,status='READY',clock_state='CLOSED' WHERE id=?",i,rev,x.s("id"))
    return i
}
fun Engine.maybeLock(r: String) {
    val t=round(r) ?: return
    if(t.s("state")!="COLLECTING") return
    val rows=db.rows("""SELECT x.status,x.actor_id,i.raw,i.source,i.id,j.output_json AS review FROM action_point x
        LEFT JOIN action_input i ON x.chosen_id=i.id LEFT JOIN model_job j ON j.id=i.job_id
        WHERE x.round_id=? AND x.status!='EXEMPT' ORDER BY x.actor_id""",t.s("id"))
    if(rows.isEmpty() || rows.any { it.s("status")!="READY" }) return
    val list=rows.map { obj("actor" to it.s("actor_id"),"input" to it.s("id"),"source" to it.s("source")) }
    val actions = rows.map { row ->
        val source = row.s("source")
        val mode = when (source) {
            "HESITATION", "WAIT" -> InputMode.SILENCE
            else -> {
                val tag = row["review"]?.let { parse(it).jsonObject.opt("mode") }
                InputMode.entries.find { it.name == tag } ?: InputMode.AUTO
            }
        }
        // A private reaction cannot compete for a resource or trigger a literal code attempt.
        val text = if (mode == InputMode.SILENCE || mode == InputMode.THOUGHT) "" else row.s("raw")
        obj("actor" to row.s("actor_id"), "text" to text, "source" to source, "mode" to mode.name)
    }
    db.run("UPDATE game_round SET state='LOCKED',lock_list=?,lock_hash=? WHERE id=?",json(list),hash(canonical(json(list))),t.s("id"))
    db.run("UPDATE room SET phase='LOCKED' WHERE id=?",r);cancelVote(r)
    enqueue(r,"PLAN",t.s("id"),null,t.n("base_seq"),obj("actions" to actions))
}
fun Engine.clock(r: String) {
    val room=db.one("SELECT * FROM room WHERE id=?",r) ?: return
    if(room.s("lifecycle") !in setOf("RUNNING","SEALED") || room["pause"]!=null) return
    val live=live(r)
    if(live.isEmpty()) {
        db.run("UPDATE room SET pause='EMPTY' WHERE id=?",r);cancelVote(r);return
    }
    db.one("SELECT eligible FROM ending_request WHERE room_id=? AND state='OPEN'",r)?.let {
        if(parse(it.s("eligible"))!=json(live)) cancelVote(r)
    }
    val t=round(r) ?: return
    if(t.s("state")!="COLLECTING") return
    for(a in actors(r)) {
        val pt=db.one("SELECT id FROM action_point WHERE actor_id=? AND round_id=?",a.s("id"),t.s("id")) ?: continue
        val x=point(pt.s("id"),a.s("principal_id"))
        if(x.s("status") in setOf("CHECKING","EXEMPT")) continue
        val elapsed=(now()-x.n("checkpoint_ms")).coerceAtLeast(0)
        val left=x["remaining_ms"]?.toLong()
        val grace=x["grace_left_ms"]?.toLong() ?: t.n("grace_ms")
        val timed=left!=null && x.s("clock_state")=="RUNNING"
        val expired=timed && elapsed>=left!!+grace
        val close=t["submit_closed_ms"]?.toLong()
        val reserve=db.one("SELECT id FROM submission WHERE point_id=? AND revision=? AND state='RESERVED'",x.s("id"),x.n("revision")+1)
        if(expired || close!=null && (reserve==null || now()>=close+t.n("grace_ms"))) {
            db.run("UPDATE submission SET state='EXPIRED' WHERE point_id=? AND state='RESERVED'",x.s("id"))
            if(x.s("status")!="READY") ready(x,"HESITATION",if(close!=null)"HOST_CLOSE" else "TIMEOUT")
        } else if(timed && elapsed>=1000) {
            db.run("UPDATE action_point SET remaining_ms=?,grace_left_ms=?,checkpoint_ms=? WHERE id=?",
                (left!!-elapsed).coerceAtLeast(0),(grace-(elapsed-left).coerceAtLeast(0)).coerceAtLeast(0),now(),x.s("id"))
        }
    }
    if (db.one("SELECT u.id FROM submission u JOIN action_point x ON x.id=u.point_id WHERE x.round_id=? AND u.state='RESERVED' AND u.revision>x.revision",t.s("id"))==null) maybeLock(r)
}
fun Engine.propose(p: String,b: JsonObject): JsonObject {
    val r=b.str("room");val room=requireRoom(r,p);owner(room,p)
    checkGame(room.n("visible_seq")==b.num("visibleSeq") && room.s("phase")=="COLLECTING" && room["pause"]==null,"STALE")
    val eligible=live(r);checkGame(p in eligible)
    checkGame(db.one("SELECT id FROM ending_request WHERE room_id=? AND state='OPEN'",r)==null,"STALE")
    val request=id()
    val rule=room["ending_candidate"]?.let {parse(it).jsonObject.opt("rule")}
    db.run("INSERT INTO ending_request VALUES(?,?,?,?,?,?,?,'OPEN',?)",request,r,p,b.num("visibleSeq"),rule,json(eligible),json(listOf(p)),now())
    if(eligible.size==1) seal(r,request)
    return obj("request" to request)
}
fun Engine.vote(p: String,b: JsonObject): JsonObject {
    val q=db.one("SELECT * FROM ending_request WHERE id=? AND state='OPEN'",b.str("request")) ?: throw Rejected("STALE")
    val r=q.s("room_id");requireRoom(r,p)
    val eligible=parse(q.s("eligible")).jsonArray.map { it.jsonPrimitive.content }
    checkGame(p in eligible && eligible==live(r),"STALE")
    val votes=parse(q.s("votes")).jsonArray.map { it.jsonPrimitive.content }
    if(!b.flag("agree")) {
        db.run("UPDATE ending_request SET state='REJECTED' WHERE id=?",q.s("id"));return obj("state" to "REJECTED")
    }
    val all=(votes+p).distinct().sorted()
    db.run("UPDATE ending_request SET votes=? WHERE id=?",json(all),q.s("id"))
    if(all==eligible) {seal(r,q.s("id"));return obj("state" to "APPROVED")}
    return obj("state" to "OPEN")
}
private fun Engine.seal(r: String,request: String) {
    val room=db.one("SELECT * FROM room WHERE id=?",r)!!;val seq=room.n("visible_seq")
    db.run("UPDATE ending_request SET state='APPROVED' WHERE id=?",request)
    val rule=db.one("SELECT rule_id FROM ending_request WHERE id=?",request)?.get("rule_id")
    val endingText=rule?.let {db.one("SELECT effect FROM script_rule WHERE id=?",it)?.let {row->parse(row.s("effect")).jsonObject.opt("sharedText")}}
    db.run("INSERT INTO ending VALUES(?,?,?,?,?,?,'[]',?,'PENDING')",id(),request,r,seq,room.n("story_tick"),rule,hash(r+"/"+seq))
    db.run("UPDATE room SET lifecycle='SEALED',phase='EPILOGUE' WHERE id=?",r)
    val t=round(r)!!
    for (a in actors(r)) {
        val card = parse(a.s("card")).jsonObject
        enqueue(r, "EPILOGUE", t.s("id")+"/"+a.s("id"), a.s("principal_id"), seq,
            obj("actor" to a.s("id"), "name" to card.str("name"), "card" to card, "fixedEnding" to endingText))
    }
}
