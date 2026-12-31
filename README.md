<p align="center">
  <img src="app/src/main/res/drawable-nodpi/ic_launcher_symbol.webp" width="84" height="84" alt="AdSkip">
</p>

<h1 align="center">广告跳过 · AdSkip</h1>

<p align="center">
  打开应用时，自动帮你点开屏广告上的「跳过」或「关闭」。<br>
  Android 8.0 及以上 · 无需 Root · 无联网权限 · 可按应用开关
</p>

<p align="center">
  <strong><a href="https://github.com/ccttrr123/adskip/releases/download/v0.2.0/app-release.apk">下载 v0.2.0 正式版 APK</a></strong>
  · <a href="https://github.com/ccttrr123/adskip/releases/tag/v0.2.0">更新内容与文件校验</a>
  · <a href="#内置规则">支持哪些应用</a>
  · <a href="https://github.com/ccttrr123/adskip/issues/new/choose">反馈问题</a>
</p>

## 第一次使用

1. 在手机上安装 **`app-release.apk`**。也可以从 [Releases](https://github.com/ccttrr123/adskip/releases) 的 Assets 下载。应用包名为 `io.github.adskip`。
2. 打开「广告跳过」，点 **「打开无障碍设置」**。无障碍服务能读取屏幕内容并代你点击。确认来源可信、了解权限后，再开启「广告跳过」。
3. 返回后确认顶部显示「正在工作」，展开 **「规则库」**，关掉不需要的应用。下次打开目标应用时生效，结果可在「跳过统计」里查看。

遇到误点，先关掉对应规则。要暂停全部自动点击，在系统无障碍设置中关闭「广告跳过」。

<details>
<summary>查看 v0.2.0 正式版界面（浅色 / 深色）</summary>

<p align="center">
  <img src="fastlane/metadata/android/zh-CN/images/phoneScreenshots/1.png" width="36%" alt="正式版浅色界面，顶部显示服务状态，规则库位于跳过统计下方">
  <img src="fastlane/metadata/android/zh-CN/images/phoneScreenshots/3.png" width="36%" alt="正式版深色界面，规则库右侧可展开">
</p>

</details>

## 内置规则

正式版默认启用 **19 个应用**。规则库显示的 20 条里还包含 1 条无法开启的开发示例。[查看 v0.2.0 规则文件](https://github.com/ccttrr123/adskip/blob/v0.2.0/app/src/main/assets/rules.json)

| 类别 | 应用 |
| --- | --- |
| 社区与资讯 | 微博、知乎、百度贴吧、米游社、KOOK、掌上无畏契约 |
| 视频、音乐与阅读 | 哔哩哔哩、腾讯视频、爱奇艺、网易云音乐、微信读书 |
| 购物与工具 | 闲鱼、菜鸟、京东、123云盘 |
| 校园与公益 | 易校园、云运动、学习通、志愿汇 |

规则只处理应用启动时的开屏广告。应用改版、按钮位置变化或窗口内容不可读时，可能无法跳过。AdSkip 不拦截视频贴片、网页广告或摇一摇跳转。

## v0.3.0 开发预览

**尚未发布。** 下图来自开发测试包，使用模拟数据。上方下载的 v0.2.0 使用单页布局，暂不包含这些界面。

<p align="center">
  <img src="docs/images/preview-rules.png" width="31%" alt="规则页，按应用查看包名和切换开关">
  <img src="docs/images/preview-statistics.png" width="31%" alt="统计页，查看各应用的广告次数与跳过结果">
  <img src="docs/images/preview-theme.png" width="31%" alt="主题设置，可选配色、夜间模式、液态玻璃、壁纸和卡片虚化">
</p>

新版底栏有「首页」「规则」「统计」「我的」四页。可以查看七天趋势、点开单次跳过记录，也可以在「我的」里调整配色、夜间模式和液态玻璃。

[开发版使用指南](docs/preview.md) · [从源码构建](docs/development.md#构建与测试) · [开发计划](docs/roadmap.md)

## 常见问题

**开启无障碍后，应用会保存什么？**

AdSkip 在本机根据界面文字、控件位置等信息判断是否点击，部分规则还会结合广告特征尝试预设坐标。[排除名单](app/src/main/java/io/github/adskip/engine/NeverTouch.kt)中的支付和金融应用不参与匹配。

规则随安装包提供，应用没有联网权限。统计保存在本机，调试日志可能包含包名、控件文字和坐标。公开反馈前请先遮去个人信息。

**开关是灰色的，或者清理后台后失效了？**

先看系统是否提示「受限制的设置」。如果之前能用，重新打开 AdSkip 检查服务状态，必要时在系统设置中重新开启。详见 [OPPO / ColorOS 排查步骤](docs/usage-oppo-coloros.md)。

**显示正在工作，仍然没跳过？**

确认这次确实出现了开屏广告，且对应应用的规则已开启。若多次出现相同情况，请写明应用版本、按钮文字和位置。若是误点，不用为了收集日志反复尝试。

[反馈漏跳、误点或其他故障](https://github.com/ccttrr123/adskip/issues/new?template=bug_report.md) · [申请适配新应用](https://github.com/ccttrr123/adskip/issues/new?template=rule_request.md) · [查看已有问题](https://github.com/ccttrr123/adskip/issues)

## 开发与许可

[开发指南](docs/development.md) · [真机测试记录](docs/device-tests.md) · [历史决策](docs/next-steps.md) · [版本记录](https://github.com/ccttrr123/adskip/releases)

项目采用 [GNU GPL v3.0](LICENSE)。液态玻璃使用 [Kyant 的 AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)，[引入的示例组件](app/src/main/java/com/kyant/backdrop/catalog)保留原作者署名与 [Apache 2.0 许可证](app/src/main/assets/licenses/AndroidLiquidGlass.txt)。
