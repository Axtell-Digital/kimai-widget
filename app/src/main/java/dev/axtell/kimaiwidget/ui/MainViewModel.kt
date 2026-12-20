package dev.axtell.kimaiwidget.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.axtell.kimaiwidget.api.ActivityDto
import dev.axtell.kimaiwidget.api.ApiError
import dev.axtell.kimaiwidget.api.ApiResult
import dev.axtell.kimaiwidget.api.ProjectDto
import dev.axtell.kimaiwidget.data.AppSettings
import dev.axtell.kimaiwidget.data.Repository
import dev.axtell.kimaiwidget.data.Snapshot
import dev.axtell.kimaiwidget.data.SnapshotBuilder
import dev.axtell.kimaiwidget.work.Scheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.DayOfWeek

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = Repository.get(app)
    val snapshot: StateFlow<Snapshot> = repo.snapshot

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    private val _settings = MutableStateFlow(repo.settings.load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _projects = MutableStateFlow<List<ProjectDto>?>(null)
    val projects = _projects.asStateFlow()
    private val _activities = MutableStateFlow<List<ActivityDto>?>(null)
    val activities = _activities.asStateFlow()

    fun consumeMessage() { _message.value = null }

    private fun launchBusy(block: suspend () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            try { block() } finally { _busy.value = false }
        }
    }

    fun refresh() = launchBusy {
        val r = repo.refresh()
        if (r is ApiResult.Failure) _message.value = describe(r.error)
    }

    fun stop(id: Int) = launchBusy {
        val r = repo.stop(id)
        if (r is ApiResult.Failure) _message.value = "Could not stop: " + describe(r.error)
    }

    fun start(projectId: Int, activityId: Int, onDone: () -> Unit = {}) = launchBusy {
        val r = repo.start(projectId, activityId)
        if (r is ApiResult.Failure) _message.value = "Could not start: " + describe(r.error) else onDone()
    }

    fun loadProjects() = viewModelScope.launch {
        _activities.value = null
        when (val r = repo.projects()) {
            is ApiResult.Ok -> _projects.value = r.value
            is ApiResult.Failure -> { _projects.value = emptyList(); _message.value = describe(r.error) }
        }
    }

    fun loadActivities(projectId: Int) = viewModelScope.launch {
        _activities.value = null
        when (val r = repo.activities(projectId)) {
            is ApiResult.Ok -> _activities.value = r.value
            is ApiResult.Failure -> { _activities.value = emptyList(); _message.value = describe(r.error) }
        }
    }

    fun clearActivities() { _activities.value = null }

    /** Tests a URL and token without saving. Empty token field means "the saved token". */
    fun testConnection(url: String, typedToken: String, onResult: (Boolean, String) -> Unit) = launchBusy {
        val token = typedToken.ifBlank { repo.settings.token() ?: "" }
        if (token.isBlank()) { onResult(false, "Enter an API token first."); return@launchBusy }
        when (val r = repo.testConnection(url, token)) {
            is ApiResult.Ok -> onResult(true, "Connected as ${r.value.second.displayName} · Kimai ${r.value.first.version}")
            is ApiResult.Failure -> onResult(false, describe(r.error))
        }
    }

    fun save(url: String, weekStart: DayOfWeek, typedToken: String, onSaved: () -> Unit) = launchBusy {
        val before = repo.settings.load()
        repo.settings.save(url, weekStart, typedToken.ifBlank { null })
        _settings.value = repo.settings.load()
        Scheduler.schedulePeriodic(getApplication())
        val serverChanged = before.serverUrl.trim() != url.trim() || typedToken.isNotBlank()
        val r = if (serverChanged) repo.resetAndRefresh() else repo.refresh()
        if (r is ApiResult.Failure) _message.value = describe(r.error)
        onSaved()
    }

    fun removeToken() {
        repo.settings.clearToken()
        _settings.value = repo.settings.load()
        refresh()
    }

    private fun describe(e: ApiError): String = SnapshotBuilder.describe(e).second
}
