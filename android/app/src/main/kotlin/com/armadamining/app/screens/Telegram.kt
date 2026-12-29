package com.armadamining.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.armadamining.app.AppState
import com.armadamining.app.openLink
import com.armadamining.app.ui.ButtonLook
import com.armadamining.app.ui.ButtonRow
import com.armadamining.app.ui.C
import com.armadamining.app.ui.Note
import com.armadamining.app.ui.PushButton
import com.armadamining.app.ui.Txt
import com.armadamining.app.ui.WIDEST
import com.armadamining.app.ui.caps
import com.armadamining.app.ui.card
import com.armadamining.core.Js
import com.armadamining.core.TELEGRAM_BOT_VERSION
import com.armadamining.core.id
import com.armadamining.core.isPrimarySite
import com.armadamining.core.nowISO
import com.armadamining.core.num0
import com.armadamining.core.rowOf
import com.armadamining.core.text
import com.armadamining.core.truthy
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import com.armadamining.core.Row as Record

private const val BOT_FILE = "https://github.com/Semegn/armada-mining/blob/main/supabase/functions/telegram-reports/index.ts"

/** What the bot, or the database, answered when something didn't work. */
private class Refused(override val message: String) : Exception(message)

private class Notice(val ok: Boolean, val text: String)

private fun look(bg: Color, fg: Color, border: Color) = ButtonLook(bg, fg, border, 16, 8, disabledAlpha = 0.5f)
private val find = look(C.stone900, Color.White, C.stone900)
private val test = look(C.amber700, Color.White, C.amber700)
private val plain = look(Color.Transparent, C.stone700, C.stone300)
private val remove = look(Color.Transparent, C.red700, C.red300)

/** Connects the site to the Telegram channel its reports are posted in. The bot itself runs in Supabase. */
@Composable
fun TelegramSettings(app: AppState) = Column(Modifier.fillMaxWidth().card().padding(1.dp)) {
    val t = app::t
    CardHead(t("tg.title"))
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Txt(t(if (isPrimarySite(app.site)) "tg.subtitlePrimary" else "tg.subtitle"), color = C.stone600)
        // Demo Mode never reaches the bot, so demo data can't end up in Telegram.
        if (app.demo) Note(t("tg.demoNote"), size = 14) else Channel(app)
    }
}

@Composable
private fun Channel(app: AppState) {
    val t = app::t
    val context = LocalContext.current
    val siteId = app.site?.id ?: return
    var setting by remember { mutableStateOf<Record?>(null) }
    var channels by remember { mutableStateOf<List<Record>?>(null) }
    var busy by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<Notice?>(null) }
    var botOutdated by remember { mutableStateOf(false) }

    suspend fun callBot(vararg request: Pair<String, Any?>): Record? {
        val answer = app.supabase.invoke("telegram-reports", rowOf(*request))
        if (answer.failed) throw Refused((answer.body as? JsonObject)?.text("error")?.ifEmpty { null } ?: answer.message)
        return answer.data as? JsonObject
    }

    LaunchedEffect(siteId) { setting = app.db.selectOne("site_telegram", "site_id" to siteId).row }
    // Warn when the bot in Supabase is missing or older than this app expects.
    LaunchedEffect(Unit) { botOutdated = try { callBot("action" to "version")?.text("version") != TELEGRAM_BOT_VERSION } catch (_: Refused) { true } }

    /** Runs one button's work, after its question if it has one. */
    fun run(name: String, question: String? = null, action: suspend () -> Unit) = app.scope.launch {
        notice = null
        if (question != null && !app.dialogs.confirm(question)) return@launch
        busy = name
        try { action() } catch (e: Refused) { notice = Notice(false, e.message) }
        busy = ""
    }

    fun findChannels() = run("find") {
        channels = (callBot("action" to "list_channels")?.get("channels") as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    }

    fun connect(channel: Record) = run("save") {
        val saved = app.db.upsertAndReturn("site_telegram", rowOf(
            "site_id" to siteId, "chat_id" to channel["id"], "chat_title" to channel["title"], "enabled" to true,
            "updated_at" to nowISO(), "updated_by" to app.profile?.id,
        ), "site_id")
        saved.error?.let { throw Refused(it.message) }
        setting = saved.row
        channels = null
        notice = Notice(true, t("tg.saved"))
    }

    fun sendTest() = run("test") {
        callBot("action" to "send_test", "site_id" to siteId)
        notice = Notice(true, t("tg.testSent"))
    }

    // The bot posts past reports in batches; each call says how many are left.
    fun sendPast() = run("past", t("tg.confirmPast")) {
        var total = 0.0
        while (true) {
            val answer = callBot("action" to "backfill", "site_id" to siteId) ?: rowOf()
            val posted = answer.num0("posted")
            total += posted
            if (answer.truthy("done")) break
            if (posted == 0.0) throw Refused(t("tg.pastStuck"))
            notice = Notice(true, "${t("tg.pastProgress")} ${Js.string(total)} / ${Js.string(total + answer.num0("remaining"))}")
        }
        notice = Notice(true, "${t("tg.pastDone")} (${Js.string(total)})")
    }

    fun disconnect() = run("remove", t("tg.confirmDisconnect")) {
        app.db.deleteWhere("site_telegram", "site_id" to siteId).error?.let { throw Refused(it.message) }
        setting = null
        notice = Notice(true, t("tg.removed"))
    }

    val ready = busy.isEmpty()
    val connected = setting
    if (botOutdated) Txt(buildAnnotatedString {
        append("${t("tg.outdated")} ")
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline)) { append(t("tg.openBotFile")) }
    }, Modifier.fillMaxWidth().background(C.amber50).border(1.dp, C.amber200).clickable(role = Role.Button) { openLink(context, BOT_FILE) }.padding(13.dp, 9.dp), 12, C.amber800)
    if (connected == null) Txt(t("tg.notConnected")) else Txt(buildAnnotatedString {
        append("${t("tg.connected")} ")
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(connected.text("chat_title")?.ifEmpty { null } ?: Js.string(connected["chat_id"])) }
    })
    ButtonRow(gap = 8) {
        PushButton(if (busy == "find") t("tg.finding") else t("tg.find"), find, enabled = ready) { findChannels() }
        if (connected != null) {
            PushButton(if (busy == "test") t("tg.sending") else t("tg.sendTest"), test, enabled = ready) { sendTest() }
            PushButton(if (busy == "past") t("tg.posting") else t("tg.sendPast"), plain, enabled = ready) { sendPast() }
            PushButton(t("tg.disconnect"), remove, enabled = ready) { disconnect() }
        }
    }
    channels?.let { found ->
        if (found.isEmpty()) Txt(t("tg.noneFound"), size = 12, color = C.stone500)
        else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            found.forEach { c ->
                Row(Modifier.fillMaxWidth().border(1.dp, C.stone200).padding(13.dp, 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Txt(buildAnnotatedString {
                        append("${c.text("title") ?: ""} ")
                        withStyle(SpanStyle(C.stone400, 10.sp, letterSpacing = (10 * WIDEST).sp)) { append(caps(c.text("type") ?: "")) }
                    }, Modifier.weight(1f))
                    PushButton(t("tg.connect"), plain, enabled = ready) { connect(c) }
                }
            }
        }
    }
    notice?.let { if (it.ok) Note(it.text, bg = C.emerald50, border = C.emerald200, color = C.emerald700) else Note(it.text, bg = C.red50, border = C.red200, color = C.red700) }
    Txt(t("tg.help"), size = 12, color = C.stone500)
}
