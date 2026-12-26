package io.github.adskip.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SkipHistoryTest {
    private val today = LocalDate.of(2026, 12, 25)
    private val day = today.toEpochDay()
    private val click = SkipRecord("pkg", 1000, 215, 4, false, SkipResult.SUCCESS)

    @Test
    fun `没有历史时不从累计次数推算今日成绩`() {
        for (raw in listOf(null, "", "invalid", "{}")) {
            val history = SkipHistory.decode(raw)
            assertTrue(history.records().isEmpty())
            assertEquals(7, history.week(today).size)
            assertTrue(history.week(today).all { it.skipped == 0 })
        }
    }

    @Test
    fun `只为成功匹配的广告累计倒计时并保留重试和未知结果`() {
        val history = SkipHistory()
        history.sawAd(day)
        history.finish(click.copy(result = SkipResult.FAILED), day)
        history.finish(click, day)
        history.finish(click.copy(result = SkipResult.EXTRA), day)
        history.sawAd(day)
        history.finish(click.copy(countdown = null, byCoordinates = true), day)
        history.sawAd(day)
        history.finish(click.copy(result = SkipResult.UNCONFIRMED, reason = UnconfirmedReason.MOVED), day)
        val restored = SkipHistory.decode(history.encode())
        assertEquals(DaySummary(day, 3, 2, 4), restored.week(today).last())
        assertEquals(history.records(), restored.records())
        assertEquals(UnconfirmedReason.MOVED, restored.records().first().reason)
    }

    @Test
    fun `午夜后的校验归入广告首次出现日`() {
        val history = SkipHistory()
        history.sawAd(day - 1)
        history.finish(click, day - 1)
        assertEquals(DaySummary(day - 1, 1, 1, 4), history.week(today)[5])
        assertEquals(DaySummary(day), history.week(today).last())
    }

    @Test
    fun `七天窗口独立于最近一百次点击`() {
        val history = SkipHistory()
        history.sawAd(day - 7)
        repeat(105) {
            history.sawAd(day)
            history.finish(click.copy(timestamp = it.toLong()), day)
        }
        val restored = SkipHistory.decode(history.encode())
        assertEquals(100, restored.records().size)
        assertEquals(104L, restored.records().first().timestamp)
        assertEquals(5L, restored.records().last().timestamp)
        assertEquals(105, restored.week(today).sumOf { it.skipped })
        assertEquals(0, restored.week(today.plusDays(7)).sumOf { it.ads })
    }
}
