package story.client

import kotlinx.serialization.json.jsonObject
import story.contracts.obj
import story.contracts.opt
import story.contracts.parse
import story.runtime.Secrets

enum class StoryLanguage(val code: String?) {
    Interface(null), Chinese("zh-CN"), English("en"), TraditionalChinese("zh-TW"), Japanese("ja-JP"), Korean("ko-KR"), Spanish("es-ES"), Turkish("tr-TR"), Russian("ru-RU"), French("fr-FR"), German("de-DE");
    fun resolve(locale: String): String = code ?: locale
}

enum class ReadingSpacing(val multiplier: Double) {
    Narrow(1.42), Standard(1.65), Wide(1.9)
}

enum class ShelfOrder { Recent, Title }

data class WorkspacePreferences(
    val compact: Boolean,
    val readingSize: Int,
    val spacing: ReadingSpacing = ReadingSpacing.Standard,
    val followNewPassages: Boolean = true,
    val storyLanguage: StoryLanguage = StoryLanguage.Interface,
    val players: Int = 1,
    val turnSeconds: Int = 0,
    val shelfOrder: ShelfOrder = ShelfOrder.Recent,
    val showContinue: Boolean = true
) {
    fun save(secrets: Secrets) = secrets.put("workspace-preferences", obj(
        "compact" to compact, "readingSize" to readingSize, "spacing" to spacing.name,
        "followNewPassages" to followNewPassages, "storyLanguage" to storyLanguage.name,
        "players" to players, "turnSeconds" to turnSeconds, "shelfOrder" to shelfOrder.name,
        "showContinue" to showContinue
    ).toString())

    companion object {
        val readingSizes = listOf(16, 19, 22)
        val turnTimes = listOf(0, 30, 60, 120, 300)

        fun load(secrets: Secrets, desktop: Boolean): WorkspacePreferences {
            val saved = secrets.get("workspace-preferences")?.let { runCatching { parse(it).jsonObject }.getOrNull() }
            fun value(key: String) = saved?.opt(key)
            fun flag(key: String, fallback: Boolean = true) = value(key)?.toBooleanStrictOrNull() ?: fallback
            val compact = secrets.get("ui-density") != "comfortable"
            val reading = value("readingSize")?.toIntOrNull() ?: secrets.get("reading-size")?.toIntOrNull()
            return WorkspacePreferences(
                compact = desktop && flag("compact", compact),
                readingSize = reading?.takeIf { it in readingSizes } ?: if (desktop) 16 else 19,
                spacing = ReadingSpacing.entries.firstOrNull { it.name == value("spacing") } ?: ReadingSpacing.Standard,
                followNewPassages = flag("followNewPassages"),
                storyLanguage = StoryLanguage.entries.firstOrNull { it.name == value("storyLanguage") } ?: StoryLanguage.Interface,
                players = value("players")?.toIntOrNull()?.takeIf { it in 1..4 } ?: 1,
                turnSeconds = value("turnSeconds")?.toIntOrNull()?.takeIf { it in turnTimes } ?: 0,
                shelfOrder = ShelfOrder.entries.firstOrNull { it.name == value("shelfOrder") } ?: ShelfOrder.Recent,
                showContinue = flag("showContinue")
            )
        }
    }
}
