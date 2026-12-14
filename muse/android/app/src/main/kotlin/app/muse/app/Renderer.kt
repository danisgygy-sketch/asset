package app.muse.app

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.BlurMaskFilter
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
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
/** System families behind the built-in fonts that are not one of Typeface's constants. */
val BUILTIN_FAMILIES = mapOf("condensed" to "sans-serif-condensed", "light" to "sans-serif-light", "medium" to "sans-serif-medium",
    "black" to "sans-serif-black", "cursive" to "cursive", "casual" to "casual", "smallcaps" to "sans-serif-smallcaps")

/** [bundled] reads the app's own files (fonts, textures); without it those fall back to the system font and code-made textures. */
class Renderer(private val assets: AssetStore, private val bundled: android.content.res.AssetManager? = null) {

    // a quarter of the app's memory: one 4096² picture alone is 64 MB, so a fixed 64 MB held only one
    private val images = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 4).toInt().coerceAtLeast(64 * 1024 * 1024)) {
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
        .map { l -> if (l is TextLayer && l.reveal != "none") l.copy(text = revealed(l.text, l.reveal, l.revealMs, ms - (p.timing[l.id]?.startMs ?: 0))) else l }

    /** The caption on screen at [ms], centred on [CaptionStyle.y], with its box or outline. */
    fun drawCaption(c: Canvas, p: VideoProject, ms: Long) {
        val cap = p.captions.at(ms) ?: return
        val st = p.captionStyle
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = st.fontSize * p.height; color = colorToArgb(st.color)
            typeface = Typeface.create(typeface(null, st.font), if (st.bold) Typeface.BOLD else Typeface.NORMAL)
        }
        val layout = StaticLayout.Builder.obtain(cap.text, 0, cap.text.length, paint, max(1, (p.width * 0.86f).roundToInt())).setAlignment(Layout.Alignment.ALIGN_CENTER).build()
        c.save()
        c.translate(p.width * 0.07f, st.y * p.height - layout.height / 2f)
        st.box?.let { b ->
            val pad = paint.textSize * 0.3f
            val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorToArgb(b) }
            for (i in 0 until layout.lineCount) if (layout.getLineMax(i) > 0f)
                c.drawRoundRect(layout.getLineLeft(i) - pad, layout.getLineTop(i) - pad / 4, layout.getLineRight(i) + pad, layout.getLineBottom(i) + pad / 4, pad / 2, pad / 2, bp)
        }
        st.outline?.let { o ->
            paint.style = Paint.Style.STROKE; paint.strokeJoin = Paint.Join.ROUND; paint.strokeWidth = paint.textSize * 0.16f; paint.color = colorToArgb(o)
            layout.draw(c)
            paint.style = Paint.Style.FILL; paint.color = colorToArgb(st.color)
        }
        layout.draw(c)
        c.restore()
    }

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
            is DrawingProject -> p.effective().let { e -> if (onlyLayer != null) e.layers.filter { it.id == onlyLayer }.forEach { drawLayer(c, it, e) } else drawLayers(c, e) }
            is DesignProject -> drawDesign(c, p.layers, p.layers, timeMs)
            is VideoProject -> {
                val shown = overlaysAt(p, timeMs)
                val starts = p.clipStarts()
                // past the end, hold the last frame
                val i = starts.indices.lastOrNull { starts[it] <= timeMs } ?: -1
                if (i >= 0) {
                    val over = p.overlapMs(i)
                    val into = timeMs - starts[i]
                    // an overlapping transition: the clip before plays on under the incoming one
                    if (over > 0 && into < over) transitionLooks(p.clips[i].transition, into.toFloat() / over).let { (out, inc) ->
                        drawClip(c, p, i - 1, timeMs - starts[i - 1], out, timeMs, shown)
                        drawClip(c, p, i, into, inc, timeMs, shown)
                    } else drawClip(c, p, i, into, Look(), timeMs, shown)
                }
                // picture-in-picture tracks sit under titles and stickers, as in the export where the compositor draws them first
                shown.filterIsInstance<VideoLayer>().forEach { v ->
                    val matte = v.mask?.source?.let { s -> shown.firstOrNull { it.id == s } ?: return@forEach } // its matte is not on screen: nothing shows
                    drawLayer(c, v, v.sourceAt(timeMs - (p.timing[v.id]?.startMs ?: 0)), timeMs, matte)
                }
                drawDesign(c, shown.filter { it !is VideoLayer }, p.layers, timeMs, hidden = clipMattes(p))
                drawCaption(c, p, timeMs)
            }
        }
    }

    /**
     * Main-track clip [i], [local] ms into it, as the export draws it: crop, fit or fill, the clip's move, scale and
     * turn, its colour, its effects, then [look] (a transition's move, zoom, fade and mask).
     */
    private fun drawClip(c: Canvas, p: VideoProject, i: Int, local: Long, look: Look, timeMs: Long, shown: List<DesignLayer>) {
        val clip = p.clips[i]
        val inClip = local.coerceIn(0, clip.lengthMs - 1)
        val f = frame(clip.assetId, clip.trimStartMs + clip.sourceAt(inClip)) ?: return
        val matte = clip.mask?.source?.let { s -> shown.firstOrNull { it.id == s } ?: return } // its matte is not on screen: nothing shows
        val (w, h) = p.width.toFloat() to p.height.toFloat()
        // the clip's own picture, fitted to the frame, then keyed (before its colour) and shape-masked, so the mask moves with it
        val shape = clip.mask?.takeIf { it.source == null }
        val pic = if (clip.key == null && shape == null) null else {
            @Suppress("DEPRECATION") val k = minOf(1f, c.matrix.mapRadius(1f))
            Bitmap.createBitmap(maxOf(1, (w * k).roundToInt()), maxOf(1, (h * k).roundToInt()), Bitmap.Config.ARGB_8888).also { b ->
                drawFrame(Canvas(b).apply { scale(k, k) }, f, clip.crop, clip.fit, RectF(0f, 0f, w, h))
                val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
                applyKeyAndMask(px, b.width, b.height, clip.key, shape, intArrayOf(0, 0, b.width, b.height))
                b.setPixels(px, 0, b.width, 0, 0, b.width, b.height)
            }
        }
        val save = c.save()
        look.clip?.let { (l, t, r, b) -> c.clipRect(l * w, t * h, r * w, b * h) }
        if (look.alpha < 1f) c.saveLayerAlpha(null, (look.alpha * 255).roundToInt())
        c.translate(look.dx * w, look.dy * h)
        c.scale(look.scale, look.scale, w / 2, h / 2)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = filter(colorMatrix(clip.adjust, p.fadeAt(i, inClip))) }
        val cam = keyAt(clip.keys, inClip)
        if (cam != null && cam.opacity < 1f) c.saveLayerAlpha(null, (cam.opacity * 255).roundToInt())
        val place = { cv: Canvas ->
            cv.save()
            // the camera keys move the placed picture, as the export's camera effect does after placement
            if (cam != null) { cv.translate(w / 2 + cam.dx, h / 2 + cam.dy); cv.rotate(cam.rotation); cv.scale(cam.scale, cam.scale); cv.translate(-w / 2, -h / 2) }
            cv.translate(w / 2 + clip.x, h / 2 + clip.y); cv.rotate(clip.rotation); cv.scale(clip.scale, clip.scale); cv.translate(-w / 2, -h / 2)
            if (pic != null) cv.drawBitmap(pic, null, RectF(0f, 0f, w, h), paint) else drawFrame(cv, f, clip.crop, clip.fit, RectF(0f, 0f, w, h), paint)
            cv.restore()
        }
        val fx = clip.effects.active()
        if (matte != null) c.saveLayer(null, null)
        if (fx.isEmpty()) place(c) else withFx(c, RectF(0f, 0f, w, h), fx, timeMs, 0f, null, null, draw = place)
        if (matte != null) applyMatte(c, matte, clip.mask!!, RectF(0f, 0f, w, h), timeMs)
        // shortcut: the flash whitens the whole frame here but only the clip's picture in the export; same unless the clip leaves bars
        if (cam != null && cam.flash > 0f) c.drawColor(android.graphics.Color.argb((cam.flash * 255).roundToInt(), 255, 255, 255))
        c.restoreToCount(save)
        pic?.recycle()
    }

    /**
     * [draw] (content in [box], unturned) through the effect stack [fx], then onto [c] turned by [rotation] around the
     * box centre. Effects work inside the box, widened by what a blur or glow spreads, so edges soften and halos show.
     */
    private fun withFx(c: Canvas, box: RectF, fx: List<Fx>, timeMs: Long, rotation: Float, key: Key?, mask: Mask?, look: Appearance? = null, draw: (Canvas) -> Unit) {
        @Suppress("DEPRECATION") val m = c.matrix
        val bmp = Bitmap.createBitmap(c.width, c.height, Bitmap.Config.ARGB_8888)
        draw(Canvas(bmp).apply { setMatrix(m) })
        val r = RectF(box).also { m.mapRect(it) }
        val frame = intArrayOf(r.left.roundToInt(), r.top.roundToInt(), r.right.roundToInt(), r.bottom.roundToInt())
        val short = minOf(r.width(), r.height()).roundToInt()
        val pad = fx.active().filter { it.type == "blur" || it.type == "glow" }.sumOf { fxRadius(it.type, it.amount, short).toDouble() * 2 }.toFloat()
        val k = m.mapRadius(1f)
        r.inset(-pad - (look?.reach ?: 0f) * k, -pad - (look?.reach ?: 0f) * k)
        val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
        val area = intArrayOf(r.left.roundToInt(), r.top.roundToInt(), r.right.roundToInt(), r.bottom.roundToInt())
        // the key before the effects (a blur should not smear the green back in), the mask after (it cuts a halo too)
        if (key != null) applyKeyAndMask(px, bmp.width, bmp.height, key, null, frame)
        fx.forEach { applyFx(px, bmp.width, bmp.height, it, area, timeMs) }
        if (mask != null && mask.source == null) applyKeyAndMask(px, bmp.width, bmp.height, null, mask, frame, intArrayOf(0, 0, bmp.width, bmp.height))
        // outline, glow and shadow go around what is left, last
        if (look != null) applyAppearance(px, bmp.width, bmp.height, look, k, intArrayOf(r.left.roundToInt(), r.top.roundToInt(), r.right.roundToInt(), r.bottom.roundToInt()))
        bmp.setPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        c.save()
        c.setMatrix(null)
        c.rotate(rotation, r.centerX(), r.centerY())
        c.drawBitmap(bmp, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        c.restore()
        bmp.recycle()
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
            // a clipped layer with its own blend (a multiply shadow) mixes with the base, then the whole group is cut to the base's paint
            val blended = clipped.any { it.visible && it.blend != "normal" }
            clipped.filter { it.visible }.forEach { cl ->
                val save = c.saveLayer(null, if (blended) layerPaint(cl) else clipPaint(cl))
                drawLayerContent(c, cl, p)
                c.restoreToCount(save)
            }
            if (blended) {
                val cut = c.saveLayer(null, Paint().apply { alpha = (base.opacity * 255).roundToInt(); xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
                drawLayerContent(c, base, p)
                c.restoreToCount(cut)
            }
            group?.let { c.restoreToCount(it) }
        }
    }

    private fun drawLayer(c: Canvas, l: DrawingLayer, p: DrawingProject) {
        // an offscreen layer so the eraser only removes pixels of this layer
        val save = c.saveLayerAlpha(null, (l.opacity * 255).roundToInt())
        drawLayerContent(c, l, p)
        c.restoreToCount(save)
    }

    /** The layer at full opacity onto [c], which must be (or sit on) a layer of its own; [p] is the document it belongs to. */
    internal fun drawLayerContent(c: Canvas, l: DrawingLayer, p: DrawingProject) {
        // art clipped to its panel; borders and balloons go over it, uncut, as balloons often break out of a panel
        val cut = l.inPanel?.let { id -> p.layers.firstNotNullOfOrNull { o -> o.panels.firstOrNull { it.id == id } } }
        if (cut != null) { c.save(); c.clipPath(polygon(cut.points)) }
        drawUnmasked(c, l, p)
        if (cut != null) c.restore()
        l.panels.filter { it.border > 0f }.forEach { pn ->
            c.drawPath(polygon(pn.points), Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = pn.border; color = colorToArgb(pn.color); strokeJoin = Paint.Join.MITER })
        }
        l.balloons.forEach { drawBalloon(c, it) }
        val m = l.mask?.takeIf { it.enabled } ?: return
        // the mask's paint hides the layer (shows it, inverted): drawn apart, then cut out of what is already on [c]
        val (w, h) = p.width to p.height
        val s = minOf(1f, FILL_MAX / maxOf(w, h).toFloat())
        val bmp = Bitmap.createBitmap(maxOf(1, (w * s).roundToInt()), maxOf(1, (h * s).roundToInt()), Bitmap.Config.ARGB_8888)
        Canvas(bmp).apply { scale(s, s) }.let { mc -> m.strokes.forEach { drawStroke(mc, it, w, h) } }
        c.drawBitmap(bmp, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(if (m.invert) PorterDuff.Mode.DST_IN else PorterDuff.Mode.DST_OUT)
        })
        bmp.recycle()
    }

    private fun drawUnmasked(c: Canvas, l: DrawingLayer, p: DrawingProject) {
        val (w, h) = p.width to p.height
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
        val fx = l.effects.active()
        val style = l.appearance?.takeIf { it.pixels }
        if (l.strokes.none { it.brush == "fill" || it.brush in PIXEL_BRUSHES } && l.blur <= 0f && look == null && l.tone == null && fx.isEmpty() && style == null) { content(c); l.strokes.forEach { drawStroke(c, it, w, h) }; return }
        // fills read the pixels painted so far and filters work on pixels, so such a layer is painted on a bitmap of its own
        val s = minOf(1f, FILL_MAX / maxOf(w, h).toFloat())
        val bmp = Bitmap.createBitmap(maxOf(1, (w * s).roundToInt()), maxOf(1, (h * s).roundToInt()), Bitmap.Config.ARGB_8888)
        val bc = Canvas(bmp).apply { scale(s, s) }
        content(bc)
        l.strokes.forEach { st ->
            if (st.brush != "fill" && st.brush !in PIXEL_BRUSHES) return@forEach drawStroke(bc, st, w, h)
            val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
            val argb = colorToArgb(st.color).let { (((it ushr 24) * st.opacity).roundToInt() shl 24) or (it and 0xFFFFFF) }
            val before = if (st.spec?.texture != null || st.within != null) px.copyOf() else null
            val locked = if (st.alphaLock) px.copyOf() else null
            if (st.brush == "fill") {
                val o = st.fill ?: FillOpts()
                val ref = o.ref?.let { reference(p, l, st, it, bmp.width, bmp.height, s) }
                floodFill(px, bmp.width, bmp.height, (st.points[0] * s).toInt(), (st.points[1] * s).toInt(), argb, o.tolerance, ref ?: px, (o.gap * s).roundToInt(), (o.expand * s).roundToInt())
                st.spec?.texture?.let { t -> material(t, false)?.let { m -> patterned(px, before!!, bmp.width, m, tile(t, m) * st.spec!!.textureScale * s) } }
            } else smudgeStroke(px, bmp.width, bmp.height, st, s)
            // inside a selection: only as much of the fill as the mask lets through
            st.within?.let { id -> val m = image(id); if (m == null) before!!.copyInto(px) else selected(px, before!!, bmp.width, bmp.height, m) }
            if (st.alphaLock) locked?.let { old -> for (k in px.indices) px[k] = ((old[k] ushr 24) shl 24) or (px[k] and 0xFFFFFF) }
            bmp.setPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        }
        if (l.blur > 0f || l.tone != null || fx.isNotEmpty() || style != null) {
            val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
            if (l.blur > 0f) blur(px, bmp.width, bmp.height, (l.blur * s).roundToInt())
            l.tone?.apply(px)
            fx.forEach { applyFx(px, bmp.width, bmp.height, it) }
            // outline, glow and shadow go round the finished paint, last
            style?.let { applyAppearance(px, bmp.width, bmp.height, it, s) }
            bmp.setPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        }
        c.drawBitmap(bmp, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = look })
        bmp.recycle()
    }

    /** Runs smudge / mixer stroke [st] on pixels of the layer drawn at [s] times the document size. */
    internal fun smudgeStroke(px: IntArray, w: Int, h: Int, st: Stroke, s: Float) {
        val pts = st.points.mapIndexed { i, v -> if (i % 3 == 2) v else v * s }
        if (st.brush in LIQUIFY) liquify(px, w, h, pts, st.size / 2 * s, st.opacity, st.brush)
        else smudge(px, w, h, pts, st.size / 2 * s, st.opacity, if (st.brush == "mixer") colorToArgb(st.color) else null)
    }

    /** A smudge / mixer stroke added on top of a layer already drawn on [bmp] (alpha lock kept), without redrawing the rest. */
    internal fun smudgeOn(bmp: Bitmap, st: Stroke, docW: Int) {
        val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
        val locked = if (st.alphaLock) px.copyOf() else null
        smudgeStroke(px, bmp.width, bmp.height, st, bmp.width / docW.toFloat())
        locked?.let { old -> for (k in px.indices) px[k] = ((old[k] ushr 24) shl 24) or (px[k] and 0xFFFFFF) }
        bmp.setPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
    }

    /**
     * The pixels a reference fill [st] on [l] reads its lines from: layer [ref], or every visible layer ("all") with [l] as it
     * was before [st]. Other reference fills show in it only if they were made before [st] (time, then id), so references
     * never read each other in a circle; each one is worked out once per top-level reference ([refMemo]).
     */
    private fun reference(drawn: DrawingProject, l: DrawingLayer, st: Stroke, ref: String, w: Int, h: Int, s: Float): IntArray {
        val top = refMemo.get() == null
        if (top) { refMemo.set(HashMap()); refRoot.set(drawn) }
        // a reference fill inside a reference is drawn from a cut-down project: its own reference is looked up in the whole one
        val p = refRoot.get()!!
        try {
            val memo = refMemo.get()!!
            memo["${st.id}|$w"]?.let { return it }
            fun earlier(k: Stroke) = k.fill?.ref == null || compareValuesBy(k, st, { it.at }, { it.id }) < 0
            fun seen(x: DrawingLayer) = x.copy(strokes = x.strokes.filter(::earlier))
            val layers = if (ref == "all") p.layers.map { if (it.id == l.id) seen(it.copy(strokes = it.strokes.takeWhile { k -> k !== st })) else seen(it) }
                else listOfNotNull(p.layers.firstOrNull { it.id == ref }?.let { seen(it).copy(visible = true, clip = false) })
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            drawLayers(Canvas(bmp).apply { scale(s, s) }, p.copy(layers = layers))
            return IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h); bmp.recycle(); memo["${st.id}|$w"] = it }
        } finally { if (top) { refMemo.set(null); refRoot.set(null) } }
    }

    private val refMemo = ThreadLocal<HashMap<String, IntArray>?>()
    private val refRoot = ThreadLocal<DrawingProject?>()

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

    // ------------------------------------------------ custom brushes

    private val masks = HashMap<String, Bitmap?>()

    /**
     * A material as a white mask whose alpha is the paint: built in, or an image asset. As a [stamp] an image with
     * transparency keeps its alpha and an opaque one inks its dark parts; as a texture or pattern light parts take paint.
     */
    internal fun material(id: String, stamp: Boolean): Bitmap? = synchronized(masks) {
        masks.getOrPut("$id|$stamp") {
            textureFile(id) ?: builtinMask(id) ?: image(id)?.let { src ->
                val w = minOf(src.width, 512); val h = maxOf(1, src.height * w / src.width)
                val b = Bitmap.createScaledBitmap(src, w, h, true)
                val px = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
                val clear = stamp && px.any { (it ushr 24) < 250 }
                for (i in px.indices) {
                    val c = px[i]
                    val lum = (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000
                    val a = when { clear -> c ushr 24; stamp -> 255 - lum; else -> lum * (c ushr 24) / 255 }
                    px[i] = (a shl 24) or 0xFFFFFF
                }
                Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
            }
        }
    }

    /**
     * A built-in texture photographed from a real surface (app assets textures/<name>.jpg, a seamless grey tile): light
     * parts take paint. Null when the app has no such file; then the code-drawn one stands in.
     */
    private fun textureFile(id: String): Bitmap? {
        if (!id.startsWith("builtin:")) return null
        val src = bundled?.let { am -> runCatching { am.open("textures/${id.removePrefix("builtin:")}.jpg").use { BitmapFactory.decodeStream(it) } }.getOrNull() } ?: return null
        val px = IntArray(src.width * src.height).also { src.getPixels(it, 0, src.width, 0, 0, src.width, src.height) }
        for (i in px.indices) px[i] = ((px[i] shr 8 and 255) shl 24) or 0xFFFFFF
        return Bitmap.createBitmap(px, src.width, src.height, Bitmap.Config.ARGB_8888)
    }

    /** A stroke as stamps of its tip along the points: spacing, taper, pressure, jitter and texture from [b]. */
    private fun drawStamped(c: Canvas, s: Stroke, b: BrushSpec) {
        val tip = when (b.tip) { "round", "soft", "square" -> builtinMask("tip:${b.tip}"); else -> material(b.tip, true) } ?: builtinMask("tip:round")!!
        val pts = s.points
        val n = pts.size / 3
        val seg = FloatArray(n).also { for (i in 1 until n) it[i] = it[i - 1] + hypot(pts[i * 3] - pts[i * 3 - 3], pts[i * 3 + 1] - pts[i * 3 - 2]) }
        val length = seg[n - 1]
        val reach = s.size * (1 + b.scatter + b.sizeJitter)
        var (l, t, r, bt) = listOf(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        for (i in 0 until n) { l = minOf(l, pts[i * 3]); t = minOf(t, pts[i * 3 + 1]); r = maxOf(r, pts[i * 3]); bt = maxOf(bt, pts[i * 3 + 1]) }
        val bounds = RectF(l - reach, t - reach, r + reach, bt + reach)
        val argb = colorToArgb(s.color)
        val save = c.saveLayer(bounds, Paint().apply {
            alpha = ((if (s.erase) 255 else argb ushr 24) * s.opacity).roundToInt().coerceIn(0, 255)
            if (s.erase) xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        })
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = android.graphics.PorterDuffColorFilter(argb or (0xFF shl 24), PorterDuff.Mode.SRC_IN)
        }
        val rnd = kotlin.random.Random(s.id.hashCode())
        val dst = RectF()
        // never more than 20 000 stamps a stroke: very long, tightly spaced strokes space out a little
        val minStep = maxOf(0.5f, length / 20_000f)
        var d = 0f
        var i = 1
        while (true) {
            while (i < n - 1 && seg[i] < d) i++
            val k = if (n == 1) 0 else i
            val span = if (n == 1) 0f else seg[k] - seg[k - 1]
            val f = if (span > 0f) ((d - seg[k - 1]) / span).coerceIn(0f, 1f) else 1f
            val (x0, y0, p0) = if (n == 1) Triple(pts[0], pts[1], pts[2]) else Triple(pts[k * 3 - 3], pts[k * 3 - 2], pts[k * 3 - 1])
            val x = x0 + (pts[k * 3] - x0) * f
            val y = y0 + (pts[k * 3 + 1] - y0) * f
            val pressure = p0 + (pts[k * 3 + 2] - p0) * f
            val at = if (length > 0f) d / length else 0.5f
            var taper = 1f
            if (b.taperStart > 0f) taper = minOf(taper, at / b.taperStart)
            if (b.taperEnd > 0f) taper = minOf(taper, (1 - at) / b.taperEnd)
            val size = s.size * (1 - b.pressureSize * (1 - pressure)) * taper.coerceIn(0.05f, 1f) * (1 - b.sizeJitter * rnd.nextFloat())
            val scatterAngle = rnd.nextFloat() * 2 * Math.PI.toFloat()
            val spread = b.scatter * s.size * rnd.nextFloat()
            val dir = if (b.followStroke && n > 1) Math.toDegrees(kotlin.math.atan2((pts[k * 3 + 1] - y0).toDouble(), (pts[k * 3] - x0).toDouble())).toFloat() else 0f
            paint.alpha = (255 * b.flow * (1 - b.pressureOpacity * (1 - pressure)) * (if (b.taperOpacity) taper.coerceIn(0f, 1f) else 1f)).roundToInt().coerceIn(0, 255)
            // drawn only when asked, so brushes without it keep their exact random sequence (and look)
            if (b.hueJitter > 0f || b.satJitter > 0f || b.valueJitter > 0f) paint.colorFilter = android.graphics.PorterDuffColorFilter(jittered(argb, b, rnd), PorterDuff.Mode.SRC_IN)
            val half = maxOf(0.25f, size / 2)
            c.save()
            c.translate(x + cos(scatterAngle) * spread, y + sin(scatterAngle) * spread)
            c.rotate(b.angle + dir + (rnd.nextFloat() - 0.5f) * 2 * b.angleJitter)
            c.scale(1f, b.roundness)
            dst.set(-half, -half, half, half)
            c.drawBitmap(tip, null, dst, paint)
            c.restore()
            if (n == 1 || d >= length) break
            d = minOf(length, d + maxOf(minStep, b.spacing * maxOf(size, s.size * 0.05f)))
        }
        b.texture?.let { id -> material(id, false)?.let { id to it } }?.let { (id, tex) ->
            val sh = android.graphics.BitmapShader(tex, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            sh.setLocalMatrix(android.graphics.Matrix().apply { setScale(tile(id, tex) * b.textureScale / tex.width, tile(id, tex) * b.textureScale / tex.width) })
            c.drawRect(bounds, Paint().apply { shader = sh; xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        }
        c.restoreToCount(save)
    }

    /** One stroke onto [c]; fills need the layer's pixels and are painted by [drawLayerContent]. */
    internal fun drawStroke(c: Canvas, s: Stroke, docW: Int = 0, docH: Int = 0) {
        if (s.within != null) return drawWithin(c, s, docW, docH)
        if (!s.alphaLock || s.erase || s.brush == "fill") return paintStroke(c, s)
        // alpha lock: the paint only lands on what the layer (the canvas layer under it) already has
        val save = c.saveLayer(null, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) })
        paintStroke(c, s)
        c.restoreToCount(save)
    }

    /**
     * A stroke inside its selection: painted on a layer of its own, kept only where the selection mask is (soft edges too),
     * then laid on — or, for an eraser, taken off. A missing mask paints nothing rather than everywhere.
     */
    private fun drawWithin(c: Canvas, s: Stroke, w: Int, h: Int) {
        val mask = image(s.within!!) ?: return
        val save = c.saveLayer(null, Paint().apply {
            if (s.erase) xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) else if (s.alphaLock) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        })
        paintStroke(c, if (s.erase) s.copy(erase = false, color = "#FF000000", brush = if (s.brush in AREA_BRUSHES) s.brush else "round", spec = null) else s)
        c.drawBitmap(mask, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        c.restoreToCount(save)
    }

    private fun paintStroke(c: Canvas, s: Stroke) {
        val pts = s.points
        val n = pts.size / 3
        if (n == 0 || s.brush == "fill" || s.brush in PIXEL_BRUSHES) return
        if (s.brush == "selection") return c.drawPaint(strokePaint(s.color, s.opacity, false).apply { style = Paint.Style.FILL })
        if (s.spec != null && s.brush !in AREA_BRUSHES) return drawStamped(c, s, s.spec!!)
        if (s.brush == "lasso") {
            val path = Path().apply { moveTo(pts[0], pts[1]); for (i in 1 until n) lineTo(pts[i * 3], pts[i * 3 + 1]); close() }
            val paint = strokePaint(s.color, s.opacity, false).apply { style = Paint.Style.FILL }
            s.spec?.texture?.let { id -> material(id, false)?.let { id to it } }?.let { (id, tex) ->
                // a patterned lasso: the pattern, tinted, inside the shape
                paint.shader = android.graphics.BitmapShader(tex, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                    .apply { setLocalMatrix(android.graphics.Matrix().apply { setScale(tile(id, tex) * s.spec!!.textureScale / tex.width, tile(id, tex) * s.spec!!.textureScale / tex.width) }) }
                paint.colorFilter = android.graphics.PorterDuffColorFilter(paint.color or (0xFF shl 24), PorterDuff.Mode.SRC_IN)
            }
            c.drawPath(path, paint)
            return
        }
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
        // a dashed or dotted line is one path (so the dashes run along it), at the stroke's average pressure
        val dashed = s.dash != "solid"
        if (dashed) paint.pathEffect = DashPathEffect(if (s.dash == "dotted") floatArrayOf(0.01f, s.size * 2) else floatArrayOf(s.size * 3, s.size * 2), 0f)
        val uniform = dashed || (0 until n).all { pts[it * 3 + 2] == pts[2] }
        if (n == 1) { paint.strokeWidth = s.size * pts[2]; c.drawPoint(pts[0], pts[1], paint); return }
        if (uniform) {
            paint.strokeWidth = s.size * if (dashed) (0 until n).sumOf { pts[it * 3 + 2].toDouble() }.toFloat() / n else pts[2]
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

    /** [f] cropped by [crop] into [box]: whole inside it (fit) or covering it, cut at its edges (fill). */
    private fun drawFrame(c: Canvas, f: Bitmap, crop: List<Float>?, fit: String, box: RectF, paint: Paint = Paint(Paint.FILTER_BITMAP_FLAG)) {
        val src = crop?.let { (l, t, r, b) -> Rect((f.width * l).roundToInt(), (f.height * t).roundToInt(), (f.width * (1 - r)).roundToInt(), (f.height * (1 - b)).roundToInt()) } ?: Rect(0, 0, f.width, f.height)
        val k = if (fit == "fill") maxOf(box.width() / src.width(), box.height() / src.height()) else minOf(box.width() / src.width(), box.height() / src.height())
        val (w, h) = src.width() * k to src.height() * k
        c.save()
        c.clipRect(box)
        c.drawBitmap(f, src, RectF(box.centerX() - w / 2, box.centerY() - h / 2, box.centerX() + w / 2, box.centerY() + h / 2), paint)
        c.restore()
    }

    /** [l] onto [c]; [matte] is the layer its luma / alpha mask reads (null for none, or when it has a shape mask). */
    private fun drawLayer(c: Canvas, l: DesignLayer, sourceMs: Long = 0, timeMs: Long = 0, matte: DesignLayer? = null) {
        val save = when {
            l.blend != "normal" -> c.saveLayer(null, Paint().apply { alpha = (l.opacity * 255).roundToInt(); blend(l.blend) })
            l.opacity < 1f -> c.saveLayerAlpha(null, (l.opacity * 255).roundToInt())
            else -> c.save()
        }
        if (matte != null) c.saveLayer(null, null)
        val box = RectF(l.x, l.y, l.x + l.width, l.y + l.height)
        val fx = l.effects.active()
        val look = l.appearance
        // an image layer's key is applied to the picture itself, before its colour adjustment
        val key = l.key.takeIf { l !is ImageLayer }
        if (fx.isEmpty() && key == null && (l.mask == null || l.mask!!.source != null) && look?.pixels != true) { c.save(); c.rotate(l.rotation, box.centerX(), box.centerY()); dressed(c, l, box, sourceMs); c.restore() }
        else withFx(c, box, fx, timeMs, l.rotation, key, l.mask, look?.takeIf { it.pixels }) { dressed(it, l, box, sourceMs) }
        if (matte != null) applyMatte(c, matte, l.mask!!, box, timeMs)
        c.restoreToCount(save)
    }

    /** Keeps what is drawn on [c]'s current layer only where [matte] is bright or opaque, as [m] says (feathered by blurring). */
    private fun applyMatte(c: Canvas, matte: DesignLayer, m: Mask, box: RectF, timeMs: Long) {
        @Suppress("DEPRECATION") val mx = c.matrix
        val bmp = Bitmap.createBitmap(c.width, c.height, Bitmap.Config.ARGB_8888)
        drawLayer(Canvas(bmp).apply { setMatrix(mx) }, matte, timeMs = timeMs)
        val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
        for (i in px.indices) px[i] = matteAlpha(m, px[i]) shl 24
        val short = RectF(box).also { mx.mapRect(it) }.let { minOf(it.width(), it.height()) }
        if (m.feather > 0f) blur(px, bmp.width, bmp.height, (m.feather * short / 2).roundToInt())
        bmp.setPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        c.save(); c.setMatrix(null)
        c.drawBitmap(bmp, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        c.restore()
        bmp.recycle()
    }

    /** [l]'s content with its rounded corners and border frame. */
    private fun dressed(c: Canvas, l: DesignLayer, box: RectF, sourceMs: Long) {
        val a = l.appearance
        if (a == null || (a.cornerRadius <= 0f && a.borderWidth <= 0f)) return drawContent(c, l, box, sourceMs)
        val save = c.save()
        if (a.cornerRadius > 0f) c.clipPath(Path().apply { addRoundRect(box, a.cornerRadius, a.cornerRadius, Path.Direction.CW) })
        drawContent(c, l, box, sourceMs)
        c.restoreToCount(save)
        if (a.borderWidth > 0f) {
            // the border lies inside the box, so it does not grow the layer
            val r = RectF(box).apply { inset(a.borderWidth / 2, a.borderWidth / 2) }
            val rad = maxOf(0f, a.cornerRadius - a.borderWidth / 2)
            c.drawRoundRect(r, rad, rad, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = a.borderWidth; color = colorToArgb(a.borderColor) })
        }
    }

    /** The overlays of [p] at [ms] (no video layers: the compositor draws those) on transparency, as the export lays them on. */
    fun overlayBitmap(p: VideoProject, ms: Long): Bitmap {
        val bmp = Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        drawDesign(c, overlaysAt(p, ms).filter { it !is VideoLayer }, p.layers, ms, hidden = clipMattes(p))
        drawCaption(c, p, ms)
        return bmp
    }

    /**
     * Track matte [m] of a clip or video layer at [ms], as an alpha mask of the frame (longest side at most [maxSize]);
     * transparent when its matte layer is not on screen. [featherBase] is the short side (px) the feather is a share of.
     */
    fun matteMask(p: VideoProject, m: Mask, ms: Long, maxSize: Int, featherBase: Float): Bitmap {
        val s = minOf(1f, maxSize.toFloat() / maxOf(p.width, p.height))
        val bmp = Bitmap.createBitmap(maxOf(1, (p.width * s).roundToInt()), maxOf(1, (p.height * s).roundToInt()), Bitmap.Config.ARGB_8888)
        val matte = overlaysAt(p, ms).firstOrNull { it.id == m.source } ?: return bmp
        drawLayer(Canvas(bmp).apply { scale(s, s) }, matte, timeMs = ms)
        val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
        for (i in px.indices) px[i] = (matteAlpha(m, px[i]) shl 24) or 0xFFFFFF
        if (m.feather > 0f) blur(px, bmp.width, bmp.height, (m.feather * featherBase * s / 2).roundToInt())
        bmp.setPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        return bmp
    }

    /** Design layers bottom to top; a layer used as another's track matte (or a clip's, in [hidden]) is not drawn itself. */
    private fun drawDesign(c: Canvas, layers: List<DesignLayer>, known: List<DesignLayer>, timeMs: Long, sourceMs: (DesignLayer) -> Long = { 0 }, hidden: Set<String> = emptySet()) {
        val mattes = known.mapNotNull { it.mask?.source }.toSet() + hidden
        layers.filter { it.visible && it.id !in mattes }.forEach { l ->
            val src = l.mask?.source?.takeIf { s -> known.any { it.id == s } }
            val matte = src?.let { s -> layers.firstOrNull { it.id == s } ?: return@forEach } // the matte is not on screen now: nothing shows
            drawLayer(c, l, sourceMs(l), timeMs, matte)
        }
    }

    /** What a design layer shows in [box], unturned and at full opacity. */
    private fun drawContent(c: Canvas, l: DesignLayer, box: RectF, sourceMs: Long) {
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
                val outline = l.outline()
                when {
                    outline.isNotEmpty() -> shapePath(outline, box.left, box.top).let { path -> c.drawPath(path, fill); if (l.strokeWidth > 0) c.drawPath(path, stroke.apply { strokeJoin = Paint.Join.ROUND }) }
                    l.shape == "ellipse" -> { c.drawOval(box, fill); if (l.strokeWidth > 0) c.drawOval(box, stroke) }
                    else -> { c.drawRoundRect(box, l.cornerRadius, l.cornerRadius, fill); if (l.strokeWidth > 0) c.drawRoundRect(box, l.cornerRadius, l.cornerRadius, stroke) }
                }
            }
            is TextLayer -> {
                c.translate(l.x, l.y)
                if (l.arc != 0f) { drawArcText(c, l); return }
                val layout = textLayout(l)
                l.background?.let { bg ->
                    val pad = l.fontSize * 0.25f
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorToArgb(bg) }
                    for (i in 0 until layout.lineCount) if (layout.getLineEnd(i) > layout.getLineStart(i) && layout.getLineMax(i) > 0f) {
                        c.drawRoundRect(layout.getLineLeft(i) - pad, layout.getLineTop(i) - pad / 3, layout.getLineRight(i) + pad, layout.getLineBottom(i) + pad / 3, l.backgroundRadius, l.backgroundRadius, p)
                    }
                }
                if (l.outlineWidth > 0) {
                    // the outline is a wide stroke under the letters, so it reads as outside them
                    val paint = layout.paint
                    val fill = paint.color
                    paint.style = Paint.Style.STROKE; paint.strokeJoin = Paint.Join.ROUND; paint.strokeWidth = l.outlineWidth * 2; paint.color = colorToArgb(l.outlineColor)
                    layout.draw(c)
                    paint.style = Paint.Style.FILL; paint.color = fill; paint.clearShadowLayer()
                }
                layout.draw(c)
            }
            is VideoLayer -> frame(l.assetId, l.trimStartMs + sourceMs)?.let { drawFrame(c, it, l.crop, l.fit, box) } ?: c.drawRect(box, Paint().apply { color = 0x33888888 })
            is ImageLayer -> image(l.assetId)?.let { keyed(l.assetId, it, l.key) }?.let { bmp ->
                val src = l.crop?.let { (cl, ct, cr, cb) -> Rect((bmp.width * cl).roundToInt(), (bmp.height * ct).roundToInt(), (bmp.width * (1 - cr)).roundToInt(), (bmp.height * (1 - cb)).roundToInt()) }
                c.drawBitmap(bmp, src, box, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { colorFilter = filter(colorMatrix(l.adjust)) })
            }
                ?: c.drawRect(box, Paint().apply { color = 0x33888888 })
        }
    }

    private val keyedImages = object : LruCache<String, Bitmap>(32 * 1024 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }

    /** [src] with background [k] taken out (cached), or [src] itself. */
    private fun keyed(id: String, src: Bitmap, k: Key?): Bitmap = if (k == null) src else "$id|$k".let { name ->
        keyedImages.get(name) ?: src.copy(Bitmap.Config.ARGB_8888, true).also { b ->
            val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
            applyKeyAndMask(px, b.width, b.height, k, null, intArrayOf(0, 0, b.width, b.height))
            b.setPixels(px, 0, b.width, 0, 0, b.width, b.height)
            keyedImages.put(name, b)
        }
    }

    fun polygon(pts: List<Float>) = Path().apply { pts.chunked(2).forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() }

    /** How far the text sits in from a balloon's edge, as a fraction of its size: curved shapes hold their text nearer the middle. */
    private fun inset(shape: String) = when (shape) { "oval", "whisper", "wavy" -> 0.15f; "thought" -> 0.18f; "shout" -> 0.21f; "none" -> 0f; else -> 0.06f }

    /** A balloon's words, wrapped to the inside of its shape and centred. */
    fun balloonText(b: Balloon): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = b.fontSize; color = colorToArgb(b.color)
            typeface = Typeface.create(typeface(null, b.font), (if (b.bold) Typeface.BOLD else 0) or (if (b.italic) Typeface.ITALIC else 0))
        }
        val w = max(1, (b.width * (1 - 2 * inset(b.shape)) - b.fontSize * 0.5f).roundToInt())
        return StaticLayout.Builder.obtain(b.text, 0, b.text.length, paint, w).setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build()
    }

    /** Where a balloon's shape sits (without its tail): [Balloon.height] 0 makes it just tall enough for the text. */
    fun balloonBounds(b: Balloon): RectF {
        val h = if (b.height > 0f) b.height else (balloonText(b).height + b.fontSize * 0.8f) / (1 - 2 * inset(b.shape))
        return RectF(b.x - b.width / 2, b.y - h / 2, b.x + b.width / 2, b.y + h / 2)
    }

    /** The outline of a balloon: its shape, joined with a pointed tail (thought bubbles get trailing circles instead, see [drawBalloon]). */
    private fun balloonPath(b: Balloon, r: RectF): Path {
        val (cx, cy, rx, ry) = listOf(r.centerX(), r.centerY(), r.width() / 2, r.height() / 2)
        val p = Path()
        when (b.shape) {
            "box", "narration" -> p.addRect(r, Path.Direction.CW)
            "round" -> p.addRoundRect(r, minOf(rx, ry) * 0.6f, minOf(rx, ry) * 0.6f, Path.Direction.CW)
            "shout" -> {
                // spikes all round, a little uneven so it reads as a yell; seeded by the words, so it never jitters and copies match
                val rnd = kotlin.random.Random(b.text.hashCode())
                val n = 24
                for (i in 0 until n) {
                    val a = 2 * Math.PI * i / n
                    val k = if (i % 2 == 0) 1.12f + rnd.nextFloat() * 0.12f else 0.86f
                    val (x, y) = cx + (rx * k * cos(a)).toFloat() to cy + (ry * k * sin(a)).toFloat()
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
            }
            "thought" -> {
                p.addOval(RectF(cx - rx * 0.9f, cy - ry * 0.85f, cx + rx * 0.9f, cy + ry * 0.85f), Path.Direction.CW)
                val n = 11
                for (i in 0 until n) {
                    val a = 2 * Math.PI * i / n
                    val bump = minOf(rx, ry) * 0.42f
                    val c = Path().apply { addCircle(cx + (rx * 0.82f * cos(a)).toFloat(), cy + (ry * 0.78f * sin(a)).toFloat(), bump, Path.Direction.CW) }
                    p.op(c, Path.Op.UNION)
                }
            }
            "wavy" -> {
                // an oval whose edge ripples: a trembling voice
                val n = 160
                for (i in 0..n) {
                    val a = 2 * Math.PI * i / n
                    val k = 1 + 0.035f * sin(a * 18).toFloat()
                    val (x, y) = cx + (rx * k * cos(a)).toFloat() to cy + (ry * k * sin(a)).toFloat()
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
            }
            else -> p.addOval(r, Path.Direction.CW)
        }
        val tx = b.tailX; val ty = b.tailY
        if (tx != null && ty != null && b.shape != "thought" && b.shape != "none") {
            // a wedge from inside the balloon to the speaker: the part inside merges away, so only the point shows
            val (dx, dy) = tx - cx to ty - cy
            val len = hypot(dx, dy).takeIf { it > 1f } ?: return p
            val half = minOf(rx, ry) * 0.32f
            val (nx, ny) = -dy / len * half to dx / len * half
            val (bx, by) = cx + dx * 0.25f to cy + dy * 0.25f
            p.op(Path().apply { moveTo(bx + nx, by + ny); lineTo(tx, ty); lineTo(bx - nx, by - ny); close() }, Path.Op.UNION)
        }
        return p
    }

    /** Draws a comic balloon: fill, outline (dashed for whispers), tail and the centred words. */
    fun drawBalloon(c: Canvas, turned: Balloon) {
        val r = balloonBounds(turned)
        // the canvas turns with the balloon, so its tail tip is turned back to keep pointing at the speaker
        val tx0 = turned.tailX; val ty0 = turned.tailY
        val b = if (turned.rotation == 0f || tx0 == null || ty0 == null) turned else {
            val a = Math.toRadians(-turned.rotation.toDouble())
            val (dx, dy) = tx0 - r.centerX() to ty0 - r.centerY()
            turned.copy(tailX = r.centerX() + (dx * cos(a) - dy * sin(a)).toFloat(), tailY = r.centerY() + (dx * sin(a) + dy * cos(a)).toFloat())
        }
        c.save()
        c.rotate(b.rotation, r.centerX(), r.centerY())
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorToArgb(b.fill) }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = b.strokeWidth; color = colorToArgb(b.stroke); strokeJoin = Paint.Join.ROUND
            if (b.shape == "whisper") pathEffect = DashPathEffect(floatArrayOf(b.strokeWidth * 3, b.strokeWidth * 2.5f), 0f)
        }
        if (b.shape != "none") {
            val path = balloonPath(b, r)
            c.drawPath(path, fill)
            if (b.strokeWidth > 0f) c.drawPath(path, line)
            val tx = b.tailX; val ty = b.tailY
            if (b.shape == "thought" && tx != null && ty != null) {
                // three shrinking bubbles from the cloud's edge to the thinker
                val (dx, dy) = tx - r.centerX() to ty - r.centerY()
                val start = 0.55f
                for (i in 0..2) {
                    val t = start + (1 - start) * (i + 1) / 3f
                    val rad = minOf(r.width(), r.height()) * (0.1f - i * 0.025f)
                    val (x, y) = r.centerX() + dx * t to r.centerY() + dy * t
                    c.drawCircle(x, y, rad, fill); if (b.strokeWidth > 0f) c.drawCircle(x, y, rad, line)
                }
            }
        }
        val t = balloonText(b)
        c.save()
        c.translate(r.centerX() - t.width / 2f, r.centerY() - t.height / 2f)
        if (b.shape == "none" && b.strokeWidth > 0f) {
            // bare text (sound effects) gets its outline around the letters
            t.paint.apply { style = Paint.Style.STROKE; strokeWidth = b.strokeWidth * 2; strokeJoin = Paint.Join.ROUND; color = colorToArgb(b.stroke) }
            t.draw(c)
            t.paint.apply { style = Paint.Style.FILL; color = colorToArgb(b.color) }
        }
        t.draw(c)
        c.restore()
        c.restore()
    }

    private fun gradientShader(w: Float, h: Float, angle: Float, from: Int, to: Int): LinearGradient {
        val a = Math.toRadians(angle.toDouble())
        val (dx, dy) = (cos(a) * w / 2).toFloat() to (sin(a) * h / 2).toFloat()
        return LinearGradient(w / 2 - dx, h / 2 - dy, w / 2 + dx, h / 2 + dy, from, to, Shader.TileMode.CLAMP)
    }

    /**
     * Text bent along an arc of [TextLayer.arc] degrees, centred in its box: positive bulges up (a rainbow), negative
     * sags. Shown as one line; outline and gradient apply.
     */
    private fun drawArcText(c: Canvas, l: TextLayer) {
        val paint = textLayout(l).paint.let { TextPaint(it) }
        val text = (if (l.caps) l.text.uppercase() else l.text).replace('\n', ' ')
        val w = paint.measureText(text).coerceAtLeast(1f)
        val sweep = l.arc.coerceIn(-359f, 359f)
        val r = w / Math.toRadians(kotlin.math.abs(sweep).toDouble()).toFloat()
        val up = sweep > 0
        // the middle of the text sits at the box's horizontal centre, its baseline a font size down from the top (up) or near the bottom (down)
        val (cx, cy) = l.width / 2 to if (up) l.fontSize + r else l.height - l.fontSize * 0.3f - r
        val path = Path().apply {
            val oval = RectF(cx - r, cy - r, cx + r, cy + r)
            if (up) addArc(oval, -90f - sweep / 2, sweep) else addArc(oval, 90f - sweep / 2, sweep)
        }
        if (l.outlineWidth > 0) {
            val o = TextPaint(paint).apply { shader = null; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeWidth = l.outlineWidth * 2; color = colorToArgb(l.outlineColor) }
            c.drawTextOnPath(text, path, 0f, 0f, o)
        }
        c.drawTextOnPath(text, path, 0f, 0f, paint)
    }

    fun textLayout(l: TextLayer): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = l.fontSize
            color = colorToArgb(l.color)
            val style = (if (l.bold) Typeface.BOLD else 0) or (if (l.italic) Typeface.ITALIC else 0)
            // a missing style is synthesised (fake bold, slanted italic) by the text stack
            typeface = Typeface.create(typeface(l.fontAsset, l.font), style)
            letterSpacing = l.letterSpacing
            isUnderlineText = l.underline
            if (l.shadow) setShadowLayer(l.fontSize * 0.08f, 0f, l.fontSize * 0.04f, 0x99000000.toInt())
        }
        l.gradient?.let { g -> paint.shader = gradientShader(l.width, l.height, l.gradientAngle, colorToArgb(l.color), colorToArgb(g)) }
        val align = when (l.align) { "center" -> Layout.Alignment.ALIGN_CENTER; "end" -> Layout.Alignment.ALIGN_OPPOSITE; else -> Layout.Alignment.ALIGN_NORMAL }
        val text = if (l.caps) l.text.uppercase() else l.text
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, max(1, l.width.roundToInt())).setAlignment(align).setLineSpacing(0f, l.lineSpacing).build()
    }

    private val fonts = HashMap<String, Typeface?>()

    /** The imported font [assetId] when it loads, else the built-in [font]. */
    fun typeface(assetId: String?, font: String): Typeface = assetId?.let { id ->
        synchronized(fonts) { fonts.getOrPut(id) { assets.get(id)?.let { runCatching { Typeface.createFromFile(assets.file(it)) }.getOrNull() } } }
    } ?: if (font in BUNDLED_FONTS) synchronized(fonts) {
        fonts.getOrPut("bundled:$font") { bundled?.let { runCatching { Typeface.createFromAsset(it, "fonts/$font.ttf") }.getOrNull() } } ?: Typeface.SANS_SERIF
    } else when (font) {
        "serif" -> Typeface.SERIF
        "mono" -> Typeface.MONOSPACE
        "sans" -> Typeface.SANS_SERIF
        else -> Typeface.create(BUILTIN_FAMILIES[font] ?: "sans-serif", Typeface.NORMAL)
    }
}

