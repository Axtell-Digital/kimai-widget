package dev.axtell.kimaiwidget.data

import dev.axtell.kimaiwidget.api.ApiError
import dev.axtell.kimaiwidget.api.TimesheetDto
import kotlinx.serialization.Serializable

/**
 * Everything the widget and the home screen show, cached to a file so both render offline.
 * Built by [SnapshotBuilder] from API answers; read by [Snapshot.totalsAt] at render time so a
 * running timer keeps counting into the week totals between refreshes.
 */
@Serializable
data class Snapshot(
    val updatedAtMs: Long = 0,
    /** Last time a refresh fully succeeded (null = never). */
    val lastOkAtMs: Long? = null,
    val status: Status = Status.NOT_CONFIGURED,
    val statusDetail: String? = null,
    /** A start or stop sent from the widget and not yet confirmed. */
    val pending: Pending? = null,
    val running: List<RunningEntry> = emptyList(),
    val weekStartMs: Long = 0,
    val weekEndMs: Long = 0,
    /** Finished time this week per project; running time is added by [totalsAt]. */
    val weekFinished: List<ProjectTotal> = emptyList(),
    val recentPairs: List<ProjectActivity> = emptyList(),
    val recentEntries: List<EntrySummary> = emptyList(),
    val userName: String? = null,
    val timezone: String? = null,
) {
    val isConfigured: Boolean get() = status != Status.NOT_CONFIGURED

    /** Week totals at [nowMs]: finished time plus running time, both clipped to the week. */
    fun totalsAt(nowMs: Long, currentWeekStartMs: Long = weekStartMs, currentWeekEndMs: Long = weekEndMs): WeekTotals {
        // If the cached week is not the current week (phone offline across Monday), the
        // finished totals belong to last week and must not be shown as this week's.
        val sameWeek = currentWeekStartMs == weekStartMs
        val byProject = LinkedHashMap<Int, ProjectTotal>()
        if (sameWeek) weekFinished.forEach { byProject[it.projectId] = it }
        for (r in running) {
            val add = TimeMath.overlapSeconds(r.beginMs, nowMs, currentWeekStartMs, currentWeekEndMs)
            if (add <= 0) continue
            val prev = byProject[r.projectId]
            byProject[r.projectId] = prev?.copy(seconds = prev.seconds + add)
                ?: ProjectTotal(r.projectId, r.projectName, add, r.projectColor)
        }
        val list = byProject.values.sortedWith(compareByDescending<ProjectTotal> { it.seconds }.thenBy { it.name.lowercase() })
        return WeekTotals(list.sumOf { it.seconds }, list)
    }
}

@Serializable
enum class Status { OK, OFFLINE, UNAUTHORIZED, FORBIDDEN, SERVER_ERROR, NOT_CONFIGURED }

@Serializable
data class Pending(val kind: Kind, val sinceMs: Long, val label: String? = null) {
    @Serializable
    enum class Kind { STARTING, STOPPING }
}

@Serializable
data class RunningEntry(
    val id: Int,
    val beginMs: Long,
    val projectId: Int,
    val projectName: String,
    val activityId: Int,
    val activityName: String,
    val customerName: String? = null,
    val projectColor: String? = null,
)

@Serializable
data class ProjectTotal(val projectId: Int, val name: String, val seconds: Long, val color: String? = null)

@Serializable
data class ProjectActivity(
    val projectId: Int,
    val projectName: String,
    val activityId: Int,
    val activityName: String,
    val customerName: String? = null,
) {
    val label: String get() = "$projectName · $activityName"
}

@Serializable
data class EntrySummary(
    val id: Int,
    val beginMs: Long,
    val durationSeconds: Long,
    val running: Boolean,
    val projectName: String,
    val activityName: String,
    val description: String? = null,
)

data class WeekTotals(val totalSeconds: Long, val projects: List<ProjectTotal>)

/** Turns API answers into a [Snapshot]. Pure: every input is a parameter, so it is unit-tested. */
object SnapshotBuilder {
    const val MAX_RECENT_PAIRS = 6
    const val MAX_RECENT_ENTRIES = 15

