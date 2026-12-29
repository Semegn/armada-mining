package com.armadamining.core

import com.ibm.icu.text.Collator
import com.ibm.icu.util.ULocale
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.File
import java.time.ZoneId

/**
 * Gives the figures from parity-cases.mjs to the Android calculations and compares every answer
 * with the one the website's own JavaScript gave. Numbers must be exactly equal, to the last bit.
 */
@RunWith(Parameterized::class)
class ParityTest(private val name: String, private val file: File) {

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun files(): List<Array<Any>> = File(System.getProperty("parity.dir")!!).listFiles { f -> f.extension == "json" }!!
            .sorted().map { arrayOf(it.nameWithoutExtension, it) }
    }

    private class MemoryStore : KeyValueStore {
        val map = HashMap<String, String>()
        override fun get(key: String) = map[key]
        override fun set(key: String, value: String) { map[key] = value }
        override fun remove(key: String) { map.remove(key) }
    }

    private val store = MemoryStore()
    private val demo = DemoDatabase(store)

    @Test
    fun sameAnswersAsTheWebsite() {
        val root = Json.parseToJsonElement(file.readText()).jsonObject
        val now = root.getValue("now").jsonPrimitive.long
        val zone = ZoneId.of(root.getValue("zone").jsonPrimitive.content)
        Clock.now = { now }
        Clock.zone = { zone }
        Js.localeCompare = Collator.getInstance(ULocale.ENGLISH).let { c -> Comparator { a, b -> c.compare(a, b) } }

        val asked = HashMap<String, Int>()
        val wrong = mutableListOf<String>()
        for (case in root.getValue("cases").jsonArray.map { it.jsonObject }) {
            val fn = case.getValue("fn").jsonPrimitive.content
            val args = case.getValue("args").jsonArray.map(::decode)
            asked.merge(fn, 1, Int::plus)
            val answer = try { answer(fn, args) } catch (e: InvalidDateException) { e }
            val difference = if ("error" in case) {
                if (answer is InvalidDateException && answer.message == case.getValue("error").jsonPrimitive.content) null else "expected an error, got $answer"
            } else difference(case.getValue("value"), answer, "")
            if (difference != null) wrong += "$fn$difference\n    asked: ${case.getValue("args").toString().take(400)}"
        }
        println("$name: ${asked.values.sum()} answers compared, ${wrong.size} different $asked")
        assertTrue("Too few questions in ${file.name}", asked.values.sum() > 10_000)
        assertEquals("${wrong.size} answers differ:\n" + wrong.take(12).joinToString("\n"), 0, wrong.size)
    }

    private fun answer(fn: String, a: List<JsonElement?>): Any? = when (fn) {
        "today" -> todayISO()
        "weekStart" -> weekStart(a.str(0)!!)
        "addDays" -> addDays(a.str(0)!!, a.n(1).toInt())
        "daysBetween" -> daysBetween(a.str(0)!!, a.str(1)!!)
        "calendarWeeks" -> calendarWeeks(a.n(0).toInt(), a.n(1).toInt())
        "fmtETB" -> fmtETB(a[0])
        "fmtNum" -> fmtNum(a[0], a.n(1).toInt())
        "fmtBarrels" -> fmtBarrels(if (a[0] is JsonNull) null else a.n(0))
        "fmtHistoryValue" -> fmtHistoryValue(a[0])
        "string" -> Js.string(a[0])
        "weeklySnap" -> weeklySnap(a.row(0), a.rows(1), a.rows(2), a.str(3))
        "dashboardSnap" -> dashboardSnap(a.row(0), a.rows(1), a.rows(2))
        "primarySnap" -> primarySnap(a.row(0), a.rows(1), a.rows(2), a.rows(3), a.rows(4), a.rows(5))
        "shaftStats" -> shaftStats(a.rows(0), a.rows(1), a.rows(2), a.n(3))
        "siteBalance" -> {
            val site = a.row(0)
            val b = siteBalance(site, a.row(1), a.rows(2), a.rows(3), a.rows(4), a.rows(5), a.rows(6), a.rows(7))
            mapOf(
                "transactions" to b.transactions, "gaps" to b.gaps,
                "at" to (a[8] as JsonArray).map { b.at(it.jsonPrimitive.content) },
                // The Dashboard's own figures from those rows; sack counts are checked under primarySnap.
                "shown" to if (isPrimarySite(site)) NotCompared else dashboardSnap(a.row(1), a.rows(2), b.transactions),
            )
        }
        "openFirst" -> a.rows(0).sortedWith(openFirst).map { it.id }
        "byNewest" -> a.rows(0).sortedWith(byNewest).map { it.id }
        "pitProgress" -> pitProgress(a.str(0)!!, a.rows(1))
        "phaseHistory" -> phaseHistory(a.row(0))
        "resultPhase" -> resultPhase(a.row(0), a.str(1))
        "mapUrl" -> mapUrl(a.row(0)!!)
        "canAddPrimary" -> canAddPrimary(a.row(0))
        "canEditPrimary" -> canEditPrimary(a.row(0)!!, a.row(1)!!)
        "historyText" -> historyText(a.row(0)!!, a.row(1)!!.mapValues { it.value.jsonPrimitive.content }) { EN_STRINGS[it] ?: it }
        "demoRecords" -> runBlocking { demo.select(a.str(0)!!); stored(a.str(0)!!) }
        "demoStored" -> stored(a.str(0)!!)
        "demoStep" -> runBlocking { step(a) }
        "list" -> when (a.str(0)) {
            "CATEGORIES" -> CATEGORIES
            "CREDIT_CATEGORIES" -> CREDIT_CATEGORIES
            "PRIMARY_CATEGORIES" -> PRIMARY_CATEGORIES
            "EXCAVATOR_FIELDS" -> EXCAVATOR_FIELDS
            "MONTH_NAMES" -> MONTH_NAMES
            "DAY_NAMES" -> DAY_NAMES
            "VEIN_STATES" -> VEIN_STATES
            "HISTORY_FIELDS" -> HISTORY_FIELDS.mapValues { (_, f) -> f.map { listOf(it.first, it.second) } }
            "HISTORY_TITLE_FIELDS" -> HISTORY_TITLE_FIELDS
            "HISTORY_PAGE_SIZE" -> HISTORY_PAGE_SIZE
            "HISTORY_IGNORED_FIELDS" -> HISTORY_IGNORED_FIELDS.toList()
            "TELEGRAM_BOT_VERSION" -> TELEGRAM_BOT_VERSION
            "SUPPORTED_LOCALES" -> SUPPORTED_LOCALES
            else -> error("Unknown list ${a.str(0)}")
        }
        "primaryCategories" -> primaryCategories(Js.truthy(a[0]))
        "withThumbs" -> withThumbs((a[0] as JsonArray).map { it.jsonPrimitive.content })
        "texts" -> EN_STRINGS.map { listOf(it.key, it.value) }
        else -> error("ParityTest does not know $fn")
    }

    private fun stored(table: String) = Json.parseToJsonElement(store["armada_demo_$table"]!!)

    private suspend fun step(a: List<JsonElement?>): JsonElement? {
        val table = a.str(1)!!
        return when (a.str(0)) {
            "select" -> demo.select(table, a.str(2)?.let { it to a.str(3)!! }, a.str(4), Js.truthy(a[5]))
            "selectOne" -> demo.selectOne(table, a.str(2)!! to a.str(3)!!)
            "insert" -> demo.insert(table, a.row(2)!!)
            "insertMany" -> demo.insert(table, a.rows(2))
            "upsert" -> demo.upsert(table, a.row(2)!!, a.str(3)!!)
            "upsertMany" -> demo.upsert(table, a.rows(2), a.str(3)!!)
            "update" -> demo.update(table, a.str(2)!!, a.row(3)!!)
            "delete" -> demo.delete(table, a.str(2)!!)
            else -> error("Unknown step ${a.str(0)}")
        }.data
    }

    // ---- Reading the questions and comparing the answers ------------------------------------

    private object NotCompared

    private fun special(e: JsonElement): String? = (e as? JsonObject)?.takeIf { it.size == 1 }?.get("$")?.jsonPrimitive?.content

    /** Figures JSON has no text for (NaN, -0, Infinity, undefined) come wrapped as {"$": "…"}. */
    private fun decode(e: JsonElement): JsonElement? = when (val s = special(e)) {
        null -> when (e) {
            is JsonObject -> JsonObject(e.mapNotNull { (k, v) -> decode(v)?.let { k to it } }.toMap())
            is JsonArray -> JsonArray(e.map { decode(it) ?: JsonNull })
            else -> e
        }
        "undefined" -> null
        else -> JsonPrimitive(s.toDouble())
    }

    private fun List<JsonElement?>.str(i: Int): String? = (this[i] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun List<JsonElement?>.n(i: Int): Double = Js.number(this[i])
    private fun List<JsonElement?>.row(i: Int): Row? = this[i] as? JsonObject
    private fun List<JsonElement?>.rows(i: Int): List<Row> = (this[i] as JsonArray).map { it as JsonObject }

    private fun property(o: Any, key: String): Any? {
        val field = o.javaClass.declaredFields.find { it.name == key }
        if (field != null) { field.isAccessible = true; return field.get(o) }
        if (o is PrimarySnap) return property(o.snap, key)
        error("${o.javaClass.simpleName} has no $key")
    }

    /** Null when the same, else where the first difference is. */
    private fun difference(expected: JsonElement, actual: Any?, at: String): String? {
        val wanted = special(expected)
        fun differs() = "$at: website $expected, Android ${if (actual is JsonElement || actual is Number) actual else "\"$actual\""}"
        return when {
            actual === NotCompared -> null
            wanted == "undefined" || expected is JsonNull -> if (actual == null || actual is JsonNull) null else differs()
            wanted != null -> sameNumber(wanted.toDouble(), actual).let { if (it) null else differs() }
            expected is JsonPrimitive -> when {
                expected.isString -> if ((if (actual is JsonPrimitive && actual.isString) actual.content else actual) == expected.content) null else differs()
                expected.content == "true" || expected.content == "false" ->
                    if ((if (actual is JsonPrimitive) actual.content else actual.toString()) == expected.content) null else differs()
                else -> if (sameNumber(expected.content.toDouble(), actual)) null else differs()
            }
            expected is JsonArray -> {
                val list = actual as? List<*> ?: return differs()
                if (list.size != expected.size) return "$at: website has ${expected.size} items, Android ${list.size}"
                expected.indices.firstNotNullOfOrNull { difference(expected[it], list[it], "$at[$it]") }
            }
            expected is JsonObject -> when (actual) {
                null -> differs()
                is Map<*, *> -> {
                    val keys = actual.filterValues { it != null }.keys
                    if (keys != expected.keys) return "$at: website has ${expected.keys}, Android $keys"
                    expected.entries.firstNotNullOfOrNull { (k, v) -> difference(v, actual[k], "$at.$k") }
                }
                else -> expected.entries.firstNotNullOfOrNull { (k, v) -> difference(v, property(actual, k), "$at.$k") }
            }
            else -> differs()
        }
    }

    private fun sameNumber(expected: Double, actual: Any?): Boolean {
        // Minus zero shows as "-0", so for calculated figures even that has to match.
        if (actual is Double && actual == 0.0 && expected == 0.0) return 1 / actual == 1 / expected
        val n = when (actual) {
            is Number -> actual.toDouble()
            is JsonPrimitive -> if (actual.isString || actual is JsonNull) return false else actual.content.toDouble()
            else -> return false
        }
        return n == expected || (n.isNaN() && expected.isNaN())
    }
}
