package story.runtime

import java.io.IOException
import kotlinx.serialization.json.*
import story.agent.*
import story.contracts.*
import story.domain.*

fun Engine.enqueue(r: String?,purpose: String,subject: String,p: String?,boundary: Long,current: JsonObject,history: List<Memory> = emptyList(),settingsLanguage: String?=null): String {
    val profile=if(r==null)activeProfile() else roomProfile(r)
    requireModel(profile)
    val lang = if (r == null) requireNotNull(settingsLanguage) else language(r)
    val spec = r?.let { world(it) }
    val stable = spec?.let { canonical(it.getValue("preview")) }.orEmpty()
    val authorized=if(r!=null && p!=null && purpose in listOf("REVIEW","NARRATE","EPILOGUE"))recall(r,p,boundary,canonical(current)) else history
    val input = if (spec != null && "card" in current) withWorldIdentity(spec, current) else current
    val prompt=compilePrompt(purpose,lang,stable,input,authorized)
    val payload=prompt.payload()
    val job=id();val key=listOf(r,purpose,subject,boundary).joinToString("/")
    val promptVersion = when (purpose) {
        "RANDOM_SETUP" -> RANDOM_SETUP_PROMPT_VERSION
        "NARRATE" -> "4"
        "CHARACTER_GENERATE", "REVIEW", "PLAN", "EPILOGUE" -> "3"
        else -> "2"
    }
    db.run("""INSERT INTO model_job(id,requester_id,room_id,logical_key,purpose,subject,boundary,epoch,attempt,profile_id,prompt_ver,output_language,prompt_locale,prefix_hash,schema_ver,input_hash,input_json,state)
        VALUES(?,?,?,?,?,?,?,1,0,?,?,?,?,?,'1',?,?,'QUEUED')""",job,p,r,key,purpose,subject,boundary,profile.s("id"),promptVersion,lang,lang,hash(prompt.system+stable),hash(canonical(payload)),payload)
    db.run("INSERT INTO context_manifest VALUES(?,?,?,'v1',?,?,?,?)",job,p,boundary,hash(prompt.system+stable),hash(canonical(payload)),JsonArray(prompt.messages()).toString().toByteArray().size,json(prompt.history.map {it.seq}))
    return job
}
// Only shared world text can supply the hint. Keep it even when the opening ages out of history.
private fun withWorldIdentity(spec: JsonObject, current: JsonObject): JsonObject {
    val name = current.getValue("card").jsonObject.str("name").trim()
    val opening = spec.getValue("anchor").jsonObject.getValue("established").jsonArray.getOrNull(1)?.jsonPrimitive?.contentOrNull
    val synopsis = spec.getValue("preview").jsonObject.str("synopsis")
    val excerpt = opening?.let { worldMention(it, name) } ?: worldMention(synopsis, name) ?: return current
    return JsonObject(current + obj("worldMention" to excerpt))
}
private fun Prompt.payload() = obj("system" to system, "stable" to stable,
    "history" to history.map { obj("seq" to it.seq, "text" to it.body) }, "current" to input)

private fun prompt(j: Row): Prompt {
    val p=parse(j.s("input_json")).jsonObject
    return Prompt(p.str("system"),p.str("stable"),p.getValue("history").jsonArray.map { Memory(it.jsonObject.num("seq"),it.jsonObject.str("text")) },p.getValue("current").jsonObject)
}

/** Refresh a duplicate or a pre-upgrade request containing old stories. Keep the job ID
 * so the editor and the retry budget still refer to the same user action. */
private fun Engine.prepareWorldAttempt(job: Row): Row {
    val original = prompt(job).input
    if ("avoidRecent" !in original && job["error"] != "WORLD_REPEATED") return job
    if ("preferences" !in original && "avoidRecent" !in original) return job
    val lang = job.s("output_language")
    val seeds = freshWorldSeeds(lang, job.s("requester_id"), original["storySeeds"] as? JsonObject)
    val current = JsonObject(original - "avoidRecent" + obj("requestId" to id(), "storySeeds" to seeds))
    val updated = compilePrompt("RANDOM_SETUP", lang, "", current)
    val payload = updated.payload()
    val digest = hash(canonical(payload))
    val prefix = hash(updated.system)
    db.run("UPDATE model_job SET input_json=?,input_hash=?,prefix_hash=?,prompt_ver=?,error=NULL WHERE id=?",
        payload, digest, prefix, RANDOM_SETUP_PROMPT_VERSION, job.s("id"))
    db.run("UPDATE context_manifest SET input_hash=?,prefix_hash=?,bytes=? WHERE job_id=?",
        digest, prefix, JsonArray(updated.messages()).toString().toByteArray().size, job.s("id"))
    return job + mapOf("input_json" to payload.toString(), "prompt_ver" to RANDOM_SETUP_PROMPT_VERSION)
}

