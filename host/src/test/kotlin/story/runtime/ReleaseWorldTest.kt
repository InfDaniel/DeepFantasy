package story.runtime

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.serialization.json.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import story.agent.*
import story.contracts.*
import story.domain.*
import java.io.File
import kotlin.test.*

class ReleaseWorldTest {
    @get:Rule val folder = TemporaryFolder()
    private val secrets = object : Secrets {
        val data = mutableMapOf<String,String>()
        override fun get(name: String) = data[name]
        override fun put(name: String,value: String) { data[name] = value }
    }
    @Test fun releaseCannotGenerateUsingLegacyFixture() {
        Engine(folder.root,secrets).use { e ->
            assertEquals("MODEL_REQUIRED", assertFailsWith<Rejected> { e.worldGenerationInput("en",e.operator) }.code)
            assertEquals("MODEL_REQUIRED", assertFailsWith<Rejected> {
                StoryModel { null }.call(Profile("fixture","FIXTURE","",""),"RANDOM_SETUP","en",compilePrompt("RANDOM_SETUP","en","",obj()))
            }.code)
            assertTrue(e.db.rows("SELECT id FROM model_job").isEmpty())
            assertTrue(e.db.rows("SELECT id FROM world_version").isEmpty())
            assertTrue(e.db.rows("SELECT id FROM script_version").isEmpty())
            assertTrue(e.db.rows("SELECT id FROM room").isEmpty())
        }
    }
    @Test fun freshRequestsAvoidExistingWorldsAndRepeatedOutputIsRejected() {
        Engine(folder.root,secrets,FixtureModel()).use { e ->
            val synopsis = "Merchants gather in a shared courtyard to trade repairs for supper."
            e.db.tx { e.publishWorld(e.operator, worldSpec("en", "The courtyard", synopsis)) }
            val first = e.worldGenerationInput("en",e.operator)
            val second = e.worldGenerationInput("en",e.operator)
            assertNotEquals(first.str("requestId"),second.str("requestId"))
            assertEquals(setOf("requestId", "storySeeds", "preferences"), second.keys)
            assertFalse("The courtyard" in second.toString())
            assertFalse(synopsis in second.toString())
            assertEquals("WORLD_REPEATED",assertFailsWith<Rejected> { e.rejectRepeatedWorld(e.operator,obj("setting" to synopsis),true) }.code)
        }
    }
    @Test fun draftsKeepPreferencesAndStayOutOfTheLibraryUntilConfirmed() {
        val requests = mutableListOf<Prompt>()
        val setting = "居民依靠公共花园中的水渠给街坊分配用水，每周都有人维护水闸。".repeat(35)
        val opening = "一位轮值的志愿者拿着手绘地图，敲门询问是否愿意去看新开放的花园。".repeat(8)
        var nextOutput = obj("title" to "共用花园", "setting" to setting, "opening" to opening)
        val model = object : Model {
            override fun call(profile: Profile, purpose: String, language: String, prompt: Prompt): Reply {
                requests.add(prompt)
                return Reply(nextOutput)
            }
        }
        var time = 1000L
        Engine(folder.root, secrets, model, now = { time }, random = { 0 }).use { e ->
            e.db.run("UPDATE model_profile SET active=0 WHERE active=1")
            e.db.run("INSERT INTO model_profile VALUES('test','CUSTOM','READY',1,'CHAT','http://127.0.0.1','test',NULL,'{}',1,1)")
            val preferences = WorldPreferences(WorldType.Fantasy, WorldMood.Warm, "希望有一间公共花园")
            val first = e.queueWorldDraft("zh-CN", e.operator, preferences)
            assertTrue(e.work())
            val completed = e.worldDraftJob(first, e.operator, "zh-CN")
            assertEquals("DONE", completed.s("state"))
            assertEquals(nextOutput, parse(completed.s("output_json")))
            assertTrue(e.db.rows("SELECT id FROM world_version").isEmpty())
            assertTrue(e.db.rows("SELECT id FROM room").isEmpty())
            val firstInput = requests.single().input
            assertEquals("奇幻与神话", firstInput.getValue("preferences").jsonObject.str("type"))
            assertEquals("温暖治愈", firstInput.getValue("preferences").jsonObject.str("mood"))
            val seeds = firstInput.getValue("storySeeds").jsonObject
            assertEquals(setOf("focus", "catalyst"), seeds.keys)
            assertContains(requests.single().system, "可自由取舍的灵感")
            assertContains(requests.single().system, "偏好优先")
            assertFailsWith<Rejected> { e.worldDraftJob(first, "other-player", "zh-CN") }

            nextOutput = obj("title" to "钟楼菜市", "setting" to setting.replace("花园", "菜市"), "opening" to opening)
            val rerun = e.queueWorldDraft("zh-CN", e.operator, preferences)
            assertTrue(e.work())
            val secondInput = requests.last().input
            assertNotEquals(firstInput.str("requestId"), secondInput.str("requestId"))
            assertEquals(firstInput["preferences"], secondInput["preferences"])
            for (fragment in listOf("avoidRecent", "共用花园", "给街坊分配用水", "一位轮值的志愿者")) {
                assertFalse(fragment in requests.last().messages().toString(), fragment)
            }
            assertEquals(preferences.prompt("zh-CN"), secondInput["preferences"])
            assertTrue(requests.last().history.isEmpty())
            assertTrue(requests.last().stable.isEmpty())
            for (key in seeds.keys) assertNotEquals(seeds[key], secondInput.getValue("storySeeds").jsonObject[key])

            // Changing place names alone should trigger a fresh attempt, not replace the preview.
            val duplicate = e.worldDraftJob(rerun, e.operator, "zh-CN")
            assertEquals("RETRY", duplicate.s("state"))
            assertEquals("WORLD_REPEATED", duplicate.s("error"))
            assertNull(duplicate["output_json"])
            time += 1000
            nextOutput = obj("title" to "花种的旅途",
                "setting" to "巡游的音乐家在各地的公共花园收集花种，每到春天，乐团便循着盛开的花朵重新相聚。".repeat(26),
                "opening" to "乐师正在收拾行李，刚到的旅人把几颗种子放在琴盒里，请他帮忙辨认。".repeat(8))
            assertTrue(e.work())
            assertEquals(3, requests.size)
            val retry = requests.last()
            assertEquals(secondInput["preferences"], retry.input["preferences"])
            assertNotEquals(secondInput["storySeeds"], retry.input["storySeeds"])
            assertFalse("钟楼菜市" in retry.messages().toString())
            assertFalse("给街坊分配用水" in retry.messages().toString())
            assertEquals("DONE", e.worldDraftJob(rerun, e.operator, "zh-CN").s("state"))
            assertEquals(nextOutput, parse(e.worldDraftJob(rerun, e.operator, "zh-CN").s("output_json")))
            val record = e.db.one("SELECT j.input_json,j.input_hash,m.input_hash AS manifest,m.bytes FROM model_job j JOIN context_manifest m ON j.id=m.job_id WHERE j.id=?", rerun)!!
            assertEquals(hash(canonical(parse(record.s("input_json")))), record.s("input_hash"))
            assertEquals(record.s("input_hash"), record.s("manifest"))
            assertEquals(JsonArray(retry.messages()).toString().toByteArray().size.toLong(), record.n("bytes"))
            assertEquals("WORLD_REPEATED", assertFailsWith<Rejected> {
                e.rejectRepeatedWorld(e.operator, nextOutput, true)
            }.code)
        }
    }

