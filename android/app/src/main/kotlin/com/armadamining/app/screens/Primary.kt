package com.armadamining.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.armadamining.app.AppState
import com.armadamining.app.ui.ButtonRow
import com.armadamining.app.ui.C
import com.armadamining.app.ui.Caps
import com.armadamining.app.ui.Cell
import com.armadamining.app.ui.Cells
import com.armadamining.app.ui.Col
import com.armadamining.app.ui.DateField
import com.armadamining.app.ui.ErrorBox
import com.armadamining.app.ui.FormTitle
import com.armadamining.app.ui.Gap
import com.armadamining.app.ui.Grid
import com.armadamining.app.ui.LocalWide
import com.armadamining.app.ui.NotesField
import com.armadamining.app.ui.NumberField
import com.armadamining.app.ui.PageTitle
import com.armadamining.app.ui.SelectField
import com.armadamining.app.ui.StatusBanner
import com.armadamining.app.ui.Tag
import com.armadamining.app.ui.TileData
import com.armadamining.app.ui.Tiles
import com.armadamining.app.ui.Txt
import com.armadamining.app.ui.VSpace
import com.armadamining.app.ui.card
import com.armadamining.app.ui.rememberTable
import com.armadamining.app.ui.table
import com.armadamining.app.ui.topLine
import com.armadamining.core.EXCAVATOR_FIELDS
import com.armadamining.core.Js
import com.armadamining.core.VEIN_STATES
import com.armadamining.core.byName
import com.armadamining.core.canAddPrimary
import com.armadamining.core.canEditPrimary
import com.armadamining.core.date
import com.armadamining.core.daysBetween
import com.armadamining.core.fmtBarrels
import com.armadamining.core.fmtETB
import com.armadamining.core.fmtNum
import com.armadamining.core.id
import com.armadamining.core.isNullish
import com.armadamining.core.num0
import com.armadamining.core.number
import com.armadamining.core.openFirst
import com.armadamining.core.pitProgress
import com.armadamining.core.plus
import com.armadamining.core.primarySnap
import com.armadamining.core.resultPhase
import com.armadamining.core.rowOf
import com.armadamining.core.shaftStats
import com.armadamining.core.shown
import com.armadamining.core.sumOf
import com.armadamining.core.text
import com.armadamining.core.todayISO
import com.armadamining.core.truthy
import kotlinx.coroutines.launch
import kotlin.math.max
import com.armadamining.core.Row as Record

// The Dashboard, Daily Entry, Results and Excavator tabs of a primary site (pits, shafts, sacks and a mill).

@Composable
fun PhaseBadge(t: (String) -> String, phase: String) =
    if (phase == "production") Tag(t("phase.production"), C.emerald50, C.emerald700) else Tag(t("phase.$phase"), C.sky50, C.sky700)

private fun veinColors(vein: String): Pair<Color, Color> = when (vein) {
    "found" -> C.amber100 to C.amber900
    "lost" -> C.red50 to C.red700
    else -> C.stone100 to C.stone600
}

@Composable
fun VeinBadge(t: (String) -> String, vein: String?) {
    if (!vein.isNullOrEmpty()) veinColors(vein).let { (bg, fg) -> Tag(t("vein.$vein"), bg, fg) }
}

private fun Cells.phase(t: (String) -> String, phase: String): Cell =
    if (phase == "production") tag(t("phase.production"), C.emerald50, C.emerald700) else tag(t("phase.$phase"), C.sky50, C.sky700)

private fun Cells.vein(t: (String) -> String, vein: String?): Cell =
    if (vein.isNullOrEmpty()) nothing() else veinColors(vein).let { (bg, fg) -> tag(t("vein.$vein"), bg, fg) }

private fun Record.name(): String = text("name") ?: ""
private fun Record.orDash(key: String): String = text(key)?.ifEmpty { null } ?: "—"

