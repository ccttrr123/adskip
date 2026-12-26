package io.github.adskip.engine

import com.google.gson.Gson
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class DaySummary(
    val day: Long,
    val ads: Int = 0,
    val skipped: Int = 0,
    val savedSeconds: Int = 0
)

enum class SkipResult(val label: String) {
    SUCCESS("跳过成功"), EXTRA("额外点击生效"), FAILED("点击未生效"),
    UNCONFIRMED("未确认"), MISCLICK("疑似误点")
}

/** 仅记录判定元数据，界面文字和节点树不进入历史。 */
data class SkipRecord(
    val pkg: String,
    val timestamp: Long,
    val launchDelayMs: Long,
    val countdown: Int?,
    val byCoordinates: Boolean,
    val result: SkipResult,
    val reason: UnconfirmedReason? = null
)

class SkipHistory {
    private val days = mutableListOf<DaySummary>()
    private val recent = mutableListOf<SkipRecord>()

    fun week(today: LocalDate = LocalDate.now()): List<DaySummary> {
        val end = today.toEpochDay()
        return (end - 6..end).map { date -> days.find { it.day == date } ?: DaySummary(date) }
    }

    fun records(): List<SkipRecord> = recent.toList()

    fun sawAd(day: Long) {
        val summary = days.find { it.day == day } ?: DaySummary(day)
        days.remove(summary)
        days.add(summary.copy(ads = summary.ads + 1))
        days.removeAll { it.day < day - 6 }
    }

    fun finish(record: SkipRecord, adDay: Long?) {
        recent.add(0, record)
        if (recent.size > LIMIT) recent.removeAt(recent.lastIndex)
        if (record.result != SkipResult.SUCCESS || adDay == null) return
        // 跨午夜校验时，分子和分母都归到首次看到这次广告的日期。
        val index = days.indexOfFirst { it.day == adDay }
        if (index < 0) return
        val summary = days[index]
        days[index] = summary.copy(
            skipped = summary.skipped + 1,
            savedSeconds = summary.savedSeconds + (record.countdown ?: 0)
        )
    }

    fun encode(): String = gson.toJson(this)

    companion object {
        const val LIMIT = 100
        private val gson = Gson()

        fun dayAt(timeMs: Long): Long =
            Instant.ofEpochMilli(timeMs).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

        fun decode(raw: String?): SkipHistory = runCatching {
            val history = gson.fromJson(raw, SkipHistory::class.java) ?: return SkipHistory()
            require(history.recent.size <= LIMIT)
            history.recent.forEach {
                requireNotNull(it.result)
                require(it.pkg.isNotBlank())
            }
            history.week()
            history
        }.getOrElse { SkipHistory() }
    }
}