    @Test fun queuedJobsRotateInspirationAcrossRestartsAndKeepLanguagesSeparate() {
        val prefs = WorldPreferences()
        fun enqueueSeeds(engine: Engine, lang: String): JsonObject {
            val job = engine.queueWorldDraft(lang, engine.operator, prefs)
            val saved = parse(engine.db.one("SELECT input_json FROM model_job WHERE id=?", job)!!.s("input_json")).jsonObject
            return saved.getValue("current").jsonObject.getValue("storySeeds").jsonObject
        }
        fun open() = Engine(folder.root, secrets, FixtureModel(), random = { 0 })
        val previous = open().use { engine -> List(5) { enqueueSeeds(engine, "en") } }
        open().use { engine ->
            val six = previous + enqueueSeeds(engine, "en")
            for (key in listOf("focus", "catalyst")) assertEquals(6, six.map { it.str(key) }.distinct().size)
            assertEquals(randomStorySeeds("fr-FR") { 0 }, enqueueSeeds(engine, "fr-FR"))
        }
    }

    @Test fun upgradeRemovesLegacyReferencesBeforeSendingAndNetworkRetriesKeepTheSamePrompt() {
        val requests = mutableListOf<Prompt>()
        val offline = object : Model {
            override fun call(profile: Profile, purpose: String, language: String, prompt: Prompt): Reply {
                requests.add(prompt)
                throw java.io.IOException()
            }
        }
        var time = 1000L
        Engine(folder.root, secrets, offline, now = { time }).use { e ->
            val old = obj("draftOnly" to true, "worldOnly" to true, "preferences" to WorldPreferences(idea = "music").prompt("en"),
                "avoidRecent" to listOf(obj("title" to "Old draft", "premise" to "Secret premise")))
            val job = e.enqueue(null, "RANDOM_SETUP", id(), e.operator, 0, old, settingsLanguage = "en")
            e.db.run("UPDATE model_job SET prompt_ver='9' WHERE id=?", job)
            assertTrue(e.work())
            time += 1000
            assertTrue(e.work())
            assertEquals(2, requests.size)
            assertEquals(requests.first(), requests.last())
            assertFalse("avoidRecent" in requests.first().messages().toString())
            assertFalse("Secret premise" in requests.first().messages().toString())
            assertEquals(old["preferences"], requests.first().input["preferences"])
        }
    }

