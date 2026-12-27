package io.github.adskip

import android.animation.ValueAnimator
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.animation.doOnEnd
import androidx.core.graphics.ColorUtils
import androidx.core.view.doOnPreDraw
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.adskip.databinding.ActivityMainBinding
import io.github.adskip.engine.SkipHistory
import io.github.adskip.engine.SkipRecord
import io.github.adskip.engine.SkipResult
import io.github.adskip.util.StatsStore
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

internal class Dashboard(
    private val binding: ActivityMainBinding,
    private val appName: (String) -> String,
    private val icons: AppIcons,
    initialCount: Int?
) {
    private val context = binding.root.context
    private val accent = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorPrimary)
    private val ink = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOnSurface)
    private val secondary = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOnSurfaceVariant)
    private val timestamp = DateTimeFormatter.ofPattern("MM/dd  HH:mm")
    private val date = DateTimeFormatter.ofPattern("M 月 d 日")
    private var records: List<SkipRecord>? = null
    var visibleCount = (initialCount ?: INITIAL_COUNT).coerceIn(INITIAL_COUNT, SkipHistory.LIMIT)
        private set
    private var collapseAnimation: ValueAnimator? = null

    private companion object {
        const val INITIAL_COUNT = 8
        const val PAGE_SIZE = 10
        val EXPAND_EASING = PathInterpolator(0.22f, 0.68f, 0.28f, 1f)
        val COLLAPSE_EASING = PathInterpolator(0.32f, 0f, 0.18f, 1f)
    }

    init {
        binding.moreRecords.setOnClickListener { expandHistory() }
        val collapse = View.OnClickListener { collapseHistory() }
        binding.collapseRecords.setOnClickListener(collapse)
        binding.collapseHistoryTop.setOnClickListener(collapse)
    }

    private fun expandHistory() {
        if (collapseAnimation != null) return
        val list = binding.historyList
        val firstNew = list.childCount
        val animate = ValueAnimator.areAnimatorsEnabled() && list.isLaidOut
        if (animate) {
            // 只过渡统计卡片的布局，不改变外层滚动位置。
            val transition = TransitionSet().apply {
                addTransition(ChangeBounds())
                addTransition(Fade(Fade.IN)
                    .addTarget(binding.collapseHistoryTop)
                    .addTarget(binding.collapseRecords))
                duration = 300L
                interpolator = EXPAND_EASING
            }
            TransitionManager.beginDelayedTransition(binding.statsPage, transition)
        }
        visibleCount += PAGE_SIZE
        updateHistoryRows()
        if (!animate) return

        // 与 ChangeBounds 在同一帧起步，避免布局耗时占用淡入时间。
        list.doOnPreDraw {
            if (collapseAnimation != null) return@doOnPreDraw
            for (index in firstNew until list.childCount) {
                val row = list.getChildAt(index)
                row.alpha = 0f
                row.translationY = dp(10).toFloat()
                row.animate().alpha(1f).translationY(0f)
                    .setStartDelay((index - firstNew) * 16L)
                    .setDuration(210L)
                    .setInterpolator(EXPAND_EASING)
                    .start()
            }
        }
    }

    private fun collapseHistory() {
        val list = binding.historyList
        if (collapseAnimation != null || list.childCount <= INITIAL_COUNT) return
        TransitionManager.endTransitions(binding.statsPage)
        val startHeight = list.height
        val endHeight = list.getChildAt(INITIAL_COUNT - 1).bottom + list.paddingBottom
        if (!ValueAnimator.areAnimatorsEnabled() || endHeight <= 0 || startHeight <= endHeight) {
            finishCollapse()
            return
        }

        // 保留待收起的行直到动画结束，让列表裁剪和回到顶部同步进行。
        val startScroll = binding.mainScroll.scrollY
        val extraRows = (INITIAL_COUNT until list.childCount).map { list.getChildAt(it) }
        extraRows.forEach { row ->
            row.animate().cancel()
            // 固定即将移除的行高，避免父布局缩短时把文字和图标挤在一起。
            row.updateLayoutParams { height = row.height }
        }
        val shift = dp(8)
        collapseAnimation = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 270L
            interpolator = COLLAPSE_EASING
            addUpdateListener { animator ->
                val progress = animator.animatedFraction
                val remaining = 1f - progress
                list.updateLayoutParams {
                    height = endHeight + ((startHeight - endHeight) * remaining).roundToInt()
                }
                if (binding.statsPage.isShown) {
                    binding.mainScroll.scrollTo(0, (startScroll * remaining).roundToInt())
                }
                binding.collapseHistoryTop.alpha = remaining
                binding.collapseRecords.alpha = remaining
                extraRows.forEach { row ->
                    row.alpha = minOf(row.alpha, remaining)
                    row.translationY = shift * progress
                }
            }
            doOnEnd { finishCollapse() }
        }
        collapseAnimation?.start()
    }

    private fun finishCollapse() {
        collapseAnimation = null
        visibleCount = INITIAL_COUNT
        updateHistoryRows()
        binding.historyList.updateLayoutParams { height = ViewGroup.LayoutParams.WRAP_CONTENT }
        binding.collapseHistoryTop.alpha = 1f
        binding.collapseRecords.alpha = 1f
        if (binding.statsPage.isShown) binding.mainScroll.scrollTo(0, 0)
    }

    fun render() {
        val week = StatsStore.week()
        val today = week.last()
        binding.todayDate.text = LocalDate.ofEpochDay(today.day).format(date)
        binding.todaySkipped.text = today.skipped.toString()
        binding.todayRate.text = if (today.ads == 0) "—" else "${today.skipped * 100 / today.ads}%"
        binding.todayTime.text = when {
            today.savedSeconds == 0 && today.skipped > 0 -> "—"
            today.savedSeconds < 60 -> "${today.savedSeconds} 秒"
            else -> "${today.savedSeconds / 60}分${today.savedSeconds % 60}秒"
        }
        binding.weekChart.show(week)
        val updated = StatsStore.records()
        if (updated == records) return
        collapseAnimation?.end()
        records = updated
        binding.allRecords.isVisible = updated.isNotEmpty()
        binding.recentList.removeAllViews()
        if (updated.isEmpty()) {
            binding.recentList.addView(text("还没有跳过记录，下次自动点击后会显示在这里。", 13f, secondary))
        }
        updated.take(3).forEach { binding.recentList.addView(recordRow(it)) }
        if (updated.size <= INITIAL_COUNT) visibleCount = INITIAL_COUNT
        binding.historyList.removeAllViews()
        binding.historyHint.text = if (updated.isEmpty()) {
            "从本次升级起记录自动点击，累计统计见下方。"
        } else {
            "本机保留最近 ${SkipHistory.LIMIT} 次点击，点按记录查看详情。"
        }
        updateHistoryRows()
    }

    private fun updateHistoryRows() {
        val items = records.orEmpty()
        val list = binding.historyList
        val count = minOf(visibleCount, items.size)
        // 只在列表尾部增减记录，展开时保留原有行和滚动位置。
        if (list.childCount > count) list.removeViews(count, list.childCount - count)
        for (index in list.childCount until count) {
            list.addView(recordRow(items[index]))
        }
        val expanded = count > INITIAL_COUNT
        binding.moreRecords.isVisible = count < items.size
        binding.collapseHistoryTop.isInvisible = !expanded
        binding.collapseRecords.isVisible = expanded
    }

    private fun text(value: String, size: Float, tint: Int) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(tint)
    }

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    private fun recordRow(record: SkipRecord): View {
        val name = appName(record.pkg)
        val time = Instant.ofEpochMilli(record.timestamp).atZone(ZoneId.systemDefault())
        val result = record.reason?.label ?: record.result.label
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            isFocusable = true
            setOnClickListener { showDetails(record, name, time.format(timestamp)) }
        }
        val icon = icons[record.pkg]
        val badge = if (icon != null) {
            ImageView(context).apply {
                setImageBitmap(icon)
                background = GradientDrawable().apply { cornerRadius = dp(10).toFloat() }
                clipToOutline = true
            }
        } else {
            text(name.take(1), 16f, accent).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    cornerRadius = dp(11).toFloat()
                    setColor(ColorUtils.setAlphaComponent(accent, 30))
                }
            }
        }
        row.addView(badge, dp(34), dp(34))
        val info = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(6), 0)
            addView(text(name, 14f, ink).apply {
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            addView(text(time.format(timestamp), 12f, secondary))
        }
        row.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val color = when (record.result) {
            SkipResult.SUCCESS -> accent
            SkipResult.MISCLICK, SkipResult.FAILED -> context.getColor(R.color.log_warning)
            else -> secondary
        }
        row.addView(text(result, 13f, color).apply {
            maxWidth = dp(115)
            gravity = Gravity.END
        })
        return row
    }

    private fun showDetails(record: SkipRecord, name: String, time: String) {
        val detail = buildString {
            appendLine("$time  ·  ${record.result.label}")
            record.reason?.let { appendLine("未确认原因  ${it.label}") }
            appendLine()
            appendLine("识别方式  " + if (record.byCoordinates) "预设坐标" else "匹配按钮文字")
            appendLine("点击时机  " + if (record.launchDelayMs == 0L) "首次检测到前台时"
                else "检测到前台后 ${record.launchDelayMs} 毫秒")
            if (record.result == SkipResult.SUCCESS) {
                append("预计节省  " + (record.countdown?.let { "$it 秒" } ?: "未读到倒计时"))
            } else if (record.result == SkipResult.EXTRA) {
                append("这次点击未匹配到独立广告，未计入跳过次数。")
            }
        }
        MaterialAlertDialogBuilder(context).setTitle(name).setMessage(detail.trim())
            .setPositiveButton("完成", null).show()
    }
}
