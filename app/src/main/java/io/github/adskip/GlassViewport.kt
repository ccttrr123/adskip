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
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import io.github.adskip.util.Palette
import io.github.adskip.util.ThemePrefs
import kotlin.math.ceil
import kotlin.math.roundToInt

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
    internal var cancelReveal: (() -> Unit)? = null
    internal var touchSequence = 0
        private set

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        // 点击、拖动或滚动下一项时立刻交还实时画面。
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            touchSequence++
            cancelReveal?.invoke()
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        cancelReveal?.invoke()
        super.onDetachedFromWindow()
    }

    fun setStatusBarInset(top: Int) {
        val newTop = if (top > 0) top + (16 * density).toInt() else 0
        if (newTop == topBand) return
        topBand = newTop
        updateStatusBar()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cancelReveal?.invoke()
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
            blur = StatusBarBlur(width, height, topBand, density)
        }
        val tint = ColorUtils.setAlphaComponent(baseColor, if (blur == null) 220 else 130)
        topTint.shader = smoothFade(tint, 0f, topBand.toFloat())
    }

    internal fun drawBackgroundLights(canvas: Canvas) {
        canvas.drawColor(baseColor)
        lights.forEach { canvas.drawPaint(it) }
    }

    private fun drawPage(canvas: Canvas) {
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

/** 两端斜率平缓，避免虚化或底色在同一条扫描线上突然停止变化。仅在尺寸变化时创建。 */
private fun smoothFade(color: Int, startY: Float, endY: Float): LinearGradient {
    val steps = 16
    val colors = IntArray(steps + 1) { index ->
        val t = index.toFloat() / steps
        val opacity = 1f - t * t * (3f - 2f * t)
        ColorUtils.setAlphaComponent(color, (Color.alpha(color) * opacity).roundToInt())
    }
    return LinearGradient(0f, startY, 0f, endY, colors, null, Shader.TileMode.CLAMP)
}

/** 复用同一份绘制指令，只对顶部状态栏区域做 GPU 模糊。 */
@RequiresApi(31)
private class StatusBarBlur(width: Int, height: Int, top: Int, density: Float) {
    private val page = RenderNode("AdSkip page").also { it.setPosition(0, 0, width, height) }
    private val strip = RenderNode("AdSkip status bar").also { node ->
        val radius = 4f * density
        val softRadius = 1.25f * density
        val blur = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
        val soft = RenderEffect.createBlurEffect(softRadius, softRadius, Shader.TileMode.CLAMP)

        // 两档模糊从同一份原图采样。先过渡到轻微模糊，再逐渐露出清晰文字。
        val gradual = RenderEffect.createBlendModeEffect(
            soft, fade(blur, top * 0.28f, top * 0.84f), BlendMode.SRC_OVER
        )
        // 先对可见区域下方的真实内容一起采样，再淡出。避免模糊核重复使用裁切处的最后一行。
        val sampleHeight = minOf(height, top + ceil(3f * radius).toInt())
        node.setPosition(0, 0, width, sampleHeight)
        node.setRenderEffect(fade(gradual, top * 0.36f, top.toFloat()))
    }

    private fun fade(effect: RenderEffect, startY: Float, endY: Float): RenderEffect {
        val mask = RenderEffect.createShaderEffect(smoothFade(Color.WHITE, startY, endY))
        return RenderEffect.createBlendModeEffect(effect, mask, BlendMode.DST_IN)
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
