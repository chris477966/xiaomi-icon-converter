# Phase 3 工程状态

- 本次发布版本为 v1.0.1（1.0.1 / 22），签名变更及迁移说明见 [CHANGELOG.md](CHANGELOG.md)，applicationId 为 com.wikiglobal.iconconverter。
- main 在审计时为 e1990d5，代码 0.4.0 / 16。feature/v0.3.0-icon-pack 和 v1.0 为 e50bc1c。integration/v1.0.1-baseline 从标签创建，逐项移植后记录 main 祖先关系，已通过 PR #1 合并到 main。未改历史分支或标签。
- 已完成多包目录、手动分配与试运行整合，保留 v1.0 的 Material、Lawnicons、按需预览、形状、底栏、手动应用与恢复、Root 检查及诊断。详见[审计矩阵](docs/audit.md)。
- 本轮 JDK 17、Gradle 8.7、SDK 35 下执行 clean test assembleDebug。Debug、Release 分别通过 38 套 247 项测试，失败、错误、跳过均为 0。相比前一轮每变体新增 13 项。APK v2 签名和 Lawnicons 12,932 条映射校验通过。
- 当前真机结果见下文。其他设备、省电策略、多用户和旧版数据迁移等仍需逐项验证，参见[真机清单](docs/device-checklist.md)。
- 已知限制包括旧 main 单包数据未迁移、旧版未记录应用模式时试运行会阻止、已应用来源无法确认时会阻止分析。Material 只审计路由。工具页监听试运行报告变化。
- 技术债包括旧存储仍保留、进程退出后的广播送达限制，以及 API 弃用警告。首次构建出现 Kotlin GC overhead，已设 2 GiB 共享堆并限制并发。
- 下一阶段先验证广播送达并明确只读快照语义，见[路线图](ROADMAP.md)。未经审批不得发布。

## 默认主题与第三方图标包真机复测

REDMI K90、HyperOS 4、API 37、KernelSU。无线覆盖安装 Debug，设备 APK 与本地 SHA-256 一致。本轮在系统主题中切换到默认图标，确认起始状态没有活动覆盖文件，系统默认 ZIP 仅含 transform_config.xml。使用原有两套已导入图标包，无需重新导入。

|操作|结果|
|---|---|
|Material You|69 个组件，135 个主题条目。共享 Activity 的两个包各有内容不同的 PNG，未写入歧义入口。桌面显示圆形单色图标。|
|Aivy|解析 5,830 条映射和 5,148 个图标。77 个入口中 32 个有映射、29 个可解析，实际写入 57 个条目。重开后仍可恢复默认主题。|
|Arcticons|53 个组件，105 个条目，桌面显示线框图标。|
|恢复|三次均恢复到没有覆盖文件的状态。系统默认 ZIP 摘要不变，应用记录的模式清空。各轮应用和恢复均观察到新的桌面进程，最终桌面恢复为系统默认。|
|开启试运行|首次安装与覆盖安装分别报告 NEW_INSTALL、REPLACED。系统仍限制广播。Material 只记录路由，不渲染。试运行前后活动文件摘要和桌面进程不变。|
|进程停止|停止转换器后安装测试包，进程保持停止。再次打开后检测到 NEW_INSTALL，Worker 处理成功并清空队列。|
|关闭试运行|覆盖安装没有产生新事件或改写报告。已卸载测试包并恢复关闭状态。|

默认主题的失败回滚、不可读路径、外部替换和并发创建由回归测试覆盖，未在真机注入写入故障。实际应用仍需要用户手动触发。

## 前台应用与恢复复测（历史记录，以下问题见上方复测）

- 在 7969642 之后新增前台重启逻辑，Debug / Release 各 36 套、234 项通过。前台手动应用及恢复成功后检查默认桌面并重启小米桌面，重启失败单独提示。后台壁纸任务和 Auto Adapt 不调用此逻辑。
- REDMI K90、HyperOS 4、API 37、KernelSU。用户选用非默认系统图标后，Arcticons 应用 53 个组件、105 个条目。应用和恢复均观测到新的桌面进程，桌面外观随操作切换，恢复后的 SHA-256、属主、权限和 SELinux 标签与备份一致。
- 已知阻塞项：系统默认主题缺少活动 icons 文件。两个包共用同一完整 Activity 类名时 Material You 因条目冲突中止。Aivy 的二进制 XML 排在文本资产前面，解析器未读到映射。新安装广播被系统策略拦截，覆盖安装产生 REPLACED 并完成试运行。尚未验证 Material You 成功写入后的重启。

## PR #1 二次复审（历史记录）

- 在 ed6ea39 上新增 11 项测试。JDK 17、SDK 35、Build Tools 34.0.0 本地执行 clean test assembleDebug、verify-apk.sh 和 verify-lawnicons-provider.sh 通过。仅验证 Debug APK 本身，未验证本次构建与历史安装包的签名兼容性。
- 前台主题操作与壁纸任务共用进程内互斥锁。安装后触发回滚时清理模式和 Material 安装记录。回滚成功后清理会话中的安装摘要，回滚无法确认时保留备份。安装前失败保留原绑定。
- Dry Run 读取 Drawable，加载失败的组件不计入拟替换条目。多入口复用正式规划器，按资源身份比较冲突，可能保守阻止不同资源渲染为相同像素的情况。未执行 PNG 渲染或系统写入。
- 分析期间已应用版本变化会保留事件并重新调度。广播异步入队，关闭再开启后拒绝旧事件。Worker 连续失败最多重试三次，未提交事件保留至下次调度。
- 本轮没有运行模拟器、HyperOS 真机、Root 写入或回滚。以下为旧构建记录，摘要不适用于本轮 APK。

## 历史本机候选记录

clean test assembleDebug 在 46 秒内完成，75 个任务全部执行。verify-apk.sh 和 apksigner 均通过。APK 为 app/build/outputs/apk/debug/app-debug.apk，26,330,780 字节，SHA-256 为 e646596e1953f4640c37cf346fe42102b9ec464dbbbc54bdc29e1a4c57bdcaa4。

Android Debug v2 证书 SHA-256 为 e31fa4a6f441c7c8f4441b4b8bd2db1f6c42e91f5bdb404462d38bb3df2fc230，与下载的 v1.0 一致。Pixel 8 Pro API 34 临时模拟器安装 21 后使用 adb install -r 升级到 22，冷启动返回 ok，主界面与两模式底栏可见。未预置用户数据。CI 生成独立 Debug 密钥，不能用其产物替代本机升级包。

初版 4909fd5 在 API 34 模拟器前台实测通过。修正前清单接收器未产出报告。修正后从设置开启，安装及覆盖安装 Lawnicons 2.18.0，分别记录 NEW_INSTALL、REPLACED。两次 Worker 均 SUCCESS，均因 NO_ACTIVE_APPLIED_MODE 阻止，拟替换条目为 0。关闭后队列为空。此结果不覆盖系统后台或已有受管主题下的真实行为。

独立复审修复了应用退到桌面后动态接收器注销、旧任务覆盖报告及跨包状态错位。见[复审记录](docs/pr-1-review.md)。应用进程退出后不保证事件送达。