@Composable
fun PrimaryDashboard(app: AppState) {
    val t = app::t
    val data = app.data
    val inputs = data.inputs
    var view by remember { mutableStateOf("money") }
    val calc = remember(data) { primarySnap(inputs, data.shafts, data.sackCounts, data.results, data.excavatorLogs, data.balance.transactions) }
    if (inputs == null || calc == null) {
        Page { item { Txt("Loading inputs…", color = C.stone500) } }
        return
    }
    val snap = calc.snap
    val today = todayISO()
    val open = remember(data) { data.shafts.filter { !it.truthy("closed_on") }.sortedWith(openFirst) }
    val progress = remember(data) { open.map { pitProgress(it.id, data.sackCounts) } }
    val pits = rememberTable(
        listOf(Col(t("sacks.colShaft")), Col(t("sacks.colDepth"), true), Col(t("sacks.colVein")), Col(t("results.colGps"), true)),
        open.zip(progress), "", app.language, padding = 8,
    ) { (s, p) ->
        val grams = calc.perShaft.find { it.shaft.id == s.id }?.gPerSack
        val phase = resultPhase(s, today)
        val nameWidth = widths.of(s.name(), 12)
        val badge = phase(t, phase)
        val good = grams != null && grams >= inputs.number("cutoff_g_per_sack")
        listOf(
            Cell(max(nameWidth, badge.min), max(nameWidth, badge.max)) {
                Column {
                    Txt(s.name(), size = 12, weight = FontWeight.Medium, softWrap = false)
                    Gap(4)
                    badge.content()
                }
            },
            text(if (p.depth != null) "${fmtNum(p.depth, 1)} m" else "—", wrap = false, right = true),
            vein(t, p.vein),
            text(if (grams != null) fmtNum(grams, 2) else "—", if (good) C.emerald700 else C.stone900, if (good) FontWeight.SemiBold else FontWeight.Normal, right = true),
        )
    }
    val sideways = rememberScrollState()

    Page { width ->
        item {
            StatusBanner(
                calc.status,
                "${t("status.siteStatus")}: ${t("status.${calc.status}")}" + if (calc.reasons.isNotEmpty()) " (${calc.reasons.joinToString(", ")})" else "",
                "${t("primary.lastEntry")}: ${calc.lastEntryDate.ifEmpty { t("primary.noEntriesYet") }} · ${data.shafts.size} ${t("primary.pitsShafts")}",
            )
            VSpace(16)
            Row(Modifier.fillMaxWidth().border(1.dp, C.stone300).padding(1.dp)) {
                listOf("money", "geology").forEach { v ->
                    Box(Modifier.weight(1f).background(if (view == v) C.stone900 else Color.White).selectable(view == v, role = Role.Tab) { view = v }.padding(vertical = 8.dp), Alignment.Center) {
                        Caps(t("dash.$v"), size = 12, color = if (view == v) Color.White else C.stone600)
                    }
                }
            }
            VSpace(16)
        }
        if (view == "money") item {
            val landowner = Js.round(inputs.number("landowner_share") * 100)
            Tiles(2, listOfNotNull(
                TileData(t("tile.cashOnHand"), fmtETB(snap.cashOnHand), "ETB", alert = snap.cashOnHand < inputs.number("target_cash_reserve")),
                TileData(t("tile.goldOnHand"), fmtNum(snap.goldOnHand, 1), t("tile.grams"), "${fmtNum(snap.goldSold, 1)}g ${t("tile.goldSold")}"),
                TileData(t("tile.operatingCosts"), fmtETB(snap.totalCosts), "ETB", "${fmtETB(snap.costPerGram)} ETB/g", snap.costPerGram > inputs.number("gold_price")),
                TileData(t("tile.netProfit"), fmtETB(snap.profit), "ETB",
                    if (snap.profitSharePaid > 0) "${t("tile.profitShare")} ${fmtETB(snap.profitSharePaid)}" else "${t("tile.revenue")} ${fmtETB(snap.goldSaleRevenue)}", snap.profit < 0),
                if (!calc.excavatorOn) null else TileData(t("tile.fuelRemaining"), fmtBarrels(snap.fuelRemainingBarrels), t("tile.barrels"),
                    calc.fuelRunwayDays?.let { "${fmtNum(it, 1)} ${t("tile.days")}" } ?: "—", snap.fuelRemainingBarrels < 2),
                if (!calc.excavatorOn) null else TileData(t("tile.machineHours"), fmtNum(snap.machineHrsRemaining, 0), t("tile.hours"),
                    calc.machineRunwayDays?.let { "${fmtNum(it, 1)} ${t("tile.days")}" } ?: "—", snap.machineHrsRemaining < 100),
            ))
            VSpace(16)
            Txt(
                "${fmtNum(snap.grossGold, 1)} g ${t("dash.produced")} · ${t("tile.landowner")} ${Js.string(landowner)}%: ${fmtNum(calc.landownerGold, 1)} g · " +
                    "${t("tile.investors")} ${Js.string(100 - landowner)}%: ${fmtNum(snap.netSaleableGold, 1)} g",
                Modifier.fillMaxWidth().card().padding(17.dp, 13.dp), 12, C.stone700,
            )
        } else {
            item {
                Tiles(3, listOf(
                    TileData(t("tile.goldProduced"), fmtNum(snap.grossGold, 1), "g", "${t("dash.explShort")} ${fmtNum(calc.explorationGold, 1)} · ${t("dash.prodShort")} ${fmtNum(calc.productionGold, 1)}"),
                    TileData(t("tile.avgGrade"), fmtNum(calc.gPerSack, 2), "g/sack", "${fmtNum(calc.gPerTonne, 1)} g/t"),
                    TileData(t("tile.sacksWaiting"), fmtNum(calc.sacksWaiting, 0), t("tile.sacks"), alert = calc.sacksWaiting < 0),
                ))
                VSpace(16)
            }
            table(pits, width, sideways) { i ->
                val p = progress[i]
                if (p.vein == "lost" && !p.lostSince.isNullOrEmpty() && daysBetween(p.lostSince!!, today) >= 3) Color(0xFFFEF7F7) else Color.White
            }
            item {
                VSpace(16)
                PitComparisonChart(t, data.shafts, data.sackCounts, data.results, inputs)
            }
        }
    }
}