    fun build(
        nowMs: Long,
        weekStartMs: Long,
        weekEndMs: Long,
        active: List<TimesheetDto>,
        week: List<TimesheetDto>,
        recent: List<TimesheetDto>,
        latest: List<TimesheetDto>,
        userName: String?,
        timezone: String?,
    ): Snapshot {
        val running = active.mapNotNull { it.toRunning() }.sortedByDescending { it.beginMs }
        val runningIds = running.map { it.id }.toSet()

        // Finished entries of this week; running ones (end == null) are added live by totalsAt.
        val finished = LinkedHashMap<Int, ProjectTotal>()
        for (t in week) {
            if (t.end == null || t.id in runningIds) continue
            val pid = t.projectId ?: continue
            val begin = TimeMath.parseKimai(t.begin) ?: continue
            if (begin < weekStartMs || begin >= weekEndMs) continue
            val secs = t.duration ?: run {
                val end = TimeMath.parseKimai(t.end) ?: return@run 0L
                (end - begin) / 1000 - (t.breakSeconds ?: 0)
            }
            val prev = finished[pid]
            finished[pid] = prev?.copy(seconds = prev.seconds + secs.coerceAtLeast(0))
                ?: ProjectTotal(pid, t.projectName ?: "Project $pid", secs.coerceAtLeast(0), t.projectColor)
        }

        return Snapshot(
            updatedAtMs = nowMs,
            lastOkAtMs = nowMs,
            status = Status.OK,
            running = running,
            weekStartMs = weekStartMs,
            weekEndMs = weekEndMs,
            weekFinished = finished.values.toList(),
            recentPairs = recentPairs(recent + latest, running),
            recentEntries = latest.mapNotNull { it.toSummary(nowMs) }
                .sortedByDescending { it.beginMs }
                .take(MAX_RECENT_ENTRIES),
            userName = userName,
            timezone = timezone,
        )
    }

    /** Distinct project+activity pairs, most recently used first, without the one running now. */
    fun recentPairs(entries: List<TimesheetDto>, running: List<RunningEntry>): List<ProjectActivity> {
        val runningPairs = running.map { it.projectId to it.activityId }.toSet()
        val seen = HashSet<Pair<Int, Int>>()
        return entries
            .sortedByDescending { TimeMath.parseKimai(it.begin) ?: 0L }
            .mapNotNull { t ->
                val pid = t.projectId ?: return@mapNotNull null
                val aid = t.activityId ?: return@mapNotNull null
                val key = pid to aid
                if (key in runningPairs || !seen.add(key)) return@mapNotNull null
                ProjectActivity(pid, t.projectName ?: "Project $pid", aid, t.activityName ?: "Activity $aid", t.customerName)
            }
            .take(MAX_RECENT_PAIRS)
    }

    /** Keeps the cached data and marks why the refresh failed. */
    fun failed(previous: Snapshot, error: ApiError, nowMs: Long): Snapshot {
        val (status, detail) = describe(error)
        return previous.copy(updatedAtMs = nowMs, status = status, statusDetail = detail, pending = null)
    }

    fun describe(error: ApiError): Pair<Status, String> = when (error) {
        is ApiError.Offline -> Status.OFFLINE to error.detail
        ApiError.Unauthorized -> Status.UNAUTHORIZED to "The API token was rejected. It may have expired or been deleted."
        ApiError.Forbidden -> Status.FORBIDDEN to "This Kimai user may not do that."
        is ApiError.Rejected -> Status.SERVER_ERROR to error.message
        is ApiError.NotFound -> Status.SERVER_ERROR to "Not found on the server (${error.path}). Check the server address."
        is ApiError.Server -> Status.SERVER_ERROR to ("Server error ${error.code}" + (error.message?.let { ": $it" } ?: ""))
        is ApiError.BadResponse -> Status.SERVER_ERROR to error.detail
        is ApiError.Tls -> Status.SERVER_ERROR to "Secure connection failed: ${error.detail}"
        ApiError.NotConfigured -> Status.NOT_CONFIGURED to "Add your Kimai server and API token."
        is ApiError.InvalidUrl -> Status.NOT_CONFIGURED to "\"${error.url}\" is not a valid server address."
    }

    private fun TimesheetDto.toRunning(): RunningEntry? {
        if (end != null) return null
        val pid = projectId ?: return null
        val aid = activityId ?: return null
        val b = TimeMath.parseKimai(begin) ?: return null
        return RunningEntry(id, b, pid, projectName ?: "Project $pid", aid, activityName ?: "Activity $aid", customerName, projectColor)
    }

    private fun TimesheetDto.toSummary(nowMs: Long): EntrySummary? {
        val b = TimeMath.parseKimai(begin) ?: return null
        val isRunning = end == null
        val secs = if (isRunning) (nowMs - b) / 1000 else (duration ?: 0)
        return EntrySummary(
            id, b, secs.coerceAtLeast(0), isRunning,
            projectName ?: "Project ${projectId ?: "?"}", activityName ?: "Activity ${activityId ?: "?"}", description,
        )
    }
}
