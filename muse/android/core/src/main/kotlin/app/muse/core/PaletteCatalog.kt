package app.muse.core

import kotlinx.serialization.Serializable

/** Colours one palette holds: a 6 × 5 grid, big enough for a fingertip on a phone. */
const val PALETTE_SLOTS = 30

/** The always-there empty palette users fill with their own colours. */
const val MY_PALETTE = "my-palette"

/** A group of built-in palettes. */
data class PaletteCategory(val id: String, val name: String, val palettes: List<Palette>)

/**
 * A palette collection file ("muse-palettes", version 1), UTF-8 JSON, the stable format the palette generator writes:
 * `{"format":"muse-palettes","version":1,"categories":[{"id":"…","name":"…","palettes":[{"id":"…","name":"…","colors":["#RRGGBB",…]}]}]}`.
 * Ids are optional (made from the names); unknown fields are ignored. See docs/specs/palette-json.md.
 */
@Serializable
private data class PaletteFile(val format: String = "", val version: Int = 0, val categories: List<Cat> = emptyList()) {
    @Serializable data class Cat(val id: String = "", val name: String = "", val palettes: List<Pal> = emptyList())
    @Serializable data class Pal(val id: String = "", val name: String = "", val colors: List<String> = emptyList())
}

private fun slug(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
private val HEX = Regex("#?([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})")

/** Reads a palette collection; fails with a readable message on anything wrong, naming the palette. */
fun parsePaletteCatalog(text: String): List<PaletteCategory> {
    val f = try { museJson.decodeFromString(PaletteFile.serializer(), text) } catch (e: Exception) { fail("That is not a Muse palette file: ${e.message?.take(120)}") }
    if (f.format != "muse-palettes") fail("That is not a Muse palette file (format must be \"muse-palettes\").")
    if (f.version != 1) fail("Palette file version ${f.version} is not supported (expected 1).")
    val seen = HashSet<String>()
    return f.categories.map { c ->
        val cid = c.id.ifBlank { slug(c.name) }.also { if (it.isEmpty()) fail("A category has no name.") }
        PaletteCategory(cid, c.name.ifBlank { cid }.take(40), c.palettes.map { p ->
            val pid = "builtin:$cid/${p.id.ifBlank { slug(p.name) }}"
            val where = "'${p.name}' in '${c.name}'"
            if (pid.endsWith("/")) fail("A palette in '${c.name}' has no name.")
            if (!seen.add(pid)) fail("Palette $where is listed twice.")
            if (p.colors.isEmpty() || p.colors.size > PALETTE_SLOTS) fail("Palette $where has ${p.colors.size} colours; 1 to $PALETTE_SLOTS fit.")
            Palette(pid, p.name.ifBlank { pid }.take(40), p.colors.map { h ->
                val m = HEX.matchEntire(h.trim()) ?: fail("Palette $where has a colour '$h' that is not #RRGGBB.")
                m.groupValues[1].uppercase().let { if (it.length == 6) "#FF$it" else "#$it" }
            })
        })
    }
}

/** The built-in collections, read once from the bundled palettes.json. */
val PALETTE_CATEGORIES: List<PaletteCategory> by lazy {
    val text = PaletteCategory::class.java.getResourceAsStream("palettes.json")?.use { it.readBytes().decodeToString() } ?: error("palettes.json is missing")
    parsePaletteCatalog(text).filter { it.palettes.isNotEmpty() }
}

val BUILTIN_PALETTES: List<Palette> by lazy { PALETTE_CATEGORIES.flatMap { it.palettes } }
