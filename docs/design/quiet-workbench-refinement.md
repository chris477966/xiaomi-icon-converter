# Quiet Workbench：ICO UI 精修工单（用户已确认 A 方案）

2027-01-01，北京时间。基线 PR #10 head `bc25e96835331e53bb71548f72d2b4a9490c5fe3`，建立在设计 PR #9 和 Sol 初版上；正式版 v1.0.3 不动。本工单仅需求，不是代码实现。

## 1. 真实证据与设计决定

UI 顾问实际目视 Android 14 / API34 模拟器截图包，属于旧提交 `3717a8d`，同一合成测试图标包（8资源、19个桌面组件、4匹配）；不是 HyperOS/K90，也不是最新提交截图。普通393dp主屏上部约占35%才到第一个图标，3列和重复状态文字浪费空间；320dp/200%字体模式切换等高有问题；横屏首屏网格仅露部分，虽然现有可滚动，发现性较差。最新 bc25 已修改模式分段等高（需补证据），不要重复修。已有安全窗口/API与IME处理方向正确，但截图没有显示真实底部系统手势条，不能据此通过验收。

用户已选 **A：Quiet Workbench**（精致原生工作台）；B 的大型视觉画廊与即时预览可作为后续独立预览页研究，本轮不实施。目标：像成熟原生手机工具，日常使用高效，同时所有动作具有统一的自然、可中断触感。

## 2. 视觉工单 UI-05：精简与密度

- **顶部**：背景可延伸至状态栏，导航内容置于真正安全区下方。单行约52dp，HyperIcon 20–22sp 半粗，右 Settings 原生图标48dp触达；去掉装饰及副标题。设置返回时保持当前模式/搜索/滚动位置。
- **模式**：精简同级页签，约48dp高；Apple 用轻量平面或细 indicator（不堆巨大分段卡），Monet 用原生 tonal/indicator。两模式结构一致，选中状态语义明确。优先原生 Material3 tabs 实现，不能改业务切换回调。其中 Material You 两行时等高、无截断。
- **来源行**：约64dp、16dp边距。包名16–18sp、最多两行（完整名在管理内）；真实匹配计数12–14sp、右侧单一管理入口。Material You 同一结构呈现颜色来源、生成状态、色板。仅必要摘要，无重复营销式文字。资源损坏/目录修复、历史包无选中等安全功能不藏匿。
- **工具行**：约48dp，预览组件数、按形状、搜索。搜索支持展开/收起及清空，保留当前已实现筛选与滚动状态，不能影响真实总数及匹配统计。无键盘覆盖 CTA 或输入跳动。
- **真实预览网格**：常规393dp字体优先4列（64dp图标、13sp名称最多两行，tile约104–116dp），320dp触达不足时回退3列，字体200%时降列或列表；不缩系统字体。正常态以聚合说明，手动、冲突、不可用、保留原图等例外状态用紧凑语义标记，不仅颜色。TalkBack/semantics 必须保留各项目真实状态。无每格卡底/伪造图标形状。首屏普通393dp尽量显示三至四完整行；低高度不强求行数，以操作可达及不截断为准。
- **底部**：一个既有合法 CTA（生成预览／检查Root／应用并重启），约52dp、左右16dp，随主题动态配色。CTA 下边留系统 inset + 8dp 起点，不把伪造白条画进 App。最后一格可完整滚过底栏；键盘出现时按既有逻辑隐藏 CTA。busy/确认/失败与所有业务保护不变。
- **横屏**：依据可用宽高/字体设计自适应；宽屏可采用原生双栏，左约220–260dp控制区、右预览与 CTA；狭窄或 200% 字体维持可滚动单栏/列表。避免固定高度导航占满屏。不增加额外依赖来做双栏。
- **单图编辑**：保留现有原图/目标对照、来源搜索、手动恢复、管理/删除安全。收紧空白；当前选择有明确勾选/描边。仅一个明确返回/关闭入口。原有设置分组继续使用，简化重复说明但不能删除安全提示。

### 样式 token
统一4/8dp间距节奏，屏边16dp，分组16–24dp，常规控件48dp触达。Apple 浅色可由 #F5F5F7/#1C1C1E/蓝 #0065DB 起步，暗色 #111113/近白；Monet 沿用真实 dynamicColorScheme + 现有低API fallback。相同信息层次，避免每个组件独立改圆角。不要为了高保真概念稿复制 iOS 专用 API 或把系统字体替换成未经授权字体。

## 3. UI-06：动效与翻页

