package com.axiotune.app.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.scale
import coil.Coil
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.axiotune.app.ui.theme.AxioColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight image component with Coil crossfade(220), zero-subcomposition shimmer placeholder,
 * and subtle music-note fallback when artwork URL is empty or fails to load.
 */
@Composable
fun AxioImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    shape: Shape? = null,
    contentScale: ContentScale = ContentScale.Crop,
    alpha: Float = 1f,
    showFallbackIcon: Boolean = true,
    showBorder: Boolean = true
) {
    val context = LocalContext.current
    var isLoading by remember(url) { mutableStateOf(url.isNotBlank()) }
    var isError by remember(url) { mutableStateOf(url.isBlank()) }

    val containerMod = if (shape != null) modifier.clip(shape) else modifier
    val request = remember(url, context) {
        ImageRequest.Builder(context)
            .data(url)
            .crossfade(220)
            .build()
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = containerMod
            .background(AxioColors.SurfaceHigh)
            .then(
                if (showBorder && shape != null) Modifier.border(0.5.dp, AxioColors.Hairline, shape)
                else Modifier
            )
    ) {
        if (isLoading && !isError) {
            // Static tonal placeholder avoids spawning 10-20 concurrent InfiniteTransition tickers during fast scrolling
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(AxioColors.SurfaceHigh, AxioColors.SurfaceRaised)
                        )
                    )
            )
        }
        if (isError && showFallbackIcon) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(AxioColors.SurfaceRaised, AxioColors.Surface)
                        )
                    )
            ) {
                Icon(
                    imageVector = AxioIcons.Instrumental,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.24f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        if (url.isNotBlank()) {
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = contentScale,
                alpha = alpha,
                onLoading = { isLoading = true; isError = false },
                onSuccess = { isLoading = false; isError = false },
                onError = { isLoading = false; isError = true },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun rememberShimmerBrush(): Brush {
    val reduce = LocalMotionConfig.current.reduceMotion
    if (reduce) {
        return remember {
            Brush.linearGradient(listOf(AxioColors.SurfaceHigh, AxioColors.SurfaceRaised))
        }
    }
    val inf = rememberInfiniteTransition(label = "axShimmer")
    val shift by inf.animateFloat(
        initialValue = -280f,
        targetValue = 760f,
        animationSpec = infiniteRepeatable(
            animation = tween(1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "axShimmerShift"
    )
    return Brush.linearGradient(
        colors = listOf(
            Color(0xFF14141B),
            Color(0xFF23232E),
            Color(0xFF14141B)
        ),
        start = Offset(shift, 0f),
        end = Offset(shift + 300f, 180f)
    )
}

/**
 * Editorial Home skeleton loading feed mirroring the real YouTube Music shelf rhythm
 * (2-row compact grid, 4-row song list cards, and square release cards).
 */
@Composable
fun HomeSkeletonFeed(modifier: Modifier = Modifier) {
    val brush = rememberShimmerBrush()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 26.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        // Section 1: 2-row compact tile shelf
        Column {
            SkeletonBox(widthDp = 136, heightDp = 20, brush = brush, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(12.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 20.dp),
                userScrollEnabled = false
            ) {
                items(4) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.width(122.dp)) {
                        repeat(2) {
                            Column {
                                Box(Modifier.size(122.dp).clip(RoundedCornerShape(10.dp)).background(brush))
                                Spacer(Modifier.height(6.dp))
                                SkeletonBox(widthDp = 88, heightDp = 11, brush = brush)
                            }
                        }
                    }
                }
            }
        }

        // Section 2: 4-row song list card shelf
        Column {
            SkeletonBox(widthDp = 168, heightDp = 20, brush = brush, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(start = 20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.width(292.dp)) {
                    repeat(4) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(AxioColors.Surface)
                                .padding(horizontal = 6.dp)
                        ) {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(7.dp)).background(brush))
                            Spacer(Modifier.width(10.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SkeletonBox(widthDp = 164, heightDp = 12, brush = brush)
                                SkeletonBox(widthDp = 104, heightDp = 10, brush = brush)
                            }
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.width(120.dp)) {
                    repeat(4) {
                        Box(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(10.dp)).background(brush))
                    }
                }
            }
        }

        // Section 3: editorial release row
        Column {
            SkeletonBox(widthDp = 148, heightDp = 20, brush = brush, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(start = 20.dp)) {
                repeat(3) {
                    Column(modifier = Modifier.width(152.dp)) {
                        Box(Modifier.size(152.dp).clip(RoundedCornerShape(12.dp)).background(brush))
                        Spacer(Modifier.height(6.dp))
                        SkeletonBox(widthDp = 110, heightDp = 12, brush = brush)
                        Spacer(Modifier.height(4.dp))
                        SkeletonBox(widthDp = 76, heightDp = 10, brush = brush)
                    }
                }
            }
        }
    }
}

@Composable
private fun SkeletonBox(
    widthDp: Int,
    heightDp: Int,
    brush: Brush,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(widthDp.dp)
            .height(heightDp.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(brush)
    )
}

@Immutable
data class ArtworkPalette(
    val dominant: Color,
    val accent: Color,
    val darkSurface: Color,
    val inkOnDominant: Color,
    val skyMid: Color,
    val skyLow: Color
) {
    companion object {
        val Default = ArtworkPalette(
            dominant = Color(0xFF1A2246),
            accent = Color(0xFFE6EDF8),
            darkSurface = Color(0xFF10131F),
            inkOnDominant = Color(0xFFF6F7FB),
            skyMid = Color(0xFF473B6B),
            skyLow = Color(0xFFCC7E6C)
        )
    }
}

