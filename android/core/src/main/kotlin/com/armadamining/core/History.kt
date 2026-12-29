package com.armadamining.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Change History: what each entry says about an added, changed or deleted record.

const val HISTORY_PAGE_SIZE = 50

/** Fields shown per table, in display order, with their text keys. */
val HISTORY_FIELDS: Map<String, List<Pair<String, String>>> = mapOf(
    "balance_resets" to listOf("date" to "reset.date") + listOf("fuel_barrels", "machine_hrs", "cash_etb", "reason").map { it to "hist.f.$it" },
    "daily_logs" to listOf(
        "date" to "daily.date", "gold_g" to "daily.goldProduced", "cleaning_hrs" to "daily.cleaningHours",
        "prep_hrs" to "daily.prepHours", "idle_hrs" to "daily.idleHours",
        "fuel_received_barrels" to "daily.fuelReceived", "notes" to "daily.notes",
    ),
    "transactions" to listOf(
        "date" to "tx.date", "type" to "tx.type", "category" to "tx.category", "amount" to "tx.amount",
        "gold_grams_sold" to "tx.gramsSold", "fuel_barrels_topped_up" to "tx.barrelsReceived",
        "machine_hrs_topped_up" to "tx.hrsAdded", "paid_by" to "tx.paidBy", "notes" to "tx.notes",
    ),
    "inputs" to listOf(
        "gold_price", "fuel_price", "rental_rate", "royalty_rate", "landowner_share",
        "target_cash_reserve", "efficiency_threshold", "opening_cash", "machine_hrs_opening",
        "fuel_barrels_opening", "fuel_per_barrel", "cleaning_fuel_rate", "prep_fuel_rate",
        "sack_kg", "cutoff_g_per_sack", "excavator_on",
    ).map { it to "hist.f.$it" },
    "shafts" to listOf(
        "name" to "shafts.name", "kind" to "shafts.kind", "opened_on" to "shafts.openedOn",
        "production_from" to "shafts.productionFrom", "phase_history" to "shafts.phaseHistory", "closed_on" to "shafts.closedOn",
        "latitude" to "shafts.latitude", "longitude" to "shafts.longitude", "map_link" to "shafts.mapLink", "notes" to "shafts.notes",
    ),
    "sack_counts" to listOf(
        "date" to "sacks.date", "shaft_id" to "sacks.shaft", "sacks" to "sacks.sacks", "depth_m" to "sacks.depth",
        "vein" to "sacks.vein", "notes" to "sacks.notes",
    ),
    "shaft_samples" to listOf(
        "date" to "samples.date", "shaft_id" to "sacks.shaft", "depth_m" to "samples.depth", "sample_type" to "samples.type",
        "visible_gold" to "samples.visibleGold", "description" to "samples.description", "photo_paths" to "samples.photos",
    ),
    "milling_results" to listOf(
        "date" to "results.date", "shaft_id" to "results.shaft", "sacks_milled" to "results.sacksMilled",
        "gold_g" to "results.gold", "notes" to "results.notes",
    ),
    "excavator_logs" to listOf(
        "date" to "exc.date", "exploration_hrs" to "exc.exploration", "production_hrs" to "exc.production",
        "idle_hrs" to "exc.idle", "excavator_fuel_barrels" to "exc.fuelExcavator", "mill_fuel_barrels" to "exc.fuelMill",
        "notes" to "exc.notes",
    ),
)

/** Already in the entry's title line, so not repeated for added or deleted records. */
val HISTORY_TITLE_FIELDS: Map<String, List<String>> = mapOf(
    "daily_logs" to listOf("date"), "transactions" to listOf("date", "category", "amount"),
    "shafts" to listOf("name"), "sack_counts" to listOf("date", "shaft_id"), "shaft_samples" to listOf("date", "shaft_id"),
    "milling_results" to listOf("date", "shaft_id"), "excavator_logs" to listOf("date"),
    "balance_resets" to listOf("date"),
)

/** Bookkeeping columns that change on every save and mean nothing to readers. */
val HISTORY_IGNORED_FIELDS: Set<String> = linkedSetOf(
    "id", "site_id", "created_at", "updated_at", "synced_at", "created_offline",
    "logged_by", "entered_by", "updated_by", "week_start", "created_by",
)

class HistoryText(val title: String, val lines: List<String>, val who: String, val action: String)

private fun isEmptyValue(v: JsonElement?) = v == null || v is JsonNull || (v is JsonPrimitive && v.isString && v.content.isEmpty())

private fun isNumber(v: JsonElement?) = v is JsonPrimitive && v !is JsonNull && !v.isString && v.content != "true" && v.content != "false"

