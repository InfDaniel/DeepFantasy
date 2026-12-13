package story.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.JsonObject
import story.client.ShelfOrder
import story.client.WorkspacePreferences
import story.contracts.flag
import story.contracts.str
import story.domain.tr
import java.text.Collator
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Bookshelf(rooms: List<JsonObject>, visits: Map<String, Long>, loaded: Boolean, locale: String,
    prefs: WorkspacePreferences, create: () -> Unit, join: () -> Unit,
    reconnect: (() -> Unit)?, railVisible: Boolean, open: (JsonObject) -> Unit) {
    fun t(zh: String, en: String) = tr(locale, zh, en)
    val desktop = LocalDesktop.current
    val dense = LocalCompact.current
    val count = t("{count} 个故事", "{count} stories").replace("{count}", rooms.size.toString())
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(ShelfFilter.All) }
    var order by remember(prefs.shelfOrder) { mutableStateOf(prefs.shelfOrder) }
    val collator = remember(locale) { Collator.getInstance(Locale.forLanguageTag(locale)) }
    val byTitle = compareBy<JsonObject, String>(collator) { it.str("title") }.thenBy { it.str("id") }
    val byRecent = compareByDescending<JsonObject> { visits[it.str("id")] ?: 0L }.then(byTitle)
    val filtered = remember(rooms, visits, query, filter, order, locale) {
        rooms.filter { filter.accepts(it.str("lifecycle")) && it.str("title").contains(query.trim(), ignoreCase = true) }
            .sortedWith(if (order == ShelfOrder.Recent) byRecent else byTitle)
    }
    val resume = if (prefs.showContinue) rooms.filter {
        it.str("id") in visits && it.flag("canResume") && it.str("lifecycle") in setOf("RUNNING", "LOBBY", "SEALED")
    }.minWithOrNull(byRecent) else null
    if (desktop) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            PageTitle(t("故事书架", "Story library"))
            if (loaded && rooms.isNotEmpty()) Text(count, style = MaterialTheme.typography.body2, color = Muted)
        }
        if (!railVisible) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Act(t("创建故事", "New story"), icon = Glyph.Plus, onClick = create)
                Secondary(t("加入房间", "Join room"), join)
            }
        }
    } else {
        PageTitle(t("故事书架", "Story library"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Act(t("创建故事", "New story"), icon = Glyph.Plus, onClick = create)
            Secondary(t("加入房间", "Join room"), join)
        }
    }
    if (desktop && resume != null) {
        val inLobby = resume.str("lifecycle") == "LOBBY"
        Row(Modifier.fillMaxWidth().clip(CardShape).background(Tint).padding(20.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Symbol(Glyph.History, Modifier.size(24.dp), Accent)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(t("最近打开", "Last opened"), color = Muted, style = MaterialTheme.typography.caption)
                SectionTitle(resume.str("title"))
            }
            Act(if (inLobby) t("继续准备", "Prepare") else t("继续故事", "Continue"), icon = Glyph.Arrow) { open(resume) }
        }
    }
    if (!desktop && resume != null) ShelfShortcut(t("继续上次", "Continue playing"), resume.str("title"),
        Glyph.History, true, Modifier.widthIn(max = 460.dp).fillMaxWidth()) { open(resume) }
    if (reconnect != null) Link(t("重连主机", "Reconnect to host"), reconnect)
    if (!desktop) Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        SectionTitle(t("我的故事", "My stories"))
        if (loaded && rooms.isNotEmpty()) Text(count, style = MaterialTheme.typography.body2, color = Muted)
    }
    if (rooms.isNotEmpty()) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val labels = listOf(t("全部", "All"), t("待开场", "Lobby"), t("进行中", "In progress"), t("已封存", "Completed"))
            val filters: @Composable () -> Unit = {
                Tabs(labels, filter.ordinal) { filter = ShelfFilter.entries[it] }
            }
            val sort: @Composable () -> Unit = {
                Options(listOf(t("最近打开", "Recently opened"), t("按标题", "By title")), order.ordinal) {
                    order = ShelfOrder.entries[it]
                }
            }
            if (maxWidth >= 720.dp) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SearchBox(query, { query = it }, t("按标题搜索故事", "Search stories by title"), t("清空搜索", "Clear search"),
                    Modifier.weight(1f))
                filters()
                sort()
            } else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                SearchBox(query, { query = it }, t("按标题搜索故事", "Search stories by title"), t("清空搜索", "Clear search"),
                    Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    filters()
                    sort()
                }
            }
        }
    }
    if (!loaded) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    } else if (rooms.isEmpty()) {
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                BookTile()
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(t("书架还是空的", "Your library is empty"), fontWeight = FontWeight.SemiBold)
                    Text(t("创建故事或加入房间后，可以在这里续玩。", "Stories you create or join will be here when you return."),
                        style = MaterialTheme.typography.body2, color = Muted)
                }
            }
        }
    } else if (filtered.isEmpty()) {
        Panel {
            Text(t("没有符合条件的故事。", "No stories match this search."), color = Muted)
            Link(t("清除搜索和筛选", "Clear search and filters")) { query = ""; filter = ShelfFilter.All }
        }
    } else {
        Column(Modifier.fillMaxWidth().clip(CardShape).background(Color.White)) {
            for ((index, room) in filtered.withIndex()) {
                val state = room.str("lifecycle")
                val status = when (state) {
                    "LOBBY" -> t("待开场", "In lobby")
                    "RUNNING" -> t("进行中", "In progress")
                    "SEALED" -> t("收尾中", "Ending")
                    "COMPLETED" -> t("已封存", "Completed")
                    "ARCHIVED" -> t("已归档", "Archived")
                    else -> state
                }
                val mode = if (room.str("mode") == "SOLO") t("单人", "Solo") else t("多人", "Multiplayer")
                val language = if (room.str("storyLanguage") == "en") "English" else "简体中文"
                if (index > 0) Divider(color = Line)
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button,
                        onClickLabel = t("打开故事", "Open story")) { open(room) }
                        .padding(horizontal = 16.dp, vertical = if (dense) 12.dp else 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    BookTile()
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (dense) 2.dp else 4.dp)) {
                        Text(room.str("title"), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("$mode · $language", style = MaterialTheme.typography.caption, color = Muted)
                    }
                    Badge(status, state == "RUNNING")
                    Symbol(Glyph.Arrow, Modifier.size(17.dp), Muted)
                }
            }
        }
    }
}

