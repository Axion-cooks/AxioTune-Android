package com.axiotune.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.axiotune.app.ui.theme.AxioColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Geometry-accurate shared-element poster flight coordinator (FLIP).
 *
 * Guarantees the exact poster that lifts from its card/row/mini-player slot glides smoothly
 * to the Full Player (14dp corners), up to the Lyrics header (2dp corners), and RIGHT BACK
 * to its exact origin slot when closing — zero duplicate-key crashes inside lazy lists.
 */
@Stable
data class ArtworkSlotInfo(
    val key: String,
    val rect: Rect,
    val cornerDp: Float,
    val coverUrl: String
)

@Stable
data class ActiveArtworkFlight(
    val coverUrl: String,
    val from: Rect,
    val to: Rect,
    val fromCornerDp: Float,
    val toCornerDp: Float,
    val hiddenFromKey: String?,
    val hiddenToKey: String?
)

@Stable
class ArtworkFlightController(private val scope: CoroutineScope) {
    private val slots = mutableMapOf<String, ArtworkSlotInfo>()
    private var lastMiniSlot: ArtworkSlotInfo? = null
    var originKey by mutableStateOf<String?>(null)
        private set
    var activeFlight by mutableStateOf<ActiveArtworkFlight?>(null)
        private set
    var hiddenSlotKey by mutableStateOf<String?>(null)
        private set
    var hiddenDestKey by mutableStateOf<String?>(null)
        private set
    val progress = Animatable(0f)

    private var flightJob: Job? = null

    fun registerSlot(key: String, rect: Rect, cornerDp: Float, coverUrl: String) {
        if (rect.width > 1f && rect.height > 1f) {
            val info = ArtworkSlotInfo(key, rect, cornerDp, coverUrl)
            slots[key] = info
            if (key == MINI_ART_KEY) lastMiniSlot = info
        }
    }

    fun unregisterSlot(key: String) {
        // Keep active flight destination/source keys intact until flight finishes
        if (key != hiddenSlotKey && key != hiddenDestKey) {
            slots.remove(key)
        }
    }

    fun getSlot(key: String?): ArtworkSlotInfo? = key?.let { slots[it] }

    /**
     * Captures the source slot (and optional drag-offset rect) and arms a flight that starts
     * automatically the instant [toKey] lays out. If [toKey] is already laid out and [startImmediately]
     * is true, it starts right away.
     */
    fun prepareFlight(
        fromKey: String,
        toKey: String,
        coverUrl: String,
        recordAsOrigin: Boolean = false,
        overrideFromRect: Rect? = null,
        overrideFromCorner: Float? = null,
        fallbackToKey: String? = null
    ) {
        if (recordAsOrigin) originKey = fromKey
        val fromSlot = slots[fromKey]
        val fromRect = overrideFromRect ?: fromSlot?.rect ?: return
        val fromCorner = overrideFromCorner ?: fromSlot?.cornerDp ?: 12f
        val destSlot = slots[toKey] ?: fallbackToKey?.let { slots[it] }

        flightJob?.cancel()
        if (destSlot != null && destSlot.rect.width > 1f && toKey != PLAYER_ART_KEY && toKey != LYRICS_ART_KEY) {
            // Destination (e.g. origin card or mini-player) is already mounted — fly immediately.
            fly(
                fromKey = fromKey,
                toKey = destSlot.key,
                coverUrl = coverUrl,
                overrideFromRect = fromRect,
                overrideFromCorner = fromCorner
            )
            return
        }

        activeFlight = ActiveArtworkFlight(
            coverUrl = coverUrl,
            from = fromRect,
            to = fromRect,
            fromCornerDp = fromCorner,
            toCornerDp = destSlot?.cornerDp ?: when (toKey) {
                LYRICS_ART_KEY -> 2f
                PLAYER_ART_KEY -> 14f
                else -> 12f
            },
            hiddenFromKey = fromKey,
            hiddenToKey = toKey
        )
        hiddenSlotKey = fromKey
        hiddenDestKey = toKey
    }

    /**
     * Captures the exact tapped card/row/mini-player slot and prepares to fly into the Full Player.
     */
    fun rememberOrigin(slotKey: String, coverUrl: String) {
        prepareFlight(
            fromKey = slotKey,
            toKey = PLAYER_ART_KEY,
            coverUrl = coverUrl,
            recordAsOrigin = true
        )
    }

    /**
     * Dismisses the Full Player by flying the poster straight back to its origin slot
     * (or falling back to the Mini Player art slot if the origin scrolled off-screen).
     */
    fun flyBackToOrigin(coverUrl: String, dragOffsetY: Float = 0f, onComplete: (() -> Unit)? = null) {
        val playerSlot = slots[PLAYER_ART_KEY]
        val shiftedRect = playerSlot?.rect?.let {
            if (dragOffsetY != 0f) it.translate(0f, dragOffsetY) else it
        }
        val targetSlot = originKey?.let { slots[it] } ?: slots[MINI_ART_KEY] ?: lastMiniSlot
        if (shiftedRect == null || targetSlot == null) {
            clearFlight()
            onComplete?.invoke()
            return
        }
        fly(
            fromKey = PLAYER_ART_KEY,
            toKey = targetSlot.key,
            coverUrl = coverUrl,
            overrideFromRect = shiftedRect,
            overrideFromCorner = playerSlot.cornerDp,
            onComplete = onComplete
        )
    }

