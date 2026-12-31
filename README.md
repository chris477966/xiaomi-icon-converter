# Xiaomi Icon Converter

Xiaomi Icon Converter 是一款面向 HyperOS 的图标转换与主题辅助工具，帮助用户导入 Icon Pack、检查图标映射、预览 Material You 效果，并在具备相应权限时应用到系统主题。

当前发布版本为 **v1.0.1**（`versionName 1.0.1`，`versionCode 22`）。

**升级提醒**：v1.0.1 与 v1.0 签名不同，无法覆盖安装。请先在旧版恢复原主题并备份图标包和配置，确认恢复成功后再卸载。卸载会清除本地主题备份及应用数据。

工具页的自动适配默认关闭，开启后仅生成试运行报告。参见[工程状态](PROJECT_STATUS.md)、[差异矩阵](docs/audit.md)、[验收清单](docs/device-checklist.md)、[变更记录](CHANGELOG.md)和[路线图](ROADMAP.md)。

[下载 v1.0.1 APK](https://github.com/chris477966/xiaomi-icon-converter/releases/tag/v1.0.1)

### 1.0.1 兼容性说明

- 系统主题没有活动图标文件时，仅读取系统自带的默认归档作为基础。无法确认文件缺失、没有有效默认归档或主题被外部替换时会阻止直接写入。
- 多个包共用同名入口时保留各自的包名图标，跳过有歧义的共享入口。图标包内有文本和编译版 XML 时优先读取文本资产。
- 开启自动适配试运行后，应用在本地记录当前用户的启动应用包名及安装和更新时间。进程存活时通过系统广播和 LauncherApps 回调检测变化，回到前台时补查。关闭后清除检测快照和待处理事件，保留最近报告。进程停止期间不保证实时送达，安装后又在补查前卸载的应用可能无法发现。

## 功能概览

### Icon Pack

- 从 APK 导入 Icon Pack 并浏览其中的图标资源
- 按应用名称或 package name 搜索图标
- 查看应用的匹配状态和资源解析诊断
- 对单个应用设置手动图标覆盖
- 恢复单个应用的自动匹配结果
- 管理已导入的 Icon Pack，并设置 Active Icon Pack

### Material You

- 查看当前 Material You / Monet 状态
- 生成并预览 Material 图标方案
- 选择图标样式、形状和资源来源
- 导出 Material 资源诊断信息
- 延迟预览 Bitmap 解码，降低首次进入页面的开销
- 使用 36 项 LRU 预览缓存，减少重复解码和重组

### HyperOS 工具

- 检查 HyperOS 版本与主题环境
- 检查 Root 可用性
- 应用或恢复图标主题
- 在执行主题变更前提供基础主题确认
- 保留主题备份、恢复和完整诊断导出能力

## 界面与性能

- 采用简约、Apple 风格的视觉层级和留白
- 重排首页、Icon Pack、Material You 与 Settings 页面
- 底部采用半透明液态玻璃风格操作栏
- 以分组卡片呈现图标包、状态和诊断信息
- 将主要操作统一收纳到底部操作栏，减少页面视觉噪音

本次版本的 UI 和预览性能优化不改变 Icon Pack 匹配/parser 行为，也不改变 HyperOS apply、Root 或 Material 处理逻辑。

## 推荐使用流程

1. 导入一个 Icon Pack APK。
2. 在 Icon Pack 页面确认资源索引、匹配数量和诊断状态。
3. 使用应用名称或 package name 搜索并检查图标。
4. 对需要特殊处理的应用设置手动覆盖。
5. 确认 Active Icon Pack 和图标样式。
6. 确认 Root 权限。支持直接从系统默认图标应用，恢复时只移除经校验的本工具覆盖文件。点击「应用并重启桌面」或「恢复主题」后，校验成功会自动重启当前用户的小米桌面。请先结束桌面编辑。其他默认桌面不会被强停。
7. 如果出现异常，先导出诊断报告，再尝试恢复主题。

## 正式发布版本信息

| 项目 | 值 |
| --- | --- |
| `versionName` | `1.0.1` |
| `versionCode` | `22` |
| `applicationId` | `com.wikiglobal.iconconverter` |
| 发布 tag | `v1.0.1` |

## 安装与使用说明

从 [GitHub Releases](https://github.com/chris477966/xiaomi-icon-converter/releases/tag/v1.0.1) 下载 APK 并安装。导入第三方 Icon Pack 时，请使用来源可信的 APK。应用或恢复系统主题需要设备具备相应 Root 权限；未授权时仍可浏览图标与检查预览。不同 HyperOS 版本和主题环境可能存在差异，请在设备上确认兼容性检查结果后再应用。

## 构建与验证

使用仓库内置的 Gradle Wrapper，并按照 [RELEASE.md](RELEASE.md) 的顺序执行。请先配置本机 Android SDK 和 JDK 17：

```bash
./gradlew clean test assembleDebug
scripts/verify-apk.sh app/build/outputs/apk/debug/app-debug.apk
apksigner verify --verbose --print-certs app/build/outputs/apk/debug/app-debug.apk
```

可安装的 Debug APK 位于：

```text
app/build/outputs/apk/debug/app-debug.apk
```

发布前必须确认 APK 的 application ID、版本号、签名和 SHA-256，并对从 GitHub 下载的 Release asset 重新执行验证。Debug APK 使用 Android Debug 签名，适合直接安装测试；它不是应用商店签名包。

## 开发说明

- 本项目使用 Kotlin、Jetpack Compose 和 Material 3。
- UI 层负责展示状态与触发既有操作；Icon Pack 解析、匹配与 HyperOS 主题处理位于各自的模块。
- 涉及系统主题变更的操作应在真实设备上由用户确认。
- 项目内置 Lawnicons 资源提供器 APK，用于 Material 图标资源查找；它是运行时依赖，不应当作无用资源删除。

## 第三方组件与许可证

第三方组件、许可证和声明请参阅 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) 以及 `third_party/` 目录。
