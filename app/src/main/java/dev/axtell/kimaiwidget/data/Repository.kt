package dev.axtell.kimaiwidget.data

import android.content.Context
import dev.axtell.kimaiwidget.api.ActivityDto
import dev.axtell.kimaiwidget.api.ApiError
import dev.axtell.kimaiwidget.api.ApiResult
import dev.axtell.kimaiwidget.api.KimaiClient
import dev.axtell.kimaiwidget.api.ProjectDto
import dev.axtell.kimaiwidget.api.TimesheetDto
import dev.axtell.kimaiwidget.api.UserDto
import dev.axtell.kimaiwidget.api.VersionDto
import dev.axtell.kimaiwidget.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant

/**
 * The single place that talks to Kimai and owns the cached [Snapshot]. The server is the source
 * of truth: after every start or stop the snapshot is rebuilt from a fresh read, never patched.
 */
class Repository private constructor(private val context: Context) {
    val settings = SettingsStore(context)
    private val file = File(context.filesDir, "snapshot.json")
    private val mutex = Mutex()
    private val _snapshot = MutableStateFlow(readFile())
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()

    companion object {
        @Volatile private var instance: Repository? = null
        fun get(context: Context): Repository =
            instance ?: synchronized(this) { instance ?: Repository(context.applicationContext).also { instance = it } }
    }

    private fun readFile(): Snapshot = try {
        if (file.exists()) KimaiClient.json.decodeFromString(Snapshot.serializer(), file.readText()) else Snapshot()
    } catch (e: Exception) {
        Snapshot()
    }

    private suspend fun publish(s: Snapshot) {
        withContext(Dispatchers.IO) {
            val tmp = File(file.parentFile, "snapshot.json.tmp")
            tmp.writeText(KimaiClient.json.encodeToString(Snapshot.serializer(), s))
            tmp.renameTo(file)
        }
        _snapshot.value = s
        WidgetUpdater.updateAll(context)
    }

    /** A client for the saved settings, or why there is none. */
    fun client(): ApiResult<KimaiClient> {
        val s = settings.load()
        val url = KimaiClient.normalizeBaseUrl(s.serverUrl) ?: return ApiResult.Failure(ApiError.InvalidUrl(s.serverUrl))
        val token = settings.token() ?: return ApiResult.Failure(ApiError.NotConfigured)
        return ApiResult.Ok(KimaiClient(url, token))
    }

    /** Checks a URL and token before they are saved: version (no auth needed on old servers) and /users/me. */
    suspend fun testConnection(serverUrl: String, token: String): ApiResult<Pair<VersionDto, UserDto>> {
        val url = KimaiClient.normalizeBaseUrl(serverUrl) ?: return ApiResult.Failure(ApiError.InvalidUrl(serverUrl))
        val c = KimaiClient(url, token.trim())
        val me = c.me()
        if (me is ApiResult.Failure) return me
        val v = c.version()
        if (v is ApiResult.Failure) return v
        return ApiResult.Ok(v.getOrNull()!! to me.getOrNull()!!)
    }

    suspend fun refresh(): ApiResult<Snapshot> = mutex.withLock {
        val now = System.currentTimeMillis()
        val c = when (val r = client()) {
            is ApiResult.Ok -> r.value
            is ApiResult.Failure -> {
                val s = if (r.error == ApiError.NotConfigured || r.error is ApiError.InvalidUrl) {
                    val (st, d) = SnapshotBuilder.describe(r.error)
                    Snapshot(updatedAtMs = now, status = st, statusDetail = d)
                } else SnapshotBuilder.failed(_snapshot.value, r.error, now)
                publish(s)
                return@withLock r
            }
        }
        val result = fetch(c, now)
        val next = when (result) {
            is ApiResult.Ok -> result.value
            is ApiResult.Failure -> SnapshotBuilder.failed(_snapshot.value, result.error, now)
        }
        publish(next)
        result
    }

    private suspend fun fetch(c: KimaiClient, now: Long): ApiResult<Snapshot> = coroutineScope {
        // The user's Kimai timezone decides where "this week" starts, as on the Kimai website.
        val me = c.me()
        if (me is ApiResult.Failure) return@coroutineScope me
        val user = me.getOrNull()!!
        val zone = TimeMath.zoneOrDefault(user.timezone)
        val weekStart = TimeMath.weekStart(Instant.ofEpochMilli(now).atZone(zone), settings.load().weekStart)
        val weekEnd = TimeMath.weekEnd(weekStart)

        val active = async { c.active() }
        val week = async { c.timesheets(TimeMath.formatForKimai(weekStart), TimeMath.formatForKimai(weekEnd)) }
        val recent = async { c.recent(20) }
        val latest = async { c.timesheets(null, null, SnapshotBuilder.MAX_RECENT_ENTRIES) }
        val results: List<ApiResult<List<TimesheetDto>>> = listOf(active.await(), week.await(), recent.await(), latest.await())
        results.firstOrNull { it is ApiResult.Failure }?.let { return@coroutineScope it as ApiResult.Failure }
        val (a, w, r, l) = results.map { it.getOrNull()!! }
        ApiResult.Ok(
            SnapshotBuilder.build(
                nowMs = now,
                weekStartMs = weekStart.toInstant().toEpochMilli(),
                weekEndMs = weekEnd.toInstant().toEpochMilli(),
                active = a, week = w, recent = r, latest = l,
                userName = user.displayName, timezone = user.timezone,
            )
        )
    }

    /** Shows "Starting…" / "Stopping…" on the widget at once, before the network call. */
    suspend fun markPending(kind: Pending.Kind, label: String?) {
        mutex.withLock { publish(_snapshot.value.copy(pending = Pending(kind, System.currentTimeMillis(), label))) }
    }

    suspend fun start(projectId: Int, activityId: Int): ApiResult<Unit> {
        val c = client()
        if (c is ApiResult.Failure) return c.also { clearPending(it.error) }
        val r = (c as ApiResult.Ok).value.start(projectId, activityId)
        if (r is ApiResult.Failure) return r.also { clearPending(it.error) }
        refresh()
        return ApiResult.Ok(Unit)
    }

    suspend fun stop(timesheetId: Int): ApiResult<Unit> {
        val c = client()
        if (c is ApiResult.Failure) return c.also { clearPending(it.error) }
        val r = (c as ApiResult.Ok).value.stop(timesheetId)
        if (r is ApiResult.Failure) return r.also { clearPending(it.error) }
        refresh()
        return ApiResult.Ok(Unit)
    }

    private suspend fun clearPending(error: ApiError) = mutex.withLock {
        publish(SnapshotBuilder.failed(_snapshot.value, error, System.currentTimeMillis()))
    }

    suspend fun projects(): ApiResult<List<ProjectDto>> = when (val c = client()) {
        is ApiResult.Ok -> c.value.projects().map { list -> list.filter { it.visible }.sortedBy { it.name.lowercase() } }
        is ApiResult.Failure -> c
    }

    suspend fun activities(projectId: Int): ApiResult<List<ActivityDto>> = when (val c = client()) {
        is ApiResult.Ok -> c.value.activities(projectId).map { list -> list.filter { it.visible }.sortedBy { it.name.lowercase() } }
        is ApiResult.Failure -> c
    }

    /** After settings change: drop cached data from another server or user, then refresh. */
    suspend fun resetAndRefresh(): ApiResult<Snapshot> {
        mutex.withLock { publish(Snapshot(updatedAtMs = System.currentTimeMillis(), status = Status.OK)) }
        return refresh()
    }
}
