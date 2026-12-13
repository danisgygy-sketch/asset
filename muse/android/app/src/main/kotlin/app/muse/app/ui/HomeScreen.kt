package app.muse.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.muse.app.Screen
import app.muse.app.MuseWordmark
import app.muse.app.MuseViolet
import app.muse.app.MuseMark
import app.muse.app.MuseGradient
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Brush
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
    val jobs by app.exporter.jobs.collectAsState()
    var newKind by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<Project?>(null) }
    var deleting by remember { mutableStateOf<Project?>(null) }
    val prefs = remember { ctx.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE) }
    var userName by remember { mutableStateOf(prefs.getString("name", "").orEmpty()) }
    var naming by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf<String?>(null) } // not null while the search field is open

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
    // "Image": pick a photo and open it in a design of the photo's own size
    val (_, importPhoto) = rememberImporter { a ->
        if (a.type != "image") { ctx.toast("Pick a photo"); return@rememberImporter }
        val scale = minOf(1f, Limits.MAX_CANVAS.toFloat() / maxOf(a.width, a.height))
        val w = (a.width * scale).toInt().coerceAtLeast(Limits.MIN_CANVAS); val h = (a.height * scale).toInt().coerceAtLeast(Limits.MIN_CANVAS)
        val pid = ctx.run("studio_create_design_project", "name" to a.name.substringBeforeLast('.').take(60).ifBlank { "Photo" }, "width" to w, "height" to h)?.str("projectId") ?: return@rememberImporter
        ctx.run("studio_add_image_layer", "projectId" to pid, "assetId" to a.id, "x" to 0, "y" to 0, "width" to w, "height" to h)
        open(Screen.Studio(pid))
    }
    val start: (String) -> Unit = { k -> if (k == "image") importPhoto(AssetKind.IMAGE) else newKind = k }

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
    var showCredits by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            Row(Modifier.statusBarsPadding().fillMaxWidth().height(64.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (tab == 0) MuseWordmark(24.dp) else Text(if (tab == 1) "Projects" else "Library", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.weight(1f))
                IconButton({ if (tab == 0) tab = 1; query = if (query == null) "" else null }) { Icon(MuseIcons.Search, "Search") }
                IconButton({ showExports = true }) {
                    BadgedBox(badge = { if (jobs.any { !it.finished }) Badge(containerColor = MaterialTheme.colorScheme.primary) }) { Icon(MuseIcons.Bell, "Exports") }
                }
                Box {
                    IconButton({ menu = true }, enabled = !busy) { Icon(MuseIcons.Settings, "Settings") }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Your name") }, onClick = { menu = false; naming = true })
                        DropdownMenuItem(text = { Text("Pen & touch") }, onClick = { menu = false; showStylus = true })
                        DropdownMenuItem(text = { Text("Back up") }, onClick = { menu = false; backup.launch("muse-backup.muse.zip") })
                        DropdownMenuItem(text = { Text("Restore") }, onClick = { menu = false; restore.launch(arrayOf("application/zip", "application/octet-stream")) })
                        DropdownMenuItem(text = { Text("Credits & licences") }, onClick = { menu = false; showCredits = true })
                    }
                }
                if (showExports) ExportsSheet { showExports = false }
                if (showStylus) StylusSheet { showStylus = false }
                if (showCredits) CreditsSheet { showCredits = false }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest, tonalElevation = 0.dp) {
                val item = NavigationBarItemDefaults.colors(indicatorColor = Color.Transparent, selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary)
                NavigationBarItem(tab == 0, { tab = 0; query = null }, { Icon(MuseIcons.Home, null) }, label = { Text("Home") }, colors = item)
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(MuseIcons.Folder, null) }, label = { Text("Projects") }, colors = item)
                NavigationBarItem(false, { creating = true }, {
                    Box(Modifier.size(52.dp).clip(CircleShape).background(MuseGradient), contentAlignment = Alignment.Center) {
                        Icon(MuseIcons.Add, "Create", tint = Color.White)
                    }
                }, colors = item)
                NavigationBarItem(tab == 2, { tab = 2 }, { Icon(MuseIcons.PhotoLibrary, null) }, label = { Text("Library") }, colors = item)
                NavigationBarItem(false, { open(Screen.Agent) }, {
                    BadgedBox(badge = { if (agentState != AgentState.OFF) Badge(containerColor = agentState.color) }) { Icon(MuseIcons.Sparkle, null) }
                }, label = { Text("AI") }, colors = item)
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (app.muse.unreadableProjects.isNotEmpty()) Card(Modifier.padding(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text("Some project files could not be opened and were left untouched: " + app.muse.unreadableProjects.joinToString(), Modifier.padding(16.dp))
            }
            if (tab != 0 && query != null) OutlinedTextField(query!!, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                placeholder = { Text("Search") }, singleLine = true, shape = CircleShape, leadingIcon = { Icon(MuseIcons.Search, null) },
                trailingIcon = { IconButton({ query = null }) { Icon(MuseIcons.Close, "Close search") } })
            val content = Modifier.fillMaxSize().wrapContentWidth().widthIn(max = 840.dp)
            val q = query.orEmpty().trim()
            when (tab) {
                0 -> HomeTab(content, projects, agentState, userName, open = { open(screenFor(it)) }, create = start, agent = { open(Screen.Agent) }, seeAll = { tab = it }, newProject = { creating = true })
                1 -> ProjectsTab(content, projects.filter { q.isEmpty() || it.name.contains(q, true) }, projectMenu) { open(screenFor(it)) }
                else -> LibraryTab(content, tick, q)
            }
        }
    }

    if (creating) CreateSheet(onDismiss = { creating = false }) { creating = false; start(it) }
    if (naming) TextDialog("Your name", userName, onDismiss = { naming = false }) { userName = it.trim().take(40); prefs.edit().putString("name", userName).apply(); naming = false }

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
            text = { Text("Images it sent to the Library stay.") },
            confirmButton = { TextButton(onClick = { ctx.run("projects_delete", "projectId" to p.id); deleting = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
    renaming?.let { p ->
        TextDialog("Rename", p.name, onDismiss = { renaming = null }) { ctx.run("projects_rename", "projectId" to p.id, "name" to it); renaming = null }
    }
}

enum class AgentState(val label: String, val color: Color) {
    OFF("Off", Color(0xFF8C88A8)), WAITING("Waiting", Color(0xFFF59E0B)), CONNECTED("Connected", Color(0xFF22C55E))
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
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (action != null) TextButton(onAction) { Text(action, color = MaterialTheme.colorScheme.onSurfaceVariant); Icon(MuseIcons.ChevronRight, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }

/** The hour the greeting is for; tests pin it so screenshots do not change through the day. */
internal var greetingHour: () -> Int = { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }

/** The four apps in one: draw, edit video, edit a photo, design. */
internal val START_KINDS = listOf(
    Triple("drawing", MuseIcons.PenNib, "Drawing"), Triple("video", MuseIcons.FilmStrip, "Video"),
    Triple("image", MuseIcons.Image, "Image"), Triple("design", MuseIcons.Shapes, "Studio"),
)

@Composable
internal fun StartTile(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Column(modifier.clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
    }

@Composable
private fun HomeTab(
    modifier: Modifier, projects: List<Project>, agentState: AgentState, userName: String,
    open: (Project) -> Unit, create: (String) -> Unit, agent: () -> Unit, seeAll: (Int) -> Unit, newProject: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    LazyColumn(modifier, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item {
            val h = greetingHour()
            val hello = when { h < 12 -> "Good morning"; h < 17 -> "Good afternoon"; else -> "Good evening" }
            Column {
                Text(if (userName.isBlank()) "$hello!" else "$hello,", style = if (userName.isBlank()) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Normal))
                if (userName.isNotBlank()) Text("$userName!", style = MaterialTheme.typography.headlineLarge)
                Text("Let's create something amazing today.", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        }
        item {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MuseGradient).clickable(onClick = newProject).padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Color.White), contentAlignment = Alignment.Center) { Icon(MuseIcons.Add, null, tint = MuseViolet) }
                Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    Text("New Project", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text("Start from scratch", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
                }
                Box(Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) { Icon(MuseIcons.ArrowRight, null, Modifier.size(20.dp), tint = Color.White) }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                START_KINDS.forEach { (k, icon, label) -> StartTile(icon, label, Modifier.weight(1f)) { create(k) } }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.horizontalGradient(listOf(colors.primaryContainer, colors.surfaceContainerLowest)))
                .clickable(onClick = agent).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                MuseMark(40.dp)
                Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    Text("Explore Muse AI", style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(agentState.color))
                        Text(agentState.label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
                    }
                }
                Icon(MuseIcons.ChevronRight, null, tint = colors.onSurfaceVariant)
            }
        }
        if (projects.isEmpty()) item { EmptyHint(MuseIcons.Folder, "reading", "Your first project will show up here.") }
        if (projects.isNotEmpty()) {
            item { SectionHeader("Recent", "See all") { seeAll(1) } }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(projects.take(10), key = { it.id }) { p ->
                        Column(Modifier.width(132.dp).clickable { open(p) }) {
                            Thumb(p, size = 132.dp)
                            Text(p.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                            Text(kindOf(p), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item { SectionHeader("Explore") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ExploreCard("Templates For You", MuseIcons.Swatches, listOf(Color(0xFF8DB4FF), Color(0xFF8E7DF6)), Modifier.weight(1f)) { create("design") }
                ExploreCard("Your Assets", MuseIcons.Images, listOf(Color(0xFF6E68B8), Color(0xFF3E3A7A)), Modifier.weight(1f)) { seeAll(2) }
            }
        }
    }
}

@Composable
private fun ExploreCard(title: String, icon: ImageVector, gradient: List<Color>, modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.height(120.dp).clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(gradient)).clickable(onClick = onClick)) {
        Icon(icon, null, Modifier.align(Alignment.TopEnd).padding(12.dp).size(56.dp), tint = Color.White.copy(alpha = 0.35f))
        Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.align(Alignment.BottomStart).padding(14.dp).fillMaxWidth(0.7f))
        Box(Modifier.align(Alignment.BottomEnd).padding(12.dp).size(28.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.9f)), contentAlignment = Alignment.Center) {
            Icon(MuseIcons.ArrowRight, null, Modifier.size(16.dp), tint = gradient.last())
        }
    }

/** A rounded pill filter: violet when on. */
@Composable
internal fun Pill(selected: Boolean, label: String, onClick: () -> Unit) = FilterChip(selected, onClick, label = { Text(label) }, shape = CircleShape,
    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
    border = FilterChipDefaults.filterChipBorder(true, selected, borderColor = Color.Transparent))

private val FILTERS = listOf("All", "Drawings", "Designs", "Videos")

@Composable
private fun ProjectsTab(modifier: Modifier, projects: List<Project>, menu: @Composable (Project) -> Unit, open: (Project) -> Unit) {
    var filter by rememberSaveable { mutableStateOf("All") }
    // a comic series gets its own pill, its episodes in order
    val series = projects.mapNotNull { (it as? DrawingProject)?.series }.distinct().sorted()
    val picked = filter.removePrefix("Series: ").takeIf { filter.startsWith("Series: ") }
    val shown = if (picked != null) projects.filter { (it as? DrawingProject)?.series == picked }.sortedBy { (it as DrawingProject).episode ?: Int.MAX_VALUE }
    else projects.filter {
        when (filter) { "Drawings" -> it is DrawingProject; "Designs" -> it is DesignProject; "Videos" -> it is VideoProject; else -> true }
    }
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (FILTERS + series.map { "Series: $it" }).forEach { f -> Pill(filter == f, f) { filter = f } }
            }
        }
        if (shown.isEmpty()) item { EmptyHint(MuseIcons.Folder, "plant", "No projects here yet.") }
        items(shown, key = { it.id }) { p ->
            Card(onClick = { open(p) }, Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Thumb(p, size = 64.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text((p as? DrawingProject)?.series?.let { "$it${p.episode?.let { e -> " · Ep $e" } ?: ""} · " }.orEmpty() + "${kindOf(p)} · ${detailsOf(p)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Edited ${ago(LocalContext.current.museApp.muse.modifiedAt(p.id))}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    menu(p)
                }
            }
        }
    }
}

