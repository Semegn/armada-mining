package com.armadamining.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonUnquotedLiteral
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.floor

/** One database record, kept as plain JSON the way the website keeps it. */
typealias Row = JsonObject

/**
 * The JavaScript number, text and comparison rules the website's calculations rely on.
 * A missing field (Kotlin null) is JavaScript's `undefined`; JsonNull is `null`.
 */
object Js {
    /** Text order as in String.localeCompare. The app sets this to Android's own collator. */
    var localeCompare: Comparator<String> = Comparator { a, b -> a.compareTo(b) }

    private val DECIMAL = Regex("""[+-]?(\d+\.?\d*|\.\d+)([eE][+-]?\d+)?""")

    /** Number(text) */
    fun number(text: String): Double {
        val s = text.trim { it.isWhitespace() || it == '\uFEFF' }
        return when {
            s.isEmpty() -> 0.0
            DECIMAL.matches(s) -> s.toDouble()
            s == "Infinity" || s == "+Infinity" -> Double.POSITIVE_INFINITY
            s == "-Infinity" -> Double.NEGATIVE_INFINITY
            else -> Double.NaN
        }
    }

    /** Number(value) */
    fun number(v: JsonElement?): Double = when (v) {
        null -> Double.NaN
        JsonNull -> 0.0
        is JsonPrimitive -> if (v.isString) number(v.content) else when (v.content) {
            "true" -> 1.0
            "false" -> 0.0
            else -> v.content.toDouble()
        }
        is JsonArray -> when (v.size) { 0 -> 0.0; 1 -> number(string(v[0])); else -> Double.NaN }
        is JsonObject -> Double.NaN
    }

    /** Number(text) || 0 */
    fun numberOr0(text: String): Double = number(text).let { if (it.isNaN() || it == 0.0) 0.0 else it }

    /** Number(value) || 0 */
    fun numberOr0(v: JsonElement?): Double = number(v).let { if (it.isNaN() || it == 0.0) 0.0 else it }

    /** !!value */
    fun truthy(v: JsonElement?): Boolean = when (v) {
        null, JsonNull -> false
        is JsonPrimitive -> if (v.isString) v.content.isNotEmpty() else when (v.content) {
            "true" -> true
            "false" -> false
            else -> v.content.toDouble().let { !it.isNaN() && it != 0.0 }
        }
        else -> true
    }

    /** String(value) */
    fun string(v: JsonElement?): String = when (v) {
        null -> "undefined"
        JsonNull -> "null"
        is JsonPrimitive -> when {
            v.isString || v.content == "true" || v.content == "false" -> v.content
            else -> string(v.content.toDouble())
        }
        is JsonArray -> v.joinToString(",") { if (it is JsonNull) "" else string(it) }
        is JsonObject -> "[object Object]"
    }

    /** String(number) */
    fun string(d: Double): String {
        if (d.isNaN()) return "NaN"
        if (d == 0.0) return "0"
        if (d.isInfinite()) return if (d > 0) "Infinity" else "-Infinity"
        val sign = if (d < 0) "-" else ""
        val b = shortest(abs(d))
        val digits = b.unscaledValue().toString()
        val k = digits.length
        val n = k - b.scale()
        val body = when {
            n in k..21 -> digits + "0".repeat(n - k)
            n in 1..21 -> digits.substring(0, n) + "." + digits.substring(n)
            n in -5..0 -> "0." + "0".repeat(-n) + digits
            else -> {
                val e = n - 1
                val mantissa = if (k == 1) digits else digits[0] + "." + digits.substring(1)
                mantissa + "e" + (if (e < 0) "-" else "+") + abs(e)
            }
        }
        return sign + body
    }

    /** The fewest decimal digits that still mean exactly this number, as JavaScript prints it. */
    private fun shortest(positive: Double): BigDecimal {
        val exact = BigDecimal(positive)
        // Up to 15 digits always come back exactly, except for the very smallest numbers.
        for (precision in (if (positive < java.lang.Double.MIN_NORMAL) 1 else 15)..17) {
            val b = exact.round(MathContext(precision, RoundingMode.HALF_EVEN))
            if (b.toString().toDouble() == positive) return b.stripTrailingZeros()
        }
        return exact.stripTrailingZeros()
    }

    /** Math.round: halves go up, also for negative numbers. */
    fun round(d: Double): Double {
        if (d.isNaN() || d.isInfinite()) return d
        val f = floor(d)
        return if (d - f >= 0.5) f + 1 else f
    }

