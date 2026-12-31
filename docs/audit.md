# Phase 3 基线审计

起始工作目录为空。HTTPS 新克隆后 main 工作树干净。见[分支、23 个发布标签、完整独有提交及文件与声明变化](history.md)。共同祖先 b4ecfe5，main e1990d5（0.4.0/16）独有 3 次，feature/v0.3.0-icon-pack 和 v1.0 同指 e50bc1c（1.0.0/21）独有 8 次。两端有 25 个文件不同。所有可达版本配置最高 21。GitHub v1.0 APK 实测包名 com.wikiglobal.iconconverter，21/1.0.0，SHA-256 3cb43c2254b3637a681c1c104b7cd11c4e67184f97956a787b930b72d6884d3b 与附件 digest 一致。标签和附件版本相符，未证明历史构建逐字节可复现。

## 决策矩阵

|模块|分类|证据和处理|
|---|---|---|
|README|重复实现|两端内容相同，追加候选说明|
|app/build.gradle.kts|存在冲突|保留 v1.0 的环境变量 release 配置和默认 Debug 签名，只改版本。两端依赖相同，已有 WorkManager、Robolectric、Mockito。JDK 17，SDK 26–35，target 35|
|Manifest / PackageChangeReceiver.onReceive|必须保留、尚需验证|沿用 main 的 package scheme 和 ADDED、REPLACED，未加权限。实际后台广播送达依赖系统，处理器测试不证明送达|
|InstalledAppsRepository|必须保留|launcherAppsForPackage 限定包名，复用 launcherAppsForIntent 归一化与去重|
|AutoAdaptCore|需要适配|PackageEventHandler → PendingPackageStore → 7 秒唯一任务 → AutoAdaptDryRunEngine → AutoAdaptDryRunStore。仅读本地备份索引、launcher、已应用模式及目录，关闭时取消清队列，Worker 入口复查。Material 标记 deferred|
|SelectedIconPackStore|重复实现|保留原存储与回滚测试。单包导入路径可以废弃，不从旧副本推断当前活动包。旧 main 用户可能需要重新导入|
|IconPackProvider / IconPackParser|必须保留|保留 import、parseApk、资源发现和索引。loadPersisted 可能更新目录，审计改用 sourceFile 与新增 catalogSignature 只读校验，解析前后检查 SHA|
|IconConverterViewModel|存在冲突|保留多包 recomputeMatches、setActiveIconPack 和手动分配。审计复用 IconMatcher 和 IconAssignmentResolver.resolve。成功应用记录模式，恢复成功清空。升级后无记录时阻止推断|
|MainActivity / IconConverterScreen|需要适配|接回 CreateDocument、SystemToolsScreen 开关、摘要刷新和报告，保留 HyperIconTheme、现有底栏、诊断和路由导出|
|MaterialPreviewBitmapCache / PreviewBitmapPipeline|必须保留|preview 按 generation、组件、尺寸延迟解码，LRU 上限 36。保持 v1.0 文件|
|LawniconsProvider|可以废弃|沿用 v1.0 删除旧类的选择。LawniconsThemedProvider 核对内置 2.18.0 SHA，脚本实测 12932 个不同包名|
|HyperOS / Root / Monet|必须保留、尚需验证|未改 v1.0 实现。FileThemeSessionStore.load 只读，审计仅使用 sha256 和路由解析，不调用应用、恢复、刷新或 su。授权真机验收另列|

复查范围可执行 git diff v1.0 HEAD -- app 和 git diff e1990d5 HEAD -- app。测试中的依赖扫描只查直接引用，实际设备副作用需另测。

## API 34 事件复测（4909fd5 历史记录，后续见[独立复审](pr-1-review.md)）

首次模拟器试运行通过 UI 打开，确认 SharedPreferences 的 enabled 为 true。安装内置 Lawnicons 后等待 18 秒，只有设置文件，无队列与结果。覆盖安装后仍未观察到报告。不能仅凭此判断所有设备的行为。为修复可见期间的事件缺失，MainActivity.onStart 通过 ContextCompat 以 RECEIVER_NOT_EXPORTED 注册同一处理器，在 onStop 注销。沿用原 action、scheme、开关、去重和 Worker。未引入常驻服务、轮询或额外权限。进程退出或退至后台后仅依赖原清单接收器。
