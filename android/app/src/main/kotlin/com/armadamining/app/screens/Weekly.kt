package com.armadamining.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.armadamining.app.AppState
import com.armadamining.app.ui.C
import com.armadamining.app.ui.Caps
import com.armadamining.app.ui.Gap
import com.armadamining.app.ui.LocalWide
import com.armadamining.app.ui.Section
import com.armadamining.app.ui.StatusBanner
import com.armadamining.app.ui.TileData
import com.armadamining.app.ui.Tiles
import com.armadamining.app.ui.Txt
import com.armadamining.app.ui.bottomLine
import com.armadamining.app.ui.card
import com.armadamining.core.DAY_NAMES
import com.armadamining.core.InvalidDateException
import com.armadamining.core.MONTH_NAMES
import com.armadamining.core.Row as Record
import com.armadamining.core.Snap
import com.armadamining.core.addDays
import com.armadamining.core.calendarWeeks
import com.armadamining.core.date
import com.armadamining.core.fmtBarrels
import com.armadamining.core.fmtETB
import com.armadamining.core.fmtNum
import com.armadamining.core.number
import com.armadamining.core.todayISO
import com.armadamining.core.weekStart
import com.armadamining.core.weeklySnap
import java.time.LocalDate

/** The Mondays of all weeks that have entries. An entry without a proper date belongs to no week. */
private fun weeksWithData(rows: List<Record>): Set<String> = rows.mapNotNull { it.date }.toSet().mapNotNullTo(sortedSetOf()) {
    try { weekStart(it) } catch (_: InvalidDateException) { null }
}

@Composable
fun WeeklyReport(app: AppState) {
    val t = app::t
    val data = app.data
    val inputs = data.inputs
    val entries = remember(data) { data.logs + data.balance.transactions }
    val weeks = remember(entries) { weeksWithData(entries) }
    var selected by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(weeks) { if (selected == null) selected = weeks.lastOrNull() }
    val snap = remember(data, selected) { weeklySnap(inputs, data.logs, data.balance.transactions, selected) }

    Page {
        if (inputs == null) item { Txt("Loading…", color = C.stone500) }
        else if (weeks.isEmpty()) item {
            Txt(t("weekly.noData"), Modifier.fillMaxWidth().padding(vertical = 32.dp), color = C.stone500, align = TextAlign.Center)
        } else item {
            val calendar = @Composable {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Caps(t("weekly.selectWeek"), Modifier.padding(horizontal = 4.dp))
                    WeekCalendar(entries, weeks, selected) { selected = it }
                    selected?.let { Caps("$it — ${addDays(it, 6)}", Modifier.padding(horizontal = 4.dp), C.stone400) }
                }
            }
            val figures = @Composable { if (snap == null) Txt(t("weekly.noSelection"), color = C.stone500) else WeekFigures(app, inputs, snap) }
            if (LocalWide.current.lg) Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Box(Modifier.weight(1f)) { calendar() }
                Box(Modifier.weight(2f)) { figures() }
            } else Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                calendar()
                figures()
            }
        }
    }
}

@Composable
private fun WeekFigures(app: AppState, inputs: Record, snap: Snap) {
    val t = app::t
    val wide = LocalWide.current
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        StatusBanner(
            snap.status,
            "${t("status.endOfWeekStatus")}: ${t("status.${snap.status}")}" + if (snap.reasons.isNotEmpty()) " (${snap.reasons.joinToString(", ")})" else "",
            "${snap.logCount} ${t("status.logs")} · ${snap.txCount} ${t("status.transactions")} · ${t("weekly.through")} ${snap.weekEnd}",
        )
        Section(t("section.workingCapital")) {
            Tiles(if (wide.lg) 4 else 2, listOf(
                TileData(t("tile.cashOnHand"), fmtETB(snap.cashOnHand), "ETB"),
                TileData(t("tile.goldOnHand"), fmtNum(snap.goldOnHand, 1), t("tile.grams"), "${fmtNum(snap.goldSold, 1)}g sold"),
                TileData(t("tile.fuelRemaining"), fmtBarrels(snap.fuelRemainingBarrels), t("tile.barrels"), "${t("tile.asOf")} ${snap.weekEnd}", snap.fuelRemainingBarrels < 2),
                TileData(t("tile.machineHours"), fmtNum(snap.machineHrsRemaining, 0), t("tile.hours"), "${t("tile.asOf")} ${snap.weekEnd}", snap.machineHrsRemaining < 100),
            ))
        }
        Section(t("section.productionWeek")) {
            Tiles(if (wide.sm) 4 else 2, listOf(
                TileData(t("tile.goldProduced"), fmtNum(snap.grossGold, 1), t("tile.grams")),
                TileData(t("tile.netSaleable"), fmtNum(snap.netSaleableGold, 1), t("tile.grams"), t("tile.afterLandownerShare")),
                TileData(t("tile.totalHours"), fmtNum(snap.totalHrs, 0), "hrs", "Clean ${fmtNum(snap.cleaningHrs, 0)} · Prep ${fmtNum(snap.prepHrs, 0)}"),
                TileData(t("tile.efficiency"), fmtNum(snap.avgGperHr, 2), "g/hr", alert = snap.avgGperHr < inputs.number("efficiency_threshold") && snap.totalHrs > 0),
            ))
        }
        Section(t("section.financialsWeek")) {
            Tiles(if (wide.sm) 4 else 2, listOf(
                TileData(t("tile.revenue"), fmtETB(snap.goldSaleRevenue), "ETB", t("tile.fromSales")),
                TileData(t("tile.operatingCosts"), fmtETB(snap.totalCosts), "ETB", "${fmtETB(snap.costPerGram)} ETB/g", snap.costPerGram > inputs.number("gold_price")),
                TileData(t("tile.profitShare"), fmtETB(snap.profitSharePaid), "ETB"),
                TileData(t("tile.netProfit"), fmtETB(snap.profit), "ETB", alert = snap.profit < 0),
            ))
        }
    }
}

