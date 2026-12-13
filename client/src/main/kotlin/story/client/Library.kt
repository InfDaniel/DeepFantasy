package story.client

import kotlinx.serialization.json.*
import story.agent.*
import story.connect.*
import story.contracts.*
import story.domain.*
import story.runtime.*
import java.io.*
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.zip.*

private const val FirstRunGuideKey = "first-run-guide"

interface Platform {
    val secrets: Secrets
    val data: File
    val exports: File
    fun importText(done: (String?)->Unit)
    fun chooseDirectory(done: (File?)->Unit)
    fun openDirectory(directory: File): Boolean = false
    fun copy(text: String)
    fun save(name: String,data: ByteArray,done: (String)->Unit)
    fun pdf(title: String,paragraphs: List<String>): ByteArray
}

class Library(val platform: Platform) : Closeable {
    private val existingInstall = platform.secrets.get("local-principal") != null
    val directory=activeDirectory(platform.data,platform.secrets)
    val engine=Engine(directory,platform.secrets)
    val cache=Database(File(directory,"client.sqlite"),"client_v1.sql")
    private val worker=Executors.newSingleThreadScheduledExecutor()
    private val clock=Executors.newSingleThreadScheduledExecutor()
    private var network: LanHost?=null
    var peer: Peer?=null
    var principal=engine.operator
    val deployment get()=peer?.invite?.pin ?: "local"
    @Volatile var workerError: String?=null
    init {
        if (platform.secrets.get(FirstRunGuideKey) == null) {
            platform.secrets.put(FirstRunGuideKey, if (existingInstall) "done" else "pending")
        }
        cache.run("""CREATE TABLE IF NOT EXISTS shelf_visit (
            deployment TEXT NOT NULL, principal TEXT NOT NULL, room TEXT NOT NULL,
            opened_ms INTEGER NOT NULL, PRIMARY KEY(deployment,principal,room)
        ) STRICT""")
        cache.run("CREATE TABLE IF NOT EXISTS character_editor(cache_key TEXT PRIMARY KEY, contents TEXT NOT NULL) STRICT")
        cache.run("CREATE TABLE IF NOT EXISTS world_editor(language TEXT PRIMARY KEY, contents TEXT NOT NULL) STRICT")
        worker.scheduleWithFixedDelay({runCatching { engine.work() }.onFailure {workerError=it.javaClass.simpleName}},0,100,TimeUnit.MILLISECONDS)
        clock.scheduleWithFixedDelay({runCatching { engine.db.tx { engine.db.rows("SELECT id FROM room WHERE lifecycle IN ('RUNNING','SEALED') AND pause IS NULL").forEach {engine.clock(it.s("id"))} } }.onFailure {workerError=it.javaClass.simpleName}},1,1,TimeUnit.SECONDS)
    }
    fun call(name: String,b: JsonObject,request: String=id()) = peer?.call(name,b,request) ?: engine.command(principal,name,b,request,true)
    fun home() {peer=null;principal=engine.operator}
    fun locale()=cache.one("SELECT ui_locale FROM client_preference")?.s("ui_locale") ?: "zh-CN"
    fun locale(language: String)=cache.run("INSERT OR REPLACE INTO client_preference VALUES(1,?)",language)
    fun needsFirstRunGuide() = platform.secrets.get(FirstRunGuideKey) == "pending"
    fun completeFirstRunGuide() = platform.secrets.put(FirstRunGuideKey, "done")
    fun listRooms(): List<JsonObject> = buildList {
        var after: String? = null
        do {
            val request = if (after == null) obj("limit" to 64) else obj("limit" to 64, "after" to after)
            val page = call("room.list", request).getValue("rooms").jsonArray.map { it.jsonObject }
            addAll(page)
            if (page.size < 64) break
            val next = page.last().str("id")
            checkGame(after == null || next > after)
            after = next
        } while (true)
    }
    fun recordShelfVisit(room: String) = cache.run("""
        INSERT INTO shelf_visit VALUES(?,?,?,?)
        ON CONFLICT(deployment,principal,room) DO UPDATE SET opened_ms=excluded.opened_ms
    """.trimIndent(), deployment, principal, room, System.currentTimeMillis())

