package dev.axtell.kimaiwidget.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.axtell.kimaiwidget.R
import dev.axtell.kimaiwidget.data.EntrySummary
import dev.axtell.kimaiwidget.data.Snapshot
import dev.axtell.kimaiwidget.data.Status
import dev.axtell.kimaiwidget.data.TimeMath
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppTheme { App(vm) } }
    }

    override fun onStart() {
        super.onStart()
        vm.refresh()
    }
}

@Composable
private fun App(vm: MainViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(!settings.hasToken) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = showSettings && settings.hasToken) { showSettings = false }
    when {
        showSettings -> SettingsScreen(vm, canGoBack = settings.hasToken, onDone = { showSettings = false })
        else -> HomeScreen(vm, onSettings = { showSettings = true }, onPick = { showPicker = true })
    }
    if (showPicker) StartPickerDialog(vm, onDismiss = { showPicker = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(vm: MainViewModel, onSettings: () -> Unit, onPick: () -> Unit) {
    val s by vm.snapshot.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        message?.let { snack.showSnackbar(it); vm.consumeMessage() }
    }
    // Ticks once a second while the screen is visible, for the running timer and week total.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }

    val zone = TimeMath.zoneOrDefault(s.timezone)
    val ws = TimeMath.weekStart(java.time.Instant.ofEpochMilli(now).atZone(zone), settings.weekStart)
    val totals = s.totalsAt(now, ws.toInstant().toEpochMilli(), TimeMath.weekEnd(ws).toInstant().toEpochMilli())

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Timesheet") },
                actions = {
                    IconButton(onClick = { vm.refresh() }, enabled = !busy) {
                        Icon(painterResource(R.drawable.ic_refresh), contentDescription = "Refresh")
                    }
                    IconButton(onClick = onSettings) {
                        Icon(painterResource(R.drawable.ic_settings), contentDescription = "Settings")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            statusBanner(s)?.let { text -> item { Banner(text, onSettings, s.status) } }
            item { TimerCard(vm, s, now, busy, onPick) }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("This week", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text(TimeMath.hoursMinutes(totals.totalSeconds), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(8.dp))
                        if (totals.projects.isEmpty()) Text("No time recorded yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val top = (totals.projects.maxOfOrNull { it.seconds } ?: 1L).coerceAtLeast(1L)
                        totals.projects.forEach { p ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(p.name, modifier = Modifier.width(110.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                LinearProgressIndicator(
                                    progress = { p.seconds.toFloat() / top },
                                    modifier = Modifier.weight(1f).height(6.dp),
                                )
                                Text(TimeMath.hoursMinutes(p.seconds), modifier = Modifier.padding(start = 10.dp), fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
            if (s.recentEntries.isNotEmpty()) {
                item { Text("Recent entries", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp)) }
                items(s.recentEntries, key = { it.id }) { e -> EntryRow(e, now); HorizontalDivider() }
            }
            item {
                Text(
                    "Updated " + (if (s.updatedAtMs > 0) DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(s.updatedAtMs)) else "never") +
                        (s.userName?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun statusBanner(s: Snapshot): String? = when (s.status) {
    Status.OK -> null
    Status.OFFLINE -> "Offline. Showing data from " +
        (s.lastOkAtMs?.let { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it)) } ?: "earlier") + "."
    else -> s.statusDetail ?: "Something went wrong."
}

@Composable
private fun Banner(text: String, onSettings: () -> Unit, status: Status) {
    val needsSettings = status == Status.UNAUTHORIZED || status == Status.NOT_CONFIGURED || status == Status.FORBIDDEN
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer)
            if (needsSettings) OutlinedButton(onClick = onSettings) { Text("Settings") }
        }
    }
}

@Composable
private fun TimerCard(vm: MainViewModel, s: Snapshot, now: Long, busy: Boolean, onPick: () -> Unit) {
    val r = s.running.firstOrNull()
    Card {
        Column(Modifier.padding(16.dp)) {
            if (r != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text("${r.projectName} · ${r.activityName}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(TimeMath.elapsed((now - r.beginMs) / 1000), fontSize = 44.sp, fontWeight = FontWeight.Bold)
                r.customerName?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { vm.stop(r.id) }, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary, contentColor = MaterialTheme.colorScheme.surface),
                ) {
                    Icon(painterResource(R.drawable.ic_stop), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Stop")
                }
            } else {
                Text("Not tracking", style = MaterialTheme.typography.titleLarge)
            }
            if (s.recentPairs.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("Start again", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                s.recentPairs.take(4).forEach { p ->
                    OutlinedButton(onClick = { vm.start(p.projectId, p.activityId) }, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                        Icon(painterResource(R.drawable.ic_play), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(p.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = onPick, enabled = !busy && s.status != Status.NOT_CONFIGURED, modifier = Modifier.fillMaxWidth()) {
                Text("Start… choose project and activity")
            }
        }
    }
}

@Composable
private fun EntryRow(e: EntrySummary, now: Long) {
    val secs = if (e.running) (now - e.beginMs) / 1000 else e.durationSeconds
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${e.projectName} · ${e.activityName}", maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(e.beginMs)) +
                    (e.description?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            if (e.running) "running" else TimeMath.hoursMinutes(secs),
            color = if (e.running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (e.running) FontWeight.Bold else FontWeight.Normal,
        )
    }
}
