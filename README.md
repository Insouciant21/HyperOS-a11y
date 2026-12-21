# A11yKit

基于 [Shizuku](https://shizuku.rikka.app/) 的 Android 权限工具箱：无障碍服务管理、静默安装器、通知使用权与未知安装权全设备管理。UI 使用 [Miuix](https://github.com/compose-miuix-ui/miuix) 0.9.5-beta03（HyperOS 4 风格 Compose 组件库），基于官方 `miuix-glass`、`miuix-material` 与 `miuix-glass-icons` 实现液态玻璃材质与动效。

## 功能

- **无障碍**：全设备服务列表与开关（同一 UserService 实例内串行读-改-写 `enabled_accessibility_services`，绕过 MIUI/HyperOS 十秒盾与受限设置）
- **安装**：SAF 选择 `.apk / .apks / .apkm / .xapk / .apk.1`，按内容识别格式（非扩展名）；单 APK 走 `pm install`，拆分包走 `install-create/write/commit` 多会话；xapk 的 OBB 自动解到 `Android/obb/<pkg>/`；加密 apkm 识别并提示不支持；五项安装选项（-r/-t/-d/-g/绕过低 targetSdk 拦截）
- **安装权限**：通过 PackageManager 枚举当前用户声明未知来源安装权限的应用，合并已授权应用。使用 AppOps 批量查询候选后按当前用户逐包核实，返回前台时刷新。
- **通知权限**：通知使用权（`cmd notification allow_listener`）全设备列表开关
- **HyperOS 4 玻璃界面**：全页共享根 `Scaffold`、`GlassTopAppBar`（大标题折叠、`GlassIconButton`）、`GlassNavigationBar`（悬浮液态玻璃胶囊导航栏）与单层 `LayerBackdrop`，搭配 `CardSegment` 列表虚拟化与异步位图图标缓存。
- **开关动画**：滑块与颜色平滑过渡，权限写入在后台执行；无障碍服务在动画完成后重新分组，写入失败时回退状态。

无障碍与通知使用权页面在切回标签、恢复前台及授权设置变化后刷新。开关表示授权，连接状态为最近一次查询的快照。通知连接信息需 Shizuku，系统输出无法识别时显示“连接状态未知”。

## 前提

设备已安装并运行 Shizuku（API 23+ 模式），且已授予本应用授权。所有特权操作在 Shizuku UserService（shell uid）中执行，App 自身不申请敏感权限（仅 `QUERY_ALL_PACKAGES`）。

## 构建工具链备忘

- **完整 JDK（含 jlink）**：推荐 JDK 21，JDK 25 已通过 Debug 构建。通过 JAVA_HOME 或用户级 Gradle 配置指定本机 JDK。
- **Gradle 9.4.1**（wrapper 已配置腾讯镜像 distributionUrl）；**AGP 9.1.1**：Kotlin 已内置，勿再应用 `org.jetbrains.kotlin.android`。
- **compileSdk 37**：平台目录须为 `android-37.0`（新命名）；`licenses/android-sdk-license` 需同时含 `d56f5187...` 与 `24333f8a...` 两行 hash，否则 AGP 陷入自动安装循环。
- 依赖走阿里云镜像（`settings.gradle.kts`），dl.google 不可达时无需改动。

## 结构

```
app/src/main/java/com/insou/autoa11y/
├─ shell/       # IShellService(UserService) / ShellGateway
├─ data/        # 设备状态读取（免特权部分）
├─ installer/   # 内容识别与包信息解析
└─ ui/          # Miuix HyperOS 4 四页 UI + miuix-glass 液态玻璃导航与顶栏
```

AIDL 变更后需递增 `ShellGateway` 中 UserServiceArgs 的 `version`，Shizuku 才会重建 shell 服务进程。