/** A month at a time. Weeks with entries can be chosen; days with entries have a dot. */
@Composable
private fun WeekCalendar(entries: List<Record>, weeks: Set<String>, selected: String?, onSelect: (String) -> Unit) {
    val days = remember(entries) { entries.mapNotNullTo(HashSet()) { it.date } }
    // Months count from 0, as in calendarWeeks. The calendar opens on this month.
    var month by remember { mutableIntStateOf((selected?.let(LocalDate::parse) ?: LocalDate.now()).let { it.year * 12 + it.monthValue - 1 }) }
    val today = todayISO()

    Column(Modifier.card().padding(1.dp)) {
        Row(Modifier.fillMaxWidth().bottomLine(C.stone200).padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
            MonthArrow("‹", "Previous month") { month-- }
            Caps("${MONTH_NAMES[month.mod(12)]} ${month.floorDiv(12)}", Modifier.weight(1f), C.stone700, 12, weight = FontWeight.SemiBold, align = TextAlign.Center)
            MonthArrow("›", "Next month") { month++ }
        }
        Row(Modifier.bottomLine(C.stone100)) {
            DAY_NAMES.forEach { Caps(it, Modifier.weight(1f).padding(vertical = 8.dp), C.stone400, align = TextAlign.Center) }
        }
        val rows = remember(month) { calendarWeeks(month.floorDiv(12), month.mod(12)) }
        rows.forEachIndexed { i, week ->
            val monday = weekStart(week[0])
            val isSelected = selected == monday
            // The website shows the bar in every row but the last.
            val bar = isSelected && i < rows.lastIndex
            Row(
                Modifier.background(if (isSelected) C.amber50 else Color.Transparent)
                    .then(if (i < rows.lastIndex) Modifier.bottomLine(C.stone100) else Modifier)
                    .then(if (bar) Modifier.drawBehind { drawRect(C.amber700, size = Size(2.dp.toPx(), size.height)) } else Modifier)
                    .then(if (monday in weeks) Modifier.clickable { onSelect(monday) } else Modifier)
                    .padding(start = if (bar) 2.dp else 0.dp, top = 12.dp, bottom = 12.dp),
            ) {
                week.forEach { day ->
                    val inMonth = day.substring(5, 7).toInt() - 1 == month.mod(12)
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        val number = "${day.substring(8, 10).toInt()}"
                        if (day == today) Box(Modifier.size(20.dp).background(C.amber700, CircleShape), Alignment.Center) { Txt(number, size = 12, color = Color.White, line = 12.sp) }
                        else Txt(number, size = 12, line = 12.sp,
                            color = if (isSelected && inMonth) C.amber800 else if (inMonth) C.stone700 else C.stone300,
                            weight = if (isSelected && inMonth) FontWeight.SemiBold else FontWeight.Normal)
                        if (day in days && inMonth) {
                            Gap(2)
                            Box(Modifier.size(4.dp).background(C.amber500, CircleShape))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthArrow(arrow: String, meaning: String, onClick: () -> Unit) =
    Box(Modifier.clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = meaning }.padding(horizontal = 4.dp)) { Txt(arrow, size = 18, color = C.stone500, line = 18.sp) }
