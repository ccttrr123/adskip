package io.github.adskip

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import androidx.core.graphics.withTranslation
import androidx.core.widget.NestedScrollView

/** 把玻璃边框和内容画进同一个滚动节点，由系统统一处理两端的拉伸和回弹。 */
class PanelScrollView(context: Context, attrs: AttributeSet) : NestedScrollView(context, attrs) {
    private var pendingOffset: Int? = null
    internal val pageOffset get() = pendingOffset ?: scrollY

    internal fun restoreAfterLayout(offset: Int) {
        // 结束上一页可能还没停下的惯性滚动。等新页面量完高度再恢复，避免被短页截断。
        if (isLaidOut) fling(0)
        pendingOffset = offset
        requestLayout()
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        pendingOffset?.let { offset ->
            pendingOffset = null
            scrollTo(0, offset)
        }
    }

    internal var drawPanels: ((Canvas) -> Unit)? = null
        set(value) {
            field = value
            invalidate()
        }

    override fun dispatchDraw(canvas: Canvas) {
        drawPanels?.let { paintPanels ->
            // 玻璃层以视口为原点，边框坐标已包含普通滚动的位移。
            canvas.withTranslation(scrollX.toFloat(), scrollY.toFloat()) { paintPanels(this) }
        }
        super.dispatchDraw(canvas)
    }
}