/**
 * Renders a drawing while it is being painted. What lies under the active layer's clip group, the group's layers around
 * the active one and the runs of layers above are kept as rasters, so a new stroke costs one stroke, not the whole
 * painting, and clipping masks and blend modes still look right. Anything other than strokes appended to the active
 * layer rebuilds what changed.
 */
class DrawingCache(private val r: Renderer, private val maxSize: Int) {
    /**
     * One finished render: the rasters it was composed from, never changed afterwards, so the screen can draw it
     * (and a stroke in progress on top) while the next render is made on another thread.
     */
    inner class Frame internal constructor(
        val doc: DrawingProject,
        private val below: Bitmap, private val before: Bitmap?, private val active: Bitmap,
        private val after: List<Pair<DrawingLayer, Bitmap>>, private val above: List<Pair<String, Bitmap>>,
        private val base: DrawingLayer, private val baseMask: Bitmap?, private val activeLayer: DrawingLayer, private val blended: Boolean,
        w: Int, h: Int,
    ) {
        /** The whole picture, at the cache's size. */
        val bitmap: Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { compose(Canvas(it), RectF(0f, 0f, w.toFloat(), h.toFloat()), emptyList()) }

        /** The colour at document point [x], [y]. */
        fun pixelAt(x: Float, y: Float) = bitmap.getPixel((x / doc.width * bitmap.width).toInt().coerceIn(0, bitmap.width - 1), (y / doc.height * bitmap.height).toInt().coerceIn(0, bitmap.height - 1))

        /** Draws this frame in document units onto [c] with [strokes] painted into the active layer, as they will look once committed. */
        fun drawLive(c: Canvas, width: Int, height: Int, strokes: List<Stroke>) = compose(c, RectF(0f, 0f, width.toFloat(), height.toFloat()), strokes)

        private fun compose(c: Canvas, dst: RectF, live: List<Stroke>) {
            val l = activeLayer
            val b = base
            val docW = doc.width; val docH = doc.height
            val f = Paint(Paint.FILTER_BITMAP_FLAG)
            c.drawBitmap(below, null, dst, f)
            if (b.visible) {
                val group = c.saveLayer(dst, Paint().apply { if (b.blend != "normal") blend(b.blend) })
                before?.let { c.drawBitmap(it, null, dst, f) }
                if (l.visible) {
                    val save = c.saveLayer(dst, if (l === b) layerPaint(l.copy(blend = "normal")) else if (blended) layerPaint(l) else clipPaint(l))
                    c.drawBitmap(active, null, dst, f)
                    live.forEach { r.drawStroke(c, it, docW, docH) }
                    c.restoreToCount(save)
                }
                after.forEach { (x, bmp) -> c.drawBitmap(bmp, null, dst, (if (blended) layerPaint(x) else clipPaint(x)).apply { isFilterBitmap = true }) }
                if (blended) {
                    // as in [Renderer.drawLayers]: blended clipped layers spill, so cut the group to the base
                    val cut = Paint(f).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
                    if (l === b) {
                        val m = c.saveLayer(dst, cut.apply { alpha = (l.opacity * 255).roundToInt() })
                        c.drawBitmap(active, null, dst, f)
                        live.forEach { r.drawStroke(c, it, docW, docH) }
                        c.restoreToCount(m)
                    } else baseMask?.let { c.drawBitmap(it, null, dst, cut) }
                }
                c.restoreToCount(group)
            }
            above.forEach { (blend, bmp) -> c.drawBitmap(bmp, null, dst, Paint(f).apply { if (blend != "normal") blend(blend) }) }
        }
    }

