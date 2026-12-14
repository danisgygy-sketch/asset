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

/** A file from outside (a backup, a damaged save) may say anything: a 0 px or 1e9 px canvas cannot be drawn and would close the app. */
internal fun Project.sizeProblem(): String? =
    if (width in 1..Limits.MAX_CANVAS && height in 1..Limits.MAX_CANVAS) null else "canvas ${width}×$height is outside 1..${Limits.MAX_CANVAS} px"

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
    /** Layer folders; a layer's [DrawingLayer.folder] names one, and a folder's layers sit together in the stack. */
    val folders: List<LayerFolder> = emptyList(),
    override val formatVersion: Int = FORMAT_VERSION,
    /** Pictures shown beside the canvas while drawing (image asset ids); never part of the artwork. */
    val references: List<String> = emptyList(),
    /** The ruler and symmetry the artist left on, kept with the drawing. */
    val guides: DrawingGuides? = null,
    /** Comics: the series this drawing is an episode or page of, and its number; Home groups by series. */
    val series: String? = null,
    val episode: Int? = null,
    /** Named points (x, y) an agent can draw by instead of numbers: "chin", "eye_left", set by drawing_construct or drawing_landmarks. */
    val landmarks: Map<String, List<Float>> = emptyMap(),
    /** Each drawing_construct head by its prefix ("" for none): [HeadPose.toList], for drawing_draw_part. */
    val heads: Map<String, List<Float>> = emptyMap(),
) : Project {
    fun folderOf(l: DrawingLayer) = l.folder?.let { f -> folders.firstOrNull { it.id == f } }
    /** Shown: the layer and its folder are visible. */
    fun shown(l: DrawingLayer) = l.visible && folderOf(l)?.visible != false
    /** Locked by itself or by its folder. */
    fun isLocked(l: DrawingLayer) = l.locked || folderOf(l)?.locked == true
    /** The layer's opacity times its folder's. */
    fun opacityOf(l: DrawingLayer) = l.opacity * (folderOf(l)?.opacity ?: 1f)
    /**
     * The layers as they draw: a folder's visibility and opacity folded into its layers.
     * shortcut: a folder's opacity multiplies each layer's, so overlapping layers inside a faded folder show through each other; render the folder offscreen if artists notice.
     */
    fun effective(): DrawingProject = if (folders.isEmpty()) this else copy(layers = layers.map { l -> if (shown(l) == l.visible && opacityOf(l) == l.opacity) l else l.copy(visible = shown(l), opacity = opacityOf(l)) }, folders = emptyList())
}

/** Drawing aids saved with a drawing: a ruler (straight, circle or perspective) and symmetry. They never print. */
@Serializable
data class DrawingGuides(val ruler: Ruler? = null, val symmetry: Symmetry? = null)

/** A folder of drawing layers (Ibis Paint style): shown, faded, locked and transformed as one. */
@Serializable
data class LayerFolder(val id: String, val name: String, val visible: Boolean = true, val opacity: Float = 1f, val locked: Boolean = false, val collapsed: Boolean = false)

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
    /** The [LayerFolder] this layer is in, or null. */
    val folder: String? = null,
    /** Locked layers cannot be painted, erased, moved or cleared. */
    val locked: Boolean = false,
    /** Alpha lock: new paint only lands where the layer already has paint. */
    val alphaLock: Boolean = false,
    /** A vector layer holds lines only, kept as editable paths: recolour, resize, reshape and erase parts of them later. */
    val vector: Boolean = false,
    /** A non-destructive mask: hides parts of the layer without touching its strokes. */
    val mask: LayerMask? = null,
    /** Tone curves, levels and a gradient map on the layer's pixels; null = none. */
    val tone: Tone? = null,
    /** Comic speech balloons and captions, drawn over the layer's paint and kept editable. */
    val balloons: List<Balloon> = emptyList(),
    /** Non-destructive effects on the layer's pixels, top to bottom (types from [LAYER_FX]). */
    val effects: List<Fx> = emptyList(),
    /** Outline, drop shadow and glow around what the layer shows. */
    val appearance: Appearance? = null,
    /** Comic panel borders kept on this layer, editable. */
    val panels: List<Panel> = emptyList(),
    /** Show the layer's paint only inside this panel (any layer's); null = everywhere. Balloons are never cut. */
    val inPanel: String? = null,
)

