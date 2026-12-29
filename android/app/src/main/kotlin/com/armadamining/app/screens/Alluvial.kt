package com.armadamining.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.armadamining.app.AppState
import com.armadamining.app.ui.C
import com.armadamining.app.ui.Col
import com.armadamining.app.ui.DateField
import com.armadamining.app.ui.ErrorBox
import com.armadamining.app.ui.FormTitle
import com.armadamining.app.ui.Gap
import com.armadamining.app.ui.Grid
import com.armadamining.app.ui.LocalWide
import com.armadamining.app.ui.Look
import com.armadamining.app.ui.NotesField
import com.armadamining.app.ui.NumberField
import com.armadamining.app.ui.PageTitleRow
import com.armadamining.app.ui.PushButton
import com.armadamining.app.ui.Section
import com.armadamining.app.ui.StatusBanner
import com.armadamining.app.ui.TileData
import com.armadamining.app.ui.Tiles
import com.armadamining.app.ui.Txt
import com.armadamining.app.ui.VSpace
import com.armadamining.app.ui.rememberTable
import com.armadamining.app.ui.table
import com.armadamining.core.Js
import com.armadamining.core.canEditPrimary
import com.armadamining.core.dashboardSnap
import com.armadamining.core.date
import com.armadamining.core.fmtBarrels
import com.armadamining.core.fmtETB
import com.armadamining.core.fmtNum
import com.armadamining.core.id
import com.armadamining.core.num0
import com.armadamining.core.number
import com.armadamining.core.plus
import com.armadamining.core.rowOf
import com.armadamining.core.shown
import com.armadamining.core.text
import com.armadamining.core.todayISO
import kotlinx.coroutines.launch
import com.armadamining.core.Row as Record

// The tabs only alluvial sites have (Weekly is in Weekly.kt).

@Composable
fun Dashboard(app: AppState) = Page {
    item {
        val t = app::t
        val data = app.data
        val inputs = data.inputs
        val calc = remember(data) { dashboardSnap(inputs, data.logs, data.balance.transactions) }
        if (inputs == null || calc == null) {
            Txt("Loading inputs…", color = C.stone500)
            return@item
        }
        val wide = LocalWide.current
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            StatusBanner(
                calc.status,
                "${t("status.siteStatus")}: ${t("status.${calc.status}")}" + if (calc.reasons.isNotEmpty()) " (${calc.reasons.joinToString(", ")})" else "",
                "${t("status.lastLog")}: ${calc.latestLogDate?.ifEmpty { null } ?: t("status.noLogsYet")} · ${calc.logCount} ${t("status.logs")} · ${calc.txCount} ${t("status.transactions")}",
            )
            Section(t("section.workingCapital")) {
                Tiles(if (wide.lg) 4 else 2, listOf(
                    TileData(t("tile.cashOnHand"), fmtETB(calc.cashOnHand), "ETB"),
                    TileData(t("tile.goldOnHand"), fmtNum(calc.goldOnHand, 1), t("tile.grams"), "${fmtNum(calc.goldSold, 1)}g ${t("tile.goldSold")}"),
                    TileData(t("tile.fuelRemaining"), fmtBarrels(calc.fuelRemainingBarrels), t("tile.barrels"),
                        calc.fuelRunwayDays?.let { "${fmtNum(it, 1)} ${t("tile.days")}" } ?: "—", calc.fuelRemainingBarrels < 2),
                    TileData(t("tile.machineHours"), fmtNum(calc.machineHrsRemaining, 0), t("tile.hours"),
                        calc.machineRunwayDays?.let { "${fmtNum(it, 1)} ${t("tile.days")}" } ?: "—", calc.machineHrsRemaining < 100),
                ))
            }
            Section(t("section.production")) {
                Tiles(if (wide.sm) 4 else 2, listOf(
                    TileData(t("tile.goldProduced"), fmtNum(calc.grossGold, 1), t("tile.grams")),
                    TileData(t("tile.netSaleable"), fmtNum(calc.netSaleableGold, 1), t("tile.grams"), t("tile.afterLandownerShare")),
                    TileData(t("tile.totalHours"), fmtNum(calc.totalHrs, 0), "hrs", "Clean ${fmtNum(calc.cleaningHrs, 0)} · Prep ${fmtNum(calc.prepHrs, 0)}"),
                    TileData(t("tile.efficiency"), fmtNum(calc.avgGperHr, 2), "g/hr", alert = calc.avgGperHr < inputs.number("efficiency_threshold") && calc.totalHrs > 0),
                ))
            }
            Section(t("section.financials")) {
                Tiles(if (wide.sm) 4 else 2, listOf(
                    TileData(t("tile.revenue"), fmtETB(calc.goldSaleRevenue), "ETB", t("tile.fromSales")),
                    TileData(t("tile.operatingCosts"), fmtETB(calc.totalCosts), "ETB", "${fmtETB(calc.costPerGram)} ETB/g", calc.costPerGram > inputs.number("gold_price")),
                    TileData(t("tile.profitShare"), fmtETB(calc.profitSharePaid), "ETB"),
                    TileData(t("tile.netProfit"), fmtETB(calc.profit), "ETB", alert = calc.profit < 0),
                ))
            }
        }
    }
}

