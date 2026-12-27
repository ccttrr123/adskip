package io.github.adskip

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.catalog.components.LiquidToggle
import io.github.adskip.util.ThemePrefs
import kotlin.math.roundToInt

@Composable
internal fun ThemeControls(enabled: Boolean, accent: Color, ink: Color, onGlassChange: (Boolean) -> Unit) {
    // 让 ComposeView 覆盖卡片全宽，缩进放在内部。放大的滑块可以画进两侧留白。
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        NightPicker(accent)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val label = stringResource(R.string.liquid_glass)
            BasicText(label, Modifier.weight(1f),
                style = TextStyle(color = ink, fontSize = 14.sp, fontWeight = FontWeight.Bold))
            LiquidToggle(
                checked = enabled,
                onSelect = onGlassChange,
                backdrop = rememberCanvasBackdrop { drawRect(accent.copy(alpha = 0.12f)) },
                accentColor = accent,
                modifier = Modifier.semantics { contentDescription = label }
            )
        }
    }
}

@Composable
private fun NightPicker(accent: Color) {
    val context = LocalContext.current
    val labels = listOf(R.string.theme_follow, R.string.theme_light, R.string.theme_dark)
    val modes = listOf(ThemePrefs.FOLLOW_SYSTEM, ThemePrefs.LIGHT, ThemePrefs.DARK)
    var target by remember { mutableIntStateOf(modes.indexOf(ThemePrefs.mode(context)).coerceAtLeast(0)) }
    val indicator = remember { Animatable(target.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    var finger by remember { mutableFloatStateOf(Float.NaN) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val onAccent = if (isSystemInDarkTheme()) Color(0xFF111827) else Color.White
    // 等滑块到位再让 AppCompat 重建界面。连续点按时仅应用最后一次选择。
    LaunchedEffect(target, dragging) {
        if (dragging) return@LaunchedEffect
        if (finger.isFinite()) {
            indicator.snapTo(finger)
            finger = Float.NaN
        }
        if (indicator.value != target.toFloat()) {
            indicator.animateTo(target.toFloat(), tween(210, easing = FastOutSlowInEasing))
        }
        if (modes[target] != ThemePrefs.mode(context)) ThemePrefs.setMode(context, modes[target])
    }
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(48.dp).selectableGroup()
            .pointerInput(rtl) {
                fun position(x: Float): Float {
                    val progress = x / size.width
                    val index = (if (rtl) 1f - progress else progress) * modes.size - 0.5f
                    return index.coerceIn(0f, modes.lastIndex.toFloat())
                }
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
            .width(segment).padding(horizontal = 3.dp).height(34.dp).background(accent, CircleShape))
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
