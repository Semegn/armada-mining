package com.armadamining.app.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.armadamining.app.ui.Anchor
import com.armadamining.app.ui.C
import com.armadamining.app.ui.Caps
import com.armadamining.app.ui.Drawing
import com.armadamining.app.ui.Gap
import com.armadamining.app.ui.Legend
import com.armadamining.app.ui.Txt
import com.armadamining.app.ui.card
import com.armadamining.core.Js
import com.armadamining.core.Row
import com.armadamining.core.date
import com.armadamining.core.fmtNum
import com.armadamining.core.id
import com.armadamining.core.isBlank
import com.armadamining.core.isNullish
import com.armadamining.core.number
import com.armadamining.core.resultPhase
import com.armadamining.core.shaftStats
import com.armadamining.core.text
import com.armadamining.core.todayISO
import com.armadamining.core.truthy
import kotlin.math.max
import kotlin.math.min

private val GREEN = Color(0xFF1D9E75)
private val BLUE = Color(0xFF378ADD)
private val OCHRE = Color(0xFFBA7517)
private val AXIS = Color(0xFFD3D1C7)
private val FAINT = Color(0xFF888780)
private val INK = Color(0xFF444441)
private val SOFT_INK = Color(0xFF5F5E5A)

private fun cutoffOf(inputs: Row?): Double = inputs?.let { Js.numberOr0(it["cutoff_g_per_sack"]) } ?: 0.0

/** Daily entries of one pit or shaft that have a depth, oldest first. */
private fun daysWithDepth(shaft: Row, sackCounts: List<Row>) =
    sackCounts.filter { it.text("shaft_id") == shaft.id && !it.isBlank("depth_m") }.sortedBy { it.date ?: "" }

/** The depth the pit had reached on a date, or null before the first depth. */
private fun depthOn(days: List<Row>, date: String?): Double? = days.lastOrNull { date != null && (it.date ?: "") <= date }?.number("depth_m")

/** Grams per sack for each pit or shaft, coloured by its phase today, with the cut-off line. */
@Composable
fun PitComparisonChart(t: (String) -> String, shafts: List<Row>, sackCounts: List<Row>, results: List<Row>, inputs: Row?) {
    val cutoff = cutoffOf(inputs)
    val stats = shaftStats(shafts, sackCounts, results, cutoff).filter { it.gPerSack != null }
    if (stats.isEmpty()) return
    val most = (stats.maxOf { it.gPerSack!! }.coerceAtLeast(cutoff) * 1.15).let { if (it == 0.0) 1.0 else it }
    val base = 150.0 - 22
    val barWidth = min(48.0, (300.0 - 20) / stats.size - 8)
    fun y(g: Double) = base - (g / most) * (base - 10)
    Column(Modifier.fillMaxWidth().card().padding(13.dp)) {
        Caps(t("chart.pitComparison"))
        Gap(4)
        Drawing(150, 512, t("chart.pitComparison")) {
            line(0.0, y(cutoff), 300.0, y(cutoff), OCHRE, floatArrayOf(4f, 3f))
            text("${t("chart.cutoff")} ${fmtNum(cutoff, 2)}", 298.0, y(cutoff) - 3, OCHRE, Anchor.End)
            stats.forEachIndexed { i, p ->
                val x = 10 + i * (barWidth + 8)
                val g = p.gPerSack!!
                rect(x, y(g), barWidth, base - y(g), if (resultPhase(p.shaft, todayISO()) == "production") GREEN else BLUE)
                text(fmtNum(g, 2), x + barWidth / 2, y(g) - 3, INK, Anchor.Middle)
                text(p.shaft.text("name") ?: "", x + barWidth / 2, 142.0, SOFT_INK, Anchor.Middle)
            }
        }
        Gap(4)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Legend(GREEN, t("phase.production"))
            Legend(BLUE, t("phase.exploration"))
        }
    }
}

private class Point(val depth: Double, val grams: Double)

