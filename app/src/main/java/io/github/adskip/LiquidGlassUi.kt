package io.github.adskip

import android.animation.ValueAnimator
import android.view.Window
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.descendants
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.catalog.components.LiquidBottomTab
import com.kyant.backdrop.catalog.components.LiquidBottomTabs
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import io.github.adskip.databinding.ActivityMainBinding
import io.github.adskip.util.Palette
import io.github.adskip.util.ThemePrefs

/** 将现有滚动页放进 Backdrop 的采样层，保留 ViewBinding 及所有页面状态。 */
internal class LiquidGlassUi(
    private val binding: ActivityMainBinding,
    window: Window,
    accentColor: Int,
    textColor: Int,
    onNightChange: suspend (Int, Offset) -> Unit,
    onPaletteChange: (Palette) -> Unit,
    private val selectPage: (Int) -> Unit
) {
    private val accent = Color(accentColor)
    private val ink = Color(textColor)
    private class Tab(val page: android.view.View, val label: Int, val icon: Int)
    private val tabs = listOf(
        Tab(binding.homePage, R.string.nav_home, R.drawable.tab_home),
        Tab(binding.rulesPage, R.string.nav_rules, R.drawable.tab_rules),
        Tab(binding.statsPage, R.string.nav_stats, R.drawable.tab_stats),
        Tab(binding.settingsPage, R.string.nav_settings, R.drawable.tab_settings)
    )
    private val panels = binding.pageContent.descendants.filter { it.tag == "glass_panel" }.toList()
    private val actions = binding.pageContent.descendants.filterIsInstance<GlassActionView>().toList()
    var controlBackdrop by mutableStateOf<Backdrop?>(null)
        private set
    private var panelBounds by mutableStateOf(emptyList<IntRect>())
    private var enabled by mutableStateOf(ThemePrefs.liquidGlass(binding.root.context))
    private var requested by mutableStateOf(enabled)
    private var switchOrigin = Offset.Unspecified
    private var switchGesture = 0
    private var selectedIndex by mutableIntStateOf(0)
    private val scrollPositions = IntArray(tabs.size)
    private var displayedIndex = -1
    var bottomMargin by mutableIntStateOf(0)

    init {
        binding.root.removeView(binding.mainScroll)
        applyMode()
        binding.mainScroll.setOnScrollChangeListener(NestedScrollView.OnScrollChangeListener { _, _, _, _, _ ->
            measurePanels()
        })
        binding.pageContent.viewTreeObserver.addOnGlobalLayoutListener(::measurePanels)
        binding.liquidHost.setContent { Content() }
        binding.palettePicker.setContent {
            PalettePicker(binding.root.palette, enabled, accent, ink, onPaletteChange)
        }
        binding.themeControls.setContent {
            ThemeControls(requested, controlBackdrop, accent, ink, ::changeMode,
                onGlassSettled = { applySelection(window, it) }, onNightChange = onNightChange)
        }
    }

    fun restorePositions(positions: IntArray?) {
        if (positions?.size == tabs.size) positions.copyInto(scrollPositions)
    }

    fun savePositions(): IntArray {
        if (displayedIndex >= 0) scrollPositions[displayedIndex] = binding.mainScroll.pageOffset
        return scrollPositions.copyOf()
    }

    fun navigateTo(index: Int, initial: Boolean, fromTop: Boolean = false) {
        if (fromTop) scrollPositions[index] = 0
        selectedIndex = index
        val animate = !initial && binding.liquidHost.isLaidOut && ValueAnimator.areAnimatorsEnabled()
        if (!animate) showPage(index)
    }

    private fun showPage(index: Int) {
        if (displayedIndex == index) return
        val scroll = binding.mainScroll
        if (displayedIndex >= 0) scrollPositions[displayedIndex] = scroll.pageOffset
        displayedIndex = index
        tabs.forEachIndexed { i, tab -> tab.page.isVisible = i == index }
        scroll.restoreAfterLayout(scrollPositions[index])
    }

    private fun applyMode() {
        for (panel in panels) {
            if (enabled) panel.background = null else panel.setBackgroundResource(R.drawable.glass_panel)
        }
        measurePanels()
        ViewCompat.requestApplyInsets(binding.root)
    }

    private fun changeMode(value: Boolean, origin: Offset) {
        if (value == requested) return
        switchOrigin = origin
        switchGesture = binding.root.touchSequence
        requested = value
        ThemePrefs.setLiquidGlass(binding.root.context, value)
    }

    // 设置立即写入。等滑块回落后才更换整页材质，连续反向点按会取消上一次切换。
    private suspend fun applySelection(window: Window, target: Boolean) {
        if (target == enabled || target != requested) return
        val root = binding.root
        val frame = if (switchGesture == root.touchSequence && binding.themeControls.isShown) {
            captureThemeFrame(window, root, switchOrigin)
        } else null
        if (target != requested) return
        enabled = target
        applyMode()
        if (switchGesture == root.touchSequence) frame?.reveal(root, fromSwitch = true)
    }

    // 超长规则列表和展开后的记录仅绘制可见区域，给屏幕外的圆角预留空间。
    private fun measurePanels() {
        val scroll = binding.mainScroll
        if (!enabled || scroll.height == 0) return
        val edge = (32 * scroll.resources.displayMetrics.density).toInt()
        val point = IntArray(2)
        scroll.getLocationInWindow(point)
        val startX = point[0]
        val startY = point[1]
        panelBounds = panels.mapNotNull { panel ->
            if (!panel.isShown || panel.width == 0 || panel.height == 0) return@mapNotNull null
            panel.getLocationInWindow(point)
            val x = point[0] - startX
            val y = point[1] - startY
            if (y > scroll.height || y + panel.height < 0) return@mapNotNull null
            IntRect(x, maxOf(y, -edge), x + panel.width, minOf(y + panel.height, scroll.height + edge))
        }
    }

    @Composable
    private fun Content() {
        val page = rememberLayerBackdrop()
        val wallpaper = rememberLayerBackdrop()
        // 卡片内的控件只采样壁纸，不能读回包含控件自身的整页图层。
        DisposableEffect(enabled, wallpaper) {
            controlBackdrop = if (enabled) wallpaper else null
            actions.forEach { it.backdrop = controlBackdrop }
            onDispose {
                actions.forEach { it.backdrop = null }
                controlBackdrop = null
            }
        }
        Box(Modifier.fillMaxSize()) {
            Box(if (enabled) Modifier.fillMaxSize().layerBackdrop(page) else Modifier.fillMaxSize()) {
                val lights = if (enabled) Modifier.fillMaxSize().layerBackdrop(wallpaper) else Modifier.fillMaxSize()
                Box(lights.drawBehind {
                    drawIntoCanvas { binding.root.drawBackgroundLights(it.nativeCanvas) }
                })
                PageContent(wallpaper)
            }
            // 只切换材质，底栏、选中状态和手势始终使用同一个组件。
            val bottom = with(LocalDensity.current) { bottomMargin.toDp() }
            val side = dimensionResource(R.dimen.nav_side_margin)
            LiquidBottomTabs(
                selectedTabIndex = { selectedIndex },
                onTabSelected = selectPage,
                backdrop = if (enabled) page else null,
                plainColor = colorResource(R.color.nav_surface),
                plainBorder = colorResource(R.color.glass_rim),
                accentColor = accent,
                tabsCount = tabs.size,
                barHeight = dimensionResource(R.dimen.nav_height),
                inset = dimensionResource(R.dimen.nav_inset),
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(start = side, end = side, bottom = bottom)
            ) {
                tabs.forEachIndexed { index, tab ->
                    LiquidBottomTab(
                        onClick = { selectPage(index) },
                        modifier = Modifier.semantics { selected = selectedIndex == index }
                    ) {
                        Image(painterResource(tab.icon), null, Modifier.size(22.dp),
                            colorFilter = ColorFilter.tint(ink))
                        BasicText(stringResource(tab.label), style = TextStyle(
                            color = ink, fontSize = 11.sp, fontWeight = FontWeight.SemiBold
                        ), maxLines = 1)
                    }
                }
            }
        }
    }

    @Composable
    private fun PageContent(wallpaper: Backdrop) {
        val target = selectedIndex
        val opacity = remember { Animatable(1f) }
        var offset by remember { mutableFloatStateOf(0f) }
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        // 只有一个滚动容器。先淡出当前页，完全透明时换内容，再从目标方向滑入。
        // 新点击会取消上一次过渡，并从当前透明度继续，避免旧回调覆盖新选择。
        LaunchedEffect(target) {
            if (target != displayedIndex) {
                val direction = if ((target > displayedIndex) != rtl) 1f else -1f
                offset = -direction * 14f
                opacity.animateTo(0f, tween(95, easing = FastOutLinearInEasing))
                showPage(target)
                offset = direction * 32f
            }
            if (opacity.value < 1f) {
                opacity.animateTo(1f, tween(245, easing = CubicBezierEasing(0.18f, 0.72f, 0.24f, 1f)))
            }
        }
        // 卡片和文字必须在同一层，底栏、固定背景和状态栏不跟随页面平移。
        Box(Modifier.fillMaxSize().graphicsLayer {
            alpha = opacity.value
            translationX = offset.dp.toPx() * (1f - alpha)
        }) {
            if (enabled) GlassPanels(wallpaper)
            AndroidView(factory = { binding.mainScroll }, modifier = Modifier.fillMaxSize())
        }
    }

    @Composable
    private fun GlassPanels(wallpaper: Backdrop) {
        val layer = rememberGraphicsLayer()
        val density = LocalDensity.current
        val direction = LocalLayoutDirection.current
        val scroll = binding.mainScroll
        DisposableEffect(layer, density, direction) {
            val scope = CanvasDrawScope()
            scroll.drawPanels = { canvas ->
                val size = Size(scroll.width.toFloat(), scroll.height.toFloat())
                scope.draw(density, direction, Canvas(canvas), size) { drawLayer(layer) }
            }
            onDispose { scroll.drawPanels = null }
        }

        // 仅记录可见卡片。实际绘制由 PanelScrollView 在子视图之前完成，
        // 不在滚动容器外再画一遍，也不需要模拟系统回弹的位移。
        Box(Modifier.fillMaxSize().drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
        }) {
            PanelSurfaces(wallpaper)
        }
    }

    @Composable
    private fun PanelSurfaces(wallpaper: Backdrop) {
        val wash = if (isSystemInDarkTheme()) Color(0x55131B32) else Color(0x66FFFFFF)
        for (bounds in panelBounds) {
            Box(Modifier.layout { measurable, constraints ->
                val panel = measurable.measure(Constraints.fixed(bounds.width, bounds.height))
                layout(constraints.maxWidth, constraints.maxHeight) { panel.place(bounds.left, bounds.top) }
            }.drawBackdrop(
                backdrop = wallpaper,
                shape = { RoundedCornerShape(24.dp) },
                effects = {
                    vibrancy()
                    lens(12.dp.toPx(), 18.dp.toPx())
                },
                onDrawSurface = { drawRect(wash) }
            ))
        }
    }
}
