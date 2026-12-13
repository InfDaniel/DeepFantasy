package story.domain

import kotlinx.serialization.json.*
import story.contracts.*

const val RANDOM_SETUP_PROMPT_VERSION = "10"

fun randomStorySeeds(lang: String, recent: List<JsonObject> = emptyList(), pick: (Int) -> Int): JsonObject {
    val catalog = storyPrompts(lang)
    fun draw(prefix: String, field: String): String {
        val choices = catalog.filterKeys { it.startsWith(prefix) }.values.toList()
        val used = recent.mapNotNull { it.opt(field) }.toSet()
        val available = choices.filterNot { it in used }.ifEmpty { choices }
        return available[pick(available.size)]
    }
    return obj("focus" to draw("FOCUS_", "focus"), "catalyst" to draw("CATALYST_", "catalyst"))
}

fun randomWorldSpec(lang: String, output: JsonObject, capacity: Int, legacyPrompt: Boolean, substantial: Boolean = false): JsonObject {
    fun text(value: JsonElement?, min: Int, max: Int): String {
        val field = (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
        checkGame(field.length in min..max)
        return field
    }

    val title = text(output["title"], 1, 120)
    if (legacyPrompt && "characters" !in output) {
        val setting = text(output["setting"], 1, 12000)
        checkGame(setting.toByteArray().size <= 12000)
        val names = (output["names"] as? JsonArray).orEmpty().map { text(it, 1, 80) }
        checkGame(names.size == capacity && names.distinct().size == capacity)
        return worldSpec(lang, title, setting, characters = names.map { card(it, tr(lang, "故事发生地", "Scene")) })
    }

    if (substantial) checkGame(output.opt("setting").orEmpty().trim().length >= 800 && output.opt("opening").orEmpty().trim().length >= 200, "WORLD_TOO_SHORT")
    val setting = text(output["setting"], if (substantial) 800 else if (lang == "en") 240 else 90, 10000)
    if (substantial && lang !in setOf("zh-CN", "zh-TW", "ja-JP", "ko-KR")) checkGame(setting.split(Regex("\\s+")).size >= 550, "WORLD_TOO_SHORT")
    val opening = text(output["opening"], if (substantial) 200 else if (lang == "en") 140 else 50, 2600)
    checkGame(setting.toByteArray().size <= 12000, "MODEL_RESPONSE")
    checkGame(setting != opening)
    if (capacity == 0) return worldSpec(lang, title, setting, opening)
    val characters = (output["characters"] as? JsonArray).orEmpty().map { value ->
        val character = value as? JsonObject ?: throw Rejected("INVALID_INPUT")
        val name = text(character["name"], 1, 80)
        val background = text(character["background"], if (lang == "en") 110 else 35, 600)
        val traits = (character["traits"] as? JsonArray).orEmpty().map { text(it, 1, 64) }
        checkGame(traits.size in 2..3 && traits.distinct().size == traits.size)
        JsonObject(card(name, background) + obj("traits" to traits))
    }
    checkGame(characters.size == capacity && characters.map { it.str("name").lowercase() }.distinct().size == capacity)
    return worldSpec(lang, title, setting, opening, characters)
}

