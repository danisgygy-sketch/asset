package app.muse.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
    val projects = remember(tick) { app.muse.projectList().reversed().sortedByDescending { app.muse.modifiedAt(it.id) } } // newest edit first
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

    var tab by rememberSaveable { mutableIntStateOf(0) } // 0 home, 1 projects, 2 library
    var creating by remember { mutableStateOf(false) }
    val agentState = when { !running -> AgentState.OFF; connections > 0 -> AgentState.CONNECTED; else -> AgentState.WAITING }
    val projectMenu: @Composable (Project) -> Unit = { p ->
        var menu by remember { mutableStateOf(false) }
        Box {
            IconButton({ menu = true }) { Icon(MuseIcons.MoreVert, "More for ${p.name}") }
            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = p })
                DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menu = false; ctx.run("projects_duplicate", "projectId" to p.id) })
                DropdownMenuItem(text = { Text("Delete…") }, onClick = { menu = false; deleting = p })
            }
        }
    }

    var showExports by remember { mutableStateOf(false) }
    var showStylus by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(listOf("Muse", "Projects", "Library")[tab], style = MaterialTheme.typography.headlineSmall) }, actions = {
                Box {
                    IconButton({ menu = true }, enabled = !busy) { Icon(MuseIcons.Settings, "Settings") }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Back up all projects…") }, onClick = { menu = false; backup.launch("muse-backup.muse.zip") })
                        DropdownMenuItem(text = { Text("Restore from backup…") }, onClick = { menu = false; restore.launch(arrayOf("application/zip", "application/octet-stream")) })
                        DropdownMenuItem(text = { Text("Exports…") }, onClick = { menu = false; showExports = true })
                        DropdownMenuItem(text = { Text("Pen & touch settings…") }, onClick = { menu = false; showStylus = true })
                    }
                }
                if (showExports) ExportsSheet { showExports = false }
                if (showStylus) StylusSheet { showStylus = false }
            })
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(MuseIcons.Home, null) }, label = { Text("Home") })
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(MuseIcons.Folder, null) }, label = { Text("Projects") })
                NavigationBarItem(false, { creating = true }, {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                        Icon(MuseIcons.Add, null, tint = MaterialTheme.colorScheme.onPrimary)
                    }
                }, label = { Text("Create") })
                NavigationBarItem(tab == 2, { tab = 2 }, { Icon(MuseIcons.PhotoLibrary, null) }, label = { Text("Library") })
                NavigationBarItem(false, { open(Screen.Agent) }, {
                    BadgedBox(badge = { Badge(containerColor = agentState.color) }) { Icon(MuseIcons.AutoAwesome, null) }
                }, label = { Text("AI") })
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (app.muse.unreadableProjects.isNotEmpty()) Card(Modifier.padding(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text("Some project files could not be opened and were left untouched: " + app.muse.unreadableProjects.joinToString(), Modifier.padding(16.dp))
            }
            val content = Modifier.fillMaxSize().wrapContentWidth().widthIn(max = 840.dp)
            when (tab) {
                0 -> HomeTab(content, projects, agentState, tick, open = { open(screenFor(it)) }, create = { newKind = it }, agent = { open(Screen.Agent) }, seeAll = { tab = it })
                1 -> ProjectsTab(content, projects, projectMenu) { open(screenFor(it)) }
                else -> LibraryTab(content, tick)
            }
        }
    }

    if (creating) CreateSheet(onDismiss = { creating = false }) { creating = false; newKind = it }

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

enum class AgentState(val label: String, val color: Color) {
    OFF("Off", Color(0xFF8A8A8A)), WAITING("Waiting for an agent", Color(0xFFF59E0B)), CONNECTED("Connected", Color(0xFF22C55E))
}

/** "just now", "12 min ago", "3 h ago", "2 d ago". */
fun ago(t: Long, now: Long = System.currentTimeMillis()): String {
    val min = (now - t) / 60_000
    return when { t <= 0 -> ""; min < 5 -> "just now"; min < 60 -> "$min min ago"; min < 24 * 60 -> "${min / 60} h ago"; else -> "${min / (24 * 60)} d ago" }
}

private fun kindOf(p: Project) = when (p) { is DrawingProject -> "Drawing"; is DesignProject -> "Design"; is VideoProject -> "Video" }
private fun detailsOf(p: Project) = when (p) {
    is DrawingProject -> "${p.width}×${p.height} · ${p.layers.size} layer(s)"
    is DesignProject -> "${p.width}×${p.height} · ${p.layers.size} layer(s)"
    is VideoProject -> "${p.width}×${p.height} · ${formatMs(p.durationMs)} · ${p.clips.size} clip(s)"
}

