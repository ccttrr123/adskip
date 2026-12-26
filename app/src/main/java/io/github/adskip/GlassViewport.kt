package io.github.adskip

import android.content.Context
import android.content.res.Configuration
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import io.github.adskip.util.ThemePrefs
import io.github.adskip.util.Palette

/** 固定的玻璃背景和顶部渐进虚化，底部手势条由系统悬浮绘制。 */
class GlassViewport(context: Context, attrs: AttributeSet) : FrameLayout(context, attrs) {
    private val density = resources.displayMetrics.density
    private val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES
    val palette = ThemePrefs.palette(context)
    private val baseColor = ColorUtils.blendARGB(
        if (night) 0xFF0A0D17.toInt() else Color.WHITE, palette.end, if (night) 0.09f else 0.14f
    )
    private val lights = mutableListOf<Paint>()
    private val topTint = Paint()
    private var topBand = 0
    private var blur: StatusBarBlur? = null

    fun setStatusBarInset(top: Int) {
        val newTop = if (top > 0) top + (16 * density).toInt() else 0
        if (newTop == topBand) return
        topBand = newTop
        updateStatusBar()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w == 0 || h == 0) return
        lights.clear()
        val scale = minOf(w, h).toFloat()
        fun light(x: Float, y: Float, radius: Float, hue: Int, opacity: Int) {
            val tone = if (night) ColorUtils.blendARGB(hue, baseColor, 0.56f) else hue
            val color = ColorUtils.setAlphaComponent(tone, opacity)
            lights += Paint().apply {
                shader = RadialGradient(x * w, y * h, radius * scale,
                    color, color and 0x00FFFFFF, Shader.TileMode.CLAMP)
            }
        }
        light(0.03f, 0.03f, 0.88f, palette.start, 192)
        light(1.03f, 0.22f, 0.95f, palette.end, 190)
        light(0.12f, 0.61f, 0.82f, if (palette == Palette.GLACIER) 0xFFA4EDE9.toInt() else palette.start, 166)
        light(0.96f, 0.94f, 0.93f, palette.end, 130)
        // 宽阔的弧光在卡片后保持静止，滑动时透过面板边缘可见。
        val glint = if (night) 0x408FCFFF else 0xA8FFFFFF.toInt()
        val clear = glint and 0x00FFFFFF
        lights += Paint().apply {
            shader = RadialGradient(-0.17f * w, -0.18f * h, 1.15f * h,
                intArrayOf(clear, glint, clear, clear, glint, clear),
                floatArrayOf(0.16f, 0.46f, 0.48f, 0.66f, 0.70f, 1f), Shader.TileMode.CLAMP)
        }
        updateStatusBar()
    }

    private fun updateStatusBar() {
        blur = null
        if (width <= 0 || height <= 0 || topBand == 0) return
        if (Build.VERSION.SDK_INT >= 31 && isHardwareAccelerated) {
            blur = StatusBarBlur(width, height, topBand, 9f * density)
        }
        val tint = (baseColor and 0x00FFFFFF) or ((if (blur == null) 240 else 145) shl 24)
        val clear = tint and 0x00FFFFFF
        topTint.shader = LinearGradient(0f, 0f, 0f, topBand.toFloat(), tint, clear, Shader.TileMode.CLAMP)
    }

    private fun drawPage(canvas: Canvas) {
        canvas.drawColor(baseColor)
        lights.forEach { canvas.drawPaint(it) }
        super.dispatchDraw(canvas)
    }

    override fun dispatchDraw(canvas: Canvas) {
        val statusBar = blur
        if (Build.VERSION.SDK_INT >= 31 && canvas.isHardwareAccelerated && statusBar != null) {
            statusBar.draw(canvas, ::drawPage)
        } else {
            drawPage(canvas)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), topBand.toFloat(), topTint)
    }
}

/** 复用同一份绘制指令，只对顶部状态栏区域做 GPU 模糊。 */
@RequiresApi(31)
private class StatusBarBlur(width: Int, height: Int, top: Int, radius: Float) {
    private val page = RenderNode("AdSkip page").also { it.setPosition(0, 0, width, height) }
    private val strip = RenderNode("AdSkip status bar").also { node ->
        val blur = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
        val mask = LinearGradient(0f, 0f, 0f, top.toFloat(),
            intArrayOf(Color.WHITE, Color.WHITE, Color.TRANSPARENT),
            floatArrayOf(0f, 0.48f, 1f), Shader.TileMode.CLAMP)
        node.setPosition(0, 0, width, top)
        node.setRenderEffect(RenderEffect.createBlendModeEffect(
            blur, RenderEffect.createShaderEffect(mask), BlendMode.DST_IN
        ))
    }

    fun draw(canvas: Canvas, drawPage: (Canvas) -> Unit) {
        val recording = page.beginRecording()
        try {
            drawPage(recording)
        } finally {
            page.endRecording()
        }
        canvas.drawRenderNode(page)
        strip.beginRecording().drawRenderNode(page)
        strip.endRecording()
        canvas.drawRenderNode(strip)
    }
}
