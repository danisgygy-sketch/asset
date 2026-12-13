package app.muse.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Colours one palette holds: a 6 × 5 grid, big enough for a fingertip on a phone. */
const val PALETTE_SLOTS = 30

/** The always-there empty palette users fill with their own colours. */
const val MY_PALETTE = "my-palette"

/** A group of built-in palettes. */
data class PaletteCategory(val id: String, val name: String, val palettes: List<Palette>)

/**
 * A palette collection file as the Muse palette generator writes it (schema_version 1.x), UTF-8 JSON:
 * `{"schema_version":"1.0.0","palettes":[{"id":"…","name":"…","category":"…","category_label":"…","swatches":[{"name":"…","hex":"#RRGGBB"}]}]}`.
 * Only those fields are read; every other field is ignored. Categories keep the order they first appear in. See docs/specs/palette-json.md.
 */
@Serializable
private data class PaletteFile(@SerialName("schema_version") val schemaVersion: String = "", val palettes: List<Pal> = emptyList()) {
    @Serializable data class Pal(val id: String = "", val name: String = "", val category: String = "",
        @SerialName("category_label") val categoryLabel: String = "", val swatches: List<Swatch> = emptyList())
    @Serializable data class Swatch(val hex: String = "")
}

private val HEX = Regex("#?([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})")

/** Reads a palette collection; fails with a readable message on anything wrong, naming the palette. */
fun parsePaletteCatalog(text: String): List<PaletteCategory> {
    val f = try { museJson.decodeFromString(PaletteFile.serializer(), text) } catch (e: Exception) { fail("That is not a Muse palette file: ${e.message?.take(120)}") }
    if (f.schemaVersion.isBlank()) fail("That is not a Muse palette file (schema_version is missing).")
    if (f.schemaVersion.substringBefore('.') != "1") fail("Palette file schema_version ${f.schemaVersion} is not supported (expected 1.x).")
    val seen = HashSet<String>()
    val labels = LinkedHashMap<String, String>()
    val pals = f.palettes.map { p ->
        val where = "'${p.name.ifBlank { p.id }}'" + if (p.categoryLabel.isNotBlank()) " in '${p.categoryLabel}'" else ""
        if (p.id.isBlank()) fail("Palette $where has no id.")
        if (p.category.isBlank()) fail("Palette $where has no category.")
        val pid = "builtin:${p.category}/${p.id}"
        if (!seen.add(pid)) fail("Palette $where is listed twice.")
        if (p.swatches.isEmpty() || p.swatches.size > PALETTE_SLOTS) fail("Palette $where has ${p.swatches.size} colours; 1 to $PALETTE_SLOTS fit.")
        labels.getOrPut(p.category) { p.categoryLabel.ifBlank { p.category }.take(40) }
        p.category to Palette(pid, p.name.ifBlank { p.id }.take(40), p.swatches.map { w ->
            val m = HEX.matchEntire(w.hex.trim()) ?: fail("Palette $where has a colour '${w.hex}' that is not #RRGGBB.")
            m.groupValues[1].uppercase().let { if (it.length == 6) "#FF$it" else "#$it" }
        })
    }.groupBy({ it.first }, { it.second })
    return labels.map { (id, name) -> PaletteCategory(id, name, pals.getValue(id)) }
}

/** The built-in collections, read once from the bundled palettes.json. */
val PALETTE_CATEGORIES: List<PaletteCategory> by lazy {
    val text = PaletteCategory::class.java.getResourceAsStream("palettes.json")?.use { it.readBytes().decodeToString() } ?: error("palettes.json is missing")
    parsePaletteCatalog(text).filter { it.palettes.isNotEmpty() }
}

val BUILTIN_PALETTES: List<Palette> by lazy { PALETTE_CATEGORIES.flatMap { it.palettes } }

/** A tab of the palette sheet: one or more categories. */
data class PaletteTab(val name: String, val categories: List<PaletteCategory>)

/** The eight tabs and the category ids each holds; a category the file adds beyond these gets a tab of its own at the end. */
private val TAB_LAYOUT = listOf(
    "Basics" to listOf("basic_essentials", "grayscale_values"),
    "Skin" to listOf("skin_tones_portraits"),
    "Comics" to listOf("manhwa_webtoon", "anime_manga"),
    "Nature" to listOf("nature_landscapes"),
    "Pastel" to listOf("pastel_aesthetic", "retro_traditional_media"),
    "Dark" to listOf("dark_gothic_horror"),
    "Vibrant" to listOf("vibrant_neon_scifi"),
    "Ramps" to listOf("complex_ramps"),
)

/** Categories too long for one chip row of palettes, shown as two halves ("Ramps 1", "Ramps 2"); palette ids do not change. */
private val SPLIT = mapOf("complex_ramps" to "Ramps")

fun paletteTabs(categories: List<PaletteCategory>): List<PaletteTab> {
    val byId = categories.associateBy { it.id }
    val placed = TAB_LAYOUT.flatMap { it.second }.toSet()
    fun parts(c: PaletteCategory) = SPLIT[c.id]?.takeIf { c.palettes.size > 1 }?.let { n ->
        val half = (c.palettes.size + 1) / 2
        c.palettes.chunked(half).mapIndexed { i, ps -> PaletteCategory("${c.id}_${i + 1}", "$n ${i + 1}", ps) }
    } ?: listOf(c)
    return TAB_LAYOUT.map { (name, ids) -> PaletteTab(name, ids.mapNotNull { byId[it] }.flatMap(::parts)) }.filter { it.categories.isNotEmpty() } +
        categories.filter { it.id !in placed }.map { PaletteTab(it.name, parts(it)) }
}

val PALETTE_TABS: List<PaletteTab> by lazy { paletteTabs(PALETTE_CATEGORIES) }
