# AdSkip v0.2.0 · 开屏识别与服务恢复

[下载正式版 APK](https://github.com/ccttrr123/adskip/releases/download/v0.2.0/app-release.apk) · [使用说明](https://github.com/ccttrr123/adskip#第一次使用) · [OPPO / ColorOS 排查指南](https://github.com/ccttrr123/adskip/blob/main/docs/usage-oppo-coloros.md)

2026 年 11 月 18 日发布，适用于 Android 8.0 及以上。安装文件是 `app-release.apk`，大小约 4.53 MiB。使用 v0.1.0 正式版的用户可直接覆盖安装。

## 这次更新了什么

- **开屏识别**　志愿汇优先尝试文字按钮，延后预设坐标点击。校验时遇到窗口暂时不可读，会稍后重试一次。仍缺少证据时不记成功。
- **服务恢复**　首页新增「无障碍被系统关掉了？」指引。清理后台后若服务停止，先重新打开 AdSkip，再检查无障碍开关。
- **界面**　服务正常时收起多余操作，无统计数据时隐藏复制和清零按钮。清零前需要再次确认。支持浅色、深色和跟随系统，调试日志按级别区分颜色。

## 安装后

首次打开时点「打开无障碍设置」。该服务可以读取屏幕内容并代你点击。确认信任来源后再开启，返回应用检查顶部是否显示「正在工作」。展开「规则库」即可按应用开关。

正式版使用单页布局。仓库首页展示的悬浮底栏、液态玻璃和七天趋势属于 v0.3.0 开发预览。

## 已知限制

- 自动点击后立即切到别的应用，v0.2.0 可能将切换误判成广告跳转，触发返回。发生误点或意外返回时，请先停用对应规则并[反馈问题](https://github.com/ccttrr123/adskip/issues/new?template=bug_report.md)。
- 爱奇艺的「关闭」按钮可能移动，点击结果有时无法确认。没有可读控件且没有可靠位置依据的广告可能漏跳。应用不阻止摇一摇跳转。
- 在一台 OPPO 测试机上，清理后台可能使无障碍服务停止。其他设备的表现会因系统而异。

## 下载校验

| 项目 | 值 |
| --- | --- |
| 包名 | `io.github.adskip` |
| 版本 | `0.2.0`，版本码 `2` |
| 安装包大小 | 4,750,361 字节 |
| APK 的 SHA-256 | `9ec9869534d4506f61ce585247165331eeb6666dd95b1949c09b635e158a6c65` |
| 签名证书的 SHA-256 | `01ff0c1f25542e6d8449d87b9c89472f344c786148af0e7841443d8f4fe85a7e` |

在下载目录中用 PowerShell 计算文件摘要，与上表的 **APK** 一行比对。

```powershell
Get-FileHash -Algorithm SHA256 -LiteralPath .\app-release.apk
```

<details>
<summary>测试范围和技术细节</summary>

- 单元测试通过 176 项。对 15 个已安装应用各冷启动两次，共检测到 15 次广告，其中 13 次通过跳过校验。微博、知乎、百度贴吧、微信读书未参加该轮测试。详见[测试记录](https://github.com/ccttrr123/adskip/blob/main/docs/device-tests.md#2026-11-18-冷启动测试)。
- 对无法读取目标控件的坐标点击，服务在约 1 秒后检查原目标窗口是否消失。读取失败时再等 400 毫秒重试一次。志愿汇的预设坐标尝试至少等待 5.2 秒。疑似进入同一应用的广告详情页时，强特征不计成功或失败，弱特征只记日志。
- 最低 API 26，目标 API 35。安装包未声明联网权限。安装了 Android SDK Build Tools 后，可用 `apksigner verify --print-certs app-release.apk` 检查签名，用 `aapt2 dump badging app-release.apk` 检查包名与版本。

</details>

[发布时的技术记录](https://github.com/ccttrr123/adskip/blob/v0.2.0/docs/release-notes-v0.2.0.md) · [查看 v0.2.0 源码](https://github.com/ccttrr123/adskip/tree/v0.2.0) · [对比 v0.1.0 与 v0.2.0](https://github.com/ccttrr123/adskip/compare/v0.1.0...v0.2.0)
