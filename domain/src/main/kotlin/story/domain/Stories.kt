package story.domain

import kotlinx.serialization.json.*
import story.contracts.*

fun tr(lang: String, zh: String, en: String): String = localized(lang, zh, en)
val empty = emptyList<String>()
fun hesitation(l: String) = localizedPrompt(l, "HESITATION")
enum class InputMode { ACTION, SPEECH, THOUGHT, SILENCE, MIXED, AUTO }
fun card(name: String, background: String) = obj("name" to name,"background" to background,"traits" to empty,"skills" to empty,"goals" to empty,"startingItems" to empty)
fun worldSpec(lang: String, title: String, setting: String, opening: String? = null,
    characters: List<JsonObject> = emptyList()): JsonObject {
    require(title.isNotBlank() && title.length <= 120 && setting.isNotBlank() && setting.toByteArray().size <= 12000)
    val place = tr(lang,"故事发生地","Scene")
    val preview = obj("title" to title,"synopsis" to setting,"minPlayers" to 1,"maxPlayers" to 4,"rules" to empty,"roles" to empty)
    return obj("contentLanguage" to lang,"preview" to preview,
        "anchor" to obj("label" to title,"tick" to 0,"place" to "start","established" to listOfNotNull(setting, opening),"allowedFragments" to empty),
        "rules" to obj("timeUnit" to "scene","ticksPerYear" to 365,"aging" to false,"revival" to "world","finalDeath" to "world","abilityLimits" to empty),
        "places" to listOf(obj("key" to "start","label" to place,"description" to setting)),
        "roles" to characters.mapIndexed { i, character -> obj("key" to "role-"+i,"card" to character,"selectable" to true,"approval" to false,"originPlace" to "start","initialKnowledge" to empty) },
        "items" to empty,"seeds" to empty,"canon" to empty,"fields" to empty,"sources" to empty)
}
fun literal(text: String) = Regex("(?<![0-9])[0-9]{4}(?![0-9])").find(text)?.value
data class Memory(val seq: Long,val body: String)
data class Prompt(val system: String,val stable: String,val history: List<Memory>,val input: JsonObject) {
    fun messages() = buildList {
        add(obj("role" to "system", "content" to system))
        if (stable.isNotBlank()) add(obj("role" to "system", "content" to stable))
        add(obj("role" to "user", "content" to canonical(obj(
            "history" to history.map { obj("seq" to it.seq, "text" to it.body) }, "current" to input))))
    }
}
/** Callers supply only rows already granted to this reader at the frozen boundary. UTF-8 bytes
 * conservatively bound the prompt on supported byte-tokenizers, including non-Latin scripts. */
fun compilePrompt(purpose: String, lang: String, stable: String, current: JsonObject, known: List<Memory> = emptyList(), byteBudget: Int = 24000): Prompt {
    val system = buildList {
        add(localizedPrompt(lang, purpose))
        if (purpose in setOf("REVIEW", "NARRATE", "EPILOGUE") && "card" in current) {
            add(localizedPrompt(lang, "PLAYER_IDENTITY"))
        }
        if (purpose == "RANDOM_SETUP" && "preferences" in current) {
            add(localizedPrompt(lang, "WORLD_PREFERENCES"))
        }
        add(storyLanguageInstruction(lang))
    }.joinToString("\n")
    fun size(p: Prompt) = JsonArray(p.messages()).toString().toByteArray().size
    val candidate = Prompt(system,stable,emptyList(),current)
    val base = if ("worldMention" in current && size(candidate) > byteBudget)
        candidate.copy(input = JsonObject(current - "worldMention")) else candidate
    checkGame(size(base) <= byteBudget,"CONTEXT_LIMIT")
    val words = Regex("[\\p{L}\\p{N}]{2,}").findAll(base.input.toString()).map { it.value.take(12) }.distinct().take(32).toList()
    val recent = known.takeLast(4).asReversed()
    val older = known.dropLast(recent.size).sortedByDescending { m -> words.count { it in m.body } }.take(12)
    val chosen = mutableListOf<Memory>()
    for (m in recent + older) if (size(base.copy(history=chosen+m)) <= byteBudget) chosen.add(m)
    return base.copy(history=chosen.sortedBy { it.seq })
}
