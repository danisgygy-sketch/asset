package app.muse.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.*
import java.io.File
import java.util.Base64

/** A saved brush: a base [brush] with its size, opacity and, for custom brushes, a [spec]. */
@Serializable
data class BrushPreset(
    val id: String,
    val name: String,
    val brush: String = "round",
    val size: Float = 8f,
    val opacity: Float = 1f,
    val spec: BrushSpec? = null,
    val builtin: Boolean = false,
    /** What the brush is for, one of [BRUSH_CATEGORIES]; empty for saved presets ([MY_BRUSHES]). */
    val category: String = "",
)

/** A stamp (brush tip), texture (grain in the paint) or pattern (bucket fill): built in ("builtin:…") or an image asset. */
@Serializable
data class Material(val id: String, val name: String, val kind: String, val builtin: Boolean = false)

val MATERIAL_KINDS = listOf("stamp", "texture", "pattern")
val BUILTIN_TIPS = listOf("round", "soft", "square")

/** Built-in materials: drawn by the renderer, or (textures) photographed surfaces shipped with the app; the id after "builtin:" names them. */
val BUILTIN_MATERIALS = listOf(
    Material("builtin:star", "Star", "stamp", true), Material("builtin:heart", "Heart", "stamp", true),
    Material("builtin:sparkle", "Sparkle", "stamp", true), Material("builtin:leaf", "Leaf", "stamp", true),
    Material("builtin:grain", "Grain", "stamp", true), Material("builtin:bristle", "Bristles", "stamp", true),
    Material("builtin:splatter", "Splatter", "stamp", true), Material("builtin:cloud", "Cloud", "stamp", true),
    Material("builtin:grass", "Grass", "stamp", true), Material("builtin:ring", "Ring", "stamp", true),
    Material("builtin:hatch", "Hatch", "stamp", true), Material("builtin:flower", "Flower", "stamp", true),
    Material("builtin:chalk", "Chalk", "stamp", true), Material("builtin:blot", "Blot", "stamp", true),
    Material("builtin:snow", "Snowflake", "stamp", true),
    Material("builtin:noise", "Noise", "texture", true), Material("builtin:paper", "Paper", "texture", true),
    Material("builtin:canvas", "Canvas", "texture", true), Material("builtin:rough", "Rough", "texture", true),
    Material("builtin:linen", "Linen", "texture", true),
    // photographed surfaces (app assets textures/, docs/assets.md); paper, canvas, linen and rough above use photos too when the app has them
    Material("builtin:cold-press", "Cold press", "texture", true), Material("builtin:crumpled", "Crumpled", "texture", true),
    Material("builtin:kraft", "Kraft", "texture", true), Material("builtin:burlap", "Burlap", "texture", true),
    Material("builtin:mottled", "Mottled", "texture", true), Material("builtin:plaster", "Plaster", "texture", true),
    Material("builtin:stone", "Stone", "texture", true), Material("builtin:wood", "Wood grain", "texture", true),
    Material("builtin:leather", "Leather", "texture", true), Material("builtin:marble", "Marble", "texture", true),
    Material("builtin:dots", "Dots", "pattern", true), Material("builtin:stripes", "Stripes", "pattern", true),
    Material("builtin:checker", "Checker", "pattern", true), Material("builtin:grid", "Grid", "pattern", true),
    Material("builtin:tone", "Fine tone", "pattern", true),
)

/**
 * Custom brush presets, favourites and imported materials, kept in [file] (in memory only when null). The built-in
 * presets and materials are not stored; favourites may mark them too.
 */
class BrushLibrary(private val file: File?) {
    @Serializable
    private data class State(val presets: List<BrushPreset> = emptyList(), val materials: List<Material> = emptyList(), val favorites: List<String> = emptyList())

    private var state = file?.takeIf { it.exists() }?.let { f ->
        try { museJson.decodeFromString(State.serializer(), f.readText()) } catch (e: Exception) {
            f.copyTo(File(f.path + ".corrupt"), overwrite = true); State() // keep the broken file for support, start clean
        }
    } ?: State()

