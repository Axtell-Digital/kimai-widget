package dev.axtell.kimaiwidget.widget

import android.content.Context
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNight
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import dev.axtell.kimaiwidget.R
import dev.axtell.kimaiwidget.data.Pending
import dev.axtell.kimaiwidget.data.ProjectActivity
import dev.axtell.kimaiwidget.data.RunningEntry
import dev.axtell.kimaiwidget.data.Status
import dev.axtell.kimaiwidget.data.TimeMath
import dev.axtell.kimaiwidget.ui.MainActivity
import dev.axtell.kimaiwidget.ui.StartActivity
import java.text.DateFormat
import java.util.Date

/** Breakpoints for SizeMode.Responsive. A launcher picks the largest one that fits the cell. */
object WidgetSizes {
    val SMALL = DpSize(110.dp, 40.dp)
    val WIDE = DpSize(200.dp, 40.dp)
    val MEDIUM = DpSize(200.dp, 110.dp)
    val LARGE = DpSize(200.dp, 190.dp)
    val all = setOf(SMALL, WIDE, MEDIUM, LARGE)
}

/** Day/night palette. Accent is Axtell brand green (#00d19d). */
internal object WColors {
    val bg = DayNight(day = Color(0xFFFFFFFF), night = Color(0xFF1B1F1D))
    val text = DayNight(day = Color(0xFF121614), night = Color(0xFFEDF1EF))
    val muted = DayNight(day = Color(0xFF5C6561), night = Color(0xFFA3ACA8))
    val accent = DayNight(day = Color(0xFF00B386), night = Color(0xFF00D19D))
    val track = DayNight(day = Color(0xFFE5EBE8), night = Color(0xFF2F3532))
    val button = DayNight(day = Color(0xFF121614), night = Color(0xFFEDF1EF))
    val onButton = DayNight(day = Color(0xFFFFFFFF), night = Color(0xFF121614))
    val chip = DayNight(day = Color(0xFFF0F4F2), night = Color(0xFF262B29))
    val warn = DayNight(day = Color(0xFFB3261E), night = Color(0xFFF2B8B5))
}

@Composable
fun WidgetContent(m: WidgetModel) {
    val size = LocalSize.current
    val openApp = actionStartActivity<MainActivity>()
    Box(
        modifier = GlanceModifier.fillMaxSize().appWidgetBackground().background(ImageProvider(R.drawable.w_bg)).cornerRadius(16.dp)
            .clickable(openApp),
    ) {
        when {
            m.snapshot.status == Status.NOT_CONFIGURED -> SetupPrompt(m)
            size.height >= WidgetSizes.LARGE.height && size.width >= WidgetSizes.LARGE.width -> LargeLayout(m)
            size.height >= WidgetSizes.MEDIUM.height && size.width >= WidgetSizes.MEDIUM.width -> MediumLayout(m)
            size.width >= WidgetSizes.WIDE.width -> WideLayout(m)
            else -> SmallLayout(m, tall = size.height >= 100.dp)
        }
    }
}

// ---------- layouts ----------

@Composable
private fun SmallLayout(m: WidgetModel, tall: Boolean) {
    val r = m.snapshot.running.firstOrNull()
    Row(
        modifier = GlanceModifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = GlanceModifier.defaultWeight()) {
            if (r != null) {
                Chronometer(m, r, big = tall)
                Text(r.projectName, style = small(WColors.muted), maxLines = 1)
            } else {
                Text(TimeMath.hoursMinutes(m.weekTotalSeconds), style = TextStyle(color = WColors.text, fontSize = if (tall) 24.sp else 18.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                Text(statusOr(m, "this week"), style = small(statusColor(m)), maxLines = 1)
            }
            if (tall && r != null) {
                Spacer(GlanceModifier.height(4.dp))
                Text(TimeMath.hoursMinutes(m.weekTotalSeconds) + " this week", style = small(WColors.muted), maxLines = 1)
            }
        }
        Spacer(GlanceModifier.width(4.dp))
        StartStopButton(m, r, diameter = 34.dp)
    }
}

@Composable
private fun WideLayout(m: WidgetModel) {
    Box(modifier = GlanceModifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
        HeaderRow(m)
    }
}

@Composable
private fun MediumLayout(m: WidgetModel) {
    Column(modifier = GlanceModifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
        HeaderRow(m)
        Spacer(GlanceModifier.height(6.dp))
        ProjectBars(m, max = barsThatFit(LocalSize.current.height - 76.dp))
    }
}

@Composable
private fun LargeLayout(m: WidgetModel) {
    val size = LocalSize.current
    Column(modifier = GlanceModifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
        HeaderRow(m, showWeek = false)
        Spacer(GlanceModifier.height(10.dp))
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("This week", style = TextStyle(color = WColors.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium), modifier = GlanceModifier.defaultWeight())
            Text(TimeMath.hoursMinutes(m.weekTotalSeconds), style = TextStyle(color = WColors.text, fontSize = 13.sp, fontWeight = FontWeight.Bold))
        }
        Spacer(GlanceModifier.height(6.dp))
        // Glance allows at most 10 children per Column, so lists get their own Column.
        val roomy = size.height >= 260.dp
        val pairs = if (m.snapshot.pending == null) m.snapshot.recentPairs.take(if (roomy) 2 else 1) else emptyList()
        val chipsHeight = if (pairs.isEmpty()) 0.dp else 8.dp + 34.dp * pairs.size
        ProjectBars(m, max = barsThatFit(size.height - 112.dp - chipsHeight))
        if (pairs.isNotEmpty()) {
            Spacer(GlanceModifier.height(8.dp))
            Column(modifier = GlanceModifier.fillMaxWidth()) { pairs.forEach { StartChip(it) } }
        }
        Spacer(GlanceModifier.defaultWeight())
        Footer(m)
    }
}

