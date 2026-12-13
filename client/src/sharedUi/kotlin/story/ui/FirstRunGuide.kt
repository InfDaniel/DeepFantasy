package story.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import story.domain.tr

@Composable
internal fun FirstRunGuide(locale: String, dismiss: () -> Unit) {
    fun t(zh: String, en: String) = tr(locale, zh, en)
    var step by remember { mutableIntStateOf(0) }
    val titles = listOf(
        t("连接 AI 模型", "Connect an AI model"),
        t("准备故事的世界", "Prepare your world"),
        t("创建自己的角色", "Create your character"),
        t("用行动推进故事", "Move the story forward")
    )
    val descriptions = listOf(
        t("在控制面板打开「模型连接」，选择服务商并验证连接。AI 创作和续写会使用你的模型。",
            "In Settings, open Model connections, choose a provider, and verify the connection. Your model creates worlds and continues stories."),
        t("在「创建故事」中让 AI 生成世界，或导入、自写、选用已保存的背景。AI 生成的背景和开场可先编辑再确认。",
            "Start a new story with AI, import a file, write a setting, or choose a saved world. Review and edit an AI-generated setting and opening before continuing."),
        t("在开场准备页，每位玩家独立编写角色，或用 AI 生成后再编辑。多人游玩时，可邀请同一局域网的朋友加入。",
            "In the lobby, each player writes a character or edits one generated with AI. For multiplayer, invite friends on the same local network."),
        t("写下角色想做的事，AI 会根据行动与世界背景续写。下次可从故事书架继续。",
            "Write what your character attempts. AI continues from the action and setting. Pick up your story later from the library.")
    )
    val icons = listOf(Glyph.Link, Glyph.Worlds, Glyph.Person, Glyph.Library)
    AlertDialog(
        onDismissRequest = dismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Symbol(icons[step], Modifier.size(23.dp), Accent)
                    Text("${step + 1} / ${titles.size}", color = Muted, style = MaterialTheme.typography.caption)
                }
                SectionTitle(titles[step])
                LinearProgressIndicator((step + 1).toFloat() / titles.size, Modifier.fillMaxWidth())
            }
        },
        text = { Text(descriptions[step], Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()), color = Muted) },
        dismissButton = {
            TextButton(onClick = { if (step == 0) dismiss() else step-- }) {
                Text(if (step == 0) t("跳过", "Skip") else t("上一步", "Back"))
            }
        },
        confirmButton = {
            val last = step == titles.lastIndex
            Act(if (last) t("开始使用", "Get started") else t("下一步", "Next"), icon = Glyph.Arrow) {
                if (last) dismiss() else step++
            }
        },
        shape = CardShape
    )
}
