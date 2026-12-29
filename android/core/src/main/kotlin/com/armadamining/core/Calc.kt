package com.armadamining.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.max
import kotlin.math.min

// The website's calculations (src/App.jsx), ported one to one: weeklySnap, primarySnap, withResets,
// the Dashboard's own formulas and the pit and shaft figures. The tests in core/src/test run the
// website's JavaScript and these versions on the same figures and compare the results, so a change
// to a formula on the website has to be made here as well.

/** a <= b, a >= b and a > b for dates, which are compared as text. A missing date is never before or after. */
private fun Row.dateUpTo(d: String): Boolean = date.let { it != null && it <= d }

private inline fun List<Row>.sum(value: (Row) -> Double): Double {
    var s = 0.0
    for (r in this) s += value(r)
    return s
}

fun sumOf(rows: List<Row>, key: String): Double = rows.sum { it.num0(key) }

val byNewest: Comparator<Row> = Comparator { a, b ->
    val x = a.date
    val y = b.date
    if (x == null || y == null) 0 else y.compareTo(x)
}

val openFirst: Comparator<Row> = Comparator { a, b ->
    val closed = a.truthy("closed_on").compareTo(b.truthy("closed_on"))
    if (closed != 0) closed else Js.localeCompare.compare(a.text("name") ?: "", b.text("name") ?: "")
}

val byName: Comparator<Row> = Comparator { a, b -> Js.localeCompare.compare(a.text("name") ?: "", b.text("name") ?: "") }

/** Everything the status, the tiles and the balances need, from daily logs and Statement entries. */
private class Totals(inputs: Row, logs: List<Row>, txs: List<Row>) {
    private fun Row.expense(category: String) = text("type") == "expense" && text("category") == category

    // Fuel is counted in barrels: in = Barrels Received on Fuel purchases, out = Fuel Used in daily logs
    val fuelReceivedBarrels = sumOf(txs.filter { it.expense("Fuel") }, "fuel_barrels_topped_up")
    val cleaningHrs = sumOf(logs, "cleaning_hrs")
    val prepHrs = sumOf(logs, "prep_hrs")
    val idleHrs = sumOf(logs, "idle_hrs")
    val totalHrs = cleaningHrs + prepHrs + idleHrs

    val fuelUsedBarrels = sumOf(logs, "fuel_received_barrels")
    val fuelRemainingBarrels = inputs.number("fuel_barrels_opening") + fuelReceivedBarrels - fuelUsedBarrels
    val machineHrsToppedUp = sumOf(txs.filter { it.expense("Machine Rental") }, "machine_hrs_topped_up")
    val machineHrsRemaining = inputs.number("machine_hrs_opening") + machineHrsToppedUp - totalHrs

    val grossGold = sumOf(logs, "gold_g")
    val netSaleableGold = grossGold * (1 - inputs.number("landowner_share"))

    // Operating costs exclude Loan Return: loans only touch cash, not profit
    val totalCosts = txs.filter { it.text("type") == "expense" && it.text("category") != "Profit Share" && it.text("category") != "Loan Return" }
        .sum { it.number("amount") }
    val profitSharePaid = txs.filter { it.expense("Profit Share") }.sum { it.number("amount") }
    val loanReturns = txs.filter { it.expense("Loan Return") }.sum { it.number("amount") }
    val totalCredits = txs.filter { it.text("type") == "credit" }.sum { it.number("amount") }

    // Actual gold sales (cash received + grams sold)
    private val goldSales = txs.filter { it.text("type") == "credit" && it.text("category") == "Gold Sale" }
    val goldSold = sumOf(goldSales, "gold_grams_sold")
    val goldSaleRevenue = goldSales.sum { it.number("amount") }
    val goldOnHand = max(0.0, netSaleableGold - goldSold)

    val profit = goldSaleRevenue - totalCosts - profitSharePaid

    // Cash: all credits in (incl. loans) minus operating costs, loan repayments, and profit share
    val cashOnHand = inputs.number("opening_cash") + totalCredits - totalCosts - loanReturns - profitSharePaid
    val costPerGram = if (netSaleableGold > 0) totalCosts / netSaleableGold else 0.0
    val avgGperHr = if (totalHrs > 0) grossGold / totalHrs else 0.0