/** A comic panel: a closed outline ([points] x, y pairs, canvas px) drawn as a border [border] px wide. */
@Serializable
data class Panel(val id: String, val points: List<Float>, val border: Float = 6f, val color: String = "#FF111111")

/** The balloon shapes: speech, rectangle, rounded box, shout (spiky), thought (cloud), whisper (dashed), wavy (a shaky voice), narration (caption box), none (bare text, e.g. SFX). */
val BALLOON_SHAPES = listOf("oval", "box", "round", "shout", "thought", "whisper", "wavy", "narration", "none")

/**
 * A comic balloon: [text] inside a [shape] centred on ([x], [y]), [width] wide. [height] 0 = just tall enough for the
 * text. The tail points at ([tailX], [tailY]) (the speaker); null = no tail.
 */
@Serializable
data class Balloon(
    val id: String,
    val text: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float = 0f,
    val shape: String = "oval",
    val tailX: Float? = null,
    val tailY: Float? = null,
    val fontSize: Float = 32f,
    val font: String = "sans",
    val bold: Boolean = false,
    val italic: Boolean = false,
    val color: String = "#FF111111",
    val fill: String = "#FFFFFFFF",
    val stroke: String = "#FF111111",
    val strokeWidth: Float = 4f,
    /** Turn in degrees around its centre (sound effects are often slanted). */
    val rotation: Float = 0f,
)

/**
 * A drawing layer's mask. Its [strokes] are painted like a layer's, and where they have paint the layer is hidden (erase
 * strokes give it back). [invert]: the paint shows the layer instead. [enabled] false shows the layer whole for a while.
 */
@Serializable
data class LayerMask(val strokes: List<Stroke> = emptyList(), val enabled: Boolean = true, val invert: Boolean = false)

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
     * "lasso" fills the polygon through the points;
     * "gradient" / "radial" fade [color] to transparent from the first point to the second.
     */
    val brush: String = "round",
    /** When it was painted (ms), for the time-lapse; 0 for strokes from before it was recorded. */
    val at: Long = 0,
    /** A customised brush: when set, the stroke is drawn as stamps of this tip instead of [brush]'s line. */
    val spec: BrushSpec? = null,
    /** Painted with alpha lock on: it only covers what the layer had under it. */
    val alphaLock: Boolean = false,
    /**
     * On a vector layer: the line as an editable cubic Bézier path, 7 numbers per node (x, y, in-handle x, y,
     * out-handle x, y, pressure). [points] is then sampled from it, so everything that draws points draws the path.
     */
    val nodes: List<Float>? = null,
    /** Line type: solid, dashed or dotted. */
    val dash: String = "solid",
    /** A bucket fill's settings; null = the defaults (this layer's lines, tolerance 32, no gap closing, 1 px under the lines). */
    val fill: FillOpts? = null,
    /** Painted only inside this selection: a mask image asset (see drawing_select), alpha = how much shows. */
    val within: String? = null,
)

/**
 * How a bucket fill finds its area. [ref]: null = the fill's own layer, "all" = every visible layer as shown, or a layer id
 * (lines on a reference layer, colour on this one). [gap]: openings in the lines up to this wide (px) are closed.
 */
