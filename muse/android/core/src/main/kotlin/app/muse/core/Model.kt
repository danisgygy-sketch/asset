package app.muse.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Bump on every incompatible change to the project format, and add a migration in [ProjectStore]. */
const val FORMAT_VERSION = 1

val museJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    classDiscriminator = "kind"
}

/** A native, editable project. Colors are strings "#AARRGGBB" (see [normalizeColor]). */
@Serializable
sealed interface Project {
    val id: String
    val name: String
    val width: Int
    val height: Int
    val background: String
    val formatVersion: Int
}

// ---------------------------------------------------------------- Drawing Studio

@Serializable
@SerialName("drawing")
data class DrawingProject(
    override val id: String,
    override val name: String,
    override val width: Int,
    override val height: Int,
    override val background: String = "#FFFFFFFF",
    val layers: List<DrawingLayer> = emptyList(),
    override val formatVersion: Int = FORMAT_VERSION,
) : Project

@Serializable
data class DrawingLayer(
    val id: String,
    val name: String,
    val visible: Boolean = true,
    val opacity: Float = 1f,
    val strokes: List<Stroke> = emptyList(),
    /** An imported picture under the strokes, e.g. for tracing. Erasing on this layer erases it too. */
    val image: PlacedImage? = null,
    /** How the layer mixes with the layers under it: normal, multiply, screen or overlay. */
    val blend: String = "normal",
    /** Clipping mask: paint only where the nearest non-clipped layer below has paint. */
    val clip: Boolean = false,
    /** Filters on the whole layer: colour adjustment and blur radius in px. */
    val adjust: Adjust? = null,
    val blur: Float = 0f,
)

@Serializable
data class PlacedImage(
    val assetId: String, val x: Float, val y: Float, val width: Float, val height: Float,
    /** Degrees clockwise around the box centre, applied after [flip] (a left-right mirror). */
    val rotation: Float = 0f, val flip: Boolean = false,
)

/** A brush stroke. [points] is flat: x0, y0, pressure0, x1, y1, pressure1, ... in canvas pixels. */
@Serializable
data class Stroke(
    val id: String,
    val points: List<Float>,
    val color: String,
    val size: Float,
    val opacity: Float = 1f,
    val erase: Boolean = false,
    /**
     * round, pencil, marker or airbrush; the eraser is always round. "fill" is a bucket fill seeded at the first point;
     * "gradient" / "radial" fade [color] to transparent from the first point to the second.
     */
    val brush: String = "round",
    /** When it was painted (ms), for the time-lapse; 0 for strokes from before it was recorded. */
    val at: Long = 0,
    /** A customised brush: when set, the stroke is drawn as stamps of this tip instead of [brush]'s line. */
    val spec: BrushSpec? = null,
)

/**
 * How a custom brush lays down paint: stamps of [tip] every [spacing] × size along the stroke. Tips are round, soft,
 * square, or a stamp material ("builtin:star" or an image asset id); [texture] is a texture material masking the paint.
 */
@Serializable
data class BrushSpec(
    val tip: String = "round",
    /** Gap between stamps as a fraction of the brush size (0.02 = smooth line, 1+ = dotted). */
    val spacing: Float = 0.1f,
    /** Tip angle in degrees; with [followStroke] it is added to the stroke's direction. */
    val angle: Float = 0f,
    val followStroke: Boolean = false,
    /** Tip height as a fraction of its width: 1 round, 0.2 a flat chisel. */
    val roundness: Float = 1f,
    /** How much of the stroke's length thins in at the start / out at the end (0..1). */
    val taperStart: Float = 0f,
    val taperEnd: Float = 0f,
    /** How strongly pen pressure changes size and opacity (0 = not at all, 1 = fully). */
    val pressureSize: Float = 1f,
    val pressureOpacity: Float = 0f,
    /** Paint per stamp (0..1): low flow builds up softly, like an airbrush. */
    val flow: Float = 1f,
    /** Random offset as a fraction of the size, and random size / angle changes per stamp. */
    val scatter: Float = 0f,
    val sizeJitter: Float = 0f,
    val angleJitter: Float = 0f,
    val texture: String? = null,
    val textureScale: Float = 1f,
)

// ---------------------------------------------------------------- Creative Studio (design)

