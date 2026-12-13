package story.runtime

import kotlinx.serialization.json.*
import org.junit.*
import org.junit.rules.TemporaryFolder
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFails
import kotlin.test.assertNotNull
import kotlin.test.fail
import story.agent.*
import story.connect.*
import story.contracts.*
import story.domain.*
import java.net.InetAddress

class StoryTest {
    @get:Rule val folder=TemporaryFolder()
    val secrets=object:Secrets{private val data=mutableMapOf<String,String>();override fun get(name:String)=data[name];override fun put(name:String,value:String){data[name]=value}}
    var time=100000L
    lateinit var e:Engine
    lateinit var a:String
    lateinit var b:String
    lateinit var room:String
    val policy=obj("midJoin" to "CLOSED","chatRetention" to "LIVE","backupAllowed" to false,"publicExport" to true,"policyVersion" to 1,"inference" to "CONFIGURED")
    fun createEngine()=Engine(folder.root,secrets,model=FixtureModel(),now={time},random={0}).also { it.installLegacyScriptFixture() }
    @Before fun init(){e=createEngine();a=e.operator;b=id();e.db.run("INSERT INTO principal VALUES(?,?,?)",b,"Guest",time)}
    @After fun close(){e.close()}
    fun setup(timed:Boolean=false) {
        room=e.command(a,"room.create",obj("world" to "dock-en","mode" to "MULTI","style" to "COOP","capacity" to 2,"minStart" to 2,"storyLanguage" to "en","limitMs" to if(timed)60000 else null,"policy" to policy)).str("room")
        e.db.tx{e.bindMember(room,b,false)}
        listOf(a,b).forEachIndexed {i,p->
            val d=e.command(p,"character.prepare",obj("room" to room,"source" to "CUSTOM","revision" to 0,"card" to card("Reader "+i,"Archivist"))).str("draft")
            e.command(p,"character.confirm",obj("draft" to d,"revision" to 1))
        }
        val lobby=e.command(a,"lobby.read",obj("room" to room))
        e.command(a,"room.start",obj("room" to room,"revision" to lobby.num("revision")))
    }
    fun view(p:String)=e.command(p,"room.sync",obj("room" to room,"limit" to 16)).getValue("snapshot").jsonObject
    fun point(p:String)=view(p).getValue("point").jsonObject
    fun body(p:String,text:String):JsonObject {
        val x=point(p)
        return obj("point" to x.str("id"),"revision" to x.num("revision")+1,"controlRev" to x.num("controlRev"),"submission" to id(),"window" to x.num("window"),"text" to text,"ticket" to x.str("ticket"),"sentMs" to 100)
    }
    fun submit(p:String,text:String)=e.command(p,"action.submit",body(p,text))
    fun hesitate(p:String){val x=point(p);e.command(p,"action.hesitate",obj("point" to x.str("id"),"revision" to x.num("revision")+1,"controlRev" to x.num("controlRev")))}
    fun drain(players: List<String> = listOf(a, b)) {
        repeat(50) {
            if (!e.work()) return
            time += 1500
            e.db.tx { players.forEach { e.touch(room, it) } }
        }
        fail("Queue did not drain")
    }
    @Test fun privacyAndVote(){
        setup()
        assertTrue("7314" in view(a).toString());assertFalse("7314" in view(b).toString())
        submit(a,"I offer to share my code");submit(b,"I use their code");drain()
        assertEquals("REWRITE",point(b).str("status"))
        submit(b,"I try 7314");drain()
        assertTrue("clicks open" in view(b).toString())
        val current=view(a)
        val vote=e.command(a,"ending.propose",obj("room" to room,"visibleSeq" to current.num("visibleSeq"))).str("request")
        submit(b,"I inspect the seal")
        assertFailsWith<Rejected>{e.command(b,"ending.vote",obj("request" to vote,"agree" to true))}
        drain()
        val vote2=e.command(a,"ending.propose",obj("room" to room,"visibleSeq" to current.num("visibleSeq"))).str("request")
        e.command(b,"ending.vote",obj("request" to vote2,"agree" to true));drain()
        assertEquals("COMPLETED",view(b).str("lifecycle"))
        assertEquals(1,e.db.rows("SELECT * FROM ending").size)
        assertFalse("pencilled" in e.command(b,"story.page",obj("room" to room,"limit" to 32)).toString())
    }
    @Test fun reservedDeadlineAndIdempotence(){
        setup(true);val old=view(a).str("activeRoundId")
        val body=body(b,"I try 1111");val begin=JsonObject(body.filterKeys{it!="text"}+("hash" to json(hash(body.str("text")))))
        time+=58800;e.db.tx{e.touch(room,a);e.touch(room,b)}
        e.command(b,"action.begin",begin);time+=200
        val rid=id();val close=obj("round" to old)
        e.command(a,"round.closeSubmissions",close,rid)
        time+=1999;e.command(b,"action.submit",body);drain()
        assertTrue("bolt stays put" in view(b).toString())
        assertEquals(1,e.db.rows("SELECT * FROM action_input WHERE source='HESITATION'").size)
        assertEquals("true",e.command(a,"round.closeSubmissions",close,rid).str("closed"))
        assertEquals("STALE",assertFailsWith<Rejected>{e.command(a,"round.closeSubmissions",close)}.code)
        assertFalse(view(a).flag("submissionsClosed"))
    }
    @Test fun deadlineEqualityAndPause(){
        setup(true);val v=view(a);val bdy=body(b,"I try 7314")
        e.command(b,"action.begin",JsonObject(bdy.filterKeys{it!="text"}+("hash" to json(hash(bdy.str("text"))))))
        e.command(a,"round.closeSubmissions",obj("round" to v.str("activeRoundId")));time+=2000
        assertFailsWith<Rejected>{e.command(b,"action.submit",bdy)}
        e.db.tx{e.clock(room)};drain()
        assertEquals(2,e.db.rows("SELECT id FROM action_input WHERE source='HESITATION'").size)
        assertTrue(e.db.rows("SELECT id FROM model_job WHERE purpose='REVIEW'").isEmpty())
        time+=600000;e.db.tx{e.clock(room)}
        assertEquals("EMPTY",e.requireRoom(room,a)["pause"]);val x=point(a);assertTrue(x.num("remainingMs")>0)
    }
    @Test fun stableDrawAcrossRestart(){
        setup();submit(a,"I want the last berth");submit(b,"I board the boat")
        while(e.db.rows("SELECT id FROM random_check").isEmpty())assertTrue(e.work())
        e.close();e=createEngine();view(a);view(b);drain()
        assertEquals(2,e.db.rows("SELECT id FROM random_check").size)
        assertEquals(2,e.db.rows("SELECT id FROM story_event").size)
        assertTrue("final berth" in (view(a).toString()+view(b).toString()))
        assertEquals(0,e.db.rows("PRAGMA foreign_key_check").size)
    }
    @Test fun panicDoesNotSeeWorldSecret(){
        setup();hesitate(a);submit(b,"I wonder where to go")
        val review=e.db.one("SELECT input_json FROM model_job WHERE purpose='REVIEW'")!!.s("input_json")
        assertFalse("7314" in review);assertFalse("hesitates" in review)
        assertEquals("ACCESS_DENIED",assertFailsWith<Rejected>{e.command(b,"random.draw",obj("plan" to "plan","conflict" to "first"))}.code)
    }
    private fun generateAndConfirm(player: String) {
        val req = obj("room" to room, "source" to "RANDOM", "revision" to 0)
        val draft = e.command(player, "character.prepare", req).str("draft")
        assertEquals(draft, e.command(player, "character.prepare", req).str("draft"))
        val read = obj("draft" to draft)
        assertEquals("PENDING", e.command(player, "character.readDraft", read).str("review"))
        assertFailsWith<Rejected> { e.command(if (player == a) b else a, "character.readDraft", read) }
        assertFailsWith<Rejected> { e.command(player, "character.confirm", obj("draft" to draft, "revision" to 0)) }
        assertTrue(e.work())
        val result = e.command(player, "character.readDraft", read)
        assertEquals("PASS", result.str("review"))
        assertEquals(JsonNull, view(player)["current"])
        e.command(player, "character.confirm", obj("draft" to draft, "revision" to result.num("revision")))
    }

