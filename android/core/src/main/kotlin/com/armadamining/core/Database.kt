package com.armadamining.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** Small settings kept on the phone, as the website keeps them in localStorage. */
interface KeyValueStore {
    operator fun get(key: String): String?
    operator fun set(key: String, value: String)
    fun remove(key: String)
}

class DbError(val message: String, val code: String? = null)

class DbResult(val data: JsonElement?, val error: DbError?) {
    /** data || [] */
    val rows: List<Row> get() = (data as? JsonArray)?.filterIsInstance<JsonObject>() ?: emptyList()
    val row: Row? get() = data as? JsonObject
    /** !data || data.length === 0 */
    val nothingChanged: Boolean get() = data == null || data is JsonNull || (data is JsonArray && data.isEmpty())
}

/** The database requests the website makes. Demo Mode answers them on the phone; otherwise they go to Supabase. */
interface Database {
    /** select().eq().order() */
    suspend fun select(table: String, eq: Pair<String, String>? = null, order: String? = null, ascending: Boolean = true, columns: String = "*"): DbResult

    /** select().eq().maybeSingle() */
    suspend fun selectOne(table: String, eq: Pair<String, String>): DbResult

    suspend fun insert(table: String, rows: List<Row>): DbResult

    /** insert(row).select().single() */
    suspend fun insertAndReturn(table: String, row: Row): DbResult

    suspend fun insert(table: String, row: Row): DbResult

    suspend fun upsert(table: String, rows: List<Row>, onConflict: String): DbResult

    suspend fun upsert(table: String, row: Row, onConflict: String): DbResult

    /** upsert(row).select().maybeSingle() */
    suspend fun upsertAndReturn(table: String, row: Row, onConflict: String): DbResult

    /** update(changes).eq('id', id), and .select() when the changed rows are wanted back. */
    suspend fun update(table: String, id: String, changes: Row, returning: Boolean = true): DbResult

    /** delete().eq('id', id).select() */
    suspend fun delete(table: String, id: String): DbResult

    /** delete().eq(field, value) */
    suspend fun deleteWhere(table: String, eq: Pair<String, String>): DbResult
}
