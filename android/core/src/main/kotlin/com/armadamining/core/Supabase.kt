package com.armadamining.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.ConnectionPool
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The text browsers give when a request can't reach the server; the website shows it as it is. */
const val NO_CONNECTION = "Failed to fetch"

class StorageError(val message: String)

/** `body` is the function's own answer when it refused; null when it could not be reached. */
class FunctionResult(val data: JsonElement?, val failed: Boolean, val message: String = "", val body: JsonElement? = null)

/**
 * The website's Supabase project, reached with the same requests supabase-js 2.106.2 makes.
 * People sign in as themselves; the database's row-level security decides what each may see and change.
 */
class Supabase(
    baseUrl: String,
    private val anonKey: String,
    private val store: KeyValueStore,
    private val cache: ReadCache,
    private val http: OkHttpClient,
    private val clientInfo: String,
    /** Waits between repeated reads; tests make them short. */
    private val retryDelays: List<Long> = listOf(1000, 2000, 4000),
) : Database {
    private val base = baseUrl.toHttpUrl()
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jsonType = "application/json".toMediaType()

    /**
     * Saves only use a connection that is new or was in use a moment ago. The server may have closed one that
     * was idle for longer, and a save that fails on it is not sent again (see [SentOnce]).
     */
    private val saving = http.newBuilder().connectionPool(ConnectionPool(1, 3, TimeUnit.SECONDS)).build()

    private fun path(p: String): HttpUrl.Builder = base.newBuilder().addPathSegments(p)

    val auth = SupabaseAuth(http, path("auth/v1").build(), anonKey, clientInfo, store, "sb-${base.host.substringBefore('.')}-auth-token")

    private suspend fun request(url: HttpUrl): Pair<Request.Builder, String> {
        val session = auth.getSession()
        val builder = Request.Builder().url(url).header("apikey", anonKey)
            .header("Authorization", "Bearer ${session?.accessToken ?: anonKey}").header("X-Client-Info", clientInfo)
        return builder to (session?.userId ?: "")
    }

    private fun body(json: JsonElement): RequestBody = SentOnce(Js.stringify(json)!!.toRequestBody(jsonType))

    // ---- Database ------------------------------------------------------------------------------

    private suspend fun read(url: HttpUrl): DbResult {
        var attempt = 0
        while (true) {
            val (builder, userId) = request(url)
            val request = builder.header("Accept-Profile", "public").apply { if (attempt > 0) header("X-Retry-Count", "$attempt") }.build()
            val answer = try { networkFirst(request, "$userId $url") } catch (_: IOException) { null }
            if (answer != null && answer.status !in setOf(503, 520)) return result(answer)
            if (attempt >= retryDelays.size) return if (answer != null) result(answer) else noConnection()
            val asked = answer?.headers?.get("Retry-After")
            delay(if (asked != null) (asked.toLongOrNull() ?: 0).coerceAtLeast(0) * 1000 else retryDelays[attempt])
            attempt++
        }
    }

    /**
     * Asks the server first. After 5 seconds without an answer, or without signal, the last answer
     * of the past hour is used if there is one; otherwise it keeps waiting for the server.
     */
    private suspend fun networkFirst(request: Request, key: String): HttpAnswer {
        val network = background.async {
            runCatching {
                http.newCall(request).answer().also { if (it.status == 200) cache.put(key, it.body) }
            }
        }
        fun kept(): HttpAnswer? = cache.get(key)?.let { HttpAnswer(200, "OK", okhttp3.Headers.headersOf(), it) }
        val quick = withTimeoutOrNull(5000) { network.await() }
        if (quick == null) kept()?.let { return it }
        val answer = quick ?: network.await()
        return answer.getOrNull() ?: kept() ?: throw IOException(NO_CONNECTION)
    }

    private suspend fun write(url: HttpUrl, method: String, body: JsonElement?, prefer: List<String>, single: Boolean = false): DbResult {
        val (builder, _) = request(url)
        builder.header("Content-Profile", "public")
        if (prefer.isNotEmpty()) builder.header("Prefer", prefer.joinToString(", "))
        if (single) builder.header("Accept", "application/vnd.pgrst.object+json")
        builder.method(method, if (body != null) body(body) else SentOnce(ByteArray(0).toRequestBody(if (method == "DELETE") null else jsonType)))
        val answer = try { saving.newCall(builder.build()).answer() } catch (_: IOException) { return noConnection() }
        return result(answer)
    }

    private fun noConnection() = DbResult(null, DbError("TypeError: $NO_CONNECTION"))

    private fun result(answer: HttpAnswer): DbResult {
        val data = if (answer.body.isEmpty()) null else try { Json.parseToJsonElement(answer.body) } catch (_: SerializationException) { null }
        if (answer.ok) return DbResult(data, null)
        val e = data as? JsonObject
        if (e == null && answer.status == 404 && (data is JsonArray || answer.body.isEmpty())) return DbResult(data, null)
        return DbResult(null, DbError(e?.text("message") ?: answer.body, e?.text("code")))
    }

    private fun oneRow(r: DbResult): DbResult {
        val rows = r.data as? JsonArray ?: return r
        if (rows.size > 1) return DbResult(null, DbError("JSON object requested, multiple (or no) rows returned", "PGRST116"))
        return DbResult(rows.firstOrNull(), null)
    }

    private fun table(name: String) = path("rest/v1/$name")

    private fun HttpUrl.Builder.where(eq: Pair<String, String>) = addQueryParameter(eq.first, "eq.${eq.second}")

    /** The columns named in any of the rows, quoted: tells the database which fields a list of rows brings. */
    private fun HttpUrl.Builder.columns(rows: List<Row>) = apply {
        val names = rows.flatMap { it.keys }.distinct()
        if (names.isNotEmpty()) addQueryParameter("columns", names.joinToString(",") { "\"$it\"" })
    }

    override suspend fun select(table: String, eq: Pair<String, String>?, order: String?, ascending: Boolean, columns: String): DbResult =
        read(table(table).addQueryParameter("select", columns).apply {
            if (eq != null) where(eq)
            if (order != null) addQueryParameter("order", "$order.${if (ascending) "asc" else "desc"}")
        }.build())

    override suspend fun selectOne(table: String, eq: Pair<String, String>): DbResult = oneRow(select(table, eq))

    override suspend fun insert(table: String, rows: List<Row>): DbResult =
        write(table(table).columns(rows).build(), "POST", JsonArray(rows), emptyList())

    override suspend fun insert(table: String, row: Row): DbResult = write(table(table).build(), "POST", row, emptyList())

    override suspend fun insertAndReturn(table: String, row: Row): DbResult =
        write(table(table).addQueryParameter("select", "*").build(), "POST", row, listOf("return=representation"), single = true)

    private fun conflict(table: String, onConflict: String) = table(table).addQueryParameter("on_conflict", onConflict)

    override suspend fun upsert(table: String, rows: List<Row>, onConflict: String): DbResult =
        write(conflict(table, onConflict).columns(rows).build(), "POST", JsonArray(rows), listOf("resolution=merge-duplicates"))

    override suspend fun upsert(table: String, row: Row, onConflict: String): DbResult =
        write(conflict(table, onConflict).build(), "POST", row, listOf("resolution=merge-duplicates"))

    override suspend fun upsertAndReturn(table: String, row: Row, onConflict: String): DbResult =
        oneRow(write(conflict(table, onConflict).addQueryParameter("select", "*").build(), "POST", row, listOf("resolution=merge-duplicates", "return=representation")))

    override suspend fun update(table: String, id: String, changes: Row, returning: Boolean): DbResult {
        val rows = table(table).where("id" to id)
        return if (returning) write(rows.addQueryParameter("select", "*").build(), "PATCH", changes, listOf("return=representation"))
        else write(rows.build(), "PATCH", changes, emptyList())
    }

    override suspend fun delete(table: String, id: String): DbResult =
        write(table(table).where("id" to id).addQueryParameter("select", "*").build(), "DELETE", null, listOf("return=representation"))

    override suspend fun deleteWhere(table: String, eq: Pair<String, String>): DbResult =
        write(table(table).where(eq).build(), "DELETE", null, emptyList())

    /** Runs a database function. */
    suspend fun rpc(name: String, args: Row): DbResult = write(path("rest/v1/rpc/$name").build(), "POST", args, emptyList())

    // ---- Photo files -----------------------------------------------------------------------------

    private suspend fun storage(url: HttpUrl, method: String, body: RequestBody, headers: Map<String, String> = emptyMap()): Pair<JsonElement?, StorageError?> {
        val (builder, _) = request(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        val answer = try { saving.newCall(builder.method(method, body).build()).answer() } catch (_: IOException) { return null to StorageError(NO_CONNECTION) }
        val data = try { Json.parseToJsonElement(answer.body) } catch (_: SerializationException) { null }
        if (answer.ok) return data to null
        val e = data as? JsonObject ?: return null to StorageError(answer.message.ifEmpty { "HTTP ${answer.status} error" })
        val message = e.text("msg") ?: e.text("message") ?: e.text("error_description") ?: e.text("error") ?: (e["error"] as? JsonObject)?.text("message")
        return null to StorageError(message ?: Js.stringify(e)!!)
    }

    suspend fun uploadPhoto(path: String, jpeg: ByteArray): StorageError? = storage(
        path("storage/v1/object/samples/$path").build(), "POST", SentOnce(jpeg.toRequestBody("image/jpeg".toMediaType())),
        mapOf("x-upsert" to "false", "cache-control" to "max-age=3600"),
    ).second

    suspend fun removePhotos(paths: List<String>): StorageError? =
        storage(path("storage/v1/object/samples").build(), "DELETE", body(rowOf("prefixes" to paths))).second

    private fun signed(o: JsonElement?): String? =
        (o as? JsonObject)?.text("signedURL")?.ifEmpty { null }?.let { base.newBuilder().addPathSegments("storage/v1").build().toString() + it }

    /** Links to private photos that work for an hour. */
    suspend fun signedUrls(paths: List<String>): List<String?>? =
        (storage(path("storage/v1/object/sign/samples").build(), "POST", body(rowOf("expiresIn" to 3600, "paths" to paths))).first as? JsonArray)?.map(::signed)

    suspend fun signedUrl(path: String): String? =
        signed(storage(path("storage/v1/object/sign/samples/$path").build(), "POST", body(rowOf("expiresIn" to 3600))).first)

    // ---- The Telegram bot --------------------------------------------------------------------------

    suspend fun invoke(function: String, args: Row): FunctionResult {
        val (builder, _) = request(path("functions/v1/$function").build())
        // Posting past reports takes the bot a while.
        val patient = saving.newBuilder().readTimeout(3, TimeUnit.MINUTES).build()
        val answer = try { patient.newCall(builder.post(body(args)).build()).answer() } catch (_: IOException) {
            return FunctionResult(null, true, "Failed to send a request to the Edge Function")
        }
        val data = try { Json.parseToJsonElement(answer.body) } catch (_: SerializationException) { null }
        if (answer.headers["x-relay-error"] == "true") return FunctionResult(null, true, "Relay Error invoking the Edge Function", data)
        if (!answer.ok) return FunctionResult(null, true, "Edge Function returned a non-2xx status code", data)
        return FunctionResult(data ?: JsonPrimitive(answer.body), false)
    }
}
