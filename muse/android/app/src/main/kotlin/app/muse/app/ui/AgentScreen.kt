package app.muse.app.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.muse.app.museApp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AgentScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.museApp
    val agent = app.agent
    val running by agent.running.collectAsState()
    val connections by agent.connections.collectAsState()
    val error by agent.error.collectAsState()
    var enabled by remember { mutableStateOf(agent.enabled) }
    var readOnly by remember { mutableStateOf(agent.readOnly) }
    var command by remember { mutableStateOf(agent.pairCommand) }
    val tick = rememberTick()
    val log = remember(tick) { app.muse.operationLog().reversed().take(100) }
    val canUndoAgent = remember(tick) { app.muse.canUndoAgent() }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { /* the service runs either way */ }
    val time = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Scaffold(topBar = { TopAppBar(title = { Text("AI agent") }, navigationIcon = { BackButton(back) }) }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize().wrapContentWidth().widthIn(max = 840.dp), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Allow AI agent", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Switch(enabled, {
                                if (it && Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                                enabled = it; agent.setEnabled(it)
                            })
                        }
                        Text(
                            when {
                                error != null -> error!!
                                running && connections > 0 -> "Listening on 127.0.0.1:${agent.server.port} · $connections agent(s) connected"
                                running -> "Listening on 127.0.0.1:${agent.server.port} · no agent connected"
                                else -> "Off. Only apps holding the pairing token can connect when this is on."
                            },
                            color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Read-only")
                                Text("Agents can look at projects but not change them.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(readOnly, { readOnly = it; agent.readOnly = it })
                        }
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Pair Termux", style = MaterialTheme.typography.titleMedium)
                        Text("Run this once in Termux (or your proot shell). Keep it private: it lets an app edit your projects.", style = MaterialTheme.typography.bodySmall)
                        // the token stays hidden on screen (screen sharing, screenshots) unless asked for
                        var reveal by remember { mutableStateOf(false) }
                        SelectionContainer { Text(if (reveal) command else command.replace(agent.token, "••••••••"), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                val clip = ClipData.newPlainText("Muse pairing", command)
                                if (Build.VERSION.SDK_INT >= 33) clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
                                ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                                ctx.toast("Copied")
                            }) { Text("Copy pairing command") }
                            OutlinedButton(onClick = { agent.rotateToken(); command = agent.pairCommand; ctx.toast("New token. Pair again in Termux.") }) { Text("New token") }
                            TextButton(onClick = { reveal = !reveal }) { Text(if (reveal) "Hide" else "Show") }
                        }
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Set up once in Termux", style = MaterialTheme.typography.titleMedium)
                        listOf(
                            "1. Install Node.js 18 or newer: pkg install nodejs (or apt install nodejs inside proot).",
                            "2. Install the bridge from the project repo: cd muse/bridge && npm install && npm install -g .",
                            "3. Paste the pairing command above. It prints OK when Muse answers.",
                            "4. Add it to your agent: claude mcp add muse -- muse-bridge",
                            "5. Keep Muse and Termux side by side in split screen and ask for a poster.",
                        ).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Activity", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { ctx.run("projects_undo_last_agent_transaction")?.let { ctx.toast("Undid ${it.str("undone")}") } }, enabled = canUndoAgent) {
                        Text("Undo last AI change")
                    }
                }
            }
            if (log.isEmpty()) item { Text("No edits yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(log, key = { it.seq }) { e ->
                ListItem(
                    headlineContent = { Text((if (e.ok) "" else "✗ ") + e.tool) },
                    supportingContent = { Text(e.summary, maxLines = 2, style = MaterialTheme.typography.bodySmall) },
                    overlineContent = { Text("${time.format(Date(e.time))} · ${if (e.actor.startsWith("agent:")) "AI agent" else "You"}") },
                )
            }
        }
    }
}
