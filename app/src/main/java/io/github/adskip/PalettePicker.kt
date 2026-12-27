package io.github.adskip

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.catalog.components.liquidButton
import com.kyant.backdrop.catalog.components.rememberButtonHighlight
import io.github.adskip.util.Palette

@Composable
internal fun PalettePicker(
    selected: Palette,
    glass: Boolean,
    accent: Color,
    ink: Color,
    onSelect: (Palette) -> Unit
) {
    val shape = RoundedCornerShape(17.dp)
    val rim = colorResource(R.color.glass_rim)
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        for (palette in Palette.entries) {
            val active = selected == palette
            val gradient = remember(palette) {
                Brush.linearGradient(listOf(Color(palette.start), Color(palette.end)))
            }
            val highlight = rememberButtonHighlight(glass)
            val sample = if (glass) {
                // 色样直接折射该配色的渐变，避免当前壁纸改变待选颜色。
                val backdrop = rememberCanvasBackdrop { drawRect(gradient) }
                Modifier.liquidButton(backdrop, highlight, Color.Transparent, shape)
            } else Modifier.background(gradient, shape)
            Column(
                Modifier.weight(1f).selectable(
                    selected = active, role = Role.RadioButton,
                    interactionSource = null, indication = if (glass) null else LocalIndication.current,
                    onClick = { onSelect(palette) }
                ).then(highlight?.gestureModifier ?: Modifier).padding(top = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.size(48.dp).then(sample).border(
                    if (active) 2.5.dp else 1.dp, if (active) accent else rim, shape
                ))
                Spacer(Modifier.height(7.dp))
                BasicText(palette.title, style = TextStyle(color = if (active) accent else ink, fontSize = 13.sp))
            }
        }
    }
}