private data class LogForm(
    val date: String = todayISO(), val cleaning: String = "", val prep: String = "", val idle: String = "",
    val gold: String = "", val fuel: String = "", val notes: String = "",
)

@Composable
fun DailyLogs(app: AppState) {
    val t = app::t
    val logs = app.data.logs
    val profile = app.profile ?: return
    val state = remember { FormState { LogForm() } }
    val list = rememberLazyListState()
    LaunchedEffect(state.editing) { if (state.editing != null) list.animateScrollToItem(1) }

    fun startEdit(l: Record) = state.edit(l, LogForm(
        l.date ?: "", l.shown("cleaning_hrs"), l.shown("prep_hrs"), l.shown("idle_hrs"), l.shown("gold_g"), l.shown("fuel_received_barrels"), l.text("notes") ?: "",
    ))

    fun save() = app.scope.launch {
        val form = state.form
        val fields = rowOf(
            "date" to form.date,
            "cleaning_hrs" to Js.numberOr0(form.cleaning), "prep_hrs" to Js.numberOr0(form.prep), "idle_hrs" to Js.numberOr0(form.idle),
            "gold_g" to Js.numberOr0(form.gold), "fuel_received_barrels" to Js.numberOr0(form.fuel),
            "notes" to form.notes.ifEmpty { null },
        )
        val editing = state.editing
        // An edit changes only this one log and keeps who originally entered it.
        if (editing != null && app.data.logs.any { it.id != editing.id && it.date == form.date }) {
            state.error = t("daily.dateTaken")
            return@launch
        }
        val done = if (editing != null) state.change(app, "daily_logs", editing, fields)
        else state.add { app.db.upsert("daily_logs", rowOf("site_id" to app.site?.id, "logged_by" to profile.id) + fields, "site_id,date") }
        if (done) {
            state.close()
            app.refresh()
        }
    }

    fun delete() = app.scope.launch { if (state.delete(app, "daily_logs", "${t("daily.confirmDelete")}\n${state.editing?.date}")) app.refresh() }

    val rows = rememberTable(
        listOf(
            Col(t("daily.colDate")), Col(t("daily.colClean"), true), Col(t("daily.colPrep"), true), Col(t("daily.colIdle"), true),
            Col(t("daily.colTotal"), true, FontWeight.SemiBold), Col(t("daily.colGold"), true), Col(t("daily.colFuelIn"), true), Col(t("daily.colNotes")),
        ), logs, t("daily.noLogs"), profile, app.language,
    ) { l ->
        listOf(
            date(l.date ?: "", if (canEditPrimary(profile, l)) t("edit.edit") else null) { startEdit(l) },
            text(fmtNum(l["cleaning_hrs"], 1), right = true),
            text(fmtNum(l["prep_hrs"], 1), right = true),
            text(if (l.number("idle_hrs") > 0) fmtNum(l["idle_hrs"], 1) else "—", C.stone400, right = true),
            text(fmtNum(l.num0("cleaning_hrs") + l.num0("prep_hrs") + l.num0("idle_hrs"), 1), weight = FontWeight.SemiBold, right = true),
            text(fmtNum(l["gold_g"], 1), C.amber700, FontWeight.Medium, right = true),
            text(fmtNum(l["fuel_received_barrels"], 1), right = true),
            text(l.text("notes")?.ifEmpty { null } ?: "—", C.stone500),
        )
    }
    val sideways = rememberScrollState()

    Page(list) { width ->
        item {
            PageTitleRow(t("daily.title"), "${logs.size} ${t("daily.entries")}") {
                PushButton(if (state.open) t("daily.cancel") else t("daily.newLog"), Look.new) { state.toggle() }
            }
            Gap(16)
        }
        if (state.open) item {
            val form = state.form
            FormCard {
                state.editing?.let { FormTitle("${t("daily.editing")} ${it.date}") }
                Grid(if (LocalWide.current.sm) 2 else 1, 12, listOf(
                    { DateField(t("daily.date"), form.date) { state.form = form.copy(date = it) } },
                    { NumberField(t("daily.goldProduced"), form.gold) { state.form = form.copy(gold = it) } },
                    { NumberField(t("daily.cleaningHours"), form.cleaning) { state.form = form.copy(cleaning = it) } },
                    { NumberField(t("daily.prepHours"), form.prep) { state.form = form.copy(prep = it) } },
                    { NumberField(t("daily.idleHours"), form.idle) { state.form = form.copy(idle = it) } },
                    { NumberField(t("daily.fuelReceived"), form.fuel) { state.form = form.copy(fuel = it) } },
                ))
                VSpace(12)
                NotesField(t("daily.notes"), form.notes) { state.form = form.copy(notes = it) }
                ErrorBox(state.error)
                VSpace(12)
                FormButtons(app, state, t("daily.saving"), t("daily.saveLog"), ::save, ::delete)
            }
            VSpace(16)
        }
        table(rows, width, sideways)
    }
}
