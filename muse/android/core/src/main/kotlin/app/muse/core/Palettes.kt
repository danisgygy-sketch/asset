package app.muse.core

import kotlinx.serialization.Serializable
import java.io.File

/** A named set of colours (#AARRGGBB). */
@Serializable
data class Palette(val id: String, val name: String, val colors: List<String> = emptyList()) {
    val builtin get() = id.startsWith("builtin:")
}

const val MAX_SWATCHES = 256
const val HISTORY_SIZE = 24

/** The user's own palettes and the colours they used last (newest first), kept in [file]. Not part of any project. */
class PaletteLibrary(private val file: File?) {
    @Serializable
    private data class State(val palettes: List<Palette> = emptyList(), val history: List<String> = emptyList(), val active: String? = null)

    private var state = file?.takeIf { it.exists() }?.let { f ->
        try { museJson.decodeFromString(State.serializer(), f.readText()) } catch (e: Exception) { State() }
    } ?: State()

    /** The user's own palettes, "My Palette" first (empty until they add colours); the built-in ones are in [PALETTE_CATEGORIES]. */
    @Synchronized fun palettes(): List<Palette> {
        val mine = state.palettes.firstOrNull { it.id == MY_PALETTE } ?: Palette(MY_PALETTE, "My Palette")
        return listOf(mine) + state.palettes.filter { it.id != MY_PALETTE }
    }
    @Synchronized fun history() = state.history
    @Synchronized fun active() = state.active?.let { a -> palettes().firstOrNull { it.id == a } ?: BUILTIN_PALETTES.firstOrNull { it.id == a } }
    @Synchronized fun setActive(id: String?) = save(state.copy(active = id))

    /** Puts [color] first in the history. */
    @Synchronized fun used(color: String) {
        val c = color.uppercase()
        if (state.history.firstOrNull() != c) save(state.copy(history = (listOf(c) + state.history.filter { it != c }).take(HISTORY_SIZE)))
    }

    @Synchronized fun save(p: Palette) = if (p.builtin) Unit else save(state.copy(palettes = state.palettes.filter { it.id != p.id } + p.copy(colors = p.colors.take(MAX_SWATCHES))))
    @Synchronized fun delete(id: String) = save(state.copy(palettes = state.palettes.filter { it.id != id }, active = state.active.takeIf { it != id }))

    private fun save(s: State) {
        state = s
        file?.let { writeAtomically(it, museJson.encodeToString(State.serializer(), s).toByteArray()) }
    }
}

/** A palette as a GIMP/Krita/Inkscape .gpl file. */
fun Palette.toGpl() = buildString {
    append("GIMP Palette\nName: ").append(name.replace('\n', ' ')).append("\nColumns: 8\n#\n")
    for (c in colors) {
        val v = c.removePrefix("#").takeLast(6).toLong(16)
        append("%3d %3d %3d\t%s\n".format((v shr 16) and 255, (v shr 8) and 255, v and 255, c))
    }
}

/**
 * Reads a .gpl palette, or plain text with one hex colour (#RRGGBB or #AARRGGBB) per line. Fails with a readable message
 * when nothing in it is a colour.
 */
fun parsePalette(text: String, id: String, fallbackName: String): Palette {
    var name = fallbackName
    val colors = ArrayList<String>()
    val rgb = Regex("""^\s*(\d{1,3})\s+(\d{1,3})\s+(\d{1,3})\b""")
    val hex = Regex("""^\s*#?([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})\s*$""")
    for (line in text.lineSequence().take(10_000)) {
        if (line.startsWith("Name:")) { name = line.removePrefix("Name:").trim().ifEmpty { name }.take(40); continue }
        rgb.find(line)?.let { m ->
            val (r, g, b) = m.destructured.toList().map { it.toInt().coerceIn(0, 255) }
            colors += "#FF%02X%02X%02X".format(r, g, b)
        } ?: hex.find(line)?.let { m -> m.groupValues[1].uppercase().let { colors += if (it.length == 6) "#FF$it" else "#$it" } }
    }
    if (colors.isEmpty()) fail("No colours found. Muse reads .gpl palettes and text files with one #RRGGBB colour per line.")
    return Palette(id, name, colors.distinct().take(MAX_SWATCHES))
}
