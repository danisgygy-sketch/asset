package app.muse.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// Construction drawings (head and mannequin) and named points, so an agent can draw by naming places ("eye_left",
// "chin@0,20", "40%,30%") instead of guessing canvas pixels.

/** Guide lines (x, y pairs) and named points, in canvas px; [hidden] names points turned away from the viewer. */
class Construction(val lines: List<List<Float>>, val marks: Map<String, Pair<Float, Float>>, val hidden: List<String>, val head: HeadPose)

/**
 * Where a head is and how it is turned: cranium centre (cx, cy) and radius [r] in px; [yaw] turns the face right (+),
 * [pitch] tips it up (+), [roll] tilts it clockwise (+), in degrees. Points on the head are in cranium radii (unit ball,
 * y down, z toward the viewer, left = the viewer's left).
 */
class HeadPose(val cx: Float, val cy: Float, val r: Float, val yaw: Float, val pitch: Float, val roll: Float) {
    private val sy = sin(yaw.rad()); private val cyw = cos(yaw.rad())
    private val sp = sin(pitch.rad()); private val cp = cos(pitch.rad())
    private val sr = sin(roll.rad()); private val cr = cos(roll.rad())
    internal fun turn(p: V): V {
        val x = p.x * cyw + p.z * sy; val z1 = -p.x * sy + p.z * cyw
        return V(x, p.y * cp - z1 * sp, p.y * sp + z1 * cp)
    }
    internal fun screen(p: V) = (cx + r * (p.x * cr - p.y * sr)) to (cy + r * (p.x * sr + p.y * cr))
    /** The parts of a 3D curve that face the viewer (turned z at least [min]), as screen polylines. */
    internal fun visible(pts: List<V>, min: Float = -0.02f): List<List<Float>> {
        val runs = ArrayList<List<Float>>(); var cur = ArrayList<Float>()
        for (p in pts) {
            val t = turn(p)
            if (t.z >= min) screen(t).let { (x, y) -> cur += x; cur += y }
            else if (cur.isNotEmpty()) { if (cur.size >= 4) runs += cur; cur = ArrayList() }
        }
        if (cur.size >= 4) runs += cur
        return runs
    }
    fun toList() = listOf(cx, cy, r, yaw, pitch, roll)
    companion object { fun of(v: List<Float>) = HeadPose(v[0], v[1], v[2], v[3], v[4], v[5]) }
}

/** Head turns: the face looks toward the viewer's left or right (yaw, degrees). */
val HEAD_VIEWS = mapOf("front" to 0f, "three_quarter_left" to -40f, "three_quarter_right" to 40f, "profile_left" to -85f, "profile_right" to 85f)
val FRAMINGS = listOf("full", "knees", "waist", "bust", "head")
val PLACES = mapOf("center" to 0.5f, "left" to 0.33f, "right" to 0.67f, "far_left" to 0.2f, "far_right" to 0.8f)

internal class V(val x: Float, val y: Float, val z: Float)
internal fun v(x: Number, y: Number, z: Number) = V(x.toFloat(), y.toFloat(), z.toFloat())

/** Face points on a head whose cranium is a unit ball (y down, z toward the viewer); "left" is the viewer's left. */
internal val FACE = linkedMapOf(
    "crown" to v(0, -1, 0), "hairline" to v(0, -0.45, 0.89), "brow_left" to v(-0.4, 0.1, 0.9), "brow_right" to v(0.4, 0.1, 0.9),
    "eye_left" to v(-0.38, 0.38, 0.84), "eye_right" to v(0.38, 0.38, 0.84), "nose" to v(0, 0.82, 1.02), "mouth" to v(0, 1.08, 0.86),
    "chin" to v(0, 1.42, 0.55), "cheek_left" to v(-0.68, 0.62, 0.62), "cheek_right" to v(0.68, 0.62, 0.62),
    "jaw_left" to v(-0.7, 0.98, 0.2), "jaw_right" to v(0.7, 0.98, 0.2), "ear_left" to v(-0.97, 0.5, -0.1), "ear_right" to v(0.97, 0.5, -0.1),
)
/** Chin to crown in cranium radii: a head is this many radii tall. */
internal const val HEAD_RADII = 2.42f

/**
 * A Loomis-style head: cranium, centre line, brow and eye lines, side plane, jaw; [r] is the cranium radius in px,
 * (cx, cy) its centre. [yaw] turns the face right (+) or left, [pitch] tips it up (+), [roll] tilts it clockwise (+), all degrees.
 */
