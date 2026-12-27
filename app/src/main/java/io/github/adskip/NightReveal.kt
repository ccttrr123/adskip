package io.github.adskip

import android.animation.ValueAnimator
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ComposeShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.Window
import android.view.animation.PathInterpolator
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.core.animation.doOnEnd
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.ViewModel
import io.github.adskip.util.ThemePrefs
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.hypot
import kotlin.math.max

/** AppCompat 在日夜切换时重建 Activity。仅在内存中传递本应用切换前的画面。 */
internal class NightReveal : ViewModel() {
    private var pending: ThemeFrame? = null
    private val handler = Handler(Looper.getMainLooper())
    private val expire = Runnable { pending = null }

    suspend fun change(window: Window, root: GlassViewport, mode: Int, origin: Offset) {
        clearFrame()
        pending = captureThemeFrame(window, root, origin)
        // 从显式日夜模式改为相同外观的跟随系统时，可能不发生重建。
        if (pending != null) handler.postDelayed(expire, 2000)
        ThemePrefs.setMode(root.context, mode)
    }

    fun reveal(root: GlassViewport) {
        val frame = pending ?: return
        clearFrame()
        if (isNight(root) != frame.night) root.doOnPreDraw { frame.reveal(root) }
    }

    private fun clearFrame() {
        handler.removeCallbacks(expire)
        pending = null
    }

    override fun onCleared() = clearFrame()
}

private fun isNight(view: View) =
    (view.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES

/** 仅复制本窗口。日夜切换跨 Activity 使用，玻璃切换在当前页面直接使用。 */
internal suspend fun captureThemeFrame(window: Window, root: GlassViewport, origin: Offset): ThemeFrame? {
    if (!ValueAnimator.areAnimatorsEnabled() || !root.isShown || !root.isLaidOut ||
        root.width.toLong() * root.height !in 1L..5_000_000L || !origin.isSpecified
    ) return null
    val location = IntArray(2)
    root.getLocationInWindow(location)
    val bounds = Rect(location[0], location[1], location[0] + root.width, location[1] + root.height)
    val center = Offset(origin.x - bounds.left, origin.y - bounds.top)
    val image = Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888)
    val copied = suspendCancellableCoroutine { continuation ->
        try {
            PixelCopy.request(window, bounds, image, { result ->
                continuation.resume(result == PixelCopy.SUCCESS)
            }, root.handler)
        } catch (_: IllegalArgumentException) {
            continuation.resume(false)
        }
    }
    return if (copied && root.isAttachedToWindow) ThemeFrame(image, center, isNight(root)) else null
}

internal class ThemeFrame(private val image: Bitmap, private val center: Offset, val night: Boolean) {
    fun reveal(root: GlassViewport, fromSwitch: Boolean = false) {
        if (!ValueAnimator.areAnimatorsEnabled() || root.width != image.width || root.height != image.height) return
        root.cancelReveal?.invoke()
        val cover = RevealCover(root, image, center, fromSwitch)
        cover.layout(0, 0, root.width, root.height)
        cover.expand(0f)
        root.overlay.add(cover)
        fun finish() {
            root.overlay.remove(cover)
            root.cancelReveal = null
        }
        val animation = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (fromSwitch) 480L else 560L
            interpolator = if (fromSwitch) PathInterpolator(0.25f, 0.18f, 0.43f, 1f)
                else PathInterpolator(0.22f, 0.62f, 0.26f, 1f)
            addUpdateListener { cover.expand(it.animatedFraction) }
            doOnEnd { finish() }
        }
        val cancel = { if (animation.isStarted) animation.cancel() else finish() }
        root.cancelReveal = cancel
        if (fromSwitch) {
            // 先让页面提交更换材质后的第一帧，再计时，避免重建玻璃层时跳帧。
            root.doOnPreDraw {
                root.postOnAnimation { if (root.cancelReveal === cancel) animation.start() }
            }
        } else {
            animation.start()
        }
    }
}

/** 从开关切换时，第一帧就露出整个滑块，让真实的拖动和回弹连续播放。 */
private class RevealCover(root: View, image: Bitmap, private val center: Offset, fromSwitch: Boolean) :
    View(root.context) {
    private val feather = if (fromSwitch) 0.73f else 0.90f
    private val start = if (fromSwitch) 36f * resources.displayMetrics.density / feather else 1f
    private val radius = hypot(max(center.x, image.width - center.x),
        max(center.y, image.height - center.y)) / feather
    private val transform = Matrix()
    private val mask = RadialGradient(0f, 0f, 1f,
        intArrayOf(0, 0, 0xFFFFFFFF.toInt()), floatArrayOf(0f, feather, 1f), Shader.TileMode.CLAMP)
    private val brush = Paint().apply {
        shader = ComposeShader(BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP),
            mask, PorterDuff.Mode.DST_IN)
    }
    private val glint = if (fromSwitch) Paint().apply {
        shader = RadialGradient(0f, 0f, 1f, intArrayOf(0, 0, 0x17FFFFFF, 0),
            floatArrayOf(0f, 0.67f, 0.83f, 1f), Shader.TileMode.CLAMP)
    } else null

    fun expand(progress: Float) {
        val scale = start + (radius - start) * progress
        transform.setScale(scale, scale)
        transform.postTranslate(center.x, center.y)
        mask.setLocalMatrix(transform)
        glint?.shader?.setLocalMatrix(transform)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), brush)
        glint?.let { canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), it) }
    }
}