// ---- Daily Entry: one pit or shaft at a time — sacks dug, depth reached and the vein ---------------------------

private data class SackForm(val date: String = "", val shaftId: String = "", val sacks: String = "", val depth: String = "", val vein: String = "", val notes: String = "")

@Composable
fun SackCounts(app: AppState) {
    val t = app::t
    val shafts = app.data.shafts
    val sackCounts = app.data.sackCounts
    val profile = app.profile ?: return
    var date by remember { mutableStateOf(todayISO()) }
    // The pit whose entry is open, or null while an older entry is being edited or nothing is open.
    var openId by remember { mutableStateOf<String?>(null) }
    val state = remember { FormState { SackForm() } }
    val canAdd = canAddPrimary(profile)
    val sorted = remember(shafts) { shafts.sortedWith(byName) }
    val names = remember(shafts) { shafts.associate { it.id to it.name() } }
    fun nameOf(id: String?) = names[id]?.ifEmpty { null } ?: "—"
    // A closed pit or shaft takes no entries after the day it closed.
    val openPits = sorted.filter { !it.truthy("closed_on") || date <= (it.text("closed_on") ?: "") }
    val list = rememberLazyListState()
    LaunchedEffect(state.editing) { if (state.editing != null) list.animateScrollToItem(1) }

    fun close() { openId = null; state.close() }
    fun startEntry(s: Record) {
        state.close()
        openId = s.id
        state.form = SackForm(vein = pitProgress(s.id, sackCounts).vein ?: "")
    }
    fun startEdit(c: Record) {
        openId = null
        state.edit(c, SackForm(c.date ?: "", c.text("shaft_id") ?: "", c.shown("sacks"), c.shown("depth_m"), c.text("vein") ?: "", c.text("notes") ?: ""))
    }

    fun check(form: SackForm): String? {
        val sacks = Js.number(form.sacks)
        if (form.sacks.isEmpty() || sacks != Math.floor(sacks) || sacks < 0) return t("sacks.whole")
        if (form.depth.isNotEmpty() && !(Js.number(form.depth) >= 0)) return t("samples.badDepth")
        return null
    }

    fun save() = app.scope.launch {
        val form = state.form
        val editing = state.editing
        val pit = openId
        state.error = check(form) ?: ""
        if (state.error.isNotEmpty()) return@launch
        val values = rowOf(
            "sacks" to Js.number(form.sacks), "depth_m" to if (form.depth.isEmpty()) null else Js.number(form.depth),
            "vein" to form.vein.ifEmpty { null }, "notes" to form.notes.ifEmpty { null },
        )
        val done = if (editing != null) state.change(app, "sack_counts", editing, values + rowOf("date" to form.date, "shaft_id" to form.shaftId)) else {
            val day = date
            // A second entry for the same pit and day (another shift) is allowed, but asked about first.
            if (app.data.sackCounts.any { it.text("shaft_id") == pit && it.date == day } &&
                !app.dialogs.confirm("${t("sacks.confirmSecond")} ${nameOf(pit)}\n${t("sacks.addAnyway")}")) return@launch
            state.add { app.db.insert("sack_counts", values + rowOf("site_id" to app.site?.id, "logged_by" to profile.id, "shaft_id" to pit, "date" to day)) }
        }
        if (done) {
            close()
            app.refresh()
        }
    }

    fun delete() = app.scope.launch {
        val e = state.editing ?: return@launch
        if (state.delete(app, "sack_counts", "${t("sacks.confirmDelete")}\n${e.date} · ${nameOf(e.text("shaft_id"))} · ${Js.string(e["sacks"])}")) app.refresh()
    }

    val rows = rememberTable(
        listOf(Col(t("sacks.colDate")), Col(t("sacks.colShaft")), Col(t("sacks.colSacks"), true), Col(t("sacks.colDepth"), true), Col(t("sacks.colVein")), Col(t("sacks.colNotes"))),
        sackCounts, t("sacks.none"), names, profile, app.language,
    ) { c ->
        listOf(
            date(c.date ?: "", if (canEditPrimary(profile, c)) t("edit.edit") else null) { startEdit(c) },
            text(nameOf(c.text("shaft_id")), wrap = false),
            text(fmtNum(c["sacks"], 0), weight = FontWeight.Medium, right = true),
            text(if (!c.isNullish("depth_m")) fmtNum(c["depth_m"], 1) else "—", right = true),
            vein(t, c.text("vein")),
            text(c.orDash("notes"), C.stone500),
        )
    }
    val sideways = rememberScrollState()

    val fields = @Composable {
        val form = state.form
        Grid(2, 12, listOf(
            { NumberField(t("sacks.sacks"), form.sacks) { state.form = form.copy(sacks = it) } },
            { NumberField(t("sacks.depth"), form.depth) { state.form = form.copy(depth = it) } },
        ))
        VSpace(12)
        Caps(t("sacks.vein"))
        VSpace(4)
        ButtonRow(gap = 8) {
            VEIN_STATES.forEach { v ->
                val chosen = form.vein == v
                val (bg, fg) = if (chosen) veinColors(v) else Color.Transparent to C.stone600
                Box(
                    Modifier.background(bg).border(1.dp, if (chosen) C.stone500 else C.stone300)
                        .selectable(chosen, role = Role.Button) { state.form = form.copy(vein = if (chosen) "" else v) }.padding(13.dp, 9.dp),
                ) { Caps(t("vein.$v"), size = 12, color = fg) }
            }
        }
        VSpace(12)
        NotesField(t("sacks.notes"), form.notes) { state.form = form.copy(notes = it) }
        ErrorBox(state.error)
        VSpace(12)
    }

    Page(list) { width ->
        item {
            PageTitle(t("sacks.title"), t("sacks.subtitle"))
            VSpace(16)
        }
        if (canAdd && state.editing == null) item {
            if (shafts.isEmpty()) Txt(t("sacks.noShafts"), Modifier.fillMaxWidth().card().padding(17.dp, 13.dp), color = C.stone500)
            else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Grid(if (LocalWide.current.sm) 2 else 1, 12, listOf({ DateField(t("sacks.date"), date) { date = it; close() } }))
                if (openPits.isEmpty()) Txt(t("sacks.noneOpen"), size = 12, color = C.stone500)
                openPits.forEach { s ->
                    val open = openId == s.id
                    Column(Modifier.fillMaxWidth().background(Color.White).border(1.dp, if (open) C.amber700 else C.stone200).padding(1.dp)) {
                        EntryHead(t, s, date, sackCounts) { if (open) close() else startEntry(s) }
                        if (open) Column(Modifier.topLine(C.stone100).padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 16.dp)) {
                            val last = pitProgress(s.id, sackCounts).depth
                            Txt("${t("sacks.lastDepth")} ${if (last != null) "${fmtNum(last, 1)} m" else "—"}", size = 10, color = C.stone500)
                            VSpace(8)
                            fields()
                            FormButtons(app, state, t("sacks.saving"), "${t("sacks.saveFor")} ${s.name()}", ::save, ::delete, onCancel = ::close)
                        }
                    }
                }
                if (openPits.size < shafts.size) Txt(t("sacks.closedHidden"), size = 10, color = C.stone400)
            }
            VSpace(16)
        }
        state.editing?.let { editing ->
            item {
                val form = state.form
                FormCard {
                    FormTitle("${t("sacks.editing")} ${editing.date}")
                    Grid(2, 12, listOf(
                        { DateField(t("sacks.date"), form.date) { state.form = form.copy(date = it) } },
                        { SelectField(t("sacks.shaft"), form.shaftId, sorted.map { it.id to it.name() }) { state.form = form.copy(shaftId = it) } },
                    ))
                    VSpace(12)
                    fields()
                    FormButtons(app, state, t("sacks.saving"), "", ::save, ::delete, onCancel = ::close)
                }
                VSpace(16)
            }
        }
        table(rows, width, sideways)
    }
}

