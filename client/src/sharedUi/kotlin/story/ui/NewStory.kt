package story.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.*
import story.client.WorkspacePreferences
import story.client.Library
import story.contracts.*
import story.domain.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NewStory(lib: Library, locale: String, language: String, setLanguage: (String) -> Unit,
    prefs: WorkspacePreferences, saveOnly: Boolean, initialWorld: String?, worlds: List<JsonObject>, worldsLoaded: Boolean, busy: Boolean,
    model: String, connected: Boolean, configure: () -> Unit, importText: ((String?) -> Unit) -> Unit,
    runJob: (suspend () -> Unit) -> Unit, create: (String?, JsonObject?, Boolean, Int?, Long?) -> Unit) {
    fun t(zh: String, en: String) = tr(locale, zh, en)
    val restored = remember(language) { lib.worldEditor(language) }
    var players by remember(language) { mutableIntStateOf(restored?.opt("players")?.toIntOrNull()?.takeIf { it in 1..4 } ?: prefs.players) }
    var seconds by remember(language) { mutableStateOf(restored?.opt("seconds") ?: prefs.turnSeconds.takeIf { it > 0 }?.toString().orEmpty()) }
    var chosen by remember(language) { mutableStateOf(initialWorld ?: restored?.opt("chosen")) }
    var source by remember(language) { mutableIntStateOf(if (saveOnly) 0 else if (initialWorld != null) 3 else restored?.opt("source")?.toIntOrNull()?.takeIf { it in 0..3 } ?: 0) }
    var name by remember(language) { mutableStateOf(restored?.opt("name").orEmpty()) }
    var setting by remember(language) { mutableStateOf(restored?.opt("setting").orEmpty()) }
    fun saveDraft() = lib.saveWorldEditor(language, obj("name" to name, "setting" to setting, "players" to players, "seconds" to seconds, "source" to source, "chosen" to chosen))
    var query by remember(language) { mutableStateOf("") }
    var expanded by remember(chosen) { mutableStateOf(false) }
    val world = worlds.firstOrNull { it.str("id") == chosen }
    val preview = world?.get("preview") as? JsonObject
    val playSetupValid = seconds.isBlank() || (seconds.toLongOrNull() ?: 0) > 0
    val playSetup: @Composable () -> Unit = {
        SettingRow(t("玩家人数", "Players"), t("单人游玩，或创建局域网房间。", "Play solo or host a room on your local network.")) {
            Options(listOf(t("单人", "Solo"), "2", "3", "4"), players - 1) { players = it + 1; saveDraft() }
        }
        Field(seconds, { seconds = it.filter(Char::isDigit).take(5); saveDraft() }, t("行动时限（秒，留空不限时）", "Turn time in seconds (blank for unlimited)"))
    }
    if (saveOnly) PageTitle(t("生成新世界", "Generate a world"))
    else PageTitle(t("开启一段故事", "Begin a story"), t("世界背景 → 各自建角 → 开始游玩", "Shared world → Your characters → Play"))
    if (!connected) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(t("尚未连接模型", "No model connected"), Modifier.weight(1f), color = Muted)
        Act(t("连接 AI 模型", "Connect an AI model"), !busy, Glyph.Link, onClick = configure)
    }
    SettingRow(t("故事语言", "Story language"), t("用于剧情、角色和世界内容。", "Used for narration, characters, and worlds.")) {
        Options(languages.map { it.label }, languages.indexOfFirst { it.code == language }.coerceAtLeast(0)) { setLanguage(languages[it].code) }
    }
    val labels = listOf(t("AI 随机创作", "Create with AI"), t("导入文件", "Import a file"), t("自己编写", "Write your own"), t("已有世界", "Saved worlds"))
    val hints = listOf(t("新的背景与开场", "A new setting and opening"), "TXT / Markdown", t("从你的想法出发", "Start with your idea"), t("世界馆中已保存的背景", "Settings saved in your world library"))
    if (!saveOnly) BoxWithConstraints {
        val columns = if (maxWidth >= 720.dp) 4 else 2
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            labels.indices.chunked(columns).forEach { chunk ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    chunk.forEach { i ->
                        Surface(Modifier.weight(1f).selectable(source == i, enabled = !busy, role = Role.RadioButton, onClick = { source = i; saveDraft() }),
                            color = if (source == i) Tint else Color.White, shape = CardShape,
                            border = BorderStroke(1.dp, if (source == i) Accent.copy(alpha = .45f) else Line)) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Symbol(listOf(Glyph.Spark, Glyph.Folder, Glyph.Person, Glyph.Worlds)[i], Modifier.size(18.dp), Accent)
                                Text(labels[i], fontWeight = FontWeight.Medium)
                                Text(hints[i], color = Muted, style = MaterialTheme.typography.caption)
                            }
                        }
                    }
                }
            }
        }
    }
    if (source == 0) {
        AiWorldEditor(lib, locale, language, connected, busy, saveOnly, playSetupValid, playSetup, runJob) { spec ->
            create(null, spec, true, players.takeUnless { saveOnly }, seconds.toLongOrNull()?.times(1000))
        }
        return
    }
    Panel {
        SectionTitle(labels[source])
        when (source) {
            1, 2 -> {
                if (source == 1) Secondary(t("选择 TXT / Markdown 文件", "Choose a TXT / Markdown file"), { importText { if (it != null) { setting = it; saveDraft() } } }, !busy)
                Field(name, { name = it.take(120); saveDraft() }, t("世界名称", "World title"))
                Field(setting, { setting = it; saveDraft() }, t("世界背景", "Setting"), 6)
                Text(t("建议交代地点、日常生活、规则、历史和开场处境。保存后可重复使用。", "Describe the place, daily life, rules, history and starting situation. Saved worlds can be reused."), color = Muted, style = MaterialTheme.typography.caption)
                if (setting.toByteArray().size > 12000) Notice(t("背景超过 12 KB，请缩短后保存。", "This setting exceeds 12 KB. Shorten it to save."), true)
            }
            3 -> {
                SearchBox(query, { query = it }, t("搜索世界", "Search worlds"), t("清除搜索", "Clear search"))
                if (!worldsLoaded) LinearProgressIndicator(Modifier.fillMaxWidth())
                val listed = worlds.filter { it.getValue("preview").jsonObject.str("title").contains(query, true) }
                if (worldsLoaded && listed.isEmpty()) Text(t("此语言下暂无匹配的世界。可以导入、自写或使用 AI 创作。", "No matching worlds in this language. Import, write or create one with AI."), color = Muted)
                listed.forEach { item -> WorldChoice(item.getValue("preview").jsonObject.str("title"), chosen == item.str("id")) { chosen = item.str("id"); saveDraft() } }
                preview?.opt("synopsis")?.let {
                    Divider(color = Line)
                    Badge(t("已保存", "Saved"))
                    Text(it, color = Muted, maxLines = if (expanded) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis)
                    Link(if (expanded) t("收起背景", "Collapse") else t("阅读全文", "Read background")) { expanded = !expanded }
                }
            }
        }
    }
    SettingsGroup(t("游玩方式", "Play setup")) { playSetup() }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (connected) {
            val valid = if (source == 3) world != null else name.isNotBlank() && setting.isNotBlank() && setting.toByteArray().size <= 12000
            Act(t("下一步 · 开场准备", "Continue to lobby"), !busy && valid && playSetupValid, Glyph.Arrow) {
                val spec = if (source in 1..2) worldSpec(language, name.trim(), setting.trim()) else null
                create(if (source == 3) chosen else null, spec, false, players, seconds.toLongOrNull()?.times(1000))
            }
            Text(model, color = Muted, style = MaterialTheme.typography.caption)
        }
    }
}
