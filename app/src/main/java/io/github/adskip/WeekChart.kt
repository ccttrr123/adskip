package io.github.adskip

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
import io.github.adskip.engine.DaySummary
import java.time.LocalDate

class WeekChart(context: Context, attrs: AttributeSet) : View(context, attrs) {
    private val density = resources.displayMetrics.density
    private val accent = MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimary)
    private val ink = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = accent
    }
    private val grid = Paint().apply {
        strokeWidth = density
        color = ColorUtils.setAlphaComponent(ink, 32)
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 11f * density
        textAlign = Paint.Align.CENTER
    }
    private val fill = Paint()
    private val curve = Path()
    private val area = Path()
    private var week = emptyList<DaySummary>()
    private var dates = emptyList<String>()

    fun show(days: List<DaySummary>) {
        if (week == days) return
        week = days
        dates = days.map {
            val date = LocalDate.ofEpochDay(it.day)
            if (it == days.last()) "今天" else "${date.monthValue}/${date.dayOfMonth}"
        }
        contentDescription = week.mapIndexed { i, day -> "${dates[i]}跳过${day.skipped}次" }.joinToString("，")
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (h > 0) fill.shader = LinearGradient(0f, 0f, 0f, h - 20f * density,
            ColorUtils.setAlphaComponent(accent, 80), ColorUtils.setAlphaComponent(accent, 0),
            Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        if (week.size != 7) return
        val top = 20f * density
        val bottom = height - 25f * density
        val step = width / 7f
        val peak = week.maxOf { it.skipped }.coerceAtLeast(1)
        fun x(i: Int) = step * (i + 0.5f)
        fun y(i: Int) = bottom - (bottom - top) * week[i].skipped / peak
        for (i in 0..3) {
            val level = top + (bottom - top) * i / 3f
            canvas.drawLine(0f, level, width.toFloat(), level, grid)
        }
        curve.rewind()
        curve.moveTo(x(0), y(0))
        for (i in 1..6) {
            val middle = i * step
            curve.cubicTo(middle, y(i - 1), middle, y(i), x(i), y(i))
        }
        area.set(curve)
        area.lineTo(x(6), bottom)
        area.lineTo(x(0), bottom)
        area.close()
        canvas.drawPath(area, fill)
        canvas.drawPath(curve, line)
        for (i in week.indices) {
            label.color = if (i == 6) accent else ink
            canvas.drawText(dates[i], x(i), height - 3f * density, label)
            canvas.drawText(week[i].skipped.toString(), x(i), y(i) - 8f * density, label)
            if (i == 6) {
                label.color = ColorUtils.setAlphaComponent(accent, 50)
                canvas.drawCircle(x(i), y(i), 7f * density, label)
            }
            label.color = accent
            canvas.drawCircle(x(i), y(i), (if (i == 6) 4f else 2.6f) * density, label)
        }
    }
}
