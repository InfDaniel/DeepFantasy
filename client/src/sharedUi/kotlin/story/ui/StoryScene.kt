package story.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import story.client.ReadingSpacing
import story.client.Library
import story.contracts.*
import story.domain.tr
import story.runtime.*

@Composable
internal fun StoryPassage(piece: JsonObject, locale: String) {
    val kind = piece.opt("kind")
    val round = piece.opt("round")
    val label = when {
        kind == "PROLOGUE" -> tr(locale, "序幕", "Prologue")
        kind == "EPILOGUE" -> tr(locale, "尾声", "Epilogue")
        kind == "BROADCAST" && round == "0" -> tr(locale, "世界背景", "World background")
        round != null && round != "0" -> tr(locale, "第 {round} 轮", "Round {round}").replace("{round}", round)
        else -> tr(locale, "开场", "Opening")
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(label, color = Accent, style = MaterialTheme.typography.caption, fontWeight = FontWeight.SemiBold)
            Divider(Modifier.weight(1f), color = Line)
        }
        val readingSize = LocalReadingSize.current
        Text(piece.str("text"), color = Ink, fontFamily = FontFamily.Default, fontSize = readingSize.sp,
            lineHeight = (readingSize * LocalStorySpacing.current.multiplier).sp)
    }
}

