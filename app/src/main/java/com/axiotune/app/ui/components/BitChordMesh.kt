package com.axiotune.app.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.core.graphics.scale
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * BitChord ArtworkMesh + Desktop Kawarp Backdrop:
 * - Instant 32x32 6x6 mesh & 128x128 8-pass Kawase-blurred Bitmap cached off UI thread
 * - Strictly on Player page when ambientBlur & animations are enabled: runs hardware OpenGL ES 2.0
 *   Kawarp Simplex domain-warp shader over the pre-blurred texture, pausing automatically when minimized.
 */
object BitChordBackdropCache {
    private val meshCache = LinkedHashMap<String, ImageBitmap>(24, 0.75f, true)
    private val blurCache = LinkedHashMap<String, ImageBitmap>(24, 0.75f, true)
    private val shaderCache = LinkedHashMap<String, Bitmap>(24, 0.75f, true)
    private val urlLocks = ConcurrentHashMap<String, Mutex>()

    fun meshOf(url: String): ImageBitmap? = synchronized(meshCache) { meshCache[url] }
    fun blurOf(url: String): ImageBitmap? = synchronized(blurCache) { blurCache[url] }
    fun shaderOf(url: String): Bitmap? = synchronized(shaderCache) { shaderCache[url] }

    suspend fun load(context: android.content.Context, url: String): Triple<ImageBitmap?, ImageBitmap?, Bitmap?> {
        if (url.isBlank()) return Triple(null, null, null)
        if (urlLocks.size > 64) {
            val staleKeys = urlLocks.keys.take(urlLocks.size - 32)
            staleKeys.forEach { k -> if (urlLocks[k]?.isLocked == false) urlLocks.remove(k) }
        }
        val lock = urlLocks.getOrPut(url) { Mutex() }
        return lock.withLock {
            val m = meshOf(url)
            val b = blurOf(url)
            val s = shaderOf(url)
            if (m != null && b != null && s != null) return@withLock Triple(m, b, s)

            val bmp = withContext(Dispatchers.IO) {
                runCatching {
                    val req = ImageRequest.Builder(context)
                        .data(url)
                        .size(256)
                        .allowHardware(false)
                        .build()
                    val res = Coil.imageLoader(context).execute(req)
                    ((res as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
                }.getOrNull()
            } ?: return@withLock Triple(null, null, null)

            withContext(Dispatchers.Default) {
                val mesh = buildMeshBitmap(bmp, url.hashCode()).also {
                    synchronized(meshCache) {
                        meshCache[url] = it
                        if (meshCache.size > 24) meshCache.remove(meshCache.keys.first())
                    }
                }
                val shaderBmp = buildKawarpTextureBitmap(bmp).also {
                    synchronized(shaderCache) {
                        shaderCache[url] = it
                        if (shaderCache.size > 24) shaderCache.remove(shaderCache.keys.first())
                    }
                }
                val blur = buildBlurredCoverBitmap(bmp).also {
                    synchronized(blurCache) {
                        blurCache[url] = it
                        if (blurCache.size > 24) blurCache.remove(blurCache.keys.first())
                    }
                }
                Triple(mesh, blur, shaderBmp)
            }
        }
    }
}

@Composable
fun BitChordAmbientBackdrop(
    coverUrl: String,
    showFullBlur: Boolean,
    brightness: Float,
    isPlaying: Boolean = true,
    activeOnScreen: Boolean = true,
    enableFluidShader: Boolean = true,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var bundle by remember(coverUrl) {
        mutableStateOf(
            Triple(
                BitChordBackdropCache.meshOf(coverUrl),
                BitChordBackdropCache.blurOf(coverUrl),
                BitChordBackdropCache.shaderOf(coverUrl)
            )
        )
    }
    LaunchedEffect(coverUrl) {
        bundle = BitChordBackdropCache.load(context, coverUrl)
    }

    val mesh = bundle.first
    val blur = bundle.second
    val shaderBmp = bundle.third
    var glReady by remember { mutableStateOf(false) }

    androidx.compose.foundation.layout.Box(modifier = modifier.fillMaxSize().background(Color(0xFF0A0A0D))) {
        // Instant paint mesh layer prevents any single black frame while GL initializes
        Crossfade(
            targetState = mesh,
            animationSpec = tween(640, easing = FastOutSlowInEasing),
            label = "bcMeshCross"
        ) { img ->
            if (img != null) {
                Canvas(Modifier.fillMaxSize()) {
                    drawImage(
                        image = img,
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                        alpha = (0.85f * brightness / 0.55f).coerceIn(0.35f, 0.95f),
                        filterQuality = FilterQuality.High
                    )
                }
            }
        }

        // Player-only optimized desktop Kawarp fluid shader
        if (enableFluidShader) {
            val shaderAlpha by androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (glReady && shaderBmp != null) (if (showFullBlur) 0.78f else 0.96f) else 0f,
                animationSpec = tween(380),
                label = "glFade"
            )
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = shaderAlpha }
            ) {
                KawarpShaderBackdrop(
                    textureBitmap = shaderBmp,
                    isPlaying = isPlaying,
                    activeOnScreen = activeOnScreen,
                    brightness = brightness,
                    modifier = Modifier.fillMaxSize(),
                    onFirstFrame = { glReady = true },
                    onSurfaceReset = { glReady = false }
                )
            }
        }