    /** The last frame made, for [drawLive]. */
    private var last: Frame? = null

    private var below: Bitmap? = null
    private var before: Bitmap? = null // the group's layers under the active one, when the active layer is clipped
    private var active: Bitmap? = null
    private var after: List<Pair<DrawingLayer, Bitmap>> = emptyList() // the group's clipped layers above the active one
    private var above: List<Pair<String, Bitmap>> = emptyList() // blend mode and raster of each run above the group
    private var base: DrawingLayer? = null
    private var baseMask: Bitmap? = null // the base alone, to cut a group whose clipped layers blend
    private var others: List<DrawingLayer> = emptyList()
    private var key: List<Any> = emptyList() // what, if it changes, makes every raster stale
    private var activeLayer: DrawingLayer? = null
    /** Strokes rasterized so far; tests use it to prove appends are incremental. */
    var strokesDrawn = 0; private set

    /** The picture of [doc] with [activeId] as the active layer. */
    fun render(doc: DrawingProject, activeId: String): Bitmap = frame(doc, activeId).bitmap

    /**
     * Renders [doc] with [activeId] as the active layer, reusing what has not changed since the last call.
     * Not thread-safe: call it from one thread at a time. The [Frame] it returns may be used on any thread.
     */
    fun frame(doc: DrawingProject, activeId: String): Frame {
        val p = doc.effective()
        val i = p.layers.indexOfFirst { it.id == activeId }.takeIf { it >= 0 } ?: p.layers.lastIndex
        val l = p.layers[i]
        // the pixel budget of a maxSize square: a tall webtoon strip keeps its width sharp instead of shrinking to fit
        // shortcut: the long side stops at 4096 so the GPU can still show it; tile the view if 8000 px strips look soft
        val s = minOf(1f, maxSize / kotlin.math.sqrt(p.width.toFloat() * p.height), 4096f / maxOf(p.width, p.height))
        val (w, h) = maxOf(1, (p.width * s).roundToInt()) to maxOf(1, (p.height * s).roundToInt())
        fun canvas(b: Bitmap) = Canvas(b).apply { scale(s, s) }
        fun blank() = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        fun raster(layers: List<DrawingLayer>) = blank().also { r.draw(canvas(it), p.copy(background = "#00000000", layers = layers)) }
        // the clip group of the active layer: its base [g0] and the clipped layers on it, up to [g1]
        var g0 = i; while (g0 > 0 && p.layers[g0].clip) g0--
        var g1 = i + 1; while (g1 < p.layers.size && p.layers[g1].clip) g1++

        val newKey = listOf(p.id, p.width, p.height, p.background, l.id, i, maxSize)
        val sameOthers = newKey == key && others.size == p.layers.size - 1 &&
            p.layers.filterIndexed { j, _ -> j != i }.withIndex().all { (j, o) -> o === others[j] || o == others[j] } && // folders hand out equal copies
            // another layer's reference fill reads this one: when this one changes, that fill's area can too
            !(activeLayer != null && activeLayer != l && p.layers.any { o -> o.id != l.id && o.strokes.any { it.fill?.ref == "all" || it.fill?.ref == l.id } })
        if (!sameOthers) {
            below = blank().also { b -> canvas(b).let { c -> r.draw(c, p.copy(layers = p.layers.take(g0))) } }
            // the group's own blend is applied when composing, so it is drawn normally here
            before = if (i > g0) raster(p.layers.subList(g0, i).mapIndexed { j, x -> if (j == 0) x.copy(blend = "normal") else x }) else null
            after = p.layers.subList(i + 1, g1).filter { it.visible }.map { x -> x to blank().also { r.drawLayerContent(canvas(it), x, p) } }
            above = runs(p.layers.drop(g1)).map { (blend, ls) -> blend to raster(ls) }
            base = p.layers[g0]
            baseMask = null
            others = p.layers.filterIndexed { j, _ -> j != i }
            key = newKey
            activeLayer = null
        }
        if (i == g0) base = l
        blended = p.layers.subList(g0 + 1, g1).any { it.visible && it.blend != "normal" }
        if (blended && i != g0 && baseMask == null) baseMask = raster(listOf(p.layers[g0].copy(blend = "normal")))

        val old = activeLayer
        val appended = old != null && old.image === l.image && l.strokes.size >= old.strokes.size && l.adjust == null && l.blur <= 0f && l.tone == null && l.effects.active().isEmpty() && l.appearance == null && l.mask?.enabled != true && old.mask == l.mask &&
            l.inPanel == null && l.panels.isEmpty() && old.panels.isEmpty() && // a panel cut, or borders above the paint, redraw the layer too
            l.balloons.isEmpty() && old.balloons.isEmpty() && // balloons sit above the paint: a new stroke under them redraws the layer
            old.strokes.indices.all { l.strokes[it] === old.strokes[it] } && l.strokes.drop(old.strokes.size).none { it.brush == "fill" || (it.brush in PIXEL_BRUSHES && it.within != null) }
        if (appended) {
            // the last frame may still be on screen: paint on a copy, never on what it shows
            active = active!!.copy(Bitmap.Config.ARGB_8888, true)
            val c = canvas(active!!)
            // a new smudge works on the layer as it is, so it too only costs itself
            l.strokes.drop(old!!.strokes.size).forEach { if (it.brush in PIXEL_BRUSHES) r.smudgeOn(active!!, it, p.width) else r.drawStroke(c, it, p.width, p.height); strokesDrawn++ }
        } else if (old !== l) {
            active = blank().also { r.drawLayerContent(canvas(it), l, p) }
            strokesDrawn += l.strokes.size
        }
        activeLayer = l
        return Frame(doc, below!!, before, active!!, after, above, base!!, baseMask, l, blended, w, h).also { last = it }
    }

