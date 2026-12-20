package dev.axtell.kimaiwidget.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.axtell.kimaiwidget.R

/** Opened by the widget's start button: pick a recent pair, or a project then an activity. */
class StartActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AppTheme { StartPickerDialog(vm, onDismiss = { finish() }) } }
    }
}

@Composable
fun StartPickerDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val activities by vm.activities.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var projectId by rememberSaveable { mutableStateOf<Int?>(null) }
    var projectName by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.loadProjects() }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = {
            if (projectId != null) TextButton(onClick = { projectId = null; vm.clearActivities() }) { Text("Back") }
            else TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        title = { Text(if (projectId == null) "Start timer" else projectName) },
        text = {
            Column {
                message?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp)) }
                if (busy) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    if (projectId == null) {
                        if (snapshot.recentPairs.isNotEmpty()) {
                            item { Label("Recent") }
                            items(snapshot.recentPairs) { p ->
                                PickRow(p.label, play = true) { vm.start(p.projectId, p.activityId, onDismiss) }
                            }
                            item { Label("All projects") }
                        }
                        val list = projects
                        if (list == null) item { Text("Loading projects…") }
                        else if (list.isEmpty()) item { Text("No projects found.") }
                        else items(list, key = { it.id }) { p ->
                            PickRow(p.name + (p.parentTitle?.let { "  ($it)" } ?: ""), play = false) {
                                projectId = p.id; projectName = p.name; vm.loadActivities(p.id)
                            }
                        }
                    } else {
                        val list = activities
                        if (list == null) item { Text("Loading activities…") }
                        else if (list.isEmpty()) item { Text("No activities for this project.") }
                        else items(list, key = { it.id }) { a ->
                            PickRow(a.name, play = true) { vm.start(projectId!!, a.id, onDismiss) }
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
}

@Composable
private fun PickRow(text: String, play: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (play) {
            Icon(painterResource(R.drawable.ic_play), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    HorizontalDivider()
}
