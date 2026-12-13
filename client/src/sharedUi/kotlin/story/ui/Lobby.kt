package story.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import story.client.Library
import story.connect.LanHost
import story.contracts.*
import story.domain.tr
import story.domain.worldMention

@Composable
internal fun Lobby(lib: Library, room: String, view: JsonObject, lobby: JsonObject, locale: String,
    busy: Boolean, offline: Boolean, notify: (String) -> Unit, runJob: (suspend () -> Unit) -> Unit) {
    fun t(zh: String, en: String) = tr(locale, zh, en)
    val preview = lobby.getValue("preview").jsonObject
    val character = view["current"] as? JsonObject
    val members = lobby.getValue("members").jsonArray.map { it.jsonObject }
    val multi = view.str("mode") == "MULTI"
    val host = lib.peer == null
    var expanded by remember(room) { mutableStateOf(false) }
    PageTitle(preview.str("title"), if (multi) t("多人故事 · 开场准备", "Multiplayer story · Before play")
        else t("单人故事 · 开场准备", "Solo story · Before play"))
    Surface(shape = CardShape, color = androidx.compose.ui.graphics.Color.White) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Symbol(Glyph.Worlds, Modifier.size(18.dp), Accent)
                SectionTitle(t("共同的世界", "Shared world"))
            }
            val synopsis = preview.str("synopsis")
            Text(synopsis, maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (synopsis.length > 85) Link(if (expanded) t("收起背景", "Collapse") else t("阅读全文", "Read background")) { expanded = !expanded }
        }
    }
    val role: @Composable () -> Unit = {
        if (character == null) CharacterWorkshop(lib, room, locale, preview.str("synopsis"), lobby.opt("myDraft"), busy, offline, runJob)
        else if (character.opt("background") != null) CharacterIntroduction(character, locale)
        else Panel { SectionTitle(character.str("name")); Text(t("角色已就绪", "Character ready"), color = Muted) }

    }
    val table: @Composable () -> Unit = {
        if (multi) Panel {
            val ready = members.count { it.flag("ready") }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SectionTitle(t("同桌玩家", "Players at the table")) }
                Badge(t("{count} 人就绪", "{count} ready").replace("{count}", ready.toString()), ready > 0)
            }
            members.forEachIndexed { index, member ->
                Divider(color = Line)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Symbol(Glyph.Person, Modifier.size(16.dp), Muted)
                    Text(if (index == 0 && member.str("nickname") == "Host") t("房主", "Host") else member.str("nickname"), Modifier.weight(1f))
                    Text(if (member.flag("ready")) t("已确认角色", "Character ready") else t("正在建角", "Creating character"),
                        style = MaterialTheme.typography.body2, color = Muted)
                }
            }
            val vacant = lobby.num("capacity") - members.size
            if (vacant > 0) Text(t("还有 {count} 个空席", "{count} open seats").replace("{count}", vacant.toString()), color = Muted, style = MaterialTheme.typography.caption)
            if (host && vacant > 0) Invitations(lib, room, locale, busy || offline, notify, runJob)
        }
        if (host) {
            if (character != null && !lobby.flag("canStart") && multi)
                Text(t("至少两人入席，且所有已入席玩家确认角色后可以开场。", "At least two players must join, and everyone at the table must confirm a character."), color = Muted)
            if (multi || character != null) Act(t("开始第一幕", "Begin the story"), lobby.flag("canStart") && !busy && !offline, Glyph.Arrow) {
                runJob { withContext(Dispatchers.IO) { lib.call("room.start", obj("room" to room, "revision" to lobby.num("revision"))) } }
            }
        } else if (character != null) Notice(t("你已就绪，等待房主开场。", "You’re ready. The host will start the story."))
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (multi && maxWidth >= 680.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1.55f)) { role() }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) { table() }
            }
        } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { role(); table() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CharacterWorkshop(lib: Library, room: String, locale: String, synopsis: String, myDraft: String?, busy: Boolean, offline: Boolean,
    runJob: (suspend () -> Unit) -> Unit) {
    fun t(zh: String, en: String) = tr(locale, zh, en)
    val restored = remember(room) { lib.characterEditor(room) }
    var name by remember(room) { mutableStateOf(restored?.opt("name").orEmpty()) }
    var background by remember(room) { mutableStateOf(restored?.opt("background").orEmpty()) }
    var traits by remember(room) { mutableStateOf(restored?.opt("traits").orEmpty()) }
    var awaiting by remember(room) { mutableStateOf(false) }
    var reason by remember(room) { mutableStateOf<String?>(null) }
    var handled by remember(room) { mutableStateOf(restored?.opt("handled")) }
    var requested by remember(room) { mutableStateOf<String?>(null) }
    fun save() = lib.saveCharacterEditor(room, obj("name" to name, "background" to background, "traits" to traits, "handled" to handled))
    var retryRead by remember { mutableIntStateOf(0) }
    val activeDraft = requested ?: myDraft
    LaunchedEffect(activeDraft, offline, retryRead) {
        val draft = activeDraft ?: return@LaunchedEffect
        if (offline || handled == draft) return@LaunchedEffect
        awaiting = true
        try {
            while (isActive) {
                val result = withContext(Dispatchers.IO) { lib.call("character.readDraft", obj("draft" to draft)) }
                if (result.str("review") == "PENDING") { delay(600); continue }
                if (result.str("review") == "PASS") {
                    val card = result.getValue("card").jsonObject
                    name = card.str("name")
                    background = card.str("background")
                    traits = card.getValue("traits").jsonArray.joinToString(tr(locale, "、", ", ")) { it.jsonPrimitive.content }
                    reason = null
                } else reason = result.opt("reason") ?: "MODEL_RESPONSE"
                handled = draft
                if (result.str("review") == "PASS") save()
                break
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { reason = "READ_FAILED" }
        finally { awaiting = false }
    }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Symbol(Glyph.Person, Modifier.size(19.dp), Accent)
            SectionTitle(t("创建你的角色", "Create your character"))
        }
        Text(t("沿用世界中的姓名即可扮演该人物，也可以自创新角色或让 AI 起草。", "Use a name from the world to play that person, create someone new, or ask AI for a draft."), color = Muted, style = MaterialTheme.typography.body2)
        val editable = !busy && !offline && !awaiting
        var replace by remember { mutableStateOf(false) }
        fun generate() = runJob {
            reason = null
            requested = withContext(Dispatchers.IO) { lib.call("character.prepare", obj("room" to room, "source" to "RANDOM", "revision" to 0)).str("draft") }
        }
        if (replace) AlertDialog(onDismissRequest = { replace = false }, title = { Text(t("替换当前角色草稿？", "Replace your character draft?")) },
            text = { Text(t("新草稿生成成功后，会替换下面的姓名、经历和性格。", "The new draft will replace the name, background and traits when it is ready.")) },
            confirmButton = { Link(t("生成新草稿", "Generate draft")) { replace = false; generate() } },
            dismissButton = { Link(t("保留当前草稿", "Keep draft")) { replace = false } })
        if (awaiting) LinearProgressIndicator(Modifier.fillMaxWidth())
        reason?.let { Notice(modelErrorMessage(it, locale) ?: t("暂时无法读取角色草稿。", "Could not load the draft."), error = true) }
        if (reason == "READ_FAILED") Link(t("重新读取草稿", "Reload draft")) { retryRead++ }
        Field(name, { name = it.take(80); save() }, t("角色姓名", "Name"), enabled = editable)
        val mention = remember(synopsis, name) { worldMention(synopsis, name) }
        if (mention != null) Text(mention, color = Muted, style = MaterialTheme.typography.body2)
        Field(background, { background = it.take(1200); save() }, t("身份、经历与在场缘由", "Background and reason for being here"), 2, enabled = editable)
        Field(traits, { traits = it.take(190); save() }, t("性格（可选，用逗号分隔）", "Traits (optional, comma-separated)"), enabled = editable)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Act(t("确认角色", "Confirm character"), editable && name.isNotBlank() && (mention != null || background.isNotBlank())) {
                val parts = traits.split(',', '，', '、').map(String::trim).filter(String::isNotEmpty)
                runJob { withContext(Dispatchers.IO) { lib.bind(room, name.trim(), background.trim(), parts) } }
            }
            Secondary(if (awaiting) t("正在生成角色…", "Drafting character…") else t("AI 随机生成角色", "Random character with AI"),
                { if (name.isNotBlank() || background.isNotBlank() || traits.isNotBlank()) replace = true else generate() }, editable)
        }
    }
}

