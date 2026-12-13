package story.agent

import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import story.contracts.*
import story.domain.*
import java.net.URI
import java.util.concurrent.TimeUnit

data class Profile(val id: String,val adapter: String,val endpoint: String,val model: String,val preset: String? = null)
data class Reply(val output: JsonObject,val usage: JsonObject? = null)
class ModelHttpFailure(val code: String) : RuntimeException(code)
interface Model { fun call(profile: Profile, purpose: String, language: String, prompt: Prompt): Reply }
class StoryModel(private val key: (String)->String?) : Model {
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).readTimeout(45,TimeUnit.SECONDS).callTimeout(45,TimeUnit.SECONDS).build()
    private val proseHttp = http.newBuilder().readTimeout(90, TimeUnit.SECONDS).callTimeout(90, TimeUnit.SECONDS).build()
    private val localHttp=http.newBuilder().readTimeout(120,TimeUnit.SECONDS).callTimeout(120,TimeUnit.SECONDS).build()
    override fun call(profile: Profile,purpose: String,language: String,prompt: Prompt): Reply {
        if (profile.adapter == "FIXTURE") throw Rejected("MODEL_REQUIRED")
        val endpoint = URI(profile.endpoint)
        require(endpoint.userInfo == null && endpoint.query == null && endpoint.fragment == null)
        require(endpoint.scheme == "https" || endpoint.scheme == "http" && endpoint.host in setOf("127.0.0.1","localhost","[::1]"))
        val responses = profile.adapter == "RESPONSES"
        val path = profile.endpoint.trimEnd('/') + if (responses) "/responses" else "/chat/completions"
        val longForm = purpose == "RANDOM_SETUP" || purpose == "NARRATE"
        val outputTokens = if (purpose == "RANDOM_SETUP") 6500 else if (longForm) 3200 else if (purpose == "CHARACTER_GENERATE") 2200 else 1400
        val body = if (responses) obj("model" to profile.model,"input" to prompt.messages(),"store" to false,"max_output_tokens" to outputTokens,
            "text" to obj("format" to obj("type" to "json_object")))
        else {
            val format = if (profile.preset == "LmStudio") obj("type" to "json_schema",
                "json_schema" to obj("name" to "story_output", "schema" to obj("type" to "object")))
            else obj("type" to "json_object")
            obj("model" to profile.model,"messages" to prompt.messages(),"max_tokens" to outputTokens,"response_format" to format)
        }
        val stage=prompt.input.opt("stage")
        val canDraw=purpose=="RESOLVE" && stage in listOf("first","agreement") && (prompt.input["contestants"] as? JsonArray)?.size?.let { it>1 }==true
        val wire=if(canDraw) {
            val parameters=obj("type" to "object","properties" to obj("stage" to obj("type" to "string","enum" to listOf(stage))),"required" to listOf("stage"),"additionalProperties" to false)
            val fn=obj("name" to "random_draw","description" to localizedPrompt(language, "DRAW_TOOL"),"parameters" to parameters)
            val tool=if(responses)JsonObject(fn+obj("type" to "function")) else obj("type" to "function","function" to fn)
            JsonObject(body.filterKeys {it!="text" && it!="response_format"}+obj("tools" to listOf(tool),"tool_choice" to if(stage=="first")"required" else "auto"))
        } else body
        val loopback=endpoint.host in setOf("127.0.0.1","localhost","[::1]")
        val deepSeek = profile.preset == "DeepSeek" || endpoint.host.equals("api.deepseek.com", ignoreCase = true)
        val requestBody = if (deepSeek) {
            // DeepSeek counts reasoning against the same budget needed for the structured result.
            val nonThinking = if (responses) obj("reasoning" to obj("effort" to "none"))
                else obj("thinking" to obj("type" to "disabled"))
            JsonObject(wire + nonThinking)
        } else if(loopback && endpoint.port==11434 && !responses) {
            val fields=when(purpose) {
                "REVIEW" -> obj("pass" to obj("type" to "boolean"),
                    "mode" to obj("type" to "string", "enum" to InputMode.entries.map { it.name }))
                "PLAN" -> obj("contestants" to obj("type" to "array","items" to obj("type" to "string","enum" to prompt.input.getValue("actions").jsonArray.map {it.jsonObject.str("actor")})))
                "RESOLVE" -> if(canDraw)null else obj("draw" to obj("type" to "string","enum" to listOf("none")))
                "NARRATE","EPILOGUE" -> obj("text" to obj("type" to "string"))
                else -> null
            }
            val options=obj("reasoning_effort" to "none","temperature" to if (purpose in setOf("RANDOM_SETUP", "CHARACTER_GENERATE")) 0.95 else 0.15)
            val format=fields?.let {obj("response_format" to obj("type" to "json_schema","json_schema" to obj("name" to purpose.lowercase(),"strict" to true,"schema" to obj("type" to "object","properties" to it,"required" to it.keys.toList(),"additionalProperties" to false))))} ?: obj()
            JsonObject(wire+options+format)
        } else wire
        val builder = Request.Builder().url(path).post(requestBody.toString().toRequestBody("application/json".toMediaType()))
        key(profile.id)?.takeIf { it.isNotBlank() }?.let { builder.header("Authorization","Bearer "+it) }
        val client = when {
            loopback -> localHttp
            longForm -> proseHttp
            else -> http
        }
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) throw ModelHttpFailure(when (response.code) {
                401, 403 -> "MODEL_AUTH"
                402 -> "MODEL_BILLING"
                404 -> "MODEL_NOT_FOUND"
                429 -> "MODEL_LIMIT"
                in 400..499 -> "MODEL_REQUEST"
                else -> "MODEL_UNAVAILABLE"
            })
            val source = response.body!!.source()
            checkGame(!source.request(1024L*1024+1),"MODEL_UNAVAILABLE")
            val data = parse(source.readUtf8()).jsonObject
            val choice = if (responses) null else data.getValue("choices").jsonArray.firstOrNull()?.jsonObject
            val incomplete = data["incomplete_details"] as? JsonObject
            if (responses && data.opt("status") == "incomplete" && incomplete?.opt("reason") == "max_output_tokens" ||
                choice?.opt("finish_reason") == "length") throw Rejected("MODEL_TRUNCATED")
            if (responses && data.opt("status") in setOf("incomplete", "failed", "in_progress", "cancelled", "queued") ||
                choice?.opt("finish_reason") == "content_filter") throw Rejected("MODEL_INCOMPLETE")
            val message = choice?.get("message") as? JsonObject
            val calls=if(responses)(data["output"] as? JsonArray).orEmpty().map {it.jsonObject}.filter {it.opt("type")=="function_call"}
                else (message?.get("tool_calls") as? JsonArray).orEmpty().map {it.jsonObject.getValue("function").jsonObject}
            val toolResult=if(calls.isNotEmpty()) {
                checkGame(canDraw && calls.size==1 && calls.single().str("name")=="random_draw")
                val args=parse(calls.single().str("arguments")).jsonObject
                checkGame(args.keys==setOf("stage") && args.str("stage")==stage)
                obj("draw" to stage)
            } else null
            val text = if(toolResult!=null)toolResult.toString() else if (responses) data.getValue("output").jsonArray.filter { it.jsonObject.opt("type")=="message" }
                .flatMap { it.jsonObject.getValue("content").jsonArray }.filter { it.jsonObject.opt("type")=="output_text" }.joinToString("") { it.jsonObject.str("text") }
            else message?.opt("content").orEmpty()
            val usage = data["usage"] as? JsonObject
            val input = usage?.opt(if(responses) "input_tokens" else "prompt_tokens")?.toLongOrNull()
            val generatedTokens = usage?.opt(if(responses) "output_tokens" else "completion_tokens")?.toLongOrNull()
            checkGame(text.isNotBlank(), "MODEL_RESPONSE_EMPTY")
            val output=parse(text).jsonObject
            if(purpose=="RESOLVE" && toolResult==null)checkGame(output.keys==setOf("draw") && output.opt("draw")=="none")
            return Reply(output,if(input!=null && generatedTokens!=null) obj("inputTokens" to input,"outputTokens" to generatedTokens,
                "cachedInputTokens" to ((usage["prompt_tokens_details"] as? JsonObject)?.opt("cached_tokens")?.toLongOrNull() ?: (usage["input_tokens_details"] as? JsonObject)?.opt("cached_tokens")?.toLongOrNull() ?: usage.opt("prompt_cache_hit_tokens")?.toLongOrNull())) else null)
        }
    }
}
