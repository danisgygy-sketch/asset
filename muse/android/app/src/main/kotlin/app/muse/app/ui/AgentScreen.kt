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
    // the switch is saved, but Android may have stopped the service since: opening this screen starts it again
    LaunchedEffect(Unit) { if (agent.enabled && !agent.running.value) agent.setEnabled(true) }
    var readOnly by remember { mutableStateOf(agent.readOnly) }
    var token by remember { mutableIntStateOf(0) } // bumps when the token is rotated, so the commands re-read it
    fun copy(label: String, text: String, secret: Boolean) {
        val clip = ClipData.newPlainText(label, text)
        // the token stays off clipboard previews and keyboard suggestions
        if (secret && Build.VERSION.SDK_INT >= 33) clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        ctx.toast("Copied")
    }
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
                                    enabled -> "Starting… if this stays, turn it off and on"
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
                    val setup = remember(token) { agent.setupCommand }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(MuseIcons.Terminal)
                        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                            Text("Connect from Termux", style = MaterialTheme.typography.titleMedium)
                            Text(if (running) "Two pastes, then ask Claude Code" else "Turn on AI agent above first", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton({ reveal = !reveal }) { Icon(if (reveal) MuseIcons.VisibilityOff else MuseIcons.Visibility, if (reveal) "Hide" else "Show") }
                    }
                    if (reveal) SelectionContainer { Text("$setup\n${agent.claudeCommand}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
                    Text("1. Install Node and the bridge, and pair (keep it private: it holds your key)", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp))
                    Button(onClick = { copy("Muse setup", setup, secret = true) }, enabled = running, shape = androidx.compose.foundation.shape.CircleShape) {
                        Icon(MuseIcons.ContentCopy, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Copy setup command")
                    }
                    Text("2. Add Muse to Claude Code", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                    FilledTonalButton(onClick = { copy("Claude Code", agent.claudeCommand, secret = false) }, shape = androidx.compose.foundation.shape.CircleShape) {
                        Icon(MuseIcons.ContentCopy, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Copy Claude Code command")
                    }
                    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { agent.rotateToken(); token++; copy("Muse pairing", agent.pairCommand, secret = true); ctx.toast("New token copied. Paste it in Termux to pair again.") }, shape = androidx.compose.foundation.shape.CircleShape) { Text("New token") }
                        OutlinedButton(onClick = { copy("Update bridge", agent.fetchCommand, secret = false) }, enabled = running, shape = androidx.compose.foundation.shape.CircleShape) { Text("Update bridge") }
                        OutlinedButton(onClick = { copy("MCP config", agent.clientConfig, secret = false) }, shape = androidx.compose.foundation.shape.CircleShape) { Text("Other apps (JSON)") }
                        // the drawing skill: references and recipes Claude Code reads before it draws
                        OutlinedButton(onClick = { copy("Drawing skill", agent.skillCommand, secret = false) }, enabled = running, shape = androidx.compose.foundation.shape.CircleShape) { Text("Drawing skill") }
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
                            "Install Termux from F-Droid, and Claude Code in it: pkg install nodejs, then npm install -g @anthropic-ai/claude-code",
                            "Turn on AI agent above (Muse keeps a small notification while it listens)",
                            "Paste the setup command in Termux: it ends with \"OK: connected to Muse\"",
                            "Paste the Claude Code command, then run claude",
                            "Split the screen with Muse and ask, e.g. \"make a 4:5 concert poster in Muse\"",
                            "After updating Muse, tap Update bridge and paste it in Termux",
                        ).forEachIndexed { i, step -> Text("${i + 1}.  $step", style = MaterialTheme.typography.bodySmall) }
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
