package app.muse.app.ui

import androidx.compose.ui.geometry.Offset
import app.muse.core.NODE
import app.muse.core.Stroke
import app.muse.core.moveHandle
import app.muse.core.moveNode
import kotlin.math.hypot

/** What a touch on a vector path grabbed: point [index] itself ("node") or its "in" / "out" handle. */
data class PathHit(val kind: String, val index: Int)

/** Points win over handles, so a corner (its handles sit on the point) moves as a point. */
fun hitPath(nodes: List<Float>, at: Offset, reach: Float): PathHit? {
    fun near(i: Int, k: Int) = hypot(nodes[i * NODE + k] - at.x, nodes[i * NODE + k + 1] - at.y) <= reach
    val n = nodes.size / NODE
    (0 until n).firstOrNull { near(it, 0) }?.let { return PathHit("node", it) }
    (0 until n).forEach { i -> if (near(i, 4)) return PathHit("out", i); if (near(i, 2)) return PathHit("in", i) }
    return null
}

/** The line drawn closest to [at], if one passes within [reach]. Fills and erase marks are not paths. */
fun nearestStroke(strokes: List<Stroke>, at: Offset, reach: Float): Stroke? = strokes.filter { !it.erase && it.nodes != null }
    .map { s -> s to s.points.chunked(3).minOf { hypot(it[0] - at.x, it[1] - at.y) } - s.size / 2 }
    .filter { it.second <= reach }.minByOrNull { it.second }?.first

/** [nodes] with [hit] dragged from [from] to [to], as drawing_edit_path will make them. */
fun dragged(nodes: List<Float>, hit: PathHit, from: Offset, to: Offset) =
    if (hit.kind == "node") moveNode(nodes, hit.index, to.x - from.x, to.y - from.y)
    else moveHandle(nodes, hit.index, hit.kind == "out", to.x, to.y)
