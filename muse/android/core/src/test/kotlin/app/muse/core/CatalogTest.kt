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

    @Test fun bundledPalettesLoadAndAreReadOnly() {
        assertTrue(PALETTE_CATEGORIES.isNotEmpty() && BUILTIN_PALETTES.size >= 50)
        assertEquals(BUILTIN_PALETTES.size, BUILTIN_PALETTES.map { it.id }.toSet().size)
        BUILTIN_PALETTES.forEach { p -> assertTrue(p.builtin && p.colors.size in 1..PALETTE_SLOTS && p.colors.all { Regex("#[0-9A-F]{8}").matches(it) }, p.id) }
        val lib = PaletteLibrary(null)
        assertEquals(listOf(MY_PALETTE), lib.palettes().map { it.id }) // an empty My Palette is always there, first
        val b = BUILTIN_PALETTES.first()
        lib.setActive(b.id); assertEquals(b, lib.active())
        lib.save(b.copy(colors = emptyList())); assertEquals(1, lib.palettes().size) // built-ins are not stored or changed
        lib.save(Palette(MY_PALETTE, "My Palette", listOf("#FF112233"))); lib.save(Palette("x", "X"))
        assertEquals(listOf(MY_PALETTE, "x"), lib.palettes().map { it.id }); assertEquals(listOf("#FF112233"), lib.palettes()[0].colors)
        lib.delete(MY_PALETTE); assertTrue(lib.palettes()[0].colors.isEmpty()) // deleting it only empties it
    }

    @Test fun paletteFilesAreCheckedWithReadableErrors() {
        val ok = parsePaletteCatalog("""{"format":"muse-palettes","version":1,"extra":true,"categories":[{"name":"Manhwa & Webtoon","palettes":[
            {"name":"Royal romance","colors":["#a1b2c3","#80FFFFFF"," 123456 "]},{"id":"x","name":"Shade","colors":["#000000"]}]}]}""")
        assertEquals("manhwa-webtoon", ok[0].id)
        assertEquals(listOf("builtin:manhwa-webtoon/royal-romance", "builtin:manhwa-webtoon/x"), ok[0].palettes.map { it.id })
        assertEquals(listOf("#FFA1B2C3", "#80FFFFFF", "#FF123456"), ok[0].palettes[0].colors)
        fun err(json: String) = assertFailsWith<CommandException> { parsePaletteCatalog(json) }.message!!
        assertContains(err("""{"format":"other","version":1}"""), "not a Muse palette file")
        assertContains(err("""{"format":"muse-palettes","version":2}"""), "version 2")
        assertContains(err("""{"format":"muse-palettes","version":1,"categories":[{"name":"A","palettes":[{"name":"P","colors":["red"]}]}]}"""), "'P' in 'A'")
        assertContains(err("""{"format":"muse-palettes","version":1,"categories":[{"name":"A","palettes":[{"name":"P","colors":[${(1..31).joinToString { "\"#000000\"" }}]}]}]}"""), "31 colours")
        assertContains(err("""{"format":"muse-palettes","version":1,"categories":[{"name":"A","palettes":[{"name":"P","colors":["#000000"]},{"name":"P","colors":["#000000"]}]}]}"""), "twice")
        assertContains(err("not json"), "not a Muse palette file")
    }
}