    /** Draws the last frame (see [Frame.drawLive]). */
    fun drawLive(c: Canvas, width: Int, height: Int, strokes: List<Stroke>) { last?.drawLive(c, width, height, strokes) }

    private var blended = false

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

/** Tile size of built-in masks, in document px at texture scale 1. */
internal const val MASK_SIZE = 128f

/**
 * How big one repeat of a texture is at scale 1: [MASK_SIZE], except the shipped photographed ones,
 * which keep their own size so their grain stays fine. The user's own images stay at [MASK_SIZE] so old drawings look the same.
 */
internal fun tile(id: String, tex: Bitmap) = if (id.startsWith("builtin:") && tex.width > MASK_SIZE) tex.width.toFloat() else MASK_SIZE

/** Where a fill changed [px] from [before], only as much of the fill as the [pattern] mask (tile [tile] px) lets through. */
internal fun patterned(px: IntArray, before: IntArray, w: Int, pattern: Bitmap, tile: Float) {
    val pw = pattern.width; val ph = pattern.height
    val mask = IntArray(pw * ph).also { pattern.getPixels(it, 0, pw, 0, 0, pw, ph) }
    val k = pw / maxOf(1f, tile)
    for (i in px.indices) {
        if (px[i] == before[i]) continue
        val a = mask[((((i % w) * k).toInt() % pw) + (((i / w) * k).toInt() % ph) * pw)] ushr 24
        val o = before[i]; val f = px[i]
        px[i] = (0..3).fold(0) { acc, ch -> val sh = ch * 8; acc or ((((o shr sh) and 255) + (((f shr sh) and 255) - ((o shr sh) and 255)) * a / 255) shl sh) }
    }
}

/** The masks the renderer draws itself: brush tips ("tip:round", "tip:soft", "tip:square") and the built-in materials. */
internal fun builtinMask(id: String): Bitmap? {
    val n = MASK_SIZE.toInt()
    val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
    val h = n / 2f
    fun pixels(f: (Int, Int) -> Int) { val px = IntArray(n * n) { i -> (f(i % n, i / n).coerceIn(0, 255) shl 24) or 0xFFFFFF }; bmp.setPixels(px, 0, n, 0, 0, n, n) }
    fun star(points: Int, inner: Float) = Path().apply {
        for (i in 0 until points * 2) {
            val a = Math.PI * i / points - Math.PI / 2
            val r = if (i % 2 == 0) h * 0.98f else h * inner
            if (i == 0) moveTo(h + (r * cos(a)).toFloat(), h + (r * sin(a)).toFloat()) else lineTo(h + (r * cos(a)).toFloat(), h + (r * sin(a)).toFloat())
        }
        close()
    }
    when (id) {
        "tip:round" -> c.drawCircle(h, h, h - 1, p)
        "tip:soft" -> c.drawCircle(h, h, h, p.apply { shader = RadialGradient(h, h, h, intArrayOf(-0x1, 0x80FFFFFF.toInt(), 0x00FFFFFF), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP) })
        "tip:square" -> c.drawRect(1f, 1f, n - 1f, n - 1f, p)
        "builtin:star" -> c.drawPath(star(5, 0.42f), p)
        "builtin:sparkle" -> c.drawPath(star(4, 0.18f), p)
        "builtin:heart" -> c.drawPath(Path().apply {
            moveTo(h, n * 0.9f)
            cubicTo(n * -0.1f, n * 0.45f, n * 0.2f, n * 0.02f, h, n * 0.28f)
            cubicTo(n * 0.8f, n * 0.02f, n * 1.1f, n * 0.45f, h, n * 0.9f)
        }, p)
        "builtin:leaf" -> c.drawPath(Path().apply { moveTo(h, 2f); quadTo(n * 1.05f, h, h, n - 2f); quadTo(n * -0.05f, h, h, 2f) }, p)
        "builtin:grain" -> { val r = kotlin.random.Random(7); repeat(140) { val a = r.nextDouble() * 2 * Math.PI; val d = h * kotlin.math.sqrt(r.nextFloat()); p.alpha = 90 + r.nextInt(165); c.drawCircle(h + (d * cos(a)).toFloat(), h + (d * sin(a)).toFloat(), 2f + r.nextFloat() * 3, p) } }
        // bristles: a row of hairs across the tip; with followStroke + 90° they drag into streaks
        "builtin:bristle" -> { val r = kotlin.random.Random(3); repeat(22) { val x = 6f + it * (n - 12f) / 21f; p.alpha = 120 + r.nextInt(136); c.drawCircle(x + r.nextFloat() * 2, h + (r.nextFloat() - 0.5f) * n * 0.25f, 2.5f + r.nextFloat() * 3.5f, p) } }
        "builtin:splatter" -> { val r = kotlin.random.Random(4); repeat(28) { val a = r.nextDouble() * 2 * Math.PI; val d = h * 0.9f * r.nextFloat(); c.drawCircle(h + (d * cos(a)).toFloat(), h + (d * sin(a)).toFloat(), 1.5f + r.nextFloat() * r.nextFloat() * 14f, p) } }
        "builtin:cloud" -> { val r = kotlin.random.Random(5); p.shader = null; repeat(9) { val a = r.nextDouble() * 2 * Math.PI; val d = h * 0.4f * r.nextFloat(); val rr = h * (0.3f + r.nextFloat() * 0.25f)
            val cx = h + (d * cos(a)).toFloat(); val cy = h + (d * sin(a)).toFloat()
            c.drawCircle(cx, cy, rr, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(cx, cy, rr, intArrayOf(0x90FFFFFF.toInt(), 0x00FFFFFF), null, Shader.TileMode.CLAMP) }) } }
        "builtin:grass" -> { val r = kotlin.random.Random(6); p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
            repeat(9) { val x = n * (0.15f + r.nextFloat() * 0.7f); p.strokeWidth = 2f + r.nextFloat() * 3; c.drawPath(Path().apply { moveTo(x, n - 2f); quadTo(x + (r.nextFloat() - 0.5f) * 20, n * 0.5f, x + (r.nextFloat() - 0.5f) * 50, 4f + r.nextFloat() * n * 0.35f) }, p) } }
        "builtin:ring" -> c.drawCircle(h, h, h - 8, p.apply { style = Paint.Style.STROKE; strokeWidth = 10f })
        "builtin:hatch" -> { p.strokeWidth = 4f; p.strokeCap = Paint.Cap.ROUND; for (i in 0..5) { val x = 14f + i * 20f; c.drawLine(x, 10f, x + 8f, n - 10f, p) } }
        "builtin:flower" -> { repeat(5) { val a = it * 2 * Math.PI / 5 - Math.PI / 2; c.drawCircle(h + (h * 0.48f * cos(a)).toFloat(), h + (h * 0.48f * sin(a)).toFloat(), h * 0.38f, p) }
            c.drawCircle(h, h, h * 0.22f, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }) }
        // chalk and blot: rough-edged discs; blot is watery (lighter in the middle)
        "builtin:chalk" -> { val r = kotlin.random.Random(8); pixels { x, y -> val d = hypot(x - h, y - h) / h; if (d > 0.95f) 0 else if (r.nextFloat() < d * d * 0.9f) 0 else 150 + r.nextInt(106) } }
        "builtin:blot" -> { val r = kotlin.random.Random(9); val edge = FloatArray(32) { 0.75f + r.nextFloat() * 0.2f }
            pixels { x, y -> val d = hypot(x - h, y - h) / h; val e = edge[(((kotlin.math.atan2(y - h, x - h) + Math.PI) / (2 * Math.PI) * 32).toInt()) % 32]; if (d > e) 0 else (120 + 135 * (d / e) * (d / e)).toInt() } }
        "builtin:snow" -> { p.strokeWidth = 7f; p.strokeCap = Paint.Cap.ROUND; repeat(6) { val a = it * Math.PI / 3; val ex = h + (h * 0.9f * cos(a)).toFloat(); val ey = h + (h * 0.9f * sin(a)).toFloat(); c.drawLine(h, h, ex, ey, p)
            val mx = h + (h * 0.55f * cos(a)).toFloat(); val my = h + (h * 0.55f * sin(a)).toFloat()
            for (s in listOf(-0.6, 0.6)) c.drawLine(mx, my, mx + (h * 0.25f * cos(a + s)).toFloat(), my + (h * 0.25f * sin(a + s)).toFloat(), p) } }
        "builtin:rough" -> { val r = kotlin.random.Random(10); val raw = IntArray(n * n) { r.nextInt(256) }
            // coarse tooth: 3×3 mean, hard contrast, so dry media skip across it
            pixels { x, y -> var sum = 0; for (dy in -1..1) for (dx in -1..1) sum += raw[((y + dy + n) % n) * n + (x + dx + n) % n]; 128 + (sum / 9 - 128) * 3 } }
        "builtin:linen" -> pixels { x, y -> 160 + (40 * sin(x * Math.PI / 3)).toInt() * (if ((x / 3 + y / 3) % 2 == 0) 1 else -1) + (30 * sin(y * Math.PI / 5)).toInt() }
        "builtin:tone" -> pixels { x, y -> val (dx, dy) = (x % 8 - 3.5f) to (y % 8 - 3.5f); ((2.6f - hypot(dx, dy)) * 255).toInt() }
        "builtin:noise" -> { val r = kotlin.random.Random(1); pixels { _, _ -> 90 + r.nextInt(166) } }
        "builtin:paper" -> {
            val r = kotlin.random.Random(2)
            val raw = IntArray(n * n) { r.nextInt(256) }
            // a soft grain: each pixel the mean of its tileable 5×5 neighbourhood, stretched
            pixels { x, y -> var sum = 0; for (dy in -2..2) for (dx in -2..2) sum += raw[((y + dy + n) % n) * n + (x + dx + n) % n]; 60 + (sum / 25 - 128) * 3 + 128 }
        }
        "builtin:canvas" -> pixels { x, y -> 150 + (52 * (sin(x * Math.PI / 4) * if ((y / 8) % 2 == 0) 1 else -1)).toInt() + (52 * sin(y * Math.PI / 4)).toInt() }
        "builtin:dots" -> pixels { x, y -> val (dx, dy) = (x % 32 - 15.5f) to (y % 32 - 15.5f); ((10f - hypot(dx, dy)) * 255).toInt() }
        "builtin:stripes" -> pixels { x, y -> if ((x + y) % 32 < 14) 255 else 0 }
        "builtin:checker" -> pixels { x, y -> if ((x / 32 + y / 32) % 2 == 0) 255 else 0 }
        "builtin:grid" -> pixels { x, y -> if (x % 32 < 3 || y % 32 < 3) 255 else 0 }
        else -> return null
    }
    return bmp
}