    @Synchronized fun presets() = BUILTIN_PRESETS + state.presets
    @Synchronized fun preset(id: String) = presets().firstOrNull { it.id == id }
    @Synchronized fun favorites() = state.favorites.toSet()
    @Synchronized fun materials() = BUILTIN_MATERIALS + state.materials
    @Synchronized fun material(id: String) = materials().firstOrNull { it.id == id }

    @Synchronized fun savePreset(p: BrushPreset) = save(state.copy(presets = state.presets.filter { it.id != p.id } + p))
    @Synchronized fun deletePreset(id: String) = save(state.copy(presets = state.presets.filter { it.id != id }, favorites = state.favorites - id))
    @Synchronized fun setFavorite(id: String, on: Boolean) = save(state.copy(favorites = if (on) (state.favorites - id) + id else state.favorites - id))
    @Synchronized fun addMaterial(m: Material) = save(state.copy(materials = state.materials.filter { it.id != m.id } + m))
    @Synchronized fun removeMaterial(id: String) = save(state.copy(materials = state.materials.filter { it.id != id }))

    /** The stored part as JSON (for backups). */
    @Synchronized fun exportJson(): String = museJson.encodeToString(State.serializer(), state)

    /** Adds what [json] (from [exportJson]) has and this library lacks; returns how many presets were added. */
    @Synchronized fun mergeJson(json: String): Int {
        val o = try { museJson.decodeFromString(State.serializer(), json) } catch (e: Exception) { fail("The brush library in the backup is damaged.") }
        val newPresets = o.presets.filter { p -> state.presets.none { it.id == p.id } }
        save(State(state.presets + newPresets, state.materials + o.materials.filter { m -> state.materials.none { it.id == m.id } }, (state.favorites + o.favorites).distinct()))
        return newPresets.size
    }

    private fun save(s: State) {
        state = s
        file?.let { f -> f.parentFile?.mkdirs(); val tmp = File(f.path + ".tmp"); tmp.writeText(exportJson()); if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) } }
    }
}

/** Every material a [spec] needs, checked against [library] (and image assets). */
internal fun Muse.checkSpec(spec: BrushSpec) {
    if (spec.tip !in BUILTIN_TIPS) library.material(spec.tip)?.takeIf { it.kind == "stamp" } ?: fail("No stamp material '${spec.tip}'. Use round, soft, square or a stamp from materials_list.")
    spec.texture?.let { t -> library.material(t)?.takeIf { it.kind == "texture" || it.kind == "pattern" } ?: fail("No texture material '$t'. See materials_list.") }
}

/** Format of a .musebrush file: presets plus the images of the materials they use. */
private const val BRUSH_FILE = "muse-brushes"

/** [presets] as a shareable .musebrush JSON document, the image materials they use embedded. */
internal fun Muse.exportPresets(presets: List<BrushPreset>): String {
    val used = presets.flatMap { listOfNotNull(it.spec?.tip, it.spec?.texture) }.distinct().mapNotNull { library.material(it) }.filter { !it.builtin }
    return buildJsonObject {
        put("format", BRUSH_FILE); put("version", 1)
        put("presets", museJson.encodeToJsonElement(ListSerializer(BrushPreset.serializer()), presets.map { it.copy(builtin = false, category = "") }))
        putJsonArray("materials") {
            used.forEach { m ->
                val a = assets.get(m.id) ?: return@forEach
                addJsonObject {
                    put("id", m.id); put("name", m.name); put("kind", m.kind); put("mimeType", a.mimeType); put("width", a.width); put("height", a.height)
                    put("data", Base64.getEncoder().encodeToString(assets.file(a).readBytes()))
                }
            }
        }
    }.toString()
}

