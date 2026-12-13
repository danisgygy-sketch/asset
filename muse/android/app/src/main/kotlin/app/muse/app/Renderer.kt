package app.muse.app

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.BlurMaskFilter
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DiscretePathEffect
import android.graphics.LinearGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import app.muse.core.*
import java.io.ByteArrayOutputStream
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.roundToInt

/** Draws projects with android.graphics. The same code renders the screen, previews for agents and exports. */
class Renderer(private val assets: AssetStore) {

    private val images = object : LruCache<String, Bitmap>(64 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun image(assetId: String): Bitmap? {
        images.get(assetId)?.let { return it }
        val a = assets.get(assetId) ?: return null
        val f = assets.file(a)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > 4096) sample *= 2
        val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        images.put(assetId, bmp)
        return bmp
    }

    // shortcut: one decoded frame per (asset, ms); add a frame-accurate decoder pool if scrubbing feels slow
    private val frames = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** A still from a video asset at [ms], or the image itself for image assets. */
    fun frame(assetId: String, ms: Long): Bitmap? {
        val a = assets.get(assetId) ?: return null
        if (a.type == "image") return image(assetId)
        val key = "$assetId@$ms"
        frames.get(key)?.let { return it }
        val r = android.media.MediaMetadataRetriever()
        return try {
            r.setDataSource(assets.file(a).path)
            val us = ms * 1000
            val opt = android.media.MediaMetadataRetriever.OPTION_CLOSEST
            (if (android.os.Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(us, opt, 1920, 1920) else r.getFrameAtTime(us, opt))
                ?.also { frames.put(key, it) }
        } catch (e: Exception) {
            null
        } finally {
            r.release()
        }
    }

    /** Overlays of [p] shown at [ms], bottom to top, as their keyframes place them. */
    fun overlaysAt(p: VideoProject, ms: Long) = p.layers.filter { l -> l.visible && p.timing[l.id].let { it == null || ms in it.startMs until it.endMs } }.map { p.animated(it, ms) }

    /** Renders to a bitmap whose longest side is at most [maxSize]. [onlyLayer] renders one drawing layer on transparency; a video renders the frame at [timeMs]. */
    fun bitmap(p: Project, maxSize: Int, onlyLayer: String? = null, timeMs: Long = 0): Bitmap {
        val s = minOf(1f, maxSize.toFloat() / max(p.width, p.height))
        val bmp = Bitmap.createBitmap(max(1, (p.width * s).roundToInt()), max(1, (p.height * s).roundToInt()), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(s, s)
        draw(c, p, onlyLayer, timeMs)
        return bmp
    }

    /** [format] png or jpeg. JPEG has no transparency, so it gets a white backdrop first. */
    fun encode(p: Project, maxSize: Int, onlyLayer: String? = null, format: String = "png", timeMs: Long = 0): Platform.Image {
        var bmp = bitmap(p, maxSize, onlyLayer, timeMs)
        val jpeg = format == "jpeg"
        if (jpeg) bmp = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888).also { Canvas(it).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(bmp, 0f, 0f, null) }; bmp.recycle() }
        val out = ByteArrayOutputStream()
        bmp.compress(if (jpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, if (jpeg) 92 else 100, out)
        return Platform.Image(out.toByteArray(), bmp.width, bmp.height, if (jpeg) "image/jpeg" else "image/png").also { bmp.recycle() }
    }

    fun draw(c: Canvas, p: Project, onlyLayer: String? = null, timeMs: Long = 0) {
        if (onlyLayer == null) c.drawColor(colorToArgb(p.background))
        when (p) {
            is DrawingProject -> if (onlyLayer != null) p.layers.filter { it.id == onlyLayer }.forEach { drawLayer(c, it, p) } else drawLayers(c, p)
            is DesignProject -> p.layers.filter { it.visible }.forEach { drawLayer(c, it) }
            is VideoProject -> {
                val starts = p.clipStarts()
                // past the end, hold the last frame
                val i = starts.indices.lastOrNull { starts[it] <= timeMs } ?: -1
                if (i >= 0) {
                    val clip = p.clips[i]
                    val inClip = (timeMs - starts[i]).coerceIn(0, clip.lengthMs - 1)
                    frame(clip.assetId, clip.trimStartMs + inClip)?.let { f ->
                        val s = minOf(p.width.toFloat() / f.width, p.height.toFloat() / f.height)
                        val (w, h) = f.width * s to f.height * s
                        c.drawBitmap(f, null, RectF((p.width - w) / 2, (p.height - h) / 2, (p.width + w) / 2, (p.height + h) / 2),
                            Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = filter(colorMatrix(clip.adjust, p.fadeAt(i, inClip))) })
                    }
                }
                overlaysAt(p, timeMs).forEach { drawLayer(c, it) }
            }
        }
    }

