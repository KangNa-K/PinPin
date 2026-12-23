# PinPin（钉图）

Android 悬浮截图与图片固定工具。项目使用 Kotlin、Compose、Room、Hilt、Foreground Service 和 AccessibilityService。

## 下载

- 最新版本与已签名安装包：<https://github.com/KangNa-K/PinPin/releases/latest>
- 每个版本的 Release 附带 `PinPin-<版本>.apk`，下载后直接安装；已安装旧版本的设备可通过应用内更新升级到同一版本。

## 环境要求

- JDK 17
- Android SDK 37（当前 compile/target SDK）
- Android Studio 或命令行 Android SDK 工具

建议在 Android Studio 的 Gradle 设置中明确选择 JDK 17。


## 数据库

当前数据库版本为 v5，显式支持：

- v1 → v2：新增截图历史
- v2 → v3：新增旋转和翻转状态
- v3 → v4：新增标注图片 URI
- v4 → v5：新增序列号可见状态

不要重新启用 `fallbackToDestructiveMigration()`。

## 重要权限

应用使用：

- 悬浮窗权限：显示悬浮球和固定图片
- 通知权限：Foreground Service 通知
- 无障碍服务：用于用户主动截图，以及自动吸图时查询图片控件边界

自动吸图时读取可见窗口与图片控件的位置，不保存页面文字，不读取输入内容或模拟点击。

## 悬浮球吸图与拖放

- 将空球移到图片上并保持不动约 500ms，随后自动截图识别图片并吸入悬浮球；识别不可靠时会进入手动框选。
- 准备状态下移动手指仍走原有框选；工具栏新增“装入悬浮球”。
- 自动识别由用户主动长按触发；识别失败回退到手动框选后，不会因继续按住而重复自动截图。
- 吸图后保持按住可直接拖出 `image/png`，不必抬手再次按球；也可以松手后切换应用再拖出。接收应用必须支持系统拖放。系统报告目标接受后自动清空球内图片；取消、拒收则保留。传递使用独立只读 URI，清空球不立即删除导出副本；目标接受不代表已持久化。轻点保存到相册成功也会清空。
- 轻点装图的球可保存到 `Pictures/pinpin`、分享、单次移动球或清空。未验证三星相册原生拖入兼容性，保存入口是明确的备用路径。
- 携带图独立保存在 `filesDir/carried_images/`，服务重启后恢复；导出副本保存在 `cacheDir/exports/carry-*.png`，不主动撤销接收方正在使用的读取权限，新建导出时清理超过 7 天的旧副本。
- 吸入使用 280ms 原生动画；关闭系统动画时直接显示装图结果。不会尝试绕过禁止截图的安全窗口。