- 点击即时响应，局部按压 scale 1→0.97 作为试验起点，释放用现有 Compose spring，dampingRatio 约0.8–1、stiffness 400–700 为初始调整参考，最终以设备观感和取消流畅度验证。不在危险操作误触上发出成功反馈。
- 同级模式只做 indicator/颜色短动画，不用全页左右滑动；设置属于层级导航，可使用标准进入/返回过渡。弹出 Sheet 直接用现有原生手势和物理动画；按压/手势连续时保持触摸位置和速度，松手后沿惯性回位；动画中途取消或反向不突跳。
- 只有共享同一对象的详情/预览，才考虑现有 Compose 版本可用的共享元素；无需为此引入依赖/改造完整导航架构。没有实际对象连续性就不要伪造共享动画。
- 高频控制不加等待，模式切换保持状态；系统降低动画/关闭动画时所有操作可用，无滞留遮罩/点击丢失。避免整页大面积模糊/实时重排/多个并行动画导致卡顿。
- 禁止修改 HyperOS 桌面动画、is_default_icon 或 Root 行为；App 内导航与桌面动画是不同问题。

## 4. UI-07（发布硬门槛）：顶部与底部系统区域适配

用户明确要求所有 App 适配顶部状态栏、刘海/挖孔和底部小白条。Android 以真实 Edge-to-edge、WindowInsets.safeDrawing/systemBars/displayCutout/IME 为准，而非固定 dp 或假系统栏。Compose Scaffold 的 padding 消费一次；互相嵌套页面/Sheet 不重复叠加。背景可自然延伸进入系统区域，安全内容/触控不得进入遮挡区；系统状态图标与导航手势条在浅/深、Monet动态色、高对比时清楚可见。三键导航允许平台系统 scrim，不强行清除系统安全保护。
- 手势导航：录屏/原始截图显示实际系统状态栏和底部白/黑手势条，无双层背景、缝隙和遮挡。
- 三键导航：按钮可见、底栏可达，不能被系统键盖住。
- 横屏/挖孔：左右安全区与上下区域分别正确，无裁切，旋转不丢状态。
- IME：搜索键盘出现/收回时控件可达、布局不突跳；Sheet与输入不重叠；返回先按原生逻辑关闭键盘。
- 系统降动画、字体200%、深浅及不同动态色均验证。不能只在模拟器关闭系统导航栏的截图上宣称通过；K90 实机必须验证手势白条和桌面操作。

## 5. UI-08：验收与保护

1. 取得 exact HEAD 的前后截图与实际操作录屏。393/320dp、常规与200%字体、横竖屏、Apple/Monet×浅深、手势/三键、挖孔/IME，覆盖空、加载、正常、异常、手动、管理多包/长名。
2. 至少连续十轮：模式切换 → 搜索 → 单图编辑 → 返回 → 设置 → 返回；允许快速双击/取消/反向，状态/焦点/滚动连续。屏幕读屏触达、普通文字对比目标4.5:1/大字3:1。
3. 真机 release-like 性能对比：记录实际支持刷新率、同一操作路径的 FrameTimingMetric frameOverrunMs P50/P90/P95/P99 与 jank 次数，60/120Hz 名义帧间隔分别16.67/8.33ms；可将 P95≤0ms 作为初始项目目标，而不是官方保证。录屏重采样不是实际120 fps。无实机数据标待验，不凭静态图通过。
4. 通过已有 Debug/Release suites；在 K90 验证应用/恢复/缓存/外部主题变更及原桌面动画。保持安全目录重建、试运行 Auto Adapt、Root、Lawnicons、手工映射、签名/包名及持久化逻辑。Debug 不覆盖正式版、不要求卸载已有正式版。若版本变化须另走发布授权。
5. 更新验收报告，逐项记录源提交、机型、OS、实际刷新率、结果及截图。优先修消费 inset / 动效安全，其次视觉，不做大范围无关重写。

## 6. 原始参考

- [Android Compose Insets](https://developer.android.com/develop/ui/compose/system/insets) · [app bars](https://developer.android.com/develop/ui/compose/components/app-bars) · [tabs](https://developer.android.com/develop/ui/compose/components/tabs)
- [Compose spring](https://developer.android.com/develop/ui/compose/animation/customize) · [动画与性能](https://developer.android.com/develop/ui/compose/animation/quick-guide) · [Predictive Back](https://developer.android.com/design/ui/mobile/guides/patterns/predictive-back) · [FrameTimingMetric](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-metrics)
- [Lawnchair 图标编辑真实设计](https://github.com/LawnchairLauncher/docs/blob/main/help/core-features/theming-and-icons.md) · [Now in Android](https://github.com/android/nowinandroid) · [Compose Samples](https://github.com/android/compose-samples)
- [Emil Design Engineering](https://github.com/emilkowalski/skills) · [Impeccable](https://github.com/pbakaus/impeccable) · [UI UX Pro Max](https://github.com/nextlevelbuilder/ui-ux-pro-max-skill) · [Cuvii](https://cuvii.dev/skills/) · [Zachary 连续动效](https://zacharyzhang.com/blog/app-animation)。借鉴规则和设计，不盲装技能、不移植Web实现，优先已有原生组件。

Codex 在 PR #10 上接续开发。此文档为 PR #9 的补充，若与旧构思有视觉冲突，以当前用户已批准的 A 方案为准；原有业务与稳定性验收不变。