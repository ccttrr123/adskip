package io.github.adskip

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.catalog.components.liquidButton
import com.kyant.backdrop.catalog.components.rememberButtonHighlight

/** 保留 XML 的位置、可见性和统计展开动画，交互与无障碍语义只交给内部按钮。 */
class GlassActionView(context: Context, attrs: AttributeSet) : AbstractComposeView(context, attrs) {
    internal var backdrop by mutableStateOf<Backdrop?>(null)
    var text by mutableStateOf("")
    var available by mutableStateOf(true)
    var onAction: () -> Unit = {}
    private val tint: Color
    private val primary: Boolean

    init {
        val style = context.obtainStyledAttributes(attrs, R.styleable.GlassActionView)
        try {
            text = style.getString(R.styleable.GlassActionView_android_text).orEmpty()
            tint = Color(style.getColor(R.styleable.GlassActionView_android_textColor,
                context.getColor(R.color.glass_action)))
            primary = style.getBoolean(R.styleable.GlassActionView_filledAction, false)
        } finally {
            style.recycle()
        }
    }

    @Composable
    override fun Content() {
        val layer = backdrop
        val highlight = rememberButtonHighlight(layer != null && available)
        val night = isSystemInDarkTheme()
        val foreground = when {
            !primary -> tint
            night -> Color(0xFF111827)
            else -> Color.White
        }
        val fill = if (primary) tint else colorResource(R.color.glass_button)
        val surface = if (layer != null) {
            val wash = when {
                primary -> fill.copy(alpha = 0.94f)
                night -> Color(0x66121212)
                else -> Color(0x66FAFAFA)
            }
            Modifier.liquidButton(layer, highlight, wash)
        } else {
            Modifier.clip(CircleShape).background(fill)
                .border(0.8.dp, colorResource(R.color.glass_rim), CircleShape)
        }
        Box(
            Modifier.widthIn(min = 64.dp).padding(horizontal = 4.dp, vertical = 7.dp)
                .then(surface)
                .clickable(
                    interactionSource = null, indication = if (layer == null) LocalIndication.current else null,
                    enabled = available, role = Role.Button, onClick = { onAction() }
                )
                .then(highlight?.gestureModifier ?: Modifier)
                .heightIn(min = 34.dp).padding(horizontal = 12.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            BasicText(text, style = TextStyle(
                color = if (available) foreground else foreground.copy(alpha = 0.42f),
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center
            ))
        }
    }
}