fun headGuide(cx: Float, cy: Float, r: Float, yaw: Float, pitch: Float, roll: Float = 0f): Construction {
    val h = HeadPose(cx, cy, r, yaw, pitch, roll)
    fun turn(p: V) = h.turn(p)
    fun screen(p: V) = h.screen(p)
    fun visible(pts: List<V>, min: Float = -0.02f) = h.visible(pts, min)
    fun ring(y: Float, from: Int = -180, to: Int = 180) = (from..to step 6).map { d -> val k = sqrt(1 - y * y); v(k * sin(d.toFloat().rad()), y, k * cos(d.toFloat().rad())) }
    val lines = ArrayList<List<Float>>()
    lines += (0..64).flatMap { i -> val t = 2 * PI * i / 64; listOf(cx + r * cos(t).toFloat(), cy + r * sin(t).toFloat()) } // a ball looks round from anywhere
    lines += visible((-90..60 step 5).map { d -> v(0, sin(d.toFloat().rad()), cos(d.toFloat().rad())) } + FACE["chin"]!!)
    lines += visible(ring(0.1f, -90, 90))
    lines += visible(ring(0.38f, -70, 70))
    // the side plane: where the cranium is cut flat at the temple
    for (s in listOf(-1, 1)) lines += visible((0..360 step 10).map { d -> v(s * 0.75, 0.1 + 0.62 * sin(d.toFloat().rad()), 0.62 * cos(d.toFloat().rad())) }, 0.05f)
    lines += faceOutline(h)
    lines += visible(listOf(v(0, 0.6, 0.97), FACE["nose"]!!))
    val marks = LinkedHashMap<String, Pair<Float, Float>>(); val hidden = ArrayList<String>()
    marks["head"] = cx to cy
    FACE.forEach { (k, p) -> val t = turn(p); marks[k] = screen(t); if (t.z < -0.15f) hidden += k }
    for (s in listOf("left" to -1, "right" to 1)) {
        val t = turn(v(s.second * 0.5, 1.55, -0.15)); marks["neck_${s.first}"] = screen(t)
        lines += visible(listOf(v(s.second * 0.5, 1.25, -0.15), v(s.second * 0.55, 2.3, -0.15)), -0.6f)
        // the jaw's under-plane: ear to the jaw corner to the chin
        lines += visible(listOf(FACE["ear_${s.first}"]!!, FACE["jaw_${s.first}"]!!, FACE["chin"]!!), -0.3f)
    }
    return Construction(lines, marks, hidden, h)
}

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t.coerceIn(0f, 1f)
/** Half the face's width at height y (cranium radii): the ball above the eyes, then a soft V to a small round chin. */
private fun halfW(y: Float) = if (y < 0.4f) sqrt(maxOf(0.0001f, 1 - y * y))
    else ((y - 0.4f) / 1.02f).coerceIn(0f, 1f).let { t -> 0.06f + 0.84f * (1 - t.pow(1.8f)).coerceAtLeast(0f).pow(0.75f) }
private fun midZ(y: Float) = when { y < 0.4f -> sqrt(maxOf(0f, 1 - y * y)); y < 1.1f -> 0.92f; else -> lerp(0.92f, 0.55f, (y - 1.1f) / 0.32f) }
/** A point on the face seen from the front at (x, y), with the nose and lips standing out. */
private fun onFace(x: Float, y: Float): V {
    val z = midZ(y) * sqrt(maxOf(0.02f, 1 - (x / halfW(y)).pow(2)))
    val nose = 0.13f * maxOf(0f, 1 - abs(y - 0.84f) / 0.3f) * maxOf(0f, 1 - abs(x) / 0.14f)
    val lips = 0.04f * maxOf(0f, 1 - abs(y - 1.1f) / 0.08f) * maxOf(0f, 1 - abs(x) / 0.16f)
    return V(x, y, z + nose + lips)
}

/**
 * The face's outline as it is turned: at each height, the points of the face that reach furthest left and right.
 * On a turned face the trailing side's edge runs into the side of the head, so there only the jaw is drawn.
 */
private fun faceOutline(h: HeadPose): List<List<Float>> {
    val left = ArrayList<Float>(); val right = ArrayList<Float>()
    val (fromL, fromR) = when { h.yaw > 20 -> 0.85f to 0.15f; h.yaw < -20 -> 0.15f to 0.85f; else -> 0.15f to 0.15f }
    var y = 0.15f
    while (y <= 1.43f) {
        val row = (0..48).map { i -> h.turn(onFace(-halfW(y) + 2 * halfW(y) * i / 48, y)) }
        if (y >= fromL) h.screen(row.minBy { it.x }).let { left += it.first; left += it.second }
        if (y >= fromR) h.screen(row.maxBy { it.x }).let { right += it.first; right += it.second }
        y += 0.03f
    }
    return listOf(left + right.chunked(2).reversed().flatten())
}

