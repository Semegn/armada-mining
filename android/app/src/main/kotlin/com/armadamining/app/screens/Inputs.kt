package com.armadamining.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.armadamining.app.AppState
import com.armadamining.app.ui.ButtonLook
import com.armadamining.app.ui.C
import com.armadamining.app.ui.Caps
import com.armadamining.app.ui.CheckRow
import com.armadamining.app.ui.DateInput
import com.armadamining.app.ui.ErrorBox
import com.armadamining.app.ui.Gap
import com.armadamining.app.ui.Grid
import com.armadamining.app.ui.Input
import com.armadamining.app.ui.Labelled
import com.armadamining.app.ui.LocalWide
import com.armadamining.app.ui.Look
import com.armadamining.app.ui.NotesField
import com.armadamining.app.ui.PageTitleRow
import com.armadamining.app.ui.PushButton
import com.armadamining.app.ui.TextInput
import com.armadamining.app.ui.Txt
import com.armadamining.app.ui.VSpace
import com.armadamining.app.ui.WIDER
import com.armadamining.app.ui.card
import com.armadamining.app.ui.topLine
import com.armadamining.core.Gap as Difference
import com.armadamining.core.Js
import com.armadamining.core.date
import com.armadamining.core.fmtBarrels
import com.armadamining.core.fmtETB
import com.armadamining.core.fmtNum
import com.armadamining.core.id
import com.armadamining.core.isPrimarySite
import com.armadamining.core.nowISO
import com.armadamining.core.number
import com.armadamining.core.plus
import com.armadamining.core.rowOf
import com.armadamining.core.shown
import com.armadamining.core.text
import com.armadamining.core.todayISO
import com.armadamining.core.truthy
import kotlinx.coroutines.launch
import java.time.Instant
import kotlin.math.abs
import com.armadamining.core.Row as Record

// The super admin's Inputs tab: balance resets, the site's figures, and its Telegram channel.

@Composable
fun InputsPage(app: AppState) = ScrollPage {
    val data = app.data
    if (data.resetsMissing || data.resets != null) {
        if (data.resetsMissing) MissingTable(app) else BalanceResets(app)
    }
    VSpace(24)
    SiteInputs(app)
}

@Composable
fun SavedAt(app: AppState, at: Instant?) {
    if (at != null) Caps("${app.t("lang.saved")} ${phoneTime(at, "jms")}", color = C.emerald700)
}

// ---- Balance resets -----------------------------------------------------------------------------------------------

/** One of the figures a reset can set; `app` is what the app works out for that date. */
private class Figure(val key: String, val label: String, val unit: String, val app: Double?, val show: (Double) -> String)

private data class ResetForm(val date: String = todayISO(), val figures: Map<String, String> = emptyMap(), val reason: String = "")

@Composable
private fun MissingTable(app: AppState) = Column(Modifier.fillMaxWidth().background(C.amber50).border(1.dp, C.amber200).padding(17.dp, 13.dp)) {
    Caps(app.t("reset.title"), color = C.amber900, size = 12, weight = FontWeight.SemiBold)
    Gap(4)
    Txt(app.t("reset.missingTable"), size = 12, color = C.amber900)
}

