package app.muse.core

import kotlinx.serialization.Serializable

/**
 * How pen input turns into stroke pressure, and how touch is treated. [curve]: x, y pairs in 0..1 from the pen's raw
 * pressure to the stroke's (empty = straight). [tilt] 0..1: a tilted pen (where the device reports tilt) presses wider,
 * like shading with the side of a pencil. [palmRejection]: once a pen has been used, fingers only move and zoom the
 * canvas. [offsetX]/[offsetY]: finger drawing lands this many dp away from the finger, so the line is not under it.
 */
@Serializable
data class StylusConfig(
    val curve: List<Float> = emptyList(),
    val minPressure: Float = 0.05f,
    val tilt: Float = 0f,
    val palmRejection: Boolean = false,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
) {
    @kotlinx.serialization.Transient private val table = curveTable(curve)

    /** The stroke pressure for a raw pen [pressure] (0..1) at [tiltRad] from upright (0 = upright or unknown). */
    fun pressure(pressure: Float, tiltRad: Float = 0f): Float {
        val p = table[(pressure.coerceIn(0f, 1f) * 255).toInt()] / 255f
        val tilted = p * (1 + tilt * (tiltRad / (Math.PI.toFloat() / 2)).coerceIn(0f, 1f))
        return tilted.coerceIn(minPressure.coerceIn(0.05f, 1f), 1f)
    }

    companion object {
        val SOFT = listOf(0f, 0f, 0.5f, 0.75f, 1f, 1f)
        val FIRM = listOf(0f, 0f, 0.5f, 0.25f, 1f, 1f)
    }
}
