package com.armadamining.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

const val DEMO_EMAIL = "demo@armadamining.com"
const val DEMO_USER_ID = "b05f2b9a-69df-4764-bdda-e80b660808dd"
const val DEMO_SITE_ID = "demo-site-id"
const val DEMO_PRIMARY_SITE_ID = "demo-primary-site-id"

/**
 * Demo Mode's own database: sample records kept on the phone under armada_demo_<table>.
 * It never contacts Supabase. Ported from MockQueryBuilder in src/App.jsx. One thing differs:
 * insertAndReturn works, so New Site and Clone finish here (on the website they stop half-way in Demo Mode).
 */
class DemoDatabase(private val store: KeyValueStore) : Database {

    private fun key(table: String) = "armada_demo_$table"

    private fun load(table: String): List<Row> {
        store[key(table)]?.let { raw -> return (Json.parseToJsonElement(raw) as JsonArray).map { it as JsonObject } }
        return demoRecords(table).also { save(table, it) }
    }

    private fun save(table: String, rows: List<Row>) { store[key(table)] = Js.stringify(JsonArray(rows))!! }

    private fun matches(row: Row, eq: Pair<String, String>?) = eq == null || Js.same(row[eq.first], JsonPrimitive(eq.second))

    private fun ok(data: JsonElement?) = DbResult(data, null)

    override suspend fun select(table: String, eq: Pair<String, String>?, order: String?, ascending: Boolean, columns: String): DbResult {
        val rows = load(table).filter { matches(it, eq) }
        return ok(JsonArray(if (order == null) rows else rows.sortedWith { a, b -> compare(a[order], b[order], ascending) }))
    }

    /** Missing values go last in both directions, as on the website. */
    private fun compare(a: JsonElement?, b: JsonElement?, ascending: Boolean): Int {
        if (Js.same(a, b)) return 0
        if (a == null || a is JsonNull) return 1
        if (b == null || b is JsonNull) return -1
        val cmp = if (a is JsonPrimitive && a.isString) Js.localeCompare.compare(a.content, Js.string(b))
        else (Js.number(a) - Js.number(b)).let { if (it > 0) 1 else if (it < 0) -1 else 0 }
        return if (ascending) cmp else -cmp
    }

    override suspend fun selectOne(table: String, eq: Pair<String, String>): DbResult =
        ok(load(table).firstOrNull { matches(it, eq) })

    override suspend fun insert(table: String, rows: List<Row>): DbResult {
        val now = Clock.now()
        val added = rows.mapIndexed { i, r -> rowOf("id" to "demo-$table-$now-$i", "created_at" to nowISO()) + r }
        save(table, load(table) + added)
        return ok(JsonArray(added))
    }

    override suspend fun insert(table: String, row: Row): DbResult = ok(insert(table, listOf(row)).rows.first())

    override suspend fun insertAndReturn(table: String, row: Row): DbResult = insert(table, row)

    override suspend fun upsert(table: String, rows: List<Row>, onConflict: String): DbResult {
        val items = load(table).toMutableList()
        val columns = onConflict.split(",").filter { it.isNotEmpty() }
        val saved = rows.map { r ->
            val at = if (columns.isEmpty()) -1 else items.indexOfFirst { item -> columns.all { Js.string(item[it]) == Js.string(r[it]) } }
            val kept = LinkedHashMap<String, JsonElement>()
            if (at >= 0) {
                items[at]["id"]?.let { kept["id"] = it }
                items[at]["created_at"]?.let { kept["created_at"] = it }
            } else {
                kept["id"] = JsonPrimitive("demo-$table-${Clock.now()}")
                kept["created_at"] = JsonPrimitive(nowISO())
            }
            val row = JsonObject(kept) + r
            if (at >= 0) items[at] = row else items += row
            row
        }
        save(table, items)
        return ok(JsonArray(saved))
    }

    override suspend fun upsert(table: String, row: Row, onConflict: String): DbResult = ok(upsert(table, listOf(row), onConflict).rows.first())

    override suspend fun upsertAndReturn(table: String, row: Row, onConflict: String): DbResult = upsert(table, row, onConflict)

    override suspend fun update(table: String, id: String, changes: Row, returning: Boolean): DbResult {
        val changed = mutableListOf<Row>()
        save(table, load(table).map { row -> if (matches(row, "id" to id)) (row + changes).also { changed += it } else row })
        return ok(JsonArray(changed))
    }

    override suspend fun delete(table: String, id: String): DbResult = deleteWhere(table, "id" to id)

    override suspend fun deleteWhere(table: String, eq: Pair<String, String>): DbResult {
        val (removed, kept) = load(table).partition { matches(it, eq) }
        save(table, kept)
        return ok(JsonArray(removed))
    }

    companion object {
        /** What the "Reset Data" button puts back. Users, balance resets and translations stay, as on the website. */
        val RESET_TABLES = listOf("daily_logs", "transactions", "inputs", "sites", "shafts", "sack_counts", "milling_results", "excavator_logs", "shaft_samples")

        fun reset(store: KeyValueStore) = RESET_TABLES.forEach { store.remove("armada_demo_$it") }
    }
}