    // ------------------------------------------------ drawing layers

    /** Visible layers bottom to top; a layer and the clipped layers right above it draw as one group with its blend. */
    private fun drawLayers(c: Canvas, p: DrawingProject) {
        var i = 0
        while (i < p.layers.size) {
            val base = p.layers[i]
            val clipped = p.layers.drop(i + 1).takeWhile { it.clip }
            i += 1 + clipped.size
            if (!base.visible) continue
            val group = if (base.blend == "normal" && clipped.isEmpty()) null else c.saveLayer(null, Paint().apply { if (base.blend != "normal") blend(base.blend) })
            drawLayer(c, base, p)
            clipped.filter { it.visible }.forEach { cl ->
                val save = c.saveLayer(null, Paint().apply { alpha = (cl.opacity * 255).roundToInt(); xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) })
                drawLayerContent(c, cl, p.width, p.height)
                c.restoreToCount(save)
            }
            group?.let { c.restoreToCount(it) }
        }
    }

    private fun drawLayer(c: Canvas, l: DrawingLayer, p: DrawingProject) {
        // an offscreen layer so the eraser only removes pixels of this layer
        val save = c.saveLayerAlpha(null, (l.opacity * 255).roundToInt())
        drawLayerContent(c, l, p.width, p.height)
        c.restoreToCount(save)
    }

    /** The layer at full opacity onto [c], which must be (or sit on) a layer of its own; [w]×[h] is the document size. */
    internal fun drawLayerContent(c: Canvas, l: DrawingLayer, w: Int, h: Int) {
        fun content(c: Canvas) = l.image?.let { im ->
            image(im.assetId)?.let {
                c.save()
                c.rotate(im.rotation, im.x + im.width / 2, im.y + im.height / 2)
                if (im.flip) c.scale(-1f, 1f, im.x + im.width / 2, 0f)
                c.drawBitmap(it, null, RectF(im.x, im.y, im.x + im.width, im.y + im.height), Paint(Paint.FILTER_BITMAP_FLAG))
                c.restore()
            }
        }
        val look = filter(colorMatrix(l.adjust))
        if (l.strokes.none { it.brush == "fill" } && l.blur <= 0f && look == null) { content(c); l.strokes.forEach { drawStroke(c, it) }; return }
        // fills read the pixels painted so far and filters work on pixels, so such a layer is painted on a bitmap of its own
        val s = minOf(1f, FILL_MAX / maxOf(w, h).toFloat())
        val bmp = Bitmap.createBitmap(maxOf(1, (w * s).roundToInt()), maxOf(1, (h * s).roundToInt()), Bitmap.Config.ARGB_8888)
        val bc = Canvas(bmp).apply { scale(s, s) }
        content(bc)
        l.strokes.forEach { st ->
            if (st.brush != "fill") return@forEach drawStroke(bc, st)
            val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
            val argb = colorToArgb(st.color).let { (((it ushr 24) * st.opacity).roundToInt() shl 24) or (it and 0xFFFFFF) }
            floodFill(px, bmp.width, bmp.height, (st.points[0] * s).toInt(), (st.points[1] * s).toInt(), argb)
            bmp.setPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        }
        if (l.blur > 0f) {
            val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
            blur(px, bmp.width, bmp.height, (l.blur * s).roundToInt())
            bmp.setPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        }
        c.drawBitmap(bmp, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = look })
        bmp.recycle()
    }

    fun strokePaint(color: String, opacity: Float, erase: Boolean) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        val argb = colorToArgb(color)
        this.color = argb
        alpha = ((argb ushr 24) * opacity).roundToInt()
        if (erase) { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT); this.color = android.graphics.Color.BLACK; alpha = (255 * opacity).roundToInt() }
    }

    /** The look of each brush type; the same paint is used for every segment of a stroke. */
    private fun Paint.brush(type: String, size: Float) {
        when (type) {
            "pencil" -> { alpha = alpha * 85 / 100; pathEffect = DiscretePathEffect(3f, maxOf(0.5f, size * 0.15f)) }
            "marker" -> { alpha = alpha * 70 / 100; strokeCap = Paint.Cap.SQUARE; strokeJoin = Paint.Join.BEVEL }
            "airbrush" -> { alpha = alpha * 60 / 100; maskFilter = BlurMaskFilter(maxOf(1f, size * 0.35f), BlurMaskFilter.Blur.NORMAL) }
        }
    }

    /** One stroke onto [c]; fills need the layer's pixels and are painted by [drawLayerContent]. */
    internal fun drawStroke(c: Canvas, s: Stroke) {
        val pts = s.points
        val n = pts.size / 3
        if (n == 0 || s.brush == "fill") return
        if (s.brush == "gradient" || s.brush == "radial") {
            val from = colorToArgb(s.color).let { (((it ushr 24) * s.opacity).roundToInt() shl 24) or (it and 0xFFFFFF) }
            val to = from and 0xFFFFFF
            val (x2, y2) = pts[(n - 1) * 3] to pts[(n - 1) * 3 + 1]
            c.drawPaint(Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = if (s.brush == "radial") RadialGradient(pts[0], pts[1], maxOf(1f, hypot(x2 - pts[0], y2 - pts[1])), from, to, Shader.TileMode.CLAMP)
                else LinearGradient(pts[0], pts[1], x2, y2, from, to, Shader.TileMode.CLAMP)
            })
            return
        }
        val paint = strokePaint(s.color, s.opacity, s.erase).apply { if (!s.erase) brush(s.brush, s.size) }
        val uniform = (0 until n).all { pts[it * 3 + 2] == pts[2] }
        if (n == 1) { paint.strokeWidth = s.size * pts[2]; c.drawPoint(pts[0], pts[1], paint); return }
        if (uniform) {
            paint.strokeWidth = s.size * pts[2]
            val path = Path().apply {
                moveTo(pts[0], pts[1])
                for (i in 1 until n) {
                    val (px, py) = pts[(i - 1) * 3] to pts[(i - 1) * 3 + 1]
                    val (x, y) = pts[i * 3] to pts[i * 3 + 1]
                    quadTo(px, py, (px + x) / 2, (py + y) / 2) // smooth through midpoints
                }
                lineTo(pts[(n - 1) * 3], pts[(n - 1) * 3 + 1])
            }
            c.drawPath(path, paint)
        } else {
            // pressure varies: one segment per pair, width from the pressure at its end
            for (i in 1 until n) {
                paint.strokeWidth = s.size * pts[i * 3 + 2]
                c.drawLine(pts[(i - 1) * 3], pts[(i - 1) * 3 + 1], pts[i * 3], pts[i * 3 + 1], paint)
            }
        }
    }

    // ------------------------------------------------ design layers

    private fun drawLayer(c: Canvas, l: DesignLayer) {
        val save = when {
            l.blend != "normal" -> c.saveLayer(null, Paint().apply { alpha = (l.opacity * 255).roundToInt(); blend(l.blend) })
            l.opacity < 1f -> c.saveLayerAlpha(null, (l.opacity * 255).roundToInt())
            else -> c.save()
        }
        c.rotate(l.rotation, l.x + l.width / 2, l.y + l.height / 2)
        val box = RectF(l.x, l.y, l.x + l.width, l.y + l.height)
        when (l) {
            is ShapeLayer -> {
                val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = colorToArgb(l.fill)
                    l.gradient?.let { end ->
                        // the gradient line runs through the box centre along the angle, reaching the box edges
                        val r = Math.toRadians(l.gradientAngle.toDouble())
                        val (dx, dy) = (cos(r) * l.width / 2).toFloat() to (sin(r) * l.height / 2).toFloat()
                        val (cx, cy) = box.centerX() to box.centerY()
                        shader = LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, colorToArgb(l.fill), colorToArgb(end), Shader.TileMode.CLAMP)
                    }
                }
                val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = colorToArgb(l.strokeColor); strokeWidth = l.strokeWidth }
                if (l.shape == "ellipse") { c.drawOval(box, fill); if (l.strokeWidth > 0) c.drawOval(box, stroke) }
                else { c.drawRoundRect(box, l.cornerRadius, l.cornerRadius, fill); if (l.strokeWidth > 0) c.drawRoundRect(box, l.cornerRadius, l.cornerRadius, stroke) }
            }
            is TextLayer -> {
                c.translate(l.x, l.y)
                textLayout(l).draw(c)
            }
            is ImageLayer -> image(l.assetId)?.let { bmp ->
                val src = l.crop?.let { (cl, ct, cr, cb) -> Rect((bmp.width * cl).roundToInt(), (bmp.height * ct).roundToInt(), (bmp.width * (1 - cr)).roundToInt(), (bmp.height * (1 - cb)).roundToInt()) }
                c.drawBitmap(bmp, src, box, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { colorFilter = filter(colorMatrix(l.adjust)) })
            }
                ?: c.drawRect(box, Paint().apply { color = 0x33888888 })
        }
        c.restoreToCount(save)
    }

    fun textLayout(l: TextLayer): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = l.fontSize
            color = colorToArgb(l.color)
            val family = when (l.font) { "serif" -> Typeface.SERIF; "mono" -> Typeface.MONOSPACE; "condensed" -> Typeface.create("sans-serif-condensed", Typeface.NORMAL); else -> Typeface.SANS_SERIF }
            typeface = Typeface.create(family, if (l.bold) Typeface.BOLD else Typeface.NORMAL)
            if (l.shadow) setShadowLayer(l.fontSize * 0.08f, 0f, l.fontSize * 0.04f, 0x99000000.toInt())
        }
        val align = when (l.align) { "center" -> Layout.Alignment.ALIGN_CENTER; "end" -> Layout.Alignment.ALIGN_OPPOSITE; else -> Layout.Alignment.ALIGN_NORMAL }
        return StaticLayout.Builder.obtain(l.text, 0, l.text.length, paint, max(1, l.width.roundToInt())).setAlignment(align).setLineSpacing(0f, l.lineSpacing).build()
    }
}