@Composable
internal fun CharacterIntroduction(character: JsonObject, locale: String) {
    val background = character.opt("background") ?: return
    val separator = tr(locale, "、", ", ")
    val traits = (character["traits"] as? JsonArray).orEmpty().joinToString(separator) { it.jsonPrimitive.content }
    Panel {
        Text(tr(locale, "你的角色", "Your character"), color = Accent,
            style = MaterialTheme.typography.caption, fontWeight = FontWeight.SemiBold)
        SectionTitle(character.str("name"))
        Text(background, color = Ink, style = MaterialTheme.typography.body2)
        if (traits.isNotBlank()) Text(traits, color = Muted, style = MaterialTheme.typography.caption)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StoryScene(lib: Library, room: String, view: JsonObject, progress: Row?, locale: String, busy: Boolean,
    offline: Boolean, error: String, note: String, gutter: Dp,
    scrollbar: @Composable BoxScope.(LazyListState) -> Unit, toggleFocus: (() -> Unit)?, focused: Boolean, go: (String) -> Unit,
    runJob: (suspend () -> Unit) -> Unit) {
    fun t(zh: String, en: String) = tr(locale, zh, en)
    val point = view["point"] as? JsonObject
    val me = view["current"] as? JsonObject
    val recent = view.getValue("pieces").jsonArray.map { it.jsonObject }.asReversed()
    var pieces by remember(room) { mutableStateOf(recent) }
    val finished = view.str("lifecycle") == "COMPLETED"
    var showActions by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var requestedPages by remember(room) { mutableIntStateOf(1) }
    var loadedPages by remember(room) { mutableIntStateOf(0) }
    var loadingEarlier by remember(room) { mutableStateOf(false) }
    var historyError by remember(room) { mutableStateOf(false) }
    val hasEarlier = pieces.lastOrNull()?.opt("previous") != null
    val latestIndex = (pieces.size - 1 + if (hasEarlier) 1 else 0).coerceAtLeast(0)
    val follow = LocalFollowStory.current
    LaunchedEffect(recent, offline, requestedPages) {
        val initial = loadedPages == 0
        val nextPublication = recent.firstOrNull()?.opt("id")
        val changed = nextPublication != null && nextPublication != pieces.firstOrNull()?.opt("id")
        val nearLatest = list.layoutInfo.visibleItemsInfo.any { it.index == latestIndex }
        try {
            if (changed) {
                val known = pieces.firstOrNull()?.str("id")
                val prefix = if (known == null || recent.any { it.str("id") == known } ||
                    recent.last().opt("previous") == known) recent
                else withContext(Dispatchers.IO) { lib.historyPage(room, null, offline) }.ifEmpty { recent }
                val overlaps = known != null && (prefix.any { it.str("id") == known } ||
                    prefix.last().opt("previous") == known)
                pieces = if (overlaps) (prefix.takeWhile { it.str("id") != known } + pieces)
                    .distinctBy { it.str("id") } else prefix
            }
            if (loadedPages != requestedPages) {
                val oldest = pieces.lastOrNull()?.takeIf { it.opt("previous") != null }
                if (oldest != null) {
                    loadingEarlier = true
                    val earlier = withContext(Dispatchers.IO) { lib.historyPage(room, oldest.str("id"), offline) }
                    pieces = (pieces + earlier).distinctBy { it.str("id") }
                    historyError = earlier.isEmpty()
                }
                loadedPages = requestedPages
            }
            val newest = pieces.firstOrNull()
            if (newest != null && ((initial && newest.opt("round") != "0") || (changed && nearLatest && follow))) {
                list.requestScrollToItem(pieces.lastIndex + if (pieces.last().opt("previous") != null) 1 else 0)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            historyError = true
        } finally {
            loadingEarlier = false
        }
    }
    BoxWithConstraints(Modifier.widthIn(max = 840.dp).fillMaxSize()) {
        val composerLimit = maxHeight * if (maxHeight < 410.dp) .72f else .54f
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = gutter).padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (me != null) {
                    TextButton(onClick = { go("status") }, modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(0.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Symbol(Glyph.Person, Modifier.size(18.dp), Accent)
                            Column {
                                Text(me.str("name"), color = Accent, fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                (view["summary"] as? JsonObject)?.opt("value")?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, color = Muted, style = MaterialTheme.typography.caption,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                } else Spacer(Modifier.weight(1f))
                if (toggleFocus != null) Link(if (focused) t("返回行动", "Return to play") else t("专注阅读", "Focus reading")) { toggleFocus() }
                if (pieces.size > 2) Link(t("最新", "Latest")) { scope.launch { list.scrollToItem(latestIndex) } }
                Badge(when {
                    offline -> t("离线", "Offline")
                    finished -> t("已封存", "Completed")
                    view.flag("paused") -> t("已暂停", "Paused")
                    else -> t("进行中", "In progress")
                }, !offline && !finished && !view.flag("paused"))
                Box {
                    IconButton(onClick = { showActions = true }) { IconGlyph(Glyph.More, t("故事操作", "Story actions")) }
                    DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
                        DropdownMenuItem(onClick = { showActions = false; go("replay") }) { Text(t("回放与导出", "Replay & export")) }
                        if (lib.peer == null && point != null) {
                            DropdownMenuItem(enabled = !offline && !busy, onClick = {
                                showActions = false
                                runJob { withContext(Dispatchers.IO) {
                                    lib.send(room, "round.closeSubmissions", obj("round" to view.str("activeRoundId")))
                                } }
                            }) { Text(t("提前收窗", "Close submissions")) }
                            DropdownMenuItem(enabled = !offline && !busy, onClick = {
                                showActions = false
                                runJob { withContext(Dispatchers.IO) {
                                    lib.send(room, "ending.propose", obj("room" to room, "visibleSeq" to view.num("visibleSeq")))
                                } }
                            }) { Text(t("提议终局", "Propose ending")) }
                        }
                    }
                }
            }
            val sample = (view["inferenceScope"] as? JsonObject)?.opt("label")?.startsWith("Offline fixture") == true
            if (sample) {
                Row(Modifier.fillMaxWidth().padding(horizontal = gutter), verticalAlignment = Alignment.CenterVertically) {
                    Text(t("请先在控制面板连接模型。旧版离线样例已停用，请用已保存的世界创建新故事。", "Connect a model in Settings. Legacy offline samples are disabled; start a new story with a saved world."),
                        Modifier.weight(1f), color = Muted, style = MaterialTheme.typography.caption)
                    if (lib.peer == null) Link(t("模型设置", "Model settings")) { go("settings") }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(state = list, modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = gutter, end = gutter, top = 9.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    if (hasEarlier || historyError) item(key = "earlier") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (historyError) Text(t("暂时无法读取更多历史。", "Earlier passages are temporarily unavailable."), color = Muted)
                            Secondary(if (loadingEarlier) t("正在加载…", "Loading…") else t("加载更早的剧情", "Load earlier passages"),
                                { historyError = false; requestedPages++ }, !loadingEarlier)
                        }
                    }
                    items(pieces.asReversed(), key = { it.str("id") }) { piece ->
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            if (piece.opt("kind") == "PRIVATE" && piece.opt("round") == "0" && me != null) {
                                CharacterIntroduction(me, locale)
                            }
                            StoryPassage(piece, locale)
                        }
                    }
                    item(key = "controls") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (error.isNotBlank()) Notice(error, error = true)
                            if (note.isNotBlank()) Notice(note)
                            if (point == null && !finished) {
                                TurnProgress(view, progress, locale, busy, offline) { job ->
                                    runJob { withContext(Dispatchers.IO) { lib.call("job.retry", obj("job" to job)) } }
                                }
                            }
                            if (view.flag("endingSuggested")) {
                                Notice(t("故事已抵达一个结局。你仍可继续行动，或由房主发起终局表决。",
                                    "A conclusion is available. Keep acting, or ask the host to open an ending vote."))
                            }
                            (view["endingRequest"] as? JsonObject)?.let { vote ->
                                Panel {
                                    SectionTitle(t("终局表决", "Ending vote") + "  ${vote.num("yes")}/${vote.num("total")}")
                                    if (vote.flag("canVote")) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        fun sendVote(agree: Boolean) = runJob { withContext(Dispatchers.IO) {
                                            lib.send(room, "ending.vote", obj("request" to vote.str("id"), "agree" to agree))
                                        } }
                                        Act(t("同意", "Agree"), enabled = !busy && !offline) { sendVote(true) }
                                        Secondary(t("继续游玩", "Keep playing"), { sendVote(false) }, !busy && !offline)
                                    }
                                }
                            }
                            if (finished) Link(t("回放与导出", "Replay & export")) { go("replay") }
                        }
                    }
                }
                scrollbar(list)
            }
            if (point != null && !(focused && toggleFocus != null)) {
                Box(Modifier.fillMaxWidth().padding(horizontal = gutter).padding(bottom = 12.dp)) {
                    ActionComposer(lib, room, view, point, locale, offline, busy, composerLimit, runJob)
                }
            }
        }
    }
}

