package story.client

import story.runtime.Row

enum class ModelGroup { Cloud, Gateway, Local, Custom }

enum class ModelProvider(
    val label: String,
    val group: ModelGroup,
    val baseUrl: String,
    val defaultAdapter: String = "CHAT",
    val storageProvider: String = "CUSTOM"
) {
    OpenAI("OpenAI", ModelGroup.Cloud, "https://api.openai.com/v1", "RESPONSES", "OPENAI"),
    DeepSeek("DeepSeek", ModelGroup.Cloud, "https://api.deepseek.com", storageProvider = "DEEPSEEK"),
    Qwen("阿里云百炼 / Qwen", ModelGroup.Cloud, "https://dashscope.aliyuncs.com/compatible-mode/v1"),
    Kimi("月之暗面 / Kimi", ModelGroup.Cloud, "https://api.moonshot.cn/v1"),
    Zhipu("智谱 / GLM", ModelGroup.Cloud, "https://open.bigmodel.cn/api/paas/v4"),
    Gemini("Google Gemini", ModelGroup.Cloud, "https://generativelanguage.googleapis.com/v1beta/openai"),
    Mistral("Mistral AI", ModelGroup.Cloud, "https://api.mistral.ai/openai/v1"),
    Grok("xAI / Grok", ModelGroup.Cloud, "https://api.x.ai/v1"),
    SiliconFlow("硅基流动 / SiliconFlow", ModelGroup.Gateway, "https://api.siliconflow.cn/v1"),
    OpenRouter("OpenRouter", ModelGroup.Gateway, "https://openrouter.ai/api/v1"),
    Ollama("Ollama", ModelGroup.Local, "http://127.0.0.1:11434/v1"),
    LmStudio("LM Studio", ModelGroup.Local, "http://127.0.0.1:1234/v1"),
    Custom("OpenAI-compatible", ModelGroup.Custom, "");

    companion object {
        fun of(profile: Row): ModelProvider? {
            if (profile["provider"] == "FIXTURE") return null
            return entries.firstOrNull { it.name == profile["preset"] }
                ?: entries.firstOrNull { it != Custom && it.baseUrl == profile["endpoint"] }
                ?: entries.firstOrNull { it.storageProvider != "CUSTOM" && it.storageProvider == profile["provider"] }
                ?: Custom
        }
    }
}
