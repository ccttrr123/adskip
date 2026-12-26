# AdSkip 开发指南

[项目首页](../README.md) · [真机测试](device-tests.md) · [历史决策](next-steps.md)

## 构建与测试

当前开发版为 **v0.3.0**，`versionCode = 4`。使用 JDK 17、Android SDK Platform 35 和仓库自带的 Gradle 8.11.1 Wrapper。最低支持 API 26。Android Gradle Plugin 和 Kotlin 版本见[根构建脚本](../build.gradle.kts)。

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

本次 v0.3.0 开发版构建重新执行了 **186 项 JVM 测试**，失败、错误和跳过均为 0。单元测试覆盖规则解析、候选选择、校验逻辑和统计等。系统授权、界面效果、真实广告样式仍需单独验证。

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

判定逻辑独立于 Android。修改识别行为时，先在 [engine 测试目录](../app/src/test/java/io/github/adskip/engine)中构造可复现的界面快照，再验证正例和误点反例。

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
- 反馈时只附脱敏后的必要日志。历史数据和复测条件见[真机测试记录](device-tests.md)。

## 后续方向

| 事项 | 当前状态 |
| --- | --- |
| 规则覆盖、点击校验、应用统计 | 已实现，继续跟踪应用改版后的误点与漏跳 |
| 同包落地页识别 | 强特征已参与判定。现有弱特征样本尚未人工确认，暂缓改变统计 |
| 服务恢复与异常保护 | 继续验证不同系统的后台行为，评估误点隔离跨进程保存 |
| 规则更新与分发 | 目前规则随包发布。远程规则更新未启用，后续设计需要签名校验和回退机制 |
