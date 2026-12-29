package com.armadamining.core

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** The public translation service behind the Language page's automatic translation. Only the app's own English texts are sent. */
class MyMemory(private val http: OkHttpClient, private val address: String) {
    /** The translation, or the English text itself when there is none. */
    suspend fun translate(text: String, language: String): String {
        val url = address.toHttpUrl().newBuilder().addQueryParameter("q", text).addQueryParameter("langpair", "en|$language").build()
        val answer = try {
            Json.parseToJsonElement(http.newCall(Request.Builder().url(url).build()).answer().body) as? JsonObject
        } catch (_: IOException) { null } catch (_: SerializationException) { null }
        val translated = (answer?.get("responseData") as? JsonObject)?.text("translatedText")
        return if (translated.isNullOrEmpty() || translated.startsWith("PLEASE SELECT")) text else translated
    }
}
