/*
 * Copyright 2025 Kyant
 * SPDX-License-Identifier: Apache-2.0
 * https://github.com/Kyant0/AndroidLiquidGlass/blob/2.0.2/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidButton.kt
 * Modified by AdSkip to share the button surface between XML actions and palette
 * samples. The host owns click semantics and reserves space for the pressed lens.
 */
package com.kyant.backdrop.catalog.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtMost
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.catalog.utils.InteractiveHighlight
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

@Composable
internal fun rememberButtonHighlight(enabled: Boolean): InteractiveHighlight? {
    if (!enabled) return null
    val scope = rememberCoroutineScope()
    return remember(scope) { InteractiveHighlight(scope, intensity = 0.5f) }
}

// Keep the Kyant gesture on the hit target and the lens on the inset surface.
internal fun Modifier.liquidButton(
    backdrop: Backdrop,
    highlight: InteractiveHighlight?,
    surfaceColor: Color,
    shape: Shape = Capsule()
): Modifier = drawBackdrop(
    backdrop = backdrop,
    shape = { shape },
    effects = {
        vibrancy()
        blur(2.dp.toPx())
        lens(12.dp.toPx(), 24.dp.toPx())
    },
    // A large outer shadow would be clipped by the individual Android view.
    shadow = { null },
    layerBlock = if (highlight == null) null else {
        {
            val width = size.width.coerceAtLeast(1f)
            val height = size.height.coerceAtLeast(1f)
            val offset = highlight.offset
            val maxOffset = minOf(width, height)
            val limit = 1.dp.toPx()
            translationX = (maxOffset * tanh(0.05f * offset.x / maxOffset)).coerceIn(-limit, limit)
            translationY = (maxOffset * tanh(0.05f * offset.y / maxOffset)).coerceIn(-limit, limit)

            val expansion = 4.dp.toPx()
            val scale = lerp(1f, 1f + expansion / height, highlight.pressProgress)
            val offsetAngle = atan2(offset.y, offset.x)
            val dragScale = expansion / height / maxOf(width, height)
            // A wide action must not grow into the next control or the host's clip.
            scaleX = (scale + dragScale * abs(cos(offsetAngle) * offset.x) *
                (width / height).fastCoerceAtMost(1f)).fastCoerceAtMost(1f + 5.dp.toPx() / width)
            scaleY = (scale + dragScale * abs(sin(offsetAngle) * offset.y) *
                (height / width).fastCoerceAtMost(1f)).fastCoerceAtMost(1f + 6.dp.toPx() / height)
        }
    },
    onDrawSurface = { drawRect(surfaceColor) }
).then(highlight?.modifier ?: Modifier)