/** Every name a construction gives a point. */
val CONSTRUCTION_NAMES: Set<String> by lazy { FACE.keys + STAND.keys + setOf("head", "ground", "neck_left", "neck_right") +
    listOf("left", "right").flatMap { listOf("knuckles_$it", "fingertips_$it", "thumb_$it") } }

/** A figure's joints for a standing pose, in head heights: x across (viewer's left is minus), y down from the chin. */
private val STAND = linkedMapOf(
    "neck" to (0f to 0.3f), "shoulder_left" to (-1f to 0.5f), "shoulder_right" to (1f to 0.5f), "chest" to (0f to 1.05f),
    "elbow_left" to (-1.2f to 1.95f), "elbow_right" to (1.2f to 1.95f), "waist" to (0f to 2.05f),
    "wrist_left" to (-1.3f to 2.85f), "wrist_right" to (1.3f to 2.85f), "hand_left" to (-1.35f to 3.45f), "hand_right" to (1.35f to 3.45f),
    "pelvis" to (0f to 2.9f), "hip_left" to (-0.55f to 3f), "hip_right" to (0.55f to 3f),
    "knee_left" to (-0.5f to 4.75f), "knee_right" to (0.5f to 4.75f), "ankle_left" to (-0.5f to 6.25f), "ankle_right" to (0.5f to 6.25f),
    "toe_left" to (-0.75f to 6.5f), "toe_right" to (0.75f to 6.5f),
)

/** Poses as changes to [STAND]. */
val POSES: Map<String, Map<String, Pair<Float, Float>>> = mapOf(
    "stand" to emptyMap(),
    "contrapposto" to mapOf("shoulder_left" to (-1f to 0.58f), "shoulder_right" to (1f to 0.42f), "hip_left" to (-0.55f to 2.88f), "hip_right" to (0.55f to 3.12f),
        "knee_left" to (-0.35f to 4.65f), "ankle_left" to (-0.15f to 6.2f), "toe_left" to (-0.35f to 6.45f),
        "knee_right" to (0.65f to 4.8f), "ankle_right" to (0.85f to 6.25f), "toe_right" to (1.1f to 6.45f),
        "elbow_right" to (1.5f to 1.85f), "wrist_right" to (0.75f to 2.75f), "hand_right" to (0.45f to 3.05f)),
    "walk" to mapOf("knee_left" to (-0.75f to 4.6f), "ankle_left" to (-1.15f to 6.2f), "toe_left" to (-1.45f to 6.4f),
        "knee_right" to (0.55f to 4.75f), "ankle_right" to (0.95f to 6.1f), "toe_right" to (1.05f to 6.45f),
        "elbow_left" to (-1.05f to 1.9f), "wrist_left" to (-0.75f to 2.75f), "hand_left" to (-0.65f to 3.3f),
        "elbow_right" to (1.35f to 1.9f), "wrist_right" to (1.6f to 2.7f), "hand_right" to (1.75f to 3.25f)),
    "run" to mapOf("chest" to (0.15f to 1.05f), "waist" to (0.1f to 2.05f), "knee_left" to (-0.35f to 3.6f), "ankle_left" to (-0.5f to 5.1f), "toe_left" to (-0.8f to 5.25f),
        "knee_right" to (0.85f to 4.7f), "ankle_right" to (1.6f to 5.9f), "toe_right" to (1.75f to 6.2f),
        "elbow_left" to (-1.4f to 1.4f), "wrist_left" to (-0.9f to 0.9f), "hand_left" to (-0.6f to 0.6f),
        "elbow_right" to (1.45f to 2.1f), "wrist_right" to (2f to 2.5f), "hand_right" to (2.4f to 2.75f)),
    "sit" to mapOf("knee_left" to (-0.6f to 3.35f), "knee_right" to (0.6f to 3.35f), "ankle_left" to (-0.6f to 4.85f), "ankle_right" to (0.6f to 4.85f),
        "toe_left" to (-0.75f to 5.1f), "toe_right" to (0.75f to 5.1f), "wrist_left" to (-0.75f to 3.1f), "hand_left" to (-0.55f to 3.45f),
        "wrist_right" to (0.75f to 3.1f), "hand_right" to (0.55f to 3.45f), "elbow_left" to (-1.1f to 2f), "elbow_right" to (1.1f to 2f)),
    "jump" to mapOf("elbow_left" to (-1.45f to 0.1f), "wrist_left" to (-1.6f to -0.8f), "hand_left" to (-1.7f to -1.35f),
        "elbow_right" to (1.45f to 0.1f), "wrist_right" to (1.6f to -0.8f), "hand_right" to (1.7f to -1.35f),
        "knee_left" to (-0.9f to 4.2f), "ankle_left" to (-0.6f to 5.6f), "toe_left" to (-0.8f to 5.85f),
        "knee_right" to (0.8f to 4.5f), "ankle_right" to (1.1f to 5.9f), "toe_right" to (1.3f to 6.15f)),
    "arms_crossed" to mapOf("elbow_left" to (-1.25f to 1.75f), "elbow_right" to (1.25f to 1.75f), "wrist_left" to (0.45f to 1.45f), "hand_left" to (0.9f to 1.3f),
        "wrist_right" to (-0.45f to 1.6f), "hand_right" to (-0.9f to 1.45f)),
    "hands_on_hips" to mapOf("elbow_left" to (-1.65f to 1.85f), "elbow_right" to (1.65f to 1.85f), "wrist_left" to (-0.75f to 2.7f), "hand_left" to (-0.45f to 2.85f),
        "wrist_right" to (0.75f to 2.7f), "hand_right" to (0.45f to 2.85f)),
    "wave" to mapOf("elbow_right" to (1.6f to 1.2f), "wrist_right" to (1.75f to 0.1f), "hand_right" to (1.8f to -0.5f)),
    "point" to mapOf("elbow_right" to (1.75f to 1f), "wrist_right" to (2.6f to 0.85f), "hand_right" to (3.15f to 0.8f)),
)