    /** new Intl.NumberFormat('en-US', …).format(number) */
    fun formatNumber(d: Double, maxDecimals: Int, minDecimals: Int = 0): String {
        if (d.isNaN()) return "NaN"
        val sign = if (d < 0 || (d == 0.0 && 1 / d < 0)) "-" else ""
        if (d.isInfinite()) return "$sign∞"
        val rounded = (if (d == 0.0) BigDecimal.ZERO else shortest(abs(d))).setScale(maxDecimals, RoundingMode.HALF_UP).toPlainString()
        val whole = rounded.substringBefore('.')
        var decimals = rounded.substringAfter('.', "")
        while (decimals.length > minDecimals && decimals.endsWith('0')) decimals = decimals.dropLast(1)
        val grouped = StringBuilder()
        whole.forEachIndexed { i, c ->
            if (i > 0 && (whole.length - i) % 3 == 0) grouped.append(',')
            grouped.append(c)
        }
        return sign + grouped + if (decimals.isEmpty()) "" else ".$decimals"
    }

    /** JSON.stringify(value). A missing value has no JSON text. */
    fun stringify(v: JsonElement?): String? = when (v) {
        null -> null
        JsonNull -> "null"
        is JsonPrimitive -> when {
            v.isString -> v.toString()
            v.content == "true" || v.content == "false" -> v.content
            else -> v.content.toDouble().let { if (it.isNaN() || it.isInfinite()) "null" else string(it) }
        }
        is JsonArray -> v.joinToString(",", "[", "]") { stringify(it)!! }
        is JsonObject -> v.entries.joinToString(",", "{", "}") { (k, x) -> "${JsonPrimitive(k)}:${stringify(x)}" }
    }

    /** value1 === value2, for the plain values found in records */
    fun same(a: JsonElement?, b: JsonElement?): Boolean {
        if (a == null || b == null) return a == null && b == null
        if (a is JsonNull || b is JsonNull) return a is JsonNull && b is JsonNull
        if (a !is JsonPrimitive || b !is JsonPrimitive || a.isString != b.isString) return false
        if (a.isString) return a.content == b.content
        val aBool = a.content == "true" || a.content == "false"
        val bBool = b.content == "true" || b.content == "false"
        return if (aBool || bBool) a.content == b.content else a.content.toDouble() == b.content.toDouble()
    }
}

/** A number as JSON, written the way JavaScript writes it (6, not 6.0). */
fun num(d: Double): JsonPrimitive = when {
    d.isNaN() || d.isInfinite() -> JsonPrimitive(d)
    else -> JsonUnquotedLiteral(Js.string(d))
}

/** Text of a field, or null when it isn't text. */
fun Row.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

/** Number(row.key) || 0 */
fun Row.num0(key: String): Double = Js.numberOr0(this[key])

/** Number(row.key) */
fun Row.number(key: String): Double = Js.number(this[key])

/** String(row.key ?? '') */
fun Row.shown(key: String): String = if (isNullish(key)) "" else Js.string(this[key])

/** The field is missing, null or empty text. */
fun Row.isBlank(key: String): Boolean = when (val v = this[key]) {
    null, JsonNull -> true
    is JsonPrimitive -> v.isString && v.content.isEmpty()
    else -> false
}

/** The field is missing or null. */
fun Row.isNullish(key: String): Boolean = this[key].let { it == null || it is JsonNull }

fun Row.truthy(key: String): Boolean = Js.truthy(this[key])

val Row.id: String get() = text("id") ?: ""
val Row.date: String? get() = text("date")

/** The same record with some fields changed, like { ...row, ...changes }. */
operator fun Row.plus(changes: Row): Row = JsonObject(LinkedHashMap<String, JsonElement>(this).apply { putAll(changes) })

/** A record from field names and values. Text, numbers, booleans, null and JSON are accepted. */
fun rowOf(vararg fields: Pair<String, Any?>): Row = JsonObject(LinkedHashMap<String, JsonElement>().apply {
    fields.forEach { (k, v) -> put(k, jsonOf(v)) }
})

fun jsonOf(v: Any?): JsonElement = when (v) {
    null -> JsonNull
    is JsonElement -> v
    is String -> JsonPrimitive(v)
    is Boolean -> JsonPrimitive(v)
    is Int -> JsonPrimitive(v)
    is Long -> JsonPrimitive(v)
    is Double -> num(v)
    is List<*> -> JsonArray(v.map(::jsonOf))
    else -> error("Unsupported value")
}