private val ASSET_FILTERS = listOf("All" to null, "Images" to "image", "Videos" to "video", "Audio" to "audio", "Exported" to "exported",
    "Stickers" to "pack:stickers", "Comic" to "pack:comic", "Backgrounds" to "pack:backgrounds", "Doodles" to "pack:doodles")

@Composable
private fun LibraryTab(modifier: Modifier, tick: Long, query: String = "") {
    val ctx = LocalContext.current
    val app = ctx.museApp
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    // the user's own files, or one of the app's packs (stickers, comic, backgrounds) when its chip is picked
    val pack = filter?.removePrefix("pack:")?.takeIf { filter!!.startsWith("pack:") }
    val assets = remember(tick, filter, query) {
        app.muse.assets.list().filter { it.pack == pack && (pack != null || filter == null || it.type == filter) && it.name.contains(query, true) }.let { if (pack == null) it.reversed() else it }
    }
    val jobs by app.exporter.jobs.collectAsState()
    // what Muse saved to the gallery (posters, videos), newest first; shown under All and Exported
    val exported = if (filter == null || filter == "exported") jobs.filter { it.state == "done" && it.uri != null && it.fileName.contains(query, true) }.asReversed() else emptyList()
    val (importing, import) = rememberImporter { ctx.toast("Added ${it.name}") }
    LazyVerticalGrid(GridCells.Adaptive(104.dp), modifier, contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ASSET_FILTERS.forEach { (label, type) -> Pill(filter == type, label) { filter = type } }
            }
        }
        if (filter != "exported" && pack == null) item(key = "import") {
            Column(Modifier.clickable(enabled = !importing) { import(if (filter == "audio") AssetKind.AUDIO else AssetKind.CLIP) }) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                    if (importing) CircularProgressIndicator(Modifier.size(28.dp)) else Icon(MuseIcons.Upload, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Text("Import", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
            }
        }
        gridItems(exported, key = { "x" + it.id }) { ExportTile(it) }
        if (filter == "exported" && exported.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { EmptyHint(MuseIcons.Download, "unboxing", "Things you export show up here.") }
        gridItems(assets, key = { it.id }) { AssetTile(it) }
    }
}