/**
 * Renders a drawing while it is being painted. What lies under the active layer's clip group, the group's layers around
 * the active one and the runs of layers above are kept as rasters, so a new stroke costs one stroke, not the whole
 * painting, and clipping masks and blend modes still look right. Anything other than strokes appended to the active
 * layer rebuilds what changed.
 */
class DrawingCache(private val r: Renderer, private val maxSize: Int) {
    private var below: Bitmap? = null
    private var before: Bitmap? = null // the group's layers under the active one, when the active layer is clipped
    private var active: Bitmap? = null
    private var after: List<Pair<DrawingLayer, Bitmap>> = emptyList() // the group's clipped layers above the active one
    private var above: List<Pair<String, Bitmap>> = emptyList() // blend mode and raster of each run above the group
    private var base: DrawingLayer? = null
    private var others: List<DrawingLayer> = emptyList()
    private var frame: List<Any> = emptyList()
    private var activeLayer: DrawingLayer? = null
    /** Strokes rasterized so far; tests use it to prove appends are incremental. */
    var strokesDrawn = 0; private set

    fun render(p: DrawingProject, activeId: String): Bitmap {
        val i = p.layers.indexOfFirst { it.id == activeId }.takeIf { it >= 0 } ?: p.layers.lastIndex
        val l = p.layers[i]
        val s = minOf(1f, maxSize.toFloat() / maxOf(p.width, p.height))
        val (w, h) = maxOf(1, (p.width * s).roundToInt()) to maxOf(1, (p.height * s).roundToInt())
        fun canvas(b: Bitmap) = Canvas(b).apply { scale(s, s) }
        fun blank() = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        fun raster(layers: List<DrawingLayer>) = blank().also { r.draw(canvas(it), p.copy(background = "#00000000", layers = layers)) }
        // the clip group of the active layer: its base [g0] and the clipped layers on it, up to [g1]
        var g0 = i; while (g0 > 0 && p.layers[g0].clip) g0--
        var g1 = i + 1; while (g1 < p.layers.size && p.layers[g1].clip) g1++

        val newFrame = listOf(p.id, p.width, p.height, p.background, l.id, i, maxSize)
        val sameOthers = newFrame == frame && others.size == p.layers.size - 1 &&
            p.layers.filterIndexed { j, _ -> j != i }.withIndex().all { (j, o) -> o === others[j] }
        if (!sameOthers) {
            below = blank().also { b -> canvas(b).let { c -> r.draw(c, p.copy(layers = p.layers.take(g0))) } }
            // the group's own blend is applied when composing, so it is drawn normally here
            before = if (i > g0) raster(p.layers.subList(g0, i).mapIndexed { j, x -> if (j == 0) x.copy(blend = "normal") else x }) else null
            after = p.layers.subList(i + 1, g1).filter { it.visible }.map { x -> x to blank().also { r.drawLayerContent(canvas(it), x, p.width, p.height) } }
            above = runs(p.layers.drop(g1)).map { (blend, ls) -> blend to raster(ls) }
            base = p.layers[g0]
            others = p.layers.filterIndexed { j, _ -> j != i }
            frame = newFrame
            activeLayer = null
        }
        if (i == g0) base = l

        val old = activeLayer
        val appended = old != null && old.image === l.image && l.strokes.size >= old.strokes.size && l.adjust == null && l.blur <= 0f &&
            old.strokes.indices.all { l.strokes[it] === old.strokes[it] } && l.strokes.drop(old.strokes.size).none { it.brush == "fill" }
        if (appended) {
            val c = canvas(active!!)
            l.strokes.drop(old!!.strokes.size).forEach { r.drawStroke(c, it); strokesDrawn++ }
        } else if (old !== l) {
            active = blank().also { r.drawLayerContent(canvas(it), l, p.width, p.height) }
            strokesDrawn += l.strokes.size
        }
        activeLayer = l
        return blank().also { compose(Canvas(it), RectF(0f, 0f, w.toFloat(), h.toFloat()), emptyList()) }
    }

