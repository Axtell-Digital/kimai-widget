package dev.axtell.kimaiwidget.api

import dev.axtell.kimaiwidget.Fixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Decodes real Kimai 2.75.0 answers (captured from a throwaway Kimai container). */
class ParsingTest {
    private val json = KimaiClient.json

    @Test fun activeIsFullWithNames() {
        val list = json.decodeFromString<List<TimesheetDto>>(Fixtures.read("active.json"))
        assertEquals(1, list.size)
        val t = list[0]
        assertNull(t.end)
        assertEquals(2, t.projectId)
        assertEquals("Marketing", t.projectName)
        assertEquals("Calls", t.activityName)
        assertEquals("Northwind Bakery", t.customerName)
    }

    @Test fun plainTimesheetsCarryIds() {
        val list = json.decodeFromString<List<TimesheetDto>>(Fixtures.read("week.json"))
        assertTrue(list.isNotEmpty())
        val finished = list.first { it.end != null }
        assertTrue(finished.projectId != null && finished.activityId != null)
        assertNull(finished.projectName)
        assertTrue((finished.duration ?: 0) > 0)
    }

    @Test fun recentHasPairs() {
        val list = json.decodeFromString<List<TimesheetDto>>(Fixtures.read("recent.json"))
        assertTrue(list.all { it.projectName != null && it.activityName != null })
    }

    @Test fun projectsActivitiesUserVersion() {
        val projects = json.decodeFromString<List<ProjectDto>>(Fixtures.read("projects.json"))
        assertEquals(setOf("Website", "Marketing"), projects.map { it.name }.toSet())
        val acts = json.decodeFromString<List<ActivityDto>>(Fixtures.read("activities.json"))
        assertTrue(acts.any { it.project == null }) // global activity included
        val me = json.decodeFromString<UserDto>(Fixtures.read("me.json"))
        assertEquals("admin", me.displayName)
        assertEquals("monday", me.firstWeekday)
        assertEquals("UTC", me.timezone)
        assertEquals("2.75.0", json.decodeFromString<VersionDto>(Fixtures.read("version.json")).version)
    }

    @Test fun validationErrorsAreReadable() {
        assertEquals(
            "An activity needs to be selected. This value should not be null.",
            validationMessage(Fixtures.read("error-400.json")),
        )
        assertEquals("The server rejected the request.", validationMessage("not json"))
    }
}
