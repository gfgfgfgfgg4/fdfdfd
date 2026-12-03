package com.vynex.editor.engine.effects

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/**
 * GPU effects that need per-pixel sampling (glitch, RGB split, VHS, blur, film grain, letterbox).
 * One GLSL program per effect id; each receives clip-local time, intensity and resolution.
 */
@UnstableApi
class ShaderEffect(
    private val effectId: String,
    private val intensity: Float,
    private val clipStartUs: Long,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        Program(FRAGMENTS.getValue(effectId), intensity, clipStartUs, useHdr)

    private class Program(
        fragment: String,
        private val intensity: Float,
        private val clipStartUs: Long,
        useHdr: Boolean,
    ) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity= */ 1) {
        private val glProgram: GlProgram = try {
            GlProgram(VERTEX, fragment)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
        private var width = 1f
        private var height = 1f

        init {
            glProgram.setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
            )
        }

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            width = inputWidth.toFloat(); height = inputHeight.toFloat()
            return Size(inputWidth, inputHeight)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                glProgram.use()
                glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, /* texUnitIndex= */ 0)
                glProgram.setFloatUniform("uTime", EffectTime.local(presentationTimeUs, clipStartUs) / 1_000_000f)
                glProgram.setFloatUniform("uIntensity", intensity)
                glProgram.setFloatsUniform("uResolution", floatArrayOf(width, height))
                glProgram.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e, presentationTimeUs)
            }
        }

        override fun release() {
            super.release()
            try { glProgram.delete() } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) }
        }
    }

    companion object {
        val HANDLED: Set<String> get() = FRAGMENTS.keys

        private const val VERTEX = """
attribute vec4 aFramePosition;
varying vec2 vUv;
void main() {
  gl_Position = aFramePosition;
  vUv = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
}"""

        private const val HEADER = """
precision mediump float;
uniform sampler2D uTexSampler;
uniform float uTime;
uniform float uIntensity;
uniform vec2 uResolution;
varying vec2 vUv;
float hash(float n) { return fract(sin(n) * 43758.5453); }
float hash2(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }
"""

        private val FRAGMENTS: Map<String, String> = mapOf(
            "rgb_split" to HEADER + """
void main() {
  float o = 0.012 * uIntensity * (0.6 + 0.4 * sin(uTime * 6.0));
  float r = texture2D(uTexSampler, vUv + vec2(o, 0.0)).r;
  vec4 c = texture2D(uTexSampler, vUv);
  float b = texture2D(uTexSampler, vUv - vec2(o, 0.0)).b;
  gl_FragColor = vec4(r, c.g, b, c.a);
}""",
            "glitch_digital" to HEADER + """
void main() {
  float t = floor(uTime * 12.0);
  float active = step(0.55, hash(t));
  float band = floor(vUv.y * 24.0);
  float shift = (hash(band + t * 7.0) - 0.5) * 0.08 * uIntensity * active;
  vec2 uv = vec2(fract(vUv.x + shift), vUv.y);
  float o = 0.01 * uIntensity * active;
  vec4 c = texture2D(uTexSampler, uv);
  float r = texture2D(uTexSampler, uv + vec2(o, 0.0)).r;
  float b = texture2D(uTexSampler, uv - vec2(o, 0.0)).b;
  gl_FragColor = vec4(r, c.g, b, c.a);
}""",
            "glitch_slice" to HEADER + """
void main() {
  float t = floor(uTime * 8.0);
  float slices = 6.0 + floor(hash(t) * 10.0);
  float id = floor(vUv.y * slices);
  float on = step(0.6, hash(id * 3.7 + t));
  vec2 uv = vec2(fract(vUv.x + (hash(id + t) - 0.5) * 0.15 * uIntensity * on), vUv.y);
  gl_FragColor = texture2D(uTexSampler, uv);
}""",
            "vhs_tape" to HEADER + """
void main() {
  vec2 uv = vUv;
  uv.x += sin(uv.y * 40.0 + uTime * 3.0) * 0.0015 * uIntensity;
  float roll = step(0.985, fract(uv.y * 0.7 - uTime * 0.15));
  uv.x += roll * 0.02 * uIntensity;
  float o = 0.004 * uIntensity;
  vec3 col = vec3(texture2D(uTexSampler, uv + vec2(o, 0.0)).r,
                  texture2D(uTexSampler, uv).g,
                  texture2D(uTexSampler, uv - vec2(o, 0.0)).b);
  float scan = 0.92 + 0.08 * sin(uv.y * uResolution.y * 1.5);
  float noise = (hash2(uv * uResolution + uTime) - 0.5) * 0.08 * uIntensity;
  col = col * scan + noise;
  col = mix(col, col * vec3(1.05, 0.95, 1.1), 0.5 * uIntensity);
  gl_FragColor = vec4(col, 1.0);
}""",
            "blur_soft" to HEADER + """
void main() {
  vec2 px = (2.0 * uIntensity) / uResolution;
  vec4 s = vec4(0.0);
  for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++)
    s += texture2D(uTexSampler, vUv + vec2(float(x), float(y)) * px);
  gl_FragColor = s / 25.0;
}""",
            "blur_dream" to HEADER + """
void main() {
  vec2 px = (4.0 * uIntensity) / uResolution;
  vec4 base = texture2D(uTexSampler, vUv);
  vec4 s = vec4(0.0);
  for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++)
    s += texture2D(uTexSampler, vUv + vec2(float(x), float(y)) * px);
  s /= 25.0;
  gl_FragColor = vec4(max(base.rgb, s.rgb * 1.08), base.a);
}""",
            "blur_radial" to HEADER + """
void main() {
  vec2 dir = vUv - 0.5;
  float strength = 0.09 * uIntensity;
  vec4 acc = vec4(0.0);
  for (int i = 0; i < 12; i++) {
    float t = float(i) / 11.0;
    acc += texture2D(uTexSampler, vUv - dir * strength * t);
  }
  gl_FragColor = acc / 12.0;
}""",
            "glow" to HEADER + """
void main() {
  vec4 base = texture2D(uTexSampler, vUv);
  vec2 px = 6.0 / uResolution;
  vec3 bloom = vec3(0.0);
  for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) {
    vec3 c = texture2D(uTexSampler, vUv + vec2(float(x), float(y)) * px).rgb;
    float l = dot(c, vec3(0.2126, 0.7152, 0.0722));
    bloom += c * smoothstep(0.55, 1.0, l);
  }
  bloom /= 25.0;
  gl_FragColor = vec4(base.rgb + bloom * 1.6 * uIntensity, base.a);
}""",
            "retro_film" to HEADER + """
void main() {
  vec4 c = texture2D(uTexSampler, vUv);
  float grain = (hash2(vUv * uResolution + fract(uTime) * 100.0) - 0.5) * 0.12 * uIntensity;
  vec2 d = vUv - 0.5;
  float vig = 1.0 - dot(d, d) * 1.2 * uIntensity;
  float flicker = 1.0 + (hash(floor(uTime * 24.0)) - 0.5) * 0.06 * uIntensity;
  gl_FragColor = vec4((c.rgb + grain) * vig * flicker, c.a);
}""",
            "cine_letterbox" to HEADER + """
void main() {
  vec4 c = texture2D(uTexSampler, vUv);
  float bar = 0.12 * uIntensity;
  float inside = step(bar, vUv.y) * step(vUv.y, 1.0 - bar);
  gl_FragColor = vec4(c.rgb * inside, c.a);
}""",
        )
    }
}
