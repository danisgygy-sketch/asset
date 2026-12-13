package app.muse.core

import kotlin.test.*

class CatalogTest {
    @Test fun builtInBrushesAreManyUniqueCategorisedAndValid() {
        assertTrue(BUILTIN_PRESETS.size >= 220, "only ${BUILTIN_PRESETS.size} brushes")
        assertEquals(BUILTIN_PRESETS.size, BUILTIN_PRESETS.map { it.id }.toSet().size, "duplicate ids")
        assertEquals(BUILTIN_PRESETS.size, BUILTIN_PRESETS.map { it.name }.toSet().size, "duplicate names")
        BRUSH_CATEGORIES.forEach { c -> assertTrue(BUILTIN_PRESETS.count { it.category == c } >= 8, "category $c is thin") }
        val mats = BUILTIN_MATERIALS.associateBy { it.id }
        BUILTIN_PRESETS.forEach { p ->
            assertTrue(p.builtin && p.category in BRUSH_CATEGORIES, p.id)
            assertTrue(p.brush in BRUSHES + PIXEL_BRUSHES, p.id)
            p.spec?.let { s ->
                assertEquals(s, s.clamped(), p.id)
                assertTrue(s.tip in BUILTIN_TIPS || mats[s.tip]?.kind == "stamp", "${p.id}: tip ${s.tip}")
                s.texture?.let { t -> assertTrue(mats[t]?.kind in setOf("texture", "pattern"), "${p.id}: texture $t") }
            }
        }
        // the ids the first library had stay, so favourites saved then still resolve
        listOf("pen", "pencil", "marker", "airbrush", "smudge", "mixer", "ink", "soft", "chisel", "dotted", "sparkle", "charcoal", "watercolor")
            .forEach { id -> assertNotNull(BUILTIN_PRESETS.firstOrNull { it.id == id }, id) }
    }

    @Test fun builtInPalettesAreValidAndReadOnly() {
        assertTrue(BUILTIN_PALETTES.size >= 50)
        assertTrue(BUILTIN_PALETTES.sumOf { it.colors.size } >= 700)
        assertEquals(BUILTIN_PALETTES.size, BUILTIN_PALETTES.map { it.id }.toSet().size)
        BUILTIN_PALETTES.forEach { p ->
            assertTrue(p.builtin && p.colors.isNotEmpty() && p.colors.size <= MAX_SWATCHES, p.id)
            p.colors.forEach { c -> assertTrue(Regex("#FF[0-9A-F]{6}").matches(c), "${p.id}: $c") }
        }
        assertEquals("#FFFF0000", hsl(0f, 1f, 0.5f)); assertEquals("#FF0000FF", hsl(240f, 1f, 0.5f)); assertEquals("#FF808080", hsl(0f, 0f, 0.5f))
        val lib = PaletteLibrary(null)
        val b = BUILTIN_PALETTES.first()
        lib.setActive(b.id); assertEquals(b, lib.active())
        lib.save(b.copy(colors = emptyList())); assertTrue(lib.palettes().isEmpty()) // built-ins are not stored or changed
    }
}
