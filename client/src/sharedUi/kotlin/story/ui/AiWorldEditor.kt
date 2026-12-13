package story.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import story.runtime.s

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiWorldEditor(
    lib: Library, locale: String, language: String, connected: Boolean, busy: Boolean, saveOnly: Boolean,
    playSetupValid: Boolean, playSetup: @Composable () -> Unit, runJob: (suspend () -> Unit) -> Unit,
    confirm: (JsonObject) -> Unit
) {
    fun t(zh: String, en: String) = tr(locale, zh, en)
    val cacheKey = "ai:$language"
    val restored = remember(cacheKey) { lib.worldEditor(cacheKey) }
    var preferences by remember(cacheKey) { mutableStateOf(WorldPreferences.from(restored?.get("preferences") as? JsonObject)) }
    var submitted by remember(cacheKey) { mutableStateOf(WorldPreferences.from(restored?.get("submitted") as? JsonObject)) }
    var previewPreferences by remember(cacheKey) { mutableStateOf(WorldPreferences.from(restored?.get("previewPreferences") as? JsonObject)) }
    var pending by remember(cacheKey) { mutableStateOf(restored?.opt("pending")) }
    var draft by remember(cacheKey) { mutableStateOf(restored?.get("draft") as? JsonObject) }
    var showPreview by remember(cacheKey) { mutableStateOf(restored?.opt("showPreview") == "true") }
    var failure by remember(cacheKey) { mutableStateOf<String?>(null) }
    val canEdit = !busy && pending == null
    val previewHeading = remember { BringIntoViewRequester() }
    var revealPreview by remember(cacheKey) { mutableStateOf(false) }

    fun persist() = lib.saveWorldEditor(cacheKey, obj(
        "preferences" to preferences.stored(), "submitted" to submitted.stored(),
        "previewPreferences" to previewPreferences.stored(), "pending" to pending,
        "draft" to draft, "showPreview" to showPreview
    ))

    fun generate(requested: WorldPreferences) = runJob {
        failure = null
        val job = withContext(Dispatchers.IO) { lib.generateWorldDraft(language, requested) }
        submitted = requested
        pending = job
        persist()
    }

    LaunchedEffect(cacheKey, pending) {
        val job = pending ?: return@LaunchedEffect
        try {
            while (isActive) {
                val row = withContext(Dispatchers.IO) { lib.worldDraftJob(job, language) }
                when (row.s("state")) {
                    "DONE" -> {
                        draft = parse(row.s("output_json")).jsonObject
                        previewPreferences = submitted
                        showPreview = true
                        revealPreview = true
                        break
                    }
                    "BLOCKED", "STALE" -> {
                        failure = row["error"] ?: "MODEL_RESPONSE"
                        break
                    }
                }
                delay(500)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = (e as? Rejected)?.code ?: "READ_FAILED"
        }
        pending = null
        persist()
    }

    val preview = draft.takeIf { showPreview }
    Panel {
        if (preview == null) {
            SectionTitle(t("创作偏好", "Creative preferences"))
            val typeLabels = WorldType.entries.map { t(it.zh, it.en) }
            val moodLabels = WorldMood.entries.map { t(it.zh, it.en) }
            BoxWithConstraints {
                val typePicker: @Composable (Modifier) -> Unit = { modifier ->
                    WorldPreferencePicker(t("故事类型", "Story type"), typeLabels, preferences.type.ordinal, canEdit, modifier) {
                        preferences = preferences.copy(type = WorldType.entries[it]); persist()
                    }
                }
                val moodPicker: @Composable (Modifier) -> Unit = { modifier ->
                    WorldPreferencePicker(t("故事氛围", "Story mood"), moodLabels, preferences.mood.ordinal, canEdit, modifier) {
                        preferences = preferences.copy(mood = WorldMood.entries[it]); persist()
                    }
                }
                if (maxWidth >= 480.dp) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    typePicker(Modifier.weight(1f))
                    moodPicker(Modifier.weight(1f))
                } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    typePicker(Modifier.fillMaxWidth())
                    moodPicker(Modifier.fillMaxWidth())
                }
            }
            Field(preferences.idea, { preferences = preferences.copy(idea = it.take(WorldPreferences.IDEA_LIMIT)); persist() },
                t("补充想法（可选）", "Extra ideas (optional)"), 2, enabled = canEdit)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Act(t("生成世界", "Generate world"), connected && canEdit, Glyph.Spark) { generate(preferences) }
                if (draft != null) Secondary(t("返回预览", "Return to preview"), {
                    showPreview = true
                    persist()
                }, canEdit)
            }
        } else {
            Box(Modifier.bringIntoViewRequester(previewHeading)) {
                SectionTitle(t("预览与编辑", "Preview and edit"))
            }
            LaunchedEffect(revealPreview) {
                if (revealPreview) {
                    withFrameNanos { }
                    previewHeading.bringIntoView()
                    revealPreview = false
                }
            }
            val type = previewPreferences.type
            val mood = previewPreferences.mood
            Text("${t(type.zh, type.en)} · ${t(mood.zh, mood.en)}", color = Muted, style = MaterialTheme.typography.caption)
            if (previewPreferences.idea.isNotBlank()) Text(previewPreferences.idea, color = Muted, style = MaterialTheme.typography.caption)
            fun edit(field: String, value: String) {
                draft = JsonObject(requireNotNull(draft) + obj(field to value))
                persist()
            }
            val name = preview.str("title")
            val setting = preview.str("setting")
            val opening = preview.str("opening")
            Field(name, { edit("title", it.take(120)) }, t("世界名称", "World title"), enabled = canEdit)
            Field(setting, { edit("setting", it) }, t("世界背景", "Setting"), 6, enabled = canEdit)
            Field(opening, { edit("opening", it) }, t("故事开场", "Story opening"), 4, enabled = canEdit)
            val settingSize = setting.trim().toByteArray().size
            val openingSize = opening.trim().length
            if (settingSize > 12000) Notice(t("背景超过 12 KB，请缩短后保存。", "This setting exceeds 12 KB. Shorten it to save."), true)
            if (openingSize > 2600) Notice(t("开场超过 2600 字符，请缩短后保存。", "The opening exceeds 2,600 characters. Shorten it to save."), true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Secondary(t("按相同偏好重新生成", "Regenerate with the same preferences"), { generate(previewPreferences) }, connected && canEdit)
                Secondary(t("调整创作偏好", "Adjust preferences"), { showPreview = false; persist() }, canEdit)
            }
            val valid = name.isNotBlank() && settingSize in 1..12000 && openingSize in 1..2600
            if (!saveOnly) {
                Divider(color = Line)
                playSetup()
            }
            Act(if (saveOnly) t("保存世界", "Save world") else t("下一步 · 开场准备", "Continue to lobby"),
                valid && canEdit && (saveOnly || connected && playSetupValid), Glyph.Arrow) {
                confirm(worldSpec(language, name.trim(), setting.trim(), opening.trim()))
            }
        }
        if (pending != null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(t("正在生成世界背景和开场…", "Writing the setting and opening…"), color = Muted)
        }
        failure?.let {
            Notice(modelErrorMessage(it, locale) ?: t("未能读取生成状态，请重新生成。", "Could not read generation status. Generate again."), true)
        }
    }
}

@Composable
private fun WorldPreferencePicker(
    label: String, items: List<String>, selected: Int, enabled: Boolean, modifier: Modifier, choose: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.body2, color = Muted)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = maxWidth
            OutlinedButton(onClick = { expanded = true }, enabled = enabled, shape = ControlShape, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(items[selected], Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("▾")
                }
            }
            DropdownMenu(expanded && enabled, onDismissRequest = { expanded = false },
                modifier = Modifier.width(width).heightIn(max = 340.dp)) {
                items.forEachIndexed { index, item ->
                    DropdownMenuItem(onClick = { expanded = false; choose(index) }) {
                        Text(item, Modifier.weight(1f), color = if (index == selected) Accent else Ink)
                        if (index == selected) Text("✓", color = Accent)
                    }
                }
            }
        }
    }
}
