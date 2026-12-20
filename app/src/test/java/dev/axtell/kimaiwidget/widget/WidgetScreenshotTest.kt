package dev.axtell.kimaiwidget.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import dev.axtell.kimaiwidget.data.ProjectActivity
import dev.axtell.kimaiwidget.data.ProjectTotal
import dev.axtell.kimaiwidget.data.RunningEntry
import dev.axtell.kimaiwidget.data.Snapshot
import dev.axtell.kimaiwidget.data.Status
import dev.axtell.kimaiwidget.data.TimeMath
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.DayOfWeek
import java.util.TimeZone

/**
 * Renders the real Glance widget content to RemoteViews, inflates them as a launcher would and
 * records PNGs with Roborazzi: every size, light and dark, running and idle.
 * Output: app/screenshots/widget-<size>-<state>-<theme>.png
 */
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class WidgetScreenshotTest {

    private val now = TimeMath.parseKimai("2026-12-17T18:30:00+0000")!! // Thursday 10:30 am in the test timezone
    private val weekStart = TimeMath.parseKimai("2026-12-14T08:00:00+0000")!!
    private val weekEnd = TimeMath.parseKimai("2026-12-21T08:00:00+0000")!!

    private val pairs = listOf(
        ProjectActivity(2, "Newsletter", 3, "Writing", "Northwind Bakery"),
        ProjectActivity(3, "Internal", 4, "Bookkeeping", "Example Co"),
        ProjectActivity(1, "Website", 5, "Design", "Northwind Bakery"),
    )
    private val finished = listOf(
        ProjectTotal(1, "Website", 9 * 3600 + 15 * 60),
        ProjectTotal(2, "Newsletter", 3 * 3600 + 30 * 60),
        ProjectTotal(3, "Internal", 1 * 3600 + 45 * 60),
        ProjectTotal(4, "Mobile app", 50 * 60),
    )
    private val running = RunningEntry(
        id = 42, beginMs = now - (1 * 3600 + 24 * 60 + 7) * 1000L,
        projectId = 1, projectName = "Website", activityId = 1, activityName = "Development", customerName = "Northwind Bakery",
    )

    private fun snapshot(isRunning: Boolean, status: Status = Status.OK) = Snapshot(
        updatedAtMs = now - 4 * 60_000, lastOkAtMs = now - 4 * 60_000, status = status,
        running = if (isRunning) listOf(running) else emptyList(),
        weekStartMs = weekStart, weekEndMs = weekEnd, weekFinished = finished, recentPairs = pairs,
        timezone = "America/Los_Angeles",
    )

    private val sizes = linkedMapOf(
        "small" to DpSize(130.dp, 57.dp),
        "wide" to DpSize(276.dp, 57.dp),
        "medium" to DpSize(276.dp, 130.dp),
        "large" to DpSize(276.dp, 276.dp),
    )

    @Before fun fixZone() { TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles")) }

    @Test fun light() = runTest { renderAll("light") }

    @Test fun dark() = runTest {
        RuntimeEnvironment.setQualifiers("+night")
        renderAll("dark")
    }

    @Test fun states() = runTest {
        render("wide", sizes.getValue("wide"), snapshot(false, Status.OFFLINE), "offline-light")
        render("wide", sizes.getValue("wide"), snapshot(false, Status.UNAUTHORIZED), "token-light")
        render("small", sizes.getValue("small"), Snapshot(status = Status.NOT_CONFIGURED, statusDetail = "Tap to add your server and API token."), "setup-light")
    }

    private suspend fun renderAll(theme: String) {
        for ((name, size) in sizes) {
            render(name, size, snapshot(true), "running-$theme")
            render(name, size, snapshot(false), "idle-$theme")
        }
    }

    private suspend fun render(name: String, size: DpSize, s: Snapshot, suffix: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val model = WidgetModel.of(s, now, elapsedRealtimeMs = 10_000_000L, weekStartDay = DayOfWeek.MONDAY)
        val result = GlanceRemoteViews().compose(context, size) { WidgetContent(model) }
        val parent = FrameLayout(context)
        val view = result.remoteViews.apply(context, parent)
        val density = context.resources.displayMetrics.density
        val w = (size.width.value * density).toInt()
        val h = (size.height.value * density).toInt()
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        // Chronometer text is set from SystemClock on attach; set it to the elapsed time explicitly.
        fixChronometers(view, (now - running.beginMs) / 1000)

        val pad = (16 * density).toInt()
        val bmp = Bitmap.createBitmap(w + 2 * pad, h + 2 * pad, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        // A neutral wallpaper behind the widget so its edges show.
        canvas.drawColor(if (suffix.endsWith("dark")) Color.rgb(0x3a, 0x40, 0x48) else Color.rgb(0xc9, 0xd3, 0xdc))
        canvas.translate(pad.toFloat(), pad.toFloat())
        view.draw(canvas)
        bmp.captureRoboImage("screenshots/widget-$name-$suffix.png")
    }

    private fun fixChronometers(v: View, seconds: Long) {
        if (v is android.widget.Chronometer) {
            v.text = TimeMath.elapsed(seconds)
        } else if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) fixChronometers(v.getChildAt(i), seconds)
        }
        // Re-layout after text change.
        if (v is android.view.ViewGroup && v.parent == null) {
            v.measure(View.MeasureSpec.makeMeasureSpec(v.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(v.height, View.MeasureSpec.EXACTLY))
            v.layout(0, 0, v.width, v.height)
        }
    }
}
