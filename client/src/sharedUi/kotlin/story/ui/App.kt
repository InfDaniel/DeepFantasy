package story.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import story.client.*
import story.connect.*
import story.contracts.*
import story.domain.*
import story.runtime.*

internal fun modelErrorMessage(code: String?, locale: String): String? {
    fun t(zh: String, en: String) = tr(locale, zh, en)
    return when (code) {
        "MODEL_REQUIRED" -> t("请先在控制面板连接模型。旧版离线样例已停用，请用已保存的世界创建新故事。", "Connect a model in Settings. Legacy offline samples are disabled; start a new story with a saved world.")
        "WORLD_TOO_SHORT" -> t("世界背景篇幅不足，请重新生成。", "The world background is too short. Generate it again.")
        "WORLD_REPEATED" -> t("模型返回了已有的背景，请重新生成。", "The model repeated an existing world. Generate it again.")
        "MODEL_ENDPOINT" -> t("请填有效的 HTTPS 基础地址。本机服务可以使用回环 HTTP 地址。", "Use a valid HTTPS base URL. Loopback HTTP is allowed for local servers.")
        "MODEL_AUTH" -> t("认证失败，请检查 API Key 和模型访问权限。", "Authentication failed. Check your API key and model access.")
        "MODEL_BILLING" -> t("厂商拒绝了计费请求，请检查账户余额或配额。", "The provider declined billing. Check account credit or quota.")
        "MODEL_NOT_FOUND" -> t("找不到所选接口或模型，请核对基础地址、接口类型和模型 ID。", "Endpoint or model not found. Check the base URL, API type and model ID.")
        "MODEL_LIMIT" -> t("厂商限制了调用频率或额度，请稍后重试。", "Provider rate limit or quota reached. Retry later.")
        "MODEL_CONNECTION" -> t("无法连接模型服务，请检查地址和网络。本机服务需要先启动。", "Could not connect. Check the URL and network, and start the local server if applicable.")
        "MODEL_REQUEST" -> t("模型服务拒绝了本次请求。", "The model service rejected this request.")
        "MODEL_RESPONSE_EMPTY" -> t("模型没有返回文本。", "The model returned no text.")
        "MODEL_TRUNCATED" -> t("模型输出达到长度上限，请重试。", "The model reached its output limit. Retry the request.")
        "MODEL_INCOMPLETE" -> t("模型没有返回完整结果，请重试。", "The model did not complete its response. Retry the request.")
        "MODEL_RESPONSE" -> t("模型返回的内容不符合所需的 JSON 格式。", "The model did not return the expected JSON.")
        "MODEL_UNAVAILABLE" -> t("模型服务暂不可用。", "The model service is unavailable.")
        "CONTEXT_LIMIT" -> t("本轮材料超出了模型请求的长度限制。", "This turn exceeded the request's context limit.")
        else -> null
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun App(lib: Library, desktop: Boolean = false, previewSettings: String? = null,
    previewRoom: String? = null, previewWorlds: Boolean = false, previewCreate: Boolean = false, storyScrollbar: @Composable BoxScope.(LazyListState) -> Unit = {},
    pageScrollbar: @Composable BoxScope.(ScrollState) -> Unit = {},
    backHandler: @Composable (Boolean, () -> Unit) -> Unit = { _, _ -> }) {
    var prefs by remember { mutableStateOf(WorkspacePreferences.load(lib.platform.secrets, desktop)) }
    val compact = prefs.compact
    var locale by remember {mutableStateOf(lib.locale())}
    var settingsArea by remember { mutableStateOf(previewSettings) }
    var settingsFromCreation by remember { mutableStateOf(false) }
    fun t(zh:String,en:String)=tr(locale,zh,en)
    var page by remember { mutableStateOf(when {
        previewCreate -> "create"
        previewRoom != null -> "room"
        previewWorlds -> "worlds"
        previewSettings != null -> "settings"
        else -> "home"
    }) }
    var r by remember { mutableStateOf(previewRoom.orEmpty()) }
    var error by remember {mutableStateOf("")};var busy by remember {mutableStateOf(false)};var serial by remember {mutableIntStateOf(0)}
    var roomList by remember {mutableStateOf(listOf<JsonObject>())}
    var roomsLoaded by remember { mutableStateOf(false) }
    var visits by remember { mutableStateOf(emptyMap<String, Long>()) }
    var worldList by remember { mutableStateOf(listOf<JsonObject>()) }
    var worldsLoaded by remember { mutableStateOf(false) }
    var libraryLanguage by remember { mutableStateOf(locale) }
    var newStoryLanguage by remember { mutableStateOf(prefs.storyLanguage.resolve(locale)) }
    var initialWorld by remember { mutableStateOf<String?>(null) }
    var focusedReading by remember { mutableStateOf(false) }
    var settingsFromStory by remember { mutableStateOf(false) }
    var saveWorldOnly by remember { mutableStateOf(false) }
    var showGuide by remember { mutableStateOf(lib.needsFirstRunGuide()) }
    val language = if (page == "create") newStoryLanguage else libraryLanguage
    var view by remember {mutableStateOf<JsonObject?>(null)};var lobby by remember {mutableStateOf<JsonObject?>(null)}
    var turnProgress by remember { mutableStateOf<Row?>(null) }
    var replay by remember {mutableStateOf(listOf<JsonObject>())};var offline by remember {mutableStateOf(false)}
    var title by remember {mutableStateOf("")};var note by remember {mutableStateOf("")}
    val scope=rememberCoroutineScope()
    fun fail(e:Throwable){error=when((e as? Rejected)?.code) {
        "STALE" -> t("局面已更新，请确认当前轮次。","The scene has changed. Check the current round.")
        "LATE","ROUND_LOCKED" -> t("此轮已关闭，你的草稿已保留。","Submissions have closed. Your draft is retained.")
        "ROOM_FULL" -> t("房间已满或已经开场。", "The room is full or play has started.")
        "CHARACTER_TAKEN" -> t("这名角色已由其他玩家扮演，请换一个姓名。", "Another player has claimed this character. Choose a different name.")
        "INVALID_INPUT" -> t("请检查输入内容后重试。", "Check the entered details and try again.")
        "ACCESS_DENIED" -> t("此身份没有这项权限。","Your identity has no access to this action.")
        else -> modelErrorMessage((e as? Rejected)?.code, locale) ?: (e as? Rejected)?.code ?: e.javaClass.simpleName
    }}
    fun runJob(block:suspend ()->Unit) { if(busy)return;busy=true;error="";note="";scope.launch {try{block();serial++}catch(e:CancellationException){throw e}catch(e:Exception){fail(e)}finally{busy=false}} }
    fun openRoom(room: String) {
        focusedReading = false
        view = null
        lobby = null
        turnProgress = null
        r = room
        page = if (room.startsWith("launch/")) "launch" else "room"
        offline = false
        if (page == "room") lib.recordShelfVisit(room)
    }
    fun go(where:String){settingsFromStory = where == "settings" && page == "room"; error="";note="";page=where}
    fun dismissGuide() {
        lib.completeFirstRunGuide()
        showGuide = false
    }
    LaunchedEffect(page,language,serial) {
        try {
            when(page){
                "home" -> {
                    roomsLoaded=false
                    roomList = emptyList()
                    visits = emptyMap()
                    try {
                        val shelf = withContext(Dispatchers.IO) { lib.listRooms() to lib.shelfVisits() }
                        roomList = shelf.first
                        visits = shelf.second
                    } finally { roomsLoaded = true }
                }
                "create", "worlds" -> {
                    worldList = emptyList()
                    worldsLoaded = false
                    try { worldList = withContext(Dispatchers.IO) { lib.worlds(language, if (page == "worlds") "ALL" else "ACTIVE") } }
                    finally { worldsLoaded = true }
                }
                "replay" -> replay=withContext(Dispatchers.IO){lib.history(r,offline)}
            }
        }catch(e:Exception){if(e is CancellationException)throw e;fail(e)}
    }
    LaunchedEffect(page,r,serial) {
        if(page !in listOf("room","launch","status"))return@LaunchedEffect
        while(isActive){
            try{
                if(page=="launch"){
                    val launch=withContext(Dispatchers.IO){lib.call("room.randomStatus",obj("launch" to r.substringAfter('/'))).getValue("launches").jsonArray.first().jsonObject}
                    if(launch.str("state")=="READY"){
                        val room = launch.str("room")
                        val generatedTitle = withContext(Dispatchers.IO) {
                            lib.call("lobby.read", obj("room" to room))["preview"]?.jsonObject?.opt("title")
                        }
                        title = generatedTitle ?: title
                        openRoom(room)
                        return@LaunchedEffect
                    }
                    if (launch.str("state") == "BLOCKED") {
                        error = modelErrorMessage(launch.opt("reason"), locale)
                            ?: t("世界生成失败，可以重试。", "World generation failed. Try again.")
                        return@LaunchedEffect
                    }
                } else {
                    val (v, progress) = withContext(Dispatchers.IO) {
                        val snapshot = lib.snapshot(r)
                        snapshot to lib.turnProgress(r, snapshot.opt("activeRoundId"))
                    }
                    turnProgress = progress
                    view=v;offline=false
                    if(v.str("lifecycle")=="LOBBY")lobby=withContext(Dispatchers.IO){lib.call("lobby.read",obj("room" to r))}
                }
            }catch(e:Exception){if(e is CancellationException)throw e;offline=true;view=lib.cached(r);fail(e)}
            delay(1100)
        }
    }
    val destinations = listOf(
        Destination("home", t("故事书架","Library"), Glyph.Library),
        Destination("worlds", t("世界馆","Worlds"), Glyph.Worlds),
        Destination("settings", t("控制面板","Settings"), Glyph.Settings)
    )
    val primaryPage = destinations.any { it.id == page }
    val storyDetail = page in listOf("status", "replay")
    val reconnect = if (page == "home") remember(serial) {
        lib.platform.secrets.get("last-peer") != null
    } else lib.peer != null
    fun startStory(fromWorld: String? = null, saveOnly: Boolean = false) {
        if (busy || page == "create") return
        lib.home()
        saveWorldOnly = saveOnly
        initialWorld = fromWorld
        newStoryLanguage = if (fromWorld != null || saveOnly) libraryLanguage else prefs.storyLanguage.resolve(locale)
        worldList = emptyList()
        worldsLoaded = false
        go("create")
    }
    fun navigate(where: String) {
        if (busy || where == page) return
        when (where) {
            "create" -> startStory()
            "worlds", "settings" -> {
                lib.home()
                go(where)
            }
            "reconnect" -> runJob {
                lib.reconnect()?.let { title = ""; openRoom(it) }
            }
            else -> go(where)
        }
    }
    fun back() {
        if (showGuide) dismissGuide()
        else if (page == "settings" && settingsFromCreation) { settingsFromCreation = false; go("create") }
        else if (page == "create" && saveWorldOnly) navigate("worlds")
        else navigate(if (storyDetail || (page == "settings" && settingsFromStory)) "room" else "home")
    }
    backHandler(showGuide || page != "home", ::back)
    val caption = when (page) {
        "create" -> if (saveWorldOnly) t("生成新世界", "Generate a world") else t("创建故事", "New story")
        "join" -> t("加入房间", "Join room")
        "launch" -> t("创建故事", "New story")
        "status" -> t("角色详情", "Character details")
        "replay" -> t("剧情回放", "Story replay")
        "room" -> title.ifBlank { t("故事现场", "Story") }
        else -> destinations.first { it.id == page }.label
    }
    val currentView = view
    val settingsPage = page == "settings"
    CompositionLocalProvider(LocalDesktop provides desktop, LocalCompact provides compact,
        LocalReadingSize provides prefs.readingSize, LocalStorySpacing provides prefs.spacing,
        LocalFollowStory provides prefs.followNewPassages) {
        FantasyTheme {
            BoxWithConstraints(Modifier.fillMaxSize().background(Paper)) {
                val wide = maxWidth >= if (desktop) 710.dp else 840.dp
                val gutter = if (wide) (if (compact) 24.dp else 30.dp) else 16.dp
                Row(Modifier.fillMaxSize()) {
                    if (wide && !settingsPage && !(page == "room" && focusedReading)) WorkspaceRail(destinations, page, ::navigate, t("创建故事", "New story"),
                        t("加入房间", "Join room"), if (reconnect) t("重连主机", "Reconnect") else null)
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        if (!settingsPage && !(desktop && wide && primaryPage)) WorkspaceHeader(caption, wide, if (primaryPage) null
                            else if (storyDetail) t("返回故事", "Back to story") else if (page == "create" && saveWorldOnly) t("返回世界馆", "Back to worlds") else t("返回书架", "Back to library"), ::back)
                        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (settingsPage) SettingsWorkspace(lib, locale, prefs, busy, serial, settingsArea,
                            error, note, ::back,
                            setLocale = { selected -> lib.locale(selected); locale = selected },
                            update = { selected -> selected.save(lib.platform.secrets); prefs = selected },
                            notify = { note = it }, runJob = ::runJob, openGuide = { showGuide = true },
                            backLabel = if (settingsFromCreation) t("创建故事", "New story") else if (settingsFromStory) t("返回故事", "Back to story") else null)
                        else Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                            key(page, r.takeIf { page in listOf("room", "status", "replay") }) {
                                if (page == "room" && currentView != null && currentView.str("lifecycle") != "LOBBY") {
                                    StoryScene(lib, r, currentView, turnProgress, locale, busy, offline, error, note, gutter,
                                        storyScrollbar, if (wide) ({ focusedReading = !focusedReading }) else null, focusedReading, ::go, ::runJob)
                                } else {
                                    val scroll = rememberScrollState()
                                    Column(Modifier.widthIn(max = when (page) { "home" -> 1120.dp; "room" -> 1020.dp; else -> 780.dp })
                                        .fillMaxWidth().verticalScroll(scroll)
                                        .padding(horizontal = gutter, vertical = if (compact) 18.dp else if (wide) 28.dp else 17.dp),
                                        verticalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 16.dp)) {
                                        if(error.isNotBlank()) Notice(error, error = true)
                                        if(note.isNotBlank()) Notice(note)
                                        when(page){
                                            "home" -> Bookshelf(roomList, visits, roomsLoaded, locale, prefs,
                                                { navigate("create") }, { navigate("join") },
                                                if (!wide && reconnect) {{ navigate("reconnect") }} else null,
                                                railVisible = wide) { room ->
                                                if (!busy) { title = room.str("title"); openRoom(room.str("id")) }
                                            }
                                            "create" -> NewStory(lib, locale, language, { selected ->
                                                if (newStoryLanguage != selected) {
                                                    worldList = emptyList()
                                                    worldsLoaded = false
                                                    initialWorld = null
                                                    newStoryLanguage = selected
                                                }
                                            }, prefs, saveWorldOnly, initialWorld, worldList, worldsLoaded, busy,
                                                lib.engine.activeProfile().let { if (it["adapter"] == "FIXTURE") t("尚未连接模型", "No model connected") else it.s("model") },
                                                lib.engine.activeProfile()["adapter"] != "FIXTURE", { settingsArea = "Models"; settingsFromCreation = true; navigate("settings") }, lib.platform::importText, ::runJob) { world, spec, generated, players, timeout ->
                                                runJob {
                                                    val confirmed = withContext(Dispatchers.IO) {
                                                        val result = if (spec != null) lib.confirmWorld(spec, generated, players, timeout)
                                                        else lib.create(requireNotNull(world), language, requireNotNull(players), timeout)
                                                        if (generated) {
                                                            val key = "ai:$language"
                                                            val preferences = lib.worldEditor(key)?.get("preferences")
                                                            lib.saveWorldEditor(key, obj("preferences" to preferences))
                                                        } else if (spec != null) {
                                                            lib.clearWorldEditor(language)
                                                        }
                                                        result
                                                    }
                                                    if (players == null) {
                                                        libraryLanguage = language
                                                        go("worlds")
                                                        note = t("世界已保存。", "World saved.")
                                                    } else {
                                                        title = spec?.get("preview")?.jsonObject?.str("title") ?: worldList
                                                            .firstOrNull { it.str("id") == world }?.get("preview")?.jsonObject?.str("title").orEmpty()
                                                        openRoom(confirmed)
                                                    }
                                                }
                                            }
                                            "launch" -> {PageTitle(t("正在构思世界","Creating the world"));if(error.isBlank())LinearProgressIndicator() else Act(t("重试","Retry")){runJob{withContext(Dispatchers.IO){lib.call("room.randomRetry",obj("launch" to r.substringAfter('/')))}}}}
                                            "join" -> {
                                                PageTitle(t("加入局域网房间","Join a LAN room"), t("在同一局域网内，使用房主分享的邀请链接。", "Use the host’s invitation on the same local network."))
                                                var invite by remember {mutableStateOf("")};var nick by remember {mutableStateOf("")};var candidate by remember {mutableStateOf<Peer?>(null)};var preview by remember {mutableStateOf<JsonObject?>(null)}
                                                Field(invite,{invite=it;preview=null},t("主机分享的邀请链接","Invitation from host"),2)
                                                Act(t("核对房间","Preview room"),invite.isNotBlank() && !busy){runJob{val peer=Peer(Invitation.parse(invite));preview=withContext(Dispatchers.IO){peer.call("invite.preview",obj("inviteToken" to peer.invite.token))};candidate=peer}}
                                                preview?.let {v->Panel {
                                                    Text(v.getValue("preview").jsonObject.str("title"),fontSize=22.sp)
                                                    Text(v.getValue("preview").jsonObject.str("synopsis"), color = Muted)
                                                    Text(v.str("storyLanguage")+"  ·  "+v.getValue("inferenceScope").jsonObject.str("label"))
                                                    Text(t("加入即同意主机使用上述模型处理行动、角色、剧情历史、世界和主持事实，并复用共同公开素材。","By joining you allow this model to process actions, characters, history, world and director facts, and the host to reuse shared public material."))
                                                    Field(nick,{nick=it},t("昵称","Nickname"))
                                                    Act(t("同意并加入","Agree and join"),nick.isNotBlank() && !busy){runJob{val room=withContext(Dispatchers.IO){lib.join(candidate!!,nick,v)};title=v.getValue("preview").jsonObject.str("title");openRoom(room)}}
                                                }}
                                            }
                                            "worlds" -> WorldLibrary(lib, locale, language, { libraryLanguage = it },
                                                worldList, worldsLoaded, busy, { startStory(it) }, { startStory(saveOnly = true) }, { note = it }, ::runJob)
                                            "room" -> {
                                                val v=view
                                                if(v==null){LinearProgressIndicator()}else if(v.str("lifecycle")=="LOBBY"){
                                                    val l = lobby
                                                    if (l == null) LinearProgressIndicator()
                                                    else Lobby(lib, r, v, l, locale, busy, offline, { note = it }, ::runJob)
                                                }
                                            }
                                            "status" -> {
                                                PageTitle(t("角色详情", "Character details"))
                                                (view?.get("current") as? JsonObject)?.let { character ->
                                                    val hasIntroduction = character.opt("background") != null
                                                    if (hasIntroduction) CharacterIntroduction(character, locale)
                                                    character.forEach { (field, value) ->
                                                        if (!hasIntroduction || field !in setOf("name", "background", "traits")) Panel {
                                                            Text(when (field) { "name" -> t("姓名", "Name"); "age" -> t("年龄", "Age"); "gender" -> t("性别", "Gender"); "equipment" -> t("随身物品", "Equipment"); else -> field }, color = Accent)
                                                            Text(if (value is JsonArray) value.joinToString("、") { it.jsonPrimitive.content }
                                                                else value.jsonPrimitive.content, fontSize = 20.sp)
                                                        }
                                                    }
                                                }
                                            }
                                            "replay" -> {
                                                PageTitle(t("剧情回放","Story replay"))
                                                val formats=if(offline)listOf("TXT","MD") else if(view?.opt("lifecycle")=="COMPLETED")listOf("TXT","MD","HTML","DOCX","PDF","JSONL") else emptyList()
                                                if(formats.isNotEmpty())Row(Modifier.horizontalScroll(rememberScrollState())){formats.forEach {fmt->Link(fmt){runJob{val caption=if(offline)title+" · "+t("本机个人缓存，可能缺页","Personal cache, possibly incomplete") else title;val bytes=withContext(Dispatchers.IO){Export.bytes(caption,replay,fmt,lib.platform)};lib.platform.save("DeepFantasy-"+r.take(8)+"."+fmt.lowercase(),bytes){note=it}}}}}
                                                replay.forEach { StoryPassage(it, locale) }
                                            }
                                        }
                                    }
                                    pageScrollbar(scroll)
                                }
                            }
                        }
                        if (!wide && primaryPage && !settingsPage) MobileNav(destinations, page, ::navigate)
                    }
                }
            }
            if (showGuide) FirstRunGuide(locale, ::dismissGuide)
        }
    }
}