@Composable
private fun SetupPrompt(m: WidgetModel) {
    Column(modifier = GlanceModifier.fillMaxSize().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Set up Kimai", style = TextStyle(color = WColors.text, fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        val short = LocalSize.current.height < 80.dp
        Text(if (short) "Tap to add your server" else m.snapshot.statusDetail ?: "Tap to add your server and API token.", style = small(WColors.muted), maxLines = if (short) 1 else 2)
    }
}

// ---------- pieces ----------

/** Project, live timer, week total, stop or start: the top line of the wide, medium and large layouts. */
@Composable
private fun HeaderRow(m: WidgetModel, showWeek: Boolean = true) {
    val r = m.snapshot.running.firstOrNull()
    val pending = m.snapshot.pending
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = GlanceModifier.defaultWeight()) {
            when {
                pending?.kind == Pending.Kind.STARTING -> {
                    Text("Starting…", style = TextStyle(color = WColors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                    Text(pending.label ?: "", style = small(WColors.muted), maxLines = 1)
                }
                r != null -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = GlanceModifier.size(8.dp).background(ImageProvider(R.drawable.w_dot))) {}
                        Spacer(GlanceModifier.width(6.dp))
                        Text("${r.projectName} · ${r.activityName}", style = small(WColors.muted), maxLines = 1)
                    }
                    Chronometer(m, r, big = true)
                }
                else -> {
                    Text("Not tracking", style = TextStyle(color = WColors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                    Text(statusOr(m, TimeMath.hoursMinutes(m.weekTotalSeconds) + " this week"), style = small(statusColor(m)), maxLines = 1)
                }
            }
        }
        if (r != null && showWeek) {
            Column(horizontalAlignment = Alignment.End) {
                Text(TimeMath.hoursMinutes(m.weekTotalSeconds), style = TextStyle(color = WColors.text, fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                Text("week", style = small(WColors.muted), maxLines = 1)
            }
            Spacer(GlanceModifier.width(10.dp))
        }
        StartStopButton(m, r)
    }
}

@Composable
private fun StartStopButton(m: WidgetModel, r: RunningEntry?, diameter: androidx.compose.ui.unit.Dp = 40.dp) {
    val pending = m.snapshot.pending
    val action: Action? = when {
        pending != null -> null
        r != null -> actionRunCallback<StopCallback>(actionParametersOf(WidgetKeys.TIMESHEET_ID to r.id))
        else -> actionStartActivity<StartActivity>()
    }
    var mod = GlanceModifier.size(diameter).background(ImageProvider(if (r != null) R.drawable.w_btn_stop else R.drawable.w_btn_start))
    if (action != null) mod = mod.clickable(action)
    Box(modifier = mod, contentAlignment = Alignment.Center) {
        if (pending != null) {
            Text("…", style = TextStyle(color = WColors.onButton, fontSize = 16.sp, fontWeight = FontWeight.Bold))
        } else {
            Image(
                provider = ImageProvider(if (r != null) R.drawable.ic_stop else R.drawable.ic_play),
                contentDescription = if (r != null) "Stop timer" else "Start timer",
                colorFilter = ColorFilter.tint(if (r != null) WColors.onButton else ColorProvider(Color(0xFF00281D))),
                modifier = GlanceModifier.size(diameter / 2),
            )
        }
    }
}

@Composable
private fun ProjectBars(m: WidgetModel, max: Int) {
    val list = m.projects.take(max)
    if (list.isEmpty()) {
        Text("No time this week yet.", style = small(WColors.muted), maxLines = 1)
        return
    }
    val top = list.maxOf { it.seconds }.coerceAtLeast(1)
    Column(modifier = GlanceModifier.fillMaxWidth()) { list.forEach { p ->
        Row(modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(p.name, style = small(WColors.text), maxLines = 1, modifier = GlanceModifier.width(84.dp))
            LinearProgressIndicator(
                progress = p.seconds.toFloat() / top,
                modifier = GlanceModifier.defaultWeight().height(6.dp),
                color = WColors.accent,
                backgroundColor = WColors.track,
            )
            Text(TimeMath.hoursMinutes(p.seconds), style = small(WColors.muted), maxLines = 1, modifier = GlanceModifier.padding(start = 8.dp))
        }
    } }
}

/** How many 20dp bar rows fit in [space], between 1 and 6. */
private fun barsThatFit(space: androidx.compose.ui.unit.Dp): Int = (space.value / 20f).toInt().coerceIn(1, 6)

@Composable
private fun StartChip(p: ProjectActivity) {
    val action = actionRunCallback<StartCallback>(
        actionParametersOf(WidgetKeys.PROJECT_ID to p.projectId, WidgetKeys.ACTIVITY_ID to p.activityId, WidgetKeys.LABEL to p.label)
    )
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().background(ImageProvider(R.drawable.w_chip)).padding(horizontal = 10.dp, vertical = 7.dp).clickable(action),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(ImageProvider(R.drawable.ic_play), contentDescription = null, colorFilter = ColorFilter.tint(WColors.accent), modifier = GlanceModifier.size(14.dp))
            Spacer(GlanceModifier.width(8.dp))
            Text(p.label, style = small(WColors.text), maxLines = 1)
        }
    }
}

