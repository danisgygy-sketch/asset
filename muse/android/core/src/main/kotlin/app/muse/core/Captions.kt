package app.muse.core

val REVEALS = listOf("none", "typewriter", "words")

/** How much of [text] shows [ms] after it appears, for a [reveal] that takes [revealMs]. */
fun revealed(text: String, reveal: String, revealMs: Long, ms: Long): String {
    if (reveal == "none" || ms >= revealMs) return text
    val t = (ms.coerceAtLeast(0).toFloat() / revealMs.coerceAtLeast(1))
    return when (reveal) {
        "words" -> {
            // whole words, spaces and line breaks kept
            val ends = Regex("\\S+").findAll(text).map { it.range.last + 1 }.toList()
            ends.getOrNull((t * ends.size).toInt() - 1)?.let { text.take(it) } ?: ""
        }
        else -> text.take((t * text.length).toInt())
    }
}

/** The caption on screen at [ms], if any. */
fun List<Caption>.at(ms: Long) = firstOrNull { ms >= it.startMs && ms < it.endMs }

/** SubRip text: numbered cues, "hh:mm:ss,mmm --> hh:mm:ss,mmm", the lines, a blank line. */
fun toSrt(captions: List<Caption>) = captions.withIndex().joinToString("\n") { (i, c) -> "${i + 1}\n${srtTime(c.startMs)} --> ${srtTime(c.endMs)}\n${c.text}\n" }

private fun srtTime(ms: Long) = "%02d:%02d:%02d,%03d".format(ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)

