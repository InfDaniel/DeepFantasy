package story.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import story.client.Library
import story.contracts.*
import story.domain.*
import story.runtime.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorldLibrary(lib: Library, locale: String, language: String, changeLanguage: (String) -> Unit,
    worlds: List<JsonObject>, loaded: Boolean, busy: Boolean, play: (String) -> Unit, generate: () -> Unit,
    notify: (String) -> Unit, runJob: (suspend () -> Unit) -> Unit) {
    fun t(zh: String, en: String) = tr(locale, zh, en)
    var editing by remember(language) { mutableStateOf(false) }
    var name by remember(language) { mutableStateOf("") }
    var setting by remember(language) { mutableStateOf("") }
    var archive by remember { mutableStateOf(false) }
    var expanded by remember(language) { mutableStateOf<String?>(null) }
    PageTitle(t("世界馆", "World library"), t("保存共同的背景和开场。同一世界可以多次开局，每次由玩家重新建角。",
        "Save a shared setting and opening. Each new story in a world can have a different cast."))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Act(t("生成新世界", "Generate a world"), !busy, Glyph.Spark, onClick = generate)
        Secondary(t("编写或导入背景", "Write or import"), { editing = !editing }, !busy)
    }
    if (editing) Panel {
        SectionTitle(t("编写世界背景", "Write a setting"))
        Field(name, { name = it.take(120) }, t("世界名称", "World title"))
        Field(setting, { setting = it }, t("世界背景", "Setting"), 3)
        val bytes = setting.toByteArray().size
        if (bytes > 12000) Notice(t("背景超过 12 KB，请缩短后保存。", "This setting exceeds 12 KB. Shorten it to save."), error = true)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Act(t("保存世界", "Save world"), !busy && name.isNotBlank() && bytes <= 12000 && setting.isNotBlank()) {
                runJob {
                    expanded = withContext(Dispatchers.IO) { lib.engine.db.tx { lib.engine.publishWorld(lib.principal, worldSpec(language,name.trim(),setting.trim())) } }
                    name = ""; setting = ""; editing = false; archive = false
                    notify(t("世界已保存。", "World saved."))
                }
            }
            Link(t("导入 TXT / MD", "Import TXT / MD")) { lib.platform.importText { if (it != null) setting = it } }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Tabs(listOf(t("在架", "Available"), t("已归档", "Archived")), if (archive) 1 else 0) { archive = it == 1 }
        Options(languages.map { it.label }, languages.indexOfFirst { it.code == language }.coerceAtLeast(0)) { if (!busy) changeLanguage(languages[it].code) }
    }
    val listed = worlds.filter { it.flag("archived") == archive }.sortedBy { it.getValue("preview").jsonObject.str("title") }
    if (!loaded) LinearProgressIndicator(Modifier.fillMaxWidth())
    else if (listed.isEmpty()) Text(if (archive) t("还没有已归档的世界。", "No archived worlds.") else t("这里还没有这个语言的世界。", "No worlds in this language yet."), color = Muted)
    listed.forEach { w ->
        val preview = w.getValue("preview").jsonObject
        val id = w.str("id")
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Symbol(Glyph.Worlds, Modifier.size(18.dp), Accent)
                SectionTitle(preview.str("title"))
            }
            Text(preview.str("synopsis"), maxLines = if (expanded == id) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis, color = Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!archive) Secondary(t("在此世界开局", "Start a story here"), { play(id) }, !busy)
                if (preview.str("synopsis").length > 85) Link(if (expanded == id) t("收起背景", "Collapse") else t("阅读全文", "Read background")) { expanded = if (expanded == id) null else id }
                Link(if (archive) t("恢复", "Restore") else t("归档", "Archive")) { runJob { withContext(Dispatchers.IO) {
                    lib.call("world.manage", obj("world" to id, "action" to if (archive) "RESTORE" else "ARCHIVE"))
                } } }
            }
        }
    }
}