    @Test fun worldCharactersKeepTheirOwnViewpointAndUnspokenReactionsStayPrivate() {
        val pause = "我不知道该怎么开口"
        val spoken = "“$pause”"
        val thought = "我怀疑那封信里藏着密码 7314"
        val mixed = "我不知道该怎么开口，便把信递给她。"
        val fixture = FixtureModel()
        val model = object : Model {
            override fun call(profile: Profile, purpose: String, language: String, prompt: Prompt): Reply {
                if (purpose != "REVIEW") return fixture.call(profile, purpose, language, prompt)
                val mode = when (prompt.input.str("text")) {
                    pause -> "SILENCE"
                    spoken -> "SPEECH"
                    thought -> "THOUGHT"
                    mixed -> "MIXED"
                    else -> error("Unexpected input")
                }
                return Reply(obj("pass" to true, "mode" to mode))
            }
        }
        e.close()
        e = Engine(folder.root, secrets, model, now = { time })
        val world = e.publishWorld(a, worldSpec("zh-CN", "驿站", "阿伊莎是驿站的主人。", "林简把信放在桌上，等阿伊莎开口。"))
        room = e.command(a, "room.create", obj("world" to world, "mode" to "MULTI", "capacity" to 2,
            "minStart" to 2, "style" to "COOP", "limitMs" to null, "storyLanguage" to "zh-CN", "policy" to policy)).str("room")
        e.db.tx { e.bindMember(room, b, false) }
        fun bind(player: String, name: String) {
            val draft = e.command(player, "character.prepare", obj("room" to room, "source" to "CUSTOM",
                "revision" to 0, "card" to card(name, ""))).str("draft")
            e.command(player, "character.confirm", obj("draft" to draft, "revision" to 1))
        }
        generateAndConfirm(a)
        assertEquals("CHARACTER_TAKEN", assertFailsWith<Rejected> { bind(b, " 林简 ") }.code)
        bind(b, "阿伊莎")
        e.command(a, "room.start", obj("room" to room, "revision" to e.requireRoom(room, a).n("revision")))
        fun latest(task: String, player: String? = null): JsonObject {
            val row = e.db.one("""SELECT input_json FROM model_job WHERE room_id=? AND purpose=?
                AND requester_id IS ? ORDER BY rowid DESC LIMIT 1""", room, task, player)!!
            return parse(row.s("input_json")).jsonObject
        }
        fun narration(player: String) = latest("NARRATE", player).getValue("current").jsonObject
        submit(a, thought)
        submit(b, pause)
        drain()
        for ((player, name) in listOf(a to "林简", b to "阿伊莎")) {
            for (task in listOf("REVIEW", "NARRATE")) {
                val job = latest(task, player)
                assertTrue(localizedPrompt("zh-CN", "PLAYER_IDENTITY") in job.str("system"))
                val input = job.getValue("current").jsonObject
                assertEquals(name, input.getValue("card").jsonObject.str("name"))
                assertTrue(name in input.str("worldMention"))
                assertEquals(narration(player).str("actor"), input.str("actor"))
            }
        }
        assertEquals(thought, narration(a).str("privateThought"))
        assertEquals("SILENCE", narration(b).str("mode"))
        assertTrue(narration(b).flag("hesitated"))
        for (job in listOf(latest("PLAN"), latest("RESOLVE"), latest("NARRATE", b))) {
            assertFalse(thought in job.toString())
            assertFalse(pause in job.toString())
        }
        submit(a, mixed)
        submit(b, spoken)
        drain()
        assertEquals(mixed, narration(a).str("intent"))
        assertEquals("MIXED", narration(a).str("mode"))
        assertEquals(spoken, narration(b).str("intent"))
        assertEquals("SPEECH", narration(b).str("mode"))
        assertFalse(narration(b).flag("hesitated"))
        val vote = e.command(a,"ending.propose",obj("room" to room,"visibleSeq" to view(a).num("visibleSeq"))).str("request")
        e.command(b,"ending.vote",obj("request" to vote,"agree" to true))
        drain()
        assertEquals(narration(a).str("actor"), latest("EPILOGUE", a).getValue("current").jsonObject.str("actor"))
    }