/**
 * A mannequin to draw a character over: head (as [headGuide]), spine, rib cage, pelvis, limbs and joints, hands and feet.
 * Fitted into the box ([bx], [by], [bw], [bh]) so that [framing] fills it: full shows the whole figure, the others crop
 * at the knees, waist, bust or under the chin. [heads] is the figure's height in heads (7.5 adult, 6 teen, 3 chibi).
 * [place] is where across the box it stands (0-1); [flip] mirrors the pose; female narrows the shoulders and widens the hips.
 * With [action] (a line of action, x, y pairs from the top of the head to the feet) the box is ignored: the figure is
 * as tall as the line and bends along it, spine, hips and legs, and the head tilts with it.
 */
fun figureGuide(pose: String, framing: String, bx: Float, by: Float, bw: Float, bh: Float, place: Float, heads: Float, yaw: Float, pitch: Float, roll: Float, flip: Boolean,
                build: String = "male", action: List<Float>? = null, shoulderTilt: Float = 0f, hipTilt: Float = 0f,
                chestTurn: Float = 0f, hipTurn: Float = 0f): Construction {
    val j = LinkedHashMap(STAND).apply { putAll(POSES[pose] ?: error("pose")) }
    if (build == "female") for ((n, xy) in j.toList()) {
        val f = when { n.startsWith("hip") -> 1.15f; n.startsWith("knee") || n.startsWith("ankle") || n.startsWith("toe") || n == "pelvis" || n == "waist" || n == "chest" || n == "neck" -> 1f; else -> 0.78f }
        j[n] = xy.first * f to xy.second
    }
    val female = build == "female"
    val shoulderW = j["shoulder_right"]!!.first - j["shoulder_left"]!!.first; val hipW = j["hip_right"]!!.first - j["hip_left"]!!.first
    // shortcut: a turned chest or pelvis only narrows its joints across (x * cos); real 3D joints would need depth, add it if poses need to reach toward the viewer
    for ((n, xy) in j.toList()) {
        val c = when { Regex("(shoulder|elbow|wrist|hand)_.*").matches(n) -> cos(chestTurn.rad()); Regex("(hip|knee|ankle|toe)_.*").matches(n) -> cos(hipTurn.rad()); else -> 1f }
        j[n] = xy.first * c to xy.second
    }
    val k = (heads - 1) / 6.5f // body length in heads
    val kx = maxOf(k, 0.55f)
    val ground = j.values.maxOf { it.second } * k
    val s = if (flip) -1f else 1f
    // where a point (x across, y down from the chin, both in heads) lands, and the way the body runs there (degrees from straight down)
    val place2: (Float, Float) -> Pair<Pair<Float, Float>, Float>
    val hp: Float
    if (action != null && action.size >= 4) {
        val pts = action.chunked(2).map { it[0] to it[1] }
        val cum = MutableList(pts.size) { 0f }
        for (i in 1 until pts.size) cum[i] = cum[i - 1] + hypot(pts[i].first - pts[i - 1].first, pts[i].second - pts[i - 1].second)
        val len = cum.last().coerceAtLeast(1f)
        hp = len / (1 + ground + 0.02f)
        place2 = { x, y ->
            val d = (1 + y) * hp
            val i = (1 until pts.size).firstOrNull { cum[it] >= d } ?: (pts.size - 1)
            val (a0, a1) = pts[i - 1] to pts[i]
            val seg = (cum[i] - cum[i - 1]).coerceAtLeast(0.001f)
            val t = (d - cum[i - 1]) / seg // past either end it carries on straight
            val (tx, ty) = (a1.first - a0.first) / seg to (a1.second - a0.second) / seg
            val (px, py) = a0.first + tx * seg * t to a0.second + ty * seg * t
            // the normal points to the figure's right of the way down the line
            val off = x * kx * hp * s
            (px + ty * off to py - tx * off) to (atan2(ty, tx) * 180 / PI.toFloat() - 90f)
        }
    } else {
        val cut = when (framing) { "full" -> ground + 0.08f; "knees" -> j["knee_left"]!!.second * k; "waist" -> j["pelvis"]!!.second * k; "bust" -> j["chest"]!!.second * k + 0.35f * k; else -> 0.45f }
        val span = cut + 1f // crown is 1 head above the chin
        // only what is above the cut needs to fit across
        val across = if (framing == "head") 1.05f else 2 * kx * (j.values.filter { it.second * k <= cut }.maxOfOrNull { abs(it.first) } ?: 1f) + 0.4f
        var h = minOf(bh * (if (framing == "full") 0.9f else 0.95f) / span, bw * 0.9f / across)
        if (framing == "full") h = minOf(h, bh * 0.9f / span)
        hp = h
        val top = if (framing == "full") by + (bh - span * hp) / 2 else by + bh * 0.05f
        val cx = bx + bw * place
        place2 = { x, y -> (cx + s * x * kx * hp to top + (1 + y) * hp) to 0f }
    }
    fun bent(n: String) = j[n]!!.let { (x, y) -> place2(x, y * k).first }
    fun turned(p: Pair<Float, Float>, c: Pair<Float, Float>, deg: Float): Pair<Float, Float> {
        val a = deg * PI.toFloat() / 180; val (u, w) = p.first - c.first to p.second - c.second
        return c.first + u * cos(a) - w * sin(a) to c.second + u * sin(a) + w * cos(a)
    }
    // the tilt lines: shoulders turn about the neck and hips about the pelvis, usually against each other (contrapposto)
    fun warped(n: String) = when {
        n.startsWith("shoulder_") && shoulderTilt != 0f -> turned(bent(n), bent("neck"), shoulderTilt)
        n.startsWith("hip_") && hipTilt != 0f -> turned(bent(n), bent("pelvis"), hipTilt)
        else -> bent(n)
    }
    // a standing figure's feet rest on one ground line, wherever the line of action left them
    val grounded = pose != "jump" && pose != "run"
    val groundY by lazy { place2(0f, ground).first.second }
    fun planted(n: String): Pair<Float, Float> {
        val leg = Regex("(knee|ankle|toe)_(left|right)").matchEntire(n)
        if (!grounded || leg == null) return warped(n)
        val dy = groundY - warped("toe_${leg.groupValues[2]}").second
        return warped(n).let { (x, y) -> x to y + dy * (if (leg.groupValues[1] == "knee") 0.5f else 1f) }
    }
    fun at(n: String): Pair<Float, Float> {
        val arm = Regex("(elbow|wrist|hand)_(left|right)").matchEntire(n) ?: return planted(n)
        // arms hang off the shoulder as one piece, turned with the chest; only the body bends along the line of action
        val sh = "shoulder_${arm.groupValues[2]}"
        val (x0, y0) = j[sh]!!; val (x1, y1) = j[n]!!
        val th = place2(0f, j["chest"]!!.second * k).second * PI.toFloat() / 180
        val (u, w) = (x1 - x0) * kx * hp * s to (y1 - y0) * k * hp
        val (bx0, by0) = warped(sh)
        return bx0 + u * cos(th) - w * sin(th) to by0 + u * sin(th) + w * cos(th)
    }
    fun tilt(n: String) = j[n]!!.let { (_, y) -> place2(0f, y * k).second }
    val r = hp / HEAD_RADII
    val (hc, headTilt) = place2(0f, -1.42f * r / hp)
    val head = headGuide(hc.first, hc.second, r, s * yaw, pitch, roll + headTilt)
    val lines = ArrayList(head.lines)
    val marks = LinkedHashMap(head.marks)
    if (framing != "head" || action != null) {
        j.keys.forEach { marks[it] = at(it) }
        marks["ground"] = place2(0f, ground).first
        fun line(vararg ns: String) { lines += ns.flatMap { at(it).toList() } }
        fun oval(x: Float, y: Float, rx: Float, ry: Float, ang: Float = 0f) { lines += (0..36).flatMap { i -> val t = 2 * PI.toFloat() * i / 36; val (u, w) = rx * cos(t) to ry * sin(t); listOf(x + u * cos(ang) - w * sin(ang), y + u * sin(ang) + w * cos(ang)) } }
        lines += place2(0f, -0.1f).first.toList() + at("neck").toList()
        line("shoulder_left", "neck", "shoulder_right")
        // tilt lines through shoulders and hips, drawn long like an artist's, to compare their angles
        for ((a1, b1) in listOf("shoulder_left" to "shoulder_right", "hip_left" to "hip_right")) {
            val (p1, p2) = at(a1) to at(b1); val (dx, dy) = (p2.first - p1.first) * 0.35f to (p2.second - p1.second) * 0.35f
            lines += listOf(p1.first - dx, p1.second - dy, p2.first + dx, p2.second + dy)
        }
        lines += catmullRom(listOf("neck", "chest", "waist", "pelvis").flatMap { at(it).let { (x, y) -> listOf(x, y, 1f) } }, step = hp / 20).chunked(3).flatMap { it.take(2) }
        val u = kx * hp // body widths scale like the joints across
        /** A box in 3D (true width, height, depth in px) turned by [yaw], seen from above (+[pitch]) or below, then tilted [ang]° on the page: only its faces toward the viewer, and a centre line down the front. */
        fun box(c: Pair<Float, Float>, w: Float, h: Float, d: Float, yaw: Float, pitch: Float, ang: Float) {
            val cyw = cos(yaw.rad()); val syw = sin(yaw.rad()); val cp = cos(pitch.rad()); val sp = sin(pitch.rad()); val ca = cos(ang.rad()); val sa = sin(ang.rad())
            fun rot(x: Float, y: Float, z: Float): V { val x1 = x * cyw + z * syw; val z1 = -x * syw + z * cyw; return V(x1, y * cp + z1 * sp, -y * sp + z1 * cp) }
            fun pt(x: Float, y: Float, z: Float) = rot(x * w / 2, y * h / 2, z * d / 2).let { listOf(c.first + it.x * ca - it.y * sa, c.second + it.x * sa + it.y * ca) }
            val faces = listOf( // normal, then four corners (unit box)
                v(0, 0, 1) to listOf(v(-1, -1, 1), v(1, -1, 1), v(1, 1, 1), v(-1, 1, 1)), v(0, 0, -1) to listOf(v(-1, -1, -1), v(1, -1, -1), v(1, 1, -1), v(-1, 1, -1)),
                v(1, 0, 0) to listOf(v(1, -1, 1), v(1, -1, -1), v(1, 1, -1), v(1, 1, 1)), v(-1, 0, 0) to listOf(v(-1, -1, 1), v(-1, -1, -1), v(-1, 1, -1), v(-1, 1, 1)),
                v(0, -1, 0) to listOf(v(-1, -1, 1), v(1, -1, 1), v(1, -1, -1), v(-1, -1, -1)), v(0, 1, 0) to listOf(v(-1, 1, 1), v(1, 1, 1), v(1, 1, -1), v(-1, 1, -1)))
            val edges = HashSet<String>() // each edge on its own, so corners stay sharp and shared edges are drawn once
            for ((nrm, cs) in faces) if (rot(nrm.x, nrm.y, nrm.z).z > 0.02f) for (i in 0..3) {
                val (e0, e1) = cs[i] to cs[(i + 1) % 4]
                if (edges.add(listOf("${e0.x},${e0.y},${e0.z}", "${e1.x},${e1.y},${e1.z}").sorted().joinToString())) lines += pt(e0.x, e0.y, e0.z) + pt(e1.x, e1.y, e1.z)
            }
            if (rot(0f, 0f, 1f).z > 0.02f) lines += pt(0f, -1f, 1f) + pt(0f, 1f, 1f)
        }
        // rib cage and pelvis as boxes: they turn and tilt apart (eye level at the waist: the chest shows its underside, the pelvis its top)
        box(place2(0f, 1.02f * k).first, abs(shoulderW) * 0.72f * u, 1.45f * k * hp, (if (female) 0.75f else 0.85f) * u, s * chestTurn, -12f,
            tilt("chest") + shoulderTilt * 0.6f)
        box(at("pelvis").let { (x, y) -> x to y - 0.05f * k * hp }, abs(hipW) * 1.2f * u, 0.75f * k * hp, 0.75f * u, s * hipTurn, 12f, tilt("pelvis") + hipTilt)
        /** A limb as a tapered tube from [a] to [b] (half-widths [ra], [rb] px), with a cross-contour ring across its middle. */
        fun tube(a: String, b: String, ra: Float, rb: Float) {
            val (p, q) = at(a) to at(b); val len = hypot(q.first - p.first, q.second - p.second); if (len < 1f) return
            val (ux, uy) = (q.first - p.first) / len to (q.second - p.second) / len; val (nx, ny) = -uy to ux
            lines += listOf(p.first + nx * ra, p.second + ny * ra, q.first + nx * rb, q.second + ny * rb)
            lines += listOf(p.first - nx * ra, p.second - ny * ra, q.first - nx * rb, q.second - ny * rb)
            val (mx, my) = (p.first + q.first) / 2 to (p.second + q.second) / 2; val rm = (ra + rb) / 2
            lines += (0..12).flatMap { i -> val t = PI.toFloat() * i / 12; listOf(mx + nx * rm * cos(t) + ux * rm * 0.3f * sin(t), my + ny * rm * cos(t) + uy * rm * 0.3f * sin(t)) }
        }
        val arm = if (female) 0.86f else 1f
        /** A hand: palm block from the wrist, knuckles on an arc, four fingers (middle longest), the thumb on the side toward the body's middle. */
        fun hand(side: String) {
            val (ax, ay) = at("wrist_$side"); val (tx, ty) = at("hand_$side")
            val d = hypot(tx - ax, ty - ay).coerceAtLeast(1f); val (ux, uy) = (tx - ax) / d to (ty - ay) / d; val (nx, ny) = -uy to ux
            val len = 0.75f * k * hp * arm; val half = 0.2f * len // whole hand about a face long; palm about half of it
            fun p(a: Float, b: Float) = listOf(ax + ux * a + nx * b, ay + uy * a + ny * b)
            lines += p(0f, -half * 0.8f) + p(0.5f * len, -half) + p(0.5f * len, half) + p(0f, half * 0.8f) + p(0f, -half * 0.8f)
            val knuckle = (0..3).map { i -> val b = -half + i * 2 * half / 3; 0.5f * len + 0.04f * len * (1 - abs(b) / half) to b }
            lines += knuckle.flatMap { (a, b) -> p(a, b) }
            for ((i, kn) in knuckle.withIndex()) { val f = listOf(0.42f, 0.5f, 0.47f, 0.37f)[i] * len; lines += p(kn.first, kn.second) + p(kn.first + f, kn.second * 1.05f) }
            val toward = if ((side == "left") != (s < 0)) -1f else 1f // the thumb faces the body's middle
            lines += p(0.08f * len, toward * half) + p(0.25f * len, toward * (half + 0.06f * len)) + p(0.42f * len, toward * (half + 0.02f * len))
            marks["knuckles_$side"] = p(knuckle[1].first, 0f).let { it[0] to it[1] }
            marks["fingertips_$side"] = p(len, 0f).let { it[0] to it[1] }
            marks["thumb_$side"] = p(0.42f * len, toward * (half + 0.02f * len)).let { it[0] to it[1] }
        }
        for (side in listOf("left", "right")) {
            line("shoulder_$side", "elbow_$side", "wrist_$side"); line("hip_$side", "knee_$side", "ankle_$side")
            tube("shoulder_$side", "elbow_$side", 0.17f * arm * u, 0.12f * arm * u); tube("elbow_$side", "wrist_$side", 0.13f * arm * u, 0.08f * arm * u)
            tube("hip_$side", "knee_$side", 0.27f * u, 0.15f * u); tube("knee_$side", "ankle_$side", 0.16f * u, 0.08f * u)
            for ((n, rj) in listOf("elbow_" to 0.12f * arm, "wrist_" to 0.08f * arm, "knee_" to 0.15f, "ankle_" to 0.08f)) at(n + side).let { (x, y) -> oval(x, y, rj * u, rj * u) }
            hand(side)
            // the foot as a wedge: heel behind the ankle and the toe on the ground, up to the ankle
            val (fx, fy) = at("ankle_$side"); val (ox, oy) = at("toe_$side"); val heel = fx - (ox - fx) * 0.3f to oy
            lines += listOf(heel.first, heel.second, ox, oy, fx, fy - 0.04f * u, heel.first, heel.second)
            // neck muscle: from behind the ear down to the pit of the neck
            if ("ear_$side" !in head.hidden) marks["ear_$side"]?.let { (ex, ey) -> at("neck").let { (px, py) -> lines += listOf(ex, ey, px + (if (side == "left") -0.04f else 0.04f) * u, py) } }
        }
    }
    return Construction(lines, marks, head.hidden, head.head)
}

