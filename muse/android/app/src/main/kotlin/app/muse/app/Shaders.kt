package app.muse.app

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GaussianBlur
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import app.muse.core.*

/*
 * The export's side of the effect stack and the overlapping transitions: the same formulas as core's applyFx and
 * transitionLooks, as fragment shaders over one frame. vUv is the frame with y up; the formulas use y down (v = 1 - vUv.y).
 * Colours stay straight (not premultiplied), as Media3 passes them between effects and to the compositor.
 */

private const val VERTEX = """
attribute vec4 aFramePosition;
varying vec2 vUv;
void main() { gl_Position = aFramePosition; vUv = aFramePosition.xy * 0.5 + 0.5; }
"""

private const val HEAD = """
precision highp float;
uniform sampler2D uTex;
uniform vec2 uSize;
uniform float uAmount;
varying vec2 vUv;
vec4 at(vec2 uv) { return texture2D(uTex, clamp(uv, 0.0, 1.0)); }
"""

private const val SHARPEN = HEAD + """
uniform float uRadius;
void main() {
  vec2 d = uRadius / uSize;
  vec4 c = at(vUv);
  vec3 n = (at(vUv - vec2(d.x, 0.0)).rgb + at(vUv + vec2(d.x, 0.0)).rgb + at(vUv - vec2(0.0, d.y)).rgb + at(vUv + vec2(0.0, d.y)).rgb) / 4.0;
  gl_FragColor = vec4(clamp(c.rgb + uAmount * 2.0 * (c.rgb - n), 0.0, 1.0), c.a);
}
"""

private const val GLOW = HEAD + """
uniform float uRadius;
void main() {
  vec4 c = at(vUv);
  vec3 g = vec3(0.0);
  for (int i = 0; i < 16; i++) {
    float r = mod(float(i), 2.0) < 0.5 ? 1.0 : 0.5;
    float a = float(i) * 3.14159265 / 8.0;
    // y down in the formula: a positive tap goes down the picture, which is -y here
    g += at(vUv + vec2(cos(a), -sin(a)) * r * uRadius / uSize).rgb;
  }
  g = g / 16.0 * uAmount;
  gl_FragColor = vec4(1.0 - (1.0 - c.rgb) * (1.0 - g), c.a);
}
"""

private const val VIGNETTE = HEAD + """
void main() {
  vec4 c = at(vUv);
  float d = length((vec2(vUv.x, 1.0 - vUv.y) - 0.5) * 2.0) / 1.4142135;
  float t = clamp((d - 0.35) / 0.6, 0.0, 1.0);
  gl_FragColor = vec4(c.rgb * (1.0 - uAmount * t * t * (3.0 - 2.0 * t)), c.a);
}
"""

private const val GLITCH = HEAD + """
uniform float uSplit;
uniform vec3 uB0;
uniform vec3 uB1;
uniform vec3 uB2;
float band(vec3 b, float v) { return (v >= b.x && v < b.y) ? b.z : 0.0; }
void main() {
  float v = 1.0 - vUv.y;
  float shift = band(uB0, v) + band(uB1, v) + band(uB2, v);
  float x = vUv.x - shift;
  vec4 mid = at(vec2(x, vUv.y));
  gl_FragColor = vec4(at(vec2(x + uSplit, vUv.y)).r, mid.g, at(vec2(x - uSplit, vUv.y)).b, mid.a);
}
"""

private const val TRANSITION = HEAD + """
uniform vec2 uMove;
uniform float uScale;
uniform float uAlpha;
uniform vec4 uClip;
void main() {
  vec2 s = vec2(vUv.x, 1.0 - vUv.y);
  vec2 q = (s - uMove - 0.5) / uScale + 0.5;
  if (s.x < uClip.x || s.x > uClip.z || s.y < uClip.y || s.y > uClip.w || q.x < 0.0 || q.x > 1.0 || q.y < 0.0 || q.y > 1.0) { gl_FragColor = vec4(0.0); return; }
  vec4 c = texture2D(uTex, vec2(q.x, 1.0 - q.y));
  gl_FragColor = vec4(c.rgb, c.a * uAlpha);
}
"""

/** A one-pass fragment shader effect; [uniforms] sets its inputs for each frame from its time (timeline µs). */
@UnstableApi
private class ShaderEffect(private val fragment: String, private val amount: Float, private val uniforms: (GlProgram, Long) -> Unit) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = object : BaseGlShaderProgram(false, 1) {
        private val program = try {
            GlProgram(VERTEX, fragment).apply { setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE) }
        } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) }
        private var size = floatArrayOf(1f, 1f)

        override fun configure(inputWidth: Int, inputHeight: Int): Size { size = floatArrayOf(inputWidth.toFloat(), inputHeight.toFloat()); return Size(inputWidth, inputHeight) }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                program.use()
                program.setSamplerTexIdUniform("uTex", inputTexId, 0)
                // unused uniforms are compiled away, so every one is set only if present
                program.setFloatsUniformIfPresent("uSize", size)
                program.setFloatsUniformIfPresent("uAmount", floatArrayOf(amount))
                uniforms(program, presentationTimeUs)
                program.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e, presentationTimeUs) }
        }

        override fun release() { super.release(); try { program.delete() } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) } }
    }
}

private fun GlProgram.set(name: String, vararg v: Float) = setFloatsUniformIfPresent(name, v)

/** A clip's or layer's effect stack for a frame of [w]×[h] (the clip's output, or the layer's box). */
@UnstableApi
internal fun fxEffects(fx: List<Fx>, w: Int, h: Int): List<GlEffect> = fx.active().map { f ->
    val short = minOf(w, h)
    when (f.type) {
        // two box passes (the preview's blur) spread like a Gaussian of about 0.82 × the radius
        "blur" -> GaussianBlur(maxOf(0.5f, 0.82f * fxRadius("blur", f.amount, short)))
        "sharpen" -> ShaderEffect(SHARPEN, f.amount) { p, _ -> p.set("uRadius", fxRadius("sharpen", f.amount, short)) }
        "glow" -> ShaderEffect(GLOW, f.amount) { p, _ -> p.set("uRadius", fxRadius("glow", f.amount, short)) }
        "vignette" -> ShaderEffect(VIGNETTE, f.amount) { _, _ -> }
        else -> ShaderEffect(GLITCH, f.amount) { p, us ->
            val g = glitchLook(f.amount, us / 1000)
            p.set("uSplit", g[0])
            for (b in 0 until 3) p.set("uB$b", g[1 + b * 3], g[2 + b * 3], g[3 + b * 3])
        }
    }
}

/** Clip [i]'s side of the transitions into and out of it, on its export track ([onTop]: the track drawn over the other). */
@UnstableApi
internal fun transitionEffect(p: VideoProject, i: Int, onTop: Boolean): GlEffect = ShaderEffect(TRANSITION, 1f) { prog, us ->
    val look = p.clipLookAt(i, us / 1000, onTop)
    prog.set("uMove", look.dx, look.dy)
    prog.set("uScale", look.scale)
    prog.set("uAlpha", look.alpha)
    val c = look.clip ?: listOf(0f, 0f, 1f, 1f)
    prog.set("uClip", c[0], c[1], c[2], c[3])
}