    fun shelfVisits(): Map<String, Long> = cache.rows(
        "SELECT room,opened_ms FROM shelf_visit WHERE deployment=? AND principal=?", deployment, principal
    ).associate { it.s("room") to it.n("opened_ms") }
    fun worlds(l: String,shelf: String="ACTIVE"): List<JsonObject> = buildList {
        var after: String? = null
        do {
            val page = call("world.library", obj("limit" to 64, "storyLanguage" to l, "shelf" to shelf, "after" to after))
                .getValue("versions").jsonArray.map { it.jsonObject }
            addAll(page)
            after = page.lastOrNull()?.str("id")
        } while (page.size == 64)
    }
    fun create(world: String?,l: String,cap: Int,limit: Long?,script: String?=null): String {
        val b = roomSettings(l, cap, limit)
        return if(world==null) "launch/"+call("room.randomCreate",b).str("launch") else call("room.create",JsonObject(b+obj("world" to world,"style" to if(script==null)"COOP" else "SCRIPT","script" to script))).str("room")
    }
    private fun roomSettings(language: String, capacity: Int, limit: Long?) =
        obj("mode" to if (capacity == 1) "SOLO" else "MULTI", "capacity" to capacity,
            "minStart" to if (capacity == 1) 1 else 2, "storyLanguage" to language, "limitMs" to limit,
            "policy" to obj("midJoin" to "CLOSED", "chatRetention" to "LIVE", "backupAllowed" to false,
                "publicExport" to true, "policyVersion" to 1, "inference" to "CONFIGURED"))

    fun generateWorldDraft(language: String, preferences: WorldPreferences): String {
        checkGame(peer == null, "ACCESS_DENIED")
        return engine.queueWorldDraft(language, principal, preferences)
    }

    fun worldDraftJob(job: String, language: String): Row = engine.worldDraftJob(job, principal, language)

    fun confirmWorld(spec: JsonObject, generated: Boolean, capacity: Int? = null, limit: Long? = null): String = engine.db.tx {
        checkGame(peer == null, "ACCESS_DENIED")
        if (capacity != null) engine.requireModel()
        val world = engine.publishWorld(principal, spec, kind = if (generated) "AI_RANDOM" else "MANUAL")
        if (capacity == null) world
        else engine.create(principal, roomSettings(spec.str("contentLanguage"), capacity, limit), world)
    }
    fun characterEditor(room: String): JsonObject? = cache.one("SELECT contents FROM character_editor WHERE cache_key=?", cacheKey(room))
        ?.let { parse(it.s("contents")).jsonObject }
    fun worldEditor(language: String): JsonObject? = cache.one("SELECT contents FROM world_editor WHERE language=?", language)
        ?.let { parse(it.s("contents")).jsonObject }
    fun saveWorldEditor(language: String, contents: JsonObject) = cache.run("INSERT OR REPLACE INTO world_editor VALUES(?,?)",language,contents)
    fun clearWorldEditor(language: String) = cache.run("DELETE FROM world_editor WHERE language=?",language)
    fun saveCharacterEditor(room: String, contents: JsonObject) =
        cache.run("INSERT OR REPLACE INTO character_editor VALUES(?,?)", cacheKey(room), contents)

