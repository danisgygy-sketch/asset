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

    @Test fun shippedPacksAreCopiedOnceAndAFailedFileIsRetried() {
        val dir = kotlin.io.path.createTempDirectory("packs").toFile()
        val store = AssetStore(dir)
        val items = listOf(BundledAsset("pack-a", "A", "stickers", "library/a.png", "image/png", 2, 2), BundledAsset("pack-b", "B", "comic", "library/b.png", "image/png", 2, 2))
        var broken = true
        val open = { p: String -> if (broken && p.endsWith("b.png")) throw java.io.FileNotFoundException(p) else "png".byteInputStream() }
        assertEquals(1, store.seed(items, 1L, open))
        assertEquals("stickers", store.get("pack-a")!!.pack)
        broken = false
        assertEquals(1, store.seed(items, 2L, open)) // only the one that failed
        assertEquals(0, store.seed(items, 3L, open))
        assertEquals(setOf("pack-a", "pack-b"), AssetStore(dir).list().map { it.id }.toSet()) // the index was saved
    }

    @Test fun bundledPalettesLoadAndAreReadOnly() {
        assertEquals(11, PALETTE_CATEGORIES.size); assertEquals(370, BUILTIN_PALETTES.size)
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

    @Test fun categoriesGroupIntoEightTabs() {
        fun c(id: String) = PaletteCategory(id, id, listOf(Palette("builtin:$id/p", "P", listOf("#FF000000"))))
        val all = listOf("basic_essentials", "grayscale_values", "skin_tones_portraits", "manhwa_webtoon", "anime_manga", "nature_landscapes",
            "pastel_aesthetic", "dark_gothic_horror", "vibrant_neon_scifi", "retro_traditional_media").map(::c) +
            PaletteCategory("complex_ramps", "Complex Ramps", (1..5).map { Palette("builtin:complex_ramps/r$it", "R", listOf("#FF000000")) })
        val tabs = paletteTabs(all + c("extra"))
        assertEquals(listOf("Basics", "Skin", "Comics", "Nature", "Pastel", "Dark", "Vibrant", "Ramps", "extra"), tabs.map { it.name })
        assertEquals(listOf("pastel_aesthetic", "retro_traditional_media"), tabs[4].categories.map { it.id })
        assertEquals(listOf("Ramps 1" to 3, "Ramps 2" to 2), tabs[7].categories.map { it.name to it.palettes.size }) // ramps split in two
        assertEquals(listOf(8, 12), PALETTE_TABS.map { it.categories.size }.let { listOf(it.size, it.sum()) }) // the bundled file: 8 tabs, 12 chips
        assertEquals(listOf("Skin"), paletteTabs(listOf(c("skin_tones_portraits"))).map { it.name }) // empty tabs are hidden
    }

    @Test fun paletteFilesAreCheckedWithReadableErrors() {
        fun file(vararg p: String) = """{"schema_version":"1.0.0","palettes":[${p.joinToString()}]}"""
        fun pal(id: String, vararg hex: String, cat: String = "a") = """{"id":"$id","name":"P $id","category":"$cat","category_label":"A","tags":["x"],"swatches":[${hex.joinToString { """{"name":"s","hex":"$it","oklch":{"L":0.5}}""" }}]}"""
        val ok = parsePaletteCatalog(file(pal("p1", "#a1b2c3", "80FFFFFF"), pal("q", "#000000", cat = "b"), pal("p2", "123456")))
        assertEquals(listOf("a" to "A", "b" to "A"), ok.map { it.id to it.name }) // grouped by category, first-seen order
        assertEquals(listOf("builtin:a/p1", "builtin:a/p2"), ok[0].palettes.map { it.id })
        assertEquals(listOf("#FFA1B2C3", "#80FFFFFF"), ok[0].palettes[0].colors)
        fun err(json: String) = assertFailsWith<CommandException> { parsePaletteCatalog(json) }.message!!
        assertContains(err("""{"palettes":[]}"""), "schema_version")
        assertContains(err("""{"schema_version":"2.0.0"}"""), "2.0.0")
        assertContains(err(file(pal("p", "red"))), "'P p' in 'A'")
        assertContains(err(file(pal("p", *Array(31) { "#000000" }))), "31 colours")
        assertContains(err(file(pal("p", "#000000"), pal("p", "#000000"))), "twice")
        assertContains(err("not json"), "not a Muse palette file")
    }

    @Test fun liquifyPushesPinchesBloatsAndTwirls() {
        // a 5 px black dot at (30, 30) on a transparent 60x60 layer
        fun dot() = IntArray(60 * 60) { k -> val (x, y) = k % 60 to k / 60; if ((x - 30) * (x - 30) + (y - 30) * (y - 30) <= 25) 0xFF000000.toInt() else 0 }
        fun inked(px: IntArray) = px.indices.filter { (px[it] ushr 24) > 128 }
        fun cx(px: IntArray) = inked(px).map { it % 60 }.average()
        // push: dragged right across the dot, the paint moves right
        val pushed = dot().also { liquify(it, 60, 60, listOf(24f, 30f, 1f, 40f, 30f, 1f), 12f, 1f, "liquify_push") }
        assertTrue(cx(pushed) > 31.0, "centre ${cx(pushed)}")
        // pinch shrinks it, bloat swells it (a dab at its centre)
        val n = inked(dot()).size
        assertTrue(inked(dot().also { liquify(it, 60, 60, listOf(30f, 30f, 1f), 14f, 1f, "liquify_pinch") }).size < n)
        assertTrue(inked(dot().also { liquify(it, 60, 60, listOf(30f, 30f, 1f), 14f, 1f, "liquify_bloat") }).size > n)
        // twirl keeps a round dot round but turns an off-centre one round the brush centre
        val off = IntArray(60 * 60) { k -> if (k % 60 in 38..42 && k / 60 in 28..32) 0xFF000000.toInt() else 0 }
        liquify(off, 60, 60, listOf(30f, 30f, 1f), 16f, 1f, "liquify_twirl")
        assertNotEquals(30.0, inked(off).map { it / 60 }.average(), 0.5)
        // nothing outside the brush changes
        assertEquals(0, pushed[5 * 60 + 5])
    }
}