    private val lowCash = cashOnHand < inputs.number("target_cash_reserve")
    val reasons = buildList {
        if (lowCash) add("Cash")
        if (fuelRemainingBarrels < 2) add("Fuel")
        if (machineHrsRemaining < 100) add("Machine Hrs")
        if (profit < 0) add("Profit")
    }
    val status = when {
        fuelRemainingBarrels < 1 || machineHrsRemaining < 50 || profit < 0 -> "critical"
        fuelRemainingBarrels < 2 || machineHrsRemaining < 100 || lowCash -> "caution"
        else -> "healthy"
    }

    val logCount = logs.size
    val txCount = txs.count { !it.truthy("reset") }
}

data class Snap(
    val weekEnd: String,
    val status: String,
    val reasons: List<String>,
    val fuelRemainingBarrels: Double,
    val machineHrsRemaining: Double,
    val grossGold: Double,
    val netSaleableGold: Double,
    val goldSold: Double,
    val goldOnHand: Double,
    val cleaningHrs: Double,
    val prepHrs: Double,
    val totalHrs: Double,
    val avgGperHr: Double,
    val goldSaleRevenue: Double,
    val totalCosts: Double,
    val profitSharePaid: Double,
    val profit: Double,
    val costPerGram: Double,
    val cashOnHand: Double,
    val logCount: Int,
    val txCount: Int,
)

/** The figures at the end of a week, counting everything dated up to 6 days after `selectedWeek`. */
fun weeklySnap(inputs: Row?, logs: List<Row>, transactions: List<Row>, selectedWeek: String?): Snap? {
    if (inputs == null || selectedWeek.isNullOrEmpty()) return null
    val weekEnd = addDays(selectedWeek, 6)
    val t = Totals(inputs, logs.filter { it.dateUpTo(weekEnd) }, transactions.filter { it.dateUpTo(weekEnd) })
    return Snap(
        weekEnd = weekEnd, status = t.status, reasons = t.reasons,
        fuelRemainingBarrels = t.fuelRemainingBarrels, machineHrsRemaining = t.machineHrsRemaining,
        grossGold = t.grossGold, netSaleableGold = t.netSaleableGold, goldSold = t.goldSold, goldOnHand = t.goldOnHand,
        cleaningHrs = t.cleaningHrs, prepHrs = t.prepHrs, totalHrs = t.totalHrs, avgGperHr = t.avgGperHr,
        goldSaleRevenue = t.goldSaleRevenue, totalCosts = t.totalCosts, profitSharePaid = t.profitSharePaid,
        profit = t.profit, costPerGram = t.costPerGram, cashOnHand = t.cashOnHand,
        logCount = t.logCount, txCount = t.txCount,
    )
}

data class DashboardSnap(
    val latestLogDate: String?,
    val grossGold: Double,
    val netSaleableGold: Double,
    val goldSold: Double,
    val goldOnHand: Double,
    val goldSaleRevenue: Double,
    val totalCosts: Double,
    val profitSharePaid: Double,
    val profit: Double,
    val costPerGram: Double,
    val cashOnHand: Double,
    val fuelRemainingBarrels: Double,
    val machineHrsRemaining: Double,
    val fuelRunwayDays: Double?,
    val machineRunwayDays: Double?,
    val wcRunway: Double?,
    val totalHrs: Double,
    val cleaningHrs: Double,
    val prepHrs: Double,
    val avgGperHr: Double,
    val status: String,
    val reasons: List<String>,
    val logCount: Int,
    val txCount: Int,
)

/** The alluvial Dashboard: everything recorded so far, with days left from the last 7 daily logs. */
fun dashboardSnap(inputs: Row?, logs: List<Row>, transactions: List<Row>): DashboardSnap? {
    if (inputs == null) return null
    val t = Totals(inputs, logs, transactions)

    val last7 = logs.take(7)
    // Added in the website's order: each log's cleaning hours, then its prep hours.
    var last7Hrs = 0.0
    for (l in last7) last7Hrs = last7Hrs + l.num0("cleaning_hrs") + l.num0("prep_hrs")
    val last7Fuel = if (last7.isNotEmpty()) sumOf(last7, "fuel_received_barrels") / min(last7.size, 7) else 0.0
    val avgDailyHrs = if (last7.isNotEmpty()) last7Hrs / min(last7.size, 7) else 0.0
    val fuelRunwayDays = if (last7Fuel > 0) t.fuelRemainingBarrels / last7Fuel else null
    val machineRunwayDays = if (avgDailyHrs > 0) t.machineHrsRemaining / avgDailyHrs else null
    val wcRunway = if (fuelRunwayDays != null && machineRunwayDays != null) min(fuelRunwayDays, machineRunwayDays) else fuelRunwayDays ?: machineRunwayDays

    return DashboardSnap(
        latestLogDate = logs.firstOrNull()?.date,
        grossGold = t.grossGold, netSaleableGold = t.netSaleableGold, goldSold = t.goldSold, goldOnHand = t.goldOnHand,
        goldSaleRevenue = t.goldSaleRevenue, totalCosts = t.totalCosts, profitSharePaid = t.profitSharePaid,
        profit = t.profit, costPerGram = t.costPerGram, cashOnHand = t.cashOnHand,
        fuelRemainingBarrels = t.fuelRemainingBarrels, machineHrsRemaining = t.machineHrsRemaining,
        fuelRunwayDays = fuelRunwayDays, machineRunwayDays = machineRunwayDays, wcRunway = wcRunway,
        totalHrs = t.totalHrs, cleaningHrs = t.cleaningHrs, prepHrs = t.prepHrs, avgGperHr = t.avgGperHr,
        status = t.status, reasons = t.reasons, logCount = t.logCount, txCount = t.txCount,
    )
}