    @JvmOverloads fun bind(r: String,name: String,intro: String, traits: List<String> = emptyList()) {
        val draft=call("character.prepare",obj("room" to r,"source" to "CUSTOM","card" to JsonObject(card(name,intro) + obj("traits" to traits)),"revision" to 0))
        call("character.confirm",obj("draft" to draft.str("draft"),"revision" to 1))
        cache.run("DELETE FROM character_editor WHERE cache_key=?", cacheKey(r))
    }
    fun invite(r: String,address: String): String {
        checkGame(peer==null,"ACCESS_DENIED")
        if(network?.hostAddress!=address) {network?.close();network=LanHost(engine,java.net.InetAddress.getByName(address))}
        return network!!.invite(principal,r).toString()
    }
    fun join(candidate: Peer,nick: String,preview: JsonObject): String {
        val old=platform.secrets.get("peer-"+candidate.invite.pin)
        val req=obj("inviteToken" to candidate.invite.token,"nickname" to nick,"credential" to old,"policyVersion" to preview.getValue("policy").jsonObject.num("policyVersion"),"allowPrivateBackup" to false,
            "acceptInferenceVersion" to preview.getValue("inferenceScope").jsonObject.num("scopeVersion"),"storyLanguage" to preview.str("storyLanguage"))
        val rid=hash(candidate.invite.token+nick)
        val out=candidate.call("auth.join",req,rid)
        platform.secrets.put("peer-"+candidate.invite.pin,out.str("credential"));candidate.credential=out.str("credential")
        principal=out.str("principal");peer=candidate
        platform.secrets.put("last-peer",obj("invite" to candidate.invite.toString(),"room" to out.str("room"),"principal" to principal).toString())
        return out.str("room")
    }
    fun reconnect(): String? {
        val old=platform.secrets.get("last-peer")?.let {parse(it).jsonObject} ?: return null
        val inv=Invitation.parse(old.str("invite"))
        peer=Peer(inv,platform.secrets.get("peer-"+inv.pin));principal=old.str("principal");return old.str("room")
    }
    fun cacheKey(r: String)=hash(deployment+"/"+principal+"/"+r)
    fun snapshot(r: String): JsonObject {
        val v=call("room.sync",obj("room" to r,"limit" to 32)).getValue("snapshot").jsonObject
        val key=cacheKey(r)
        cache.tx {
            cache.run("""INSERT INTO client_cache VALUES(?,?,?,?,?,?,NULL,0,'',?) ON CONFLICT(id) DO UPDATE SET cursor=excluded.cursor,view=excluded.view,
                draft=CASE WHEN client_cache.point IS excluded.point THEN client_cache.draft ELSE '' END,point=excluded.point""",key,deployment,principal,r,v.num("cursor"),v,(v["point"] as? JsonObject)?.str("id"))
            for(piece in v.getValue("pieces").jsonArray) storePiece(key,piece.jsonObject)
        }
        return v
    }
    fun turnProgress(r: String, round: String?): Row? {
        if (peer != null || round == null) return null
        return engine.db.one("""SELECT id, state, error FROM model_job
            WHERE room_id=? AND (subject=? OR subject LIKE ?)
              AND purpose IN ('PLAN','RESOLVE','NARRATE','EPILOGUE')
              AND state IN ('QUEUED','LEASED','RETRY','BLOCKED')
            ORDER BY state='BLOCKED' DESC, state='LEASED' DESC, rowid LIMIT 1""", r, round, "$round/%")
    }
    private fun storePiece(key: String,piece: JsonObject) = cache.run("INSERT OR IGNORE INTO client_history VALUES(?,?,?,?)",id(),key,piece.str("id"),piece)
    /** Returns newest first, starting immediately before the supplied publication. */
    fun historyPage(r: String, before: String?, offline: Boolean, limit: Int = 16): List<JsonObject> {
        val key = cacheKey(r)
        if (!offline) {
            val page = call("story.page", obj("room" to r, "before" to before, "limit" to limit))
            val pieces = page.getValue("pieces").jsonArray.map { it.jsonObject }
            cache.tx { pieces.forEach { storePiece(key, it) } }
            return pieces
        }
        fun cachedPiece(id: String): JsonObject? =
            cache.one("SELECT piece FROM client_history WHERE cache_id=? AND piece_id=?", key, id)
                ?.let { parse(it.s("piece")).jsonObject }
        val latest = cached(r)?.get("pieces")?.jsonArray?.lastOrNull()?.jsonObject
        val start = if (before == null) latest?.opt("id") else cachedPiece(before)?.opt("previous")
        return generateSequence(start?.let(::cachedPiece)) { it.opt("previous")?.let(::cachedPiece) }
            .take(limit).toList()
    }
    fun cached(r: String)=cache.one("SELECT view FROM client_cache WHERE id=?",cacheKey(r))?.let {parse(it.s("view")).jsonObject}
    fun draft(r: String) = cache.one("SELECT draft FROM client_cache WHERE id=?",cacheKey(r))?.s("draft").orEmpty()
    fun draft(r: String,point: String,text: String) = cache.run("UPDATE client_cache SET draft=? WHERE id=? AND point=?",text,cacheKey(r),point)
    fun send(r: String,op: String,b: JsonObject): JsonObject {
        val key=cacheKey(r);val digest=hash(op+canonical(b))
        val req=cache.tx {
            cache.one("SELECT id FROM client_outbox WHERE cache_id=? AND request_hash=?",key,digest)?.s("id") ?: id().also {
                cache.run("INSERT INTO client_outbox VALUES(?,?,?,?,?,'QUEUED')",it,key,op,b,digest)
            }
        }
        try {
            val result=call(op,b,req);cache.run("DELETE FROM client_outbox WHERE id=?",req);return result
        } catch(e: Rejected){cache.run("DELETE FROM client_outbox WHERE id=?",req);throw e}
    }
    fun history(r: String,offline: Boolean=false): List<JsonObject> {
        val key=cacheKey(r)
        if(!offline) {
            snapshot(r)
            val list=mutableListOf<JsonObject>();var before: String?=null
            do {
                val batch = historyPage(r, before, offline = false, limit = 32)
                list.addAll(batch)
                before = batch.lastOrNull()?.takeIf { it.opt("previous") != null }?.str("id")
            } while(before!=null)
            return list.asReversed()
        }
        return cache.rows("SELECT piece FROM client_history WHERE cache_id=? ORDER BY rowid",key).map {parse(it.s("piece")).jsonObject}.sortedWith(compareBy({it.opt("round")?.toLongOrNull() ?: 0},{it.opt("kind")=="EPILOGUE"}))
    }
    fun modelProfiles(): List<Row> = engine.db.rows("""
        SELECT id, provider, adapter, endpoint, model, active, local_only,
               json_extract(capabilities, '$.preset') AS preset
        FROM model_profile WHERE probe_state='READY'
        ORDER BY active DESC, provider='FIXTURE' DESC,
                 json_extract(capabilities, '$.probeMs') DESC, id
    """.trimIndent())

