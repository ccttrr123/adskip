package io.github.adskip

import io.github.adskip.engine.AppStat
import io.github.adskip.engine.StatsReport

/** pkg 为空表示合计。保持原有报表的排序、成功口径及无广告时的空值。 */
internal data class StatsRow(
    val pkg: String?,
    val name: String,
    val launches: Int,
    val ads: Int,
    val clicks: Int,
    val successes: Int,
    val failures: Int,
    val misclicks: Int,
    val rate: String
)

internal fun statsRows(stats: Map<String, AppStat>, nameOf: (String) -> String): List<StatsRow> {
    val apps = stats.mapNotNull { (pkg, stat) ->
        if (stat.launches == 0 && stat.clicks == 0) return@mapNotNull null
        StatsRow(pkg, nameOf(pkg), stat.launches, stat.adsSeen, stat.clicks, stat.countedOk,
            stat.verifiedFail, stat.suspectedMisclick, stat.successRate?.let { "$it%" } ?: "—")
    }.sortedWith(compareByDescending<StatsRow> { it.ads }
        .thenByDescending { it.successes }.thenByDescending { it.clicks }.thenBy { it.name })
    if (apps.isEmpty()) return emptyList()
    val all = stats.values
    val total = StatsRow(null, "全部应用", all.sumOf { it.launches }, all.sumOf { it.adsSeen },
        all.sumOf { it.clicks }, all.sumOf { it.countedOk }, all.sumOf { it.verifiedFail },
        all.sumOf { it.suspectedMisclick }, if (all.any { it.adsSeen > 0 }) StatsReport.overall(all) else "—")
    return listOf(total) + apps
}