/** Sets fuel, machine hours or cash to what was counted on site, from a date onward. Past entries stay as recorded. */
@Composable
private fun BalanceResets(app: AppState) {
    val t = app::t
    val data = app.data
    val profile = app.profile ?: return
    var form by remember { mutableStateOf(ResetForm()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var savedAt by remember { mutableStateOf<Instant?>(null) }
    val tracksStock = !isPrimarySite(app.site) || data.inputs?.truthy("excavator_on") == true
    val now = remember(data, form.date) { if (form.date.isEmpty()) null else data.balance.at(form.date) }
    val hours = { n: Double -> fmtNum(n, 0) }
    val figures = listOfNotNull(
        if (tracksStock) Figure("fuel_barrels", t("reset.fuel"), "bbl", now?.fuelRemainingBarrels, ::fmtBarrels) else null,
        if (tracksStock) Figure("machine_hrs", t("reset.hrs"), "hrs", now?.machineHrsRemaining, hours) else null,
        Figure("cash_etb", t("reset.cash"), "ETB", now?.cashOnHand) { fmtETB(it) },
    )

    fun save() = app.scope.launch {
        val filled = figures.mapNotNull { f -> form.figures[f.key]?.ifEmpty { null }?.let { f.key to Js.number(it) } }.filter { it.second.isFinite() }
        error = when {
            form.date.isEmpty() -> t("reset.needDate")
            filled.isEmpty() -> t("reset.needFigure")
            filled.any { it.second < 0 } -> t("reset.noNegative")
            form.reason.isBlank() -> t("reset.needReason")
            else -> ""
        }
        if (error.isNotEmpty()) return@launch
        saving = true
        val row = rowOf("site_id" to app.site?.id, "date" to form.date, "reason" to form.reason.trim(), "created_by" to profile.id) + rowOf(*filled.toTypedArray())
        val problem = app.db.insert("balance_resets", row).error
        saving = false
        if (problem != null) {
            error = problem.message
            return@launch
        }
        form = ResetForm()
        savedAt = Instant.now()
        app.refresh()
    }

    fun delete(reset: Record) = app.scope.launch {
        if (!app.dialogs.confirm(t("reset.confirmDelete"))) return@launch
        val result = app.db.delete("balance_resets", reset.id)
        error = result.error?.message ?: if (result.nothingChanged) t("edit.notSaved") else ""
        if (error.isEmpty()) app.refresh()
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageTitleRow(t("reset.title"), t("reset.subtitle")) { SavedAt(app, savedAt) }
        Column(Modifier.fillMaxWidth().card().padding(17.dp), Arrangement.spacedBy(12.dp)) {
            Column(Modifier.widthIn(max = 320.dp)) {
                Labelled(t("reset.date")) { DateInput(form.date, { form = form.copy(date = it) }, t("reset.date"), max = todayISO()) }
            }
            Grid(if (LocalWide.current.sm) 3 else 1, 12, figures.map { f ->
                {
                    val label = "${f.label} (${f.unit})"
                    Labelled(label) {
                        TextInput(form.figures[f.key] ?: "", { form = form.copy(figures = form.figures + (f.key to it)) }, label, kind = Input.Number, placeholder = t("reset.leaveBlank"))
                        Gap(4)
                        Txt("${t("reset.appSays")} ${if (f.app == null) "—" else "${f.show(f.app)} ${f.unit}"}", size = 10, color = C.stone500)
                    }
                }
            })
            NotesField(t("reset.reason"), form.reason, t("reset.reasonHint")) { form = form.copy(reason = it) }
            ErrorBox(error, top = 0)
            Row(verticalAlignment = Alignment.CenterVertically) {
                PushButton(if (saving) t("inputs.saving") else t("reset.save"), Look.save, enabled = !saving) { save() }
                Gap(12)
                Txt(t("reset.help"), Modifier.weight(1f), 10, C.stone500)
            }
        }
        val past = data.balance.gaps.reversed()
        if (past.isNotEmpty()) Column(Modifier.fillMaxWidth().card().padding(1.dp)) {
            past.forEachIndexed { i, g ->
                Row(Modifier.fillMaxWidth().then(if (i > 0) Modifier.topLine(C.stone100) else Modifier).padding(16.dp, 12.dp), Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                        Txt(g.reset.date ?: "", weight = FontWeight.Medium)
                        ChangeLine(t("reset.fuel"), g.fuel, ::fmtBarrels, "bbl")
                        ChangeLine(t("reset.hrs"), g.hrs, hours, "hrs")
                        ChangeLine(t("reset.cash"), g.cash, { fmtETB(it) }, "ETB")
                        Txt("📝 ${g.reset.text("reason") ?: ""}", size = 12, color = C.stone500)
                    }
                    PushButton(t("edit.delete"), Look.small) { delete(g.reset) }
                }
            }
        }
    }
}

/** What a reset changed: from what the app had to what was counted. */
@Composable
private fun ChangeLine(label: String, change: Difference?, show: (Double) -> String, unit: String) {
    if (change == null) return
    val diff = change.to - change.from
    Txt(buildAnnotatedString {
        append("$label: ${show(change.from)} → ")
        withStyle(SpanStyle(C.stone900, fontWeight = FontWeight.SemiBold)) { append(show(change.to)) }
        append(" $unit")
        withStyle(SpanStyle(if (diff < 0) C.red700 else C.emerald700)) { append(" (${if (diff >= 0) "+" else "−"}${show(abs(diff))})") }
    }, size = 12, color = C.stone700)
}

// ---- The site's figures ----------------------------------------------------------------------------------------------

private class Setting(val key: String, val label: String, val unit: String)

private val GROUPS = listOf(
    "inputs.pricingRoyalty" to listOf(
        Setting("gold_price", "Gold Price", "ETB/g"),
        Setting("royalty_rate", "Royalty Rate", "decimal (0.07 = 7%)"),
        Setting("landowner_share", "Landowner Share", "decimal (0.30 = 30%)"),
    ),
    "inputs.operatingCosts" to listOf(
        Setting("fuel_price", "Fuel Price", "ETB/L"),
        Setting("rental_rate", "Machine Rental", "ETB/hr"),
        Setting("cleaning_fuel_rate", "Cleaning Fuel Rate", "L/hr"),
        Setting("prep_fuel_rate", "Prep Fuel Rate", "L/hr"),
        Setting("fuel_per_barrel", "Litres per Barrel", "L"),
    ),
    "inputs.openingPosition" to listOf(
        Setting("opening_cash", "Opening Cash", "ETB"),
        Setting("machine_hrs_opening", "Opening Machine Hours", "hrs"),
        Setting("fuel_barrels_opening", "Opening Fuel Stock", "barrels"),
    ),
    "inputs.alertThresholds" to listOf(
        Setting("target_cash_reserve", "Target Cash Reserve", "ETB"),
        Setting("efficiency_threshold", "Efficiency Threshold", "g/hr"),
    ),
)
private val ALLUVIAL_ONLY = setOf("fuel_price", "rental_rate", "cleaning_fuel_rate", "prep_fuel_rate", "fuel_per_barrel", "efficiency_threshold")
private val EXCAVATOR_ONLY = setOf("machine_hrs_opening", "fuel_barrels_opening")

private val saveAll = ButtonLook(C.amber700, Color.White, null, 32, 12, disabledBg = C.stone400)

@Composable
private fun SiteInputs(app: AppState) {
    val t = app::t
    val profile = app.profile ?: return
    val inputs = app.data.inputs
    // The record itself with what is typed so far; new figures from the database replace it.
    var form by remember(inputs) { mutableStateOf(inputs) }
    var saving by remember { mutableStateOf(false) }
    var savedAt by remember { mutableStateOf<Instant?>(null) }
    var error by remember { mutableStateOf("") }
    val primary = isPrimarySite(app.site)
    val values = form
    if (values == null) {
        Txt("Loading…", color = C.stone500)
        return
    }

    fun save() = app.scope.launch {
        error = if (primary && !(values.number("sack_kg") > 0)) t("inputs.sackKgPositive") else ""
        if (error.isNotEmpty()) return@launch
        saving = true
        val keys = GROUPS.flatMap { it.second }.map { it.key } + if (primary) listOf("sack_kg", "cutoff_g_per_sack") else emptyList()
        val changes = rowOf(*keys.map { it to values.number(it) }.toTypedArray()) +
            (if (primary) rowOf("excavator_on" to values.truthy("excavator_on")) else rowOf()) + rowOf("updated_at" to nowISO(), "updated_by" to profile.id)
        val problem = app.db.update("inputs", values.id, changes, returning = false).error
        saving = false
        if (problem != null) {
            error = problem.message
            return@launch
        }
        savedAt = Instant.now()
        app.refresh()
    }

    // A primary site hides the alluvial-only settings; opening fuel and machine hours show only with the excavator on.
    val shown = if (!primary) GROUPS else GROUPS.map { (title, settings) ->
        title to settings.filter { it.key !in ALLUVIAL_ONLY && (values.truthy("excavator_on") || it.key !in EXCAVATOR_ONLY) }
    }.filter { it.second.isNotEmpty() } + ("inputs.primaryMining" to listOf(
        Setting("sack_kg", t("inputs.sackKg"), "kg"), Setting("cutoff_g_per_sack", t("inputs.cutoff"), "g/sack"),
    ))

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitleRow(t("inputs.title"), t("inputs.subtitle")) { SavedAt(app, savedAt) }
        if (primary) CheckRow(values.truthy("excavator_on"), { form = values + rowOf("excavator_on" to it) }, Modifier.fillMaxWidth().card().padding(17.dp, 13.dp), Alignment.Top, 12) {
            Column(Modifier.weight(1f)) {
                Caps(t("inputs.excavatorOn"), color = C.stone900, size = 12, weight = FontWeight.SemiBold)
                Gap(2)
                Txt(t("inputs.excavatorHelp"), size = 12, color = C.stone500)
            }
        }
        shown.forEach { (title, settings) ->
            Column(Modifier.fillMaxWidth().card().padding(1.dp)) {
                CardHead(t(title))
                Column(Modifier.padding(16.dp)) {
                    Grid(if (LocalWide.current.sm) 2 else 1, 12, settings.map { s ->
                        {
                            Labelled(s.label) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextInput(values.shown(s.key), { form = values + rowOf(s.key to it) }, s.label, Modifier.weight(1f), Input.Number)
                                    Gap(8)
                                    Caps(s.unit, Modifier.width(96.dp), tracking = WIDER)
                                }
                            }
                        }
                    })
                }
            }
        }
        ErrorBox(error, top = 0)
        PushButton(if (saving) t("inputs.saving") else t("inputs.saveAll"), saveAll, enabled = !saving) { save() }
        TelegramSettings(app)
    }
}

/** The grey title bar of a card. */
@Composable
fun CardHead(title: String) = Caps(title, Modifier.fillMaxWidth().background(C.stone100).padding(16.dp, 8.dp), C.stone600, weight = FontWeight.SemiBold)