@Serializable
@SerialName("design")
data class DesignProject(
    override val id: String,
    override val name: String,
    override val width: Int,
    override val height: Int,
    override val background: String = "#FFFFFFFF",
    override val layers: List<DesignLayer> = emptyList(),
    override val formatVersion: Int = FORMAT_VERSION,
) : LayeredProject {
    override fun withLayers(layers: List<DesignLayer>) = copy(layers = layers)
}

/** A layer in a design. Position is its top-left corner; rotation (degrees) turns it around its centre. */
@Serializable
sealed interface DesignLayer {
    val id: String
    val name: String
    val visible: Boolean
    val opacity: Float
    val x: Float
    val y: Float
    val width: Float
    val height: Float
    val rotation: Float
    /** normal, multiply, screen or overlay: how the layer mixes with what is under it (design projects). */
    val blend: String
    /** Layers with the same group id are selected, moved and resized together; null = not grouped. */
    val group: String?
}

@Serializable
@SerialName("text")
data class TextLayer(
    override val id: String,
    override val name: String,
    override val x: Float,
    override val y: Float,
    override val width: Float,
    override val height: Float,
    val text: String,
    val fontSize: Float = 64f,
    val color: String = "#FF111111",
    val bold: Boolean = false,
    /** start, center or end */
    val align: String = "start",
    /** sans, serif, mono or condensed */
    val font: String = "sans",
    /** Multiplies the font's normal line height. */
    val lineSpacing: Float = 1f,
    val shadow: Boolean = false,
    override val rotation: Float = 0f,
    override val visible: Boolean = true,
    override val opacity: Float = 1f,
    override val blend: String = "normal",
    override val group: String? = null,
    val italic: Boolean = false,
    val underline: Boolean = false,
    /** Show the text in capitals (the text itself is kept as typed). */
    val caps: Boolean = false,
    /** Extra space between letters, in ems (0.1 = a tenth of the font size). */
    val letterSpacing: Float = 0f,
    /** An outline around each letter, [outlineWidth] px wide; 0 = none. */
    val outlineColor: String = "#FF000000",
    val outlineWidth: Float = 0f,
    /** A box behind the text, padded by a quarter of the font size, with rounded corners; null = none. */
    val background: String? = null,
    val backgroundRadius: Float = 0f,
    /** An imported font (asset id); when set it replaces [font]. */
    val fontAsset: String? = null,
) : DesignLayer

@Serializable
@SerialName("shape")
data class ShapeLayer(
    override val id: String,
    override val name: String,
    override val x: Float,
    override val y: Float,
    override val width: Float,
    override val height: Float,
    /** rect or ellipse */
    val shape: String = "rect",
    val fill: String = "#FF4F8CFF",
    val cornerRadius: Float = 0f,
    val strokeColor: String = "#FF000000",
    val strokeWidth: Float = 0f,
    /** When set, the fill fades from [fill] to this color along [gradientAngle] (degrees, 90 = top to bottom). */
    val gradient: String? = null,
    val gradientAngle: Float = 90f,
    override val rotation: Float = 0f,
    override val visible: Boolean = true,
    override val opacity: Float = 1f,
    override val blend: String = "normal",
    override val group: String? = null,
) : DesignLayer

@Serializable
@SerialName("image")
data class ImageLayer(
    override val id: String,
    override val name: String,
    override val x: Float,
    override val y: Float,
    override val width: Float,
    override val height: Float,
    val assetId: String,
    /** Fractions of the source cut from the left, top, right and bottom, or null for the whole image. */
    val crop: List<Float>? = null,
    override val rotation: Float = 0f,
    override val visible: Boolean = true,
    override val opacity: Float = 1f,
    override val blend: String = "normal",
    /** Color adjustment, null = none. */
    val adjust: Adjust? = null,
    override val group: String? = null,
) : DesignLayer

// ---------------------------------------------------------------- Creative Studio (video)

/** Projects whose content is a stack of [DesignLayer]s: designs, and the overlays of a video. */
sealed interface LayeredProject : Project {
    val layers: List<DesignLayer>
    fun withLayers(layers: List<DesignLayer>): LayeredProject
}

/**
 * A short video: [clips] play one after another on the main track; [layers] are overlays (text, image, shape)
 * shown during their [timing] window; [audio] clips play at their own timeline positions.
 */