/** One pit in the Daily Entry list: its phase and, once entered, the day's sacks, depth and vein. */
@Composable
private fun EntryHead(t: (String) -> String, s: Record, date: String, sackCounts: List<Record>, onClick: () -> Unit) {
    val done = sackCounts.filter { it.text("shaft_id") == s.id && it.date == date }
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
        ButtonRow(Modifier.weight(1f), 8) {
            Txt(s.name(), weight = FontWeight.SemiBold)
            PhaseBadge(t, resultPhase(s, date))
        }
        Gap(12)
        if (done.isEmpty()) Txt(t("sacks.notEntered"), size = 12, color = C.stone400, align = TextAlign.End)
        else {
            val first = done[0]
            Txt("✓ ${fmtNum(sumOf(done, "sacks"), 0)} ${t("tile.sacks")}" + (if (!first.isNullish("depth_m")) " · ${fmtNum(first["depth_m"], 1)} m" else "") +
                (if (first.truthy("vein")) " · ${t("vein.${first.text("vein")}")}" else ""), Modifier.weight(1f), 12, C.emerald700, align = TextAlign.End)
        }
    }
}

// ---- Results from the mill ----------------------------------------------------------------------------------------

private data class ResultForm(val date: String = todayISO(), val shaftId: String = "", val sacks: String = "", val gold: String = "", val notes: String = "")