@Serializable
data class FillOpts(val ref: String? = null, val gap: Float = 0f, val tolerance: Int = 32, val expand: Float = 1f)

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
    /** The taper also fades the paint in and out (ink and watercolour ends), not only thins it. */
    val taperOpacity: Boolean = false,
    /** Colour jitter per stamp, 0..1: hue (up to ±60°), saturation and brightness (each up to ±50%). Foliage, fur, skin, texture. */
    val hueJitter: Float = 0f,
    val satJitter: Float = 0f,
    val valueJitter: Float = 0f,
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
    override val guides: LayoutGuides? = null,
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
    /** Effect stack, applied in order to the layer inside its box. */
    val effects: List<Fx>
    /** What of the layer shows (a shape, or another layer as a track matte); null = all of it. */
    val mask: Mask?
    /** Background removal (chroma or luma key), applied before the effects. */
    val key: Key?
    /** Outline, shadow, glow, border and rounded corners (text, shape and image layers). */
    val appearance: Appearance?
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
    override val effects: List<Fx> = emptyList(),
    override val mask: Mask? = null,
    override val key: Key? = null,
    override val appearance: Appearance? = null,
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
    /** Bend the text along an arc of this many degrees (one line); negative bends it down. 0 = straight. */
    val arc: Float = 0f,
    /** When set, the letters fade from [color] to this colour along [gradientAngle] degrees (0 = left to right). */
    val gradient: String? = null,
    val gradientAngle: Float = 0f,
    /** Video: how the text appears, from [REVEALS]: letter by letter (typewriter) or word by word over [revealMs]. */
    val reveal: String = "none",
    val revealMs: Long = 1000,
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
    /** One of [SHAPES]; "path" draws [path]. */
    val shape: String = "rect",
    val fill: String = "#FF4F8CFF",
    val cornerRadius: Float = 0f,
    val strokeColor: String = "#FF000000",
    val strokeWidth: Float = 0f,
    /** When set, the fill fades from [fill] to this color along [gradientAngle] (degrees, 90 = top to bottom). */
    val gradient: String? = null,
    val gradientAngle: Float = 90f,
    /** polygon: corners; star: points. */
    val sides: Int = 5,
    /** star: inner radius as a share of the outer one; arrow / cross: thickness of the shaft / arms, a share of the box. */
    val inner: Float = 0.45f,
    /** path: a closed cubic Bézier outline, 6 numbers per node (x, y, in-handle x, y, out-handle x, y) as fractions of the box. */
    val path: List<Float>? = null,
    override val rotation: Float = 0f,
    override val visible: Boolean = true,
    override val opacity: Float = 1f,
    override val blend: String = "normal",
    override val group: String? = null,
    override val effects: List<Fx> = emptyList(),
    override val mask: Mask? = null,
    override val key: Key? = null,
    override val appearance: Appearance? = null,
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
    override val effects: List<Fx> = emptyList(),
    override val mask: Mask? = null,
    override val key: Key? = null,
    override val appearance: Appearance? = null,
) : DesignLayer

/**
 * A video playing on its own track above the main one (picture-in-picture): part of a video asset, [trimStartMs] to
 * [trimEndMs], at [speed] (or along [ramp]), shown in its box and timed by the project's timing like any overlay.
 */
@Serializable
@SerialName("video")
data class VideoLayer(
    override val id: String,
    override val name: String,
    override val x: Float,
    override val y: Float,
    override val width: Float,
    override val height: Float,
    val assetId: String,
    val trimStartMs: Long,
    val trimEndMs: Long,
    val volume: Float = 1f,
    override val speed: Float = 1f,
    override val ramp: List<SpeedKey>? = null,
    val keepPitch: Boolean = true,
    /** Fractions cut from the left, top, right and bottom of the source, or null. */
    val crop: List<Float>? = null,
    /** fill: cover the box (cutting the overflow); fit: show it whole inside the box. */
    val fit: String = "fill",
    override val rotation: Float = 0f,
    override val visible: Boolean = true,
    override val opacity: Float = 1f,
    override val blend: String = "normal",
    override val group: String? = null,
    override val effects: List<Fx> = emptyList(),
    override val mask: Mask? = null,
    override val key: Key? = null,
    override val appearance: Appearance? = null,
) : DesignLayer, Timed {
    override val spanMs get() = trimEndMs - trimStartMs
    val lengthMs get() = playedMs()
}

// ---------------------------------------------------------------- Creative Studio (video)