@Composable
private fun TurnProgress(view: JsonObject, job: Row?, locale: String, busy: Boolean, offline: Boolean,
    retry: (String) -> Unit) {
    fun t(zh: String, en: String) = tr(locale, zh, en)
    val phase = view.str("phase")
    val stage = when (phase) {
        "LOCKED", "RESOLVING" -> t("行动裁定", "Action resolution")
        "RENDERING" -> t("故事续写", "Continuation")
        "EPILOGUE" -> t("尾声生成", "Ending generation")
        else -> t("故事推进", "Story progression")
    }
    if (job?.get("state") == "BLOCKED") {
        val reason = modelErrorMessage(job["error"], locale) ?: t("处理当前回合时出错。", "This turn could not be processed.")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Notice(t("{stage}失败。{reason} 已提交的行动已保存。", "{stage} failed. {reason} Your submitted action is saved.").replace("{stage}", stage).replace("{reason}", reason), error = true)
            Act(t("重试本轮", "Retry this turn"), !busy && !offline) { retry(job.s("id")) }
        }
        return
    }
    val message = when {
        offline -> t("连接已中断，等待重新连接。", "Connection lost. Waiting to reconnect.")
        view.flag("paused") -> t("本局已暂停。", "This story is paused.")
        job?.get("state") == "RETRY" -> t("{stage}未完成，即将自动重试…", "{stage} failed. Retrying shortly…").replace("{stage}", stage)
        phase == "COLLECTING" -> t("等待本轮行动提交…", "Waiting for actions…")
        phase in setOf("LOCKED", "RESOLVING") -> t("正在裁定行动…", "Resolving actions…")
        phase == "RENDERING" -> t("正在续写故事…", "Writing the continuation…")
        phase == "EPILOGUE" -> t("正在生成尾声…", "Writing the ending…")
        else -> t("正在推进故事…", "Advancing the story…")
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!offline && !view.flag("paused")) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), color = Accent, strokeWidth = 2.dp)
        }
        Text(message, color = Muted, style = MaterialTheme.typography.body2)
    }
}

