package story.runtime

import kotlinx.serialization.json.*
import story.contracts.*
import story.domain.*

/** The model gets only fresh, localized inspiration. Keep earlier stories on this device. */
internal fun Engine.freshWorldSeeds(language: String, principal: String, previous: JsonObject? = null): JsonObject {
    val recent = db.rows("""
        SELECT json_extract(input_json,'$.current.storySeeds') AS seeds
        FROM model_job WHERE requester_id=? AND output_language=? AND purpose='RANDOM_SETUP'
        ORDER BY rowid DESC LIMIT 5
    """.trimIndent(), principal, language).mapNotNull { row -> row["seeds"]?.let { parse(it) as? JsonObject } }
    return randomStorySeeds(language, recent + listOfNotNull(previous), random)
}

fun Engine.worldGenerationInput(language: String, principal: String, preferences: WorldPreferences = WorldPreferences()): JsonObject {
    requireModel()
    return obj("requestId" to id(), "storySeeds" to freshWorldSeeds(language, principal),
        "preferences" to preferences.prompt(language))
}

fun Engine.queueWorldDraft(language: String, principal: String, preferences: WorldPreferences): String = db.tx {
    val input = worldGenerationInput(language, principal, preferences)
    enqueue(null, "RANDOM_SETUP", id(), principal, 0,
        JsonObject(input + obj("draftOnly" to true, "worldOnly" to true)), settingsLanguage = language)
}

fun Engine.worldDraftJob(job: String, principal: String, language: String): Row = db.one("""
    SELECT state, error, output_json FROM model_job
    WHERE id=? AND requester_id=? AND output_language=? AND purpose='RANDOM_SETUP'
    AND json_extract(input_json,'$.current.draftOnly')=1
""".trimIndent(), job, principal, language) ?: throw Rejected("STALE")

internal fun Engine.rejectRepeatedWorld(principal: String, out: JsonObject, enabled: Boolean, currentJob: String? = null) {
    if (!enabled) return
    fun normalized(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    val candidate = normalized(out.opt("setting").orEmpty())
    if (candidate.isEmpty()) return
    val published = db.rows("""
        SELECT json_extract(preview,'$.synopsis') AS background FROM world_version
        WHERE owner_id=? ORDER BY published_ms DESC LIMIT 24
    """.trimIndent(), principal)
    val drafts = db.rows("""
        SELECT json_extract(output_json,'$.setting') AS background FROM model_job
        WHERE requester_id=? AND state='DONE' AND purpose='RANDOM_SETUP'
        AND json_extract(input_json,'$.current.draftOnly')=1 AND id IS NOT ?
        ORDER BY rowid DESC LIMIT 24
    """.trimIndent(), principal, currentJob)

    // Multiset Dice on five-character spans works without word boundaries. Count each
    // occurrence only once so a repeated phrase cannot dominate unrelated prose.
    val spans by lazy { candidate.windowed(5).groupingBy { it }.eachCount() }
    for (row in published + drafts) {
        val prior = normalized(row["background"].orEmpty())
        checkGame(prior != candidate, "WORLD_REPEATED")
        if (minOf(prior.length, candidate.length) < 200) continue
        val total = prior.length + candidate.length - 8
        if (2 * (minOf(prior.length, candidate.length) - 4) < total * 0.70) continue
        val remaining = spans.toMutableMap()
        var shared = 0
        for (i in 0..prior.length - 5) {
            val span = prior.substring(i, i + 5)
            val count = remaining[span] ?: continue
            if (count > 0) {
                remaining[span] = count - 1
                shared++
            }
        }
        checkGame(2 * shared < total * 0.70, "WORLD_REPEATED")
    }
}