@Composable
fun MillingResults(app: AppState) {
    val t = app::t
    val data = app.data
    val shafts = data.shafts
    val results = data.results
    val profile = app.profile ?: return
    val state = remember { FormState { ResultForm() } }
    val canAdd = canAddPrimary(profile)
    val shaftById = remember(shafts) { shafts.associateBy { it.id } }
    fun nameOf(id: String?) = shaftById[id]?.name()?.ifEmpty { null } ?: "—"
    val stats = remember(data) { shaftStats(shafts, data.sackCounts, results, data.inputs?.number("cutoff_g_per_sack") ?: Double.NaN).associateBy { it.shaft.id } }
    val sackTonnes = (data.inputs?.number("sack_kg") ?: Double.NaN) / 1000
    // Sacks still waiting from a pit or shaft, leaving out the result being edited.
    fun waitingFor(id: String): Double {
        val editing = state.editing
        return (stats[id]?.waiting ?: 0.0) + if (editing?.text("shaft_id") == id) editing.num0("sacks_milled") else 0.0
    }
    val list = rememberLazyListState()
    LaunchedEffect(state.editing) { if (state.editing != null) list.animateScrollToItem(1) }

    fun startEdit(r: Record) = state.edit(r, ResultForm(r.date ?: "", r.text("shaft_id") ?: "", r.shown("sacks_milled"), r.shown("gold_g"), r.text("notes") ?: ""))

    fun save() = app.scope.launch {
        val form = state.form
        val editing = state.editing
        val sacks = Js.number(form.sacks)
        val gold = Js.number(form.gold)
        val chosen = shaftById[form.shaftId]
        state.error = when {
            chosen == null -> t("results.chooseShaft")
            form.sacks.isEmpty() || sacks != Math.floor(sacks) || sacks <= 0 -> t("results.enterSacks")
            form.gold.isEmpty() || !(gold >= 0) -> t("results.enterGold")
            else -> ""
        }
        if (chosen == null || state.error.isNotEmpty()) return@launch
        val waiting = waitingFor(chosen.id)
        if (sacks > waiting && !app.dialogs.confirm("${t("results.moreThanWaiting")} (${t("results.waiting")}: ${fmtNum(waiting, 0)}).\n${t("results.saveAnyway")}")) return@launch
        val fields = rowOf("date" to form.date, "shaft_id" to chosen.id, "sacks_milled" to sacks, "gold_g" to gold, "notes" to form.notes.ifEmpty { null })
        val done = if (editing != null) state.change(app, "milling_results", editing, fields)
        else state.add { app.db.insert("milling_results", fields + rowOf("site_id" to app.site?.id, "logged_by" to profile.id)) }
        if (done) {
            state.close()
            if (editing == null) state.form = ResultForm(date = form.date)
            app.refresh()
        }
    }

    fun delete() = app.scope.launch {
        val e = state.editing ?: return@launch
        if (state.delete(app, "milling_results", "${t("results.confirmDelete")}\n${e.date} · ${nameOf(e.text("shaft_id"))} · ${fmtNum(e["gold_g"], 1)} g")) app.refresh()
    }

    val rows = rememberTable(
        listOf(
            Col(t("results.colDate")), Col(t("results.colShaft")), Col(t("results.colSacks"), true), Col(t("results.colGold"), true),
            Col(t("results.colGps"), true), Col(t("results.colPhase")), Col(t("results.colNotes")),
        ), results, t("results.none"), shaftById, profile, app.language,
    ) { r ->
        listOf(
            date(r.date ?: "", if (canEditPrimary(profile, r)) t("edit.edit") else null) { startEdit(r) },
            text(nameOf(r.text("shaft_id")), wrap = false),
            text(fmtNum(r["sacks_milled"], 0), right = true),
            text(fmtNum(r["gold_g"], 1), C.amber700, FontWeight.Medium, right = true),
            text(if (r.number("sacks_milled") > 0) fmtNum(r.num0("gold_g") / r.number("sacks_milled"), 2) else "—", right = true),
            phase(t, resultPhase(shaftById[r.text("shaft_id")], r.date)),
            text(r.orDash("notes"), C.stone500),
        )
    }
    val sideways = rememberScrollState()

    Page(list) { width ->
        item {
            PageTitle(t("results.title"), "${results.size} ${t("results.entries")} · ${fmtNum(sumOf(results, "gold_g"), 1)} g · ${fmtNum(sumOf(results, "sacks_milled"), 0)} ${t("tile.sacks")}")
            VSpace(16)
        }
        if (canAdd || state.editing != null) item {
            if (shafts.isEmpty()) Txt(t("sacks.noShafts"), Modifier.fillMaxWidth().card().padding(17.dp, 13.dp), color = C.stone500)
            else FormCard {
                val form = state.form
                state.editing?.let { FormTitle("${t("results.editing")} ${it.date}") }
                val choices = listOf("" to t("results.choose")) + shafts.sortedWith(openFirst).map { it.id to "${it.name()} · ${fmtNum(waitingFor(it.id), 0)} ${t("results.waiting")}" }
                Grid(if (LocalWide.current.sm) 2 else 1, 12, listOf(
                    { DateField(t("results.date"), form.date) { state.form = form.copy(date = it) } },
                    { SelectField(t("results.shaft"), form.shaftId, choices) { state.form = form.copy(shaftId = it) } },
                    { NumberField(t("results.sacksMilled"), form.sacks) { state.form = form.copy(sacks = it) } },
                    { NumberField(t("results.gold"), form.gold) { state.form = form.copy(gold = it) } },
                ))
                VSpace(12)
                val sacks = Js.number(form.sacks)
                val gold = Js.number(form.gold)
                val perSack = if (form.sacks.isNotEmpty() && form.gold.isNotEmpty() && sacks > 0 && gold >= 0) gold / sacks else null
                Row(Modifier.fillMaxWidth().background(C.stone50).border(1.dp, C.stone200).padding(13.dp, 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Txt(if (perSack != null) "${fmtNum(perSack, 2)} ${t("results.perSack")} · ${fmtNum(perSack / sackTonnes, 1)} g/t" else "—", Modifier.weight(1f), weight = FontWeight.SemiBold)
                    shaftById[form.shaftId]?.let { PhaseBadge(t, resultPhase(it, form.date)) }
                }
                VSpace(12)
                NotesField(t("results.notes"), form.notes) { state.form = form.copy(notes = it) }
                ErrorBox(state.error)
                VSpace(12)
                FormButtons(app, state, t("results.saving"), t("results.save"), ::save, ::delete, onCancel = if (state.editing != null) state::close else null)
            }
            VSpace(16)
        }
        table(rows, width, sideways)
    }
}

// ---- Excavator days ----------------------------------------------------------------------------------------------------

private data class ExcavatorForm(val date: String = todayISO(), val amounts: Map<String, String> = EXCAVATOR_FIELDS.associateWith { "" }, val notes: String = "") {
    fun amount(key: String) = Js.numberOr0(amounts[key] ?: "")
    val hours get() = amount("exploration_hrs") + amount("production_hrs") + amount("idle_hrs")
    val barrels get() = amount("excavator_fuel_barrels") + amount("mill_fuel_barrels")
}

private fun hoursOf(r: Record) = r.num0("exploration_hrs") + r.num0("production_hrs") + r.num0("idle_hrs")
private fun barrelsOf(r: Record) = r.num0("excavator_fuel_barrels") + r.num0("mill_fuel_barrels")

@Composable
fun ExcavatorLogs(app: AppState) {
    val t = app::t
    val data = app.data
    val logs = data.excavatorLogs
    val profile = app.profile ?: return
    val state = remember { FormState { ExcavatorForm() } }
    val canAdd = canAddPrimary(profile)
    // Fuel and machine hours left right now, from the same calculation as the Dashboard.
    val now = remember(data) { primarySnap(data.inputs, emptyList(), emptyList(), emptyList(), logs, data.balance.transactions) }
    val list = rememberLazyListState()
    LaunchedEffect(state.editing) { if (state.editing != null) list.animateScrollToItem(1) }

    fun startEdit(l: Record) = state.edit(l, ExcavatorForm(l.date ?: "", EXCAVATOR_FIELDS.associateWith { l.shown(it) }, l.text("notes") ?: ""))

    fun save() = app.scope.launch {
        val form = state.form
        val editing = state.editing
        state.error = when {
            EXCAVATOR_FIELDS.any { form.amount(it) < 0 } -> t("exc.noNegative")
            EXCAVATOR_FIELDS.all { !(form.amount(it) > 0) } -> t("exc.enterSomething")
            else -> ""
        }
        if (state.error.isNotEmpty()) return@launch
        // A second entry for the same day (another shift) is allowed, but asked about first.
        val sameDay = app.data.excavatorLogs.any { it.id != editing?.id && it.date == form.date }
        if (sameDay && (editing == null || editing.date != form.date) && !app.dialogs.confirm(t("exc.dateTaken"))) return@launch
        val fields = rowOf("date" to form.date, "notes" to form.notes.ifEmpty { null }) + rowOf(*EXCAVATOR_FIELDS.map { it to form.amount(it) }.toTypedArray())
        val done = if (editing != null) state.change(app, "excavator_logs", editing, fields)
        else state.add { app.db.insert("excavator_logs", fields + rowOf("site_id" to app.site?.id, "logged_by" to profile.id)) }
        if (done) {
            state.close()
            app.refresh()
        }
    }

    fun delete() = app.scope.launch { if (state.delete(app, "excavator_logs", "${t("exc.confirmDelete")}\n${state.editing?.date}")) app.refresh() }

    val rows = rememberTable(
        listOf(
            Col(t("exc.colDate")), Col(t("exc.colExpl"), true), Col(t("exc.colProd"), true), Col(t("exc.colIdle"), true),
            Col(t("exc.colTotal"), true, FontWeight.SemiBold), Col(t("exc.colFuelExc"), true), Col(t("exc.colFuelMill"), true), Col(t("exc.colNotes")),
        ), logs, t("exc.none"), profile, app.language,
    ) { l ->
        listOf(
            date(l.date ?: "", if (canEditPrimary(profile, l)) t("edit.edit") else null) { startEdit(l) },
            text(fmtNum(l["exploration_hrs"], 1), right = true),
            text(fmtNum(l["production_hrs"], 1), right = true),
            text(if (l.number("idle_hrs") > 0) fmtNum(l["idle_hrs"], 1) else "—", C.stone400, right = true),
            text(fmtNum(hoursOf(l), 1), weight = FontWeight.SemiBold, right = true),
            text(if (l.isNullish("excavator_fuel_barrels")) "—" else fmtBarrels(l.number("excavator_fuel_barrels")), right = true),
            text(if (l.isNullish("mill_fuel_barrels")) "—" else fmtBarrels(l.number("mill_fuel_barrels")), right = true),
            text(l.orDash("notes"), C.stone500),
        )
    }
    val sideways = rememberScrollState()

    Page(list) { width ->
        item {
            PageTitle(t("exc.title"), "${logs.size} ${t("exc.entries")}")
            VSpace(16)
            if (now != null) {
                Tiles(if (LocalWide.current.sm) 4 else 2, listOf(
                    TileData(t("phase.exploration"), fmtNum(now.explorationHrs, 0), "hrs"),
                    TileData(t("phase.production"), fmtNum(now.productionHrs, 0), "hrs"),
                    TileData(t("tile.idle"), fmtNum(now.idleHrs, 0), "hrs"),
                    TileData(t("tile.totalHours"), fmtNum(now.snap.totalHrs, 0), "hrs"),
                ))
                VSpace(16)
            }
        }
        if (canAdd || state.editing != null) item {
            val form = state.form
            val wide = LocalWide.current.sm
            val amount: (String, String) -> @Composable () -> Unit = { label, key ->
                { NumberField(t(label), form.amounts[key] ?: "") { state.form = form.copy(amounts = form.amounts + (key to it)) } }
            }
            FormCard {
                state.editing?.let { FormTitle("${t("exc.editing")} ${it.date}") }
                Grid(if (wide) 3 else 1, 12, listOf({ DateField(t("exc.date"), form.date) { state.form = form.copy(date = it) } }))
                VSpace(12)
                Grid(if (wide) 3 else 1, 12, listOf(amount("exc.exploration", "exploration_hrs"), amount("exc.production", "production_hrs"), amount("exc.idle", "idle_hrs")))
                VSpace(12)
                Grid(if (wide) 2 else 1, 12, listOf(amount("exc.fuelExcavator", "excavator_fuel_barrels"), amount("exc.fuelMill", "mill_fuel_barrels")))
                if (now != null) {
                    VSpace(12)
                    // When editing, the day's old numbers are already counted in what is left.
                    val old = state.editing
                    val hoursAfter = now.snap.machineHrsRemaining - form.hours + if (old != null) hoursOf(old) else 0.0
                    val fuelAfter = now.snap.fuelRemainingBarrels - form.barrels + if (old != null) barrelsOf(old) else 0.0
                    Column(Modifier.fillMaxWidth().background(C.stone50).border(1.dp, C.stone200).padding(13.dp, 9.dp), Arrangement.spacedBy(2.dp)) {
                        WhatIsLeft("${fmtNum(form.hours, 1)} ${t("exc.hoursToday")} · ${t("exc.hoursLeft")} ${fmtNum(now.snap.machineHrsRemaining, 0)} → ", fmtNum(hoursAfter, 0), hoursAfter < 100)
                        WhatIsLeft("${fmtBarrels(form.barrels)} ${t("exc.barrelsToday")} · ${t("exc.fuelLeft")} ${fmtBarrels(now.snap.fuelRemainingBarrels)} → ", fmtBarrels(fuelAfter), fuelAfter < 2)
                    }
                }
                VSpace(12)
                NotesField(t("exc.notes"), form.notes) { state.form = form.copy(notes = it) }
                ErrorBox(state.error)
                VSpace(12)
                FormButtons(app, state, t("exc.saving"), t("exc.save"), ::save, ::delete, onCancel = if (state.editing != null) state::close else null)
            }
            VSpace(16)
        }
        table(rows, width, sideways)
    }
}

@Composable
private fun WhatIsLeft(before: String, after: String, low: Boolean) = Txt(buildAnnotatedString {
    append(before)
    withStyle(SpanStyle(if (low) C.red700 else C.stone900, fontWeight = FontWeight.SemiBold)) { append(after) }
}, size = 12, color = C.stone700)