/** Projects whose content is a stack of [DesignLayer]s: designs, and the overlays of a video. */
sealed interface LayeredProject : Project {
    val layers: List<DesignLayer>
    /** Bleed and safe-area guides shown while editing; null = none. */
    val guides: LayoutGuides?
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
    override val guides: LayoutGuides? = null,
    /** Named points in time, sorted by [Marker.atMs]. */
    val markers: List<Marker> = emptyList(),
    /** Audio lanes by number; a lane missing here plays with [AudioTrack] defaults. */
    val audioTracks: List<AudioTrack> = emptyList(),
    /** Subtitles, sorted by start, never overlapping; all drawn in [captionStyle]. */
    val captions: List<Caption> = emptyList(),
    val captionStyle: CaptionStyle = CaptionStyle(),
) : LayeredProject {
    /** Also drops the timing and keyframes of overlays that no longer exist. */
    override fun withLayers(layers: List<DesignLayer>) = layers.map { it.id }.toSet().let { ids ->
        copy(layers = layers, timing = timing.filterKeys { it in ids }, keyframes = keyframes.filterKeys { it in ids })
    }
    val durationMs: Long get() = clipStarts().lastOrNull()?.let { it + clips.last().lengthMs } ?: 0L
    /** How long clip [i] overlaps the one before it: its transition, if that kind overlaps, at most half of either clip. */
    fun overlapMs(i: Int): Long {
        val c = clips.getOrNull(i) ?: return 0
        if (i == 0 || c.transition !in OVERLAP_TRANSITIONS) return 0
        return c.transitionMs.coerceAtMost(minOf(clips[i - 1].lengthMs, c.lengthMs) / 2).coerceAtLeast(0)
    }
    /** Where each clip starts on the timeline. */
    fun clipStarts(): List<Long> = clips.indices.runningFold(0L) { t, i -> t + clips[i].lengthMs - overlapMs(i + 1) }.dropLast(1)
    /** The main-track clip playing at [ms] (the last one past the end), or -1 before any. */
    fun clipIndexAt(ms: Long) = clipStarts().let { st -> st.indices.lastOrNull { st[it] <= ms } ?: -1 }
    fun clipStartAt(ms: Long) = clipIndexAt(ms).let { if (it < 0) 0L else clipStarts()[it] }
}

/** Brightness, contrast and saturation, each -1..1 with 0 = unchanged (-1 saturation = grey). */
@Serializable
data class Adjust(val brightness: Float = 0f, val contrast: Float = 0f, val saturation: Float = 0f, val hue: Float = 0f,
                  /** A film look from [LOOKS] over the adjustment, mixed in by [lookAmount] (0..1); null = none. */
                  val look: String? = null, val lookAmount: Float = 1f)

@Serializable
data class TimeRange(val startMs: Long, val endMs: Long)

/** One subtitle: [text] (may hold new lines) on screen from [startMs] to [endMs]. */
@Serializable
data class Caption(val startMs: Long, val endMs: Long, val text: String)

/**
 * How every caption looks: letters [fontSize] as a share of the frame height, centred, their middle at [y] (share of the
 * height from the top), with an optional [box] behind them and an [outline].
 */
@Serializable
data class CaptionStyle(val font: String = "sans", val fontSize: Float = 0.045f, val color: String = "#FFFFFFFF", val bold: Boolean = true,
                        val box: String? = "#99000000", val outline: String? = null, val y: Float = 0.82f)

/** A bookmark on the video timeline. */
@Serializable
data class Marker(val id: String, val atMs: Long, val name: String = "", val color: String = "#FFFFC107")

/**
 * One animation key of an overlay ([atMs] after it appears) or a main-track clip ([atMs] after the clip starts). Values
 * are relative, so moving or resizing keeps the animation: offset [dx]/[dy] in px, [scale] around the centre, added
 * [rotation], [opacity] multiplier, and (clips only) [flash], a mix toward white. [easing] shapes the change from the
 * previous key to this one.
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
    /** For easing "bezier": x1, y1, x2, y2 of the curve from the previous key (as CSS cubic-bezier). */
    val curve: List<Float>? = null,
    val flash: Float = 0f,
)