/** One durable work item. Model I/O happens outside the single writer transaction. */
fun Engine.work(): Boolean {
    val job=db.tx {
        val row=db.one("""SELECT j.*,r.mode AS room_mode FROM model_job j LEFT JOIN room r ON r.id=j.room_id
            WHERE j.state IN ('QUEUED','RETRY') AND (j.retry_ms IS NULL OR j.retry_ms<=?) AND (r.id IS NULL OR r.pause IS NULL)
            ORDER BY j.rowid LIMIT 1""",now()) ?: return@tx null
        db.run("UPDATE model_job SET state='LEASED',attempt=attempt+1 WHERE id=?",row.s("id"))
        val prepared = if (row.s("purpose") == "RANDOM_SETUP") prepareWorldAttempt(row) else row
        prepared + ("attempt" to (row.n("attempt") + 1).toString())
    } ?: return false
    val j=job.s("id");val attempt=job.n("attempt");val purpose=job.s("purpose");val lang=job.s("output_language")
    try {
        val cached=db.one("SELECT result FROM model_attempt_result WHERE job_id=?",j)
        val solo = job["room_mode"] == "SOLO"
        val result = when {
            cached != null -> parse(cached.s("result")).jsonObject
            solo && purpose == "PLAN" -> obj("contestants" to empty)
            solo && purpose == "RESOLVE" -> obj("draw" to "none")
            else -> {
                val row = db.one("SELECT * FROM model_profile WHERE id=?", job.s("profile_id"))!!
                val preset = parse(row.s("capabilities")).jsonObject.opt("preset")
                val profile = Profile(row.s("id"), row.s("adapter"), row.s("endpoint"), row.s("model"), preset)
                val remote = profile.adapter != "FIXTURE"
                if (remote) db.run("INSERT INTO model_usage_call VALUES(?,?,1,?,'PENDING','UNAVAILABLE',NULL)", j, attempt, now())
                val reply = model.call(profile, purpose, lang, prompt(job))
                if (remote) db.run("UPDATE model_usage_call SET state='SUCCEEDED',usage_source=?,tokens=? WHERE job_id=? AND attempt=? AND call_no=1",
                    if (reply.usage == null) "UNAVAILABLE" else "REPORTED", reply.usage, j, attempt)
                reply.output
            }
        }
        db.tx {
            if(db.one("SELECT state FROM model_job WHERE id=?",j)?.get("state")!="LEASED") return@tx
            if(job["room_id"]?.let { db.one("SELECT pause FROM room WHERE id=?",it)?.get("pause") }!=null){
                db.run("INSERT OR REPLACE INTO model_attempt_result VALUES(?,?)",j,result)
                db.run("UPDATE model_job SET state='RETRY' WHERE id=?",j);return@tx
            }
            db.run("UPDATE model_job SET state='DONE',output_json=?,error=NULL WHERE id=?",result,j)
            applyResult(job,result)
            db.run("DELETE FROM model_attempt_result WHERE job_id=?",j)
        }
    } catch (e: Exception) {
        val error = when (e) {
            is ModelHttpFailure -> e.code
            is IOException -> "MODEL_CONNECTION"
            is Rejected -> when (e.code) {
                "INVALID_INPUT" -> "MODEL_RESPONSE"
                else -> e.code
            }
            is IllegalArgumentException, is NoSuchElementException -> "MODEL_RESPONSE"
            else -> "TURN_ERROR"
        }
        db.tx {
            db.run("UPDATE model_usage_call SET state='FAILED' WHERE job_id=? AND attempt=? AND state='PENDING'",j,attempt)
            if(attempt<3)db.run("UPDATE model_job SET state='RETRY',retry_ms=?,error=? WHERE id=?",now()+attempt*500,error,j)
            else {
                db.run("UPDATE model_job SET state='BLOCKED',error=? WHERE id=?",error,j)
                if (purpose == "REVIEW") finishReview(job, null)
                if (purpose == "CHARACTER_GENERATE") db.run("UPDATE role_draft SET review='INVALID',reason=? WHERE id=? AND review='PENDING'", error, job.s("subject"))
            }
        }
    }
    return true
}
private fun Engine.applyResult(j: Row,out: JsonObject) {
    val r=j["room_id"]
    when(j.s("purpose")) {
        "REVIEW" -> finishReview(j,out.flag("pass"))
        "RANDOM_SETUP" -> {
            val legacy = j.s("prompt_ver") in setOf("1", "2", "3")
            val substantial = j.s("prompt_ver").toInt() >= 5 && db.one("SELECT adapter FROM model_profile WHERE id=?", j.s("profile_id"))?.get("adapter") != "FIXTURE"
            rejectRepeatedWorld(j.s("requester_id"), out, substantial, j.s("id"))
            val p = j.s("requester_id")
            val input = prompt(j).input
            if (input.opt("draftOnly") == "true") {
                val spec = randomWorldSpec(j.s("output_language"), out, 0, false, substantial)
                Contract.validate("WorldSpec", spec)
                return
            }
            if (input.opt("standalone") == "true") {
                val spec = randomWorldSpec(j.s("output_language"), out, 0, false, substantial)
                publishWorld(p, spec, world = j.s("subject"), kind = "AI_RANDOM")
                return
            }
            val launch=db.one("SELECT * FROM random_launch WHERE job_id=? AND room_id IS NULL",j.s("id")) ?: return
            val settings=parse(launch.s("settings")).jsonObject
            val spec = randomWorldSpec(j.s("output_language"), out, if (legacy) settings.num("capacity").toInt() else 0,
                legacyPrompt = j.s("prompt_ver") == "1", substantial = substantial)
            val w=publishWorld(p,spec,kind="AI_RANDOM")
            val pinned=db.one("SELECT * FROM model_profile WHERE id=?",j.s("profile_id"))!!
            val room=create(p,settings,w,legacy,pinned)
            db.run("UPDATE random_launch SET room_id=? WHERE id=?",room,launch.s("id"))
            if(legacy && settings.str("mode")=="SOLO") start(room,p,requireRoom(room,p).n("revision"))
        }
        "CHARACTER_GENERATE" -> {
            val character = generatedCard(out)
            db.run("UPDATE role_draft SET card=?,review='PASS',revision=revision+1 WHERE id=? AND review='PENDING'", character, j.s("subject"))
        }
        "PLAN" -> {
            val t=round(r!!) ?: return
            if(t.s("id")!=j.s("subject") || t.s("state")!="LOCKED") return
            val requested=if(j["room_mode"]=="SOLO") empty else out.getValue("contestants").jsonArray.map {it.jsonPrimitive.content}.distinct()
            val actions=prompt(j).input.getValue("actions").jsonArray
            checkGame(requested.all { target -> actions.any { it.jsonObject.str("actor")==target } })
            val contestants = requested.filter { target -> actions.any {
                it.jsonObject.str("actor") == target && it.jsonObject.str("text").isNotEmpty()
            } }
            val plan=id();val jsonPlan=obj("contestants" to contestants)
            db.run("INSERT INTO resolution_plan VALUES(?,?,?,?,?)",plan,t.s("id"),t.s("lock_hash"),jsonPlan,hash(canonical(jsonPlan)))
            db.run("UPDATE game_round SET state='RESOLVING' WHERE id=?",t.s("id"))
            db.run("UPDATE room SET phase='RESOLVING' WHERE id=?",r)
            enqueue(r,"RESOLVE",t.s("id"),null,t.n("base_seq"),obj("actions" to actions,"contestants" to contestants,"plan" to plan,"stage" to "first"))
        }
        "RESOLVE" -> {
            val t=round(r!!) ?: return
            if(t.s("state")!="RESOLVING") return
            val data=prompt(j).input
            if (j["room_mode"] == "SOLO") {
                commitTurn(r, t, JsonObject(data + obj("contestants" to empty)), winner = null)
                return
            }
            val options=data.getValue("contestants").jsonArray.map {it.jsonPrimitive.content}
            val stage=out.opt("draw")
            if(options.size>1 && stage!=null && stage!="none") {
                val step=data.str("stage")
                checkGame(stage==step && step in listOf("first","agreement"))
                val draw=draw(data.str("plan"),step,if(step=="first")options else listOf("agreed","refused"))
                val next=if(step=="first")"agreement" else "final"
                val fields=data.toMutableMap().apply {put(step,json(draw));put("stage",json(next))}
                enqueue(r,"RESOLVE",t.s("id")+"/"+next,null,t.n("base_seq"),JsonObject(fields))
            } else {
                checkGame(options.size<=1 || data.opt("first") in options)
                val winner=if(data.opt("agreement")=="refused") null else data.opt("first")
                commitTurn(r,t,data,winner)
            }
        }
        "NARRATE","EPILOGUE" -> {
            checkGame(out.str("text").isNotBlank() && out.str("text").toByteArray().size<=12000)
            finishPublication(j)
        }
    }
}
private fun Engine.draw(plan: String,stage: String,choices: List<String>): String {
    db.one("SELECT outcome FROM random_check WHERE plan_id=? AND conflict_key=?",plan,stage)?.let { return it.s("outcome") }
    val roll=random(choices.size)
    val outcome=choices[roll]
    db.run("INSERT INTO random_check VALUES(?,?,?,?,?,?,?)",id(),plan,stage,json(choices),choices.size,roll,outcome)
    return outcome
}
private fun Engine.finishReview(j: Row,pass: Boolean?) {
    val actor=db.one("""SELECT m.principal_id,i.point_id,i.raw,i.revision FROM action_input i JOIN action_point x ON x.id=i.point_id JOIN actor a ON a.id=x.actor_id
        JOIN seat s ON s.id=a.seat_id JOIN member m ON m.id=s.member_id WHERE i.id=? AND i.status='PENDING'""",j.s("subject")) ?: return
    val x=point(actor.s("point_id"),actor.s("principal_id"));val r=x.s("room_id")
    if(x.s("round_state")!="COLLECTING" || x.n("revision")!=actor.n("revision") || x["lifecycle"]!="RUNNING") return
    val plainAttempt=Regex("(?i)^(?:(?:我)?(?:输入|试试|尝试)|(?:I )?(?:try|enter|type)\\s+)?[0-9]{4}[。.!！]?$").matches(actor.s("raw").trim())
    val allow=pass==true || pass!=null && x.s("world_id").startsWith("dock-") && plainAttempt
    if(allow) {
        db.run("UPDATE action_input SET status='PASS',intent=? WHERE id=?",obj("actor" to x.s("actor_id"),"text" to actor.s("raw"),"targets" to empty,"evidence" to empty,"literal" to literal(actor.s("raw"))),j.s("subject"))
        db.run("UPDATE action_point SET chosen_id=?,status='READY',clock_state='CLOSED' WHERE id=?",j.s("subject"),x.s("id"))
    } else {
        val reason=tr(x.s("story_language"),"请说明你自己的行动，或直接输入你想尝试的明文。","Describe your own action or enter the literal code you want to try.")
        db.run("UPDATE action_input SET status=?,reason=? WHERE id=?",if(pass==null)"ERROR" else "REWRITE",reason,j.s("subject"))
        db.run("UPDATE action_point SET status='REWRITE',clock_state=?,checkpoint_ms=? WHERE id=?",if(x["remaining_ms"]==null)"UNLIMITED" else "RUNNING",now(),x.s("id"))
        if(pass==null || x["submit_closed_ms"]!=null) ready(x,"HESITATION",if(pass==null)"REVIEW_FAILED" else "HOST_CLOSE")
    }
    clock(r)
}
private fun Engine.commitTurn(r: String,t: Row,data: JsonObject,winner: String?) {
    val room=db.one("SELECT * FROM room WHERE id=?",r)!!
    val l=room.s("story_language");var seq=t.n("base_seq");val tick=room.n("story_tick")+1
    val actions=data.getValue("actions").jsonArray.associate {it.jsonObject.str("actor") to it.jsonObject}
    val contestants=data.getValue("contestants").jsonArray.map { it.jsonPrimitive.content }
    val staged=mutableListOf<Triple<Row,JsonObject,String>>()
    for(a in actors(r)) {
        val actor=a.s("id");val action=actions[actor] ?: continue;val text=action.str("text")
        val code=if(room.s("world_id").startsWith("dock-"))literal(text) else null
        val outcome=when {
            code=="7314" -> tr(l,"黄铜锁咔哒一声弹开。箱盖下露出档案馆的封条。","The brass lock clicks open. The archive seal lies beneath the lid.")
            code!=null -> tr(l,"你拨完四个数字，锁舌纹丝未动。","You turn the four dials. The bolt stays put.")
            actor in contestants && contestants.size > 1 -> {
                if (room.s("world_id").startsWith("dock-")) {
                    if(actor==winner) tr(l,"船夫把最后一个位置留给了你。","The ferryman offers you the final berth.") else tr(l,"船夫收起跳板，你留在岸边。","The ferryman lifts the gangplank. You remain ashore.")
                } else localizedPrompt(l, if (actor == winner) "GRANTED" else "MISSED")
            }
            else -> ""
        }
        val event=id();val key=if(code!=null)"lockAttempt" else if(actor in contestants)"berth" else "turn"
        val value=when {code!=null -> if(code=="7314")"OPENED" else "MISSED";actor in contestants -> if(actor==winner)"GRANTED" else "WAIT";else -> "ACTED"}
        val effect=obj("type" to "FactSet","key" to actor+"/"+key,"subject" to actor,"predicate" to key,"value" to value,"basis" to "OBSERVED")
        seq++
        db.run("INSERT INTO story_event VALUES(?,?,?,?,?,?,'FactSet',?,'[]',NULL)",event,r,t.s("id"),seq,seq-t.n("base_seq"),tick,effect)
        db.run("UPDATE fact SET end_seq=? WHERE room_id=? AND subject=? AND predicate=? AND end_seq IS NULL",seq,r,actor,key)
        val fact=id()
        db.run("INSERT INTO fact VALUES(?,?,?,?,?,?,'OBSERVED',?,NULL,?)",fact,actor+"/"+key,r,actor,key,json(value),seq,event)
        db.run("INSERT INTO knowledge VALUES(?,?,?,?,'WITNESS')",id(),actor,fact,seq)
        if(code!=null) {
            val alreadyOpen=db.one("SELECT value FROM fact WHERE room_id=? AND subject='crate' AND predicate='lockAttempt' AND end_seq IS NULL",r)?.get("value")==json("OPENED").toString()
            if(!alreadyOpen){
                db.run("UPDATE fact SET end_seq=? WHERE room_id=? AND subject='crate' AND predicate='lockAttempt' AND end_seq IS NULL",seq,r)
                db.run("INSERT INTO fact VALUES(?,'crate/lockAttempt',?,'crate','lockAttempt',?,'RULE',?,NULL,?)",id(),r,json(value),seq,event)
            }
        }
        staged.add(Triple(a,action,outcome))
    }
    checkGame(staged.isNotEmpty())
    evaluateScript(r,seq)
    db.run("UPDATE game_round SET state='COMMITTED',commit_seq=? WHERE id=?",seq,t.s("id"))
    db.run("UPDATE room SET head_seq=?,story_tick=?,phase='RENDERING' WHERE id=?",seq,tick,r)
    for((a,action,outcome) in staged) {
        val p=a.s("principal_id");val card=parse(a.s("card")).jsonObject
        val mode = action.opt("mode") ?: InputMode.AUTO.name
        val intent = when {
            action.str("source") == "WAIT" -> localizedPrompt(l, "WAIT")
            mode == InputMode.SILENCE.name -> hesitation(l)
            else -> action.str("text")
        }
        val input = buildJsonObject {
            put("actor", a.s("id"))
            put("name", card.str("name"))
            put("card", card)
            put("intent", intent)
            put("mode", mode)
            put("hesitated", action.str("source") == "HESITATION" || (mode == InputMode.SILENCE.name && action.str("source") == "HUMAN"))
            put("outcome", outcome)
            if (mode == InputMode.THOUGHT.name) {
                val chosen = db.one("""SELECT i.raw FROM action_point x JOIN action_input i ON i.id=x.chosen_id
                    WHERE x.round_id=? AND x.actor_id=?""", t.s("id"), a.s("id"))!!
                put("privateThought", chosen.s("raw"))
            }
        }
        enqueue(r, "NARRATE", t.s("id")+"/"+a.s("id"), p, seq, input)
    }
}
private fun Engine.finishPublication(j: Row) {
    val r=j.s("room_id");val t=round(r) ?: return;val purpose=j.s("purpose");val end=purpose=="EPILOGUE"
    val jobs=db.rows("SELECT * FROM model_job WHERE room_id=? AND purpose=? AND boundary=? AND subject LIKE ?",r,purpose,j.n("boundary"),t.s("id")+"/%")
    if(jobs.isEmpty() || jobs.any {it.s("state")!="DONE"})return
    val seq=j.n("boundary")
    for(job in jobs) publication(r,t.s("id"),seq,job.s("requester_id"),if(end)"EPILOGUE" else "PRIVATE",parse(job.s("output_json")).jsonObject.str("text"))
    db.run("UPDATE game_round SET state='PUBLISHED' WHERE id=?",t.s("id"))
    if(end) {
        db.run("UPDATE ending SET status='PUBLISHED' WHERE room_id=?",r)
        db.run("UPDATE room SET lifecycle='COMPLETED',phase='DONE' WHERE id=?",r)
    } else {
        db.run("UPDATE room SET visible_seq=?,phase='COLLECTING' WHERE id=?",seq,r)
        for(job in jobs) compact(r,job.s("requester_id"),t.n("number"),seq)
        newRound(r,t.n("number")+1,seq)
    }
}
