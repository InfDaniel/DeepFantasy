package story.contracts

import kotlinx.serialization.json.*
import java.security.MessageDigest
import java.util.UUID

fun id(): String = UUID.randomUUID().toString()
fun hash(value: String): String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
fun json(value: Any?): JsonElement = when (value) {
    null -> JsonNull
    is JsonElement -> value
    is String -> JsonPrimitive(value)
    is Boolean -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is Iterable<*> -> JsonArray(value.map(::json))
    else -> error("Unsupported JSON value")
}
fun obj(vararg values: Pair<String, Any?>) = JsonObject(values.associate { it.first to json(it.second) })
fun parse(value: String) = Json.parseToJsonElement(value)
fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content
fun JsonObject.opt(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
fun JsonObject.num(key: String) = getValue(key).jsonPrimitive.long
fun JsonObject.flag(key: String) = getValue(key).jsonPrimitive.boolean
fun canonical(value: JsonElement): String = when (value) {
    is JsonObject -> value.keys.sorted().joinToString(",", "{", "}") { JsonPrimitive(it).toString() + ":" + canonical(value.getValue(it)) }
    is JsonArray -> value.joinToString(",", "[", "]", transform = ::canonical)
    else -> value.toString()
}
class Rejected(val code: String) : RuntimeException(code)
fun checkGame(condition: Boolean, code: String = "INVALID_INPUT") { if (!condition) throw Rejected(code) }
fun resource(path: String): String = checkNotNull(Rejected::class.java.getResourceAsStream("/contracts/" + path)) { path }.bufferedReader().use { it.readText() }

/** The executable contract is also used when decoding replies. Network callers can only reach W/R. */
object Contract {
    private val schema by lazy { parse(resource("contract_v1.json")).jsonObject }
    private val definitions get() = schema.getValue("$"+"defs").jsonObject
    private val operations get() = schema.getValue("x-operations").jsonObject
    fun op(name: String) = operations[name]?.jsonObject ?: throw Rejected("INVALID_INPUT")
    fun validate(name: String, value: JsonElement) = checkGame(matches(definitions.getValue(name.substringAfterLast('/')).jsonObject, value))
    fun matches(s: JsonObject, v: JsonElement): Boolean {
        s.opt("$"+"ref")?.let { if (!matches(definitions.getValue(it.substringAfterLast('/')).jsonObject, v)) return false }
        val types = when (val t = s["type"]) { is JsonArray -> t.map { it.jsonPrimitive.content }; is JsonPrimitive -> listOf(t.content); else -> emptyList() }
        val p = v as? JsonPrimitive
        if (types.isNotEmpty() && types.none { when(it) {
            "null" -> v === JsonNull
            "object" -> v is JsonObject
            "array" -> v is JsonArray
            "boolean" -> p?.isString == false && p.booleanOrNull != null
            "number" -> p?.isString == false && p.doubleOrNull?.isFinite() == true
            "integer" -> p?.isString == false && p.longOrNull != null
            "string" -> p?.isString == true
            else -> false
        } }) return false
        if (s["const"]?.let { it != v } == true || s["enum"]?.jsonArray?.contains(v) == false) return false
        fun group(key: String) = s[key]?.jsonArray?.map { matches(it.jsonObject, v) }
        if (group("oneOf")?.count { it }?.let { it != 1 } == true || group("anyOf")?.any { it } == false || group("allOf")?.all { it } == false) return false
        if (s["not"]?.let { matches(it.jsonObject, v) } == true) return false
        s["if"]?.let { cond -> s[if (matches(cond.jsonObject,v)) "then" else "else"]?.let { if (!matches(it.jsonObject,v)) return false } }
        fun below(key: String, n: Long) = s.opt(key)?.toLong()?.let { n < it } == true
        fun above(key: String, n: Long) = s.opt(key)?.toLong()?.let { n > it } == true
        if (p?.isString == true) {
            val n = p.content.codePointCount(0,p.content.length).toLong()
            if (below("minLength", n) || above("maxLength", n) || s.opt("pattern")?.let { !Regex(it).containsMatchIn(p.content) } == true) return false
        } else if (p?.longOrNull != null && (below("minimum",p.long) || above("maximum",p.long))) return false
        if (v is JsonArray) {
            if (below("minItems",v.size.toLong()) || above("maxItems",v.size.toLong()) || (s.opt("uniqueItems") == "true" && v.distinct().size != v.size)) return false
            s["items"]?.let { if (!v.all { item -> matches(it.jsonObject,item) }) return false }
        }
        if (v is JsonObject) {
            if (below("minProperties",v.size.toLong()) || s["required"]?.jsonArray?.any { it.jsonPrimitive.content !in v } == true) return false
            val props = s["properties"]?.jsonObject.orEmpty()
            for ((key,item) in v) {
                val sub = props[key] ?: s["additionalProperties"] ?: continue
                if (sub is JsonObject && !matches(sub,item) || sub is JsonPrimitive && sub.booleanOrNull == false) return false
            }
        }
        return true
    }
}
