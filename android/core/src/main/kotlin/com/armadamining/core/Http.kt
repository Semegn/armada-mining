package com.armadamining.core

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Headers
import okhttp3.RequestBody
import okhttp3.Response
import okio.BufferedSink
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class HttpAnswer(val status: Int, val message: String, val headers: Headers, val body: String) {
    val ok get() = status in 200..299
}

/** Sends a request and reads the whole answer away from the main thread. */
internal suspend fun Call.answer(): HttpAnswer = suspendCancellableCoroutine { waiting ->
    waiting.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = waiting.resumeWithException(e)
        override fun onResponse(call: Call, response: Response) {
            val answer = try {
                response.use { HttpAnswer(it.code, it.message, it.headers, it.body.string()) }
            } catch (e: IOException) {
                waiting.resumeWithException(e)
                return
            }
            waiting.resume(answer)
        }
    })
}

/**
 * Something to save. It is sent once at most: if the connection breaks halfway the person sees that
 * saving failed. OkHttp would otherwise quietly send it again, and one entry could be recorded several times.
 */
internal class SentOnce(private val content: RequestBody) : RequestBody() {
    override fun contentType() = content.contentType()
    override fun contentLength() = content.contentLength()
    override fun writeTo(sink: BufferedSink) = content.writeTo(sink)
    override fun isOneShot() = true
}

/**
 * The last answers from the database, so figures loaded within the hour can still be read without
 * signal: at most 100 answers, none older than an hour, as the installed website keeps them.
 */
class ReadCache(private val dir: File, private val maxEntries: Int = 100, private val maxAgeMs: Long = 3_600_000) {
    private fun file(key: String) =
        File(dir, MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) })

    @Synchronized
    fun get(key: String): String? = file(key).takeIf { it.isFile && Clock.now() - it.lastModified() <= maxAgeMs }?.let {
        try { it.readText() } catch (_: IOException) { null }
    }

    @Synchronized
    fun put(key: String, body: String) {
        try {
            dir.mkdirs()
            // Written beside and moved into place, so a half-written answer is never read.
            val part = File(dir, "part").apply { writeText(body) }
            val target = file(key)
            if (!part.renameTo(target)) { target.delete(); part.renameTo(target) }
            target.setLastModified(Clock.now())
            val files = dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }
            files.filterIndexed { i, f -> i >= maxEntries || Clock.now() - f.lastModified() > maxAgeMs }.forEach { it.delete() }
        } catch (_: IOException) {
            // No space: the app then simply has nothing to show without signal.
        }
    }
}
