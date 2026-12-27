/*
 * Copyright 2025 Kyant
 * SPDX-License-Identifier: Apache-2.0
 * https://github.com/Kyant0/AndroidLiquidGlass/blob/2.0.2/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidToggle.kt
 * Modified by AdSkip for theme colors, track hit testing and vertical scroll cancellation.
 */
package com.kyant.backdrop.catalog.components

import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
import kotlin.math.abs

@Composable
fun LiquidToggle(
    checked: Boolean,
    onSelect: (Boolean) -> Unit,
    backdrop: Backdrop?,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val isLightTheme = !isSystemInDarkTheme()
    val trackColor =
        if (isLightTheme) Color(0xFF787878).copy(0.2f)
        else Color(0xFF787880).copy(0.36f)

    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val dragWidth = with(density) { 20f.dp.toPx() }
    val animationScope = rememberCoroutineScope()
    val current by rememberUpdatedState(checked)
    val select by rememberUpdatedState(onSelect)
    val dampedDragAnimation = remember(animationScope) {
        DampedDragAnimation(
            animationScope = animationScope,
            initialValue = if (checked) 1f else 0f,
            valueRange = 0f..1f,
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 1.5f
        )
    }
    LaunchedEffect(checked) {
        val value = if (checked) 1f else 0f
        if (dampedDragAnimation.targetValue != value) dampedDragAnimation.updateValue(value)
    }

    // Only this 64 x 48 dp region handles input. In particular, cancellation by
    // the parent scroll view must never be interpreted as a tap.
    val input = Modifier
        .size(64.dp, 48.dp)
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
                    dampedDragAnimation.updateValue(if (next) 1f else 0f)
                    dampedDragAnimation.release()
                    if (commit && next != current) select(next)
                }
            }
        }

    val trackBackdrop = rememberLayerBackdrop()

    Box(
        modifier.then(input),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            (if (backdrop == null) Modifier else Modifier.layerBackdrop(trackBackdrop))
                .clip(Capsule())
                .drawBehind {
                    val fraction = dampedDragAnimation.value
                    drawRect(lerp(trackColor, accentColor, fraction))
                }
                .size(64f.dp, 28f.dp)
        )

        val thumb = if (backdrop == null) {
            Modifier.graphicsLayer {
                scaleX = lerp(1f, 1.08f, dampedDragAnimation.pressProgress)
                scaleY = scaleX
            }.background(Color.White, Capsule())
        } else {
            Modifier
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(
                        backdrop,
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
                            color = Color.Black.copy(alpha = 0.05f)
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
                        scaleX = (scaleX / (1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f))).coerceAtMost(1.7f)
                        scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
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
                    val padding = 2f.dp.toPx()
                    translationX =
                        if (isLtr) lerp(padding, padding + dragWidth, fraction)
                        else lerp(-padding, -(padding + dragWidth), fraction)
                }
                .then(thumb)
                .size(40f.dp, 24f.dp)
        )
    }
}