private val PERCENT = Regex("""^\s*(-?\d+(?:\.\d+)?)%\s*,\s*(-?\d+(?:\.\d+)?)%\s*$""")
private val OFFSET = Regex("""^(.+?)@\s*(-?\d+(?:\.\d+)?)(h?)\s*,\s*(-?\d+(?:\.\d+)?)(h?)$""")
private val BETWEEN = Regex("""^(.+?)~(.+?)(?::(\d*(?:\.\d+)?))?$""")

/** The canvas's own named points: its centre, edges and corners. */
fun canvasAnchors(w: Int, h: Int) = mapOf("center" to (w / 2f to h / 2f), "top" to (w / 2f to 0f), "bottom" to (w / 2f to h.toFloat()), "left" to (0f to h / 2f),
    "right" to (w.toFloat() to h / 2f), "top_left" to (0f to 0f), "top_right" to (w.toFloat() to 0f), "bottom_left" to (0f to h.toFloat()), "bottom_right" to (w.toFloat() to h.toFloat()))

/**
 * A point given by name: "40%,25%" (share of the canvas), a landmark or canvas anchor ("chin", "center"),
 * "a~b" (halfway; "a~b:0.25" a quarter of the way from a to b), any of these "@dx,dy" (moved by px, or by heads with
 * "@-0.4h,0.1h": [headPx] gives a head's height for a landmark prefix, "" without one). Null if unknown.
 */
