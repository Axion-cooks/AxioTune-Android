package com.axiotune.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Battery-optimized OpenGL ES 2.0 port of AxioTune Desktop's Kawarp shader (`AxioShaderEngine`):
 * - Pre-blurred 128x128 artwork textures crossfaded smoothly on track change
 * - Low-resolution offscreen-scaled GL backbuffer (~192x340 -> ~65K pixels/frame) upscaled cleanly by hardware
 * - Simplex 2D 2-octave domain warping + subtle vignette, saturation (1.16) & dithering (0.008)
 * - Runs strictly on the Player page; automatically pauses GL rendering when minimized or backgrounded.
 */
@Composable
fun KawarpShaderBackdrop(
    textureBitmap: Bitmap?,
    isPlaying: Boolean,
    activeOnScreen: Boolean,
    brightness: Float,
    modifier: Modifier = Modifier,
    onFirstFrame: () -> Unit = {},
    onSurfaceReset: () -> Unit = {}
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var renderer by remember { mutableStateOf<KawarpRenderer?>(null) }
    var glView by remember { mutableStateOf<GLSurfaceView?>(null) }
    var isAppResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isAppResumed = when (event) {
                Lifecycle.Event.ON_RESUME -> true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> false
                else -> isAppResumed
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(textureBitmap, renderer) {
        if (textureBitmap != null) {
            renderer?.setTargetBitmap(textureBitmap)
        }
    }

    LaunchedEffect(isPlaying, brightness, renderer) {
        renderer?.updateParams(
            playing = isPlaying,
            brightnessScale = (brightness / 0.55f).coerceIn(0.45f, 1.55f)
        )
    }

    val latestOnFirstFrame by androidx.compose.runtime.rememberUpdatedState(onFirstFrame)
    val latestOnSurfaceReset by androidx.compose.runtime.rememberUpdatedState(onSurfaceReset)

    val shouldRender = activeOnScreen && isAppResumed
    LaunchedEffect(shouldRender, glView) {
        val v = glView ?: return@LaunchedEffect
        if (shouldRender) {
            v.visibility = View.VISIBLE
            v.onResume()
            v.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            v.requestRender()
            // Re-queue latest artwork in case EGL surface was torn down while backgrounded
            textureBitmap?.takeIf { !it.isRecycled }?.let { renderer?.setTargetBitmap(it) }
        } else {
            renderer?.resetFirstFrameFlag()
            latestOnSurfaceReset()
            v.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
            v.onPause()
            v.visibility = View.INVISIBLE
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val r = renderer
            val v = glView
            r?.markDisposed()
            // Run GL cleanup while GL thread is alive (before onPause)
            v?.queueEvent { r?.releaseGl() }
            v?.postDelayed({ v.onPause() }, 50L)
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx: Context ->
            val mainHandler = Handler(Looper.getMainLooper())
            val r = KawarpRenderer(
                onFirstFrame = { mainHandler.post { latestOnFirstFrame() } },
                onSurfaceLost = { mainHandler.post { latestOnSurfaceReset() } }
            )
            renderer = r
            GLSurfaceView(ctx).apply {
                setEGLContextClientVersion(2)
                setEGLConfigChooser(8, 8, 8, 8, 0, 0)
                preserveEGLContextOnPause = true
                holder.setFormat(PixelFormat.TRANSLUCENT)
                // Smooth 360x640 GL backbuffer eliminates pixelation/banding while staying fast
                holder.setFixedSize(360, 640)
                setRenderer(r)
                renderMode = if (shouldRender) GLSurfaceView.RENDERMODE_CONTINUOUSLY else GLSurfaceView.RENDERMODE_WHEN_DIRTY
                glView = this
                textureBitmap?.let { r.setTargetBitmap(it) }
                r.updateParams(isPlaying, (brightness / 0.55f).coerceIn(0.45f, 1.55f))
            }
        }
    )
}

private class KawarpRenderer(
    private val onFirstFrame: () -> Unit,
    private val onSurfaceLost: () -> Unit
) : GLSurfaceView.Renderer {

    private var program = 0
    private var aPos = 0
    private var aUv = 0
    private var uTexPrev = 0
    private var uTexNext = 0
    private var uBlend = 0
    private var uTime = 0
    private var uWarp = 0
    private var uSat = 0
    private var uBright = 0
    private var uRes = 0

    private var texPrev = 0
    private var texNext = 0
    private var hasPrev = false
    private var hasNext = false
    private var notifiedFirst = false

    private val pendingBitmap = AtomicReference<Bitmap?>(null)
    @Volatile private var lastBitmap: Bitmap? = null
    @Volatile private var targetPlaying = true
    @Volatile private var targetBrightness = 1.0f
    @Volatile private var disposed = false

    private var lastNs = 0L
    private var simTime = 0f
    private var animSpeed = 0.72f
    private var warpIntensity = 0.85f
    private var blendStartNs = 0L
    private var viewW = 360f
    private var viewH = 640f

    private val quadBuf: FloatBuffer = ByteBuffer
        .allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
        .apply { position(0) }

    private val uvBuf: FloatBuffer = ByteBuffer
        .allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .put(floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f))
        .apply { position(0) }

    fun setTargetBitmap(bmp: Bitmap) {
        lastBitmap = bmp
        pendingBitmap.set(bmp)
    }

    fun updateParams(playing: Boolean, brightnessScale: Float) {
        targetPlaying = playing
        targetBrightness = brightnessScale
    }

    fun markDisposed() {
        disposed = true
    }

    fun resetFirstFrameFlag() {
        notifiedFirst = false
    }

    fun releaseGl() {
        if (texPrev != 0 || texNext != 0) {
            GLES20.glDeleteTextures(2, intArrayOf(texPrev, texNext), 0)
            texPrev = 0
            texNext = 0
        }
        if (program != 0) {
            GLES20.glDeleteProgram(program)
            program = 0
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, VERT_SHADER)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAG_SHADER)
        if (vs == 0 || fs == 0) {
            if (vs != 0) GLES20.glDeleteShader(vs)
            if (fs != 0) GLES20.glDeleteShader(fs)
            program = 0
            return
        }
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vs)
        GLES20.glAttachShader(p, fs)
        GLES20.glLinkProgram(p)
        val linked = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, linked, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (linked[0] == 0) {
            GLES20.glDeleteProgram(p)
            program = 0
            return
        }
        program = p
        aPos = GLES20.glGetAttribLocation(program, "a_pos")
        aUv = GLES20.glGetAttribLocation(program, "a_uv")
        uTexPrev = GLES20.glGetUniformLocation(program, "u_texPrev")
        uTexNext = GLES20.glGetUniformLocation(program, "u_texNext")
        uBlend = GLES20.glGetUniformLocation(program, "u_blend")
        uTime = GLES20.glGetUniformLocation(program, "u_time")
        uWarp = GLES20.glGetUniformLocation(program, "u_warp")
        uSat = GLES20.glGetUniformLocation(program, "u_saturation")
        uBright = GLES20.glGetUniformLocation(program, "u_brightness")
        uRes = GLES20.glGetUniformLocation(program, "u_resolution")

        val ids = IntArray(2)
        GLES20.glGenTextures(2, ids, 0)
        texPrev = ids[0]
        texNext = ids[1]
        for (id in ids) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        }
        hasPrev = false
        hasNext = false
        notifiedFirst = false
        blendStartNs = 0L
        lastNs = System.nanoTime()
        // Keep mesh Canvas visible until recreated EGL context uploads artwork & renders frame 1
        onSurfaceLost()
        lastBitmap?.takeIf { !it.isRecycled }?.let { pendingBitmap.set(it) }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewW = width.coerceAtLeast(1).toFloat()
        viewH = height.coerceAtLeast(1).toFloat()
        GLES20.glViewport(0, 0, width.coerceAtLeast(1), height.coerceAtLeast(1))
    }

    override fun onDrawFrame(gl: GL10?) {
        if (disposed || program == 0) return

        val now = System.nanoTime()
        val dt = ((now - lastNs).coerceIn(0L, 100_000_000L)) / 1_000_000_000f
        lastNs = now

        val incoming = pendingBitmap.getAndSet(null)
        if (incoming != null && !incoming.isRecycled) {
            if (!hasNext) {
                uploadTex(texPrev, incoming)
                uploadTex(texNext, incoming)
                hasPrev = true
                hasNext = true
                blendStartNs = 0L
            } else {
                val tmp = texPrev
                texPrev = texNext
                texNext = tmp
                uploadTex(texNext, incoming)
                blendStartNs = now
            }
        }

        if (!hasNext) {
            // Transparent clear so fallback mesh Canvas underneath shows cleanly with zero black flash
            GLES20.glClearColor(0f, 0f, 0f, 0f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            return
        }

        // Smooth speed & beat warp easing matching AxioShaderEngine
        val desiredSpeed = if (targetPlaying) 0.72f else 0.16f
        val desiredWarp = if (targetPlaying) 0.96f else 0.88f
        animSpeed += (desiredSpeed - animSpeed) * 0.06f
        warpIntensity += (desiredWarp - warpIntensity) * 0.06f
        simTime += dt * animSpeed

        val blend = if (blendStartNs > 0L) {
            val raw = ((now - blendStartNs) / 650_000_000f).coerceIn(0f, 1f)
            if (raw >= 1f) {
                blendStartNs = 0L
                1f
            } else {
                0.5f - 0.5f * kotlin.math.cos(raw * Math.PI).toFloat()
            }
        } else 1f

        GLES20.glUseProgram(program)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, quadBuf)
        GLES20.glEnableVertexAttribArray(aUv)
        GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 0, uvBuf)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texPrev)
        GLES20.glUniform1i(uTexPrev, 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texNext)
        GLES20.glUniform1i(uTexNext, 1)

        GLES20.glUniform1f(uBlend, blend)
        GLES20.glUniform1f(uTime, simTime)
        GLES20.glUniform1f(uWarp, warpIntensity)
        GLES20.glUniform1f(uSat, 1.16f)
        GLES20.glUniform1f(uBright, 0.76f * targetBrightness)
        GLES20.glUniform2f(uRes, viewW, viewH)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        if (!notifiedFirst) {
            notifiedFirst = true
            onFirstFrame()
        }
    }

    private fun uploadTex(texId: Int, bmp: Bitmap) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
    }

    private fun compileShader(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        if (s == 0) return 0
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            GLES20.glDeleteShader(s)
            return 0
        }
        return s
    }

    companion object {
        private const val VERT_SHADER = """
            attribute vec2 a_pos;
            attribute vec2 a_uv;
            varying vec2 v_uv;
            void main() {
                gl_Position = vec4(a_pos, 0.0, 1.0);
                v_uv = a_uv;
            }
        """

        // Exact Simplex 2D fluid domain warp + saturation + vignette + dithering from AxioTune Kawarp
        // highp prevents mediump (65504) overflow in snoise permute() that causes blocky artifacts on mobile GPUs
        private const val FRAG_SHADER = """
            precision highp float;
            uniform sampler2D u_texPrev;
            uniform sampler2D u_texNext;
            uniform float u_blend;
            uniform float u_time;
            uniform float u_warp;
            uniform float u_saturation;
            uniform float u_brightness;
            uniform vec2 u_resolution;
            varying vec2 v_uv;

            vec3 mod289_3(vec3 x) { return x - floor(x * (1.0 / 289.0)) * 289.0; }
            vec2 mod289_2(vec2 x) { return x - floor(x * (1.0 / 289.0)) * 289.0; }
            vec3 permute(vec3 x) { return mod289_3(((x * 34.0) + 1.0) * x); }

            float snoise(vec2 v) {
                const vec4 C = vec4(0.211324865405187, 0.366025403784439, -0.577350269189626, 0.024390243902439);
                vec2 i = floor(v + dot(v, C.yy));
                vec2 x0 = v - i + dot(i, C.xx);
                vec2 i1 = (x0.x > x0.y) ? vec2(1.0, 0.0) : vec2(0.0, 1.0);
                vec4 x12 = x0.xyxy + C.xxzz;
                x12.xy -= i1;
                i = mod289_2(i);
                vec3 p = permute(permute(i.y + vec3(0.0, i1.y, 1.0)) + i.x + vec3(0.0, i1.x, 1.0));
                vec3 m = max(0.5 - vec3(dot(x0, x0), dot(x12.xy, x12.xy), dot(x12.zw, x12.zw)), 0.0);
                m = m * m;
                m = m * m;
                vec3 x = 2.0 * fract(p * C.www) - 1.0;
                vec3 h = abs(x) - 0.5;
                vec3 ox = floor(x + 0.5);
                vec3 a0 = x - ox;
                m *= 1.79284291400159 - 0.85373472095314 * (a0 * a0 + h * h);
                vec3 g;
                g.x = a0.x * x0.x + h.x * x0.y;
                g.yz = a0.yz * x12.xz + h.yz * x12.yw;
                return 130.0 * dot(m, g);
            }

            float hash(vec3 p) {
                p = fract(p * 0.1031);
                p += dot(p, p.zyx + 31.32);
                return fract((p.x + p.y) * p.z);
            }

            void main() {
                vec2 uv = v_uv;
                float t = u_time * 0.05;
                vec2 center = uv - 0.5;
                float centerWeight = 1.0 - smoothstep(0.0, 0.72, length(center));

                float n1 = snoise(uv * 0.35 + vec2(t, t * 0.7));
                float n2 = snoise(uv * 0.35 + vec2(-t * 0.8, t * 0.5) + vec2(50.0, 50.0));
                float n3 = snoise(uv * 0.9 + vec2(t * 1.2, -t) + vec2(100.0, 0.0));
                float n4 = snoise(uv * 0.9 + vec2(-t, t * 1.1) + vec2(0.0, 100.0));

                vec2 warp = vec2(n1 * 0.65 + n3 * 0.35, n2 * 0.65 + n4 * 0.35) * centerWeight;
                vec2 warpedUv = clamp(uv + warp * u_warp, 0.0, 1.0);

                vec4 cPrev = texture2D(u_texPrev, warpedUv);
                vec4 cNext = texture2D(u_texNext, warpedUv);
                vec3 rgb = mix(cPrev.rgb, cNext.rgb, u_blend);

                // Subtle bottom-weighted contrast floor + Kawarp vignette & saturation
                float vignette = 1.0 - dot(center, center) * 0.30;
                rgb *= vignette * u_brightness;

                float gray = dot(rgb, vec3(0.299, 0.587, 0.114));
                rgb = mix(vec3(gray), rgb, u_saturation);

                vec2 pixelPos = floor(uv * u_resolution);
                rgb += (hash(vec3(pixelPos, floor(u_time * 30.0))) - 0.5) * 0.004;

                gl_FragColor = vec4(clamp(rgb, 0.0, 1.0), 1.0);
            }
        """
    }
}