@Composable
private fun Invitations(lib: Library, room: String, locale: String, disabled: Boolean, notify: (String) -> Unit,
    runJob: (suspend () -> Unit) -> Unit) {
    fun t(zh: String, en: String) = tr(locale, zh, en)
    var addresses by remember { mutableStateOf(emptyList<String>()) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh) { addresses = withContext(Dispatchers.IO) { LanHost.addresses().mapNotNull { it.hostAddress } } }
    var selected by remember(addresses) { mutableIntStateOf(0) }
    Divider(color = Line)
    if (addresses.isEmpty()) {
        Text(t("连接局域网后即可邀请同一网络的玩家。", "Connect to a local network to invite players."), color = Muted)
        Link(t("刷新网络地址", "Refresh addresses")) { refresh++ }
    } else {
        if (addresses.size > 1) {
            Text(t("邀请使用的局域网地址", "Network address for invitations"), color = Muted, style = MaterialTheme.typography.caption)
            Tabs(addresses, selected) { selected = it }
        }
        Secondary(t("复制入场邀请", "Copy invitation"), {
            runJob {
                val link = withContext(Dispatchers.IO) { lib.invite(room, addresses[selected]) }
                lib.platform.copy(link)
                notify(t("邀请已复制。好友可在「加入房间」粘贴并创建自己的角色。", "Invitation copied. Friends can paste it in Join room and create their own characters."))
            }
        }, !disabled)
    }
}