private fun layerPaint(l: DrawingLayer) = Paint().apply { alpha = (l.opacity * 255).roundToInt(); if (l.blend != "normal") blend(l.blend) }

/** [argb] (alpha forced opaque) with its hue, saturation and brightness moved at random by [b]'s colour jitter. */
private fun jittered(argb: Int, b: BrushSpec, rnd: kotlin.random.Random): Int {
    val hsv = FloatArray(3).also { Color.colorToHSV(argb, it) }
    hsv[0] = (hsv[0] + (rnd.nextFloat() - 0.5f) * 120f * b.hueJitter + 360f) % 360f
    hsv[1] = (hsv[1] + (rnd.nextFloat() - 0.5f) * b.satJitter).coerceIn(0f, 1f)
    hsv[2] = (hsv[2] + (rnd.nextFloat() - 0.5f) * b.valueJitter).coerceIn(0f, 1f)
    return Color.HSVToColor(hsv)
}

/** PorterDuff's MULTIPLY clears wherever the layer is transparent, so API 29+ uses the true blend modes. */
private fun Paint.blend(name: String) {
    if (Build.VERSION.SDK_INT >= 29) blendMode = if (name == "add") BlendMode.PLUS else BlendMode.valueOf(name.uppercase())
    // shortcut: Android 8–9 has only the PorterDuff modes: multiply draws as darken, the rest without PorterDuff fall back to normal; drop when minSdk reaches 29
    else mapOf("multiply" to PorterDuff.Mode.DARKEN, "darken" to PorterDuff.Mode.DARKEN, "lighten" to PorterDuff.Mode.LIGHTEN, "screen" to PorterDuff.Mode.SCREEN,
        "overlay" to PorterDuff.Mode.OVERLAY, "add" to PorterDuff.Mode.ADD)[name]?.let { xfermode = PorterDuffXfermode(it) }
}