/** Captions from SubRip (or WebVTT) text: cues sorted, overlaps trimmed; fails on a file with no cues. */
fun parseSrt(text: String): List<Caption> {
    val time = Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})""")
    fun ms(m: MatchResult) = m.groupValues.let { (_, h, mi, s, f) -> h.toLong() * 3_600_000 + mi.toLong() * 60_000 + s.toLong() * 1000 + f.padEnd(3, '0').toLong() }
    val cues = text.replace("\r\n", "\n").replace('\r', '\n').split(Regex("\n\\s*\n")).mapNotNull { block ->
        val lines = block.trim().lines()
        val at = lines.indexOfFirst { "-->" in it }.takeIf { it >= 0 } ?: return@mapNotNull null
        val (a, b) = time.findAll(lines[at]).toList().takeIf { it.size >= 2 } ?: return@mapNotNull null
        val words = lines.drop(at + 1).joinToString("\n").replace(Regex("<[^>]*>"), "").trim()
        if (words.isEmpty() || ms(b) <= ms(a)) null else Caption(ms(a), ms(b), words.take(500))
    }.sortedBy { it.startMs }
    if (cues.isEmpty()) fail("No captions found: expected SubRip cues like '00:00:01,000 --> 00:00:03,000' followed by text.")
    return tidyCaptions(cues)
}

/** Sorted, each ending before the next starts; at most [Limits.MAX_CAPTIONS]. */
fun tidyCaptions(cs: List<Caption>): List<Caption> {
    if (cs.size > Limits.MAX_CAPTIONS) fail("At most ${Limits.MAX_CAPTIONS} captions.")
    val s = cs.sortedBy { it.startMs }
    return s.mapIndexedNotNull { i, c -> c.copy(endMs = minOf(c.endMs, s.getOrNull(i + 1)?.startMs ?: Long.MAX_VALUE)).takeIf { it.endMs > it.startMs } }
}

/** Film looks: each a colour matrix (rows r, g, b: four multipliers and an offset in 0..1 units). */
val LOOKS = listOf("warm", "cool", "vintage", "noir", "teal_orange", "fade", "vivid", "mono", "sunset", "cinema")

private fun grey(k: Float, off: Float) = floatArrayOf(0.299f * k, 0.587f * k, 0.114f * k, 0f, off)
private fun sat(s: Float) = (0..2).flatMap { r -> (0..2).map { c -> (1 - s) * floatArrayOf(0.299f, 0.587f, 0.114f)[c] + if (r == c) s else 0f } + listOf(0f, 0f) }.toFloatArray()

fun lookMatrix(look: String): FloatArray = when (look) {
    "warm" -> floatArrayOf(1.08f, 0f, 0f, 0f, 0.03f, 0f, 1.0f, 0f, 0f, 0.01f, 0f, 0f, 0.86f, 0f, -0.02f)
    "cool" -> floatArrayOf(0.9f, 0f, 0f, 0f, -0.01f, 0f, 1.0f, 0f, 0f, 0.01f, 0f, 0f, 1.1f, 0f, 0.03f)
    "vintage" -> floatArrayOf(0.36f, 0.62f, 0.15f, 0f, 0.06f, 0.32f, 0.58f, 0.14f, 0f, 0.05f, 0.25f, 0.45f, 0.11f, 0f, 0.06f)
    "noir" -> grey(1.35f, -0.17f) + grey(1.35f, -0.17f) + grey(1.35f, -0.17f)
    "teal_orange" -> floatArrayOf(1.12f, 0.05f, -0.1f, 0f, 0.02f, -0.03f, 1.0f, 0.03f, 0f, 0f, -0.12f, 0.08f, 1.12f, 0f, 0.01f)
    "fade" -> floatArrayOf(0.82f, 0f, 0f, 0f, 0.1f, 0f, 0.82f, 0f, 0f, 0.1f, 0f, 0f, 0.82f, 0f, 0.11f)
    "vivid" -> sat(1.4f).also { for (r in 0..2) { for (c in 0..2) it[r * 5 + c] *= 1.08f; it[r * 5 + 4] = -0.04f } }
    "mono" -> grey(1f, 0f) + grey(1f, 0f) + grey(1f, 0f)
    "sunset" -> floatArrayOf(1.15f, 0.05f, 0f, 0f, 0.03f, 0.02f, 0.95f, 0f, 0f, 0.01f, 0f, 0f, 0.78f, 0f, 0.0f)
    "cinema" -> sat(0.82f).also { for (r in 0..2) for (c in 0..2) it[r * 5 + c] *= 1.12f; it[4] = -0.05f; it[9] = -0.04f; it[14] = -0.01f }
    else -> fail("No look '$look'. Looks: ${LOOKS.joinToString()}.")
}

/**
 * One-tap text looks as studio_update_layer arguments. Each sets every style key it touches (box, gradient, outline,
 * shadow, caps, spacing) so switching presets never leaves the last one's box or outline behind.
 */
val TEXT_STYLES: List<Pair<String, Map<String, Any>>> = run {
    fun style(color: String, outline: Pair<String, Float>? = null, shadow: Boolean = false, caps: Boolean = false, spacing: Float = 0f,
              box: String? = null, gradient: String? = null, bold: Boolean = true) = buildMap<String, Any> {
        put("color", color); put("bold", bold); put("shadow", shadow); put("caps", caps); put("letterSpacing", spacing)
        put("outlineWidth", outline?.second ?: 0f); outline?.let { put("outlineColor", it.first) }
        if (box != null) { put("background", box); put("backgroundRadius", 12f) } else put("removeBackground", true)
        if (gradient != null) { put("textGradient", gradient); put("textGradientAngle", 90f) } else put("removeTextGradient", true)
    }
    listOf(
        "Headline" to style("#FFFFFFFF", shadow = true, caps = true, spacing = 0.04f),
        "Outline" to style("#FFFFFFFF", outline = "#FF000000" to 6f),
        "Neon" to style("#FFFFFFFF", outline = "#FFFF2D95" to 4f, shadow = true, spacing = 0.06f),
        "Retro" to style("#FFFFD23F", outline = "#FF3A1C71" to 8f, caps = true),
        "Label" to style("#FFFFFFFF", caps = true, spacing = 0.1f, box = "#FFE63946"),
        "Gradient" to style("#FFFFC371", gradient = "#FFFF5F6D", spacing = 0.02f),
        "Subtle" to style("#CCFFFFFF", bold = false, spacing = 0.08f),
    )
}
