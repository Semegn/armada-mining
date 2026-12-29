package com.armadamining.app.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.armadamining.app.AppState
import com.armadamining.app.currentPosition
import com.armadamining.app.openLink
import com.armadamining.app.ui.ButtonLook
import com.armadamining.app.ui.ButtonRow
import com.armadamining.app.ui.C
import com.armadamining.app.ui.Caps
import com.armadamining.app.ui.DateField
import com.armadamining.app.ui.DateInput
import com.armadamining.app.ui.ErrorBox
import com.armadamining.app.ui.FormTitle
import com.armadamining.app.ui.Gap
import com.armadamining.app.ui.Grid
import com.armadamining.app.ui.Labelled
import com.armadamining.app.ui.LocalWide
import com.armadamining.app.ui.Look
import com.armadamining.app.ui.Note
import com.armadamining.app.ui.NotesField
import com.armadamining.app.ui.NumberField
import com.armadamining.app.ui.PageTitle
import com.armadamining.app.ui.PageTitleRow
import com.armadamining.app.ui.PushButton
import com.armadamining.app.ui.SelectField
import com.armadamining.app.ui.Tag
import com.armadamining.app.ui.TextField
import com.armadamining.app.ui.Txt
import com.armadamining.app.ui.VSpace
import com.armadamining.app.ui.WIDER
import com.armadamining.app.ui.card
import com.armadamining.core.Js
import com.armadamining.core.Phase
import com.armadamining.core.ShaftStats
import com.armadamining.core.canAddPrimary
import com.armadamining.core.daysBetween
import com.armadamining.core.fmtNum
import com.armadamining.core.id
import com.armadamining.core.isBlank
import com.armadamining.core.isNullish
import com.armadamining.core.mapUrl
import com.armadamining.core.nowISO
import com.armadamining.core.number
import com.armadamining.core.openFirst
import com.armadamining.core.phaseHistory
import com.armadamining.core.pitProgress
import com.armadamining.core.plus
import com.armadamining.core.resultPhase
import com.armadamining.core.rowOf
import com.armadamining.core.shaftStats
import com.armadamining.core.shown
import com.armadamining.core.text
import com.armadamining.core.todayISO
import com.armadamining.core.truthy
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import com.armadamining.core.Row as Record

// Site Setup of a primary site: its pits and shafts, their phases, positions, samples and cross-sections.

private data class ShaftForm(
    val name: String = "", val kind: String = "shaft", val openedOn: String = todayISO(), val startProduction: String = "", val closedOn: String = "",
    val latitude: String = "", val longitude: String = "", val mapLink: String = "", val notes: String = "",
)

/** A quick change from a card: a phase switch or closing, from a chosen date. */
private data class Quick(val id: String, val kind: String, val date: String)

/** What is open below a card: its samples or its cross-section. */
private class Panel(val part: String) { val samples = SamplesState() }

private val switchNow = ButtonLook(C.amber700, Color.White, null, 12, 6, 10)
private val confirm = ButtonLook(C.amber700, Color.White, null, 16, 8, disabledBg = C.stone400)
private val cancelQuick = ButtonLook(Color.Transparent, C.stone600, C.stone300, 16, 8)

/** Like toFixed(6). */
private fun sixDecimals(degrees: Double) = BigDecimal(degrees).setScale(6, RoundingMode.HALF_UP).toPlainString()

private fun Context.allows(permission: String) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

