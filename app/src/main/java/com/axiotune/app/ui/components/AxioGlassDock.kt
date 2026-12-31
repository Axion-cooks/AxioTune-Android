package com.axiotune.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import com.axiotune.app.model.AppTab
import com.axiotune.app.ui.theme.AxioColors
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedCornerStyle
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

private val NavCapsule = Capsule(RoundedCornerStyle.Circular)
private val MainDockTabs = listOf(AppTab.HOME, AppTab.EXPLORE, AppTab.LIBRARY)

/**
 * Distinct AxioTune Split Floating Liquid Glass Dock (NOT Apple Music's 4-column bar):
 * - Left: Sleek 3-tab real `com.kyant.backdrop` refracting pill with Artefact's draggable
 *   jelly lens (`DampedDragAnimation` + velocity squash/stretch + chromatic lens on hold).
 *   Shows crisp icon+label inside the active crimson-tinted glass lens; clean minimal glyphs elsewhere.
 * - Right: Detached circular refracting Liquid Glass Search Orb (lights up crimson when active).
 */
@Composable
fun AxioGlassDock(
    activeTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassConfig.current
    val motion = LocalMotionConfig.current
    val backdrop = LocalBackdrop.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current

    val searchActive = activeTab == AppTab.SEARCH
    val mainSelectedIdx = MainDockTabs.indexOf(activeTab).coerceAtLeast(0)
    val count = MainDockTabs.size

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, bottom = 10.dp)
            .height(56.dp)
    ) {
        // Left: 3-tab Split Glass Capsule with draggable refracting jelly lens
        BoxWithConstraints(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            val containerW = constraints.maxWidth.toFloat()
            val padPx = with(density) { 4.dp.toPx() }
            val slotWidthPx = ((containerW - padPx * 2f) / count).coerceAtLeast(1f)
            val latestSlotWidthPx by rememberUpdatedState(slotWidthPx)
            val offsetAnim = remember { Animatable(0f) }
            val panelOffset by remember(density, containerW) {
                derivedStateOf {
                    val f = if (containerW > 0f) (offsetAnim.value / containerW).fastCoerceIn(-1f, 1f) else 0f
                    with(density) { 4.dp.toPx() * f.sign * EaseOut.transform(abs(f)) }
                }
            }
            val latestPanelOffset by rememberUpdatedState(panelOffset)
            var current by remember { mutableIntStateOf(mainSelectedIdx) }
            var lastHapticSlot by remember { mutableIntStateOf(mainSelectedIdx) }
            val selectLatest by rememberUpdatedState(onSelectTab)
            val searchActiveLatest by rememberUpdatedState(searchActive)
            val drag = remember(scope, count, motion) {
                DampedDragAnimation(
                    animationScope = scope,
                    motion = { motion },
                    initialValue = mainSelectedIdx.toFloat(),
                    valueRange = 0f..(count - 1).toFloat(),
                    visibilityThreshold = 0.001f,
                    initialScale = 1f,
                    pressedScale = 1.12f,
                    onDragStarted = {
                        lastHapticSlot = targetValue.fastRoundToInt().fastCoerceIn(0, count - 1)
                    },
                    onDragStopped = {
                        val target = targetValue.fastRoundToInt().fastCoerceIn(0, count - 1)
                        current = target
                        animateToValue(target.toFloat())
                        scope.launch { offsetAnim.animateTo(0f, spring(1f, 300f, 0.5f)) }
                        selectLatest(MainDockTabs[target])
                    },
                    onDrag = { _, d ->
                        val sw = latestSlotWidthPx.coerceAtLeast(1f)
                        val next = (targetValue + d.x / sw).fastCoerceIn(0f, (count - 1).toFloat())
                        val slotNow = next.fastRoundToInt().fastCoerceIn(0, count - 1)
                        if (slotNow != lastHapticSlot) {
                            lastHapticSlot = slotNow
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        updateValue(next)
                        scope.launch { offsetAnim.snapTo(offsetAnim.value + d.x) }
                    }
                )
            }
            LaunchedEffect(mainSelectedIdx) {
                current = mainSelectedIdx
                lastHapticSlot = mainSelectedIdx
                if (drag.targetValue.fastRoundToInt() != mainSelectedIdx) {
                    drag.animateToValue(mainSelectedIdx.toFloat())
                }
            }
            LaunchedEffect(drag) {
                snapshotFlow { current }.collectLatest { i ->
                    if (!searchActiveLatest && drag.targetValue.fastRoundToInt() != i) {
                        drag.animateToValue(i.toFloat())
                    }
                }
            }
            val pressHighlight = remember(scope, motion) {
                InteractiveHighlight(scope, motion = { motion }) { sz, _ ->
                    Offset((drag.value + 0.5f) * latestSlotWidthPx + latestPanelOffset, sz.height / 2f)
                }
            }

            // Glass Capsule Shell
            val baseShellMod = if (glass.isSimple) {
                Modifier
                    .fillMaxSize()
                    .clip(NavCapsule)
                    .background(Color(0xE816161C))
                    .border(0.8.dp, Color.White.copy(alpha = 0.14f), NavCapsule)
            } else {
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationX = panelOffset }
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { NavCapsule },
                        shadow = null,
                        effects = {
                            axioGlassEffects(
                                style = glass,
                                blurPx = 10.dp.toPx(),
                                refractionHeightPx = 16.dp.toPx(),
                                refractionAmountPx = 20.dp.toPx()
                            )
                        },
                        highlight = { axioGlassHighlight(glass) },
                        layerBlock = {
                            val s = if (size.width <= 0f || motion.reduceMotion) 1f else 1f + (10.dp.toPx() / size.width) * drag.pressProgress
                            scaleX = s
                            scaleY = s
                        },
                        onDrawSurface = {
                            drawRect(Color(0x7814141B).axioGlassTint(glass))
                        }
                    )
                    .then(pressHighlight.modifier)
            }

            Box(modifier = baseShellMod)

            // Active Sliding Liquid-Glass Lens Pill (cool luminous neutral glass — never turns muddy over dark/warm art)
            if (!searchActive) {
                val pillWidthDp = with(density) { slotWidthPx.toDp() }
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .graphicsLayer {
                            translationX = drag.value * slotWidthPx + panelOffset
                            scaleX = drag.scaleX
                            scaleY = drag.scaleY
                            val v = drag.velocity / 10f
                            scaleX /= 1f - (v * 0.65f).fastCoerceIn(-0.18f, 0.18f)
                            scaleY *= 1f - (v * 0.22f).fastCoerceIn(-0.18f, 0.18f)
                        }
                        .then(if (!glass.isSimple) pressHighlight.gestureModifier else Modifier)
                        .then(drag.modifier)
                        .let { mod ->
                            if (glass.isSimple) {
                                mod.clip(NavCapsule)
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .border(0.6.dp, Color.White.copy(alpha = 0.18f), NavCapsule)
                            } else {
                                mod.drawBackdrop(
                                    backdrop = backdrop,
                                    shape = { NavCapsule },
                                    shadow = null,
                                    effects = {
                                        if (glass.isFrostedStyle) {
                                            blur(6.dp.toPx() * glass.blur.coerceAtMost(1.5f))
                                            colorControls(brightness = glass.brightness, saturation = glass.saturation)
                                        } else {
                                            val pressed = drag.pressProgress > 0.25f
                                            val boost = if (pressed) 1f else 0.55f
                                            lens(
                                                10.dp.toPx() * boost * glass.refractionHeight,
                                                14.dp.toPx() * boost * glass.refractionAmount,
                                                depthEffect = glass.depthEffect && pressed,
                                                chromaticAberration = glass.chromaticAberration
                                            )
                                        }
                                    },
                                    highlight = {
                                        if (glass.highlight <= 0f) null
                                        else if (glass.isFrostedStyle) {
                                            Highlight(
                                                width = 0.7.dp,
                                                blurRadius = 0.7.dp,
                                                alpha = (0.55f + drag.pressProgress * 0.25f) * glass.highlight.coerceIn(0f, 1f),
                                                style = HighlightStyle.Ambient(intensity = 0.34f)
                                            )
                                        } else {
                                            Highlight.Default.copy(
                                                alpha = (0.48f + drag.pressProgress * 0.50f) * glass.highlight.coerceIn(0f, 1f)
                                            )
                                        }
                                    },
                                    innerShadow = {
                                        if (glass.isFrostedStyle) null
                                        else {
                                            val p = drag.pressProgress
                                            InnerShadow(radius = 8.dp * (0.25f + p * 0.75f), alpha = 0.18f + p * 0.42f)
                                        }
                                    },
                                    onDrawSurface = {
                                        val baseAlpha = if (glass.isFrostedStyle) 0.16f else 0.13f
                                        drawRect(Color.White.copy(alpha = baseAlpha + 0.08f * drag.pressProgress))
                                    }
                                )
                            }
                        }
                        .height(48.dp)
                        .width(pillWidthDp)
                )
            }

            // Tab Icons + Active Expanding Label
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp)
                    .graphicsLayer { translationX = panelOffset }
            ) {
                MainDockTabs.forEachIndexed { idx, tab ->
                    val active = !searchActive && mainSelectedIdx == idx
                    val tint by animateColorAsState(
                        if (active) Color.White else Color.White.copy(alpha = 0.58f),
                        tween(motion.durationMs(180)),
                        label = "dockTint"
                    )
                    val icon = when (tab) {
                        AppTab.HOME -> AxioIcons.Home
                        AppTab.EXPLORE -> AxioIcons.Grid
                        AppTab.LIBRARY -> AxioIcons.Library
                        AppTab.SEARCH -> AxioIcons.Search
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(NavCapsule)
                            .clickable(remember { MutableInteractionSource() }, indication = null) {
                                current = idx
                                onSelectTab(tab)
                            }
                            .padding(horizontal = 6.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = tab.label,
                            tint = if (active) AxioColors.Accent else tint,
                            modifier = Modifier.size(19.dp)
                        )
                        AnimatedVisibility(
                            visible = active,
                            enter = fadeIn(tween(180)) + expandHorizontally(tween(220)),
                            exit = fadeOut(tween(120)) + shrinkHorizontally(tween(180))
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = tab.label,
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Right: Detached Circular Liquid Glass Search Orb
        FrostedGlassBox(
            shape = CircleShape,
            blurRadius = 16f,
            overlayColor = if (searchActive) AxioColors.Accent else Color(0x8814141B),
            tintAlphaWhenBlurred = if (searchActive) 0.34f else 0.50f,
            lensHeightDp = 15.dp,
            lensAmountDp = 20.dp,
            modifier = Modifier
                .size(56.dp)
                .border(
                    width = if (searchActive) 1.dp else 0.dp,
                    color = if (searchActive) AxioColors.Accent.copy(alpha = 0.72f) else Color.Transparent,
                    shape = CircleShape
                )
                .springClickable(pressedScale = 0.88f) { onSelectTab(AppTab.SEARCH) }
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    imageVector = AxioIcons.Search,
                    contentDescription = "Search",
                    tint = if (searchActive) Color.White else Color.White.copy(alpha = 0.86f),
                    modifier = Modifier.size(21.dp)
                )
            }
        }
    }
}