fun namedPoint(s: String, w: Int, h: Int, marks: Map<String, List<Float>>, headPx: (String) -> Float? = { null }): Pair<Float, Float>? {
    val t = s.trim()
    PERCENT.matchEntire(t)?.let { m -> return m.groupValues[1].toFloat() / 100 * w to m.groupValues[2].toFloat() / 100 * h }
    OFFSET.matchEntire(t)?.let { m ->
        val base = m.groupValues[1]
        val unit = if (m.groupValues[3].isEmpty() && m.groupValues[5].isEmpty()) 1f else headPx(base.substringBefore('.', "").takeIf { '.' in base } ?: "") ?: return null
        fun d(i: Int) = m.groupValues[i].toFloat() * (if (m.groupValues[i + 1] == "h") unit else 1f)
        return namedPoint(base, w, h, marks, headPx)?.let { (x, y) -> x + d(2) to y + d(4) }
    }
    BETWEEN.matchEntire(t)?.let { m ->
        val a = namedPoint(m.groupValues[1], w, h, marks, headPx) ?: return null
        val b = namedPoint(m.groupValues[2], w, h, marks, headPx) ?: return null
        val f = m.groupValues[3].toFloatOrNull() ?: 0.5f
        return a.first + (b.first - a.first) * f to a.second + (b.second - a.second) * f
    }
    marks[t]?.let { return it[0] to it[1] }
    return canvasAnchors(w, h)[t]
}

