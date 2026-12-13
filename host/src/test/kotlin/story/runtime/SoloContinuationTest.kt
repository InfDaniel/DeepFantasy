package story.runtime

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import story.agent.Model
import story.agent.ModelHttpFailure
import story.agent.Profile
import story.agent.Reply
import story.contracts.*
import story.domain.Prompt
import story.domain.card
import story.domain.worldSpec
import kotlin.test.*

class SoloContinuationTest {
    @get:Rule val folder = TemporaryFolder()
    private var time = 100_000L
    private val secrets = object : Secrets {
        private val values = mutableMapOf<String, String>()
        override fun get(name: String) = values[name]
        override fun put(name: String, value: String) { values[name] = value }
    }
    private val calls = mutableListOf<String>()
    private val action = "我查看失踪者留下的怀表。"
    private val passage = "怀表的指针突然逆转，在玻璃上划出一道亮线。"
    private val model = object : Model {
        override fun call(profile: Profile, purpose: String, language: String, prompt: Prompt): Reply {
            calls.add(purpose)
            return when (purpose) {
                "REVIEW" -> Reply(obj("pass" to true))
                "PLAN" -> Reply(obj("contestants" to emptyList<String>()))
                "RESOLVE" -> throw ModelHttpFailure("MODEL_REQUEST")
                "NARRATE" -> {
                    assertEquals(action, prompt.input.str("intent"))
                    Reply(obj("text" to passage))
                }
                else -> fail("Unexpected model call: $purpose")
            }
        }
    }

    private fun open() = Engine(folder.root, secrets, model, now = { time })

    private fun startAndSubmit(engine: Engine): String {
        val owner = engine.operator
        engine.db.run("UPDATE model_profile SET active=0 WHERE active=1")
        engine.db.run("INSERT INTO model_profile VALUES('test','CUSTOM','READY',1,'RESPONSES','http://127.0.0.1','test',NULL,'{}',1,1)")
        val world = engine.publishWorld(owner, worldSpec("zh-CN", "测试世界", "一位侦探接受了失踪案委托。"))
        val room = engine.command(owner, "room.create", obj(
            "world" to world, "mode" to "SOLO", "style" to "COOP", "capacity" to 1, "minStart" to 1,
            "storyLanguage" to "zh-CN", "limitMs" to null,
            "policy" to obj("midJoin" to "CLOSED", "chatRetention" to "LIVE", "backupAllowed" to false,
                "publicExport" to true, "policyVersion" to 1, "inference" to "CONFIGURED")
        )).str("room")
        val draft = engine.command(owner, "character.prepare", obj("room" to room, "source" to "CUSTOM",
            "revision" to 0, "card" to card("侦探", "调查失踪案。"))).str("draft")
        engine.command(owner, "character.confirm", obj("draft" to draft, "revision" to 1))
        engine.command(owner, "room.start", obj("room" to room, "revision" to engine.requireRoom(room, owner).n("revision")))
        val point = snapshot(engine, room).getValue("point").jsonObject
        engine.command(owner, "action.submit", obj("point" to point.str("id"), "revision" to point.num("revision") + 1,
            "controlRev" to point.num("controlRev"), "window" to point.num("window"),
            "submission" to id(), "text" to action, "ticket" to point.str("ticket"), "sentMs" to 0))
        return room
    }

    private fun snapshot(engine: Engine, room: String) =
        engine.command(engine.operator, "room.sync", obj("room" to room, "limit" to 16)).getValue("snapshot").jsonObject

    private fun assertNextRound(engine: Engine, room: String) {
        repeat(10) {
            engine.work()
            time += 1_500
        }
        val view = snapshot(engine, room)
        assertEquals("COLLECTING", view.str("phase"))
        assertEquals("OPEN", view.getValue("point").jsonObject.str("status"))
        assertEquals(passage, view.getValue("pieces").jsonArray.last().jsonObject.str("text"))
        assertEquals(1, engine.db.rows("SELECT id FROM story_event WHERE room_id=?", room).size)
        assertTrue(engine.db.rows("SELECT id FROM random_check").isEmpty())
    }

    @Test fun soloTurnPublishesEvenWhenProviderRejectsConflictResolution() {
        open().use { engine ->
            val room = startAndSubmit(engine)
            assertNextRound(engine, room)
            assertEquals(listOf("REVIEW", "NARRATE"), calls)
        }
    }

    @Test fun reopensAnExistingSoloTurnWithBlockedResolve() {
        val room = open().use { engine ->
            val room = startAndSubmit(engine)
            assertTrue(engine.work())
            val round = engine.round(room)!!
            val roundId = round.s("id")
            val planJob = engine.db.one("SELECT * FROM model_job WHERE purpose='PLAN'")!!
            val actions = parse(planJob.s("input_json")).jsonObject.getValue("current").jsonObject.getValue("actions")
            val plan = id()
            val noContest = obj("contestants" to emptyList<String>())
            engine.db.tx {
                engine.db.run("UPDATE model_job SET state='DONE',attempt=1,output_json=? WHERE id=?", noContest, planJob.s("id"))
                engine.db.run("INSERT INTO resolution_plan VALUES(?,?,?,?,?)", plan, roundId, round.s("lock_hash"),
                    noContest, hash(canonical(noContest)))
                engine.db.run("UPDATE game_round SET state='RESOLVING' WHERE id=?", roundId)
                engine.db.run("UPDATE room SET phase='RESOLVING' WHERE id=?", room)
                val job = engine.enqueue(room, "RESOLVE", roundId, null, round.n("base_seq"),
                    obj("actions" to actions, "contestants" to emptyList<String>(), "plan" to plan, "stage" to "first"))
                engine.db.run("UPDATE model_job SET state='BLOCKED',attempt=4,error='MODEL_UNAVAILABLE' WHERE id=?", job)
            }
            room
        }
        calls.clear()
        open().use { engine ->
            snapshot(engine, room)
            assertNextRound(engine, room)
            assertEquals(listOf("NARRATE"), calls)
        }
    }
}