    fun activateModel(profileId: String) {
        checkGame(peer == null, "ACCESS_DENIED")
        engine.db.tx {
            checkGame(engine.db.one("SELECT id FROM model_profile WHERE id=? AND probe_state='READY' AND adapter!='FIXTURE'", profileId) != null)
            setActiveModel(profileId)
        }
    }

    private fun setActiveModel(profileId: String) {
        engine.db.run("UPDATE model_profile SET active=0 WHERE active=1")
        engine.db.run("UPDATE model_profile SET active=1 WHERE id=?", profileId)
    }

    fun configure(provider: ModelProvider, endpoint: String, model: String, secret: String, adapter: String) {
        checkGame(peer == null, "ACCESS_DENIED")
        val profile = Profile(id(), adapter, endpoint.trim().trimEnd('/'), model.trim(), provider.name)
        val url = runCatching { java.net.URI(profile.endpoint) }.getOrNull()
        val local = url?.host in setOf("127.0.0.1", "localhost", "[::1]")
        checkGame(url?.host != null && url.userInfo == null && url.query == null && url.fragment == null &&
            (url.scheme.equals("https", true) || local && url.scheme.equals("http", true)), "MODEL_ENDPOINT")
        checkGame(profile.model.isNotBlank() && adapter in setOf("CHAT", "RESPONSES"), "MODEL_UNAVAILABLE")
        val credential = secret.trim()
        probeModel(profile, credential)
        if (credential.isNotEmpty()) platform.secrets.put(profile.id, credential)
        engine.db.tx {
            engine.db.run("INSERT INTO model_profile VALUES(?,?,'READY',0,?,?,?,?,?,1,?)",
                profile.id, provider.storageProvider, adapter, profile.endpoint, profile.model,
                profile.id.takeIf { credential.isNotEmpty() }, obj("strictJson" to true, "contextTokens" to 8192,
                    "maxOutputTokens" to 1400, "probeMs" to engine.now(), "preset" to provider.name),
                if (local) 1 else 0)
            setActiveModel(profile.id)
        }
    }