internal fun Float.rad() = (this * PI / 180).toFloat()

/** Directions a pen can head in, as degrees (0 = right, 90 = down: the canvas's y runs down). */
val PEN_DIRECTIONS = mapOf("right" to 0f, "down_right" to 45f, "down" to 90f, "down_left" to 135f, "left" to 180f, "up_left" to 225f, "up" to 270f, "up_right" to 315f)

/**
 * One move of the pen: to a point, or [len] px along an absolute heading [dir] or one turned by [turn] degrees from
 * where the pen was heading. [bend] bows the move into an arc (bulge as a share of its length; + bulges to the right of
 * the way it goes, - to the left); [pressure] is reached at its end (null keeps the last).
 */
class PenMove(val to: Pair<Float, Float>? = null, val dir: Float? = null, val turn: Float? = null, val len: Float = 0f, val bend: Float = 0f, val pressure: Float? = null)

/** A pen line from [start] through [moves], as (x, y, pressure) samples about [step] px apart, the way a hand draws it. */
fun penPath(start: Pair<Float, Float>, moves: List<PenMove>, step: Float = 3f, pressure: Float = 1f): List<Float> {
    val out = arrayListOf(start.first, start.second, pressure)
    var (x, y) = start; var heading = 0f; var pr = pressure
    for (m in moves) {
        val end = m.to ?: run {
            heading = m.dir ?: (heading + (m.turn ?: 0f))
            (x + m.len * cos(heading.rad())) to (y + m.len * sin(heading.rad()))
        }
        val (dx, dy) = end.first - x to end.second - y
        val len = hypot(dx, dy)
        if (len < 0.01f) continue
        // the bulge's control point: off the middle, to the right (+) or left (-) of the way the pen goes
        val (qx, qy) = (x + end.first) / 2 - dy * m.bend * 2 to (y + end.second) / 2 + dx * m.bend * 2
        val n = maxOf(2, (len * (1 + abs(m.bend)) / step).toInt())
        val p0 = pr; val p1 = m.pressure ?: pr
        for (i in 1..n) {
            val t = i.toFloat() / n; val u = 1 - t
            out += u * u * x + 2 * u * t * qx + t * t * end.first; out += u * u * y + 2 * u * t * qy + t * t * end.second; out += p0 + (p1 - p0) * t
        }
        heading = (atan2(end.second - qy, end.first - qx) * 180 / PI).toFloat()
        x = end.first; y = end.second; pr = p1
    }
    return out
}