    /**
     * Draws the last [render] in document units onto [c] with [strokes] painted into the active layer,
     * so a stroke in progress (an erase or its mirror included) looks as it will once committed.
     */
    fun drawLive(c: Canvas, width: Int, height: Int, strokes: List<Stroke>) {
        if (activeLayer == null) return
        compose(c, RectF(0f, 0f, width.toFloat(), height.toFloat()), strokes)
    }

    private fun compose(c: Canvas, dst: RectF, live: List<Stroke>) {
        val l = activeLayer!!
        val b = base!!
        val f = Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(below!!, null, dst, f)
        if (b.visible) {
            val group = c.saveLayer(dst, Paint().apply { if (b.blend != "normal") blend(b.blend) })
            before?.let { c.drawBitmap(it, null, dst, f) }
            if (l.visible) {
                val save = c.saveLayer(dst, if (l === b) layerPaint(l.copy(blend = "normal")) else clipPaint(l))
                c.drawBitmap(active!!, null, dst, f)
                live.forEach { r.drawStroke(c, it) }
                c.restoreToCount(save)
            }
            after.forEach { (x, bmp) -> c.drawBitmap(bmp, null, dst, clipPaint(x).apply { isFilterBitmap = true }) }
            c.restoreToCount(group)
        }
        above.forEach { (blend, bmp) -> c.drawBitmap(bmp, null, dst, Paint(f).apply { if (blend != "normal") blend(blend) }) }
    }