private enum class ShelfFilter {
    All, Lobby, Running, Completed;

    fun accepts(state: String): Boolean = when (this) {
        All -> true
        Lobby -> state == "LOBBY"
        Running -> state == "RUNNING" || state == "SEALED"
        Completed -> state == "COMPLETED"
    }
}

@Composable
private fun ShelfShortcut(label: String, title: String, glyph: Glyph, featured: Boolean, modifier: Modifier,
    onClick: () -> Unit) {
    val fill = if (featured) Tint else Color.White
    Row(modifier.clip(CardShape).background(fill)
        .clickable(role = Role.Button, onClick = onClick).heightIn(min = 63.dp).padding(horizontal = 11.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Box(Modifier.size(34.dp).clip(ControlShape).background(if (featured) Color.White else Tint),
            contentAlignment = Alignment.Center) { Symbol(glyph, Modifier.size(19.dp), Accent) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(title, style = MaterialTheme.typography.body2, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Symbol(Glyph.Arrow, Modifier.size(16.dp), Muted)
    }
}

@Composable
private fun BookTile() {
    val fill = Paper
    val ink = Muted
    val compact = LocalCompact.current
    Box(Modifier.size(if (compact) 34.dp else 43.dp).clip(ControlShape).background(fill), contentAlignment = Alignment.Center) {
        Symbol(Glyph.Library, Modifier.size(if (compact) 18.dp else 23.dp), ink)
    }
}

