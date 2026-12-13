package story.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import story.client.Library
import story.client.ModelGroup
import story.client.ModelProvider
import story.domain.tr
import story.runtime.Row
import story.runtime.s

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ModelSettings(lib: Library, locale: String, busy: Boolean, revision: Int, notify: (String) -> Unit,
    runJob: (suspend () -> Unit) -> Unit) {
    fun t(zh: String, en: String) = tr(locale, zh, en)
    fun label(provider: ModelProvider?) = when (provider) {
        null -> t("尚未连接模型", "No model connected")
        ModelProvider.Custom -> t("自定义 OpenAI 兼容接口", "Custom OpenAI-compatible endpoint")
        ModelProvider.Qwen -> t("阿里云百炼 / Qwen", "Alibaba Cloud / Qwen")
        ModelProvider.Kimi -> t("月之暗面 / Kimi", "Moonshot / Kimi")
        ModelProvider.Zhipu -> t("智谱 / GLM", "Zhipu / GLM")
        ModelProvider.SiliconFlow -> t("硅基流动 / SiliconFlow", "SiliconFlow")
        else -> provider.label
    }
    fun profileTitle(row: Row): String {
        val provider = ModelProvider.of(row) ?: return label(null)
        return label(provider) + " · " + row.s("model")
    }
    val profiles = remember(revision) { lib.modelProfiles() }
    val active = profiles.first { it["active"] == "1" }
    val inactive = profiles.filterNot { it["id"] == active["id"] || it["provider"] == "FIXTURE" }
    SettingsGroup(t("新故事默认模型", "Default for new stories")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(profileTitle(active), Modifier.weight(1f), fontWeight = FontWeight.Medium)
            if (active["provider"] != "FIXTURE") Badge(if (active["local_only"] == "1") t("本机", "Local") else t("云端", "Cloud"), active = true)
        }
        Text(t("现有故事继续使用创建时绑定的模型。", "Existing stories keep the model they started with."),
            color = Muted, style = MaterialTheme.typography.body2)
        if (active["provider"] != "FIXTURE" || inactive.isNotEmpty()) FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (active["provider"] != "FIXTURE") Secondary(t("重新验证", "Test connection"), {
                runJob {
                    withContext(Dispatchers.IO) { lib.verifySavedModel(active.s("id")) }
                    notify(t("当前连接验证通过", "Connection verified"))
                }
            }, !busy)
        if (inactive.isNotEmpty()) SettingsMenu(t("切换已保存的模型", "Switch saved model"), !busy) { close ->
            inactive.forEach { row ->
                DropdownMenuItem(onClick = {
                    close()
                    runJob {
                        withContext(Dispatchers.IO) { lib.activateModel(row.s("id")) }
                        notify(t("已切换新故事默认模型", "Default model switched"))
                    }
                }) {
                    Column {
                        Text(profileTitle(row), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (row.s("endpoint").isNotBlank()) Text(row.s("endpoint"), color = Muted,
                            style = MaterialTheme.typography.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        }
    }
    var provider by remember { mutableStateOf(ModelProvider.of(active) ?: ModelProvider.DeepSeek) }
    var endpoint by remember { mutableStateOf(provider.baseUrl) }
    var model by remember { mutableStateOf("") }
    var adapter by remember { mutableStateOf(provider.defaultAdapter) }
    var key by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    SettingsGroup(t("添加模型连接", "Add a model connection")) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SettingsMenu(label(provider), !busy) { close ->
                ModelGroup.entries.forEach { group ->
                    if (group != ModelGroup.Cloud) Divider(color = Line)
                    val groupLabel = when (group) {
                        ModelGroup.Cloud -> t("云模型厂商", "Cloud providers")
                        ModelGroup.Gateway -> t("聚合平台", "Model gateways")
                        ModelGroup.Local -> t("本机服务", "Local servers")
                        ModelGroup.Custom -> t("自定义", "Custom")
                    }
                    Text(groupLabel, Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.caption, color = Muted)
                    ModelProvider.entries.filter { it.group == group }.forEach { item ->
                        DropdownMenuItem(onClick = {
                            if (provider != item) {
                                provider = item
                                endpoint = item.baseUrl
                                model = ""
                                key = ""
                                showKey = false
                                adapter = item.defaultAdapter
                            }
                            close()
                        }) { Text(label(item), fontWeight = if (item == provider) FontWeight.SemiBold else FontWeight.Normal) }
                    }
                }
            }
            SettingsMenu(if (adapter == "CHAT") "Chat Completions" else "Responses", !busy) { close ->
                DropdownMenuItem({ adapter = "CHAT"; close() }) { Text("Chat Completions") }
                DropdownMenuItem({ adapter = "RESPONSES"; close() }) { Text("Responses") }
            }
        }
        Field(endpoint, { endpoint = it; key = ""; showKey = false }, t("API 基础地址", "API base URL"), enabled = !busy)
        Field(model, { model = it }, t("模型 ID", "Model ID"), enabled = !busy)
        Field(key, { key = it }, if (provider.group in listOf(ModelGroup.Local, ModelGroup.Custom))
            t("API Key（按服务要求填写）", "API key (if required)") else "API Key",
            transform = if (showKey) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
            enabled = !busy)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val keyRequired = provider.group == ModelGroup.Cloud || provider.group == ModelGroup.Gateway
            Act(t("验证并设为默认", "Verify and set as default"),
                !busy && endpoint.isNotBlank() && model.isNotBlank() && (!keyRequired || key.isNotBlank())) {
                runJob {
                    withContext(Dispatchers.IO) { lib.configure(provider, endpoint, model, key, adapter) }
                    key = ""
                    showKey = false
                    notify(t("连接已保存，应用于新故事", "Connection saved for new stories"))
                }
            }
            if (key.isNotEmpty() && !busy) Link(if (showKey) t("隐藏 Key", "Hide key") else t("显示 Key", "Show key")) {
                showKey = !showKey
            }
        }
        Text(t("验证发送一条示例输入。请选择支持 JSON 输出的模型，多人冲突还需要函数调用。",
            "Verification sends one sample input. Use a model with JSON output, and tool calling for multiplayer conflicts."),
            color = Muted, style = MaterialTheme.typography.body2)
    }
}

@Composable
internal fun SettingsMenu(label: String, enabled: Boolean, options: @Composable ColumnScope.(() -> Unit) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Secondary("$label  ▾", { expanded = true }, enabled)
        DropdownMenu(expanded, { expanded = false }, Modifier.widthIn(max = 360.dp).heightIn(max = 440.dp)) {
            options { expanded = false }
        }
    }
}
