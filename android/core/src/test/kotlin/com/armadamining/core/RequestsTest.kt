package com.armadamining.core

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** The Android client sends what the website's Supabase library sends, and copes with bad signal in the same way. */
class RequestsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private class MemoryStore : KeyValueStore {
        val map = HashMap<String, String>()
        override fun get(key: String) = map[key]
        override fun set(key: String, value: String) { map[key] = value }
        override fun remove(key: String) { map.remove(key) }
    }

    private var now = 1_800_000_000_000L
    private val store = MemoryStore()
    private val sent = mutableListOf<Request>()
    private var server: (Request) -> Pair<Int, String> = { usual(it) }
    private val changes = mutableListOf<Session?>()

    @Before
    fun clock() { Clock.now = { now } }

    private fun session(token: String = "token-1", expiresIn: Long = 3600) = rowOf(
        "access_token" to token, "refresh_token" to "refresh-1", "token_type" to "bearer", "expires_in" to 3600,
        "expires_at" to now / 1000 + expiresIn, "user" to rowOf("id" to "u1", "email" to "a@b.c"),
    )

    private fun usual(r: Request): Pair<Int, String> {
        val path = r.url.encodedPath
        return 200 to when {
            path.endsWith("/token") -> (session("token-2") + rowOf("refresh_token" to "refresh-2")).toString()
            path.endsWith("/sign/samples") -> "[]"
            "/sign/" in path -> """{"signedURL":"/object/sign/x?token=1"}"""
            else -> "[]"
        }
    }

    private fun client(signedIn: Row? = session()): Supabase {
        if (signedIn != null) store["sb-demo-auth-token"] = signedIn.toString()
        val http = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val request = chain.request()
            synchronized(sent) { sent += request }
            val (status, body) = server(request)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("").body(body.toResponseBody("application/json".toMediaType())).build()
        }).build()
        return Supabase("https://demo.supabase.co", "anon-key", store, ReadCache(folder.root), http, "test", listOf(10, 20, 40)).also { s ->
            s.auth.onChange = { changes += it }
            runBlocking { s.auth.start() }
        }
    }

    private fun Request.text(): String = Buffer().also { body?.writeTo(it) }.readUtf8()

    @Test
    fun sameRequestsAsTheWebsitesLibrary() = runBlocking {
        val file = File(System.getProperty("requests.file")!!)
        val website = Json.parseToJsonElement(file.readText()).jsonObject
        val expired = { session(expiresIn = -100_000) }
        val ops: Map<String, Pair<Row?, suspend (Supabase) -> Unit>> = mapOf(
            "signIn" to (null to { it.auth.signIn("a@b.c", "pw") }),
            "signOut" to (session() to { it.auth.signOut() }),
            "readWithExpiredSession" to (expired() to { it.select("sites", order = "name") }),
            "readSignedOut" to (null to { it.select("sites", order = "name") }),
            "sites" to (session() to { it.select("sites", order = "name") }),
            "profile" to (session() to { it.selectOne("users", "id" to "u1") }),
            "logs" to (session() to { it.select("daily_logs", "site_id" to "site 1&x", "date", ascending = false) }),
            "translations" to (session() to { it.select("translations", "locale" to "am", columns = "key,value") }),
            "insert" to (session() to { it.insert("transactions", rowOf("amount" to 12.5, "category" to "Fuel", "notes" to null, "date" to "2026-01-05", "sacks" to 6.0)) }),
            "insertMany" to (session() to { it.insert("daily_logs", listOf(rowOf("a" to 1, "b" to "x"), rowOf("a" to 2, "c" to true))) }),
            "insertAndReturn" to (session() to { it.insertAndReturn("sites", rowOf("name" to "N", "location" to "")) }),
            "upsert" to (session() to { it.upsert("daily_logs", rowOf("site_id" to "s", "date" to "d", "gold_g" to 1), "site_id,date") }),
            "upsertMany" to (session() to { it.upsert("translations", listOf(rowOf("locale" to "am", "key" to "k", "value" to "v", "updated_by" to "u")), "locale,key") }),
            "upsertAndReturn" to (session() to { it.upsertAndReturn("site_telegram", rowOf("site_id" to "s", "chat_id" to "-100"), "site_id") }),
            "update" to (session() to { it.update("shafts", "x1", rowOf("closed_on" to null, "name" to "Pit \"1\"")) }),
            "updateOnly" to (session() to { it.update("inputs", "x1", rowOf("gold_price" to 8000, "updated_by" to "u"), returning = false) }),
            "delete" to (session() to { it.delete("shafts", "x1") }),
            "deleteWhere" to (session() to { it.deleteWhere("site_telegram", "site_id" to "s") }),
            "rpc" to (session() to { it.rpc("site_change_history", rowOf("p_site_id" to "s", "p_before_time" to null, "p_before_id" to null, "p_limit" to 50)) }),
            "upload" to (session() to { it.uploadPhoto("site/shaft/1-0.jpg", ByteArray(5)) }),
            "signedUrls" to (session() to { it.signedUrls(listOf("a/b.jpg", "c.jpg")) }),
            "signedUrl" to (session() to { it.signedUrl("a/b/c.jpg") }),
            "removePhotos" to (session() to { it.removePhotos(listOf("a/b.jpg", "a/b.thumb.jpg")) }),
            "invoke" to (session() to { it.invoke("telegram-reports", rowOf("action" to "version", "site_id" to "s")) }),
        )
        assertEquals("Every recorded operation is compared", website.keys, ops.keys)
        val wrong = mutableListOf<String>()
        for ((name, op) in ops) {
            store.map.clear(); sent.clear(); folder.root.listFiles()?.forEach { it.delete() }
            op.second(client(op.first))
            val expected = website.getValue(name).jsonArray.map { describe(it.jsonObject) }
            val actual = sent.map(::describe)
            if (expected != actual) wrong += "$name\n  website: $expected\n  Android: $actual"
        }
        println("${ops.size} kinds of request compared, ${wrong.size} different")
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
    }

    private val headersThatMatter = setOf("apikey", "authorization", "prefer", "accept", "accept-profile", "content-profile", "x-upsert", "cache-control", "content-type", "x-supabase-api-version")

    private fun describe(method: String, path: String, query: List<Pair<String, String>>, headers: Map<String, String>, body: JsonElement) = listOf(
        method, path, query.sortedBy { it.first },
        headers.mapKeys { it.key.lowercase() }.filterKeys { it in headersThatMatter }
            .mapValues { (k, v) -> if (k == "prefer") v.split(",").map { it.trim() }.sorted().toString() else v.lowercase().substringBefore(";") }
            // A request without a body has no type; the library sends one anyway.
            .filter { (k, v) -> !(k == "content-type" && body is JsonNull) && !(k == "accept" && v == "*/*") }.toSortedMap(),
        body,
    )

    private fun describe(r: JsonObject) = describe(
        r.getValue("method").jsonPrimitive.content, r.getValue("path").jsonPrimitive.content,
        r.getValue("query").jsonArray.map { it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1].jsonPrimitive.content },
        r.getValue("headers").jsonObject.mapValues { it.value.jsonPrimitive.content },
        // Signing out sends no body on the website; the empty one here means the same to the server.
        r.getValue("body").let { if (r.getValue("path").jsonPrimitive.content.endsWith("/logout")) JsonNull else it },
    )

    private fun describe(r: Request): List<Any> {
        val type = r.body?.contentType()?.toString()
        val text = r.text()
        val body = when {
            r.body == null || r.body!!.contentLength() == 0L || r.url.encodedPath.endsWith("/logout") -> JsonNull
            type == "image/jpeg" -> JsonPrimitive("bytes:${r.body!!.contentLength()}")
            else -> Json.parseToJsonElement(text)
        }
        val query = (0 until r.url.querySize).map { r.url.queryParameterName(it) to (r.url.queryParameterValue(it) ?: "") }
        return describe(r.method, r.url.encodedPath, query, r.headers.toMap() + (if (type != null) mapOf("content-type" to type) else emptyMap()), body)
    }

    @Test
    fun withoutSignalFiguresOfThePastHourCanStillBeRead() = runBlocking {
        val s = client()
        server = { 200 to """[{"id":"a"}]""" }
        assertEquals("a", s.select("sites").rows.single().id)
        server = { throw IOException("no signal") }
        assertEquals("a", s.select("sites").rows.single().id)
        assertEquals("TypeError: Failed to fetch", s.select("shafts").error?.message)
        assertEquals("Asked once and repeated three times", 4, sent.count { it.url.encodedPath.endsWith("shafts") })
        now += 3_590_000
        store["sb-demo-auth-token"] = session().toString()
        assertEquals("a", s.select("sites").rows.single().id)
        now += 20_000
        assertEquals("TypeError: Failed to fetch", s.select("sites").error?.message)
    }

    @Test
    fun savingWithoutSignalFailsAndIsNotSentLater() = runBlocking {
        val s = client()
        server = { throw IOException("no signal") }
        val r = s.insert("daily_logs", rowOf("gold_g" to 1))
        assertEquals("TypeError: Failed to fetch", r.error?.message)
        server = { usual(it) }
        val before = sent.size
        s.select("sites")
        assertEquals(before + 1, sent.size)
    }

    /** A real server on this computer. It hangs up when nothing is asked for a while, and with `breaks` also after each save has arrived. */
    private class SmallServer(private val breaks: Boolean, private val patienceMs: Int = 60_000) : Closeable {
        private val socket = ServerSocket(0)
        val address = "http://127.0.0.1:${socket.localPort}"
        val saves = AtomicInteger()

        init {
            thread(isDaemon = true) {
                while (true) {
                    val connection = try { socket.accept() } catch (_: IOException) { break }
                    thread(isDaemon = true) { try { connection.use(::serve) } catch (_: IOException) { } }
                }
            }
        }

        private fun serve(connection: Socket) {
            connection.soTimeout = patienceMs
            val from = connection.getInputStream().buffered()
            while (true) {
                val head = StringBuilder()
                while (!head.endsWith("\r\n\r\n")) head.append(from.read().also { if (it < 0) return }.toChar())
                val length = Regex("(?i)content-length: (\\d+)").find(head)?.groupValues?.get(1)?.toInt() ?: 0
                repeat(length) { from.read() }
                if (!head.startsWith("GET")) { saves.incrementAndGet(); if (breaks) return }
                connection.getOutputStream().apply { write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 2\r\n\r\n[]".toByteArray()); flush() }
            }
        }

        override fun close() = socket.close()
    }

    private suspend fun client(server: SmallServer): Supabase {
        store["sb-127-auth-token"] = session().toString()
        return Supabase(server.address, "anon-key", store, ReadCache(folder.root), OkHttpClient(), "test", listOf(10, 20, 40)).also { it.auth.start() }
    }

    @Test
    fun aSaveIsNeverSentTwiceWhenTheConnectionBreaks() = runBlocking {
        SmallServer(breaks = true).use { server ->
            val s = client(server)
            val saves = listOf<suspend () -> Any?>(
                { s.insert("transactions", rowOf("amount" to 5)).error?.message },
                { s.upsert("daily_logs", rowOf("gold_g" to 1), "site_id,date").error?.message },
                { s.update("shafts", "x", rowOf("name" to "Pit 1")).error?.message },
                { s.delete("daily_logs", "x").error?.message },
                { s.uploadPhoto("a.jpg", ByteArray(9))?.message },
                { s.invoke("telegram-reports", rowOf("action" to "send_test")).message },
            )
            for (save in saves) {
                assertNull(s.select("sites").error) // The connection is open and has been used, as in the app.
                assertNotNull(save())
            }
            assertEquals("Each save arrived once", saves.size, server.saves.get())
        }
    }

    @Test
    fun aSaveAfterAPauseArrivesAlthoughTheServerHungUp() = runBlocking {
        SmallServer(breaks = false, patienceMs = 3500).use { server ->
            val s = client(server)
            assertNull(s.select("sites").error)
            assertNull(s.insert("transactions", rowOf("amount" to 5)).error)
            Thread.sleep(4500)
            assertNull(s.insert("transactions", rowOf("amount" to 6)).error)
            Thread.sleep(4500)
            assertNull(s.uploadPhoto("a.jpg", ByteArray(9)))
            assertEquals(3, server.saves.get())
        }
    }

    @Test
    fun aSlowConnectionShowsTheLastFiguresAfterFiveSeconds() = runBlocking {
        val s = client()
        server = { 200 to """[{"id":"old"}]""" }
        s.select("sites")
        server = { Thread.sleep(6500); 200 to """[{"id":"new"}]""" }
        val started = System.nanoTime()
        assertEquals("old", withTimeout(6000) { s.select("sites") }.rows.single().id)
        assertTrue((System.nanoTime() - started) / 1e9 in 4.9..5.9)
        Thread.sleep(2000) // The late answer is still kept for next time.
        server = { throw IOException("no signal") }
        assertEquals("new", s.select("sites").rows.single().id)
    }

    @Test
    fun oneUsersFiguresAreNeverShownToAnother() = runBlocking {
        val s = client()
        server = { 200 to """[{"id":"secret"}]""" }
        s.select("sites")
        store["sb-demo-auth-token"] = (session() + rowOf("user" to rowOf("id" to "u2"))).toString()
        server = { throw IOException("no signal") }
        assertNotNull(s.select("sites").error)
    }

    @Test
    fun errorsKeepTheDatabasesWords() = runBlocking {
        val s = client()
        server = { 409 to """{"message":"new row violates row-level security policy","code":"42501"}""" }
        assertEquals("new row violates row-level security policy", s.insert("daily_logs", rowOf("a" to 1)).error?.message)
        assertEquals("42501", s.delete("shafts", "1").error?.code)
        server = { 400 to """{"error":"invalid_grant","error_description":"x","msg":"Invalid login credentials"}""" }
        assertEquals("Invalid login credentials", s.auth.signIn("a", "b").error?.message)
        server = { 400 to """{"statusCode":"409","error":"Duplicate","message":"The resource already exists"}""" }
        assertEquals("The resource already exists", s.uploadPhoto("a.jpg", ByteArray(1))?.message)
        server = { throw IOException() }
        assertEquals("Failed to fetch", s.auth.signIn("a", "b").error?.message)
        assertEquals("Failed to fetch", s.uploadPhoto("a.jpg", ByteArray(1))?.message)
    }

    @Test
    fun theSignInIsRenewedKeptWithoutSignalAndDroppedWhenRefused() = runBlocking {
        val s = client()
        assertEquals("token-1", s.auth.getSession()?.accessToken)
        now += 3_520_000 // 80 seconds left: renewed before use
        assertEquals("token-2", s.auth.getSession()?.accessToken)
        assertEquals("token-2", changes.last()?.accessToken)
        assertTrue(store["sb-demo-auth-token"]!!.contains("refresh-2"))

        store["sb-demo-auth-token"] = session(expiresIn = -10).toString()
        server = { now += 40_000; throw IOException("no signal") }
        assertNull(s.auth.getSession())
        assertNotNull("Kept for when there is signal", store["sb-demo-auth-token"])

        store["sb-demo-auth-token"] = session(expiresIn = -10).toString()
        server = { 400 to """{"error_code":"refresh_token_not_found","msg":"Invalid Refresh Token"}""" }
        assertNull(s.auth.getSession())
        assertNull(store["sb-demo-auth-token"])
        assertNull(changes.last())
    }

    @Test
    fun returningToTheAppReloadsAndSigningOutForgets() = runBlocking {
        val s = client()
        s.auth.returnToApp()
        assertEquals("token-1", changes.single()?.accessToken)
        server = { throw IOException("no signal") }
        assertEquals("Failed to fetch", s.auth.signOut()?.message)
        assertNotNull(store["sb-demo-auth-token"])
        server = { 401 to "{}" }
        assertNull(s.auth.signOut())
        assertNull(store["sb-demo-auth-token"])
        assertNull(changes.last())
    }
}
