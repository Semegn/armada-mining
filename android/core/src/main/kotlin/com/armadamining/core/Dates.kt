package com.armadamining.core

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Thrown where JavaScript throws "Invalid time value". */
class InvalidDateException : RuntimeException("Invalid time value")

/** The clock and time zone, replaceable in tests. */
object Clock {
    var now: () -> Long = System::currentTimeMillis
    var zone: () -> ZoneId = ZoneId::systemDefault
}

private fun utcDate(ms: Long): String = Instant.ofEpochMilli(ms).atOffset(ZoneOffset.UTC).toLocalDate().toString()

private fun parseDate(date: String): LocalDate? =
    try { LocalDate.parse(date) } catch (_: DateTimeException) { null }

/** Today's date in UTC, as the website has it. */
fun todayISO(): String = utcDate(Clock.now())

/** new Date().toISOString() */
fun nowISO(): String = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC).format(Instant.ofEpochMilli(Clock.now()))

fun daysAgo(n: Int): String = utcDate(Clock.now() - n * 86400000L)

/**
 * Monday of the week a date is in. The website reads the date as midnight UTC, moves it in the
 * phone's own time zone and takes the UTC date of the result, so this does the same.
 */
fun weekStart(date: String): String {
    val zone = Clock.zone()
    val start = parseDate(date)?.atStartOfDay(ZoneOffset.UTC)?.toInstant() ?: throw InvalidDateException()
    val local = start.atZone(zone).toLocalDateTime()
    val day = local.dayOfWeek.value % 7 // Sunday is 0
    val monday = local.plusDays((-day + if (day == 0) -6 else 1).toLong())
    return utcDate(monday.atZone(zone).toInstant().toEpochMilli())
}

fun addDays(date: String, days: Int): String =
    (parseDate(date) ?: throw InvalidDateException()).plusDays(days.toLong()).toString()

/** Whole days from one date to another. */
fun daysBetween(from: String, to: String): Double {
    val a = parseDate(from) ?: return Double.NaN
    val b = parseDate(to) ?: return Double.NaN
    return (b.toEpochDay() - a.toEpochDay()).toDouble()
}

val MONTH_NAMES = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
val DAY_NAMES = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

/** The rows of the month calendar: full weeks from Monday to Sunday. Months count from 0. */
fun calendarWeeks(year: Int, month: Int): List<List<String>> {
    val first = LocalDate.of(year, month + 1, 1)
    val last = first.plusMonths(1).minusDays(1)
    val start = first.minusDays((first.dayOfWeek.value - 1).toLong())
    val end = last.plusDays((7 - last.dayOfWeek.value).toLong())
    return generateSequence(start) { it.plusWeeks(1) }.takeWhile { it <= end }
        .map { monday -> (0L..6L).map { monday.plusDays(it).toString() } }.toList()
}
