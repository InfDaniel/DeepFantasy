package story.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import story.client.Library
import story.client.ReadingSpacing
import story.client.ShelfOrder
import story.client.StoryLanguage
import story.client.WorkspacePreferences
import story.domain.*
import story.runtime.s

private val SettingsBackground = Paper
private val GroupBackground = Color.White
private val WorkspaceShape = RoundedCornerShape(17.dp)

private enum class SettingsArea(val group: Int, val glyph: Glyph, val zh: String, val en: String,
    val detailsZh: String, val detailsEn: String, val keywords: String) {
    General(0, Glyph.Settings, "常规", "General", "选择界面语言和阅读时的默认行为。",
        "Choose the app language and how to follow the story.", "界面语言 简体中文 英文 English interface language 跟随 自动滚动 最新剧情 scroll follow"),
    Appearance(0, Glyph.Type, "外观", "Appearance", "调整界面密度和故事正文排版。",
        "Adjust interface density and story typography.", "字号 字体 行距 密度 紧凑 舒展 字体大小 text size font line spacing density"),
    Story(1, Glyph.Spark, "开局默认值", "Story defaults", "这些值会预填到新故事，可在建房时修改。",
        "These values prefill new stories. You can change them before creating a room.", "故事语言 人数 玩家数量 回合时限 行动秒数 单人 多人 新故事 timer timeout players solo multiplayer"),
    Shelf(1, Glyph.Library, "故事书架", "Story library", "决定书架优先展示哪些故事和入口。",
        "Choose what the library shows up front.", "继续上次 最近续玩 排序 标题 resume recent sort title"),
    Models(2, Glyph.Link, "模型连接", "Model connections", "管理提供商、接口和用于新故事的模型。",
        "Manage providers, endpoints, and the default for new stories.", "厂商 API Key 接口 基础地址 模型ID 验证 DeepSeek OpenAI Ollama Responses endpoint provider test connection"),
    Usage(2, Glyph.Usage, "用量", "Usage", "按模型查看已记录的调用与 Token 用量。",
        "Inspect recorded model calls and token usage.", "统计 输入 输出 缓存 调用 使用量 token statistics calls cache"),
    Storage(3, Glyph.Folder, "存储", "Storage", "查看存档位置，或安排下次启动时迁移。",
        "Access the save folder or schedule a move on the next launch.", "数据 位置 路径 文件夹 目录 迁移 database data folder path move")
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
internal fun SettingsWorkspace(lib: Library, locale: String, prefs: WorkspacePreferences, busy: Boolean,
    revision: Int, previewArea: String?, error: String, note: String, back: () -> Unit, setLocale: (String) -> Unit,
    update: (WorkspacePreferences) -> Unit, notify: (String) -> Unit, runJob: (suspend () -> Unit) -> Unit,
    openGuide: () -> Unit, backLabel: String? = null) {
    fun t(zh: String, en: String) = tr(locale, zh, en)
    var area by remember { mutableStateOf(SettingsArea.entries.firstOrNull { it.name == previewArea } ?: SettingsArea.General) }
    var query by remember { mutableStateOf("") }
    val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val results = if (words.isEmpty()) emptyList() else SettingsArea.entries.filter { item ->
        val index = listOf(item.zh, item.en, item.detailsZh, item.detailsEn, item.keywords, t(item.zh, item.en), t(item.detailsZh, item.detailsEn)).joinToString(" ")
        words.all { index.contains(it, ignoreCase = true) }
    }
    fun choose(selected: SettingsArea) {
        if (!busy) {
            area = selected
            query = ""
        }
    }
    val pane: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier.background(Color.White), contentAlignment = Alignment.TopCenter) {
            key(area, words.isNotEmpty()) {
                Column(Modifier.widthIn(max = 820.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = if (LocalDesktop.current) 28.dp else 17.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(15.dp)) {
                    if (error.isNotBlank()) Notice(error, error = true)
                    if (note.isNotBlank()) Notice(note)
                    if (words.isNotEmpty()) {
                        PageTitle(t("设置搜索", "Settings search"))
                        if (results.isEmpty()) {
                            SettingsGroup(t("没有匹配项", "No matching settings")) {
                                Text(t("试试「语言」「模型」或「存储」。", "Try “language”, “model”, or “storage”."),
                                    color = Muted, style = MaterialTheme.typography.body2)
                            }
                        } else for (item in results) {
                            Surface(onClick = { choose(item) }, enabled = !busy, color = GroupBackground,
                                border = BorderStroke(1.dp, Line), shape = CardShape) {
                                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                                    Symbol(item.glyph, Modifier.size(18.dp), Accent)
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(t(item.zh, item.en), fontWeight = FontWeight.SemiBold)
                                        Text(t(item.detailsZh, item.detailsEn), color = Muted, style = MaterialTheme.typography.body2)
                                    }
                                    Symbol(Glyph.Arrow, Modifier.size(16.dp), Muted)
                                }
                            }
                        }
                    } else {
                        PageTitle(t(area.zh, area.en), t(area.detailsZh, area.detailsEn))
                        when (area) {
                            SettingsArea.General -> {
                                SettingsGroup(t("语言", "Language")) {
                                    SettingRow(t("界面语言", "Interface language"),
                                        t("用于导航、按钮和状态提示。", "Applies to navigation, buttons, and status labels.")) {
                                        Options(languages.map { it.label }, languages.indexOfFirst { it.code == locale }.coerceAtLeast(0)) {
                                            setLocale(languages[it].code)
                                        }
                                    }
                                }
                                SettingsGroup(t("阅读行为", "Reading behavior")) {
                                    val title = t("跟随最新剧情", "Follow new passages")
                                    SettingRow(title, t("在阅读区底部时，新段落发布后自动滚动。", "Scroll to a new passage when you are near the bottom.")) {
                                        PreferenceSwitch(title, prefs.followNewPassages) { update(prefs.copy(followNewPassages = it)) }
                                    }
                                }
                                SettingsGroup(t("使用帮助", "Help")) {
                                    SettingRow(t("操作引导", "Getting started guide"), "") {
                                        Secondary(t("查看引导", "View guide"), openGuide, !busy)
                                    }
                                }
                            }
                            SettingsArea.Appearance -> {
                                if (LocalDesktop.current) SettingsGroup(t("桌面布局", "Desktop layout")) {
                                    SettingRow(t("界面密度", "Interface density"),
                                        t("控制列表、表单和导航的间距。", "Sets spacing in lists, forms, and navigation.")) {
                                        Options(listOf(t("紧凑", "Compact"), t("舒展", "Comfortable")), if (prefs.compact) 0 else 1) {
                                            update(prefs.copy(compact = it == 0))
                                        }
                                    }
                                }
                                SettingsGroup(t("故事与回放", "Story and replay")) {
                                    SettingRow(t("正文字号", "Text size"), t("调整故事和回放的文字大小。", "Changes the size of story and replay text.")) {
                                        val sizes = WorkspacePreferences.readingSizes
                                        Options(sizes.map { it.toString() }, sizes.indexOf(prefs.readingSize)) {
                                            update(prefs.copy(readingSize = sizes[it]))
                                        }
                                    }
                                    Divider(color = Line)
                                    SettingRow(t("段落行距", "Line spacing"), t("调整每行正文之间的空间。", "Sets spacing between lines of story text.")) {
                                        Options(listOf(t("紧密", "Narrow"), t("标准", "Standard"), t("宽松", "Wide")), prefs.spacing.ordinal) {
                                            update(prefs.copy(spacing = ReadingSpacing.entries[it]))
                                        }
                                    }
                                }
                            }
                            SettingsArea.Story -> SettingsGroup(t("新故事", "New stories")) {
                                SettingRow(t("默认故事语言", "Default story language"),
                                    t("决定新故事的叙事语言和可选世界。", "Sets the narrative language and available worlds.")) {
                                    Options(listOf(t("跟随界面", "Match the interface")) + languages.map { it.label }, prefs.storyLanguage.ordinal) {
                                        update(prefs.copy(storyLanguage = StoryLanguage.entries[it]))
                                    }
                                }
                                Divider(color = Line)
                                SettingRow(t("默认玩家人数", "Default player count"),
                                    t("创建故事时预选单人或多人。", "Preselects solo or a multiplayer room.")) {
                                    Options((1..4).map { count -> t("{count} 人", "{count} players").replace("{count}", count.toString()) }, prefs.players - 1) {
                                        update(prefs.copy(players = it + 1))
                                    }
                                }
                                Divider(color = Line)
                                SettingRow(t("默认行动时限", "Default turn time"),
                                    t("预填玩家提交行动的时间。", "Prefills how long players have to submit an action.")) {
                                    val times = WorkspacePreferences.turnTimes
                                    Options(times.map { if (it == 0) t("不限时", "Unlimited") else t("{count} 秒", "{count} seconds").replace("{count}", it.toString()) },
                                        times.indexOf(prefs.turnSeconds)) { update(prefs.copy(turnSeconds = times[it])) }
                                }
                            }
                            SettingsArea.Shelf -> SettingsGroup(t("书架偏好", "Library preferences")) {
                                val resume = t("显示继续上次", "Show continue playing")
                                SettingRow(resume, t("显示本机最近打开、仍可续玩的故事。", "Show the last playable story opened on this device.")) {
                                    PreferenceSwitch(resume, prefs.showContinue) { update(prefs.copy(showContinue = it)) }
                                }
                                Divider(color = Line)
                                SettingRow(t("默认排序", "Default sort order"), t("选择书架列表初次打开时的排序。", "Choose how stories are sorted when the library opens.")) {
                                    Options(listOf(t("最近打开", "Recently opened"), t("按标题", "By title")), prefs.shelfOrder.ordinal) {
                                        update(prefs.copy(shelfOrder = ShelfOrder.entries[it]))
                                    }
                                }
                            }
                            SettingsArea.Models -> ModelSettings(lib, locale, busy, revision, notify, runJob)
                            SettingsArea.Usage -> UsageSettings(lib, locale, revision)
                            SettingsArea.Storage -> StorageSettings(lib, locale, notify, runJob)
                        }
                    }
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(SettingsBackground)
        .padding(if (LocalDesktop.current) 13.dp else 0.dp)) {
        val split = maxWidth >= 730.dp && LocalDesktop.current
        val frame = Modifier.fillMaxSize().clip(WorkspaceShape).border(1.dp, Line, WorkspaceShape)
        if (split) Row(frame) {
            Column(Modifier.width(211.dp).fillMaxHeight().background(SettingsBackground).padding(12.dp)) {
                SettingsHeader(t("控制面板", "Settings"), backLabel ?: t("返回书架", "Back to library"), back)
                Spacer(Modifier.height(6.dp))
                SearchBox(query, { query = it }, t("搜索设置", "Search settings"), t("清空搜索", "Clear search"), Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    val groupNames = listOf(t("应用", "App"), t("故事", "Stories"), t("模型与服务", "Models & services"), t("数据", "Data"))
                    for ((group, name) in groupNames.withIndex()) {
                        Text(name, Modifier.padding(start = 9.dp, top = 8.dp, bottom = 4.dp),
                            color = Muted, style = MaterialTheme.typography.caption)
                        SettingsArea.entries.filter { it.group == group }.forEach { item ->
                            val selected = area == item && words.isEmpty()
                            Row(Modifier.fillMaxWidth().clip(ControlShape).background(if (selected) Tint else Color.Transparent)
                                .selectable(selected, enabled = !busy, role = Role.Tab, onClick = { choose(item) })
                                .heightIn(min = 34.dp).padding(horizontal = 9.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                Symbol(item.glyph, Modifier.size(17.dp), if (selected) Accent else Muted)
                                Text(t(item.zh, item.en), color = if (selected) Accent else Ink,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                            }
                        }
                    }
                }
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(Line))
            pane(Modifier.weight(1f).fillMaxHeight())
        } else Column(frame) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingsHeader(t("控制面板", "Settings"), backLabel ?: t("返回书架", "Back to library"), back)
                SearchBox(query, { query = it }, t("搜索设置", "Search settings"), t("清空搜索", "Clear search"), Modifier.fillMaxWidth())
                if (words.isEmpty()) SettingsMenu(t(area.zh, area.en), !busy) { close ->
                    for (item in SettingsArea.entries) DropdownMenuItem(onClick = { close(); choose(item) }) {
                        Symbol(item.glyph, Modifier.size(17.dp), if (item == area) Accent else Muted)
                        Spacer(Modifier.width(8.dp))
                        Text(t(item.zh, item.en), fontWeight = if (item == area) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
            Divider(color = Line)
            pane(Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun SettingsHeader(title: String, backLabel: String, back: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).padding(start = 4.dp), fontSize = 16.sp, color = Ink, fontWeight = FontWeight.Bold)
        IconButton(onClick = back, modifier = Modifier.size(if (LocalDesktop.current) 34.dp else 44.dp)) {
            IconGlyph(Glyph.Back, backLabel)
        }
    }
}

@Composable
internal fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = CardShape, color = GroupBackground) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            SectionTitle(title)
            content()
        }
    }
}

@Composable
internal fun SettingRow(title: String, description: String, control: @Composable () -> Unit) {
    val label: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = Ink, fontWeight = FontWeight.Medium)
            Text(description, color = Muted, style = MaterialTheme.typography.body2)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 425.dp) Row(Modifier.fillMaxWidth().heightIn(min = 55.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(Modifier.weight(1f)) { label() }
            control()
        } else Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            label()
            control()
        }
    }
}

