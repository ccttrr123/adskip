# AdSkip 开发指南

[项目首页](../README.md) · [开发计划](roadmap.md) · [真机测试](device-tests.md) · [历史决策](next-steps.md)

## 构建与测试

当前开发版为 **v0.3.0**，`versionCode = 4`。使用 JDK 17、Android SDK Platform 37.2、Build Tools 36.0.0 和 Gradle 9.6.0。最低支持 API 26，目标版本仍为 API 35。Android Gradle Plugin 和 Compose 编译器版本见[根构建脚本](../build.gradle.kts)。

先在 Android Studio 中配置 SDK，或设置 `ANDROID_HOME`。在项目根目录运行以下命令。

**Windows PowerShell**

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

**macOS / Linux**

```bash
sh ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Windows 也可用 [setup-sdk.ps1](../tools/setup-sdk.ps1) 准备工程内工具链，再运行 `pwsh -File build.ps1`。首次下载工具链和依赖需要网络。缓存完整后可给 Gradle 加上 `--offline`。

| 产物 | 路径 |
| --- | --- |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` |
| 单元测试报告 | `app/build/reports/tests/testDebugUnitTest/index.html` |
| 测试结果 XML | `app/build/test-results/testDebugUnitTest/` |

本次 v0.3.0 开发版构建通过了 **190 项 JVM 测试**，失败、错误和跳过均为 0。单元测试覆盖规则解析、候选选择、校验逻辑、统计和展示数据等。系统授权、界面效果、真实广告样式仍需单独验证。

Debug 构建不依赖正式版签名。不要提交本机 SDK 路径、密钥库、签名密码、APK 或设备日志。发布历史见 [v0.2.0 发行说明](release-notes-v0.2.0.md)。[F-Droid 提交材料](fdroid-submission.md)对应旧版本，仍待更新和提交。

## 代码从哪里看

| 模块 | 职责 |
| --- | --- |
| [AdSkipService](../app/src/main/java/io/github/adskip/service/AdSkipService.kt) | 监听窗口、跟踪前台应用、执行点击并校验结果 |
| [NodeReader](../app/src/main/java/io/github/adskip/service/NodeReader.kt) | 将 Android 无障碍节点转换成判定所需的数据 |
| [RuleEngine](../app/src/main/java/io/github/adskip/engine/RuleEngine.kt) | 根据应用规则和界面快照决定等待、点击或停止 |
| [SkipTargetRanker](../app/src/main/java/io/github/adskip/engine/SkipTargetRanker.kt) | 排除不可信候选，给剩余按钮排序 |
| [StatsStore](../app/src/main/java/io/github/adskip/util/StatsStore.kt) 和 [SkipHistory](../app/src/main/java/io/github/adskip/engine/SkipHistory.kt) | 匹配广告与点击结果，保存累计数据、每日汇总和最近记录 |
| [MainActivity](../app/src/main/java/io/github/adskip/MainActivity.kt) 和 [Dashboard](../app/src/main/java/io/github/adskip/Dashboard.kt) | 页面切换、主题、规则开关、统计及记录详情 |
| [GlassViewport](../app/src/main/java/io/github/adskip/GlassViewport.kt) | 绘制玻璃背景。Android 12 及以上且硬件加速可用时虚化状态栏下的滚动内容，其他设备使用渐变遮罩 |
| [LiquidGlassUi](../app/src/main/java/io/github/adskip/LiquidGlassUi.kt) | 在 Compose 的 Backdrop 采样层中承载现有滚动页，连接玻璃卡片、底栏、开关与应用状态 |
| [ThemeControls](../app/src/main/java/io/github/adskip/ThemeControls.kt) | 夜间模式分段选择与液态玻璃开关 |
| [NightReveal](../app/src/main/java/io/github/adskip/NightReveal.kt) | 夜间模式和玻璃总开关共用从触点向外展开的过渡。PixelCopy 只在内存中暂存 AdSkip 自身窗口的上一帧 |
| [AppLists](../app/src/main/java/io/github/adskip/AppLists.kt) 和 [StatsRows](../app/src/main/java/io/github/adskip/StatsRows.kt) | 规则列表、应用图标缓存、累计统计的排序和展开详情 |

判定逻辑独立于 Android。修改识别行为时，先在 [engine 测试目录](../app/src/test/java/io/github/adskip/engine)中构造可复现的界面快照，再验证正例和误点反例。

### 液态玻璃

