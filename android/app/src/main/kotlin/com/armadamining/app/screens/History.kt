package com.armadamining.app.screens

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.armadamining.app.AppState
import com.armadamining.app.ui.ButtonLook
import com.armadamining.app.ui.C
import com.armadamining.app.ui.ErrorBox
import com.armadamining.app.ui.Gap
import com.armadamining.app.ui.Note
import com.armadamining.app.ui.PageTitle
import com.armadamining.app.ui.PushButton
import com.armadamining.app.ui.Tag
import com.armadamining.app.ui.Txt
import com.armadamining.app.ui.VSpace
import com.armadamining.app.ui.card
import com.armadamining.core.HISTORY_PAGE_SIZE
import com.armadamining.core.historyText
import com.armadamining.core.id
import com.armadamining.core.rowOf
import com.armadamining.core.text
import kotlinx.coroutines.launch
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAccessor
import java.util.Locale
import com.armadamining.core.Row as Record

private val older = ButtonLook(Color.White, C.stone600, C.stone300, 0, 12)

/** A moment as the phone writes dates and times. `parts` are the Unicode letters of what to show, such as "jms". */
fun phoneTime(moment: TemporalAccessor, parts: String): String {
    val locale = Locale.getDefault()
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, parts), locale).withZone(ZoneId.systemDefault()).format(moment)
}

private fun phoneTime(iso: String): String = try { phoneTime(OffsetDateTime.parse(iso), "yMdjms") } catch (_: Exception) { iso }

/** Read-only, for every role. Demo Mode has no history. */
@Composable
fun ChangeHistory(app: AppState) {
    val t = app::t
    val siteId = app.site?.id ?: return
    var entries by remember { mutableStateOf(emptyList<Record>()) }
    var loading by remember { mutableStateOf(!app.demo) }
    var error by remember { mutableStateOf("") }
    var hasMore by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // `oldest` is the last entry already shown; null loads the newest page.
    fun load(oldest: Record?) = scope.launch {
        loading = true
        error = ""
        val result = app.supabase.rpc("site_change_history", rowOf(
            "p_site_id" to siteId, "p_before_time" to oldest?.get("created_at"), "p_before_id" to oldest?.get("id"), "p_limit" to HISTORY_PAGE_SIZE,
        ))
        loading = false
        val problem = result.error
        if (problem != null) {
            error = problem.message
            return@launch
        }
        entries = if (oldest != null) entries + result.rows else result.rows
        hasMore = result.rows.size == HISTORY_PAGE_SIZE
    }
    if (!app.demo) LaunchedEffect(siteId) { load(null) }
    val names = remember(app.data) { app.data.shafts.associate { it.id to (it.text("name") ?: "") } }

    Page {
        item {
            PageTitle(t("hist.title"), t("hist.subtitle"))
            VSpace(16)
        }
        if (app.demo) {
            item { Note(t("hist.demoNote"), size = 14, h = 16, v = 12) }
            return@Page
        }
        if (error.isNotEmpty()) item {
            ErrorBox("${t("hist.error")} $error", top = 0)
            VSpace(16)
        }
        if (error.isEmpty() && !loading && entries.isEmpty()) item {
            Txt(t("hist.empty"), Modifier.fillMaxWidth().card().padding(13.dp, 33.dp), color = C.stone400, align = TextAlign.Center)
        }
        items(entries.size) { i ->
            HistoryEntry(entries[i], names, t)
            VSpace(8)
        }
        if (loading) item { Txt(t("hist.loading"), Modifier.padding(vertical = 8.dp), 12, C.stone500) }
        if (hasMore && !loading) item {
            VSpace(8)
            PushButton(t("hist.showOlder"), older, Modifier.fillMaxWidth()) { load(entries.last()) }
        }
    }
}

@Composable
private fun HistoryEntry(entry: Record, shaftNames: Map<String, String>, t: (String) -> String) = Column(Modifier.fillMaxWidth().card().padding(17.dp, 13.dp)) {
    val text = historyText(entry, shaftNames, t)
    Row(verticalAlignment = Alignment.CenterVertically) {
        when (text.action) {
            "hist.added" -> Tag(t(text.action), C.emerald50, C.emerald700)
            "hist.deleted" -> Tag(t(text.action), C.red50, C.red700)
            else -> Tag(t(text.action), C.amber50, C.amber800)
        }
        Gap(12)
        Txt(phoneTime(entry.text("created_at") ?: ""), Modifier.weight(1f), 10, C.stone500, align = TextAlign.End)
    }
    Gap(4)
    Txt(text.title, weight = FontWeight.Medium)
    Gap(2)
    Txt("${t("hist.by")} ${text.who}", size = 12, color = C.stone500)
    if (text.lines.isNotEmpty()) {
        Gap(6)
        text.lines.forEach {
            Gap(2)
            Txt(it, size = 12, color = C.stone700)
        }
    } else if (entry.text("action") == "update") {
        Gap(8)
        Txt(t("hist.noFieldChanges"), size = 12, color = C.stone400)
    }
}