    @Test fun oldStarterWorldsStayInTheirRoomsButNotInTheWorldLibrary() {
        Engine(folder.root, secrets, FixtureModel()).use { e ->
            e.installLegacyScriptFixture()
            val room = e.db.tx {
                e.create(e.operator, obj("mode" to "SOLO", "capacity" to 1, "minStart" to 1, "storyLanguage" to "en",
                    "style" to "SCRIPT", "script" to "crossing-en", "policy" to obj()), "dock-en")
            }
            val userWorld = e.db.tx { e.publishWorld(e.operator, worldSpec("en", "My own world", "My background")) }
            val listed = e.command(e.operator, "world.library", obj("limit" to 64)).getValue("versions").jsonArray
            assertEquals(listOf(userWorld), listed.map { it.jsonObject.str("id") })
            assertEquals("crossing-en", e.requireRoom(room, e.operator).s("script_id"))
            assertEquals("The Last Crossing", e.world(room).getValue("preview").jsonObject.str("title"))
        }
    }
    @Test fun worldNameHintsSkipPartialWordsAndFindNamesInUnspacedText() {
        assertNull(worldMention("Joanna enters.", "Ann"))
        assertNotNull(worldMention("Joanna enters. ANN follows.", "Ann"))
        assertNotNull(worldMention("等阿伊莎开口。", "阿伊莎"))
        assertNull(worldMention("空白", " "))
    }

    @Test fun allStoryLanguagesHaveCompleteModelInstructions() {
        val tasks = listOf("RANDOM_SETUP", "CHARACTER_GENERATE", "REVIEW", "PLAN", "RESOLVE", "NARRATE", "EPILOGUE")
        val fragments = listOf("WORLD_PREFERENCES", "PLAYER_IDENTITY", "DRAW_TOOL", "HESITATION", "WAIT", "GRANTED", "MISSED")
        for ((code, _, instruction) in languages) {
            for (key in tasks + fragments) {
                val text = localizedPrompt(code, key)
                assertTrue(text.isNotBlank(), "$code $key")
                if (code != "en") assertNotEquals(localizedPrompt("en", key), text, "$code $key")
            }
            for (task in tasks) {
                val prompt = compilePrompt(task, code, "", obj("preferences" to WorldPreferences().prompt(code)))
                assertContains(prompt.system, instruction)
                if (task == "RANDOM_SETUP") {
                    assertContains(prompt.system, localizedPrompt(code, "WORLD_PREFERENCES"))
                    assertContains(prompt.system, "current.storySeeds.catalyst")
                    assertFalse("avoidRecent" in prompt.system)
                }
                if (task == "CHARACTER_GENERATE") assertContains(prompt.system, "current.avoidNames")
                if (task == "REVIEW") InputMode.entries.forEach { assertContains(prompt.system, it.name) }
                if (task == "NARRATE") assertContains(prompt.system, "current.privateThought")
                if (code != "en") {
                    assertFalse("Treat current.storySeeds as optional inspiration" in prompt.system)
                    assertFalse("Do not repeat names" in prompt.system)
                }
            }
            for (index in 0 until 12) {
                val focus = randomStorySeeds(code) { index % it }.str("focus")
                assertTrue(focus.isNotBlank())
                if (code != "en") assertNotEquals(randomStorySeeds("en") { index % it }.str("focus"), focus)
            }
            val catalysts = List(8) { index -> randomStorySeeds(code) { index }.str("catalyst") }
            assertEquals(8, catalysts.distinct().size)
            assertTrue(catalysts.all { it.isNotBlank() })
            if (code != "en") catalysts.forEach { assertFalse(it in List(8) { i -> localizedPrompt("en", "CATALYST_${i + 1}") }) }
        }
    }

