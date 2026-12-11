package com.homeflix.tv.data.remote.dto

import java.util.Calendar
import java.util.Date
import java.util.TimeZone

/**
 * Lenient parsing for dates the server sends.
 *
 * The server writes Go times ("2026-03-14T00:00:00Z", sometimes with fractional
 * seconds or a "+06:00" offset) and plain days ("2026-03-14"). A single fixed
 * pattern rejected most of these, so release dates came through empty and
 * titles of the same year could not be ordered by when they came out.
 * Go's zero time ("0001-01-01T00:00:00Z") means "no date" and gives null.
 */
object ApiDates {
    private val UTC: TimeZone = TimeZone.getTimeZone("UTC")
    private val DATE_TIME = Regex("""^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2}):(\d{2})(?:\.\d+)?\s*(Z|[+-]\d{2}:?\d{2})?""")
    private val DATE_ONLY = Regex("""^(\d{4})-(\d{2})-(\d{2})""")

    /** Earliest year taken as a real date. */
    private const val MIN_YEAR = 1900

    fun parse(value: String?): Date? {
        val s = value?.trim().orEmpty()
        if (s.isEmpty()) return null
        DATE_TIME.find(s)?.let { m ->
            val v = m.groupValues
            val millis = utcMillis(v[1].toInt(), v[2].toInt(), v[3].toInt(), v[4].toInt(), v[5].toInt(), v[6].toInt())
                ?: return null
            return Date(millis - offsetMillis(v[7]))
        }
        DATE_ONLY.find(s)?.let { m ->
            val v = m.groupValues
            return utcMillis(v[1].toInt(), v[2].toInt(), v[3].toInt(), 0, 0, 0)?.let { Date(it) }
        }
        return null
    }

    /** The UTC calendar year of [date]. */
    fun yearOf(date: Date): Int = Calendar.getInstance(UTC).apply { time = date }.get(Calendar.YEAR)

    private fun utcMillis(y: Int, mo: Int, d: Int, h: Int, mi: Int, sec: Int): Long? {
        if (y < MIN_YEAR || mo !in 1..12 || d !in 1..31 || h !in 0..23 || mi !in 0..59 || sec !in 0..60) return null
        return Calendar.getInstance(UTC).apply {
            clear()
            set(y, mo - 1, d, h, mi, sec)
        }.timeInMillis
    }

    /** "Z", "+06:00", "-0530" → offset from UTC in milliseconds. */
    private fun offsetMillis(zone: String): Long {
        if (zone.isEmpty() || zone == "Z") return 0L
        val sign = if (zone[0] == '-') -1 else 1
        val digits = zone.substring(1).replace(":", "")
        val hours = digits.take(2).toIntOrNull() ?: return 0L
        val minutes = digits.drop(2).toIntOrNull() ?: 0
        return sign * (hours * 60L + minutes) * 60_000L
    }
}
