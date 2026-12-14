package app.muse.core

import kotlinx.serialization.json.*

/** Typed, validated access to a tool's JSON arguments. Every failure names the argument. */
class Args(private val raw: JsonObject) {
    fun has(k: String) = raw[k] != null && raw[k] !is JsonNull
    /** Present, even as null (null = take it away). */
    fun given(k: String) = raw.containsKey(k)

    private fun prim(k: String): JsonPrimitive = raw[k] as? JsonPrimitive ?: fail("'$k' is required.")

    fun str(k: String, maxLen: Int = 200): String {
        val p = prim(k)
        if (!p.isString) fail("'$k' must be a string.")
        if (p.content.length > maxLen) fail("'$k' is longer than $maxLen characters.")
        return p.content
    }

    fun name(k: String = "name") = str(k, 100).trim().ifEmpty { fail("'$k' must not be empty.") }

    fun float(k: String, min: Float, max: Float): Float {
        val v = prim(k).floatOrNull ?: fail("'$k' must be a number.")
        if (!v.isFinite() || v < min || v > max) fail("'$k' must be between $min and $max (got $v).")
        return v
    }

    fun int(k: String, min: Int, max: Int): Int {
        val d = prim(k).doubleOrNull ?: fail("'$k' must be a whole number.")
        if (d != Math.floor(d) || d < min || d > max) fail("'$k' must be a whole number between $min and $max (got $d).")
        return d.toInt()
    }

    fun bool(k: String): Boolean = prim(k).booleanOrNull ?: fail("'$k' must be true or false.")

    fun color(k: String): String = normalizeColor(str(k, 9)) ?: fail("'$k' must be a color like #RRGGBB or #AARRGGBB.")

    fun choice(k: String, options: List<String>): String = str(k).also { if (it !in options) fail("'$k' must be one of ${options.joinToString()}.") }

    /** [k]'s value as given, for arguments that take more than one type. */
    fun raw(k: String): JsonElement? = raw[k]
    fun array(k: String): JsonArray = raw[k] as? JsonArray ?: fail("'$k' must be an array.")
    fun obj(k: String): JsonObject = raw[k] as? JsonObject ?: fail("'$k' must be an object.")

    fun <T> opt(k: String, read: Args.(String) -> T): T? = if (has(k)) read(k) else null
}

// ---------------------------------------------------------------- JSON schema helpers

internal fun objectSchema(vararg props: Pair<String, JsonObject>, required: List<String> = emptyList()) = buildJsonObject {
    put("type", "object")
    putJsonObject("properties") { props.forEach { (k, v) -> put(k, v) } }
    if (required.isNotEmpty()) putJsonArray("required") { required.forEach { add(it) } }
    put("additionalProperties", false)
}

internal fun sStr(description: String) = buildJsonObject { put("type", "string"); put("description", description) }
internal fun sColor(description: String) = sStr("$description Color as #RRGGBB or #AARRGGBB (alpha first).")
internal fun sBool(description: String) = buildJsonObject { put("type", "boolean"); put("description", description) }
internal fun sNum(description: String, min: Number, max: Number) = buildJsonObject {
    put("type", "number"); put("description", description); put("minimum", min); put("maximum", max)
}
internal fun sInt(description: String, min: Int, max: Int) = buildJsonObject {
    put("type", "integer"); put("description", description); put("minimum", min); put("maximum", max)
}
internal fun sEnum(description: String, vararg values: String) = buildJsonObject {
    put("type", "string"); put("description", description); putJsonArray("enum") { values.forEach { add(it) } }
}