@Composable
private fun Footer(m: WidgetModel) {
    val context = LocalContext.current
    Row(modifier = GlanceModifier.fillMaxWidth().clickable(actionRunCallback<RefreshCallback>()), verticalAlignment = Alignment.CenterVertically) {
        Text(statusOr(m, "Updated " + clock(context, m.snapshot.updatedAtMs)), style = TextStyle(color = statusColor(m), fontSize = 11.sp), maxLines = 1, modifier = GlanceModifier.defaultWeight())
        Image(ImageProvider(R.drawable.ic_refresh), contentDescription = "Refresh", colorFilter = ColorFilter.tint(WColors.muted), modifier = GlanceModifier.size(14.dp))
    }
}

/** Live-ticking elapsed time: a real Chronometer in RemoteViews, so it ticks with no app wake-ups. */
@Composable
private fun Chronometer(m: WidgetModel, r: RunningEntry, big: Boolean) {
    val context = LocalContext.current
    val rv = RemoteViews(context.packageName, if (big) R.layout.widget_chronometer_big else R.layout.widget_chronometer_small)
    val base = m.elapsedRealtimeMs - (m.nowMs - r.beginMs).coerceAtLeast(0)
    rv.setChronometer(R.id.chronometer, base, null, true)
    AndroidRemoteViews(rv)
}

// ---------- helpers ----------

private fun small(color: ColorProvider) = TextStyle(color = color, fontSize = 12.sp)

private fun statusColor(m: WidgetModel): ColorProvider = if (m.snapshot.status == Status.OK) WColors.muted else WColors.warn

/** The status line when something is wrong, otherwise [ok]. */
private fun statusOr(m: WidgetModel, ok: String): String = when (m.snapshot.status) {
    Status.OK -> ok
    Status.OFFLINE -> "Offline" + (m.snapshot.lastOkAtMs?.let { " · data from ${hhmm(it)}" } ?: "")
    Status.UNAUTHORIZED -> "Token rejected · open app"
    Status.FORBIDDEN -> "Not allowed · open app"
    Status.SERVER_ERROR -> "Server problem · tap to retry"
    Status.NOT_CONFIGURED -> "Not set up"
}

private fun clock(context: Context, ms: Long): String =
    if (ms <= 0) "never" else android.text.format.DateFormat.getTimeFormat(context).format(Date(ms))

private fun hhmm(ms: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms))
