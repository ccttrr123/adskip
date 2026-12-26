package io.github.adskip

import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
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

class Dashboard(
    private val binding: ActivityMainBinding,
    private val appName: (String) -> String
) {
    private val context = binding.root.context
    private val accent = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorPrimary)
    private val ink = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOnSurface)
    private val secondary = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOnSurfaceVariant)
    private val timestamp = DateTimeFormatter.ofPattern("MM/dd  HH:mm")
    private val date = DateTimeFormatter.ofPattern("M 月 d 日")
    private var records: List<SkipRecord>? = null
    private var visibleCount = 8

    init {
        binding.moreRecords.setOnClickListener {
            visibleCount += 10
            showHistory(records.orEmpty())
        }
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
        records = updated
        binding.allRecords.isVisible = updated.isNotEmpty()
        binding.recentList.removeAllViews()
        if (updated.isEmpty()) {
            binding.recentList.addView(text("还没有跳过记录，下次自动点击后会显示在这里。", 13f, secondary))
        }
        updated.take(3).forEach { binding.recentList.addView(recordRow(it)) }
        showHistory(updated)
    }

    private fun showHistory(items: List<SkipRecord>) {
        binding.historyList.removeAllViews()
        binding.historyHint.text = if (items.isEmpty()) {
            "从本次升级起记录自动点击，累计统计见下方。"
        } else {
            "本机保留最近 ${SkipHistory.LIMIT} 次点击，点按记录查看详情。"
        }
        items.take(visibleCount).forEach { binding.historyList.addView(recordRow(it)) }
        binding.moreRecords.isVisible = items.size > visibleCount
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
        val icon = try {
            context.packageManager.getApplicationIcon(record.pkg)
        } catch (_: PackageManager.NameNotFoundException) { null }
        val badge = if (icon != null) {
            ImageView(context).apply { setImageDrawable(icon) }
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