    @Test fun frenchRoomKeepsHostLanguageAcrossMultilingualTurns() {
        val preferences = WorldPreferences(WorldType.Travel, WorldMood.Warm, "群岛")
        val draft = e.queueWorldDraft("fr-FR", a, preferences)
        assertTrue(e.work())
        val input = parse(e.db.one("SELECT input_json FROM model_job WHERE id=?", draft)!!.s("input_json")).jsonObject
        val current = input.getValue("current").jsonObject
        assertEquals("Voyage et aventure", current.getValue("preferences").jsonObject.str("type"))
        assertEquals("群岛", current.getValue("preferences").jsonObject.str("idea"))
        assertTrue("une occasion" in current.getValue("storySeeds").jsonObject.str("focus"))
        assertTrue("Crée un monde" in input.str("system"))

        val world = e.publishWorld(a, worldSpec("fr-FR", "Les îles", "Un seul billet reste disponible."))
        room = e.command(a, "room.create", obj("world" to world, "mode" to "MULTI", "capacity" to 2,
            "minStart" to 2, "style" to "COOP", "limitMs" to null, "storyLanguage" to "fr-FR", "policy" to policy)).str("room")
        e.db.tx { e.bindMember(room, b, false) }
        generateAndConfirm(a)
        generateAndConfirm(b)
        val second = e.db.one("SELECT input_json FROM model_job WHERE purpose='CHARACTER_GENERATE' AND requester_id=?", b)!!
        val avoidNames = parse(second.s("input_json")).jsonObject.getValue("current").jsonObject.getValue("avoidNames").jsonArray
        assertTrue(view(a).getValue("current").jsonObject.getValue("name") in avoidNames)
        e.command(a, "room.start", obj("room" to room, "revision" to e.requireRoom(room, a).n("revision")))
        submit(a, "我要上船")
        submit(b, "I board the boat")
        drain()
        val outcomes = e.db.rows("SELECT input_json FROM model_job WHERE purpose='NARRATE'").map {
            parse(it.s("input_json")).jsonObject.getValue("current").jsonObject.str("outcome")
        }
        assertEquals(setOf("GRANTED", "MISSED").map { localizedPrompt("fr-FR", it) }.toSet(), outcomes.toSet())
        hesitate(a)
        submit(b, "J’attends.")
        drain()
        val vote = e.command(a, "ending.propose", obj("room" to room, "visibleSeq" to view(a).num("visibleSeq"))).str("request")
        e.command(b, "ending.vote", obj("request" to vote, "agree" to true))
        drain()
        val jobs = e.db.rows("SELECT purpose,prompt_locale,output_language,input_json FROM model_job WHERE room_id=?", room)
        assertEquals(setOf("CHARACTER_GENERATE", "REVIEW", "PLAN", "RESOLVE", "NARRATE", "EPILOGUE"), jobs.map { it.s("purpose") }.toSet())
        assertTrue(jobs.any { it.s("purpose") == "NARRATE" && "Le personnage hésite" in it.s("input_json") })
        for (job in jobs) {
            assertEquals("fr-FR", job.s("prompt_locale"))
            assertEquals("fr-FR", job.s("output_language"))
            assertTrue("en français" in parse(job.s("input_json")).jsonObject.str("system"))
        }
    }