@Serializable
@SerialName("video")
data class VideoProject(
    override val id: String,
    override val name: String,
    override val width: Int,
    override val height: Int,
    override val background: String = "#FF000000",
    val fps: Int = 30,
    val clips: List<VideoClip> = emptyList(),
    override val layers: List<DesignLayer> = emptyList(),
    /** layerId → when the overlay is visible. */
    val timing: Map<String, TimeRange> = emptyMap(),
    val audio: List<AudioClip> = emptyList(),
    /** layerId → animation keys, sorted by [Keyframe.atMs]. */
    val keyframes: Map<String, List<Keyframe>> = emptyMap(),
    override val formatVersion: Int = FORMAT_VERSION,
) : LayeredProject {
    /** Also drops the timing and keyframes of overlays that no longer exist. */
    override fun withLayers(layers: List<DesignLayer>) = layers.map { it.id }.toSet().let { ids ->
        copy(layers = layers, timing = timing.filterKeys { it in ids }, keyframes = keyframes.filterKeys { it in ids })
    }
    val durationMs: Long get() = clips.sumOf { it.lengthMs }
    /** Where each clip starts on the timeline. */
    fun clipStarts(): List<Long> = clips.runningFold(0L) { t, c -> t + c.lengthMs }.dropLast(1)
}

/** Brightness, contrast and saturation, each -1..1 with 0 = unchanged (-1 saturation = grey). */
@Serializable
data class Adjust(val brightness: Float = 0f, val contrast: Float = 0f, val saturation: Float = 0f, val hue: Float = 0f)

@Serializable
data class TimeRange(val startMs: Long, val endMs: Long)

/**
 * One animation key of an overlay, [atMs] after the overlay appears. Values are relative to the layer, so moving or
 * resizing it keeps its animation: offset [dx]/[dy] in px, [scale] around the centre, added [rotation], [opacity] multiplier.
 * [easing] shapes the change from the previous key to this one.
 */
@Serializable
data class Keyframe(
    val atMs: Long,
    val dx: Float = 0f,
    val dy: Float = 0f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    val opacity: Float = 1f,
    val easing: String = "linear",
)

/** A piece of a video asset (from [trimStartMs] to [trimEndMs] of the source), or a still image shown for that long. */
@Serializable
data class VideoClip(
    val id: String, val assetId: String, val trimStartMs: Long, val trimEndMs: Long, val volume: Float = 1f,
    val adjust: Adjust? = null,
    /** cut, or fade: dip through black from the previous clip into this one. */
    val transition: String = "cut",
) {
    val lengthMs get() = trimEndMs - trimStartMs
}

/** Part of an audio asset, played from [startMs] on the timeline. */
@Serializable
data class AudioClip(val id: String, val assetId: String, val startMs: Long, val trimStartMs: Long, val trimEndMs: Long, val volume: Float = 1f) {
    val lengthMs get() = trimEndMs - trimStartMs
}

/** Copies the fields every design layer shares, keeping the subtype. */
fun DesignLayer.withCommon(
    name: String = this.name,
    x: Float = this.x,
    y: Float = this.y,
    width: Float = this.width,
    height: Float = this.height,
    rotation: Float = this.rotation,
    visible: Boolean = this.visible,
    opacity: Float = this.opacity,
    id: String = this.id,
    group: String? = this.group,
): DesignLayer = when (this) {
    is TextLayer -> copy(id = id, name = name, x = x, y = y, width = width, height = height, rotation = rotation, visible = visible, opacity = opacity, group = group)
    is ShapeLayer -> copy(id = id, name = name, x = x, y = y, width = width, height = height, rotation = rotation, visible = visible, opacity = opacity, group = group)
    is ImageLayer -> copy(id = id, name = name, x = x, y = y, width = width, height = height, rotation = rotation, visible = visible, opacity = opacity, group = group)
}

val Project.kind: String get() = when (this) { is DrawingProject -> "drawing"; is DesignProject -> "design"; is VideoProject -> "video" }

private val COLOR = Regex("^#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})$")

/** "#RRGGBB" or "#AARRGGBB" → "#AARRGGBB" upper case, or null when invalid. */
fun normalizeColor(s: String): String? {
    if (!COLOR.matches(s)) return null
    val hex = s.substring(1).uppercase()
    return "#" + if (hex.length == 6) "FF$hex" else hex
}

/** "#AARRGGBB" → packed ARGB int, as android.graphics.Color expects. */
fun colorToArgb(s: String): Int = (normalizeColor(s) ?: "#FF000000").substring(1).toLong(16).toInt()
