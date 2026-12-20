package dev.axtell.kimaiwidget.data

import dev.axtell.kimaiwidget.Fixtures
import dev.axtell.kimaiwidget.api.ApiError
import dev.axtell.kimaiwidget.api.KimaiClient
import dev.axtell.kimaiwidget.api.TimesheetDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotBuilderTest {
    private fun list(name: String) = KimaiClient.json.decodeFromString<List<TimesheetDto>>(Fixtures.read(name))
    private val weekStart = TimeMath.parseKimai("2026-12-14T00:00:00+0000")!!
    private val weekEnd = TimeMath.parseKimai("2026-12-21T00:00:00+0000")!!
    private val now = TimeMath.parseKimai("2026-12-20T02:00:00+0000")!!

    private fun build() = SnapshotBuilder.build(
        nowMs = now, weekStartMs = weekStart, weekEndMs = weekEnd,
        active = list("active.json"), week = list("week.json"), recent = list("recent.json"), latest = list("week.json"),
        userName = "admin", timezone = "UTC",
    )

    @Test fun finishedTotalsExcludeRunning() {
        val s = build()
        assertEquals(Status.OK, s.status)
        assertEquals(1, s.running.size)
        assertEquals(4, s.running[0].id)
        assertEquals(mapOf(1 to 9120L, 2 to 3600L), s.weekFinished.associate { it.projectId to it.seconds })
    }

    @Test fun totalsAddRunningTimeLive() {
        val t = build().totalsAt(now)
        // Running Marketing entry began 01:47, now 02:00 -> 13 minutes.
        assertEquals(9120L + 3600L + 780L, t.totalSeconds)
        assertEquals(listOf(1, 2), t.projects.map { it.projectId }) // Website 2:32 > Marketing 1:13
        assertEquals(4380L, t.projects.first { it.projectId == 2 }.seconds)
        // Ten minutes later the running entry has grown.
        assertEquals(9120L + 3600L + 780L + 600L, build().totalsAt(now + 600_000).totalSeconds)
    }

    @Test fun staleWeekDropsLastWeeksFinishedTime() {
        val s = build()
        val nextWeekStart = weekEnd
        val nextWeekEnd = weekEnd + 7 * 24 * 3600_000L
        val oneHourIntoNextWeek = nextWeekStart + 3600_000L
        val t = s.totalsAt(oneHourIntoNextWeek, nextWeekStart, nextWeekEnd)
        // Only the still-running entry, clipped to the new week: 1 hour.
        assertEquals(3600L, t.totalSeconds)
    }

    @Test fun recentPairsSkipRunningAndDuplicates() {
        val s = build()
        val keys = s.recentPairs.map { it.projectId to it.activityId }
        assertFalse((2 to 2) in keys)
        assertTrue((1 to 1) in keys)
        assertEquals(keys.distinct(), keys)
        assertEquals("Website · Development", s.recentPairs.first { it.projectId == 1 }.label)
    }

    @Test fun recentEntriesNewestFirst() {
        val s = build()
        assertEquals(s.recentEntries.sortedByDescending { it.beginMs }, s.recentEntries)
        assertTrue(s.recentEntries.first().running)
    }

    @Test fun failureKeepsDataAndMarksStatus() {
        val s = build()
        val off = SnapshotBuilder.failed(s, ApiError.Offline("Cannot reach time.example"), now + 1000)
        assertEquals(Status.OFFLINE, off.status)
        assertEquals(s.weekFinished, off.weekFinished)
        assertEquals(s.lastOkAtMs, off.lastOkAtMs)
        assertEquals(Status.UNAUTHORIZED, SnapshotBuilder.failed(s, ApiError.Unauthorized, now).status)
        assertEquals(Status.SERVER_ERROR, SnapshotBuilder.failed(s, ApiError.Server(502, null), now).status)
    }

    @Test fun snapshotRoundTripsThroughJson() {
        val s = build().copy(pending = Pending(Pending.Kind.STOPPING, now))
        val text = KimaiClient.json.encodeToString(Snapshot.serializer(), s)
        assertEquals(s, KimaiClient.json.decodeFromString(Snapshot.serializer(), text))
    }
}
