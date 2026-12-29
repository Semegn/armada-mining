package com.armadamining.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.armadamining.app.ui.Dialogs
import com.armadamining.core.DEMO_EMAIL
import com.armadamining.core.DEMO_USER_ID
import com.armadamining.core.Database
import com.armadamining.core.DemoDatabase
import com.armadamining.core.EN_STRINGS
import com.armadamining.core.KeyValueStore
import com.armadamining.core.MyMemory
import com.armadamining.core.Row
import com.armadamining.core.Session
import com.armadamining.core.SiteBalance
import com.armadamining.core.Supabase
import com.armadamining.core.id
import com.armadamining.core.isPrimarySite
import com.armadamining.core.rowOf
import com.armadamining.core.siteBalance
import com.armadamining.core.text
import com.armadamining.core.truthy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Everything loaded for the open site. */
class SiteData(
    val site: Row? = null,
    val inputs: Row? = null,
    val logs: List<Row> = emptyList(),
    val transactions: List<Row> = emptyList(),
    /** Null until loaded. */
    val resets: List<Row>? = null,
    /** The balance_resets table isn't in the database yet (migration 009), or couldn't be read. */
    val resetsMissing: Boolean = false,
    val shafts: List<Row> = emptyList(),
    val sackCounts: List<Row> = emptyList(),
    val results: List<Row> = emptyList(),
    val excavatorLogs: List<Row> = emptyList(),
    val samples: List<Row> = emptyList(),
) {
    /** Every balance on screen counts on from the latest balance reset. The Statement still lists real entries only. */
    val balance: SiteBalance by lazy { siteBalance(site, inputs, logs, transactions, resets, shafts, results, excavatorLogs) }
}

enum class Screen { Loading, Login, StartupError, LoadingProfile, SitePicker, Site }

/** What the app shows and knows, and the steps between screens. It lives as long as the app does. */
class AppState(private val store: KeyValueStore, val supabase: Supabase, val translator: MyMemory) {
    private class Person(val id: String, val email: String?)

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val dialogs = Dialogs()
    val photos = PhotoLinks(supabase)
    private val demoDatabase = DemoDatabase(store)

    var demo by mutableStateOf(store[DEMO_ACTIVE] == "true")
        private set
    val db: Database get() = if (demo) demoDatabase else supabase

    /** Goes up when everything starts again from the beginning (Reset Data). */
    var generation by mutableIntStateOf(0)
        private set

    private var loading by mutableStateOf(true)
    private var person by mutableStateOf<Person?>(null)
    var startupError by mutableStateOf("")
        private set
    var profile by mutableStateOf<Row?>(null)
        private set
    var sites by mutableStateOf<List<Row>>(emptyList())
        private set
    var site by mutableStateOf<Row?>(null)
        private set
    var data by mutableStateOf(SiteData())
        private set
    private var chosenPage by mutableStateOf("dashboard")

    private var started = false
    private var profileJob: Job? = null
    private var dataJob: Job? = null

    val screen: Screen
        get() = when {
            loading -> Screen.Loading
            person == null -> Screen.Login
            startupError.isNotEmpty() -> Screen.StartupError
            profile == null -> Screen.LoadingProfile
            site == null -> Screen.SitePicker
            else -> Screen.Site
        }

    val isSuperAdmin get() = profile?.text("role") == "super_admin"

    // ---- Start, sign in, sign out ----------------------------------------------------------------

    /** Runs while the app is in front. The first time it starts everything; later it loads the figures again. */
    suspend fun inFront() {
        if (!started) {
            started = true
            supabase.auth.onChange = { if (!demo) changePerson(it?.let(::personOf)) }
            begin()
        } else if (!demo) {
            supabase.auth.returnToApp()
        }
        supabase.auth.keepFresh()
    }

    private fun personOf(session: Session) = Person(session.userId, session.email)

    private suspend fun begin() {
        if (demo) changePerson(Person(DEMO_USER_ID, DEMO_EMAIL))
        val session = supabase.auth.start()
        if (!demo && person == null && session != null) changePerson(personOf(session))
        loading = false
    }

    private fun useDemo(on: Boolean) {
        demo = on
        store[DEMO_ACTIVE] = if (on) "true" else "false"
    }

    /** Returns what went wrong, or null. */
    suspend fun signIn(email: String, password: String): String? {
        if (email == DEMO_EMAIL) {
            useDemo(true)
            changePerson(Person(DEMO_USER_ID, DEMO_EMAIL))
            return null
        }
        useDemo(false)
        return supabase.auth.signIn(email, password).error?.message
    }

    suspend fun signOut() {
        if (demo) {
            useDemo(false)
            changePerson(null)
        } else {
            supabase.auth.signOut()
        }
        profile = null
        sites = emptyList()
        closeSite()
    }

    private fun changePerson(next: Person?) {
        person = next
        profileJob?.cancel()
        if (next == null) {
            profile = null
            sites = emptyList()
            closeSite()
        } else {
            profileJob = scope.launch { loadProfileAndSites(next) }
        }
    }