    @Test fun randomRoomAndLanguage(){
        val req=obj("mode" to "SOLO","capacity" to 1,"minStart" to 1,"limitMs" to null,"policy" to policy,"storyLanguage" to "en")
        val launch=e.command(a,"room.randomCreate",req).str("launch")
        assertTrue(e.work())
        room=e.command(a,"room.randomStatus",obj("launch" to launch)).getValue("launches").jsonArray.single().jsonObject.str("room")
        assertEquals("LOBBY", view(a).str("lifecycle"))
        assertTrue(e.world(room).getValue("roles").jsonArray.isEmpty())
        generateAndConfirm(a)
        val lobby = e.command(a,"lobby.read",obj("room" to room))
        e.command(a,"room.start",obj("room" to room,"revision" to lobby.num("revision")))
        val snapshot = view(a)
        val character = snapshot.getValue("current").jsonObject
        assertEquals("Mara", character.str("name"))
        assertTrue("two sources" in character.str("background"))
        assertEquals(2, character.getValue("traits").jsonArray.size)
        val opening = snapshot.getValue("pieces").jsonArray.map { it.jsonObject }
        assertEquals(listOf("BROADCAST", "PRIVATE"), opening.map { it.str("kind") })
        assertTrue("storm destroyed the old quay" in opening.first().str("text"))
        assertTrue("17 East Ferry Street" in opening.last().str("text"))
        assertTrue("chalks" in opening.last().str("text"))
        assertEquals("OPEN", point(a).str("status"))
        submit(a, "I ask the ferryman which landing is closest to East Ferry Street.")
        val input = parse(e.db.one("SELECT input_json FROM model_job WHERE purpose='REVIEW'")!!.s("input_json")).jsonObject
        assertEquals(character.str("background"), input.getValue("current").jsonObject.getValue("card").jsonObject.str("background"))
        assertTrue("17 East Ferry Street" in input.getValue("history").toString())
        drain(listOf(a))
        assertTrue(snapshot.str("activeRoundId") != view(a).str("activeRoundId"))
        assertEquals("OPEN", point(a).str("status"))
        assertFailsWith<Rejected>{e.command(a,"room.create",JsonObject(req+obj("style" to "COOP","world" to "dock-zh-CN")))}
    }
    @Test fun randomPartySharesOpeningAndKeepsPersonalBackgroundsSeparate() {
        val req = obj("mode" to "MULTI", "capacity" to 4, "minStart" to 2, "limitMs" to null,
            "policy" to policy, "storyLanguage" to "zh-CN")
        val launch = e.command(a, "room.randomCreate", req).str("launch")
        assertTrue(e.work())
        room = e.command(a, "room.randomStatus", obj("launch" to launch)).getValue("launches").jsonArray.single().jsonObject.str("room")
        val players = listOf(a, b) + List(2) { id().also { e.db.run("INSERT INTO principal VALUES(?,?,?)", it, "Guest", time) } }
        e.db.tx { players.drop(1).forEach { e.bindMember(room, it, false) } }
        players.forEachIndexed { i, player ->
            generateAndConfirm(player)
            if (i < 3) {
                val waiting = e.command(a, "lobby.read", obj("room" to room))
                assertFalse(waiting.flag("canStart"))
                assertFailsWith<Rejected> { e.command(a,"room.start",obj("room" to room,"revision" to waiting.num("revision"))) }
            }
        }
        val profiles = players.map { view(it).getValue("current").jsonObject }
        assertEquals(listOf("闻舟", "迟夏", "林苇", "陈砚"), profiles.map { it.str("name") })
        val lobby = e.command(a, "lobby.read", obj("room" to room))
        e.command(a, "room.start", obj("room" to room, "revision" to lobby.num("revision")))
        val guest = view(b)
        assertEquals(profiles[1], guest.getValue("current"))
        assertFalse(profiles[0].str("background") in guest.toString())
        assertEquals(view(a).getValue("pieces").jsonArray.map { it.jsonObject.str("text") },
            guest.getValue("pieces").jsonArray.map { it.jsonObject.str("text") })
        assertTrue("旧登记簿" in guest.getValue("pieces").toString())
    }

