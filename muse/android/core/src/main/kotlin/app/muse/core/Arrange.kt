package app.muse.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The upright box [left, top, right, bottom] around a layer, its rotation included. */
fun DesignLayer.box(): FloatArray {
    val cx = x + width / 2
    val cy = y + height / 2
    val r = Math.toRadians(rotation.toDouble())
    val (c, s) = abs(cos(r)).toFloat() to abs(sin(r)).toFloat()
    val (hw, hh) = (width * c + height * s) / 2 to (width * s + height * c) / 2
    return floatArrayOf(cx - hw, cy - hh, cx + hw, cy + hh)
}

/** The box around all of [boxes]. */
fun union(boxes: List<FloatArray>) = floatArrayOf(boxes.minOf { it[0] }, boxes.minOf { it[1] }, boxes.maxOf { it[2] }, boxes.maxOf { it[3] })

/**
 * [layers] as the units that arrange together: the members of a group form one unit (as in Canva), every other
 * layer is a unit of its own. Order follows the stack.
 */
fun arrangeUnits(layers: List<DesignLayer>): List<List<DesignLayer>> = layers.groupBy { it.group ?: "\u0000${it.id}" }.values.toList()

val ALIGN_EDGES = listOf("left", "center", "right", "top", "middle", "bottom")

/** How far to move each unit so its [edge] lines up with the same edge of [target]; keyed by layer id. */
fun alignMoves(units: List<List<DesignLayer>>, edge: String, target: FloatArray): Map<String, Pair<Float, Float>> = units.flatMap { u ->
    val b = union(u.map { it.box() })
    val d = when (edge) {
        "left" -> target[0] - b[0] to 0f
        "center" -> (target[0] + target[2]) / 2 - (b[0] + b[2]) / 2 to 0f
        "right" -> target[2] - b[2] to 0f
        "top" -> 0f to target[1] - b[1]
        "middle" -> 0f to (target[1] + target[3]) / 2 - (b[1] + b[3]) / 2
        else -> 0f to target[3] - b[3]
    }
    u.map { it.id to d }
}.toMap()

/**
 * Moves that space [units] evenly along [horizontal] (else vertical): the first and last stay, the gaps between
 * neighbours become equal. Needs at least 3 units.
 */
fun distributeMoves(units: List<List<DesignLayer>>, horizontal: Boolean): Map<String, Pair<Float, Float>> {
    val (lo, hi) = if (horizontal) 0 to 2 else 1 to 3
    val sorted = units.map { it to union(it.map { l -> l.box() }) }.sortedBy { it.second[lo] }
    val span = sorted.last().second[hi] - sorted.first().second[lo]
    val gap = (span - sorted.sumOf { (it.second[hi] - it.second[lo]).toDouble() }.toFloat()) / (sorted.size - 1)
    var at = sorted.first().second[lo]
    return sorted.flatMap { (u, b) ->
        val d = at - b[lo]
        at += b[hi] - b[lo] + gap
        u.map { it.id to if (horizontal) d to 0f else 0f to d }
    }.toMap()
}

/** [this] moved by ([dx], [dy]), then scaled by [f] and turned [degrees] around ([px], [py]); text sizes scale with it. */
fun DesignLayer.transformedAbout(dx: Float, dy: Float, f: Float, degrees: Float, px: Float, py: Float): DesignLayer {
    val r = Math.toRadians(degrees.toDouble())
    val (c, s) = cos(r).toFloat() to sin(r).toFloat()
    val (ux, uy) = (x + width / 2 + dx - px) * f to (y + height / 2 + dy - py) * f
    val (cx, cy) = px + ux * c - uy * s to py + ux * s + uy * c
    val (w, h) = (width * f).coerceIn(1f, Limits.MAX_COORD) to (height * f).coerceIn(1f, Limits.MAX_COORD)
    val n = withCommon(x = cx - w / 2, y = cy - h / 2, width = w, height = h, rotation = (rotation + degrees) % 360, appearance = if (f != 1f) appearance?.scaled(f) else appearance)
    if (f == 1f) return n
    return when (n) {
        is TextLayer -> n.copy(fontSize = (n.fontSize * f).coerceIn(1f, 1000f), outlineWidth = n.outlineWidth * f, backgroundRadius = n.backgroundRadius * f)
        is ShapeLayer -> n.copy(strokeWidth = (n.strokeWidth * f).coerceAtMost(1000f), cornerRadius = n.cornerRadius * f)
        else -> n
    }
}

/** A snapped drag: the move to apply and the guide lines to show (canvas x positions, then y positions). */
class Guides(val dx: Float, val dy: Float, val xs: List<Float>, val ys: List<Float>)

/**
 * Smart guides: while [moving] layers are dragged by ([dx], [dy]), their left/centre/right (top/middle/bottom) snap
 * to the canvas edges and centre and to the edges and centres of the other visible layers, within [tolerance] px.
 */
fun LayeredProject.snapMove(moving: Set<String>, dx: Float, dy: Float, tolerance: Float): Guides {
    val ms = layers.filter { it.id in moving }
    if (ms.isEmpty()) return Guides(dx, dy, emptyList(), emptyList())
    val b = union(ms.map { it.box() })
    val others = layers.filter { it.visible && it.id !in moving }.map { it.box() }
    fun axis(start: Float, end: Float, d: Float, canvas: Float, lo: Int, hi: Int): Pair<Float, List<Float>> {
        val targets = listOf(0f, canvas / 2, canvas) + others.flatMap { o -> listOf(o[lo], (o[lo] + o[hi]) / 2, o[hi]) }
        val edges = listOf(start + d, (start + end) / 2 + d, end + d)
        val best = edges.flatMap { e -> targets.map { t -> t - e } }.filter { abs(it) <= tolerance }.minByOrNull { abs(it) } ?: return d to emptyList()
        val snapped = edges.map { it + best }
        return d + best to targets.filter { t -> snapped.any { abs(it - t) < 0.5f } }.distinct()
    }
    val (sx, xs) = axis(b[0], b[2], dx, width.toFloat(), 0, 2)
    val (sy, ys) = axis(b[1], b[3], dy, height.toFloat(), 1, 3)
    return Guides(sx, sy, xs, ys)
}

/** "font/ttf" or "font/otf" when [header] (a file's first 4 bytes) starts a TrueType/OpenType font or collection, else null. */
fun fontMime(header: ByteArray): String? = when {
    header.size < 4 -> null
    header.contentEquals(byteArrayOf(0, 1, 0, 0)) || String(header, Charsets.ISO_8859_1) in setOf("true", "ttcf") -> "font/ttf"
    String(header, Charsets.ISO_8859_1) == "OTTO" -> "font/otf"
    else -> null
}
