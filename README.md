# Xiaomi Icon Converter

Xiaomi Icon Converter 是一款面向 HyperOS 的图标转换与主题辅助工具，帮助用户导入 Icon Pack、检查图标映射、预览 Material You 效果，并在具备相应权限时应用到系统主题。

当前发布版本为 **v2.0.4**（`versionName 2.0.4`，`versionCode 30`）。

**安装提醒**　v2.0.0 延续 v1.0.2–v1.0.4 专用正式签名，证书及版本号允许从 v1.0.2 起各正式版本覆盖安装；与 v1.0/v1.0.1 不兼容覆盖安装，不提供旧配置迁移。已有安装请先用旧版恢复原主题、确认恢复成功并备份图标包及必要配置，再决定是否卸载。卸载会清除应用内数据，若恢复失败请保留旧版和备份。详见[发布检查](RELEASE.md)。

[下载 v2.0.4 APK](https://github.com/chris477966/xiaomi-icon-converter/releases/tag/v2.0.4)

### 2.0.0 图标视觉尺寸归一化与 Desktop Studio V2.1

- 图标包（线稿/全出血/legacy）按可见轮廓做包级中位归一化，逐图安全限幅与居中，预览与应用同路；adaptive 与 Material You 统一外框缩放。
- 工作台界面升级为 Desktop Studio V2.1：品牌图标与字标、桌面预览标题与搜索、统一 chips、移除逐格未匹配标记、两种模式统一「未匹配 N」聚合筛选、主按钮统一「应用到桌面」。
- 应用自身启动图标改为 adaptive icon（含旧版 fallback）。
- 详见 [CHANGELOG.md](CHANGELOG.md)。

### 1.0.4 图标工作台与性能

- 新工作台精简图标包浏览、筛选、手动选择、预览及设置入口，保留苹果与莫奈主题。
- 图标包索引避免逐项解码，目录缓存加入完整性检查；无效图标资源不写入映射。
- 手动选图采用仅最新请求生效，防止旧解码关闭新选择器，失败在选择器内提示。
- 保留原主题应用、恢复及签名；实际系统桌面动画和完整设备矩阵仍按原验证边界。

### 1.0.3 界面风格

- 设置 → 界面风格：苹果（默认）或莫奈；选择保存在本机，支持跟随系统深浅色。Android 12 及以上支持动态配色，低版本使用内置色板。
- 界面风格与桌面图标形状、Material You 图标取色相互独立，不增加系统主题写入。
- 保留图标包管理、目录修复和异常提示；首次导入与待修复目录显示不同入口。

### 1.0.2 更新与兼容性（仍适用）

- 优化支持环境下图标打开、返回桌面时的原生动画衔接；系统图标状态变化仅限已验证的 K90/Launcher 条件。
- 图标应用与恢复增加持久事务与归属验证；目录损坏时支持保留原 APK 及映射的重建，并阻止异常目录删除。
- 完整主题与动画真机矩阵尚未完成；同包名旧副本隔离仍存在特定删除后重建可能重新识别的已知边界，后续小版本修正。请使用兼容性检查并保留原始主题备份。

### 1.0.1 兼容性说明（历史）

- 系统主题没有活动图标文件时，仅读取系统自带的默认归档作为基础。无法确认文件缺失、没有有效默认归档或主题被外部替换时会阻止直接写入。
- 多个包共用同名入口时保留各自的包名图标，跳过有歧义的共享入口。图标包内有文本和编译版 XML 时优先读取文本资产。
- 开启自动适配试运行后，应用在本地记录当前用户的启动应用包名及安装和更新时间。进程存活时通过系统广播和 LauncherApps 回调检测变化，回到前台时补查。关闭后清除检测快照和待处理事件，保留最近报告。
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

### HyperOS 工具

- 检查 HyperOS 版本与主题环境
- 检查 Root 可用性
- 应用或恢复图标主题
- 在执行主题变更前提供基础主题确认
- 保留主题备份、恢复和完整诊断导出能力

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
| `versionName` | `2.0.4` |
| `versionCode` | `26` |
| `applicationId` | `com.wikiglobal.iconconverter` |
| 发布 tag | `v1.0.4` |

## 安装与使用说明

从 [GitHub Releases](https://github.com/chris477966/xiaomi-icon-converter/releases/tag/v1.0.4) 下载 APK 并安装。导入第三方 Icon Pack 时，请使用来源可信的 APK。应用或恢复系统主题需要设备具备相应 Root 权限；未授权时仍可浏览图标与检查预览。不同 HyperOS 版本和主题环境可能存在差异，请在设备上确认兼容性检查结果后再应用。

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

## 开发说明

- 本项目使用 Kotlin、Jetpack Compose 和 Material 3。
- UI 层负责展示状态与触发既有操作；Icon Pack 解析、匹配与 HyperOS 主题处理位于各自的模块。
- 涉及系统主题变更的操作应在真实设备上由用户确认。
- 项目内置 Lawnicons 资源提供器 APK，用于 Material 图标资源查找；它是运行时依赖，不应当作无用资源删除。

## 第三方组件与许可证

第三方组件、许可证和声明请参阅 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) 以及 `third_party/` 目录。
