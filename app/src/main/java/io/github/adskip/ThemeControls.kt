package io.github.adskip

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.catalog.components.LiquidBottomTab
import com.kyant.backdrop.catalog.components.LiquidBottomTabs
import com.kyant.backdrop.catalog.components.LiquidToggle
import io.github.adskip.util.ThemePrefs
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun ThemeControls(
    enabled: Boolean,
    backdrop: Backdrop?,
    accent: Color,
    ink: Color,
    onGlassChange: (Boolean, Offset) -> Unit,
    onGlassSettled: suspend (Boolean) -> Unit,
    onNightChange: suspend (Int, Offset) -> Unit
) {
    // 让 ComposeView 覆盖卡片全宽，缩进放在内部。放大的滑块可以画进两侧留白。
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        NightPicker(backdrop, accent, ink, onNightChange)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val label = stringResource(R.string.liquid_glass)
            var center by remember { mutableStateOf(Offset.Unspecified) }
            BasicText(label, Modifier.weight(1f),
                style = TextStyle(color = ink, fontSize = 14.sp, fontWeight = FontWeight.Bold))
            LiquidToggle(
                checked = enabled,
                onSelect = { value -> onGlassChange(value, center) },
                backdrop = backdrop,
                pressBackdrop = rememberCanvasBackdrop { drawRect(accent.copy(alpha = 0.12f)) },
                onSettled = onGlassSettled,
                accentColor = accent,
                modifier = Modifier.onGloballyPositioned { center = it.boundsInWindow().center }
                    .semantics { contentDescription = label }
            )
        }
    }
}