/** Adds the presets (as new custom presets) and materials of a .musebrush document; returns the new preset ids. */
internal fun Muse.importPresets(text: String): List<String> {
    val o = try { museJson.parseToJsonElement(text).jsonObject } catch (e: Exception) { fail("That is not a Muse brush file.") }
    if (o["format"]?.jsonPrimitive?.contentOrNull != BRUSH_FILE) fail("That is not a Muse brush file.")
    val presets = try { museJson.decodeFromJsonElement(ListSerializer(BrushPreset.serializer()), o["presets"] ?: JsonArray(emptyList())) } catch (e: Exception) { fail("The brush file is damaged.") }
    if (presets.isEmpty()) fail("The brush file has no brushes.")
    if (presets.size > 200) fail("A brush file can hold at most 200 brushes.")
    // materials: every embedded image becomes a hidden asset with a new id; the presets are pointed at it
    val ids = HashMap<String, String>()
    val mats = (o["materials"] as? JsonArray).orEmpty().map { e ->
        val m = e.jsonObject
        fun s(k: String) = m[k]?.jsonPrimitive?.contentOrNull ?: fail("The brush file is damaged.")
        val kind = s("kind").takeIf { it in MATERIAL_KINDS } ?: fail("The brush file is damaged.")
        val mime = s("mimeType").takeIf { it == "image/png" || it == "image/jpeg" || it == "image/webp" } ?: fail("The brush file holds an unsupported image.")
        val bytes = try { Base64.getDecoder().decode(s("data")) } catch (e: Exception) { fail("The brush file is damaged.") }
        if (bytes.size > 8 * 1024 * 1024) fail("A brush image is larger than 8 MB.")
        Triple(s("id"), Material(newId(), s("name").take(60), kind), Triple(mime, bytes, (m["width"]?.jsonPrimitive?.intOrNull ?: 0) to (m["height"]?.jsonPrimitive?.intOrNull ?: 0)))
    }
    mats.forEach { (old, m, _) -> ids[old] = m.id }
    val fixed = presets.map { p ->
        val spec = p.spec?.let { s -> s.copy(tip = ids[s.tip] ?: s.tip, texture = s.texture?.let { ids[it] ?: it }) }
        if (p.brush !in BRUSHES + PIXEL_BRUSHES) fail("The brush file has an unknown brush '${p.brush.take(20)}'.")
        p.copy(id = newId(), name = p.name.take(60).ifBlank { "Brush" }, size = p.size.coerceIn(0.5f, 1000f), opacity = p.opacity.coerceIn(0f, 1f), spec = spec?.clamped(), builtin = false, category = "")
    }
    // check before changing anything: every material a preset names must be built in or in the file
    fixed.forEach { p -> p.spec?.let { s -> listOfNotNull(s.tip.takeIf { it !in BUILTIN_TIPS }, s.texture).forEach { id ->
        if (BUILTIN_MATERIALS.none { it.id == id } && mats.none { it.second.id == id } && library.material(id) == null) fail("The brush '${p.name}' needs a material that is not in the file.")
    } } }
    mats.forEach { (_, m, img) -> assets.add(m.id, m.name, img.second, img.first, img.third.first, img.third.second, null, clock(), hidden = true); library.addMaterial(m) }
    fixed.forEach { library.savePreset(it) }
    return fixed.map { it.id }
}

/** [this] with every number pulled into its valid range. */
fun BrushSpec.clamped() = copy(
    spacing = spacing.coerceIn(0.01f, 5f), angle = angle.coerceIn(-360f, 360f), roundness = roundness.coerceIn(0.05f, 1f),
    taperStart = taperStart.coerceIn(0f, 1f), taperEnd = taperEnd.coerceIn(0f, 1f), pressureSize = pressureSize.coerceIn(0f, 1f),
    pressureOpacity = pressureOpacity.coerceIn(0f, 1f), flow = flow.coerceIn(0.01f, 1f), scatter = scatter.coerceIn(0f, 5f),
    sizeJitter = sizeJitter.coerceIn(0f, 1f), angleJitter = angleJitter.coerceIn(0f, 360f), textureScale = textureScale.coerceIn(0.1f, 10f),
    hueJitter = hueJitter.coerceIn(0f, 1f), satJitter = satJitter.coerceIn(0f, 1f), valueJitter = valueJitter.coerceIn(0f, 1f),
)
