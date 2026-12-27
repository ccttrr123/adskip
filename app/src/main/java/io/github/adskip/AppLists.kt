package io.github.adskip

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.isVisible
import com.google.android.material.color.MaterialColors
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.catalog.components.rememberButtonHighlight
import com.kyant.backdrop.catalog.components.LiquidToggle
import io.github.adskip.databinding.ActivityMainBinding
import io.github.adskip.engine.AppRule
import io.github.adskip.engine.AppStat
import io.github.adskip.engine.StatsReport
import kotlin.math.roundToInt

/** 一次 Activity 生命周期内，同一个应用只解码一次，图标缺失也记入缓存。 */
internal class AppIcons(context: Context) {
    private val pm = context.packageManager
    private val size = (36 * context.resources.displayMetrics.density).roundToInt()
    private val cache = mutableMapOf<String, Bitmap?>()

    operator fun get(pkg: String): Bitmap? {
        if (pkg !in cache) {
            cache[pkg] = try {
                pm.getApplicationIcon(pkg).toBitmap(size, size)
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }
        }
        return cache[pkg]
    }
}

internal class AppLists(
    private val binding: ActivityMainBinding,
    private val icons: AppIcons,
    private val nameOf: (String) -> String,
    private val glassBackdrop: () -> Backdrop?,
    private val setRule: (String, Boolean) -> Unit
) {
    private val accent = Color(MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorPrimary))
    private val ink = Color(MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOnSurface))
    private val secondary = Color(MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOnSurfaceVariant))
    private var snapshot: Map<String, AppStat>? = null
    private var rows by mutableStateOf(emptyList<StatsRow>())
    var rules by mutableStateOf(emptyList<AppRule>())

    init {
        binding.rulesContainer.setContent {
            val backdrop = glassBackdrop()
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                for (rule in rules) key(rule.pkg) {
                    val name = rule.name ?: rule.pkg
                    Row(Modifier.fillMaxWidth().heightIn(min = 62.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Badge(rule.pkg, name)
                        Description(name, rule.pkg, packageName = true)
                        LiquidToggle(
                            checked = rule.enabled,
                            onSelect = { setRule(rule.pkg, it) },
                            backdrop = backdrop,
                            accentColor = accent,
                            modifier = Modifier.semantics { contentDescription = name }
                        )
                    }
                }
            }
        }
        binding.appStats.setContent {
            Column(Modifier.fillMaxWidth()) {
                for (row in rows) key(row.pkg) { StatItem(row) }
            }
        }
    }

    fun showStats(stats: Map<String, AppStat>) {
        if (stats == snapshot) return
        snapshot = stats
        rows = statsRows(stats, nameOf)
        val hasStats = rows.isNotEmpty()
        binding.statsEmptyText.isVisible = !hasStats
        binding.copyStatsButton.isVisible = hasStats
        binding.resetStatsButton.isVisible = hasStats
        binding.appStats.isVisible = hasStats
        val diagnostics = StatsReport.diagnostics(stats.values)
        binding.statsDiagnostics.text = diagnostics
        binding.statsDiagnostics.isVisible = diagnostics.isNotEmpty()
    }

    @Composable
    private fun Badge(pkg: String?, name: String) {
        val bitmap = pkg?.let { icons[it] }
        val shape = RoundedCornerShape(10.dp)
        if (bitmap != null) {
            Image(remember(bitmap) { bitmap.asImageBitmap() }, null, Modifier.size(36.dp).clip(shape))
        } else {
            Box(Modifier.size(36.dp).background(accent.copy(alpha = 0.12f), shape),
                contentAlignment = Alignment.Center) {
                if (pkg == null) {
                    Image(painterResource(R.drawable.tab_stats), null, Modifier.size(22.dp),
                        colorFilter = ColorFilter.tint(accent))
                } else {
                    BasicText(name.take(1), style = TextStyle(color = accent,
                        fontSize = 16.sp, fontWeight = FontWeight.Bold))
                }
            }
        }
    }

    @Composable
    private fun RowScope.Description(name: String, detail: String, packageName: Boolean = false) {
        Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 6.dp)) {
            BasicText(name, style = TextStyle(color = ink, fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            BasicText(
                detail, style = TextStyle(color = secondary, fontSize = if (packageName) 11.sp else 12.sp),
                maxLines = if (packageName) 1 else 2,
                overflow = if (packageName) TextOverflow.MiddleEllipsis else TextOverflow.Ellipsis
            )
        }
    }

    @Composable
    private fun StatItem(row: StatsRow) {
        var expanded by rememberSaveable { mutableStateOf(false) }
        val angle by animateFloatAsState(if (expanded) 180f else 0f, tween(200))
        val total = row.pkg == null
        val shape = RoundedCornerShape(16.dp)
        val tint = if (total) accent.copy(alpha = 0.10f) else Color.Transparent
        val highlight = rememberButtonHighlight(glassBackdrop() != null)
        Column(Modifier.fillMaxWidth().clip(shape).background(tint)
            .clickable(interactionSource = null,
                indication = if (highlight == null) LocalIndication.current else null,
                role = Role.Button, onClickLabel = if (expanded) "收起详情" else "展开详情") {
                expanded = !expanded
            }
            .then(highlight?.modifier ?: Modifier)
            .then(highlight?.gestureModifier ?: Modifier)
            .semantics { stateDescription = if (expanded) "已展开" else "已收起" }
            .animateContentSize(tween(220)).padding(horizontal = 8.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                Badge(row.pkg, row.name)
                Description(row.name, if (row.ads == 0) "未检测到广告" else "广告 ${row.ads} 次 · 跳过 ${row.successes} 次")
                BasicText(row.rate, Modifier.semantics { contentDescription = "成功率 ${row.rate}" },
                    style = TextStyle(color = if (row.ads == 0) secondary else accent,
                        fontSize = 16.sp, fontWeight = FontWeight.Bold))
                Spacer(Modifier.width(6.dp))
                Canvas(Modifier.size(16.dp).rotate(angle)) {
                    val mid = Offset(size.width * 0.5f, size.height * 0.64f)
                    val y = size.height * 0.36f
                    drawLine(secondary, Offset(size.width * 0.22f, y), mid, 1.6.dp.toPx(), StrokeCap.Round)
                    drawLine(secondary, Offset(size.width * 0.78f, y), mid, 1.6.dp.toPx(), StrokeCap.Round)
                }
            }
            if (expanded) {
                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    Metric("启动", row.launches)
                    Metric("点击", row.clicks)
                    Metric("失败", row.failures)
                    Metric("疑似误点", row.misclicks)
                }
            }
        }
    }

    @Composable
    private fun RowScope.Metric(title: String, count: Int) {
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(count.toString(), style = TextStyle(color = ink, fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold))
            BasicText(title, style = TextStyle(color = secondary, fontSize = 12.sp))
        }
    }
}
