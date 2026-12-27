package io.github.adskip

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.drawable.GradientDrawable
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import io.github.adskip.util.Palette
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import android.graphics.Color
import android.content.res.Configuration
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.widget.TextView
import androidx.core.content.ContextCompat
import io.github.adskip.databinding.ActivityMainBinding
import io.github.adskip.engine.RuleSet
import io.github.adskip.engine.StatsReport
import io.github.adskip.rules.RuleRepository
import io.github.adskip.service.AdSkipService
import io.github.adskip.util.DebugLog
import io.github.adskip.util.RulePrefs
import io.github.adskip.engine.HeartbeatPolicy
import io.github.adskip.engine.ServiceVerdict
import io.github.adskip.util.ServiceHeartbeat
import io.github.adskip.util.StatsStore
import io.github.adskip.util.ThemePrefs
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var ruleSet: RuleSet = RuleSet()
    private enum class Page { HOME, RULES, STATS, SETTINGS }

    private lateinit var dashboard: Dashboard
    private lateinit var lists: AppLists
    private lateinit var glass: LiquidGlassUi
    private var currentPage = Page.HOME
    private var logsExpanded = false
    private var pulse: ObjectAnimator? = null
    private val backToHome = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = selectPage(Page.HOME)
    }

    /** Android 17 / ColorOS 17 的恢复指引默认折叠，避免首屏过长 */
    private var helpExpanded = false

    private val logListener: (String) -> Unit = {
        if (currentPage == Page.SETTINGS && logsExpanded) renderLog()
        dashboard.render()
        renderStats()
    }

    override fun attachBaseContext(newBase: Context) {
        // 在 AppCompat 选择日夜资源前恢复偏好，避免冷启动时先闪过系统配色。
        ThemePrefs.apply(ThemePrefs.mode(newBase))
        super.attachBaseContext(newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // 保留系统的辅助色，表面色与主色由应用主题控制。
        runCatching {
            com.google.android.material.color.DynamicColors.applyToActivityIfAvailable(this)
            theme.applyStyle(R.style.ThemeOverlay_AdSkip_NeutralSurfaces, true)
        }
        theme.applyStyle(ThemePrefs.palette(this).style, true)
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false

        // 留白随列表滚动，首尾停稳时避开系统栏。
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, 0, bars.right, 0)
            glass.bottomMargin = bars.bottom + dp(8f)
            val tabHeight = resources.getDimensionPixelSize(R.dimen.nav_height)
            binding.pageContent.setPadding(dp(12f), bars.top + dp(14f), dp(12f),
                glass.bottomMargin + tabHeight + dp(16f))
            binding.root.setStatusBarInset(bars.top)
            insets
        }

        // 状态栏/导航栏的图标颜色必须跟随主题。
        // 浅色主题下系统默认画**白色**图标，而我们的背景是浅色 ——
        // 结果就是时间、信号、电量跟背景糊在一起看不清。
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, binding.root).apply {
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }

        // 一键复制日志：真机排查全靠它（手机 logcat 缓冲区一两分钟就被系统日志冲光）
        binding.copyLogButton.setOnClickListener {
            val log = DebugLog.snapshot().takeLast(MAX_LOG_LINES).joinToString("\n")
            if (log.isBlank()) {
                toast(getString(R.string.nothing_to_copy))
            } else {
                val clipboard = getSystemService(ClipboardManager::class.java)
                clipboard?.setPrimaryClip(ClipData.newPlainText("adskip-log", log))
                toast(getString(R.string.log_copied))
            }
        }

        StatsStore.load(this)
        ruleSet = RuleRepository(this).load()

        binding.openSettingsButton.setOnClickListener { openAccessibilitySettings() }
        binding.statusSettingsButton.setOnClickListener { openAccessibilitySettings() }
        binding.copyAdbButton.setOnClickListener { copyAdbCommand() }
        binding.clearLogButton.setOnClickListener {
            confirm(
                R.string.clear_log_confirm_title,
                R.string.clear_log_confirm_message
            ) {
                DebugLog.clear()
                renderLog()
            }
        }
        binding.copyStatsButton.setOnClickListener { copyStats() }
        binding.resetStatsButton.setOnClickListener {
            confirm(
                R.string.reset_stats_confirm_title,
                R.string.reset_stats_confirm_message
            ) {
                StatsStore.reset()
                dashboard.render()
                renderStats()
                toast(getString(R.string.stats_reset))
            }
        }
        val icons = AppIcons(this)
        dashboard = Dashboard(binding, ::displayName, icons, savedInstanceState?.getInt("historyCount"))
        renderPalettePicker()
        glass = LiquidGlassUi(
            binding,
            themeColor(com.google.android.material.R.attr.colorPrimary, getColor(R.color.glass_action)),
            themeColor(com.google.android.material.R.attr.colorOnSurface, Color.GRAY)
        ) { index -> selectPage(Page.entries[index]) }
        glass.restorePositions(savedInstanceState?.getIntArray("pageOffsets"))
        lists = AppLists(binding, icons, ::displayName, { glass.enabled }) { pkg, checked ->
            RulePrefs.setEnabled(this, pkg, checked)
            reloadRules()
        }
        onBackPressedDispatcher.addCallback(this, backToHome)
        binding.allRecords.setOnClickListener { selectPage(Page.STATS, fromTop = true) }
        binding.toggleLogs.setOnClickListener {
            logsExpanded = !logsExpanded
            renderLogPanel()
            if (logsExpanded) binding.mainScroll.post {
                if (currentPage == Page.SETTINGS && logsExpanded) {
                    binding.mainScroll.smoothScrollTo(0, binding.pageContent.height)
                }
            }
        }
        binding.statusDetail.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) renderStatus()
        }

        // Android 17 / ColorOS 17：清理后台会杀掉无障碍服务进程，系统随后把无障碍总开关关掉。
        // 这是系统行为，应用只能把"怎么恢复、怎么预防"清楚地放在界面上（真机证据见 docs/usage-oppo-coloros.md）。
        binding.toggleHelpButton.setOnClickListener {
            helpExpanded = !helpExpanded
            renderHelp()
        }
        binding.copyHelpButton.setOnClickListener {
            clipboard("adskip-help", getString(R.string.help_body))
            toast(getString(R.string.help_copied))
        }

        logsExpanded = savedInstanceState?.getBoolean("logsExpanded") ?: false
        renderLogPanel()
        val savedPage = savedInstanceState?.getString("page")
        selectPage(Page.entries.find { it.name == savedPage } ?: Page.HOME, initial = true)
        helpExpanded = savedInstanceState?.getBoolean("helpExpanded") ?: false
        renderRules()
        renderHelp()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("page", currentPage.name)
        outState.putIntArray("pageOffsets", glass.savePositions())
        outState.putInt("historyCount", dashboard.visibleCount)
        outState.putBoolean("logsExpanded", logsExpanded)
        outState.putBoolean("helpExpanded", helpExpanded)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        DebugLog.addListener(logListener)
        renderStatus()
        renderStats()
        dashboard.render()
        if (currentPage == Page.SETTINGS && logsExpanded) renderLog()
        startHeartbeatTicker()
    }

    override fun onPause() {
        pulse?.cancel()
        pulse = null
        DebugLog.removeListener(logListener)
        // 后台前把统计落盘，避免最后几个计数丢掉
        StatsStore.persistNow()
        stopHeartbeatTicker()
        super.onPause()
    }

    private fun selectPage(page: Page, initial: Boolean = false, fromTop: Boolean = false) {
        if (!initial && page == currentPage) return
        currentPage = page
        backToHome.isEnabled = page != Page.HOME
        glass.navigateTo(page.ordinal, initial, fromTop)
        if (page == Page.SETTINGS && logsExpanded) renderLog()
        updatePulse()
    }

    private fun updatePulse() {
        val dot = binding.statusTitle.compoundDrawablesRelative[0]
        if (currentPage != Page.HOME || dot == null) {
            pulse?.cancel()
            pulse = null
            dot?.alpha = 255
        } else if (pulse == null && ValueAnimator.areAnimatorsEnabled()) {
            pulse = ObjectAnimator.ofInt(dot, "alpha", 255, 125, 255).apply {
                duration = 2400
                repeatCount = 2
                start()
            }
        }
    }

    private fun renderPalettePicker() {
        val selected = binding.root.palette
        val primary = themeColor(com.google.android.material.R.attr.colorPrimary, getColor(R.color.glass_action))
        val normal = themeColor(com.google.android.material.R.attr.colorOnSurface, Color.GRAY)
        for (palette in Palette.entries) {
            val active = selected == palette
            val swatch = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(palette.start, palette.end)).apply {
                setSize(dp(48f), dp(48f))
                cornerRadius = dp(17f).toFloat()
                setStroke(dp(if (active) 2.5f else 1f), if (active) primary else getColor(R.color.glass_rim))
            }
            val button = TextView(this).apply {
                gravity = Gravity.CENTER
                text = palette.title
                textSize = 13f
                setTextColor(if (active) primary else normal)
                setCompoundDrawablesWithIntrinsicBounds(null, swatch, null, null)
                compoundDrawablePadding = dp(7f)
                isSelected = active
                isFocusable = true
                setOnClickListener {
                    if (palette != selected) {
                        ThemePrefs.setPalette(this@MainActivity, palette)
                        recreate()
                    }
                }
            }
            binding.palettePicker.addView(button, LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun renderLogPanel() {
        binding.logPanel.isVisible = logsExpanded
        binding.toggleLogs.text = if (logsExpanded) "收起调试日志" else "查看调试日志"
        if (logsExpanded) renderLog()
    }

    // ------------------------------------------------------------ 渲染

    /** 心跳恢复和服务被关闭时，标题、说明、颜色和按钮须同步更新。 */
    private fun renderStatus() {
        val enabled = isServiceEnabled()
        val age = ServiceHeartbeat.ageMs()
        val verdict = if (enabled) HeartbeatPolicy.classifyService(
            connected = ServiceHeartbeat.isConnected(),
            ageMs = age,
            uptimeMs = uptimeMs(),
            graceMs = HEARTBEAT_GRACE_MS
        ) else null
        val stopped = verdict == ServiceVerdict.STOPPED
        val color = if (stopped) com.google.android.material.R.attr.colorError
            else com.google.android.material.R.attr.colorOnSurface
        val textColor = themeColor(color, binding.statusTitle.currentTextColor)
        binding.statusTitle.setTextColor(textColor)
        val running = verdict == ServiceVerdict.RUNNING
        if (running != (binding.statusTitle.compoundDrawablesRelative[0] != null)) {
            binding.statusTitle.setCompoundDrawablesRelativeWithIntrinsicBounds(
                if (running) R.drawable.service_alive else 0, 0, 0, 0
            )
        }
        updatePulse()
        binding.statusDetail.setTextColor(textColor)
        binding.hintText.visibility = if (enabled) View.GONE else View.VISIBLE
        setStatusActions(working = enabled && !stopped)
        when (verdict) {
            null -> {
                binding.statusTitle.text = "服务未开启"
                binding.statusDetail.text = "开启后才会开始工作"
            }
            ServiceVerdict.CHECKING -> {
                binding.statusTitle.setText(R.string.app_name)
                binding.statusDetail.text = "正在检查服务状态…"
            }
            ServiceVerdict.STOPPED -> {
                binding.statusTitle.text = "服务已停止"
                val lastSeen = if (age >= 0) "最后活跃 ${HeartbeatPolicy.describeAge(age)}。" else ""
                binding.statusDetail.text = lastSeen + "请在无障碍设置里重新开启「广告跳过」。"
            }
            ServiceVerdict.RUNNING -> {
                binding.statusTitle.text = getString(R.string.app_name) + " 正在工作"
                val count = ruleSet.rules.count { it.enabled }
                val summary = "已接管 $count 个应用"
                val detail = binding.statusDetail
                // 按最长的心跳文案决定是否分行，避免秒数在一位和两位间变化时整页跳动。
                val required = detail.paint.measureText("$summary · 最后活跃 88 秒前")
                val separator = if (detail.width > 0 && required > detail.width) "\n" else " · "
                detail.text = "$summary${separator}最后活跃 ${HeartbeatPolicy.describeAge(age)}"
            }
        }
    }

    private fun setStatusActions(working: Boolean) {
        binding.statusSettingsButton.visibility = if (working) View.VISIBLE else View.GONE
        binding.openSettingsButton.visibility = if (working) View.GONE else View.VISIBLE
    }

    /** 从当前主题解析颜色；解析不到就用兜底色 */
    private fun themeColor(attr: Int, fallback: Int): Int {
        val value = android.util.TypedValue()
        if (!theme.resolveAttribute(attr, value, true)) return fallback
        return if (value.resourceId != 0) {
            androidx.core.content.ContextCompat.getColor(this, value.resourceId)
        } else {
            value.data
        }
    }

    private fun uptimeMs(): Long = android.os.SystemClock.elapsedRealtime() - createdAt

    /**
     * 界面可见时每 5 秒刷一次心跳显示：
     * 既能保持"最后活跃 X 秒前"是新的，也能在服务中途被杀时当场变红。
     * 纯内存读取，不产生 IO。
     */
    private fun startHeartbeatTicker() {
        heartbeatHandler.removeCallbacks(heartbeatTicker)
        heartbeatHandler.postDelayed(heartbeatTicker, HEARTBEAT_REFRESH_MS)
    }

    private fun stopHeartbeatTicker() {
        heartbeatHandler.removeCallbacks(heartbeatTicker)
    }

    private fun renderStats() = lists.showStats(StatsStore.snapshot())

    private fun dp(value: Float): Int =
        (value * resources.displayMetrics.density).roundToInt()

    private fun renderRules() {
        val apps = ruleSet.rules.filterNot { it.pkg == DEMO_PKG }
        binding.rulesTitle.text = "${getString(R.string.section_rules)} ${apps.size} 条 · 启用 ${apps.count { it.enabled }}"

        lists.rules = apps
    }

    /** 开关变更后重新加载规则，并按新的启用状态刷新界面 */
    private fun reloadRules() {
        ruleSet = RuleRepository(this).load()
        renderRules()
        renderStatus()
        toast("改动会在你下次打开该应用时生效")
    }

    /**
     * Android 17 / ColorOS 17 的"恢复与预防"指引展开/收起。
     *
     * 为什么单独做成一张卡：这两个版本清理后台会把无障碍服务进程杀掉，系统随后把无障碍
     * 总开关关掉（并标记服务"崩溃"），表现就是"每次清理后台后都要重新开启"。
     * 这是系统行为，应用无法阻止，只能把恢复/预防步骤放在最显眼的位置。
     * 真机证据见 docs/usage-oppo-coloros.md。
     */
    private fun renderHelp() {
        binding.toggleHelpButton.setText(if (helpExpanded) R.string.collapse else R.string.expand)
        binding.helpHint.visibility = if (helpExpanded) View.GONE else View.VISIBLE
        binding.helpBody.visibility = if (helpExpanded) View.VISIBLE else View.GONE
    }

    /**
     * 调试日志渲染（P2-3）。
     *
     * 按行级别给 W/E 上色（I 用默认文字色）：一屏几十行时靠颜色比靠读 " W " 快得多。
     * 行格式是 DebugLog 固定输出 "HH:mm:ss.SSS I/W/E message"，级别字符固定在 index 13。
     */
    private fun renderLog() {
        val followLatest = !binding.logScroll.canScrollVertically(1)
        val lines = DebugLog.snapshot()
        binding.copyLogButton.isEnabled = lines.isNotEmpty()
        binding.clearLogButton.isEnabled = lines.isNotEmpty()
        if (lines.isEmpty()) {
            binding.logText.text = "(暂无日志。开启服务后打开一个有开屏广告的应用，这里会显示判定过程)"
        } else {
            val warning = ContextCompat.getColor(this, R.color.log_warning)
            val error = themeColor(com.google.android.material.R.attr.colorError, 0xFFD32F2F.toInt())
            val styled = SpannableStringBuilder()
            lines.takeLast(MAX_LOG_LINES).forEach { line ->
                if (styled.isNotEmpty()) styled.append('\n')
                val start = styled.length
                styled.append(line)
                val level = line.getOrNull(13)
                val color = when (level) {
                    'W' -> warning
                    'E' -> error
                    else -> 0
                }
                if (color != 0) {
                    styled.setSpan(
                        ForegroundColorSpan(color),
                        start,
                        start + line.length,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }
            binding.logText.text = styled
        }
        if (followLatest) {
            binding.logScroll.post { binding.logScroll.scrollTo(0, binding.logText.height) }
        }
    }

    private fun displayName(pkg: String): String =
        ruleSet.rules.firstOrNull { it.pkg == pkg }?.name ?: pkg

    // ------------------------------------------------------------ 授权

    private fun openAccessibilitySettings() {
        runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .onFailure { toast("无法打开系统设置，请手动进入：设置 → 无障碍") }
    }

    /**
     * 通过 Settings.Secure 判断服务是否启用。
     * 不用 AccessibilityManager.getEnabledAccessibilityServiceList：那个方法在新版本上被标记废弃，
     * 而读 secure 设置没有版本差异，也不需要任何权限。
     */
    private fun isServiceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { it.startsWith("$packageName/", ignoreCase = true) }
    }

    /**
     * Android 13+ 对侧载应用的无障碍开关有"受限设置"限制。
     * 这里给懂的用户一条命令行通路，同时必须如实警告它会覆盖已有列表。
     */
    private fun copyAdbCommand() {
        val component = "$packageName/${AdSkipService::class.java.name}"
        val text = buildString {
            appendLine("# 广告跳过：一次性授权（需要电脑 + USB 调试）")
            appendLine("# 作用：绕过 Android 13+ 对侧载应用的「受限设置」限制")
            appendLine()
            appendLine("adb shell settings put secure enabled_accessibility_services $component")
            appendLine("adb shell settings put secure accessibility_enabled 1")
            appendLine()
            appendLine("# ⚠️ 第一条命令会【覆盖】系统里已有的无障碍服务列表。")
            appendLine("# 如果你已经在使用其它无障碍类应用（如 TalkBack、李跳跳），")
            appendLine("# 请把它的服务名一并写进去，用英文冒号分隔，例如：")
            appendLine("#   enabled_accessibility_services 已有服务包名/服务类名:$component")
        }
        clipboard("adskip-adb", text)
        toast("已复制。注意：该命令会覆盖已有无障碍服务列表")
    }

    // ------------------------------------------------------------ 统计导出

    private fun copyStats() {
        val stats = StatsStore.snapshot()
        if (stats.isEmpty()) {
            toast(getString(R.string.nothing_to_copy))
            return
        }
        clipboard(
            "adskip-stats",
            StatsReport.build(stats, ::displayName, StatsStore.sessionMinutes())
        )
        toast(getString(R.string.stats_copied))
    }

    private fun clipboard(label: String, text: String) {
        val cm = getSystemService(ClipboardManager::class.java)
        if (cm == null) {
            toast("剪贴板不可用")
            return
        }
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    /**
     * 破坏性操作的二次确认（P1-3：清零统计 / 清空日志）。
     *
     * 这两个操作不可恢复，原来和普通按钮同权重，误触代价大；改成
     * TextButton + 弱化色 + 弹窗确认，普通操作（复制/展开）不需要确认。
     */
    private fun confirm(title: Int, message: Int, action: () -> Unit) {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.confirm) { _, _ -> action() }
            .show()
    }

    private val createdAt = android.os.SystemClock.elapsedRealtime()
    private val heartbeatHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val heartbeatTicker = object : Runnable {
        override fun run() {
            renderStatus()
            dashboard.render()
            heartbeatHandler.postDelayed(this, HEARTBEAT_REFRESH_MS)
        }
    }

    private companion object {
        const val MAX_LOG_LINES = 150
        const val DEMO_PKG = "com.example.demo"
        const val HEARTBEAT_REFRESH_MS = 5_000L
        const val HEARTBEAT_GRACE_MS = 4_000L
    }
}
