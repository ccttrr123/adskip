/*
 * Copyright 2025 Kyant
 * SPDX-License-Identifier: Apache-2.0
 * https://github.com/Kyant0/AndroidLiquidGlass/blob/2.0.2/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidToggle.kt
 * Modified by AdSkip for a compact round thumb, theme colors and gesture handling.
 */
package com.kyant.backdrop.catalog.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.catalog.utils.DampedDragAnimation
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import kotlinx.coroutines.flow.first
import kotlin.math.abs

private val TrackWidth = 52.dp
private val TrackHeight = 32.dp
private val ThumbSize = 27.dp
private val ThumbInset = (TrackHeight - ThumbSize) / 2
private val Travel = TrackWidth - TrackHeight

@Composable
fun LiquidToggle(
    checked: Boolean,
    onSelect: (Boolean) -> Unit,
    backdrop: Backdrop?,
    accentColor: Color,
    modifier: Modifier = Modifier,
    pressBackdrop: Backdrop? = null,
    onSettled: (suspend (Boolean) -> Unit)? = null
) {
    val isLightTheme = !isSystemInDarkTheme()
    val trackColor =
        if (isLightTheme) Color(0xFF787878).copy(0.2f)
        else Color(0xFF787880).copy(0.36f)

    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val dragWidth = with(density) { Travel.toPx() }
    val animationScope = rememberCoroutineScope()
    val current by rememberUpdatedState(checked)
    val select by rememberUpdatedState(onSelect)
    val settled by rememberUpdatedState(onSettled)
    val dampedDragAnimation = remember(animationScope) {
        DampedDragAnimation(
            animationScope = animationScope,
            initialValue = if (checked) 1f else 0f,
            valueRange = 0f..1f,
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 1.48f,
            settleStiffness = 470f
        )
    }
    LaunchedEffect(checked) {
        val value = if (checked) 1f else 0f
        if (dampedDragAnimation.targetValue != value) {
            if (settled == null) dampedDragAnimation.updateValue(value)
            else dampedDragAnimation.animateToValue(value)
        }
        if (settled != null) {
            // Keep the current material until the thumb arrives, even after a partial drag.
            snapshotFlow {
                abs(dampedDragAnimation.value - value) < 0.025f && dampedDragAnimation.pressProgress < 0.20f
            }.first { it }
            settled?.invoke(checked)
        }
    }

    // Only the switch handles input, with 48 dp touch height. Cancellation by
    // the parent scroll view must never be interpreted as a tap.
    val input = Modifier
        .size(TrackWidth, 48.dp)
        .semantics {
            role = Role.Switch
            toggleableState = ToggleableState(checked)
            onClick {
                select(!current)
                true
            }
        }
        .onKeyEvent {
            if (it.key != Key.Spacebar && it.key != Key.Enter && it.key != Key.DirectionCenter) {
                false
            } else {
                if (it.type == KeyEventType.KeyUp) select(!current)
                true
            }
        }
        .focusable()
        .pointerInput(dampedDragAnimation, dragWidth, isLtr) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val start = if (current) 1f else 0f
                var horizontal = false
                var target = start
                var commit = false
                down.consume()
                dampedDragAnimation.press()
                try {
                    while (true) {
                        val change = awaitPointerEvent().changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed) break
                        val delta = change.position - down.position
                        if (!horizontal && delta.getDistance() > viewConfiguration.touchSlop) {
                            if (abs(delta.y) >= abs(delta.x)) break
                            horizontal = true
                        }
                        if (horizontal) {
                            val dx = if (isLtr) delta.x else -delta.x
                            target = (start + dx / dragWidth).coerceIn(0f, 1f)
                            dampedDragAnimation.updateValue(target)
                            change.consume()
                        }
                        if (!change.pressed) {
                            change.consume()
                            commit = true
                            break
                        }
                    }
                } finally {
                    val next = when {
                        !commit -> current
                        horizontal -> target >= 0.5f
                        else -> !current
                    }
                    val end = if (next) 1f else 0f
                    if (commit && !horizontal && settled != null) {
                        dampedDragAnimation.animateToValue(end)
                    } else {
                        dampedDragAnimation.updateValue(end)
                        dampedDragAnimation.release()
                    }
                    if (commit && next != current) select(next)
                }
            }
        }

    val trackBackdrop = rememberLayerBackdrop()
    // Keep the mode switch lens alive while the page attaches or removes its backdrop.
    val lensBackdrop = backdrop ?: pressBackdrop?.takeIf { dampedDragAnimation.pressProgress > 0f }

    Box(
        modifier.then(input),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            (if (lensBackdrop == null) Modifier else Modifier.layerBackdrop(trackBackdrop))
                .clip(Capsule())
                .border(0.6.dp, Color.White.copy(alpha = if (isLightTheme) 0.26f else 0.14f), Capsule())
                .drawBehind {
                    val fraction = dampedDragAnimation.value
                    drawRect(lerp(trackColor, accentColor, fraction))
                }
                .size(TrackWidth, TrackHeight)
        )

        val thumb = if (lensBackdrop == null) {
            Modifier.graphicsLayer {
                scaleX = lerp(1f, 1.08f, dampedDragAnimation.pressProgress)
                scaleY = scaleX
            }.shadow(2.dp, Capsule()).background(Color.White, Capsule())
        } else {
            Modifier
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(
                        lensBackdrop,
                        rememberBackdrop(trackBackdrop) { drawBackdrop ->
                            val progress = dampedDragAnimation.pressProgress
                            val scaleX = lerp(2f / 3f, 0.75f, progress)
                            val scaleY = lerp(0f, 0.75f, progress)
                            scale(scaleX, scaleY) {
                                drawBackdrop()
                            }
                        }
                    ),
                    shape = { Capsule() },
                    effects = {
                        val progress = dampedDragAnimation.pressProgress
                        blur(8f.dp.toPx() * (1f - progress))
                        lens(
                            5f.dp.toPx() * progress,
                            10f.dp.toPx() * progress,
                            chromaticAberration = true
                        )
                    },
                    highlight = {
                        val progress = dampedDragAnimation.pressProgress
                        Highlight.Ambient.copy(
                            width = Highlight.Ambient.width / 1.5f,
                            blurRadius = Highlight.Ambient.blurRadius / 1.5f,
                            alpha = progress
                        )
                    },
                    shadow = {
                        Shadow(
                            radius = 4f.dp,
                            color = Color.Black.copy(alpha = 0.15f)
                        )
                    },
                    innerShadow = {
                        val progress = dampedDragAnimation.pressProgress
                        InnerShadow(
                            radius = 4f.dp * progress,
                            alpha = progress
                        )
                    },
                    layerBlock = {
                        scaleX = dampedDragAnimation.scaleX
                        scaleY = dampedDragAnimation.scaleY
                        val velocity = dampedDragAnimation.velocity / 50f
                        scaleX *= 1f + (abs(velocity) * 0.45f).fastCoerceIn(0f, 0.12f)
                        scaleY *= 1f - (abs(velocity) * 0.18f).fastCoerceIn(0f, 0.06f)
                    },
                    onDrawSurface = {
                        val progress = dampedDragAnimation.pressProgress
                        drawRect(Color.White.copy(alpha = 1f - progress))
                    }
                )
        }
        Box(
            Modifier
                .graphicsLayer {
                    val fraction = dampedDragAnimation.value
                    val padding = ThumbInset.toPx()
                    translationX =
                        if (isLtr) lerp(padding, padding + dragWidth, fraction)
                        else lerp(-padding, -(padding + dragWidth), fraction)
                }
                .then(thumb)
                .size(ThumbSize)
        )
    }
}