    @Test fun worldCanBePublishedWithoutRoomAndReusedByDifferentCasts() {
        val world = id()
        e.enqueue(null, "RANDOM_SETUP", world, a, 0, obj("standalone" to true, "worldOnly" to true, "sample" to 1), settingsLanguage = "en")
        assertTrue(e.work())
        assertTrue(e.db.rows("SELECT id FROM room").isEmpty())
        assertTrue(e.command(a, "world.library", obj("limit" to 64)).toString().contains(world))
        repeat(2) { i ->
            room = e.command(a, "room.create", obj("world" to world, "mode" to "SOLO","capacity" to 1,"minStart" to 1,
                "style" to "COOP","storyLanguage" to "en","limitMs" to null,"policy" to policy)).str("room")
            val draft = e.command(a,"character.prepare",obj("room" to room,"source" to "CUSTOM",
                "card" to card("Player $i","I look after the rooftop garden."),"revision" to 0))
            e.command(a,"character.confirm",obj("draft" to draft.str("draft"),"revision" to 1))
            assertEquals("Player $i", view(a).getValue("current").jsonObject.str("name"))
        }
    }

    @Test fun queuedLegacyLaunchStillOpensWithItsOriginalCast() {
        val req = obj("mode" to "SOLO","capacity" to 1,"minStart" to 1,"limitMs" to null,"policy" to policy,"storyLanguage" to "en")
        val launch = id()
        val job = e.enqueue(null, "RANDOM_SETUP", launch, a, 0, req, settingsLanguage = "en")
        e.db.run("UPDATE model_job SET prompt_ver='3' WHERE id=?", job)
        e.db.run("INSERT INTO random_launch VALUES(?,?,?,?,1,?,NULL,?)", launch,a,req,hash(launch),job,time)
        assertTrue(e.work())
        room = e.command(a,"room.randomStatus",obj("launch" to launch)).getValue("launches").jsonArray.single().jsonObject.str("room")
        assertEquals("RUNNING",view(a).str("lifecycle"))
        assertEquals("Mara",view(a).getValue("current").jsonObject.str("name"))
    }