@Composable
private fun SectionHeader(title: String, action: String? = null, onAction: () -> Unit = {}) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (action != null) TextButton(onAction) { Text(action) }
    }

@Composable
private fun HomeTab(
    modifier: Modifier, projects: List<Project>, agentState: AgentState, tick: Long,
    open: (Project) -> Unit, create: (String) -> Unit, agent: () -> Unit, seeAll: (Int) -> Unit,
) {
    val app = LocalContext.current.museApp
    val lastAgent = remember(tick) { app.muse.operationLog().lastOrNull { it.actor != USER } }
    val assets = remember(tick) { app.muse.assets.list().reversed().take(12) }
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Hero(projects.firstOrNull(), open = open, create = { create("drawing") }) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StartCard(MuseIcons.Brush, "Drawing", "Sketch, paint and ink", true, Modifier.weight(1f)) { create("drawing") }
                StartCard(MuseIcons.VideoLibrary, "Studio", "Posters and short videos", false, Modifier.weight(1f)) { create("design") }
            }
        }
        item {
            Card(onClick = agent, Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(MuseIcons.AutoAwesome, null, Modifier.size(28.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("AI assistant (MCP)", style = MaterialTheme.typography.titleMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(agentState.color))
                            Spacer(Modifier.width(6.dp))
                            Text(agentState.label + if (agentState != AgentState.OFF) " · " + (if (app.agent.readOnly) "read only" else "can edit") else "",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(lastAgent?.let { "Last: " + it.tool.replace('_', ' ') } ?: "Let Claude Code in Termux create and edit projects",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(MuseIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item { SectionHeader("Recent", if (projects.isNotEmpty()) "See all" else null) { seeAll(1) } }
        item {
            if (projects.isEmpty()) Text("No projects yet. Tap Drawing or Studio above, or ask your AI agent to make one.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(projects.take(10), key = { it.id }) { p ->
                    Column(Modifier.width(132.dp).clip(RoundedCornerShape(12.dp)).clickable { open(p) }) {
                        Thumb(p, size = 132.dp)
                        Text(p.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        Text(kindOf(p), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item { SectionHeader("Library", "See all") { seeAll(2) } }
        item {
            if (assets.isEmpty()) Text("Images, videos and audio you import or send from Drawing collect here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(assets, key = { it.id }) { AssetTile(it, Modifier.width(88.dp)) } }
        }
    }
}

/** The top of Home: carry on with the newest project, or start the first one. */
@Composable
private fun Hero(latest: Project?, open: (Project) -> Unit, create: () -> Unit) {
    val app = LocalContext.current.museApp
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (latest != null) { Thumb(latest, size = 104.dp); Spacer(Modifier.width(16.dp)) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (latest == null) "Your canvas is waiting" else "Continue", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(latest?.name ?: "Draw, design and edit, with an AI agent when you want one.", style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (latest != null) Text("${kindOf(latest)} · edited ${ago(app.muse.modifiedAt(latest.id))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Button(onClick = { if (latest != null) open(latest) else create() }) { Text(if (latest == null) "Start drawing" else "Open") }
            }
        }
    }
}

@Composable
private fun StartCard(icon: ImageVector, title: String, subtitle: String, strong: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(onClick = onClick, modifier = modifier.height(156.dp), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(
        containerColor = if (strong) colors.primary else colors.surfaceContainerHighest,
        contentColor = if (strong) colors.onPrimary else colors.onSurface,
    )) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Icon(icon, null, Modifier.size(32.dp))
            Spacer(Modifier.weight(1f))
            Text(title, style = MaterialTheme.typography.titleLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).alpha(0.75f))
                Icon(MuseIcons.Add, "New $title")
            }
        }
    }
}

private val FILTERS = listOf("All", "Drawings", "Designs", "Videos")

@Composable
private fun ProjectsTab(modifier: Modifier, projects: List<Project>, menu: @Composable (Project) -> Unit, open: (Project) -> Unit) {
    var filter by rememberSaveable { mutableStateOf("All") }
    val shown = projects.filter {
        when (filter) { "Drawings" -> it is DrawingProject; "Designs" -> it is DesignProject; "Videos" -> it is VideoProject; else -> true }
    }
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FILTERS.forEach { f -> FilterChip(filter == f, { filter = f }, label = { Text(f) }) }
            }
        }
        if (shown.isEmpty()) item { Text("Nothing here yet. Tap + to create one.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(shown, key = { it.id }) { p ->
            Card(onClick = { open(p) }, Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Thumb(p, size = 64.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${kindOf(p)} · ${detailsOf(p)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Edited ${ago(LocalContext.current.museApp.muse.modifiedAt(p.id))}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    menu(p)
                }
            }
        }
    }
}

private val ASSET_FILTERS = listOf("All" to null, "Images" to "image", "Videos" to "video", "Audio" to "audio", "Exported" to "exported")

@Composable
private fun LibraryTab(modifier: Modifier, tick: Long) {
    val ctx = LocalContext.current
    val app = ctx.museApp
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    val assets = remember(tick, filter) { app.muse.assets.list().filter { filter == null || it.type == filter }.reversed() }
    val jobs by app.exporter.jobs.collectAsState()
    // what Muse saved to the gallery (posters, videos), newest first; shown under All and Exported
    val exported = if (filter == null || filter == "exported") jobs.filter { it.state == "done" && it.uri != null }.asReversed() else emptyList()
    val (importing, import) = rememberImporter { ctx.toast("Added ${it.name}") }
    LazyVerticalGrid(GridCells.Adaptive(104.dp), modifier, contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ASSET_FILTERS.forEach { (label, type) -> FilterChip(filter == type, { filter = type }, label = { Text(label) }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${assets.size + exported.size} item(s)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    if (importing) CircularProgressIndicator(Modifier.size(24.dp))
                    else FilledTonalButton({ import(if (filter == "audio") AssetKind.AUDIO else AssetKind.CLIP) }) { Icon(MuseIcons.Add, null); Text("Import from phone") }
                }
            }
        }
        if (exported.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { Text("Exported", style = MaterialTheme.typography.titleSmall) }
            gridItems(exported, key = { "x" + it.id }) { ExportTile(it) }
            if (filter == null && assets.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Text("Assets", style = MaterialTheme.typography.titleSmall) }
        }
        if (filter == "exported" && exported.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("Nothing exported yet. Export a poster or video and it shows up here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (filter != "exported" && assets.isEmpty() && exported.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("Nothing here yet. Import from your phone, or send artwork from Drawing (⋮ → Send artwork to Asset Library).", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        gridItems(assets, key = { it.id }) { AssetTile(it) }
    }
}

/** A saved export: its gallery thumbnail, read off the main thread; tap opens it in the gallery or player. */
@Composable
private fun ExportTile(j: app.muse.core.ExportJob) {
    val ctx = LocalContext.current
    val thumb by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, j.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val uri = android.net.Uri.parse(j.uri)
                if (uri.scheme == "content" && android.os.Build.VERSION.SDK_INT >= 29) ctx.contentResolver.loadThumbnail(uri, android.util.Size(320, 320), null)
                else if (j.format != "mp4") android.graphics.BitmapFactory.decodeFile(uri.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 })
                else null
            }.getOrNull()?.asImageBitmap()
        }
    }
    Column(Modifier.clickable { ctx.openExport(j, false) }) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            thumb?.let { Image(it, j.fileName, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
                ?: Icon(if (j.format == "mp4") MuseIcons.Movie else MuseIcons.PhotoLibrary, j.fileName, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(j.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        Text(j.format.uppercase() + " · " + (j.savedTo ?: ""), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateSheet(onDismiss: () -> Unit, pick: (String) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Create", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp))
            listOf(
                Triple("drawing", MuseIcons.Brush, "Drawing" to "A blank canvas with layers, brushes and rulers"),
                Triple("design", MuseIcons.Palette, "Poster or image" to "Posters, thumbnails and social posts, from blank or a template"),
                Triple("video", MuseIcons.Movie, "Short video" to "Reels and stories with text, stickers and music"),
            ).forEach { (kind, icon, text) ->
                Card(onClick = { pick(kind) }, Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                            Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimary)
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(text.first, style = MaterialTheme.typography.titleMedium)
                            Text(text.second, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewProjectDialog(kind: String, onDismiss: () -> Unit, onCreate: (kind: String, name: String, preset: String?, w: Int?, h: Int?, template: String?) -> Unit) {
    var chosen by remember { mutableStateOf(kind) }
    var name by remember { mutableStateOf(when (kind) { "drawing" -> "Untitled drawing"; "video" -> "Untitled video"; else -> "Untitled design" }) }
    var preset by remember { mutableStateOf<String?>(when (kind) { "drawing" -> null; "video" -> "9:16"; else -> "4:5" }) }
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
                    // named sizes (social, thumbnails, covers, print): they also bring their safe-area and bleed guides
                    CANVAS_PRESETS.filter { chosen != "video" || it.group != "Print" }.forEach { c -> FilterChip(preset == c.id, { preset = c.id }, label = { Text(c.name) }) }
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