private object ArtworkPaletteCache {
    private val cache = LruCache<String, ArtworkPalette>(48)
    fun get(url: String): ArtworkPalette? = cache.get(url)
    fun put(url: String, p: ArtworkPalette) {
        cache.put(url, p)
    }
}

/**
 * Extracts a real dominant + accent palette from the album artwork URL using a tiny
 * 24x24 scaled CPU bitmap (cached in LRU memory, zero extra Gradle dependency).
 */
@Composable
fun rememberArtworkPalette(coverUrl: String): ArtworkPalette {
    val context = LocalContext.current
    var palette by remember(coverUrl) {
        mutableStateOf(
            if (coverUrl.isBlank()) ArtworkPalette.Default
            else ArtworkPaletteCache.get(coverUrl) ?: ArtworkPalette.Default
        )
    }

    LaunchedEffect(coverUrl) {
        if (coverUrl.isBlank()) {
            palette = ArtworkPalette.Default
            return@LaunchedEffect
        }
        ArtworkPaletteCache.get(coverUrl)?.let {
            palette = it
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val req = ImageRequest.Builder(context)
                    .data(coverUrl)
                    .size(48)
                    .allowHardware(false)
                    .build()
                val res = Coil.imageLoader(context).execute(req)
                val bmp = ((res as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
                    ?: return@runCatching null
                extractPaletteFromBitmap(bmp)
            }.getOrNull()
        }
        if (extracted != null) {
            ArtworkPaletteCache.put(coverUrl, extracted)
            palette = extracted
        }
    }
    return palette
}

private fun extractPaletteFromBitmap(src: Bitmap): ArtworkPalette {
    val small = if (src.width == 24 && src.height == 24) src else src.scale(24, 24)
    val n = small.width * small.height
    val pixels = IntArray(n)
    small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)

    // 18 hue bins (20 deg each) weighted by saturation & balanced brightness
    val binWeight = FloatArray(18)
    val binR = FloatArray(18)
    val binG = FloatArray(18)
    val binB = FloatArray(18)
    var avgR = 0f
    var avgG = 0f
    var avgB = 0f
    val hsv = FloatArray(3)

    for (p in pixels) {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        avgR += r
        avgG += g
        avgB += b
        AndroidColor.RGBToHSV(r, g, b, hsv)
        val s = hsv[1]
        val v = hsv[2]
        if (v < 0.14f || v > 0.96f) continue
        val bin = ((hsv[0] / 20f).toInt()).coerceIn(0, 17)
        val w = 0.2f + s * 1.8f + (1f - kotlin.math.abs(v - 0.56f)) * 0.5f
        binWeight[bin] += w
        binR[bin] += r * w
        binG[bin] += g * w
        binB[bin] += b * w
    }

    var bestBin = 0
    for (i in 1 until 18) {
        if (binWeight[i] > binWeight[bestBin]) bestBin = i
    }

    val domR: Int
    val domG: Int
    val domB: Int
    if (binWeight[bestBin] > 0.5f) {
        domR = (binR[bestBin] / binWeight[bestBin]).toInt().coerceIn(0, 255)
        domG = (binG[bestBin] / binWeight[bestBin]).toInt().coerceIn(0, 255)
        domB = (binB[bestBin] / binWeight[bestBin]).toInt().coerceIn(0, 255)
    } else {
        domR = (avgR / n).toInt().coerceIn(0, 255)
        domG = (avgG / n).toInt().coerceIn(0, 255)
        domB = (avgB / n).toInt().coerceIn(0, 255)
    }

    val domHsv = FloatArray(3)
    AndroidColor.RGBToHSV(domR, domG, domB, domHsv)

    // Keep poster dominant color rich & editorial (never muddy gray or blown white)
    val posterSat = domHsv[1].coerceIn(0.22f, 0.78f)
    val posterVal = domHsv[2].coerceIn(0.24f, 0.76f)
    val domColor = Color(AndroidColor.HSVToColor(floatArrayOf(domHsv[0], posterSat, posterVal)))

    // Accent hue shifted gently warmer/brighter for contrast on dark stages
    val accentHue = (domHsv[0] + 24f) % 360f
    val accentColor = Color(
        AndroidColor.HSVToColor(floatArrayOf(accentHue, (domHsv[1] * 0.72f).coerceIn(0.22f, 0.65f), 0.94f))
    )

    // Deep atmospheric surface tint for 3D Stage & Album/Playlist hero wash
    val darkSurface = Color(
        AndroidColor.HSVToColor(floatArrayOf(domHsv[0], domHsv[1].coerceIn(0.25f, 0.72f), 0.24f))
    )

    // Horizon sunset sky tones derived from dominant artwork hue
    val skyMid = Color(
        AndroidColor.HSVToColor(floatArrayOf((domHsv[0] + 10f) % 360f, min(0.65f, max(0.32f, domHsv[1])), 0.46f))
    )
    val skyLow = Color(
        AndroidColor.HSVToColor(floatArrayOf((domHsv[0] + 38f) % 360f, 0.56f, 0.86f))
    )

    val ink = if (domColor.luminance() > 0.46f) Color(0xFF111318) else Color(0xFFF6F7FB)
    return ArtworkPalette(domColor, accentColor, darkSurface, ink, skyMid, skyLow)
}