internal val LocalStorySpacing = staticCompositionLocalOf { ReadingSpacing.Standard }
internal val LocalFollowStory = staticCompositionLocalOf { true }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionComposer(lib: Library, room: String, view: JsonObject, point: JsonObject, locale: String,
    offline: Boolean, busy: Boolean, limit: Dp, runJob: (suspend () -> Unit) -> Unit) {
    fun t(zh: String, en: String) = tr(locale, zh, en)
    val pointId = point.str("id")
    var draft by remember(pointId) { mutableStateOf(lib.draft(room)) }
    var lastStatus by remember(pointId) { mutableStateOf("") }
    val remaining = point.opt("remainingMs")?.toLongOrNull()
    val firstRemaining = remember(pointId) { remaining }
    val sampleAt = remember(view, remaining) { System.nanoTime() }
    val writable = !busy && !offline && !view.flag("submissionsClosed") && !view.flag("paused") && remaining != 0L
    val state = point.str("status")
    val status = when {
        offline -> t("当前离线，行动草稿保存在本机。", "You’re offline. Your draft is saved on this device.")
        view.flag("paused") -> t("本局已暂停。", "This story is paused.")
        view.flag("submissionsClosed") || remaining == 0L -> t("本轮已停止收集行动。", "Submissions for this round are closed.")
        state == "READY" -> if (view.str("mode") == "SOLO") t("行动已通过，等待续写。", "Action accepted. Waiting for the next passage.") else t("已通过，等待其他玩家。", "Accepted. Waiting for other players.")
        state == "REWRITE" -> point.opt("reason").orEmpty()
        state == "CHECKING" -> t("正在检查行动…", "Checking your intent…")
        else -> lastStatus
    }
    Surface(Modifier.fillMaxWidth(), color = Color.White, shape = CardShape, border = BorderStroke(1.dp, Line),
        elevation = 1.dp) {
        val compact = LocalCompact.current
        Column(Modifier.heightIn(max = limit).verticalScroll(rememberScrollState()).padding(if (compact) 10.dp else 13.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("你的行动", "Your action"), Modifier.weight(1f), color = Ink, fontWeight = FontWeight.SemiBold)
                remaining?.let { Badge(t("剩余 {count} 秒", "{count}s left").replace("{count}", ((it + 999) / 1000).toString()), true) }
            }
            if (point.str("text") !in listOf("你打算怎么做？", "What will you do?")) Text(point.str("text"), style = MaterialTheme.typography.body2, color = Muted)
            Field(draft, { draft = it; lib.draft(room, pointId, it) }, t("动作、想法或“说出口的话”", "Actions, thoughts or “spoken words”"), 2)
            if (status.isNotBlank()) Text(status, color = if (state == "REWRITE") MaterialTheme.colors.error else Accent,
                style = MaterialTheme.typography.body2)
            FlowRow(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Secondary(t("犹豫一瞬", "Hesitate"), {
                    runJob { withContext(Dispatchers.IO) {
                        lib.send(room, "action.hesitate", obj("point" to pointId, "revision" to point.num("revision") + 1,
                            "controlRev" to point.num("controlRev")))
                    } }
                }, writable)
                Act(t("提交行动", "Submit action"), writable && draft.isNotBlank()) {
                    runJob {
                        val text = draft
                        val sentMs = ((firstRemaining ?: 0L) - (remaining ?: 0L) + (System.nanoTime() - sampleAt) / 1_000_000)
                            .coerceAtLeast(0)
                        val action = obj("point" to pointId, "revision" to point.num("revision") + 1,
                            "controlRev" to point.num("controlRev"), "window" to point.num("window"),
                            "submission" to id(), "text" to text, "ticket" to point.opt("ticket"), "sentMs" to sentMs)
                        withContext(Dispatchers.IO) {
                            if (remaining != null) lib.send(room, "action.begin",
                                JsonObject(action.filterKeys { it != "text" } + ("hash" to json(hash(text)))))
                            lib.send(room, "action.submit", action)
                        }
                        lastStatus = t("已提交", "Submitted")
                    }
                }
            }
        }
    }
}
