package com.armadamining.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

class Session(val raw: Row) {
    val accessToken: String get() = raw.text("access_token") ?: ""
    val refreshToken: String? get() = raw.text("refresh_token")
    /** Seconds since 1970, or null when it never expires. */
    val expiresAt: Double? get() = if (raw.isNullish("expires_at")) null else raw.number("expires_at")
    private val user: JsonObject? get() = raw["user"] as? JsonObject
    val userId: String get() = user?.id ?: ""
    val email: String? get() = user?.text("email")
}

/** `retryable`: the server could not be reached or was busy, so the sign-in is kept and tried again later. */
class AuthError(val message: String, val status: Int, val retryable: Boolean = false)

class SignInResult(val session: Session?, val error: AuthError?)

/**
 * Signing in and staying signed in, the way supabase-js 2.106.2 does it on the website: the session is
 * kept on the phone, renewed 90 seconds before it runs out, and only dropped when the server refuses it.
 */
class SupabaseAuth internal constructor(
    private val http: OkHttpClient,
    private val url: HttpUrl,
    private val anonKey: String,
    private val clientInfo: String,
    private val store: KeyValueStore,
    private val storageKey: String,
) {
    companion object {
        private const val TICK_MS = 30_000L
        private const val EXPIRY_MARGIN_MS = 3 * TICK_MS
        private val BUSY = setOf(502, 503, 504, 520, 521, 522, 523, 524, 530)
        private val JSON_TYPE = "application/json;charset=UTF-8".toMediaType()
    }

    /** Called with the session after every sign-in, renewal or return to the app, and with null after signing out. */
    var onChange: (Session?) -> Unit = {}

    private val lock = Mutex()
    private val started = CompletableDeferred<Unit>()

    private fun stored(): Session? {
        val raw = store[storageKey] ?: return null
        val session = try { (Json.parseToJsonElement(raw) as? JsonObject)?.let(::Session) } catch (_: SerializationException) { null }
        if (session == null || session.accessToken.isEmpty() || session.refreshToken == null || "expires_at" !in session.raw) {
            remove()
            return null
        }
        return session
    }

    private fun save(session: Session) { store[storageKey] = session.raw.toString() }

    private fun remove() {
        store.remove(storageKey)
        onChange(null)
    }

    private fun Session.runsOut() = expiresAt.let { it != null && it * 1000 - Clock.now() < EXPIRY_MARGIN_MS }

    /** At app start: gives the stored session, renewed if it ran out, or null when a new sign-in is needed. */
    suspend fun start(): Session? {
        if (started.isCompleted) return getSession()
        val session = lock.withLock { stored()?.let { if (it.runsOut()) renew(it) else it } }
        started.complete(Unit)
        return session
    }

    /** The current session, renewed first if needed; null when signed out or when it can't be renewed now. */
    suspend fun getSession(): Session? {
        started.await()
        return lock.withLock {
            val session = stored()
            if (session == null || !session.runsOut()) session else renew(session)
        }
    }

    /** When the app comes back to the front. Tells the app about the session again, so it reloads its figures. */
    suspend fun returnToApp() {
        started.await()
        lock.withLock {
            val session = stored() ?: return
            if (session.runsOut()) renew(session) else onChange(session)
        }
    }

    /** While the app is in front: renews the session shortly before it runs out. Runs until cancelled. */
    suspend fun keepFresh() {
        started.await()
        while (true) {
            // When something else is using the session (perhaps renewing it), this turn is left out.
            if (lock.tryLock()) try {
                val session = stored()
                val expires = session?.expiresAt
                if (session != null && expires != null && Math.floor((expires * 1000 - Clock.now()) / TICK_MS) <= 3) renew(session)
            } finally {
                lock.unlock()
            }
            delay(TICK_MS)
        }
    }

    private suspend fun renew(session: Session): Session? {
        val token = session.refreshToken?.ifEmpty { null } ?: return null
        val startedAt = Clock.now()
        var attempt = 0
        while (true) {
            if (attempt > 0) delay(200L shl (attempt - 1))
            val (data, error) = post("token", "refresh_token", rowOf("refresh_token" to token))
            if (error == null) {
                val renewed = sessionFrom(data)
                if (renewed == null) { remove(); return null }
                save(renewed)
                onChange(renewed)
                return renewed
            }
            if (!error.retryable) { remove(); return null }
            if (Clock.now() + (200L shl attempt) - startedAt >= TICK_MS) return null
            attempt++
        }
    }

    suspend fun signIn(email: String, password: String): SignInResult {
        val (data, error) = post("token", "password", rowOf("email" to email, "password" to password, "gotrue_meta_security" to rowOf()))
        if (error != null) return SignInResult(null, error)
        val session = sessionFrom(data) ?: return SignInResult(null, AuthError("Auth session or user missing", 500))
        lock.withLock {
            save(session)
            onChange(session)
        }
        return SignInResult(session, null)
    }

    suspend fun signOut(): AuthError? {
        started.await()
        return lock.withLock {
            val session = stored()?.let { if (it.runsOut()) renew(it) ?: return AuthError("Failed to fetch", 0, true) else it }
            if (session != null) {
                val request = request(url.newBuilder().addPathSegment("logout").addQueryParameter("scope", "global").build(), session.accessToken)
                    .post("{}".toRequestBody(JSON_TYPE)).build()
                val error = send(request).second
                if (error != null && error.status !in setOf(401, 403, 404)) return error
            }
            remove()
            null
        }
    }

    private fun sessionFrom(data: JsonElement?): Session? {
        val raw = data as? JsonObject ?: return null
        if (!raw.truthy("access_token") || !raw.truthy("refresh_token") || !raw.truthy("expires_in") || raw["user"] !is JsonObject) return null
        val expiresAt = if (raw.truthy("expires_at")) raw.number("expires_at") else Js.round(Clock.now() / 1000.0) + raw.number("expires_in")
        return Session(raw + rowOf("expires_at" to expiresAt))
    }

    private fun request(url: HttpUrl, token: String) = Request.Builder().url(url)
        .header("apikey", anonKey).header("Authorization", "Bearer $token")
        .header("X-Client-Info", clientInfo).header("X-Supabase-Api-Version", "2024-01-01")

    private suspend fun post(path: String, grantType: String, body: Row): Pair<JsonElement?, AuthError?> =
        send(request(url.newBuilder().addPathSegment(path).addQueryParameter("grant_type", grantType).build(), anonKey)
            .post(body.toString().toRequestBody(JSON_TYPE)).build())

    private suspend fun send(request: Request): Pair<JsonElement?, AuthError?> {
        val answer = try { http.newCall(request).answer() } catch (_: IOException) { return null to AuthError("Failed to fetch", 0, true) }
        if (answer.status in BUSY) return null to AuthError("{}", answer.status, true)
        val data = try { Json.parseToJsonElement(answer.body) } catch (_: SerializationException) { null }
        if (answer.ok) return data to null
        val e = data as? JsonObject
        val message = e?.let { it.text("msg") ?: it.text("message") ?: it.text("error_description") ?: it.text("error") } ?: Js.stringify(data) ?: "{}"
        return null to AuthError(message, answer.status)
    }
}
