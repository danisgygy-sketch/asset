package app.muse.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import app.muse.core.*
import java.io.ByteArrayOutputStream
import kotlin.math.max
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

    /** Renders to a bitmap whose longest side is at most [maxSize]. [onlyLayer] renders one drawing layer on transparency. */
    fun bitmap(p: Project, maxSize: Int, onlyLayer: String? = null): Bitmap {
        val s = minOf(1f, maxSize.toFloat() / max(p.width, p.height))
        val bmp = Bitmap.createBitmap(max(1, (p.width * s).roundToInt()), max(1, (p.height * s).roundToInt()), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(s, s)
        draw(c, p, onlyLayer)
        return bmp
    }

    fun png(p: Project, maxSize: Int, onlyLayer: String? = null): Platform.Png {
        val bmp = bitmap(p, maxSize, onlyLayer)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        return Platform.Png(out.toByteArray(), bmp.width, bmp.height).also { bmp.recycle() }
    }

    fun draw(c: Canvas, p: Project, onlyLayer: String? = null) {
        if (onlyLayer == null) c.drawColor(colorToArgb(p.background))
        when (p) {
            is DrawingProject -> p.layers.filter { if (onlyLayer != null) it.id == onlyLayer else it.visible }.forEach { drawLayer(c, it) }
            is DesignProject -> p.layers.filter { it.visible }.forEach { drawLayer(c, it) }
        }
    }

    // ------------------------------------------------ drawing layers

    private fun drawLayer(c: Canvas, l: DrawingLayer) {
        // an offscreen layer so the eraser only removes pixels of this layer
        val save = c.saveLayerAlpha(null, (l.opacity * 255).roundToInt())
        l.image?.let { im -> image(im.assetId)?.let { c.drawBitmap(it, null, RectF(im.x, im.y, im.x + im.width, im.y + im.height), Paint(Paint.FILTER_BITMAP_FLAG)) } }
        l.strokes.forEach { drawStroke(c, it) }
        c.restoreToCount(save)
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

    private fun drawStroke(c: Canvas, s: Stroke) {
        val pts = s.points
        val n = pts.size / 3
        if (n == 0) return
        val paint = strokePaint(s.color, s.opacity, s.erase)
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
        val save = if (l.opacity < 1f) c.saveLayerAlpha(null, (l.opacity * 255).roundToInt()) else c.save()
        c.rotate(l.rotation, l.x + l.width / 2, l.y + l.height / 2)
        val box = RectF(l.x, l.y, l.x + l.width, l.y + l.height)
        when (l) {
            is ShapeLayer -> {
                val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorToArgb(l.fill) }
                val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = colorToArgb(l.strokeColor); strokeWidth = l.strokeWidth }
                if (l.shape == "ellipse") { c.drawOval(box, fill); if (l.strokeWidth > 0) c.drawOval(box, stroke) }
                else { c.drawRoundRect(box, l.cornerRadius, l.cornerRadius, fill); if (l.strokeWidth > 0) c.drawRoundRect(box, l.cornerRadius, l.cornerRadius, stroke) }
            }
            is TextLayer -> {
                c.translate(l.x, l.y)
                textLayout(l).draw(c)
            }
            is ImageLayer -> image(l.assetId)?.let { c.drawBitmap(it, null, box, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)) }
                ?: c.drawRect(box, Paint().apply { color = 0x33888888 })
        }
        c.restoreToCount(save)
    }

    fun textLayout(l: TextLayer): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = l.fontSize
            color = colorToArgb(l.color)
            typeface = if (l.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val align = when (l.align) { "center" -> Layout.Alignment.ALIGN_CENTER; "end" -> Layout.Alignment.ALIGN_OPPOSITE; else -> Layout.Alignment.ALIGN_NORMAL }
        return StaticLayout.Builder.obtain(l.text, 0, l.text.length, paint, max(1, l.width.roundToInt())).setAlignment(align).build()
    }
}