    /** [layers] cut into clip groups; neighbouring normal groups share one run, a blended group is a run of its own (drawn normally). */
    private fun runs(layers: List<DrawingLayer>): List<Pair<String, List<DrawingLayer>>> {
        val out = mutableListOf<Pair<String, MutableList<DrawingLayer>>>()
        layers.forEachIndexed { j, x ->
            when {
                x.clip && j > 0 -> out.last().second += x
                x.blend == "normal" && out.lastOrNull()?.first == "normal" -> out.last().second += x
                else -> out += x.blend to mutableListOf(x.copy(blend = "normal"))
            }
        }
        return out
    }
}

private fun clipPaint(l: DrawingLayer) = Paint().apply { alpha = (l.opacity * 255).roundToInt(); xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) }

private const val FILL_MAX = 2048

private fun layerPaint(l: DrawingLayer) = Paint().apply { alpha = (l.opacity * 255).roundToInt(); if (l.blend != "normal") blend(l.blend) }

/** PorterDuff's MULTIPLY clears wherever the layer is transparent, so API 29+ uses the true blend modes. */
private fun Paint.blend(name: String) {
    if (Build.VERSION.SDK_INT >= 29) blendMode = mapOf("multiply" to BlendMode.MULTIPLY, "screen" to BlendMode.SCREEN, "overlay" to BlendMode.OVERLAY).getValue(name)
    // shortcut: Android 8–9 draws multiply as darken (close, not exact); drop when minSdk reaches 29
    else xfermode = PorterDuffXfermode(mapOf("multiply" to PorterDuff.Mode.DARKEN, "screen" to PorterDuff.Mode.SCREEN, "overlay" to PorterDuff.Mode.OVERLAY).getValue(name))
}

/** [m] from [colorMatrix] as a paint filter; Android's matrix takes offsets in 0..255. */
private fun filter(m: FloatArray?) = m?.let { ColorMatrixColorFilter(ColorMatrix(it.copyOf().apply { for (r in 0..3) this[r * 5 + 4] *= 255f })) }
