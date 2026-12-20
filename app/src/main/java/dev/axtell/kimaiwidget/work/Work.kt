package dev.axtell.kimaiwidget.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.axtell.kimaiwidget.api.ApiError
import dev.axtell.kimaiwidget.api.ApiResult
import dev.axtell.kimaiwidget.data.Repository
import java.util.concurrent.TimeUnit

/** Refreshes the cached snapshot (and so the widget). Periodic every 30 minutes, or once on demand. */
class RefreshWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val r = Repository.get(applicationContext).refresh()
        // Offline: the snapshot already says so; the next periodic run tries again. No retry storm.
        return if (r is ApiResult.Failure && r.error is ApiError.Server && runAttemptCount < 2) Result.retry() else Result.success()
    }
}

/** Start or stop sent from the widget. Runs in WorkManager so a slow network is not cut off. */
class TimerActionWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val repo = Repository.get(applicationContext)
        when (inputData.getString(KEY_OP)) {
            OP_STOP -> repo.stop(inputData.getInt(KEY_ID, -1))
            OP_START -> repo.start(inputData.getInt(KEY_PROJECT, -1), inputData.getInt(KEY_ACTIVITY, -1))
        }
        return Result.success()
    }

    companion object {
        const val KEY_OP = "op"
        const val KEY_ID = "id"
        const val KEY_PROJECT = "project"
        const val KEY_ACTIVITY = "activity"
        const val OP_STOP = "stop"
        const val OP_START = "start"
    }
}

object Scheduler {
    private const val PERIODIC = "kimai-refresh-periodic"
    private const val NOW = "kimai-refresh-now"
    private const val ACTION = "kimai-timer-action"

    fun schedulePeriodic(context: Context) {
        val req = PeriodicWorkRequestBuilder<RefreshWorker>(30, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun cancelPeriodic(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
    }

    fun refreshNow(context: Context) {
        WorkManager.getInstance(context)
            .enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<RefreshWorker>().build())
    }

    fun stop(context: Context, timesheetId: Int) = action(
        context, workDataOf(TimerActionWorker.KEY_OP to TimerActionWorker.OP_STOP, TimerActionWorker.KEY_ID to timesheetId)
    )

    fun start(context: Context, projectId: Int, activityId: Int) = action(
        context,
        workDataOf(
            TimerActionWorker.KEY_OP to TimerActionWorker.OP_START,
            TimerActionWorker.KEY_PROJECT to projectId,
            TimerActionWorker.KEY_ACTIVITY to activityId,
        )
    )

    private fun action(context: Context, data: androidx.work.Data) {
        // APPEND keeps a quick stop-then-start in order.
        WorkManager.getInstance(context).enqueueUniqueWork(
            ACTION, ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<TimerActionWorker>().setInputData(data).build(),
        )
    }
}