    fun verifySavedModel(profileId: String) {
        checkGame(peer == null, "ACCESS_DENIED")
        val saved = engine.db.one("""SELECT id, adapter, endpoint, model, secret_ref,
            json_extract(capabilities, '$.preset') AS preset
            FROM model_profile WHERE id=? AND probe_state='READY' AND adapter!='FIXTURE'""", profileId)
            ?: throw Rejected("MODEL_NOT_FOUND")
        val profile = Profile(saved.s("id"), saved.s("adapter"), saved.s("endpoint"), saved.s("model"), saved["preset"])
        probeModel(profile, saved["secret_ref"]?.let(platform.secrets::get).orEmpty())
    }

    private fun probeModel(profile: Profile, credential: String) {
        val probe = compilePrompt("REVIEW", "en", "", obj("actor" to "probe", "text" to "I wait."))
        val output = try {
            StoryModel { credential }.call(profile, "REVIEW", "en", probe)
        } catch (e: ModelHttpFailure) {
            throw Rejected(e.code)
        } catch (_: java.io.IOException) {
            throw Rejected("MODEL_CONNECTION")
        } catch (_: IllegalArgumentException) {
            throw Rejected("MODEL_RESPONSE")
        } catch (_: IllegalStateException) {
            throw Rejected("MODEL_RESPONSE")
        }
        checkGame((output.output["pass"] as? JsonPrimitive)?.booleanOrNull != null, "MODEL_RESPONSE")
    }
    fun usage()=engine.db.rows("""SELECT p.provider,p.model,j.purpose,count(*) AS calls,count(c.tokens) AS reported,sum(json_extract(c.tokens,'$.inputTokens')) AS input,sum(json_extract(c.tokens,'$.outputTokens')) AS output,sum(json_extract(c.tokens,'$.cachedInputTokens')) AS cached
        FROM model_usage_call c JOIN model_job j ON j.id=c.job_id JOIN model_profile p ON p.id=j.profile_id GROUP BY p.provider,p.model,j.purpose""")
    override fun close(){clock.shutdownNow();worker.shutdownNow();network?.close();Thread {worker.awaitTermination(60,TimeUnit.SECONDS);clock.awaitTermination(5,TimeUnit.SECONDS);engine.close();cache.close()}.start()}
}

object Export {
    fun bytes(title: String,story: List<JsonObject>,format: String,platform: Platform): ByteArray {
        val segments=story.map {it.str("text")}
        fun esc(s: String)=s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;")
        return when(format) {
            "TXT" -> (listOf(title)+segments).joinToString("\n\n").toByteArray()
            "MD" -> ("# "+title+"\n\n"+segments.joinToString("\n\n")).toByteArray()
            "JSONL" -> story.joinToString("\n",postfix="\n") {it.toString()}.toByteArray()
            "HTML" -> ("<!doctype html><html><meta charset=utf-8><title>"+esc(title)+"</title><style>body{max-width:44em;margin:4em auto;font:18px/1.8 serif;padding:1em}p{white-space:pre-wrap}</style><h1>"+esc(title)+"</h1>"+segments.joinToString(""){"<p>"+esc(it)+"</p>"}+"</html>").toByteArray()
            "PDF" -> platform.pdf(title,segments)
            "DOCX" -> {
                val bytes=ByteArrayOutputStream()
                ZipOutputStream(bytes).use {zip ->
                    fun entry(path: String,s: String){zip.putNextEntry(ZipEntry(path));zip.write(s.toByteArray());zip.closeEntry()}
                    entry("[Content_Types].xml","""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""")
                    entry("_rels/.rels","""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""")
                    entry("word/document.xml","""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>"""+(listOf(title)+segments).flatMap {it.lines()}.joinToString(""){"<w:p><w:r><w:t xml:space=\"preserve\">"+esc(it)+"</w:t></w:r></w:p>"}+"<w:sectPr/></w:body></w:document>")
                };bytes.toByteArray()
            }
            else -> throw Rejected("INVALID_INPUT")
        }
    }
}
