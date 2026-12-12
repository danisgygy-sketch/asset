package app.muse.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.muse.app.Screen
import app.muse.app.museApp
import app.muse.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(open: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.museApp
    val tick = rememberTick()
    val projects = remember(tick) { app.muse.projectList().reversed() }
    val running by app.agent.running.collectAsState()
    val connections by app.agent.connections.collectAsState()
    var newKind by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<Project?>(null) }
    var deleting by remember { mutableStateOf<Project?>(null) }

    fun screenFor(p: Project) = when (p) { is DrawingProject -> Screen.Drawing(p.id); is DesignProject -> Screen.Studio(p.id); is VideoProject -> Screen.Video(p.id) }

    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    /** Runs a backup or restore off the main thread and reports the outcome. */
    fun io(work: () -> String) {
        busy = true
        scope.launch {
            val msg = withContext(Dispatchers.IO) { try { work() } catch (e: Exception) { e.message ?: "Failed: ${e.javaClass.simpleName}" } }
            busy = false
            ctx.toast(msg)
        }
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) io { ctx.contentResolver.openOutputStream(uri)!!.use { app.muse.exportBundle(it) }; "Backed up ${app.muse.projectList().size} project(s)" }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) io {
            val r = ctx.contentResolver.openInputStream(uri)!!.use { app.muse.importBundle(it, ctx.cacheDir) }
            "Restored ${r.projects} project(s) and ${r.assets} new asset(s)" + if (r.renamed > 0) "; ${r.renamed} already here were added as copies" else ""
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Muse") }, actions = {
            Box {
                TextButton(onClick = { menu = true }, enabled = !busy) { Text("⋮") }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Back up all projects…") }, onClick = { menu = false; backup.launch("muse-backup.muse.zip") })
                    DropdownMenuItem(text = { Text("Restore from backup…") }, onClick = { menu = false; restore.launch(arrayOf("application/zip", "application/octet-stream")) })
                }
            }
        })
    }) { pad ->
        if (busy) LinearProgressIndicator(Modifier.padding(pad).fillMaxWidth())
        LazyColumn(Modifier.padding(pad).fillMaxSize().wrapContentWidth().widthIn(max = 840.dp), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    WorkspaceCard("Drawing", "Brushes, layers and original artwork", Modifier.weight(1f)) { newKind = "drawing" }
                    WorkspaceCard("Studio", "Posters, thumbnails and short videos", Modifier.weight(1f)) { newKind = "design" }
                }
            }
            item {
                OutlinedCard(onClick = { open(Screen.Agent) }, Modifier.fillMaxWidth()) {
                    ListItem(
                        headlineContent = { Text("AI agent") },
                        supportingContent = {
                            Text(
                                when {
                                    !running -> "Off. Let Claude Code in Termux create and edit projects."
                                    connections > 0 -> "$connections agent(s) connected"
                                    else -> "On, waiting for an agent to connect"
                                }
                            )
                        },
                        trailingContent = { Text(if (running) "ON" else "OFF", color = if (running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline) },
                    )
                }
            }
            if (app.muse.unreadableProjects.isNotEmpty()) item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text("Some project files could not be opened and were left untouched: " + app.muse.unreadableProjects.joinToString(), Modifier.padding(16.dp))
                }
            }
            item { Text("Projects", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            if (projects.isEmpty()) item {
                Text("No projects yet. Start a drawing or a design above, or ask your AI agent to make one.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(projects, key = { it.id }) { p ->
                var menu by remember { mutableStateOf(false) }
                ListItem(
                    modifier = Modifier.clickable { open(screenFor(p)) },
                    leadingContent = { Thumb(p) },
                    headlineContent = { Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Text(when (p) {
                            is DrawingProject -> "Drawing · ${p.width}×${p.height} · ${p.layers.size} layer(s)"
                            is DesignProject -> "Studio · ${p.width}×${p.height} · ${p.layers.size} layer(s)"
                            is VideoProject -> "Video · ${p.width}×${p.height} · ${formatMs(p.durationMs)} · ${p.clips.size} clip(s)"
                        })
                    },
                    trailingContent = {
                        Box {
                            IconButton({ menu = true }) { Icon(MuseIcons.MoreVert, "More for ${p.name}") }
                            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = p })
                                DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menu = false; ctx.run("projects_duplicate", "projectId" to p.id) })
                                DropdownMenuItem(text = { Text("Delete…") }, onClick = { menu = false; deleting = p })
                            }
                        }
                    },
                )
            }
        }
    }

    newKind?.let { kind ->
        NewProjectDialog(kind, onDismiss = { newKind = null }) { chosen, name, preset, w, h, template ->
            val tool = when { template != null -> "studio_create_from_template"; chosen == "drawing" -> "drawing_create_document"; chosen == "video" -> "studio_create_video_project"; else -> "studio_create_design_project" }
            val r = if (template != null) ctx.run(tool, "templateId" to template, "name" to name) else ctx.run(tool, "name" to name, "preset" to preset, "width" to w, "height" to h)
            if (r != null) {
                newKind = null
                val pid = r.str("projectId")
                open(when (chosen) { "drawing" -> Screen.Drawing(pid); "video" -> Screen.Video(pid); else -> Screen.Studio(pid) })
            }
        }
    }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete “${p.name}”?") },
            text = { Text("The project is removed from this phone. Images it sent to the Asset Library stay there.") },
            confirmButton = { TextButton(onClick = { ctx.run("projects_delete", "projectId" to p.id); deleting = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
    renaming?.let { p ->
        TextDialog("Rename", p.name, onDismiss = { renaming = null }) { ctx.run("projects_rename", "projectId" to p.id, "name" to it); renaming = null }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkspaceCard(title: String, subtitle: String, modifier: Modifier, onClick: () -> Unit) {
    ElevatedCard(onClick = onClick, modifier = modifier.heightIn(min = 132.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Text("New +", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewProjectDialog(kind: String, onDismiss: () -> Unit, onCreate: (kind: String, name: String, preset: String?, w: Int?, h: Int?, template: String?) -> Unit) {
    var chosen by remember { mutableStateOf(kind) }
    var name by remember { mutableStateOf(if (kind == "drawing") "Untitled drawing" else "Untitled design") }
    var preset by remember { mutableStateOf<String?>(if (kind == "drawing") null else "4:5") }
    var w by remember { mutableStateOf("2048") }
    var h by remember { mutableStateOf("2048") }
    var template by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(when (chosen) { "drawing" -> "New drawing"; "video" -> "New video"; else -> "New design" }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (kind != "drawing") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(chosen == "design", { chosen = "design"; template = null; if (name == "Untitled video") name = "Untitled design"; preset = "4:5" }, label = { Text("Poster / image") })
                    FilterChip(chosen == "video", { chosen = "video"; template = null; if (name == "Untitled design") name = "Untitled video"; preset = "9:16" }, label = { Text("Short video") })
                }
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                if (kind != "drawing") {
                    Text("Start from", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(template == null, { template = null }, label = { Text("Blank") })
                        TEMPLATES.filter { it.kind == chosen }.forEach { t -> FilterChip(template == t.id, { template = t.id; if (name.startsWith("Untitled") || TEMPLATES.any { it.title == name }) name = t.title }, label = { Text(t.title) }) }
                    }
                }
                if (template == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PRESETS.forEach { (k, v) -> FilterChip(preset == k, { preset = k }, label = { Text("$k  ${v.first}×${v.second}") }) }
                    FilterChip(preset == null, { preset = null }, label = { Text("Custom") })
                }
                if (template == null && preset == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val num = KeyboardOptions(keyboardType = KeyboardType.Number)
                    OutlinedTextField(w, { w = it.filter(Char::isDigit).take(4) }, label = { Text("Width") }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                    OutlinedTextField(h, { h = it.filter(Char::isDigit).take(4) }, label = { Text("Height") }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(chosen, name, preset, if (preset == null) w.toIntOrNull() else null, if (preset == null) h.toIntOrNull() else null, template) }) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun TextDialog(title: String, initial: String, singleLine: Boolean = true, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, singleLine = singleLine, minLines = if (singleLine) 1 else 3, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { onDone(text) }, enabled = text.isNotBlank()) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