@Composable
private fun NightPicker(
    backdrop: Backdrop?,
    accent: Color,
    ink: Color,
    onNightChange: suspend (Int, Offset) -> Unit
) {
    val context = LocalContext.current
    val labels = listOf(R.string.theme_follow, R.string.theme_light, R.string.theme_dark)
    val modes = listOf(ThemePrefs.FOLLOW_SYSTEM, ThemePrefs.LIGHT, ThemePrefs.DARK)
    var target by remember { mutableIntStateOf(modes.indexOf(ThemePrefs.mode(context)).coerceAtLeast(0)) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val strip = Modifier.fillMaxWidth().height(48.dp).selectableGroup()
        .onGloballyPositioned { bounds = it.boundsInWindow() }

    suspend fun applySelection(index: Int) {
        if (modes[index] == ThemePrefs.mode(context)) return
        withFrameNanos { }
        val fraction = (index + 0.5f) / modes.size
        val x = bounds.width * if (rtl) 1f - fraction else fraction
        onNightChange(modes[index], Offset(bounds.left + x, bounds.center.y))
    }

    if (backdrop != null) {
        val surface = colorResource(R.color.nav_surface)
        LiquidBottomTabs(
            selectedTabIndex = { target },
            onTabSelected = { target = it },
            backdrop = backdrop,
            plainColor = surface,
            plainBorder = colorResource(R.color.glass_rim),
            accentColor = accent,
            tabsCount = modes.size,
            barHeight = 40.dp,
            inset = 4.dp,
            modifier = strip,
            pickerInput = { motion ->
                var touching by remember { mutableStateOf(false) }
                // 等到底栏组件的镜片回落，再让 AppCompat 重建界面。
                LaunchedEffect(target, touching, motion) {
                    if (!touching && modes[target] != ThemePrefs.mode(context)) {
                        snapshotFlow {
                            abs(motion.value - target) < 0.01f && motion.pressProgress < 0.02f
                        }.first { it }
                        applySelection(target)
                    }
                }
                Modifier.pointerInput(motion, rtl) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        touching = true
                        motion.press()
                        var next = target
                        try {
                            val x = trackSelection(down) { x ->
                                motion.updateValue(nightIndex(x, size.width, modes.size, rtl))
                            }
                            if (x != null) next = nightIndex(x, size.width, modes.size, rtl).roundToInt()
                        } finally {
                            when {
                                next != target -> target = next
                                motion.targetValue != target.toFloat() -> motion.animateToValue(target.toFloat())
                                else -> motion.release()
                            }
                            touching = false
                        }
                    }
                }
            }
        ) {
            labels.forEachIndexed { index, label ->
                LiquidBottomTab(onClick = { target = index }, modifier = Modifier.semantics {
                    selected = target == index
                }) {
                    BasicText(stringResource(label), style = TextStyle(
                        color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                    ))
                }
            }
        }
        return
    }

    val indicator = remember { Animatable(target.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    var finger by remember { mutableFloatStateOf(Float.NaN) }
    val onAccent = if (isSystemInDarkTheme()) Color(0xFF111827) else Color.White
    LaunchedEffect(target, dragging) {
        if (dragging) return@LaunchedEffect
        if (finger.isFinite()) {
            indicator.snapTo(finger)
            finger = Float.NaN
        }
        if (indicator.value != target.toFloat()) {
            indicator.animateTo(target.toFloat(), tween(300, easing = CubicBezierEasing(0.22f, 0.78f, 0.24f, 1f)))
        }
        applySelection(target)
    }
    BoxWithConstraints(
        strip.pointerInput(rtl) {
            fun position(x: Float) = nightIndex(x, size.width, modes.size, rtl)
            detectHorizontalDragGestures(
                onDragStart = {
                    finger = position(it.x)
                    dragging = true
                },
                onDragCancel = { dragging = false },
                onDragEnd = {
                    target = finger.roundToInt()
                    dragging = false
                }
            ) { change, _ ->
                change.consume()
                finger = position(change.position.x)
            }
        },
        contentAlignment = Alignment.CenterStart
    ) {
        val segment = maxWidth / modes.size
        val position = if (finger.isFinite()) finger else indicator.value
        Box(Modifier.fillMaxWidth().height(40.dp)
            .background(colorResource(R.color.glass_button), CircleShape)
            .border(0.8.dp, colorResource(R.color.glass_rim), CircleShape))
        Box(Modifier.offset { IntOffset((position * segment.toPx()).roundToInt(), 0) }
            .width(segment).padding(horizontal = 3.dp).height(34.dp)
            .graphicsLayer {
                val stretch = abs(position - position.roundToInt()) * 2f
                scaleX = 1f + 0.14f * stretch
                scaleY = 1f - 0.06f * stretch
            }.background(accent, CircleShape))
        Row(Modifier.fillMaxSize()) {
            labels.forEachIndexed { index, label ->
                val active = index == position.roundToInt()
                Box(
                    Modifier.weight(1f).fillMaxHeight().selectable(
                        selected = target == index, role = Role.RadioButton,
                        interactionSource = null, indication = null, onClick = { target = index }
                    ), contentAlignment = Alignment.Center
                ) {
                    BasicText(stringResource(label),
                        style = TextStyle(color = if (active) onAccent else accent,
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
                }
            }
        }
    }
}

private fun nightIndex(x: Float, width: Int, count: Int, rtl: Boolean): Float {
    val progress = x / width
    val index = (if (rtl) 1f - progress else progress) * count - 0.5f
    return index.coerceIn(0f, count - 1f)
}

// 竖滑留给设置页滚动。只有正常抬手时才返回用于选择的横坐标。
private suspend fun AwaitPointerEventScope.trackSelection(
    down: PointerInputChange,
    onDrag: (Float) -> Unit
): Float? {
    var horizontal = false
    while (true) {
        val change = awaitPointerEvent().changes.singleOrNull() ?: return null
        if (change.id != down.id || change.isConsumed) return null
        val delta = change.position - down.position
        if (!horizontal && delta.getDistance() > viewConfiguration.touchSlop) {
            if (abs(delta.y) >= abs(delta.x)) return null
            horizontal = true
        }
        if (!change.pressed) {
            change.consume()
            return if (horizontal) change.position.x else down.position.x
        }
        if (horizontal) {
            onDrag(change.position.x)
            change.consume()
        }
    }
}