fun fmtHistoryValue(v: JsonElement?): String = when {
    isEmptyValue(v) -> "—"
    isNumber(v) -> Js.formatNumber(Js.number(v), 4)
    v is JsonObject || v is JsonArray -> Js.stringify(v)!!
    else -> Js.string(v)
}

/** `t` gives the text for a key in the chosen language. */
fun historyText(entry: Row, shaftNames: Map<String, String>, t: (String) -> String): HistoryText {
    val table = entry.text("table_name") ?: ""
    val before = entry["old_data"] as? JsonObject ?: JsonObject(emptyMap())
    val after = entry["new_data"] as? JsonObject ?: JsonObject(emptyMap())
    val row = if (entry.truthy("new_data")) after else before
    val fields = HISTORY_FIELDS[table] ?: emptyList()

    fun labelOf(key: String) = fields.find { it.first == key }?.let { t(it.second) } ?: key
    fun valueOf(key: String, v: JsonElement?): String {
        val text = (v as? JsonPrimitive)?.takeIf { it.isString }?.content
        return when {
            key == "shaft_id" && !shaftNames[Js.string(v)].isNullOrEmpty() -> shaftNames.getValue(Js.string(v))
            key == "kind" && (text == "pit" || text == "shaft") -> t("shafts.$text")
            (key == "excavator_on" || key == "visible_gold") && v is JsonPrimitive && !v.isString && (v.content == "true" || v.content == "false") ->
                t(if (v.content == "true") "common.yes" else "common.no")
            key == "vein" && text in VEIN_STATES -> t("vein.$text")
            key == "sample_type" && Js.truthy(v) -> t("samples.${Js.string(v)}")
            key == "photo_paths" && v is JsonArray -> "${v.size}"
            key == "phase_history" && v is JsonArray ->
                v.joinToString(", ") { h -> "${t("phase.${Js.string((h as? JsonObject)?.get("phase"))}")} ${Js.string((h as? JsonObject)?.get("from"))}" }.ifEmpty { "—" }
            key == "type" && (text == "expense" || text == "credit") -> t("tx.$text")
            else -> fmtHistoryValue(v)
        }
    }

    val action = entry.text("action")
    val lines = if (action == "update") {
        val known = fields.map { it.first }
        val extra = (before + after).keys.filter { it !in known && it !in HISTORY_IGNORED_FIELDS }
        (known + extra).filter { Js.stringify(before[it]) != Js.stringify(after[it]) }
            .map { "${labelOf(it)}: ${valueOf(it, before[it])} → ${valueOf(it, after[it])}" }
    } else {
        val inTitle = HISTORY_TITLE_FIELDS[table] ?: emptyList()
        fields.map { it.first }
            .filter { it !in inTitle && !isEmptyValue(row[it]) && !(isNumber(row[it]) && Js.number(row[it]) == 0.0) }
            .map { "${labelOf(it)}: ${valueOf(it, row[it])}" }
    }

    fun orDash(key: String) = if (row.truthy(key)) Js.string(row[key]) else "—"
    val title = when (table) {
        "daily_logs" -> "${t("hist.dailyLog")} · ${orDash("date")}"
        "transactions" -> "${t("hist.transaction")} · ${orDash("date")} · ${orDash("category")} · ${fmtETB(row.number("amount"))} ETB"
        "inputs" -> t("hist.inputs")
        "shafts" -> "${t("hist.shaft")} · ${orDash("name")}"
        "sack_counts" -> "${t("hist.sackCount")} · ${orDash("date")} · ${valueOf("shaft_id", row["shaft_id"])}"
        "milling_results" -> "${t("hist.millingResult")} · ${orDash("date")} · ${valueOf("shaft_id", row["shaft_id"])}"
        "shaft_samples" -> "${t("hist.sample")} · ${orDash("date")} · ${valueOf("shaft_id", row["shaft_id"])}"
        "excavator_logs" -> "${t("hist.excavatorDay")} · ${orDash("date")}"
        "balance_resets" -> "${t("hist.balanceReset")} · ${orDash("date")}"
        else -> table
    }
    return HistoryText(
        title = title, lines = lines,
        who = if (entry.truthy("changed_by")) entry.text("changed_by_name")?.ifEmpty { null } ?: t("hist.unknownUser") else t("hist.system"),
        action = when (action) { "insert" -> "hist.added"; "delete" -> "hist.deleted"; else -> "hist.changed" },
    )
}

/** Each photo is stored with a small preview beside it (photo.jpg → photo.thumb.jpg). */
fun thumbPath(path: String): String = if (path.endsWith(".jpg")) path.dropLast(4) + ".thumb.jpg" else path

fun withThumbs(paths: List<String>): List<String> = paths.flatMap { listOf(it, thumbPath(it)) }

/** The version of the Telegram bot this app expects; an older deployed bot shows a warning. */
const val TELEGRAM_BOT_VERSION = "7638b1d94b"
