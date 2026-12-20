package dev.axtell.kimaiwidget.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DateTimeParseException
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Pure time helpers: parsing Kimai dates, week boundaries, duration text. No Android imports. */
object TimeMath {

    /** Kimai sends "2026-12-14T09:00:00+0000"; accept "+00:00" and "Z" too. */
    private val KIMAI_IN: DateTimeFormatter = DateTimeFormatterBuilder()
        .appendPattern("yyyy-MM-dd'T'HH:mm:ss")
        .optionalStart().appendFraction(java.time.temporal.ChronoField.NANO_OF_SECOND, 0, 9, true).optionalEnd()
        .optionalStart().appendOffset("+HH:MM", "Z").optionalEnd()
        .optionalStart().appendOffset("+HHMM", "Z").optionalEnd()
        .toFormatter(Locale.ROOT)

    /** Kimai's query format: an HTML5 local date-time, read in the user's Kimai timezone. */
    private val KIMAI_OUT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT)

    /** Parses a Kimai timestamp to epoch milliseconds; null if it is not one. */
    fun parseKimai(s: String?): Long? {
        if (s.isNullOrBlank()) return null
        return try {
            val parsed = KIMAI_IN.parseBest(s.trim(), OffsetDateTime::from, LocalDateTime::from)
            when (parsed) {
                is OffsetDateTime -> parsed.toInstant().toEpochMilli()
                // No offset: treat as UTC rather than guess.
                is LocalDateTime -> parsed.toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
                else -> null
            }
        } catch (e: DateTimeParseException) {
            null
        }
    }

    fun formatForKimai(t: ZonedDateTime): String = KIMAI_OUT.format(t.toLocalDateTime())

    /** Midnight at the start of the week containing [now], weeks beginning on [firstDay]. */
    fun weekStart(now: ZonedDateTime, firstDay: DayOfWeek): ZonedDateTime =
        // Work on the local date, then take the zone's start of that day (DST-safe).
        now.toLocalDate().with(TemporalAdjusters.previousOrSame(firstDay)).atStartOfDay(now.zone)

    fun weekStartMillis(nowMs: Long, zone: ZoneId, firstDay: DayOfWeek): Long =
        weekStart(Instant.ofEpochMilli(nowMs).atZone(zone), firstDay).toInstant().toEpochMilli()

    /** The start of the following week (exclusive end), honouring DST (a week can be 167 or 169 h). */
    fun weekEnd(weekStart: ZonedDateTime): ZonedDateTime = weekStart.toLocalDate().plusWeeks(1).atStartOfDay(weekStart.zone)

    /** Seconds of [beginMs, endMs) that fall inside [windowStartMs, windowEndMs). */
    fun overlapSeconds(beginMs: Long, endMs: Long, windowStartMs: Long, windowEndMs: Long): Long {
        val s = maxOf(beginMs, windowStartMs)
        val e = minOf(endMs, windowEndMs)
        return if (e > s) (e - s) / 1000 else 0
    }

    /** "1:05" style hours:minutes, used for week totals. */
    fun hoursMinutes(seconds: Long): String {
        val total = maxOf(0, seconds) / 60
        return "%d:%02d".format(Locale.ROOT, total / 60, total % 60)
    }

    /** "12.5 h" style decimal hours, one decimal. */
    fun decimalHours(seconds: Long): String {
        val tenths = (maxOf(0, seconds) * 10 + 1800) / 3600
        return "%d.%d h".format(Locale.ROOT, tenths / 10, tenths % 10)
    }

    /** "1:02:03" or "2:03" elapsed text like a Chronometer. */
    fun elapsed(seconds: Long): String {
        val s = maxOf(0, seconds)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(Locale.ROOT, h, m, sec) else "%d:%02d".format(Locale.ROOT, m, sec)
    }

    fun parseDayOfWeek(name: String?, fallback: DayOfWeek): DayOfWeek =
        name?.let { n -> DayOfWeek.entries.firstOrNull { it.name.equals(n.trim(), ignoreCase = true) } } ?: fallback

    fun zoneOrDefault(id: String?): ZoneId =
        id?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()
}