/** A piece of a video asset (from [trimStartMs] to [trimEndMs] of the source), or a still image shown for that long. */
@Serializable
data class VideoClip(
    val id: String, val assetId: String, val trimStartMs: Long, val trimEndMs: Long, override val volume: Float = 1f,
    val adjust: Adjust? = null,
    /** How this clip follows the previous one: cut, fade (dip through black) or an overlapping kind from [TRANSITIONS]. */
    val transition: String = "cut",
    /** How long an overlapping transition into this clip lasts. */
    val transitionMs: Long = 500,
    /** Effect stack, applied in order after the clip's colour adjustment. */
    val effects: List<Fx> = emptyList(),
    /** A shape mask, as fractions of the clip's own picture: it moves, scales and turns with the clip. */
    val mask: Mask? = null,
    /** Background removal, before the effects. */
    val key: Key? = null,
    override val speed: Float = 1f,
    /** A speed curve across the clip; replaces [speed] when set. */
    override val ramp: List<SpeedKey>? = null,
    /** Keep the sound's pitch when the speed changes. */
    val keepPitch: Boolean = true,
    /** Placement in the frame: offset of the centre in px, size factor and clockwise turn, after fitting. */
    val x: Float = 0f,
    val y: Float = 0f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    /** Fractions cut from the left, top, right and bottom of the source, or null. */
    val crop: List<Float>? = null,
    /** fit: whole picture inside the frame (bars where it does not fill); fill: cover the frame, cutting the overflow. */
    val fit: String = "fit",
    /** The clip's sound: fades and volume keys, as on [AudioClip]. */
    override val fadeInMs: Long = 0,
    override val fadeOutMs: Long = 0,
    override val volumeKeys: List<VolumeKey> = emptyList(),
    /** Camera moves over the clip (zoom, pan, beat hits), after its placement; sorted by [Keyframe.atMs]. */
    val keys: List<Keyframe> = emptyList(),
) : Timed, Loudness {
    override val spanMs get() = trimEndMs - trimStartMs
    /** How long it plays on the timeline, speed included. */
    override val lengthMs get() = playedMs()
    val placed get() = x != 0f || y != 0f || scale != 1f || rotation != 0f
}

/**
 * Part of an audio asset, played from [startMs] on the timeline. [fadeInMs] / [fadeOutMs] ramp it up from and down to
 * silence; [volumeKeys] (ms into the clip → volume, straight lines between) replace [volume] when set.
 */
@Serializable
data class AudioClip(
    val id: String, val assetId: String, val startMs: Long, val trimStartMs: Long, val trimEndMs: Long, override val volume: Float = 1f,
    override val fadeInMs: Long = 0, override val fadeOutMs: Long = 0, override val volumeKeys: List<VolumeKey> = emptyList(),
    /** Which [VideoProject.audioTracks] lane it plays on. */
    val track: Int = 0,
) : Loudness {
    override val lengthMs get() = trimEndMs - trimStartMs
}

/** A sound's loudness over its [lengthMs] on the timeline: flat [volume] or [volumeKeys], with fades in and out. */
interface Loudness {
    val volume: Float
    val fadeInMs: Long
    val fadeOutMs: Long
    val volumeKeys: List<VolumeKey>
    val lengthMs: Long
    val shaped get() = fadeInMs > 0 || fadeOutMs > 0 || volumeKeys.isNotEmpty()
}

/**
 * An audio lane's own controls. [voice] lanes (narration) make every lane with [duck] > 0 quieter by that much while they play.
 * [solo] on any lane silences the lanes without it.
 */
@Serializable
data class AudioTrack(val name: String = "", val volume: Float = 1f, val muted: Boolean = false, val solo: Boolean = false, val voice: Boolean = false, val duck: Float = 0f)

@Serializable
data class VolumeKey(val atMs: Long, val volume: Float)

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
    effects: List<Fx> = this.effects,
    mask: Mask? = this.mask,
    key: Key? = this.key,
    appearance: Appearance? = this.appearance,
): DesignLayer = when (this) {
    is TextLayer -> copy(id = id, name = name, x = x, y = y, width = width, height = height, rotation = rotation, visible = visible, opacity = opacity, group = group, effects = effects, mask = mask, key = key, appearance = appearance)
    is ShapeLayer -> copy(id = id, name = name, x = x, y = y, width = width, height = height, rotation = rotation, visible = visible, opacity = opacity, group = group, effects = effects, mask = mask, key = key, appearance = appearance)
    is ImageLayer -> copy(id = id, name = name, x = x, y = y, width = width, height = height, rotation = rotation, visible = visible, opacity = opacity, group = group, effects = effects, mask = mask, key = key, appearance = appearance)
    is VideoLayer -> copy(id = id, name = name, x = x, y = y, width = width, height = height, rotation = rotation, visible = visible, opacity = opacity, group = group, effects = effects, mask = mask, key = key, appearance = appearance)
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
