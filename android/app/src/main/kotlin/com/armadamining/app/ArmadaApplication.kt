package com.armadamining.app

import android.app.Application
import android.content.SharedPreferences
import android.icu.text.Collator
import androidx.core.content.edit
import com.armadamining.core.Js
import com.armadamining.core.KeyValueStore
import com.armadamining.core.MyMemory
import com.armadamining.core.ReadCache
import com.armadamining.core.Supabase
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** The website's public key. It only allows what the database's row-level security allows the signed-in person. */
private const val SUPABASE_ANON_KEY =
    "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImZ3ZWlieHluY3ZqbXV4eGJxaGFuIiwicm9sZSI6ImFub24iLCJpYXQiOjE3Nzk1OTM5NjAsImV4cCI6MjA5NTE2OTk2MH0.JQxS7MtsZaa_Gb59ZX3Jf4q9DwDTyWfS5TC7qJryA_A"

private class PhoneStore(private val prefs: SharedPreferences) : KeyValueStore {
    override fun get(key: String): String? = prefs.getString(key, null)
    override fun set(key: String, value: String) = prefs.edit { putString(key, value) }
    override fun remove(key: String) = prefs.edit { remove(key) }
}

class ArmadaApplication : Application() {
    lateinit var state: AppState
        private set

    override fun onCreate() {
        super.onCreate()
        val collator = Collator.getInstance().freeze()
        Js.localeCompare = Comparator { a, b -> collator.compare(a, b) }

        val store = PhoneStore(getSharedPreferences("armada", MODE_PRIVATE))
        val http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS)
            .build()
        val supabase = Supabase(
            BuildConfig.SUPABASE_URL, SUPABASE_ANON_KEY, store, ReadCache(File(cacheDir, "answers")), http,
            "armada-android/${BuildConfig.VERSION_NAME}",
        )
        state = AppState(store, supabase, MyMemory(http, BuildConfig.TRANSLATE_URL))
    }
}