// ---------------------------------------------------------------------------------------------
// Primary sites: pits and shafts, sacks, milling results, excavator
// ---------------------------------------------------------------------------------------------

/** Sites without a type are alluvial. */
fun isPrimarySite(site: Row?): Boolean = site?.text("site_type") == "primary"

data class Phase(val phase: String, val from: String)

/**
 * The exploration/production switches of a pit or shaft, oldest first. Older rows that only
 * have production_from count as one switch to production on that date.
 */
fun phaseHistory(shaft: Row?): List<Phase> {
    val h = (shaft?.get("phase_history") as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    if (h.isNotEmpty()) return h.map { Phase(it.text("phase") ?: "", it.text("from") ?: "") }.sortedWith { a, b -> a.from.compareTo(b.from) }
    return if (shaft != null && shaft.truthy("production_from")) listOf(Phase("production", shaft.text("production_from") ?: "")) else emptyList()
}

/** A result has the phase its pit or shaft was in on the result's date. */
fun resultPhase(shaft: Row?, date: String?): String =
    phaseHistory(shaft).fold("exploration") { p, c -> if (date != null && date >= c.from) c.phase else p }

val VEIN_STATES = listOf("found", "lost", "not_reached")

data class PitProgress(val depth: Double?, val vein: String?, val lostSince: String?)

/** Latest depth and vein from the daily entries, and since when the vein has been lost. */
fun pitProgress(shaftId: String, sackCounts: List<Row>): PitProgress {
    val own = sackCounts.filter { it.text("shaft_id") == shaftId }.sortedWith(byNewest)
    val withDepth = own.find { !it.isBlank("depth_m") }
    val withVein = own.find { it.truthy("vein") }
    val lastFound = own.find { it.text("vein") == "found" }
    val lostSince = if (withVein?.text("vein") == "lost") {
        own.filter { c -> c.text("vein") == "lost" && (lastFound == null || (c.date ?: "") > (lastFound.date ?: "")) }.mapNotNull { it.date }.minOrNull()
    } else null
    return PitProgress(withDepth?.number("depth_m"), withVein?.text("vein"), lostSince)
}

val EXCAVATOR_FIELDS = listOf("exploration_hrs", "production_hrs", "idle_hrs", "excavator_fuel_barrels", "mill_fuel_barrels")

data class ShaftStats(
    val shaft: Row,
    val dug: Double,
    val milled: Double,
    val waiting: Double,
    val gold: Double,
    val gPerSack: Double?,
    val last3Gps: Double,
    val ready: Boolean,
)

/** Sacks, gold and readiness for production, per pit or shaft. */
fun shaftStats(shafts: List<Row>, sackCounts: List<Row>, results: List<Row>, cutoff: Double): List<ShaftStats> = shafts.map { s ->
    val own = results.filter { it.text("shaft_id") == s.id }
    val dug = sumOf(sackCounts.filter { it.text("shaft_id") == s.id }, "sacks")
    val milled = sumOf(own, "sacks_milled")
    val gold = sumOf(own, "gold_g")
    // Readiness looks at the last 3 results, so one lucky sack doesn't decide it.
    val last3 = own.sortedWith(byNewest).take(3)
    val last3Sacks = sumOf(last3, "sacks_milled")
    val last3Gps = if (last3Sacks > 0) sumOf(last3, "gold_g") / last3Sacks else 0.0
    ShaftStats(
        shaft = s, dug = dug, milled = milled, waiting = dug - milled, gold = gold,
        gPerSack = if (milled > 0) gold / milled else null,
        last3Gps = last3Gps,
        ready = resultPhase(s, todayISO()) == "exploration" && !s.truthy("closed_on") && last3.size == 3 && last3Gps >= cutoff,
    )
}

data class SourceTotals(val count: Int, val dug: Double, val milled: Double, val gold: Double)

data class PrimarySnap(
    val snap: Snap,
    val status: String,
    val reasons: List<String>,
    val excavatorOn: Boolean,
    val lastEntryDate: String,
    val landownerGold: Double,
    val explorationGold: Double,
    val productionGold: Double,
    val sacksDug: Double,
    val sacksMilled: Double,
    val sacksWaiting: Double,
    val gPerSack: Double,
    val gPerTonne: Double,
    val costPerSack: Double,
    val perShaft: List<ShaftStats>,
    val pits: SourceTotals,
    val handDug: SourceTotals,
    val explorationHrs: Double,
    val productionHrs: Double,
    val idleHrs: Double,
    val fuelRunwayDays: Double?,
    val machineRunwayDays: Double?,
)

fun primarySnap(
    inputs: Row?, shafts: List<Row>, sackCounts: List<Row>, results: List<Row>, excavatorLogs: List<Row>, transactions: List<Row>,
): PrimarySnap? {
    if (inputs == null) return null
    val excavatorOn = inputs.truthy("excavator_on")

    // Gold, money, fuel and machine hours come from weeklySnap, the formulas the alluvial sites use.
    // Milling results carry the gold; excavator days carry the hours and fuel used, in the fields weeklySnap reads.
    val rows = results.map { r -> JsonObject(mapOf("date" to (r["date"] ?: JsonNull), "gold_g" to (r["gold_g"] ?: JsonNull))) } +
        excavatorLogs.map { l ->
            JsonObject(mapOf(
                "date" to (l["date"] ?: JsonNull), "cleaning_hrs" to (l["exploration_hrs"] ?: JsonNull),
                "prep_hrs" to (l["production_hrs"] ?: JsonNull), "idle_hrs" to (l["idle_hrs"] ?: JsonNull),
                "fuel_received_barrels" to num(l.num0("excavator_fuel_barrels") + l.num0("mill_fuel_barrels")),
            ))
        }
    fun latest(list: List<Row>): String = list.mapNotNull { it.date }.filter { it.isNotEmpty() }.fold("") { a, b -> if (a > b) a else b }
    val lastEntryDate = latest(rows + sackCounts)
    // weeklySnap counts everything dated up to 6 days after the date it gets, so the latest date counts it all.
    val snap = weeklySnap(inputs, rows, transactions, latest(rows + sackCounts + transactions).ifEmpty { todayISO() })!!

    val perShaft = shaftStats(shafts, sackCounts, results, inputs.number("cutoff_g_per_sack"))
    val shaftById = shafts.associateBy { it.id }
    var explorationGold = 0.0
    var productionGold = 0.0
    results.forEach { r ->
        if (resultPhase(shaftById[r.text("shaft_id")], r.date) == "production") productionGold += r.num0("gold_g")
        else explorationGold += r.num0("gold_g")
    }
    fun source(kind: String): SourceTotals {
        val list = perShaft.filter { it.shaft.text("kind") == kind }
        return SourceTotals(list.size, list.fold(0.0) { s, p -> s + p.dug }, list.fold(0.0) { s, p -> s + p.milled }, list.fold(0.0) { s, p -> s + p.gold })
    }

    val sacksDug = sumOf(sackCounts, "sacks")
    val sacksMilled = sumOf(results, "sacks_milled")
    val gPerSack = if (sacksMilled > 0) snap.grossGold / sacksMilled else 0.0
    val sackTonnes = inputs.number("sack_kg") / 1000

    // Days left use the last 7 excavator days, as the alluvial Dashboard does with its logs.
    class Day(var fuel: Double = 0.0, var hrs: Double = 0.0)
    val perDay = HashMap<String, Day>()
    excavatorLogs.forEach { l ->
        val d = perDay.getOrPut(l.date ?: "") { Day() }
        d.fuel += l.num0("excavator_fuel_barrels") + l.num0("mill_fuel_barrels")
        d.hrs += l.num0("exploration_hrs") + l.num0("production_hrs")
    }
    val last7 = perDay.keys.sortedDescending().take(7).map { perDay.getValue(it) }
    val avgDailyFuel = if (last7.isNotEmpty()) last7.fold(0.0) { s, d -> s + d.fuel } / last7.size else 0.0
    val avgDailyHrs = if (last7.isNotEmpty()) last7.fold(0.0) { s, d -> s + d.hrs } / last7.size else 0.0

    // Without an excavator there is no fuel or machine-hour stock to watch: cash and profit only.
    var status = snap.status
    var reasons = snap.reasons
    if (!excavatorOn) {
        val lowCash = snap.cashOnHand < inputs.number("target_cash_reserve")
        reasons = buildList {
            if (lowCash) add("Cash")
            if (snap.profit < 0) add("Profit")
        }
        status = if (snap.profit < 0) "critical" else if (lowCash) "caution" else "healthy"
    }

    return PrimarySnap(
        snap = snap, status = status, reasons = reasons, excavatorOn = excavatorOn, lastEntryDate = lastEntryDate,
        landownerGold = snap.grossGold - snap.netSaleableGold,
        explorationGold = explorationGold, productionGold = productionGold,
        sacksDug = sacksDug, sacksMilled = sacksMilled, sacksWaiting = sacksDug - sacksMilled,
        gPerSack = gPerSack, gPerTonne = if (sackTonnes > 0) gPerSack / sackTonnes else 0.0,
        costPerSack = if (sacksMilled > 0) snap.totalCosts / sacksMilled else 0.0,
        perShaft = perShaft, pits = source("pit"), handDug = source("shaft"),
        explorationHrs = sumOf(excavatorLogs, "exploration_hrs"),
        productionHrs = sumOf(excavatorLogs, "production_hrs"),
        idleHrs = sumOf(excavatorLogs, "idle_hrs"),
        fuelRunwayDays = if (avgDailyFuel > 0) snap.fuelRemainingBarrels / avgDailyFuel else null,
        machineRunwayDays = if (avgDailyHrs > 0) snap.machineHrsRemaining / avgDailyHrs else null,
    )
}

// ---------------------------------------------------------------------------------------------
// Balance resets
// ---------------------------------------------------------------------------------------------

/** What the balances were at a moment: the three figures a reset can change. */
data class Balances(val fuelRemainingBarrels: Double, val machineHrsRemaining: Double, val cashOnHand: Double)

val Snap.balances get() = Balances(fuelRemainingBarrels, machineHrsRemaining, cashOnHand)

data class Gap(val from: Double, val to: Double)

data class ResetGaps(val reset: Row, val fuel: Gap?, val hrs: Gap?, val cash: Gap?)

data class WithResets(val transactions: List<Row>, val gaps: List<ResetGaps>)

private fun isSet(v: JsonElement?): Boolean =
    !(v == null || v is JsonNull || (v is JsonPrimitive && v.isString && v.content.isEmpty())) && Js.number(v).isFinite()

/**
 * Balance resets: fuel, machine hours or cash counted on site by the super admin on a date.
 * Each reset adds statement rows dated that day (marked reset: true) that move the calculated
 * balance to the counted figure, so every total after it counts on from the real number.
 * They cost nothing and are not gold sales, so profit and production stay as recorded.
 * balanceAt(transactions, date) gives the balances at the end of `date` from those transactions.
 */
fun withResets(transactions: List<Row>, resets: List<Row>, balanceAt: (List<Row>, String) -> Balances): WithResets {
    val ordered = resets.sortedWith { a, b ->
        val x = a.date ?: ""
        val y = b.date ?: ""
        if (x != y) (if (x < y) -1 else 1) else Js.localeCompare.compare(a.text("created_at") ?: "", b.text("created_at") ?: "")
    }
    var rows = transactions
    val gaps = mutableListOf<ResetGaps>()
    for (r in ordered) {
        val date = r.date ?: ""
        val now = balanceAt(rows.filter { it.dateUpTo(date) }, date)
        var fuel: Gap? = null
        var hrs: Gap? = null
        var cash: Gap? = null
        val added = mutableListOf<Row>()
        if (isSet(r["fuel_barrels"])) {
            fuel = Gap(now.fuelRemainingBarrels, r.number("fuel_barrels"))
            added += rowOf("type" to "expense", "category" to "Fuel", "amount" to 0, "fuel_barrels_topped_up" to fuel.to - fuel.from)
        }
        if (isSet(r["machine_hrs"])) {
            hrs = Gap(now.machineHrsRemaining, r.number("machine_hrs"))
            added += rowOf("type" to "expense", "category" to "Machine Rental", "amount" to 0, "machine_hrs_topped_up" to hrs.to - hrs.from)
        }
        if (isSet(r["cash_etb"])) {
            cash = Gap(now.cashOnHand, r.number("cash_etb"))
            added += rowOf("type" to "credit", "category" to "Balance Reset", "amount" to cash.to - cash.from)
        }
        rows = rows + added.map { x ->
            x + rowOf("id" to "reset-${Js.string(r["id"])}-${x.text("category")}", "site_id" to (r["site_id"] ?: JsonNull),
                "date" to (r["date"] ?: JsonNull), "created_at" to (r["created_at"] ?: JsonNull), "reset" to true)
        }
        gaps += ResetGaps(r, fuel, hrs, cash)
    }
    return WithResets(rows, gaps)
}

/** The balances of the open site, with every balance reset counted in. */
class SiteBalance(val transactions: List<Row>, val gaps: List<ResetGaps>, val at: (String) -> Balances?)

fun siteBalance(
    site: Row?, inputs: Row?, logs: List<Row>, transactions: List<Row>, resets: List<Row>?,
    shafts: List<Row>, millingResults: List<Row>, excavatorLogs: List<Row>,
): SiteBalance {
    if (site == null || inputs == null) return SiteBalance(transactions, emptyList()) { null }
    fun upTo(rows: List<Row>, d: String) = rows.filter { it.dateUpTo(d) }
    val balanceAt: (List<Row>, String) -> Balances = if (isPrimarySite(site)) {
        { txs, d -> primarySnap(inputs, shafts, emptyList(), upTo(millingResults, d), upTo(excavatorLogs, d), txs)!!.snap.balances }
    } else {
        { txs, d -> weeklySnap(inputs, upTo(logs, d), txs, weekStart(d))!!.balances }
    }
    val r = withResets(transactions, resets ?: emptyList(), balanceAt)
    return SiteBalance(r.transactions, r.gaps) { d -> balanceAt(upTo(r.transactions, d), d) }
}

// ---------------------------------------------------------------------------------------------
// Who may do what, and the lists the forms offer
// ---------------------------------------------------------------------------------------------

/** Who may add pits, shafts, sacks, results and excavator days (the database checks the same). */
fun canAddPrimary(profile: Row?): Boolean = profile?.text("role").let { it == "super_admin" || it == "site_manager" }

/** The super admin can change any entry; a site manager only the entries they made (same rule as the database). */
fun canEditPrimary(profile: Row, row: Row): Boolean =
    profile.text("role") == "super_admin" || (profile.text("role") == "site_manager" && Js.same(row["logged_by"], profile["id"]))

val CATEGORIES = listOf(
    "Fuel", "Machine Rental", "Crew Salaries", "Accommodation & Food",
    "Vehicle / Site Support", "Transport", "Maintenance",
    "Government", "Royalty", "Commission", "Medical",
    "Utilities", "Asset Purchase", "Loan Return",
    "Other", "Profit Share",
)

val CREDIT_CATEGORIES = listOf("Gold Sale", "Loan", "Investment", "Other Income")

val PRIMARY_CATEGORIES = listOf(
    "Labour (Diggers & Haulers)", "Mill Fuel", "Mill Parts & Maintenance", "Mill Operators",
    "Sacks & Tools", "Timber & Shaft Support", "Accommodation & Food", "Transport", "Water",
    "Security", "Government", "Royalty", "Medical", "Asset Purchase", "Loan Return",
    "Other", "Profit Share",
)

/**
 * With the excavator on, all fuel is bought as Fuel (one stock for the excavator and the mill)
 * and machine hours as Machine Rental, the same categories the alluvial sites use.
 */
fun primaryCategories(excavatorOn: Boolean): List<String> =
    if (excavatorOn) listOf("Fuel", "Machine Rental") + PRIMARY_CATEGORIES.filter { it != "Mill Fuel" } else PRIMARY_CATEGORIES

/** The map link of a pit or shaft: its GPS point, else the link typed in. */
fun mapUrl(s: Row): String? =
    if (!s.isBlank("latitude") && !s.isBlank("longitude")) "https://www.google.com/maps?q=${Js.string(s["latitude"])},${Js.string(s["longitude"])}"
    else s.text("map_link")?.ifEmpty { null }