    @Test fun worldLengthAndAllOutputLanguagesAreEnforced() {
        for (language in languages) {
            Contract.validate("StoryLanguage",json(language.code))
            val prompt = compilePrompt("RANDOM_SETUP",language.code,"",obj())
            assertTrue(storyLanguageInstruction(language.code) in prompt.system)
            assertEquals("WORLD_TOO_SHORT",assertFailsWith<Rejected> {
                randomWorldSpec(language.code,obj("title" to "World","setting" to "Short synopsis","opening" to "Start"),0,false,true)
            }.code)
            val setting = if (language.code in setOf("zh-CN","zh-TW","ja-JP","ko-KR")) "完整的世界背景。".repeat(110) else "A familiar district connects the townspeople through shared gardens. ".repeat(65)
            val spec = randomWorldSpec(language.code,obj("title" to "World","setting" to setting,"opening" to "An approachable person unfolds a map of the nearby streets. ".repeat(6)),0,false,true)
            Contract.validate("WorldSpec",spec)
            assertTrue(spec.getValue("roles").jsonArray.isEmpty())
        }
    }
    @Test fun oldDatabaseUpgradesWithoutLosingWorldsAndAcceptsNewLanguages() {
        val file = File(folder.root,"host.sqlite")
        BundledSQLiteDriver().open(file.absolutePath).use { connection ->
            for (migration in listOf("host_v1.sql","host_v2.sql")) {
                val sql = StringBuilder()
                for (line in resource(migration).lines()) {
                    if (line.trim().isBlank() || line.trim().startsWith("--")) continue
                    sql.appendLine(line)
                    if (line.trim().endsWith(';')) { connection.prepare(sql.toString()).use { it.step() }; sql.clear() }
                }
            }
            connection.prepare("INSERT INTO principal VALUES('previous','Previous',1)").use { it.step() }
            connection.prepare("INSERT INTO source_asset VALUES('old-source','previous','MANUAL',NULL,'AUTHOR',1)").use { it.step() }
            val saved = worldSpec("en","Old saved world","An established background")
            connection.prepare("INSERT INTO world_version VALUES('old-world','old-world',1,'previous','old-source',?,'en',?,?,1)").use {
                it.bindText(1,hash(canonical(saved))); it.bindText(2,saved.toString()); it.bindText(3,saved.getValue("preview").toString()); it.step()
            }
            connection.prepare("INSERT INTO world_shelf VALUES('previous','old-world',0)").use { it.step() }
        }
        Engine(folder.root,secrets).use { e ->
            assertNotNull(e.db.one("SELECT id FROM principal WHERE id='previous'"))
            assertEquals("Old saved world",parse(e.db.one("SELECT preview FROM world_version WHERE id='old-world'")!!.s("preview")).jsonObject.str("title"))
            assertNotNull(e.db.one("SELECT world_id FROM world_shelf WHERE world_id='old-world'"))
            assertEquals(3,e.db.one("PRAGMA user_version")!!.values.first()!!.toInt())
            for (language in languages) {
                val w=e.db.tx { e.publishWorld(e.operator,worldSpec(language.code,"World", "Background")) }
                val b=obj("mode" to "SOLO","capacity" to 1,"minStart" to 1,"storyLanguage" to language.code,"policy" to obj())
                e.db.tx { e.create(e.operator,b,w) }
            }
            assertTrue(e.db.rows("PRAGMA foreign_key_check").isEmpty())
        }
        Database(File(folder.root,"client.sqlite"),"client_v1.sql").use { db ->
            for (language in languages) db.run("INSERT OR REPLACE INTO client_preference VALUES(1,?)",language.code)
            assertEquals("de-DE",db.one("SELECT ui_locale FROM client_preference")!!.s("ui_locale"))
        }
    }
}
