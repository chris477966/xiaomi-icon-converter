# P0/P1 工单：HyperOS 原生图标大小兼容与视觉归一化

2027-01-01 · 用户要求图标包转换后与 HyperOS 自带图标视觉大小一致，且兼容系统桌面的图标放大/缩小功能。基线正式 v1.0.3，main `f41ce901804dc164b0aee1e62101fb825f9c8351`。独立于 UI PR #10/#11；本 PR 仅工单，不改代码或正式版。

## 1. 已查证的证据与问题边界

- [小米官方：调整图标大小](https://www.mi.com/sg/support/article/KA-33177/)：用户可通过桌面设置的滑杆调节全局大小，必须保留。
- 最接近的同类投诉：[HyperIconPack #2](https://github.com/yungui314/HyperIconPack/issues/2) Lawnicons 转换后过小，仍未解决；[Lawnchair #5896](https://github.com/LawnchairLauncher/lawnchair/issues/5896) 讨论前景安全留白。
- [HyperDesk 在 LauncherHooks.kt](https://github.com/LuigiColantuono/HyperDesk/blob/99e1ea8dadba0b67782a58a676cbd68fe992ea5d/app/src/main/java/com/ukm/app/iconscustomizer/hook/LauncherHooks.kt) 通过修改 `GridConfig$IconConfig.getIconSize()` 返回值实现相对尺度，提供几个版本的类名候选；这说明其适配版本桌面有原生尺寸路径，**不是已验证 K90 当前版本的确切私有 API 或滑杆持久化键**。不要照搬 Hook。
- [HyperIconPack IconArchiveFormat.kt](https://github.com/yungui314/HyperIconPack/blob/546e79b9781f5127285e19d5b7edf1d01b4ece2d/app/src/main/java/io/github/cl0ura/hypericonpack/systemtheme/IconArchiveFormat.kt) 的 `PointsMapping` 将兜底图标比例映射，`ConfigIconMask` 控制遮罩；与全局桌面缩放是不同层。其他实现 [HyperIconChanger](https://github.com/Hollowden/HyperIconChanger) 支持 HyperOS 4 主 PNG 路径。小米没有公开完整私有主题规范，不凭其他 ROM 推断现机内部行为。
- [AOSP IconNormalizer](https://android.googlesource.com/platform/packages/apps/Launcher3/+/653c27bb721b403edce1ef05786a5f0d4910eec6/src/com/android/launcher3/graphics/IconNormalizer.java) 使用可见图像轮廓与凸包面积估计视觉尺度；[HyperDesk IconNormalizer](https://github.com/LuigiColantuono/HyperDesk/blob/99e1ea8dadba0b67782a58a676cbd68fe992ea5d/app/src/main/java/com/ukm/app/iconscustomizer/IconNormalizer.kt) 检测 alpha 边界、缩放并居中，有上限，不失真。借鉴思路，若复用代码核对 Apache-2.0/MIT 具体版本与署名；不引入整个模块。
- [Android Adaptive Icon 设计](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive) 108dp 层、66dp 前景安全区；[AdaptiveIconDrawable API](https://developer.android.com/reference/android/graphics/drawable/AdaptiveIconDrawable) 72dp mask viewport。不能把 Android adaptive 画布规则、静态主题 PNG 外框及 Launcher 显示设置当成同一个数。

### 当前 ICO

`HyperOsThemeProfileDetector` 只读取 PNG IHDR、统计主尺寸（fallback 250px）；它不测有效内容边界、不同主题遮罩和实际桌面显示。 `IconShapePathFactory.canonicalBounds` 为 12..238（226/250 = 90.4%），`AdaptiveIconPackRenderer` legacy 路径按 intrinsic bounds 等比缩放至该范围，但原图内部 alpha 留白保留；adaptive 路径使用 .66f 的层窗口再 clip；Material You 背景同 canonical bounds、前景 mask 放入 42..208（166/250）。PNG 分辨率相同不意味着视觉大小相同。**这是源码证据支持的潜在原因，不是已经实测确定的唯一原因。**

`HyperOs3ThemePatcher` 保留 `transform_config.xml`、`fancy_icons/`、非替换条目。上一轮 K90 动画问题已通过 `is_default_icon` A/B/A 定位。不得为尺寸修复回退此次动画及恢复事务。

## 2. SIZE-01 P0：只读建立设备/主题基准

在授权 K90 测试设备先确认 OS/build、桌面版本、DPI、网格、主题来源、当前用户设置与现有应用/备份状态。固定屏幕分辨率、图标位置、墙纸及标签；记录真实原生主题归档（默认、正常第三方主题、ICO 当前归档），读取 PNG 画布大小、alpha 边界、像素面积/凸包面积、中心点、边缘余量与可取得的 mask/PointsMapping/归档路径。原生基准必须来自未被 ICO 替换的真实主题/可靠备份，不能误用当前已转换的 PNG 自己校准自己。对默认无活动文件情况沿用现有安全路径。只读备份可供测试，不上传原始用户主题、个人数据或桌面布局。

- 同一批图标选至少 12 个实际同包名/组件（含系统应用、第三方、矩形/圆形/异形/细线、预留动态日历/时钟），测原生及目标；不同图标光学风格不能逐像素硬对齐。
- 用户通过系统原生滑杆取最小、中间、最大三个实际位置，再返回原位置。每档分别在同一桌面采集原生与转换后静态截图（必要时测 dock/抽屉）。记录图案外框或实际轮廓宽高、面积、中心、缩放前后状态、已应用主题/hash/是否发生重绘。确认是否原生滑杆对两者同样生效；不可只测主题 PNG 尺寸。
- 如可在授权测试环境只读追踪真实 `getIconSize` 或相关配置，记录确切证据及版本；**不猜设置键、不写 launcher 私有 prefs、不改系统 DPI/数据库、不要求 LSPosed**。若系统滑杆导致目标与原生比例本身随档位变化，先定位是否资源/遮罩/渲染路径或缓存不同，不能靠固定放大掩盖。

## 3. SIZE-02 P1：以原生视觉基准作静态输出校准

仅在 SIZE-01 证实基准后，实施可独立测试、可回退的布局计算组件，Preview 与 Apply 共用同一路径。建议将画布分辨率与可见边界、外框与实际前景、素材固有 alpha 留白分层记录；保留透明背景和素材等比，不制造底色。

- 对 legacy/透明 PNG 与 vector 的实际可见区域做受限检测（忽略极低 alpha 软阴影；阈值/计算方式需基于实际样本确认），将其按目标原生轮廓/视觉面积校准，保留长宽比例、中心与安全边界。不能对线条、细长标志按填充面积强行放大，或剥除原有设计中的合理留白。对某来源有整体一致尺度时优先 pack-level 校准，避免单个图标风格割裂；稀疏/异常/空资源保留或报告，安全限幅、防裁边、避免过度放大低分辨率位图。
- 对 adaptive 背景外框按真实 mask 校准，前景保留 108/72/66 等相应原生语义，避免重复裁切/缩放；Material You 分开校准背景形状和 glyph；形状的面积感知因几何不同，不应强制圆和方外边像素面积完全相等。
- 保持由当前原主题测得的静态 PNG size/alpha 及 exact activity/package 路由；不可改动 PNG 分辨率去冒充系统滑杆。输出确认中心、透明边距、遮罩匹配、不越界。无可靠基准或不受支持 ROM 时安全回退现有比例，不声称已原生对齐。
- 默认自动对齐，无额外手动全局尺寸控制、无后台重写和重复 apply；若实证表明需要可选微调，可另提产品需求（默认关闭，不覆盖系统滑杆）。
- 缓存及渲染 key 如涉及尺寸 profile 变化须正确失效；不改变现有应用/恢复事务。用户后来在桌面改小/改大，应由原生 launcher 对同一个归档正常缩放，不需重新转换。
- 保持现有 `transform_config.xml`、`fancy_icons/` 和 `is_default_icon` 已验证行为。确有真实证据必须修改主题参数时，先提独立最小补丁与 A/B/A 方案，不盲写 `PointsMapping` 或恢复分层 PNG 黑框方案。

## 4. SIZE-03 P0：实测验收

定义可复核一个比例 R = 自定义同类图标实际外观最长边 / 对照原生最长边（仅在可比外轮廓时），同时记录视觉面积与中心偏差，不把不同形状/细线的结果混在一起。建议初始验收目标可比轮廓多数 R 在 0.95–1.05、三档 R 漂移 ≤5 个百分点、无裁边/偏心；具体光学阈值依据 SIZE-01 的原生离散度再锁定，不能宣称这些是官方标准。对无法客观比较的异形 logo，呈现 A/B 截图和定性结论，不强行评分。

|场景|验收|
|---|---|
| K90 原生滑杆小/中/大 | 同一 PNG 归档不重写，原生和转换图标随原生滑杆同比变化；同一 grid 下视觉边距可比，无缓存旧尺寸。 |
| 传统/自适应图标包、Material You | Arcticons/Lawnicons 测试覆盖；透明、异形、长宽不等、细线、圆/方/squircle、半透明、低分辨率、不同 PNG 尺寸均正确；无新增黑/白底。 |
| 主题配置与恢复 | 第三方当前主题、默认无图标归档、切换/恢复、异常恢复、手动映射和目录保护；旧归档安全恢复，动态日历/天气不动。 |
| 返回桌面动画 | K90 同位置、同缩放档位，真实开应用/返回录屏，最终形状/大小不突然跳变，保持 #3 已修复。不得用慢动作插值或重采样冒称原始 120Hz。 |
| 自动测试 | 新增透明边距、alpha 阈值、形状光学策略、边界、中心、素材不拉伸、adaptive/legacy/Material 分离、无基准 fallback、预览/应用一致、配置保留 SHA；原 Debug/Release/现有稳定测试通过。 |

交付设备版本、每一档原始截图/录屏、逐行量测数据、原生/转换归档只读摘要、变更 commit 与测试结果。未完成 SIZE-01 不允许把假设做成默认参数；尚无真机验收的候选不自动发版。