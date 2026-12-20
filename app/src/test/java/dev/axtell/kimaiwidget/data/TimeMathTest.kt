package dev.axtell.kimaiwidget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

class TimeMathTest {
    private val la = ZoneId.of("America/Los_Angeles")

    @Test fun parsesKimaiOffsetWithoutColon() {
        assertEquals(1797238800000L, TimeMath.parseKimai("2026-12-14T09:00:00+0000"))
    }

    @Test fun parsesOtherOffsetForms() {
        val expected = 1797238800000L
        assertEquals(expected, TimeMath.parseKimai("2026-12-14T09:00:00+00:00"))
        assertEquals(expected, TimeMath.parseKimai("2026-12-14T09:00:00Z"))
        assertEquals(expected, TimeMath.parseKimai("2026-12-14T01:00:00-0800"))
        assertEquals(expected, TimeMath.parseKimai("2026-12-14T01:00:00-08:00"))
    }

    @Test fun rejectsGarbage() {
        assertNull(TimeMath.parseKimai(null))
        assertNull(TimeMath.parseKimai(""))
        assertNull(TimeMath.parseKimai("yesterday"))
    }

    @Test fun weekStartMonday() {
        // Sunday 20 Dec 2026 23:30 -> Monday 14 Dec
        val now = ZonedDateTime.of(2026, 12, 20, 23, 30, 0, 0, la)
        val ws = TimeMath.weekStart(now, DayOfWeek.MONDAY)
        assertEquals(ZonedDateTime.of(2026, 12, 14, 0, 0, 0, 0, la), ws)
        assertEquals("2026-12-14T00:00:00", TimeMath.formatForKimai(ws))
        assertEquals("2026-12-21T00:00:00", TimeMath.formatForKimai(TimeMath.weekEnd(ws)))
    }

    @Test fun weekStartOnTheFirstDayItself() {
        val now = ZonedDateTime.of(2026, 12, 14, 0, 0, 1, 0, la)
        assertEquals(14, TimeMath.weekStart(now, DayOfWeek.MONDAY).dayOfMonth)
    }

    @Test fun weekStartSunday() {
        val now = ZonedDateTime.of(2026, 12, 19, 12, 0, 0, 0, la) // Saturday
        assertEquals(13, TimeMath.weekStart(now, DayOfWeek.SUNDAY).dayOfMonth)
    }

    @Test fun dstWeekIs167Hours() {
        // US DST starts Sunday 8 March 2026: the Monday week 2..9 March is one hour short.
        val ws = TimeMath.weekStart(ZonedDateTime.of(2026, 3, 5, 12, 0, 0, 0, la), DayOfWeek.MONDAY)
        assertEquals(167, Duration.between(ws, TimeMath.weekEnd(ws)).toHours())
    }

    @Test fun overlapClipsToWindow() {
        assertEquals(3600, TimeMath.overlapSeconds(0, 7_200_000, 3_600_000, 10_000_000))
        assertEquals(0, TimeMath.overlapSeconds(0, 1000, 2000, 3000))
        assertEquals(1, TimeMath.overlapSeconds(500, 1500, 0, 10_000))
    }

    @Test fun formats() {
        assertEquals("0:00", TimeMath.hoursMinutes(0))
        assertEquals("1:05", TimeMath.hoursMinutes(3900))
        assertEquals("12:30", TimeMath.hoursMinutes(45000))
        assertEquals("0:00", TimeMath.hoursMinutes(-5))
        assertEquals("12.5 h", TimeMath.decimalHours(45000))
        assertEquals("0.0 h", TimeMath.decimalHours(0))
        assertEquals("1:02:03", TimeMath.elapsed(3723))
        assertEquals("2:03", TimeMath.elapsed(123))
    }

    @Test fun dayOfWeekParsing() {
        assertEquals(DayOfWeek.MONDAY, TimeMath.parseDayOfWeek("monday", DayOfWeek.SUNDAY))
        assertEquals(DayOfWeek.SUNDAY, TimeMath.parseDayOfWeek("nope", DayOfWeek.SUNDAY))
        assertEquals(DayOfWeek.SUNDAY, TimeMath.parseDayOfWeek(null, DayOfWeek.SUNDAY))
    }
}
