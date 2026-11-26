# 悬浮连点器 AutoClicker

**当前版本：1.0.0**

[下载 Android APK（1.0.0 调试版）](https://github.com/CFn-ovo/AutoClicker/releases/download/v1.0.0/AutoClicker-1.0.0-debug.apk) · [查看所有版本](https://github.com/CFn-ovo/AutoClicker/releases)

需要 Android 8.0 或更高版本。该安装包使用调试签名，后续正式签名版本可能需要先卸载此版本才能安装。

Android 免 Root 连点器，使用无障碍服务执行用户配置的手势。应用不申请网络权限。

## 使用

1. 安装 APK 并打开应用，点击“开启无障碍服务”，在系统设置启用“连点器点击服务”。启用后会出现悬浮球与玻璃圆形点击点。
2. 切换到目标应用，把玻璃圆点拖到需要点击的位置。点击悬浮球打开控制中心，用＋添加多个点，－删除最后一个点。
3. 在控制中心点击开始、暂停或停止；拖动悬浮球可调整位置，× 收起控制中心。
4. 应用内可配置点击后等待时间、按住时长、循环次数，以及是否在控制中心显示添加／删除按钮。设置在下次开始时生效，点击点位置自动保存在本机。

运行时圆点仍然可见，但不接收触摸，以便手势传递给目标应用。暂停在当前手势结束后生效；停止后可拖动圆点。横竖屏切换、分辨率或目标应用布局变化后请检查位置。实际点击速度受 Android 系统调度影响。

红米 MIUI / 澎湃 OS 的设置入口因版本而异；若系统提示受限设置，可在系统应用信息中允许受限设置。服务被系统关闭时，可检查应用的后台电池限制。

## 构建

使用 Android Studio、完整 JDK 17 或 21 和 Android SDK Platform 35。执行 `./gradlew assembleDebug`（Windows 使用 `gradlew.bat assembleDebug`），APK 位于 `app/build/outputs/apk/debug/`。发布版本需要自行配置签名，切勿提交密钥。

## 隐私与开源

悬浮层由无障碍服务提供；本应用不读取界面内容，方案保存在本机。请仅在允许自动操作的场景使用。项目使用 [MIT License](LICENSE)，欢迎参阅 [贡献指南](CONTRIBUTING.md)。
