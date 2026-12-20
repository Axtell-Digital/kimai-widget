package dev.axtell.kimaiwidget.widget

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import android.appwidget.AppWidgetManager
import dev.axtell.kimaiwidget.data.Pending
import dev.axtell.kimaiwidget.data.Repository
import dev.axtell.kimaiwidget.data.Snapshot
import dev.axtell.kimaiwidget.data.TimeMath
import dev.axtell.kimaiwidget.work.Scheduler
import java.time.DayOfWeek

class KimaiWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(WidgetSizes.all)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = Repository.get(context)
        val weekStartDay = repo.settings.load().weekStart
        provideContent {
            val snapshot by repo.snapshot.collectAsState()
            WidgetContent(WidgetModel.of(snapshot, System.currentTimeMillis(), SystemClock.elapsedRealtime(), weekStartDay))
        }
    }
}

/** What one render needs, computed outside the composables so tests can fix the clock. */
data class WidgetModel(
    val snapshot: Snapshot,
    val nowMs: Long,
    val elapsedRealtimeMs: Long,
    val weekTotalSeconds: Long,
    val projects: List<dev.axtell.kimaiwidget.data.ProjectTotal>,
) {
    companion object {
        fun of(s: Snapshot, nowMs: Long, elapsedRealtimeMs: Long, weekStartDay: DayOfWeek): WidgetModel {
            val zone = TimeMath.zoneOrDefault(s.timezone)
            val ws = TimeMath.weekStart(java.time.Instant.ofEpochMilli(nowMs).atZone(zone), weekStartDay)
            val totals = s.totalsAt(nowMs, ws.toInstant().toEpochMilli(), TimeMath.weekEnd(ws).toInstant().toEpochMilli())
            return WidgetModel(s, nowMs, elapsedRealtimeMs, totals.totalSeconds, totals.projects)
        }
    }
}

class KimaiWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = KimaiWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Scheduler.schedulePeriodic(context)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        Scheduler.schedulePeriodic(context)
        Scheduler.refreshNow(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        Scheduler.cancelPeriodic(context)
    }
}

object WidgetUpdater {
    suspend fun updateAll(context: Context) {
        runCatching {
            if (GlanceAppWidgetManager(context).getGlanceIds(KimaiWidget::class.java).isNotEmpty()) {
                KimaiWidget().updateAll(context)
            }
        }
    }
}

object WidgetKeys {
    val TIMESHEET_ID = ActionParameters.Key<Int>("timesheetId")
    val PROJECT_ID = ActionParameters.Key<Int>("projectId")
    val ACTIVITY_ID = ActionParameters.Key<Int>("activityId")
    val LABEL = ActionParameters.Key<String>("label")
}

class StopCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[WidgetKeys.TIMESHEET_ID] ?: return
        Repository.get(context).markPending(Pending.Kind.STOPPING, null)
        Scheduler.stop(context, id)
    }
}

class StartCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val p = parameters[WidgetKeys.PROJECT_ID] ?: return
        val a = parameters[WidgetKeys.ACTIVITY_ID] ?: return
        Repository.get(context).markPending(Pending.Kind.STARTING, parameters[WidgetKeys.LABEL])
        Scheduler.start(context, p, a)
    }
}

class RefreshCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Scheduler.refreshNow(context)
    }
}
