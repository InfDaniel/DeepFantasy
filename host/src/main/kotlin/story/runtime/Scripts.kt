package story.runtime

import kotlinx.serialization.json.*
import story.contracts.*
import story.domain.*

private data class ScriptState(val facts: Map<Pair<String,String>,JsonElement>,val events: List<Pair<String,String?>>,val flags:Set<String>)
private fun matches(p: JsonObject,s:ScriptState,depth:Int=0):Boolean {
    checkGame(depth<=24,"RULE_INVALID")
    return when(p.str("op")){
        "all" -> p.getValue("children").jsonArray.all {matches(it.jsonObject,s,depth+1)}
        "any" -> p.getValue("children").jsonArray.any {matches(it.jsonObject,s,depth+1)}
        "not" -> !matches(p.getValue("child").jsonObject,s,depth+1)
        "flag" -> p.str("key") in s.flags
        "eventExists" -> s.events.any {it.first==p.str("eventType") && (p.opt("subject")==null || p.opt("subject")==it.second)}
        else -> {
            val value=s.facts[p.str("subject") to p.str("field")] ?: return false
            when(p.str("op")){
                "factExists" -> true
                "eq" -> value==p["value"]
                "gte" -> (value as? JsonPrimitive)?.takeIf{!it.isString}?.longOrNull?.let {it>=p.num("value")}==true
                else -> throw Rejected("RULE_INVALID")
            }
        }
    }
}
fun Engine.evaluateScript(r:String,seq:Long) {
    val room=db.one("SELECT script_id FROM room WHERE id=?",r)!!
    val script=room["script_id"] ?: return
    val rules=db.rows("SELECT * FROM script_rule WHERE script_id=? ORDER BY priority,rule_key",script)
    val facts=db.rows("SELECT subject,predicate,value FROM fact WHERE room_id=? AND start_seq<=? AND (end_seq IS NULL OR end_seq>?)",r,seq,seq).associate { (it.s("subject") to it.s("predicate")) to parse(it.s("value")) }
    val events=db.rows("SELECT kind,json_extract(payload,'$.subject') AS subject FROM story_event WHERE room_id=? AND seq<=?",r,seq).map {it.s("kind") to it["subject"]}
    val marked=db.rows("SELECT rule_id FROM script_mark WHERE room_id=?",r).map {it.s("rule_id")}.toMutableSet()
    val flags=rules.filter{it.s("id") in marked}.mapNotNull {parse(it.s("effect")).jsonObject.opt("setFlag")}.toMutableSet()
    val state=ScriptState(facts,events,flags)
    while(true) {
        val branch=rules.firstOrNull {it.s("kind")=="BRANCH" && it.s("id") !in marked && matches(parse(it.s("predicate")).jsonObject,state)} ?: break
        db.run("INSERT INTO script_mark VALUES(?,?,?,?)",id(),r,branch.s("id"),seq)
        marked.add(branch.s("id"));parse(branch.s("effect")).jsonObject.opt("setFlag")?.let(flags::add)
    }
    val ending=rules.firstOrNull {it.s("kind")=="ENDING" && matches(parse(it.s("predicate")).jsonObject,state)}
    db.run("UPDATE room SET ending_candidate=? WHERE id=?",ending?.let{obj("seq" to seq,"rule" to it.s("id"))},r)
}