        Crossfade(
            targetState = if (showFullBlur && (!enableFluidShader || !glReady)) blur else null,
            animationSpec = tween(360, easing = FastOutSlowInEasing),
            label = "bcBlurCross"
        ) { img ->
            if (img != null) {
                Canvas(Modifier.fillMaxSize()) {
                    val scale = maxOf(size.width / img.width, size.height / img.height)
                    val dw = (img.width * scale).roundToInt()
                    val dh = (img.height * scale).roundToInt()
                    drawImage(
                        image = img,
                        dstOffset = IntOffset(((size.width - dw) / 2f).roundToInt(), ((size.height - dh) / 2f).roundToInt()),
                        dstSize = IntSize(dw, dh),
                        alpha = 0.72f,
                        filterQuality = FilterQuality.High
                    )
                }
            }
        }
    }
}

private const val GRID = 8
private const val TEX = 128

private fun buildMeshBitmap(source: Bitmap, seed: Int): ImageBitmap {
    val w = source.width.coerceAtLeast(1)
    val h = source.height.coerceAtLeast(1)
    val pixels = IntArray(w * h)
    source.getPixels(pixels, 0, w, 0, 0, w, h)

    val cols = GRID.coerceAtMost(w)
    val rows = GRID.coerceAtMost(h)
    val cells = rows * cols
    val rSum = LongArray(cells)
    val gSum = LongArray(cells)
    val bSum = LongArray(cells)
    val cnt = IntArray(cells)

    for (y in 0 until h step 2) {
        val rowBase = ((h - 1 - y) * rows / h) * cols
        for (x in 0 until w step 2) {
            val c = rowBase + x * cols / w
            val p = pixels[y * w + x]
            rSum[c] += (p shr 16) and 0xFF
            gSum[c] += (p shr 8) and 0xFF
            bSum[c] += p and 0xFF
            cnt[c]++
        }
    }

    val grid = IntArray(cells) { i ->
        val n = cnt[i].coerceAtLeast(1)
        liftColor((rSum[i] / n).toInt(), (gSum[i] / n).toInt(), (bSum[i] / n).toInt())
    }
    val rotated = rotateBelowSeam(grid, cols, rows, seed)
    val texels = resampleGrid(rotated, cols, rows, TEX)
    val scratch = IntArray(texels.size)
    // Heavy multi-pass blur eliminates all 8x8 grid cell seams completely
    repeat(6) {
        boxBlur(texels, scratch, TEX, TEX, 12, horizontal = true)
        boxBlur(scratch, texels, TEX, TEX, 12, horizontal = false)
    }
    return Bitmap.createBitmap(texels, TEX, TEX, Bitmap.Config.ARGB_8888).asImageBitmap()
}

private fun buildKawarpTextureBitmap(source: Bitmap): Bitmap {
    val scaled = source.scale(192, 192)
    val w = scaled.width
    val h = scaled.height
    val tex = IntArray(w * h)
    scaled.getPixels(tex, 0, w, 0, 0, w, h)
    val scratch = IntArray(tex.size)
    // Deep, silky multi-pass blur so the live Kawarp background is an ultra-smooth color wash
    repeat(10) {
        boxBlur(tex, scratch, w, h, 20, horizontal = true)
        boxBlur(scratch, tex, w, h, 20, horizontal = false)
    }
    val tintR = 0.04f * 255f
    val tintG = 0.05f * 255f
    val tintB = 0.07f * 255f
    for (i in tex.indices) {
        val p = tex[i]
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
        val darkMask = (1f - smoothstep((luma / 0.5f).coerceIn(0f, 1f))) * 0.22f
        val nr = (r + (tintR - r) * darkMask).roundToInt().coerceIn(0, 255)
        val ng = (g + (tintG - g) * darkMask).roundToInt().coerceIn(0, 255)
        val nb = (b + (tintB - b) * darkMask).roundToInt().coerceIn(0, 255)
        tex[i] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
    }
    return Bitmap.createBitmap(tex, w, h, Bitmap.Config.ARGB_8888)
}