应用直接依赖 `io.github.kyant0:backdrop:2.0.2` 和 `io.github.kyant0:shapes:1.2.1`。底栏、按钮、开关和手势代码来自 [Kyant 的 2.0.2 示例](https://github.com/Kyant0/AndroidLiquidGlass/tree/2.0.2/app/src/commonMain/kotlin/com/kyant/backdrop/catalog)，保存在 [com/kyant/backdrop/catalog](../app/src/main/java/com/kyant/backdrop/catalog)，随 APK 附带 [Apache 2.0 许可证](../app/src/main/assets/licenses/AndroidLiquidGlass.txt)。更新依赖时请同步核对该版本的示例代码和文件头中的本地修改。

| 使用位置 | 组件与接入方式 |
| --- | --- |
| 悬浮底栏、夜间模式 | [LiquidBottomTabs](../app/src/main/java/com/kyant/backdrop/catalog/components/LiquidBottomTabs.kt) 和 LiquidBottomTab。底栏是放大、高光和回弹的参照。夜间模式用 `pickerInput` 接收整行横拖，在 48 dp 高度内限制放大范围 |
| 液态玻璃总开关、各应用的规则开关 | [LiquidToggle](../app/src/main/java/com/kyant/backdrop/catalog/components/LiquidToggle.kt)。右侧开关响应点按和横拖，竖滑取消，玻璃开启时按住放大至 1.48 倍 |
| 首页、统计、我的 | [GlassActionView](../app/src/main/java/io/github/adskip/GlassActionView.kt) 在原 XML 位置使用 [LiquidButton](../app/src/main/java/com/kyant/backdrop/catalog/components/LiquidButton.kt) 的表面和按压效果。首页 3 处，统计 5 处，我的 6 处。原页面控制操作、可见性、禁用状态和确认弹窗 |
| 四个主题色样 | [PalettePicker](../app/src/main/java/io/github/adskip/PalettePicker.kt) 复用 LiquidButton 的按压效果。每个色样使用自己的渐变，避免叠入当前主题的壁纸色 |
| 累计统计的可展开行 | [AppLists](../app/src/main/java/io/github/adskip/AppLists.kt) 只加 [InteractiveHighlight](../app/src/main/java/com/kyant/backdrop/catalog/utils/InteractiveHighlight.kt) 跟手高光，保持内容高度和原展开动画 |

新增操作按钮时，在 [activity_main.xml](../app/src/main/res/layout/activity_main.xml) 使用 `GlassActionView` 和 `@style/GlassAction`，通过 `onAction` 绑定操作。清零和清空日志继续用 `colorError`，保留二次确认。普通说明文字、历史记录行、图表和系统确认框保持原有样式，避免重复折射或暗示不可点击的内容能被操作。

玻璃卡片、夜间模式、开关和操作按钮采样固定背景，悬浮底栏采样包含卡片和滚动内容的页面。卡片内的控件使用 [LiquidGlassUi](../app/src/main/java/io/github/adskip/LiquidGlassUi.kt) 提供的 `controlBackdrop`，不能采样包含自身的页面。切换「我的 → 主题设置 → 液态玻璃」时复用同一个滚动视图和底栏。关闭后使用原有 XML 卡片，底栏使用纯色背景，控件停用玻璃折射。状态栏仍沿用渐进虚化。

总开关立即保存选择，等滑块接近落点、镜片开始回落后再切换页面材质。新页面提交首帧后，柔光从开关向外展开，时长 480 毫秒。再次触摸会结束上次过渡。系统关闭动画、窗口超过 500 万像素或无法取帧时直接切换。单条规则开关只做局部动画。

卡片边框由 Compose 记录到视口大小的绘制层，再由 [PanelScrollView](../app/src/main/java/io/github/adskip/PanelScrollView.kt) 在绘制页面内容前画出。这样边框与文字同处一个滚动节点，系统的边缘拉伸和回弹会同时作用于两者。普通滚动的偏移已计入卡片坐标，绘制时只需抵消画布上的滚动偏移。

两种模式共用 [LiquidBottomTabs](../app/src/main/java/com/kyant/backdrop/catalog/components/LiquidBottomTabs.kt)。点按、拖动和回弹都由同一套选中状态驱动。底栏先更新选中位置，页面内容和卡片作为一个整体淡出，在不可见时换页，再从目标标签方向滑入。

底栏高度、内边距和左右留白统一定义在 [glass.xml](../app/src/main/res/values/glass.xml)。页面底部留白也使用该高度。图标和文字在 [LiquidGlassUi](../app/src/main/java/io/github/adskip/LiquidGlassUi.kt) 中统一排版。修改后在同一页面开关液态玻璃，检查外框、选中胶囊、图标与文字的位置是否一致。

### 启动图标

[图标资源与生成说明](branding/README.md)列出了透明前景、背景渐变和系统主题图标。常规图标和圆形图标共用自适应图标资源。

## 添加或修改规则

编辑 [rules.json](../app/src/main/assets/rules.json)。文件包含 19 条启用规则及 1 条禁用示例。以下是只有文字匹配的最小示例，包名仅作演示。

```json
{
  "version": 3,
  "rules": [
    {
      "pkg": "com.example.app",
      "name": "示例应用",
      "strategies": [{ "type": "node_text" }],
      "abortIf": [{ "type": "has_edittext" }]
    }
  ]
}
```

| 字段 | 规则文件中的含义 |
| --- | --- |
| `pkg`、`name`、`enabled` | 包名必填，名称可选，默认启用 |
| `windowMs` | 从检测到应用进入前台开始计时。JSON 省略时取 5000 毫秒，显式值限制在 1 至 10000 毫秒 |
| `strategies` | 按顺序尝试 `node_text`、`tap_ratio` 或 `global_back`，第一条命中的策略生效 |
| `abortIf` | 检测到输入框（`has_edittext`）或指定文字（`text_contains`）后，停止本次启动的操作 |
| `skipRegion` | 默认 `full`，设为 `top` 可将候选中心限制到顶部 25% |
| `nodeBoundsRatio` | 按左、上、右、下填写四个 0 到 1 的比例，候选矩形必须完整落在区域内。优先于像素坐标 `nodeBounds` |
| `activityHints`、`evidence` | 指定页面名称关键词和允许的旁证。旁证包括倒计时、页面名称和全屏媒体 |
| `blindMinAgeMs` | 允许尝试预设坐标前的最短等待时间，默认 0。只影响 `tap_ratio` |

[RuleSetParser](../app/src/main/java/io/github/adskip/rules/RuleSetParser.kt) 会跳过缺少包名或没有可用策略的条目。未知策略会被忽略。无效的比例区域可能失去限制作用，因此应在不同屏幕尺寸上验证。直接在 Kotlin 测试中构造 [AppRule](../app/src/main/java/io/github/adskip/engine/Rule.kt) 时，构造器默认值仍为 3000 毫秒。测试实际 JSON 默认行为时请通过解析器加载。

新规则如需显示应用图标，可在 [AndroidManifest.xml](../app/src/main/AndroidManifest.xml) 的 `queries` 中声明对应包名。无法取得图标时，记录列表会显示名称首字。

### 防止误点

1. 前台应用、规则和节点所属包名必须匹配。排除名单中的应用不参与规则判定。
2. 无效尺寸、中心在屏外或面积超过屏幕 40% 的文字候选会被排除。没有正数倒计时或匹配的控件 ID 时，只接受顶部 25% 或底部 20% 的候选。
3. 优先使用文字匹配。预设坐标需要命中规则允许的广告旁证。每次启动最多尝试 3 次，点击后等待校验，避免在广告关闭后继续点到底层界面。
4. 文字点击和预设坐标点击分开校验。后者比较点击前后的窗口列表。疑似同包落地页的强特征会阻止记为成功，弱特征只进入日志。

### 验证变更

- 对照有广告和无广告两种启动，分别记录系统版本、目标应用版本、是否出现广告、点击次数、校验结果及误点。
- 切换应用、遇到输入框、按钮移动、窗口无法读取时，都要检查服务是否停止或给出恰当结果。
- 统计按检测到广告的启动次数计算成功率。短时间内的重复前台事件会去重，额外成功点击和未确认原因单列。跨午夜完成的校验归入首次检测到该广告的日期。
- 主题或布局改动要检查浅色、深色、跟随系统、旋转或重建、长列表滚动，以及状态栏与手势区遮挡。
- 切页改动要在玻璃开启和关闭时分别检查跨标签点按、连续改选、返回首页和重复点按当前页。确认底栏最终选中页与内容一致，重复点按不重置滚动位置。
- 在首页让一条记录处于底栏背后，点按「规则」上沿，应进入规则页且不打开记录。拖动选中胶囊仍可切页。
- 滚动规则和统计后切换标签，返回时检查各页保留的位置。从首页点「查看全部」应显示最新记录。
- 夜间模式与底栏共用 [LiquidBottomTabs](../app/src/main/java/com/kyant/backdrop/catalog/components/LiquidBottomTabs.kt)。玻璃开启时，长按选中项应放大，横拖时高光跟随，竖滑滚动页面时不应切换主题。关闭玻璃后检查纯色滑块。
- 点按、横滑切换浅色与深色，确认滑块归位后新配色从选中位置展开，页面没有闪白。切换到相同明暗的「跟随系统」时只移动选中块。
- 主题设置和规则列表共用 52 × 32 dp 轨道、直径 27 dp 的滑块和 48 dp 高的触摸区。长按两端检查玻璃放大边缘。点按标签、空白处或从滑块开始竖滑不应修改设置。点按开关和横拖应只更新一次。
- 在页面顶部继续下拉、列表底部继续上推，按住检查卡片边框和文字是否一起拉伸。松手后两者应同时归位，悬浮底栏保持固定。
- 反馈时只附脱敏后的必要日志。历史数据和复测条件见[真机测试记录](device-tests.md)。

## 后续方向

| 事项 | 当前状态 |
| --- | --- |
| 规则覆盖、点击校验、应用统计 | 已实现，继续跟踪应用改版后的误点与漏跳 |
| 同包落地页识别 | 强特征已参与判定。现有弱特征样本尚未人工确认，暂缓改变统计 |
| 服务恢复与异常保护 | 继续验证不同系统的后台行为，评估误点隔离跨进程保存 |
| 规则更新与分发 | 目前规则随包发布。远程规则更新未启用，后续设计需要签名校验和回退机制 |