/** [m] from [colorMatrix] as a paint filter; Android's matrix takes offsets in 0..255. */
private fun filter(m: FloatArray?) = m?.let { ColorMatrixColorFilter(ColorMatrix(it.copyOf().apply { for (r in 0..3) this[r * 5 + 4] *= 255f })) }

/** A shape's closed cubic outline ([SHAPE_NODE] numbers a node) as a path, moved by ([x], [y]). */
internal fun shapePath(n: List<Float>, x: Float, y: Float) = Path().apply {
    val k = n.size / SHAPE_NODE
    moveTo(x + n[0], y + n[1])
    for (i in 1..k) {
        val a = (i - 1) * SHAPE_NODE; val b = (i % k) * SHAPE_NODE
        cubicTo(x + n[a + 4], y + n[a + 5], x + n[b + 2], y + n[b + 3], x + n[b], y + n[b + 1])
    }
    close()
}

/** [px] mixed back towards [before] where selection [mask] (any size, stretched over w×h) is not fully on. */
internal fun selected(px: IntArray, before: IntArray, w: Int, h: Int, mask: Bitmap) {
    val m = Bitmap.createScaledBitmap(mask, w, h, true)
    val a = IntArray(w * h).also { m.getPixels(it, 0, w, 0, 0, w, h) }
    if (m !== mask) m.recycle()
    for (i in px.indices) {
        val k = a[i] ushr 24
        if (k == 255) continue
        val o = before[i]; val f = px[i]
        px[i] = (0..3).fold(0) { acc, ch -> val sh = ch * 8; acc or ((((o shr sh) and 255) + (((f shr sh) and 255) - ((o shr sh) and 255)) * k / 255) shl sh) }
    }
}

/** Overlays that main-track clips use as track mattes: hidden themselves. */
internal fun clipMattes(p: VideoProject) = p.clips.mapNotNull { it.mask?.source }.toSet()
