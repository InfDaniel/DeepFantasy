package story.runtime

import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.*
import story.agent.Profile
import story.agent.StoryModel
import story.contracts.*
import story.domain.compilePrompt
import story.domain.randomWorldSpec
import story.domain.sampleRandomSetup
import java.net.InetSocketAddress
import kotlin.test.*

class DeepSeekTest {
    private val prompt = compilePrompt("REVIEW", "en", "", obj("actor" to "probe", "text" to "I wait."))

    @Test fun responsesProbeCompletesWithinStoryBudget() {
        verifyProbe("RESPONSES", "/responses")
    }

    @Test fun chatProbeCompletesWithinStoryBudget() {
        verifyProbe("CHAT", "/chat/completions")
    }

    @Test fun outputLimitIsNotReportedAsInvalidJson() {
        for ((adapter, route) in listOf("RESPONSES" to "/responses", "CHAT" to "/chat/completions")) {
            assertEquals("MODEL_TRUNCATED", assertFailsWith<Rejected> {
                verifyProbe(adapter, route, forceTruncation = true)
            }.code)
        }
    }

    @Test fun randomSetupUsesALargerOutputBudgetOnBothAdapters() {
        val setup = sampleRandomSetup("en", 4)
        val generation = compilePrompt("RANDOM_SETUP", "en", "", obj("capacity" to 4, "variation" to "test"))
        for ((adapter, route) in listOf("RESPONSES" to "/responses", "CHAT" to "/chat/completions")) {
            val output = verifyProbe(adapter, route, purpose = "RANDOM_SETUP", requestPrompt = generation, expected = setup)
            assertEquals(4, randomWorldSpec("en", output, 4, legacyPrompt = false).getValue("roles").jsonArray.size)
        }
    }

    @Test fun continuationSendsSceneInstructionsAndLongFormBudget() {
        val generation = compilePrompt("NARRATE", "zh-CN", "", obj("intent" to "询问"))
        assertTrue("600–900" in generation.system)
        assertTrue("current.outcome" in generation.system)
        val expected = obj("text" to "完整场景")
        for ((adapter, route) in listOf("RESPONSES" to "/responses", "CHAT" to "/chat/completions")) {
            verifyProbe(adapter, route, purpose = "NARRATE", requestPrompt = generation, expected = expected)
        }
    }

    private fun verifyProbe(adapter: String, route: String, forceTruncation: Boolean = false, purpose: String = "REVIEW",
        requestPrompt: story.domain.Prompt = prompt, expected: JsonObject = obj("pass" to true)): JsonObject {
        val responses = adapter == "RESPONSES"
        val model = StoryModel { "dummy" }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext(route) { exchange ->
            exchange.use {
                val request = parse(it.requestBody.readBytes().toString(Charsets.UTF_8)).jsonObject
                val messages = request.getValue(if (responses) "input" else "messages").jsonArray
                val jsonRequested = messages.any { message ->
                    message.jsonObject.str("content").contains("JSON", ignoreCase = true)
                }
                val thinkingOff = if (responses) (request["reasoning"] as? JsonObject)?.opt("effort") == "none"
                    else (request["thinking"] as? JsonObject)?.opt("type") == "disabled"
                val outputLimit = request.num(if (responses) "max_output_tokens" else "max_tokens")
                val enoughOutput = outputLimit == when (purpose) { "RANDOM_SETUP" -> 6500L; "NARRATE" -> 3200L; else -> 1400L }
                val truncated = if (responses) obj("status" to "incomplete",
                    "incomplete_details" to obj("reason" to "max_output_tokens"), "output" to emptyList<String>())
                    else obj("choices" to listOf(obj("finish_reason" to "length", "message" to obj("content" to ""))))
                val responseText = expected.toString()
                val success = if (responses) obj("status" to "completed",
                    "output" to listOf(obj("type" to "message",
                        "content" to listOf(obj("type" to "output_text", "text" to responseText)))))
                    else obj("choices" to listOf(obj("finish_reason" to "stop",
                        "message" to obj("content" to responseText))))
                val reply = when {
                    !jsonRequested -> obj("error" to obj("message" to "JSON must be requested in the prompt"))
                    !thinkingOff || !enoughOutput || forceTruncation -> truncated
                    else -> success
                }
                val bytes = reply.toString().toByteArray()
                it.sendResponseHeaders(if (jsonRequested) 200 else 400, bytes.size.toLong())
                it.responseBody.write(bytes)
            }
        }
        server.start()
        try {
            val result = model.call(Profile("test", adapter, "http://127.0.0.1:${server.address.port}",
                "deepseek-flash", "DeepSeek"), purpose, "en", requestPrompt)
            assertEquals(expected, result.output)
            return result.output
        } finally {
            server.stop(0)
        }
    }
}