/** Grade against depth for one pit or shaft: each result sits at the depth the pit had reached on its date. */
@Composable
fun DepthGradeChart(t: (String) -> String, shaft: Row, sackCounts: List<Row>, results: List<Row>, inputs: Row?) {
    val cutoff = cutoffOf(inputs)
    val days = daysWithDepth(shaft, sackCounts)
    val points = results.filter { it.text("shaft_id") == shaft.id && it.number("sacks_milled") > 0 }
        .mapNotNull { r -> depthOn(days, r.date)?.let { Point(it, Js.numberOr0(r["gold_g"]) / r.number("sacks_milled")) } }.sortedBy { it.depth }
    Gap(12)
    if (points.isEmpty()) {
        Txt(t("chart.noDepthResults"), size = 12, color = C.stone400)
        return
    }
    val base = 150.0 - 22
    // The depth axis covers this pit's own range, so the points spread across the chart.
    val shallow = points.minOf { it.depth }
    val deep = max(shallow + 1, points.maxOf { it.depth })
    val most = maxOf(cutoff, points.maxOf { it.grams }, 0.1) * 1.15
    fun x(d: Double) = 40 + ((d - shallow) / (deep - shallow)) * (300 - 70)
    fun y(g: Double) = base - (g / most) * (base - 10)
    Column {
        Caps(t("chart.depthGrade"))
        Gap(4)
        Drawing(150, 448, t("chart.depthGrade")) {
            line(30.0, y(cutoff), 300.0, y(cutoff), OCHRE, floatArrayOf(4f, 3f))
            line(30.0, 5.0, 30.0, base, AXIS)
            line(30.0, base, 300.0, base, AXIS)
            path(points.map { x(it.depth) to y(it.grams) }, GREEN, 1.5)
            points.forEach {
                dot(x(it.depth), y(it.grams), 3.0, GREEN)
                text(fmtNum(it.grams, 2), x(it.depth), y(it.grams) - 6, INK, Anchor.Middle)
            }
            text("${fmtNum(shallow, 1)} m", 30.0, 144.0, FAINT)
            text("${fmtNum(deep, 1)} m", 300.0, 144.0, FAINT, Anchor.End)
            text("g/sack", 2.0, 12.0, FAINT)
        }
    }
}

private class Band(val from: Double, val to: Double, val vein: String)

/**
 * A side view of a pit or shaft drawn from the daily entries: each day's digging is a band from the
 * previous depth to the depth reached, coloured by the vein; results and samples are marked at the
 * depth the pit had reached on their date.
 */
@Composable
fun CrossSection(t: (String) -> String, shaft: Row, sackCounts: List<Row>, results: List<Row>, samples: List<Row>) {
    val days = daysWithDepth(shaft, sackCounts)
    if (days.isEmpty()) {
        Gap(8)
        Txt(t("section.noDepth"), size = 12, color = C.stone400)
        return
    }
    val found = Color(0xFFEF9F27)
    val lost = Color(0xFFE8B4B4)
    val notReached = Color(0xFFD3D1C7)
    val outline = Color(0xFFB4B2A9)
    val maxDepth = max(days.maxOf { it.number("depth_m") }, 1.0)
    val scale = (260.0 - 16 - 10) / maxDepth
    fun y(d: Double) = 16 + d * scale
    // Nothing is known about the ground above the first recorded depth, so it is drawn plain.
    val first = days[0].number("depth_m")
    var before = first
    val bands = days.drop(1).map { c ->
        val to = c.number("depth_m")
        Band(min(before, to), to, c.text("vein")?.ifEmpty { null } ?: "not_reached").also { before = max(before, to) }
    }
    Gap(12)
    Drawing(260, 448, t("section.crossSection")) {
        rect(0.0, 16.0, 300.0, 244.0, Color(0xFFF1EFE8))
        rect(0.0, 11.0, 300.0, 5.0, Color(0xFF97C459))
        listOf(0.0, maxDepth / 2, maxDepth).forEach { d ->
            line(30.0, y(d), 300.0, y(d), notReached, floatArrayOf(2f, 3f))
            text("${fmtNum(d, 0)} m", 2.0, y(d) + 3, FAINT)
        }
        if (first > 0) rect(110.0, y(0.0), 44.0, first * scale, Color.White, outline, floatArrayOf(2f, 2f))
        bands.filter { it.to > it.from }.forEach { b ->
            rect(110.0, y(b.from), 44.0, max(1.0, (b.to - b.from) * scale), when (b.vein) { "found" -> found; "lost" -> lost; else -> notReached }, outline)
        }
        results.filter { it.text("shaft_id") == shaft.id && it.number("sacks_milled") > 0 }.forEach { r ->
            val d = depthOn(days, r.date) ?: return@forEach
            val g = Js.numberOr0(r["gold_g"]) / r.number("sacks_milled")
            dot(164.0, y(d), 3.0, if (g >= 0.4) GREEN else FAINT)
            text("${fmtNum(g, 2)} g/sack", 170.0, y(d) + 3, INK)
        }
        samples.filter { it.text("shaft_id") == shaft.id && !it.isNullish("depth_m") }.forEach { s ->
            val d = s.number("depth_m")
            rect(96.0, y(d) - 3, 6.0, 6.0, if (s.truthy("visible_gold")) OCHRE else SOFT_INK)
            text(t("samples.${s.text("sample_type")}"), 34.0, y(d) + 3, SOFT_INK)
        }
    }
    Gap(4)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Legend(found, t("vein.found"))
        Legend(lost, t("vein.lost"))
        Legend(notReached, t("vein.not_reached"))
        Legend(Color.White, t("section.beforeEntries"), Modifier.border(1.dp, C.stone400))
        Txt("● ${t("section.resultsLegend")}", size = 10, color = C.stone500)
        Txt("■ ${t("section.samplesLegend")}", size = 10, color = C.stone500)
    }
}
