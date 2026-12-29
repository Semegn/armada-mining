package com.armadamining.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

fun fmtETB(n: Double?): String = if (n == null || n.isNaN()) "—" else Js.formatNumber(n, 0)

fun fmtNum(n: Double?, d: Int = 1): String = if (n == null || n.isNaN()) "—" else Js.formatNumber(n, d, d)

/** Fuel is counted in whole barrels; show a decimal only when part-barrels were entered. */
fun fmtBarrels(n: Double?): String {
    if (n == null || n.isNaN()) return "—"
    val tenths = Js.round(n * 10) / 10
    return fmtNum(n, if (!tenths.isInfinite() && tenths == Math.floor(tenths)) 0 else 1)
}

/** For values straight from a record: missing and null show as a dash. */
fun fmtETB(v: JsonElement?): String = fmtETB(orNull(v))
fun fmtNum(v: JsonElement?, d: Int = 1): String = fmtNum(orNull(v), d)

private fun orNull(v: JsonElement?): Double? = if (v == null || v is JsonNull) null else Js.number(v)
