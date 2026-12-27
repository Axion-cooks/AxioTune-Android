package com.axiotune.app.ui.components

import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.runtime.Composable

/**
 * Exact BitChord [PlayerDock] pattern:
 * Opening/closing the player only docks between the Mini Player's cover and the
 * Full Player's sleeve — driven strictly by vertical sheet travel (`openFraction`),
 * eliminating wild cross-screen card jumps while scrolling or tapping feed items.
 */
@Stable
class PlayerDock {
    private var miniArt: LayoutCoordinates? = null
    private var miniArtCorner: Dp = 6.dp
    var sheetOffset by mutableFloatStateOf(0f)
    var sheetTravel by mutableFloatStateOf(0f)
    var posterTravelPx by mutableFloatStateOf(0f)
    var openFractionState by mutableFloatStateOf(0f)
    var isOpen by mutableStateOf(false)

    fun reportMiniArt(coordinates: LayoutCoordinates, corner: Dp = 6.dp) {
        miniArt = coordinates
        miniArtCorner = corner
    }

    fun releaseMiniArt(coordinates: LayoutCoordinates) {
        if (miniArt === coordinates) miniArt = null
    }

    fun miniArtOnScreen(): Rect? {
        val coords = miniArt?.takeIf { it.isAttached } ?: return null
        val sz = coords.size.toSize()
        return Rect(coords.localToRoot(Offset.Zero), coords.localToRoot(Offset(sz.width, sz.height)))
    }

    fun miniArtCorner(): Dp = miniArtCorner

    fun openFraction(): Float {
        if (sheetTravel <= 0f) return if (isOpen) 1f else 0f
        return (1f - sheetOffset / sheetTravel).coerceIn(0f, 1f)
    }
}

val LocalPlayerDock = compositionLocalOf<PlayerDock?> { null }

@Composable
fun rememberPlayerDock(): PlayerDock = remember { PlayerDock() }
