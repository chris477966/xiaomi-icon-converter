# Desktop Studio V2.1 · 图标工作台精修 (研发工单)

用户已确认 2027-01-01 北京时间方案，并追加状态文案修正。基线：正式 v1.0.4 Build 25，main `6629c5c7dad431f2c290df5ff5648339c666e267`。本 PR 只有设计/验收要求，不是已经实现；交 Codex 在本分支完成实现。最新稿覆盖旧 Quiet Workbench 文档的视觉部分；业务、稳定性、安全与验收要求继续有效。

![用户批准的 Desktop Studio V2.1 双屏概念图](desktop-studio-v2.1.png)

图中为真实历史测试素材的静态概念，4/19、18/19 只是示例，不是当前设备数据。画布背景只是预览，不是系统桌面截图；不可把示意统计、壁纸色或系统栏写进实际应用。图标最终比例/原生缩放兼容另见 [#13](https://github.com/chris477966/xiaomi-icon-converter/pull/13)，不能用本视觉工作替代测量。

## 目标/非目标

将图标本身作为主要视觉内容，减少重复文字、状态噪音和伪导航；图标包与 Material You 同一布局骨架，保留实际苹果/莫奈界面风格切换。用户一眼看到效果，次要操作自然靠近内容。只调整工作台、相关展示状态、应用按钮交互及自身 launcher 资源；不重写主题/根权限/恢复事务、图标生成与匹配算法、自动适配、目录缓存/校验、HyperOS 桌面动画或 is_default_icon。保留所有现有功能与数据：导入/管理多包、配色来源、Apple/Monet、形状、搜索、单图编辑、手动来源覆盖/恢复自动、设置、报告、备份/恢复、缓存、诊断、Auto Adapt。

参考源：现有 [Quiet Workbench](quiet-workbench-refinement.md)、[Android Adaptive Icons](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive)、[Compose Insets](https://developer.android.com/develop/ui/compose/system/insets)、[Lawnchair icon settings](https://lawnchair.app/images/blog-lawnchair-16/themed-icon-settings.png)、[Arcticons Material You](https://arcticons.com/img/phone_you.webp)、[HyperIconPack](https://github.com/yungui314/HyperIconPack)、[HyperDesk](https://github.com/LuigiColantuono/HyperDesk)。借鉴视觉层级/交互，不复制第三方源代码或资产；如实际复用，先核对具体许可证。

## DS-01 · 布局与视觉

| 区域 | 实现 |
|---|---|
| 顶部 | HyperIcon 图标及单一品牌字标，设置图标48dp触达，真正状态栏/挖孔 inset。设置是层级页，不加入伪底栏；返回保持模式、筛选/搜索和滚动。 |
| 模式切换 | 图标包 / Material You 两个同级可访问 tab；细 indicator 平滑衔接，选中语义明确。不把工具行做成第三组 tab。 |
| 主预览 | 「桌面预览」标题，右上单独搜索按钮，圆角画布放真实可视图标，使用原始/生成图而非重新画假图标。画布背景只为衬托、非系统截图；首次使用可一次性提示「点按图标编辑」，之后完全收起，不留空白。常规4列，可用宽度/大字体回退3列、2列或列表。完整组件可滚动，不只显示示例的前12个。 |
| 来源与状态 | 紧凑单行/双行：当前包名+真实匹配数，或配色来源+真实生成数；旁边/下方单个可点按的未匹配/未应用配色统计入口。搜索过滤不能改变全量统计。 |
| 次要操作 | 「管理图标包」「图标形状」或「配色设置」「图标形状」浅色 action chips；宽度适应文字，不三等分。搜索独立上移；不增加底部导航。 |
| 主 CTA | 就绪时唯一主按钮「应用到桌面」，按实际流程检查/确认，详见 DS-04；Material 未生成时仍有「生成预览」；无包时突出「导入图标包」。不展示无意义的空按钮。 |

空状态：未导入包时以「从一个图标包开始」和明确导入按钮为主体，可展示真实原始图标预览，不把未选择包的全部应用标成失败；导入失败、无匹配、资源损坏、取消、加载和 busy 都有明确且可恢复反馈。零匹配时不能绕过原应用限制；历史包管理/删除确认保留。全量列表和搜索交互不变，模式的独立滚动、搜索、筛选依次保存，旋转/返回恢复实际状态。匹配/生成状态依据当前数据，不从静态 Demo 取值。

## DS-02 · 颜色/字体/布局令牌

建立统一可复用的 token，优先扩展既有 `HyperIconTheme.kt`/Compose Material3，不创建第二套互相冲突主题；如下为概念起点，最终按实际对比度与操作验证：
- Apple/默认浅色：背景 #F4F6F9、主文字 #16151A、次文字 #626B78、主 accent #2859C9、操作 chip 浅 tonal surface；主 CTA 深炭色或低饱和深藏青。深色必须有明确 surface/文字对比。Monet 尊重现有 dynamicColorScheme 和低 API fallback，CTA 使用主题色，不硬编码截图配色。
- 页面边距 20dp（窄屏可16dp），8/16/24dp 节奏；品牌24–26sp、页标题22–24sp、来源16–18sp、正文14–16sp、图标标签12–13sp；系统字体缩放不被截断。画布圆角24–28dp，chip 圆角20–24dp，主按钮圆角24dp、高50–56dp，所有实际可触控区域至少48×48dp。
- 预览 icon 的空间按可用宽度动态计算，52–64dp 为常规初始参考，真实资源等比显示且不更改 PNG 的 alpha 边界或掩码；本 PR 不改变 #13 未实测的原生尺寸比例。对圆/方异形保持真实输出。浅色统一、明度分层、弱化装饰分隔线；主题色只强化可操作/选中对象，不用于无意义的状态点。
- 保留真实 edge-to-edge；inset 仅消费一次，CTA 留底部系统手势安全距离；键盘打开时可访问输入/列表，避免双层 padding 或 Snackbar 遮挡。横屏/窄宽/200%字体按内容可达自适应，不硬塞4列。

## DS-03 · 状态与筛选（用户反馈已确认）

**不再在每一个未匹配图标右上角画小圆圈或像选择框的空态标记。** 默认聚合状态入口，点按后筛选实际组件并显示必要的状态标签。失败/冲突/手动选择有区分清晰、非勾选型语义，不能仅依赖色彩。首次提示一次，移除冗余说明。读屏仍明确每个图标的真实状态。

| 对象 | 文案及语义 |
|---|---|
| 图标包，无候选匹配 | 「未匹配」；真实查找/匹配失败才用「匹配失败」；资源损坏或冲突继续分别提示「资源不可用」「匹配冲突」，不混为一类。 |
| Material You，未成功生成/未采用配色 | 「未应用配色」；聚合如「未应用配色 1」。指该预览组件未采用配色，不代表已经写入系统。失败详情展示真实原因（如不支持/生成失败/来源不可用）。 |
| 手动明确选择原图（KEEP） | 仍保留用户手动覆盖数据与撤销入口；说明为「手动 · 未应用配色」，不能把手动选择判为匹配/生成失败。默认界面不再笼统显示「保留原图」。 |
| 已匹配/已生成 | 聚合统计为主，详情有真实类型；手动成功标识只在确有手动状态时出现。 |

一键筛选/取消，显示命中列表及空结果；与关键词搜索可组合，统计仍为全量，切换模式保留各自选择。使用真实 component 标识而非显示名、drawable 名或包名合并错误。现有 `WorkbenchPresentation.kt` 的 PackPreviewStatus/过滤及 `IconWorkbench.kt` Material 状态判定可作为入口；补充纯函数/Compose 单测，尤其 KEEP vs 生成失败、资源不可用、冲突、重复标签、未导入包、0匹配、取消筛选。

## DS-04 · 应用流程/Root

- `workbenchAction` 继续按现有合法条件判定：无包、无可用资源、0匹配、生成未完成、正在加载或执行/待确认不得应用。未生成 Material 时先「生成预览」。按钮以用户目的命名，而不是后台步骤；busy、错误、禁用原因保留。
- 可应用预览的主按钮统一「应用到桌面」。已有 Root 时走既有 mode-aware apply gate；未知/未授权 Root 时点击触发已有 checkRoot，明确显示授权状态及失败后的下一步；只能在当前用户确实批准且已经确认预览仍有效后继续现有 apply 流程。Root 检查成功不能因 recomposition 或晚到异步结果偷偷写主题；可复用二次确认/显式继续动作，保留 rebase 确认。一次点击至多一个在途任务；模式/包/预览变化、关闭、取消或拒绝 Root 必须废止过期意图。
- 点击前允许只读工作，Root 授权/检查不能被修改为自动特权写入。应用/恢复须保留已有事务、备份、外部主题冲突处理、状态及桌面重启提示，不新增后台 apply。用户清楚可能触发桌面重启。
- `IconConverterScreen.kt`（ActionBar/现有回调）、`IconConverterViewModel.kt`（checkRoot/applyCurrentModeToSystem/confirmRebaseAndApply）为接入点；原业务回调可保留，不绕过 ViewModel 的安全门。已有 320 Debug + 320 Release 回归不能破坏。

## DS-05 · HyperIcon 自身启动图标（与 #13 分离）

已确认 v1.0.4 `app/src/main/AndroidManifest.xml` 的 icon 与 roundIcon 均指向 `@drawable/ic_launcher`；`app/src/main/res/drawable/ic_launcher.xml` 是108dp全幅蓝色正方形 legacy vector。只在工作台套圆角展示槽并不能修复实际桌面启动图标。

用 Android adaptive-icon 前景/背景方式：分离现有蓝底与白色/浅蓝品牌 mark，保留识别性，对 foreground 安全区（108dp画布、中心66dp）进行光学拟合；不要裁切标识，也不要把任意用户图标都裁成同一形状。添加 v26+ adaptive mipmap 资源及兼容 fallback；icon/roundIcon 指向相应资源，确保支持系统 launcher 蒙版。API 旧版/不支持时有正确 fallback。真实工作台从实际安装图标取样，展示槽只作 UI 呈现，不冒充输出。禁止为此改主题归档、系统 DPI、Launcher hook 或生成方式；包名、签名、版本升级路径不变。检查该 App 自身在原生 K90 桌面与转换预览中的效果，以及系统不同形状/大小；本事项不意味着完成 #13。

## DS-06 · 动画及安全区验收

保持原生 Compose 组件、tabs indicator/局部按压 spring，按下立即响应，释放回弹可打断；轻微 scale 0.97 可作起点（不是硬指标），不连续摆动/强行整页切换、不用动画处理业务提交。动画期间可反向、重复点选、取消，无跳转/旧状态闪现。尊重系统减少动画。设置/Sheet 返回保持预览和滚动。

验收矩阵（全部以实测标注 PASS/FAIL/待验，记录 exact commit 和真实设备/系统版本）：
1. 393dp/320dp、200%字体、横竖屏、浅/深、苹果/莫奈、刘海挖孔、手势白条/三键、IME 搜索、TalkBack、长名称。真实系统栏，不允许应用内绘制假状态栏或白条。正常字体4列不能挤压48dp点击；首屏至少力争3行、低高度不强求。
2. 初次导入/取消/损坏包、无匹配/部分匹配、手动映射/撤销、生成/未应用配色/KEEP、聚合筛选+搜索、空列表、模式切换和设置往返；检查计数、筛选真实且精确，无默认未匹配圆圈。
3. Root 不可用、拒绝、成功、操作中抢点、模式包变化、取消/重开、待确认外部主题；检查无重复 privileged write、无旧请求越权、正确确认/rebase/恢复。
4. K90 原生 launcher 自身图标无裁边、不同系统 shape 的 adaptive mask 正确；应用/恢复+返回桌面动画回归保留，不破坏已修复的 is_default_icon。#13 三档尺寸测量由独立工单负责。
5. Debug/Release 原有测试和新增状态/权限/过滤/展示回归；先模拟器，再授权 K90 真机（不卸载原正式包或覆盖用户数据）。从真实设备获取操作录屏和 FrameTimingMetric P50/P90/P95/P99 overrun/jank 对比；勿以采样录屏冒充120Hz实测。不能仅凭静态概念图宣称完成。
6. 实现后向 PM 提交实际首屏、导入空态、筛选、图标编辑、Root 及设置截图/视频，附实测限制。未经评审不合并、不发布。优先级：#13 原生尺寸问题仍是 v1.0.5 优先项，视觉 PR 独立可并行但不提前更改 pack-wide 尺寸。