    private suspend fun loadProfileAndSites(who: Person) {
        startupError = ""
        val (found, list) = coroutineScope {
            val a = async { db.selectOne("users", "id" to who.id) }
            val b = async { db.select("sites", order = "name") }
            a.await() to b.await()
        }
        found.error?.let { startupError = it.message; return }
        val person = found.row
            ?: if (who.email == DEMO_EMAIL) rowOf("id" to who.id, "name" to "Demo Mode", "role" to "site_manager") else null
        if (person == null) {
            startupError = "No profile found for this account. Contact super admin."
            return
        }
        list.error?.let { startupError = it.message; return }
        profile = person
        sites = list.rows
        if (sites.size == 1) openSite(sites[0], remember = false)
        else store[SITE_ID]?.let { id -> sites.find { it.id == id } }?.let { openSite(it, remember = false) }
    }

    // ---- Sites and their figures ---------------------------------------------------------------------

    suspend fun refreshSites() { sites = db.select("sites", order = "name").rows }

    fun openSite(next: Row, remember: Boolean = true) {
        // Going back into the same site shows its last figures until the new ones have arrived.
        if (next.id != data.site?.id) data = SiteData()
        site = next
        if (remember) store[SITE_ID] = next.id
        refresh()
    }

    private fun closeSite() {
        site = null
        data = SiteData()
        dataJob?.cancel()
    }

    fun switchSite() {
        site = null
        dataJob?.cancel()
        store.remove(SITE_ID)
    }

    /** Loads the open site's records again: when it is opened, after each save, and when the app comes back to the front. */
    fun refresh() {
        val site = site ?: return
        dataJob?.cancel()
        dataJob = scope.launch {
            val database = db
            val of = "site_id" to site.id
            val primary = isPrimarySite(site)
            data = coroutineScope {
                fun newest(table: String, wanted: Boolean = true) = async { if (wanted) database.select(table, of, "date", ascending = false) else null }
                val inputs = async { database.selectOne("inputs", of) }
                val logs = newest("daily_logs")
                val transactions = newest("transactions")
                val resets = newest("balance_resets")
                val shafts = async { if (primary) database.select("shafts", of, "name") else null }
                val sacks = newest("sack_counts", primary)
                val results = newest("milling_results", primary)
                val excavator = newest("excavator_logs", primary)
                val samples = newest("shaft_samples", primary)
                SiteData(
                    site, inputs.await().row, logs.await()!!.rows, transactions.await()!!.rows,
                    if (resets.await()!!.error == null) resets.await()!!.rows else null, resets.await()!!.error != null,
                    shafts.await()?.rows ?: emptyList(), sacks.await()?.rows ?: emptyList(), results.await()?.rows ?: emptyList(),
                    excavator.await()?.rows ?: emptyList(), samples.await()?.rows ?: emptyList(),
                )
            }
        }
    }

    /** The open tab. Tabs the site doesn't have (after switching sites, or the excavator off) give the Dashboard. */
    var page: String
        get() {
            val inputs = data.inputs
            val own = if (isPrimarySite(site)) listOf("shafts", "sacks", "results") + (if (inputs != null && !inputs.truthy("excavator_on")) emptyList() else listOf("excavator"))
            else listOf("daily", "weekly")
            return if (chosenPage in SHARED_PAGES || chosenPage in own) chosenPage else "dashboard"
        }
        set(value) { chosenPage = value }

    // ---- Language ----------------------------------------------------------------------------------------

    var language by mutableStateOf("en")
        private set
    var languageLoading by mutableStateOf(false)
        private set
    private var strings by mutableStateOf(EN_STRINGS)
    private var languageJob: Job? = null

    /** The text for a key in the chosen language, or in English where there is no translation. */
    fun t(key: String): String = strings[key]?.ifEmpty { null } ?: EN_STRINGS[key] ?: key

    fun chooseLanguage(code: String) {
        if (code == language) return
        language = code
        languageJob?.cancel()
        if (code == "en") {
            strings = EN_STRINGS
            languageLoading = false
            return
        }
        languageLoading = true
        languageJob = scope.launch {
            val rows = db.select("translations", "locale" to code, columns = "key,value").rows
            strings = if (rows.isEmpty()) EN_STRINGS else EN_STRINGS + rows.associate { (it.text("key") ?: "") to (it.text("value") ?: "") }
            languageLoading = false
        }
    }

    /** Shows newly saved translations when their language is the one in use. */
    suspend fun reloadLanguage(code: String) {
        if (language != code) return
        chooseLanguage("en")
        delay(50)
        chooseLanguage(code)
    }

    // ---- Demo Mode ---------------------------------------------------------------------------------------------

    /** Puts the demo's first records back and starts again from the beginning. */
    fun resetDemoData() {
        DemoDatabase.reset(store)
        generation++
        loading = true
        changePerson(null)
        chosenPage = "dashboard"
        chooseLanguage("en")
        scope.launch { begin() }
    }

    private companion object {
        const val DEMO_ACTIVE = "armada_demo_active"
        const val SITE_ID = "armada_site_id"
        val SHARED_PAGES = listOf("dashboard", "transactions", "history", "inputs", "language")
    }
}