private fun buildBlurredCoverBitmap(source: Bitmap): ImageBitmap {
    val scaled = source.scale(192, 192)
    val w = scaled.width
    val h = scaled.height
    val tex = IntArray(w * h)
    scaled.getPixels(tex, 0, w, 0, 0, w, h)
    val scratch = IntArray(tex.size)
    repeat(8) {
        boxBlur(tex, scratch, w, h, 18, horizontal = true)
        boxBlur(scratch, tex, w, h, 18, horizontal = false)
    }
    // Slight darken so bright album art never washes out white lyrics/queue text
    for (i in tex.indices) {
        val p = tex[i]
        val r = (((p shr 16) and 0xFF) * 0.62f).toInt()
        val g = (((p shr 8) and 0xFF) * 0.62f).toInt()
        val b = ((p and 0xFF) * 0.62f).toInt()
        tex[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
    return Bitmap.createBitmap(tex, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
}

private fun liftColor(r: Int, g: Int, b: Int): Int {
    // Rich vibrant Apple Music tone: slight dark bias for legibility without crushing saturation
    val nr = (r * 0.86f).roundToInt().coerceIn(8, 238)
    val ng = (g * 0.86f).roundToInt().coerceIn(8, 238)
    val nb = (b * 0.86f).roundToInt().coerceIn(8, 238)
    return (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
}

private fun rotateBelowSeam(grid: IntArray, cols: Int, rows: Int, seed: Int): IntArray {
    if (rows <= 1) return grid
    val out = grid.copyOf()
    val shift = abs(seed % (cols - 1).coerceAtLeast(1)) + 1
    val flip = (seed and 1) == 1
    for (row in 1 until rows) {
        for (col in 0 until cols) {
            val srcCol = ((col + shift) % cols).let { if (flip) cols - 1 - it else it }
            out[row * cols + col] = grid[row * cols + srcCol]
        }
    }
    return out
}

private fun resampleGrid(grid: IntArray, cols: Int, rows: Int, outSize: Int): IntArray {
    val out = IntArray(outSize * outSize)
    for (y in 0 until outSize) {
        val fy = y * (rows - 1).toFloat() / (outSize - 1).coerceAtLeast(1)
        val y0 = floor(fy).toInt().coerceIn(0, rows - 1)
        val y1 = (y0 + 1).coerceAtMost(rows - 1)
        val ty = smoothstep(fy - y0)
        for (x in 0 until outSize) {
            val fx = x * (cols - 1).toFloat() / (outSize - 1).coerceAtLeast(1)
            val x0 = floor(fx).toInt().coerceIn(0, cols - 1)
            val x1 = (x0 + 1).coerceAtMost(cols - 1)
            val tx = smoothstep(fx - x0)
            out[y * outSize + x] = bilerp(
                grid[y0 * cols + x0],
                grid[y0 * cols + x1],
                grid[y1 * cols + x0],
                grid[y1 * cols + x1],
                tx,
                ty
            )
        }
    }
    return out
}

private fun bilerp(c00: Int, c10: Int, c01: Int, c11: Int, tx: Float, ty: Float): Int {
    fun mix(a: Int, b: Int, c: Int, d: Int): Int {
        val top = a + (b - a) * tx
        val bot = c + (d - c) * tx
        return (top + (bot - top) * ty).roundToInt().coerceIn(0, 255)
    }
    val r = mix((c00 shr 16) and 0xFF, (c10 shr 16) and 0xFF, (c01 shr 16) and 0xFF, (c11 shr 16) and 0xFF)
    val g = mix((c00 shr 8) and 0xFF, (c10 shr 8) and 0xFF, (c01 shr 8) and 0xFF, (c11 shr 8) and 0xFF)
    val b = mix(c00 and 0xFF, c10 and 0xFF, c01 and 0xFF, c11 and 0xFF)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

private fun boxBlur(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int, horizontal: Boolean) {
    val major = if (horizontal) w else h
    val minor = if (horizontal) h else w
    val window = radius * 2 + 1
    for (fixed in 0 until minor) {
        var r = 0; var g = 0; var b = 0
        fun px(pos: Int): Int {
            val c = pos.coerceIn(0, major - 1)
            return src[if (horizontal) fixed * w + c else c * w + fixed]
        }
        for (o in -radius..radius) {
            val p = px(o)
            r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF
        }
        for (m in 0 until major) {
            dst[if (horizontal) fixed * w + m else m * w + fixed] =
                (0xFF shl 24) or (((r + window / 2) / window) shl 16) or (((g + window / 2) / window) shl 8) or ((b + window / 2) / window)
            val lv = px(m - radius); val en = px(m + radius + 1)
            r += ((en shr 16) and 0xFF) - ((lv shr 16) and 0xFF)
            g += ((en shr 8) and 0xFF) - ((lv shr 8) and 0xFF)
            b += (en and 0xFF) - (lv and 0xFF)
        }
    }
}

private fun smoothstep(t: Float): Float = t * t * (3f - 2f * t)