@Composable
fun Shafts(app: AppState) {
    val t = app::t
    val data = app.data
    val shafts = data.shafts
    val profile = app.profile ?: return
    val state = remember { FormState { ShaftForm() } }
    var quick by remember { mutableStateOf<Quick?>(null) }
    val panels = remember { mutableStateMapOf<String, Panel>() }
    val canAdd = canAddPrimary(profile)
    val cutoff = data.inputs?.number("cutoff_g_per_sack") ?: Double.NaN
    val stats = remember(data) { shaftStats(shafts, data.sackCounts, data.results, cutoff).associateBy { it.shaft.id } }
    val sorted = remember(shafts) { shafts.sortedWith(openFirst) }
    val list = rememberLazyListState()
    LaunchedEffect(state.editing) { if (state.editing != null) list.animateScrollToItem(1) }

    // Fills latitude and longitude from the phone's GPS while standing at the pit.
    val context = LocalContext.current
    val here = rememberCoroutineScope()
    var locating by remember { mutableStateOf(false) }
    fun locate() = here.launch {
        val position = currentPosition(context)
        locating = false
        if (position == null) state.error = t("shafts.locationFailed")
        else state.form = state.form.copy(latitude = sixDecimals(position.latitude), longitude = sixDecimals(position.longitude))
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        if (answers.values.any { it }) locate() else {
            locating = false
            state.error = t("shafts.locationFailed")
        }
    }
    fun useMyLocation() {
        state.error = ""
        locating = true
        if (context.allows(Manifest.permission.ACCESS_FINE_LOCATION)) locate()
        else askPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    fun startEdit(s: Record) {
        quick = null
        state.edit(s, ShaftForm(
            s.text("name") ?: "", s.text("kind") ?: "", s.text("opened_on") ?: "", "", s.text("closed_on") ?: "",
            s.shown("latitude"), s.shown("longitude"), s.text("map_link") ?: "", s.text("notes") ?: "",
        ))
    }

    // production_from keeps the first switch to production, for anything that still reads it.
    fun withHistory(history: List<Phase>) = rowOf(
        "phase_history" to history.map { rowOf("phase" to it.phase, "from" to it.from) },
        "production_from" to history.find { it.phase == "production" }?.from?.ifEmpty { null },
    )

    fun save() = app.scope.launch {
        val form = state.form
        val editing = state.editing
        val name = form.name.trim()
        val lat = if (form.latitude.isEmpty()) null else Js.number(form.latitude)
        val lng = if (form.longitude.isEmpty()) null else Js.number(form.longitude)
        state.error = when {
            name.isEmpty() -> t("shafts.nameRequired")
            app.data.shafts.any { it.id != editing?.id && it.text("name")?.trim()?.lowercase() == name.lowercase() } -> t("shafts.nameTaken")
            // Every pit or shaft needs its GPS position, for maps and modelling later.
            lat == null || lng == null -> t("shafts.gpsRequired")
            !(lat >= -90 && lat <= 90) || !(lng >= -180 && lng <= 180) -> t("shafts.badCoords")
            else -> ""
        }
        if (state.error.isNotEmpty()) return@launch
        val fields = rowOf(
            "name" to name, "kind" to form.kind, "opened_on" to form.openedOn.ifEmpty { todayISO() }, "closed_on" to form.closedOn.ifEmpty { null },
            "latitude" to lat, "longitude" to lng, "map_link" to form.mapLink.trim().ifEmpty { null }, "notes" to form.notes.ifEmpty { null },
        )
        val done = if (editing != null) state.change(app, "shafts", editing, fields) else {
            val history = if (form.startProduction.isEmpty()) emptyList() else listOf(Phase("production", form.startProduction))
            state.add { app.db.insert("shafts", fields + withHistory(history) + rowOf("site_id" to app.site?.id, "logged_by" to profile.id)) }
        }
        if (done) {
            state.close()
            app.refresh()
        }
    }

    fun confirmQuick() = app.scope.launch {
        val q = quick ?: return@launch
        val s = app.data.shafts.find { it.id == q.id } ?: return@launch
        val changes = if (q.kind == "close") rowOf("closed_on" to q.date) else withHistory(phaseHistory(s) + Phase(q.kind, q.date))
        if (state.change(app, "shafts", s, changes)) {
            quick = null
            app.refresh()
        }
    }

    fun delete() = app.scope.launch {
        val e = state.editing ?: return@launch
        val now = app.data
        // A pit or shaft with entries, results or samples stays, so every record keeps its source.
        state.error = if (listOf(now.sackCounts, now.results, now.samples).any { rows -> rows.any { it.text("shaft_id") == e.id } }) t("shafts.hasData") else ""
        if (state.error.isNotEmpty()) return@launch
        val deleted = state.delete(app, "shafts", "${t("shafts.confirmDelete")}\n${e.text("name")}") { if (it.code == "23001" || it.code == "23503") t("shafts.hasData") else it.message }
        if (deleted) app.refresh()
    }

    Page(list) {
        item {
            val count = "${shafts.size} ${t("primary.pitsShafts")}"
            if (canAdd) PageTitleRow(t("shafts.title"), count) { PushButton(if (state.open) t("common.cancel") else t("shafts.new"), Look.new) { state.toggle() } }
            else PageTitle(t("shafts.title"), count)
            VSpace(16)
        }
        if (state.open) item {
            val form = state.form
            FormCard {
                state.editing?.let { FormTitle("${t("shafts.editing")} ${it.text("name")}") }
                Grid(if (LocalWide.current.sm) 2 else 1, 12, listOf(
                    { TextField(t("shafts.name"), form.name) { state.form = form.copy(name = it) } },
                    { SelectField(t("shafts.kind"), form.kind, listOf("pit" to t("shafts.pit"), "shaft" to t("shafts.shaft"))) { state.form = form.copy(kind = it) } },
                    { DateField(t("shafts.openedOn"), form.openedOn) { state.form = form.copy(openedOn = it) } },
                    {
                        if (state.editing != null) DateField(t("shafts.closedOn"), form.closedOn) { state.form = form.copy(closedOn = it) }
                        else DateField(t("shafts.startProduction"), form.startProduction) { state.form = form.copy(startProduction = it) }
                    },
                    { NumberField(t("shafts.latitude"), form.latitude) { state.form = form.copy(latitude = it) } },
                    { NumberField(t("shafts.longitude"), form.longitude) { state.form = form.copy(longitude = it) } },
                ))
                VSpace(12)
                PushButton(if (locating) t("shafts.locating") else t("shafts.useLocation"), Look.small, enabled = !locating) { useMyLocation() }
                VSpace(12)
                TextField(t("shafts.mapLink"), form.mapLink) { state.form = form.copy(mapLink = it) }
                VSpace(8)
                Txt(if (state.editing != null) t("shafts.editHint") else t("shafts.formHint"), size = 10, color = C.stone500)
                VSpace(12)
                NotesField(t("shafts.notes"), form.notes) { state.form = form.copy(notes = it) }
                ErrorBox(state.error)
                VSpace(12)
                FormButtons(app, state, t("shafts.saving"), t("shafts.save"), ::save, ::delete)
            }
            VSpace(16)
        }
        else if (state.error.isNotEmpty()) item {
            ErrorBox(state.error)
            VSpace(16)
        }
        if (shafts.isEmpty()) item {
            Txt(t("shafts.none"), Modifier.fillMaxWidth().card().padding(13.dp, 33.dp), color = C.stone400, align = TextAlign.Center)
        }
        items(sorted.size) { i ->
            val s = sorted[i]
            val panel = panels[s.id]
            ShaftCard(app, s, stats[s.id] ?: return@items, cutoff) {
                if (canAdd) quick?.takeIf { it.id == s.id }?.let { q ->
                    VSpace(8)
                    ButtonRow(gap = 8, align = Alignment.Bottom) {
                        val label = when (q.kind) { "close" -> t("shafts.closeDate"); "production" -> t("shafts.switchDate"); else -> t("shafts.backDate") }
                        Labelled(label) { DateInput(q.date, { quick = q.copy(date = it) }, label, Modifier.width(150.dp)) }
                        PushButton(t("shafts.confirm"), confirm, enabled = !state.saving && q.date.isNotEmpty()) { confirmQuick() }
                        PushButton(t("common.cancel"), cancelQuick) { quick = null }
                    }
                }
                VSpace(8)
                ButtonRow(gap = 8) {
                    if (canAdd && quick?.id != s.id && !s.truthy("closed_on")) {
                        val production = resultPhase(s, todayISO()) == "production"
                        PushButton(if (production) t("shafts.backToExploration") else t("shafts.switch"), if (stats[s.id]?.ready == true) switchNow else Look.small) {
                            state.error = ""
                            quick = Quick(s.id, if (production) "exploration" else "production", todayISO())
                        }
                        PushButton(t("shafts.close"), Look.small) {
                            state.error = ""
                            quick = Quick(s.id, "close", todayISO())
                        }
                    }
                    if (canAdd) PushButton(t("edit.edit"), Look.small) { startEdit(s) }
                    fun toggle(part: String) { if (panel?.part == part) panels.remove(s.id) else panels[s.id] = Panel(part) }
                    PushButton("${t("samples.title")} (${data.samples.count { it.text("shaft_id") == s.id }})", Look.small) { toggle("samples") }
                    PushButton(t("section.crossSection"), Look.small) { toggle("section") }
                }
                if (panel?.part == "samples") SamplesPanel(app, s, panel.samples)
                if (panel?.part == "section") {
                    CrossSection(t, s, data.sackCounts, data.results, data.samples)
                    DepthGradeChart(t, s, data.sackCounts, data.results, data.inputs)
                }
            }
            VSpace(8)
        }
    }
}

/** One pit or shaft: what is known about it, then its buttons and whatever they opened. */
@Composable
private fun ShaftCard(app: AppState, s: Record, st: ShaftStats, cutoff: Double, below: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().card().padding(17.dp, 13.dp)) {
    val t = app::t
    val context = LocalContext.current
    val today = todayISO()
    val progress = remember(app.data, s) { pitProgress(s.id, app.data.sackCounts) }
    val closed = s.truthy("closed_on")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ButtonRow(Modifier.weight(1f), 8) {
            Txt(s.text("name") ?: "", color = if (closed) C.stone500 else C.stone900, weight = FontWeight.SemiBold)
            if (s.text("kind") == "pit") Tag(t("shafts.pitShort"), C.amber50, C.amber800) else Tag(t("shafts.shaftShort"), C.stone100, C.stone600)
        }
        if (closed) Tag("${t("shafts.closed")} ${s.text("closed_on")}", C.stone100, C.stone500) else PhaseBadge(t, resultPhase(s, today))
    }
    if (s.isBlank("latitude")) {
        Gap(4)
        Caps(t("shafts.gpsMissing"), color = C.red700, tracking = WIDER)
    }
    mapUrl(s)?.let { link ->
        Gap(4)
        ButtonRow(gap = 0) {
            if (!s.isNullish("latitude")) Txt("${Js.string(s["latitude"])}, ${if (s.isNullish("longitude")) "" else Js.string(s["longitude"])} · ", size = 12, color = C.stone500)
            Txt("${t("shafts.openMap")} ↗", Modifier.clickable(role = Role.Button) { openLink(context, link) }, 12, C.amber700, underline = true)
        }
    }
    Gap(4)
    ButtonRow(gap = 8) {
        Txt("${t("shafts.depth")} ${if (progress.depth != null) "${fmtNum(progress.depth, 1)} m" else "—"}", size = 12, color = C.stone600)
        VeinBadge(t, progress.vein)
    }
    val lostSince = progress.lostSince
    if (progress.vein == "lost" && !lostSince.isNullOrEmpty()) {
        val days = daysBetween(lostSince, today)
        if (days >= 3) {
            Gap(8)
            Note("${t("shafts.veinLostFor")} ${Js.string(days)} ${t("tile.days")} (${t("shafts.since")} $lostSince).", bg = C.red50, border = C.red200, color = C.red700)
        }
    }
    Gap(4)
    Txt("${t("shafts.dug")} ${fmtNum(st.dug, 0)} · ${t("shafts.milled")} ${fmtNum(st.milled, 0)} · ${t("shafts.waiting")} ${fmtNum(st.waiting, 0)}", size = 12, color = C.stone600)
    val perSack = st.gPerSack
    val sackTonnes = (app.data.inputs?.number("sack_kg") ?: Double.NaN) / 1000
    Txt("${t("shafts.gold")} ${fmtNum(st.gold, 1)} g" + if (perSack != null) " · ${fmtNum(perSack, 2)} g/sack (${fmtNum(perSack / sackTonnes, 1)} g/t)" else "", size = 12, color = C.stone600)
    val history = phaseHistory(s)
    if (history.isNotEmpty()) {
        Gap(4)
        Txt(history.joinToString(" · ") { "${t("phase.${it.phase}")} ${t("shafts.from")} ${it.from}" }, size = 10, color = C.stone500)
    }
    if (s.truthy("notes")) {
        Gap(4)
        Txt(s.text("notes") ?: "", size = 12, color = C.stone500)
    }
    if (st.ready) {
        Gap(8)
        Note("${t("shafts.readyTitle")} ${t("shafts.readyAvg")} ${fmtNum(st.last3Gps, 2)} g/sack. ${t("shafts.readyCutoff")} ${fmtNum(cutoff, 2)}.")
    }
    below()
}
