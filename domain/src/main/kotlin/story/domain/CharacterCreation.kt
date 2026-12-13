package story.domain

import kotlinx.serialization.json.*
import story.contracts.*

/** A short, shared source passage, never an inferred biography. */
fun worldMention(text: String, characterName: String): String? {
    val name = characterName.trim()
    if (name.isEmpty()) return null
    // Match Ann in "Ann left", not "Joanna". CJK names need no surrounding spaces.
    fun word(c: Char?) = c != null && (c.isDigit() || Character.UnicodeScript.of(c.code) in
        setOf(Character.UnicodeScript.LATIN, Character.UnicodeScript.CYRILLIC))
    var at = text.indexOf(name, ignoreCase = true)
    while (at >= 0) {
        val end = at + name.length
        if (!(word(name.first()) && word(text.getOrNull(at - 1))) &&
            !(word(name.last()) && word(text.getOrNull(end)))) {
            val start = text.offsetByCodePoints(at, -minOf(64, text.codePointCount(0, at)))
            val stop = text.offsetByCodePoints(end, minOf(96, text.codePointCount(end, text.length)))
            return text.substring(start, stop)
        }
        at = text.indexOf(name, at + 1, ignoreCase = true)
    }
    return null
}

fun generatedCard(out: JsonObject): JsonObject {
    fun field(value: JsonElement?, max: Int): String {
        val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
        checkGame(text.isNotBlank() && text.length <= max)
        return text
    }
    val traits = (out["traits"] as? JsonArray).orEmpty().map { field(it, 64) }.distinct()
    checkGame(traits.size in 2..3)
    return JsonObject(card(field(out["name"], 80), field(out["background"], 1200)) + obj("traits" to traits))
}

