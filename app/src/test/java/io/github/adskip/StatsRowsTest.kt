package io.github.adskip

import io.github.adskip.engine.AppStat
import io.github.adskip.engine.StatsReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsRowsTest {
    @Test fun emptyStatsDoNotCreateAPlaceholderTotal() {
        assertTrue(statsRows(mapOf("empty" to AppStat())) { it }.isEmpty())
    }

    @Test fun displayExcludesExtraSuccessAndKeepsAllDetailFields() {
        val a = AppStat(launches = 7, clicks = 6, adsSeen = 5, verifiedOk = 4,
            verifiedFail = 1, suspectedMisclick = 1, unpairedOk = 1)
        val b = AppStat(launches = 1, clicks = 1, adsSeen = 1, verifiedOk = 1)
        val data = mapOf("b" to b, "a" to a)
        val result = statsRows(data) { it.uppercase() }
        assertEquals(StatsRow("a", "A", 7, 5, 6, 3, 1, 1, "60%"), result[1])
        assertEquals(StatsRow(null, "全部应用", 8, 6, 7, 4, 1, 1, "66%"), result.first())
        assertEquals(StatsReport.overall(data.values), result.first().rate)
    }

    @Test fun noAdAndZeroSuccessAreDifferent() {
        val rows = statsRows(mapOf("noAd" to AppStat(launches = 6),
            "miss" to AppStat(launches = 1, adsSeen = 1))) { it }
        assertEquals(listOf(null, "miss", "noAd"), rows.map { it.pkg })
        assertEquals(listOf("0%", "0%", "—"), rows.map { it.rate })
    }

    @Test fun nameBreaksTiesAndTotalsIncludeRowsOutsideFilter() {
        val same = AppStat(launches = 3, adsSeen = 1, clicks = 1, verifiedOk = 1)
        val rows = statsRows(mapOf("z" to same, "a" to same, "legacy" to AppStat(adsSeen = 2))) { it }
        assertEquals(listOf(null, "a", "z"), rows.map { it.pkg })
        assertEquals("50%", rows.first().rate)
    }
}
