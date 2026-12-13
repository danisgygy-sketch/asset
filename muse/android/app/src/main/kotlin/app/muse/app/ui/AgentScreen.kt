package app.muse.app.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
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
import app.muse.app.MuseMark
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

    Scaffold(topBar = { TopAppBar(title = { Text("AI agent", style = MaterialTheme.typography.headlineSmall) }, navigationIcon = { BackButton(back) }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)) }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize().wrapContentWidth().widthIn(max = 840.dp), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                AgentCard(Modifier.background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surfaceContainerLowest)))) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MuseMark(40.dp)
                        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                            Text("Muse AI", style = MaterialTheme.typography.titleLarge)
                            Text(
                                when {
                                    error != null -> error!!
                                    running && connections > 0 -> "$connections connected · port ${agent.server.port}"
                                    running -> "Waiting · port ${agent.server.port}"
                                    else -> "Off"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(enabled, {
                            if (it && Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                            enabled = it; agent.setEnabled(it)
                        })
                    }
                }
            }
            item {
                AgentCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(MuseIcons.ShieldCheck)
                        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                            Text("Read-only mode", style = MaterialTheme.typography.titleMedium)
                            Text("Agents can view, not change", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(readOnly, { readOnly = it; agent.readOnly = it })
                    }
                }
            }
            item {
                AgentCard {
                    // the token stays hidden on screen (screen sharing, screenshots) unless asked for
                    var reveal by remember { mutableStateOf(false) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(MuseIcons.Terminal)
                        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                            Text("Pair Termux", style = MaterialTheme.typography.titleMedium)
                            Text("Keep it private", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton({ reveal = !reveal }) { Icon(if (reveal) MuseIcons.VisibilityOff else MuseIcons.Visibility, if (reveal) "Hide" else "Show") }
                    }
                    if (reveal) SelectionContainer { Text(command, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
                    FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val clip = ClipData.newPlainText("Muse pairing", command)
                            if (Build.VERSION.SDK_INT >= 33) clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
                            ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                            ctx.toast("Copied")
                        }, shape = androidx.compose.foundation.shape.CircleShape) { Icon(MuseIcons.ContentCopy, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Copy pairing command") }
                        OutlinedButton(onClick = { agent.rotateToken(); command = agent.pairCommand; ctx.toast("New token. Pair again in Termux.") }, shape = androidx.compose.foundation.shape.CircleShape) { Text("New token") }
                    }
                }
            }
            item {
                var open by remember { mutableStateOf(false) }
                AgentCard(Modifier.clickable { open = !open }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(MuseIcons.BookOpen)
                        Text("Setup guide", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(horizontal = 16.dp))
                        Icon(if (open) MuseIcons.ExpandLess else MuseIcons.ExpandMore, null)
                    }
                    if (open) Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "pkg install nodejs",
                            "cd muse/bridge && npm install && npm install -g .",
                            "Paste the pairing command",
                            "claude mcp add muse -- muse-bridge",
                        ).forEachIndexed { i, step -> Text("${i + 1}.  $step", style = MaterialTheme.typography.bodySmall, fontFamily = if (i == 2) null else FontFamily.Monospace) }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Activity", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = { ctx.run("projects_undo_last_agent_transaction")?.let { ctx.toast("Undid ${it.str("undone")}") } }, enabled = canUndoAgent) {
                        Icon(MuseIcons.Undo, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Undo AI")
                    }
                }
            }
            if (log.isEmpty()) item { EmptyHint(MuseIcons.Sparkle, "meditating", "What the AI does will be listed here.") }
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

@Composable
private fun AgentCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest).then(modifier).padding(16.dp), content = content)

@Composable
private fun IconTile(icon: androidx.compose.ui.graphics.vector.ImageVector) =
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
    }
