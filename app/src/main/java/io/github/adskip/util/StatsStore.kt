package io.github.adskip.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import io.github.adskip.engine.AppStat
import io.github.adskip.engine.LaunchRecorder
import io.github.adskip.engine.StatCodec
import io.github.adskip.engine.SkipHistory
import io.github.adskip.engine.SkipRecord
import io.github.adskip.engine.SkipResult
import io.github.adskip.engine.UnconfirmedReason
import java.util.concurrent.ConcurrentHashMap

/**
 * 统计存储：内存里聚合，落到 SharedPreferences，**绝不上传**。
 *
 * 不上传是硬约束而不是选项：这个项目走 F-Droid 分发，
 * 而且它本身需要"读取屏幕内容"这种高敏感权限 —— 一旦有上报能力，
 * 用户就没有理由相信它。所以这里只做本地计数，导出靠用户手动复制。
 */
object StatsStore {

    private const val PREF = "adskip_stats"
    private const val KEY = "stats_v1"
    private const val HISTORY = "history_v1"

    private val stats = ConcurrentHashMap<String, AppStat>()
    private val launchRecorder = LaunchRecorder()
    private data class PendingClick(
        val pkg: String,
        val ad: LaunchRecorder.Ad?,
        val timestamp: Long,
        val delayMs: Long,
        val seconds: Int?,
        val byCoordinates: Boolean
    )
    private var pending: PendingClick? = null
    private var history = SkipHistory()

    fun week() = history.week()
    fun records() = history.records()

    private var appContext: Context? = null
    private var sessionStartMs: Long = System.currentTimeMillis()

    /**
     * 记录一次启动（仅针对规则库里的应用）。
     * 经过 LaunchRecorder 去抖，避免系统弹窗导致的包名抖动把启动数刷高。
     *
     * @return true 表示这次真的计入了启动数。不被计入时（10 秒去抖窗口内）
     *         本次遇到广告也**不许**计入 adsSeen —— 否则成功率的分母会虚高，见 [recordAdSeen]
     */
    fun recordLaunch(pkg: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!launchRecorder.shouldRecord(pkg, nowMs)) return false
        update(pkg) { it.copy(launches = it.launches + 1) }
        return true
    }

    /** 记录一次点击注入 */
    fun recordClick(pkg: String, delayMs: Long, seconds: Int?, byCoordinates: Boolean) {
        pending = PendingClick(pkg, launchRecorder.currentAd(pkg), System.currentTimeMillis(),
            delayMs, seconds?.takeIf { it > 0 }, byCoordinates)
        update(pkg) { it.copy(clicks = it.clicks + 1) }
    }

    /**
     * 本次启动第一次看到可疑跳过目标 —— 成功率的分母（每次启动最多记一次）。
     *
     * 只在**这次启动被计数**时才允许 +1。理由：真机上量到过 `微博 启动=1 有广告=2`，
     * 就是 A →（系统弹窗抢前台）→ A 造成的：探测层认为"新启动"、统计层却被去抖丢掉，
     * 于是广告计数比启动计数还多。分母虚高会把成功率压低，这是**会误导 M1→M2 取舍**的错误。
     */
    fun recordAdSeen(pkg: String, nowMs: Long = System.currentTimeMillis()) {
        if (!launchRecorder.recordAdOnce(pkg, nowMs)) return
        history.sawAd(requireNotNull(launchRecorder.currentAd(pkg)).day)
        update(pkg) { it.copy(adsSeen = it.adsSeen + 1) }
    }

    /** 记录一次校验结论 */
    private fun finish(pkg: String, result: SkipResult, reason: UnconfirmedReason? = null) {
        val click = pending?.takeIf { it.pkg == pkg } ?: return
        pending = null
        val outcome = if (result == SkipResult.SUCCESS && click.ad?.claimSuccess() != true) {
            SkipResult.EXTRA
        } else result
        history.finish(SkipRecord(pkg, click.timestamp, click.delayMs, click.seconds,
            click.byCoordinates, outcome, reason), click.ad?.day)
        update(pkg) { stat ->
            when (outcome) {
                SkipResult.SUCCESS, SkipResult.EXTRA -> stat.withSuccess(outcome == SkipResult.SUCCESS)
                SkipResult.FAILED -> stat.copy(verifiedFail = stat.verifiedFail + 1)
                SkipResult.UNCONFIRMED -> stat.withUnconfirmed(requireNotNull(reason))
                SkipResult.MISCLICK -> stat.copy(suspectedMisclick = stat.suspectedMisclick + 1)
            }
        }
        persistNow()
    }

    fun recordVerified(pkg: String, ok: Boolean) =
        finish(pkg, if (ok) SkipResult.SUCCESS else SkipResult.FAILED)

    fun recordUnconfirmed(pkg: String, reason: UnconfirmedReason) =
        finish(pkg, SkipResult.UNCONFIRMED, reason)

    fun recordMisclick(pkg: String) = finish(pkg, SkipResult.MISCLICK)

    fun snapshot(): Map<String, AppStat> = HashMap(stats)

    fun sessionMinutes(): Long =
        ((System.currentTimeMillis() - sessionStartMs) / 60_000L).coerceAtLeast(0L)

    fun reset() {
        pending = null
        flushScheduled = false
        handler.removeCallbacks(flush)
        stats.clear()
        history = SkipHistory()
        launchRecorder.reset()
        appContext?.getSharedPreferences(PREF, Context.MODE_PRIVATE)?.edit()?.clear()?.apply()
        sessionStartMs = System.currentTimeMillis()
    }

    /** 从磁盘恢复。服务启动时调一次即可 */
    fun load(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        history = SkipHistory.decode(prefs.getString(HISTORY, null))
        val raw = prefs.getString(KEY, null) ?: return
        StatCodec.decode(raw).forEach { (pkg, stat) -> stats[pkg] = stat }
        sessionStartMs = System.currentTimeMillis()
    }

    // ---------------------------------------------------------------- 内部

    private fun update(pkg: String, transform: (AppStat) -> AppStat) {
        stats[pkg] = transform(stats[pkg] ?: AppStat())
        persistDebounced()
    }

    private val handler = Handler(Looper.getMainLooper())
    private var flushScheduled = false
    private val flush = Runnable { persistNow() }

    /**
     * 防抖写入：内容变化事件密集时不可能每次都落盘。
     * 2 秒一次足够（统计丢几秒无所谓），但能避免在主线程上频繁写文件。
     */
    private fun persistDebounced() {
        if (!flushScheduled) flushScheduled = handler.postDelayed(flush, 2_000L)
    }

    /** 服务断开、界面暂停时调一次，确保最后几个计数不丢 */
    fun persistNow() {
        flushScheduled = false
        handler.removeCallbacks(flush)
        val ctx = appContext ?: return
        runCatching {
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY, StatCodec.encode(stats))
                .putString(HISTORY, history.encode())
                .apply()
        }
    }
}