    /**
     * Launches a smooth spring flight between two registered slot keys.
     * Falls back cleanly if either endpoint hasn't been laid out yet.
     */
    fun fly(
        fromKey: String?,
        toKey: String?,
        coverUrl: String,
        overrideFromRect: Rect? = null,
        overrideFromCorner: Float? = null,
        fallbackToKey: String? = null,
        onComplete: (() -> Unit)? = null
    ) {
        val fromSlot = getSlot(fromKey)
        val toSlot = getSlot(toKey) ?: getSlot(fallbackToKey)
        val fromRect = overrideFromRect ?: fromSlot?.rect
        val fromCorner = overrideFromCorner ?: fromSlot?.cornerDp ?: 12f
        if (fromRect == null || toSlot == null || fromRect.width < 2f || toSlot.rect.width < 2f) {
            clearFlight()
            onComplete?.invoke()
            return
        }

        flightJob?.cancel()
        val flight = ActiveArtworkFlight(
            coverUrl = coverUrl,
            from = fromRect,
            to = toSlot.rect,
            fromCornerDp = fromCorner,
            toCornerDp = toSlot.cornerDp,
            hiddenFromKey = fromKey,
            hiddenToKey = toSlot.key
        )
        activeFlight = flight
        hiddenSlotKey = fromKey
        hiddenDestKey = toSlot.key

        flightJob = scope.launch {
            progress.snapTo(0f)
            progress.animateTo(1f, AxioMotion.SpringFlight)
            clearFlight()
            onComplete?.invoke()
        }
    }

    /**
     * Re-targets the pending open flight as soon as the destination artwork lays out.
     */
    fun notifyDestinationLaidOut(destKey: String, destRect: Rect, destCornerDp: Float) {
        registerSlot(destKey, destRect, destCornerDp, activeFlight?.coverUrl.orEmpty())
        val pending = activeFlight ?: return
        if (pending.hiddenToKey == destKey && pending.to == pending.from && destRect.width > 1f) {
            flightJob?.cancel()
            activeFlight = pending.copy(to = destRect, toCornerDp = destCornerDp)
            flightJob = scope.launch {
                progress.snapTo(0f)
                progress.animateTo(1f, AxioMotion.SpringFlight)
                clearFlight()
            }
        }
    }

    fun isHidden(slotKey: String): Boolean =
        activeFlight != null && (hiddenSlotKey == slotKey || hiddenDestKey == slotKey)

    fun clearFlight() {
        flightJob?.cancel()
        flightJob = null
        activeFlight = null
        hiddenSlotKey = null
        hiddenDestKey = null
    }

    companion object {
        const val PLAYER_ART_KEY = "axio_player_art"
        const val LYRICS_ART_KEY = "axio_lyrics_art"
        const val MINI_ART_KEY = "axio_mini_art"
    }
}

val LocalArtworkFlight = compositionLocalOf<ArtworkFlightController?> { null }

@Composable
fun rememberArtworkFlightController(): ArtworkFlightController {
    val scope = rememberCoroutineScope()
    return remember { ArtworkFlightController(scope) }
}

/**
 * Registers an artwork element's root-space bounds & hides it cleanly while a flight owns it.
 */
@Composable
fun Modifier.artworkFlightSlot(
    slotKey: String,
    cornerDp: Float,
    coverUrl: String,
    isDestination: Boolean = false
): Modifier {
    val controller = LocalArtworkFlight.current ?: return this
    val hidden = controller.isHidden(slotKey)
    DisposableEffect(slotKey, isDestination) {
        onDispose {
            if (!isDestination) controller.unregisterSlot(slotKey)
        }
    }
    return this
        .onGloballyPositioned { coords ->
            if (!coords.isAttached) return@onGloballyPositioned
            val rect = coords.boundsInRoot()
            if (isDestination) {
                controller.notifyDestinationLaidOut(slotKey, rect, cornerDp)
            } else {
                controller.registerSlot(slotKey, rect, cornerDp, coverUrl)
            }
        }
        .graphicsLayer {
            alpha = if (hidden) 0f else 1f
        }
}

/**
 * Single top-level flying poster rendered above all screens & overlays during FLIP flights.
 */
@Composable
fun ArtworkFlightOverlay(controller: ArtworkFlightController) {
    val flight = controller.activeFlight ?: return
    val density = LocalDensity.current
    val p = controller.progress.value

    val x = lerpF(flight.from.left, flight.to.left, p)
    val y = lerpF(flight.from.top, flight.to.top, p)
    val wPx = lerpF(flight.from.width, flight.to.width, p).coerceAtLeast(1f)
    val hPx = lerpF(flight.from.height, flight.to.height, p).coerceAtLeast(1f)
    val cornerDp = lerpF(flight.fromCornerDp, flight.toCornerDp, p).coerceAtLeast(0f).dp
    val elevDp: Dp = (18f * (1f - kotlin.math.abs(p * 2f - 1f))).coerceAtLeast(0f).dp

    val wDp = with(density) { wPx.toDp() }
    val hDp = with(density) { hPx.toDp() }

    Box(
        modifier = Modifier
            .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .size(wDp, hDp)
            .shadow(elevDp, RoundedCornerShape(cornerDp), clip = false, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(RoundedCornerShape(cornerDp))
            .background(AxioColors.SurfaceHigh)
    ) {
        AsyncImage(
            model = flight.coverUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize()
        )
    }
}

private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t