/** Who made the shipped fonts, textures and stickers, and the licence texts that must travel with them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CreditsSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val text = remember {
        listOf("licenses/CREDITS.txt", "fonts/LICENSES.txt", "library/LICENSE-TWEMOJI.txt")
            .joinToString("\n\n") { p -> runCatching { ctx.assets.open(p).use { it.readBytes().decodeToString() } }.getOrDefault("") }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Credits & licences", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 12.dp))
            // shortcut: one long Text; split into a lazy list if the licence texts ever feel slow to open
            Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.heightIn(max = 560.dp).then(Modifier.verticalScroll(rememberScrollState())))
        }
    }
}

/** An empty list: a doodle from the shipped pack and one short line, or a faint icon if the file is missing. */
@Composable
internal fun EmptyHint(icon: ImageVector, art: String? = null, text: String? = null) {
    val ctx = LocalContext.current
    // Small (<100 KB) file, decoded once on first show.
    val img = remember(art) { art?.let { a -> runCatching { ctx.assets.open("library/doodles/$a.png").use { android.graphics.BitmapFactory.decodeStream(it).asImageBitmap() } }.getOrNull() } }
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // The doodles are black ink, so they sit on a light card in dark mode too.
        if (img != null) Box(Modifier.size(200.dp).clip(RoundedCornerShape(28.dp)).background(Color(0xFFF7F4F2)).padding(20.dp)) {
            Image(img, null, Modifier.fillMaxSize())
        } else Icon(icon, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.outlineVariant)
        if (text != null) Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp, start = 24.dp, end = 24.dp))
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
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 32.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            START_KINDS.forEach { (k, icon, label) -> StartTile(icon, label, Modifier.weight(1f)) { pick(k) } }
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