    @Test fun namesOnlyReplyIsValidOnlyForLegacyPrompts() {
        val oldReply = obj("title" to "Old world", "setting" to "At low tide, a letter arrives.", "names" to listOf("Mara"))
        assertFailsWith<Rejected> { randomWorldSpec("en", oldReply, 1, legacyPrompt = false) }
        val oldWorld = randomWorldSpec("en", oldReply, 1, legacyPrompt = true)
        Contract.validate("WorldSpec", oldWorld)
        assertEquals(1, oldWorld.getValue("anchor").jsonObject.getValue("established").jsonArray.size)
    }
    @Test fun randomSamplesHaveDifferentSettingsAndCompleteCastsInBothLanguages() {
        for (language in listOf("zh-CN", "en")) {
            val worlds = (0..2).map { variant ->
                randomWorldSpec(language, sampleRandomSetup(language, 4, variant), 4, legacyPrompt = false)
            }
            assertEquals(3, worlds.map { it.getValue("preview").jsonObject.str("title") }.distinct().size)
            assertTrue(worlds.all { it.getValue("roles").jsonArray.size == 4 })
            assertEquals(setOf("focus", "catalyst"), randomStorySeeds(language) { 0 }.keys)
            assertTrue(randomStorySeeds(language) { 0 } != randomStorySeeds(language) { it - 1 })
        }
    }
    @Test fun longHistoryRemainsScopedAndBounded(){
        setup()
        val opening=e.db.one("SELECT id FROM game_round WHERE room_id=? AND kind='OPENING'",room)!!.s("id")
        e.db.tx {
            for(i in 2..1001){
                // Independent immutable publication key for each artificial chapter.
                val rid=id()
                e.db.run("INSERT INTO game_round(id,room_id,number,kind,state,base_seq,grace_ms,commit_seq) VALUES(?,?,?,'AUTO','PUBLISHED',?,2000,?)",rid,room,i+1,i-1,i)
                val scene="The archive clerk counts receipts. ".repeat(20)
                e.publication(room,rid,i.toLong(),b,"PRIVATE",if(i==15)"winter-solstice promise, ticket 130" else scene)
                if(i==18)e.publication(room,rid,i.toLong(),a,"PRIVATE","winter-solstice PRIVATE-SEAT-A")
                e.compact(room,b,i.toLong(),i.toLong())
            }
        }
        assertTrue(opening.isNotBlank())
        val memory=e.recall(room,b,1001,"winter-solstice promise")
        val prompt=compilePrompt("REVIEW","en","The archive",obj("text" to "I collect on the winter-solstice promise"),memory)
        assertTrue(prompt.history.any {"ticket 130" in it.body})
        assertFalse("PRIVATE-SEAT-A" in JsonArray(prompt.messages()).toString())
        assertTrue(JsonArray(prompt.messages()).toString().toByteArray().size<=24000)
        assertTrue(e.db.rows("SELECT id FROM memory_digest").isNotEmpty())
    }
    @Test fun deterministicScriptBranches(){
        for(code in listOf("7314","1111")){
            val req=obj("world" to "dock-en","script" to "crossing-en","mode" to "SOLO","style" to "SCRIPT","capacity" to 1,"minStart" to 1,"storyLanguage" to "en","limitMs" to null,"policy" to policy)
            room=e.command(a,"room.create",req).str("room")
            val d=e.command(a,"character.prepare",obj("room" to room,"source" to "CUSTOM","revision" to 0,"card" to card("Mara","Archivist")))
            e.command(a,"character.confirm",obj("draft" to d.str("draft"),"revision" to 1))
            e.command(a,"room.start",obj("room" to room,"revision" to e.requireRoom(room,a).n("revision")))
            submit(a,"I try "+code)
            repeat(12){e.work()}
            val v=view(a);assertTrue(v.flag("endingSuggested"));assertNotNull(v["point"])
            e.command(a,"ending.propose",obj("room" to room,"visibleSeq" to v.num("visibleSeq")))
            repeat(4){e.work()}
            val ending=e.db.one("SELECT s.rule_key FROM ending e JOIN script_rule s ON e.rule_id=s.id WHERE e.room_id=?",room)
            assertEquals(if(code=="7314")"open" else "miss",ending?.get("rule_key"))
        }
    }
    @Test fun loopbackTlsAndIdentity(){
        val req=obj("world" to "dock-en","mode" to "MULTI","style" to "COOP","capacity" to 4,"minStart" to 2,"storyLanguage" to "en","limitMs" to null,"policy" to policy)
        room=e.command(a,"room.create",req).str("room")
        LanHost(e,InetAddress.getByName("127.0.0.1")).use {host->
            val inv=host.invite(a,room)
            assertEquals(inv,Invitation.parse(inv.toString()))
            val peer=Peer(inv);val info=peer.call("invite.preview",obj("inviteToken" to inv.token))
            assertEquals(room,info.str("room"))
            assertFails{Peer(inv.copy(pin="0".repeat(64))).call("invite.preview",obj("inviteToken" to inv.token))}
            val cmd=obj("inviteToken" to inv.token,"nickname" to "Guest","policyVersion" to 1,"allowPrivateBackup" to false,"acceptInferenceVersion" to 1,"storyLanguage" to "en")
            val rid=id();val auth=peer.call("auth.join",cmd,rid);assertEquals(auth,peer.call("auth.join",cmd,rid))
            peer.credential=auth.str("credential");assertEquals(2,peer.call("lobby.read",obj("room" to room)).getValue("members").jsonArray.size)
        }
    }
}
