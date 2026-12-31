# 开发约束

- 先检查工作树、远程、标签和正式 APK，基于可核验提交开独立分支。保留用户修改与历史，不重置 main。合并、发布、改标签或签名需要明确批准。
- Auto Adapt 默认关闭，仅可记录事件、读取本地来源、分析与保存审计。禁止后台 Root、主题或 ZIP 写入、刷新、强停及未确认系统操作。
- 使用 IconPackProvider 和 IconAssignmentResolver。避免第二套活动包。保护手动覆盖、路由、Monet、Lawnicons、36 项缓存、底栏与完整诊断。
- 不提交密钥、local.properties、用户报告或构建产物。使用 JDK 17 和 SDK 35，执行 README 的构建、验证及 sh scripts/verify-lawnicons-provider.sh。
- 报告测试变体、失败与未测项。模拟器不可代替 HyperOS 真机。发布执行 RELEASE.md，CI Debug 证书不可视作历史发布证书。
