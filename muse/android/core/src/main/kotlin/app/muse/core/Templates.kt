package app.muse.core

/** A bundled starting point: text and shapes only, so there is nothing to license. */
class Template(val id: String, val title: String, val kind: String, val width: Int, val height: Int, val build: (id: String, name: String, newId: () -> String) -> Project)

private fun text(id: String, s: String, x: Float, y: Float, w: Float, size: Float, color: String, bold: Boolean = true, align: String = "center", font: String = "sans", shadow: Boolean = false) =
    TextLayer(id, s.lineSequence().first().take(30), x, y, w, textHeight(s, size), s, size, color, bold, align, font, 1f, shadow)

private fun box(id: String, name: String, x: Float, y: Float, w: Float, h: Float, fill: String, shape: String = "rect", radius: Float = 0f, gradient: String? = null) =
    ShapeLayer(id, name, x, y, w, h, shape, fill, radius, gradient = gradient)

val TEMPLATES: List<Template> = listOf(
    Template("event-poster", "Event poster", "design", 1080, 1350) { id, name, n ->
        DesignProject(id, name, 1080, 1350, "#FF14141F", listOf(
            box(n(), "Glow", 140f, 180f, 800f, 800f, "#FFFF3EA5", "ellipse", gradient = "#FF3D5AFE"),
            box(n(), "Band", 0f, 1000f, 1080f, 350f, "#FF3D5AFE"),
            text(n(), "EVENT NAME", 60f, 1040f, 960f, 110f, "#FFFFFFFF"),
            text(n(), "SAT 12 DEC · 19:00 · VENUE", 60f, 1200f, 960f, 48f, "#FFFFFFFF", bold = false),
        ))
    },
    Template("youtube-thumbnail", "YouTube thumbnail", "design", 1920, 1080) { id, name, n ->
        DesignProject(id, name, 1920, 1080, "#FFFFD600", listOf(
            box(n(), "Panel", 1040f, 0f, 880f, 1080f, "#FF111111"),
            text(n(), "BIG\nTITLE", 80f, 260f, 900f, 230f, "#FF111111", align = "start", font = "condensed"),
            text(n(), "Put your face or product here", 1100f, 500f, 760f, 56f, "#FFFFFFFF", bold = false),
        ))
    },
    Template("quote", "Quote", "design", 1080, 1080) { id, name, n ->
        DesignProject(id, name, 1080, 1080, "#FFF5EFE6", listOf(
            text(n(), "“", 90f, 60f, 300f, 300f, "#FFE07A5F", align = "start", font = "serif"),
            text(n(), "A short line\nworth sharing.", 120f, 380f, 840f, 88f, "#FF2D2A26", align = "start", font = "serif"),
            text(n(), "— Author", 120f, 780f, 840f, 44f, "#FF6B645C", bold = false, align = "start"),
        ))
    },
    Template("story", "Story", "design", 1080, 1920) { id, name, n ->
        DesignProject(id, name, 1080, 1920, "#FF0F3D3E", listOf(
            box(n(), "Card", 90f, 560f, 900f, 760f, "#FFFFFFFF", radius = 48f),
            text(n(), "Today's\nhighlight", 150f, 660f, 780f, 110f, "#FF0F3D3E"),
            text(n(), "Add a photo here or a few words about your day.", 150f, 1020f, 780f, 52f, "#FF4A5A5B", bold = false),
            text(n(), "Swipe up for more", 90f, 1700f, 900f, 48f, "#FFFFFFFF", bold = false),
        ))
    },
    Template("reel-intro", "Reel intro", "video", 1080, 1920) { id, name, n ->
        val title = text(n(), "YOUR TITLE", 60f, 820f, 960f, 140f, "#FFFFFFFF", shadow = true)
        val sub = text(n(), "subtitle here", 60f, 1020f, 960f, 56f, "#FFFFFFFF", bold = false, shadow = true)
        VideoProject(id, name, 1080, 1920, "#FF000000", layers = listOf(title, sub),
            timing = mapOf(title.id to TimeRange(0, 2500), sub.id to TimeRange(500, 2500)))
    },
    Template("lower-third", "Lower third", "video", 1920, 1080) { id, name, n ->
        val bar = box(n(), "Bar", 80f, 800f, 900f, 160f, "#E6111111", radius = 16f)
        val who = text(n(), "Name Surname", 120f, 818f, 840f, 64f, "#FFFFFFFF", align = "start")
        val role = text(n(), "Role or place", 120f, 900f, 840f, 40f, "#FFFFD600", bold = false, align = "start")
        VideoProject(id, name, 1920, 1080, "#FF000000", layers = listOf(bar, who, role),
            timing = listOf(bar, who, role).associate { it.id to TimeRange(1000, 5000) })
    },
)