@Composable
internal fun Options(items: List<String>, selected: Int, choose: (Int) -> Unit) {
    SettingsMenu(items[selected.coerceIn(items.indices)], true) { close ->
        items.forEachIndexed { i, item ->
            DropdownMenuItem(onClick = { close(); choose(i) }) {
                Text(item, color = if (i == selected) Accent else Ink,
                    fontWeight = if (i == selected) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun PreferenceSwitch(title: String, checked: Boolean, select: (Boolean) -> Unit) {
    Switch(checked, select, modifier = Modifier.semantics { contentDescription = title },
        colors = SwitchDefaults.colors(checkedThumbColor = Accent, uncheckedTrackColor = Muted))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UsageSettings(lib: Library, locale: String, revision: Int) {
    fun t(zh: String, en: String) = tr(locale, zh, en)
    var refresh by remember { mutableIntStateOf(0) }
    val usage = remember(revision, refresh) { lib.usage() }
    val models = usage.map { it.s("model") }.distinct().sorted()
    var filter by remember { mutableStateOf<String?>(null) }
    val rows = usage.filter { filter !in models || it["model"] == filter }
    SettingsGroup(t("总览", "Overview")) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (models.size > 1) Options(listOf(t("全部模型", "All models")) + models, models.indexOf(filter) + 1) {
                filter = models.getOrNull(it - 1)
            }
            Secondary(t("刷新", "Refresh"), { refresh++ })
        }
        if (rows.isEmpty()) Text(t("尚无故事模型外调记录。", "No external story calls recorded."), color = Muted)
        else FlowRow(horizontalArrangement = Arrangement.spacedBy(25.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((name, column) in listOf(t("调用", "Calls") to "calls", t("输入 Token", "Input tokens") to "input",
                t("输出 Token", "Output tokens") to "output", t("缓存 Token", "Cached tokens") to "cached")) {
                val values = rows.mapNotNull { it[column]?.toLongOrNull() }
                Column {
                    Text(if (values.isEmpty()) "—" else values.sum().toString(), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(name, color = Muted, style = MaterialTheme.typography.caption)
                }
            }
        }
    }
    if (rows.isNotEmpty()) SettingsGroup(t("调用明细", "Call details")) {
        rows.sortedWith(compareBy({ it["model"] }, { it["purpose"] })).forEachIndexed { index, row ->
            if (index > 0) Divider(color = Line)
            SettingRow(row.s("model") + " · " + row.s("purpose"),
                t("输入", "In") + " ${row["input"] ?: "—"}  ·  " + t("输出", "Out") + " ${row["output"] ?: "—"}") {
                Badge(t("调用", "Calls") + " · " + row.s("calls"))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StorageSettings(lib: Library, locale: String, notify: (String) -> Unit, runJob: (suspend () -> Unit) -> Unit) {
    fun t(zh: String, en: String) = tr(locale, zh, en)
    var pending by remember { mutableStateOf(lib.platform.secrets.get("pending-directory").orEmpty()) }
    SettingsGroup(t("当前存档", "Current saves")) {
        SettingRow(t("本机数据目录", "Data folder"), lib.directory.absolutePath) {
            if (LocalDesktop.current) Secondary(t("打开文件夹", "Open folder"), {
                runJob {
                    if (!withContext(Dispatchers.IO) { lib.platform.openDirectory(lib.directory) })
                        notify(t("未能打开文件夹，可以复制路径后手动访问。", "Couldn't open the folder. Copy the path to access it."))
                }
            })
        }
        Link(t("复制路径", "Copy path")) {
            lib.platform.copy(lib.directory.absolutePath)
            notify(t("已复制数据目录", "Data folder path copied"))
        }
    }
    SettingsGroup(t("迁移存档", "Move saves")) {
        SettingRow(t("数据位置", "Storage location"), t("下次启动时复制并校验存档，再切换目录。",
            "On next launch, DeepFantasy copies and checks your saves before switching folders.")) {
            Secondary(t("选择数据位置", "Choose location"), {
                lib.platform.chooseDirectory { dir ->
                    if (dir != null) {
                        lib.platform.secrets.put("pending-directory", dir.absolutePath)
                        pending = dir.absolutePath
                    }
                }
            })
        }
        if (pending.isNotBlank()) {
            Notice(t("等待迁移至 ", "Pending move to ") + pending)
            Link(t("取消迁移", "Cancel move")) {
                lib.platform.secrets.put("pending-directory", "")
                pending = ""
            }
        }
        if (!lib.platform.secrets.get("storage-error").isNullOrBlank())
            Notice(t("上次迁移未完成，已打开原存档。", "The last move failed. Your original saves are open."), error = true)
    }
}
