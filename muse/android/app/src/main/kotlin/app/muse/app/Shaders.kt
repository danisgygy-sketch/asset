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

// the same formulas as core's keyPixel (straight colours, 0-1)
private const val KEY = HEAD + """
uniform float uLuma;
uniform vec3 uKey;
uniform vec4 uParams; // similarity, softness, spill, threshold
uniform float uInvert;
void main() {
  vec4 c = at(vUv);
  float y = dot(c.rgb, vec3(0.299, 0.587, 0.114));
  vec2 cc = vec2((c.b - y) * 0.564, (c.r - y) * 0.713);
  float keep;
  if (uLuma > 0.5) {
    keep = smoothstep(uParams.w - uParams.y / 2.0, uParams.w + uParams.y / 2.0 + 0.0001, y);
    if (uInvert > 0.5) keep = 1.0 - keep;
  } else {
    float ky = dot(uKey, vec3(0.299, 0.587, 0.114));
    vec2 kc = vec2((uKey.b - ky) * 0.564, (uKey.r - ky) * 0.713);
    float th = uParams.x * 0.5;
    keep = smoothstep(th, th + uParams.y * 0.5 + 0.0001, length(cc - kc));
    float len = length(kc);
    if (len > 0.0001) { vec2 u = kc / len; float p = dot(cc, u); if (p > 0.0) cc -= u * p * uParams.z; }
  }
  float r = y + cc.y / 0.713;
  float b = y + cc.x / 0.564;
  float g = (y - 0.299 * r - 0.114 * b) / 0.587;
  gl_FragColor = vec4(clamp(vec3(r, g, b), 0.0, 1.0), c.a * keep);
}
"""

// the same formulas as core's maskAlpha: a rectangle or ellipse in the frame, feathered, maybe inverted
private const val MASK = HEAD + """
uniform vec4 uBox; // x, y, width, height as fractions of the frame
uniform float uEllipse;
uniform float uFeather;
uniform float uInvert;
void main() {
  vec4 c = at(vUv);
  vec2 p = vec2(vUv.x, 1.0 - vUv.y) * uSize;
  vec2 h = max(vec2(0.5), uBox.zw * uSize / 2.0);
  vec2 d2 = p - (uBox.xy * uSize + h);
  float d;
  if (uEllipse > 0.5) d = (length(d2 / h) - 1.0) * min(h.x, h.y);
  else { vec2 q = abs(d2) - h; d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0); }
  float f = uFeather * min(uSize.x, uSize.y);
  float keep = f < 1.0 ? clamp(0.5 - d, 0.0, 1.0) : 1.0 - smoothstep(-f / 2.0, f / 2.0, d);
  if (uInvert > 0.5) keep = 1.0 - keep;
  gl_FragColor = vec4(c.rgb, c.a * keep);
}
"""

// a track matte: the picture keeps what the matte (a frame-sized alpha texture, top row first) lets through where it sits
private const val MATTE = HEAD + """
uniform sampler2D uMatte;
uniform vec4 uBox; // where this picture sits in the frame: x, y, width, height as fractions (y down)
void main() {
  vec4 c = at(vUv);
  vec2 f = uBox.xy + vec2(vUv.x, 1.0 - vUv.y) * uBox.zw;
  float a = (f.x < 0.0 || f.x > 1.0 || f.y < 0.0 || f.y > 1.0) ? 0.0 : texture2D(uMatte, f).a;
  gl_FragColor = vec4(c.rgb, c.a * a);
}
"""

/**
 * Track matte [m] of a clip or video layer of [p]: the matte layer is drawn by the renderer each time it changes (as the
 * overlays are) and read as a texture. [box] gives where the picture sits in the frame at a time (µs), as fractions.
 */
@UnstableApi
internal fun matteEffect(renderer: Renderer, p: VideoProject, m: Mask, featherBase: Float, box: (Long) -> FloatArray): GlEffect {
    var tex = -1
    var shownKey: Any? = null
    return ShaderEffect(MATTE, 1f, release = { if (tex >= 0) GlUtil.deleteTexture(tex) }) { prog, us ->
        val ms = us / 1000
        val key = renderer.overlaysAt(p, ms).firstOrNull { it.id == m.source }
        if (tex < 0 || key != shownKey) {
            val bmp = renderer.matteMask(p, m, ms, 1024, featherBase)
            if (tex < 0) tex = GlUtil.createTexture(bmp) else GlUtil.setTexture(tex, bmp)
            bmp.recycle()
            shownKey = key
        }
        prog.setSamplerTexIdUniform("uMatte", tex, 1)
        box(us).let { b -> prog.set("uBox", b[0], b[1], b[2], b[3]) }
    }
}

/** A clip's or video layer's background key as a shader, or null. */
@UnstableApi
internal fun keyEffect(k: Key?): GlEffect? = k?.let {
    val argb = colorToArgb(it.color)
    ShaderEffect(KEY, 1f) { p, _ ->
        p.set("uLuma", if (it.type == "luma") 1f else 0f)
        p.set("uKey", (argb shr 16 and 255) / 255f, (argb shr 8 and 255) / 255f, (argb and 255) / 255f)
        p.set("uParams", it.similarity, it.softness, it.spill, it.threshold)
        p.set("uInvert", if (it.invert) 1f else 0f)
    }
}

/** A shape mask over the whole frame it is given, or null (track mattes are drawn by the renderer, not here). */
@UnstableApi
internal fun maskEffect(m: Mask?): GlEffect? = m?.takeIf { it.source == null && (it.shape == "rect" || it.shape == "ellipse") }?.let {
    ShaderEffect(MASK, 1f) { p, _ ->
        p.set("uBox", it.x, it.y, it.width, it.height)
        p.set("uEllipse", if (it.shape == "ellipse") 1f else 0f)
        p.set("uFeather", it.feather)
        p.set("uInvert", if (it.invert) 1f else 0f)
    }
}

/** A one-pass fragment shader effect; [uniforms] sets its inputs for each frame from its time (timeline µs). */
@UnstableApi
private class ShaderEffect(private val fragment: String, private val amount: Float, private val release: () -> Unit = {}, private val uniforms: (GlProgram, Long) -> Unit) : GlEffect {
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

        override fun release() { super.release(); try { program.delete(); this@ShaderEffect.release() } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) } }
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
