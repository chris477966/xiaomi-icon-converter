# P0-ANIM-02｜参考已知同类修复：保留透明主 PNG，恢复原生动画交接

## 目标与关系

本工单补充 [PR #3 / P0-ANIM-01](https://github.com/chris477966/xiaomi-icon-converter/pull/3)，不是第二套生产实现。优先于 PR #2 的稳定性需求。由 Codex 在现有 P0 修复工作基础上执行；两条 PR 不同时修改同一生产代码，最终只保留一个验证通过的实现。本文独立于 #3 的工作分支，便于研发阅读，不改变 #3 的实验记录。

截至 2027-01-01 北京时间，PR #3 已在 REDMI K90 / HyperOS 4 / API 37 / Launcher RELEASE-8.01.02.9259-261013-11161138-R 上完成单图标实测（[记录 f848c089](https://github.com/chris477966/xiaomi-icon-converter/blob/f848c089e1e97bd7d6db16230674fb6e72fce735/docs/p0-k90.md)）：正式版跳变；恢复原生正常；仅改圆形遮罩无效；加入透明背景和前景层后跳变消失，但浅色壁纸明确显示黑色方底；撤回实验后再次复现。说明分层改变交接行为，但不是可接受的修复，不继续盲试全量分层。

## 已核实的外部源码依据（MIT 项目，仅参考）

- [HyperIconPack v0.9.39：透明分层黑框修复](https://github.com/yungui314/HyperIconPack/commit/ba19af32cb437425ae5381f86ad936d62a3575fd)：README 和转换器源码记录部分 HyperOS 3 Launcher 将透明背景层处理为不透明黑底；普通图标改为保留 alpha 的单张主 PNG，禁用 LayerAdaptive 读取。
- [HyperIconPack v0.9.41：稳定主题动画](https://github.com/yungui314/HyperIconPack/commit/270f28115589c4fdda7a4364f2bbbdb5b32beb11)：README 明确描述开/关应用时图标形状短暂闪成圆角矩形的修复。实际 diff 在 IconArchiveFormat.kt 中保留单图、移除全矩形 FullMask、生成匹配形状的 ConfigIconMask、PointsMapping 和适用的原生 mask/pattern/border；RootThemeIconInstaller.kt 备份 global is_default_icon（含不存在状态）、在应用时同步其状态、恢复时还原。
- [项目 README](https://github.com/yungui314/HyperIconPack)：作者记录验证环境为 Xiaomi 14 / HyperOS 3.0.303.0 / Launcher RELEASE-6.01.05.2407-06081949。当前 README 还描述刷新系统主题图标资源、使缓存失效和通知主题变更的方案。以上为上游自述及提交证据，不等于本项目 HyperOS 4 已验证成功；也不能仅凭复合提交断言某个字段是唯一根因。

本项目 main c2c0ea5 的 [HyperOs3ThemePatcher.kt](../app/src/main/java/com/wikiglobal/iconconverter/hyperos/HyperOs3ThemePatcher.kt) 写入静态透明 PNG，保留原主题 transform_config.xml 和 fancy_icons。[ThemeRootExecutor.kt](../app/src/main/java/com/wikiglobal/iconconverter/hyperos/ThemeRootExecutor.kt) 现有刷新广播及重启桌面路径；未发现 is_default_icon 处理。[ThemeBackupManager.kt](../app/src/main/java/com/wikiglobal/iconconverter/hyperos/ThemeBackupManager.kt) 的会话状态目前以主题文件为核心。此差异构成优先验证方向。

## 研发顺序：先验证最小改动，不直接移植整套模块

1. **建立可复现基准。** 使用授权 K90 测试机、Arcticons Material You 圆形、系统设置及 MainSettings 路由，保持原 PNG、图标位置、壁纸、手势、动画倍率不变。记录原生、正式版的图标状态、主题配置、缓存刷新与静态/动态录屏，以 #3 数据为基准。仅检查本机正常主题与参考格式，避免改变无关资源。
2. **优先隔离系统状态。** 确认 K90 的 is_default_icon 是否存在、原生与异常状态是否不同，以及 Launcher 是否实际消费此状态。只有在测试机确认字段语义、具有恢复方案且有授权时，才验证与正常主题一致的状态。分层关闭、保留主 PNG、配置保持原样；先验证状态单独变化，保持必要刷新步骤一致，并记录开/关应用的效果。未知/不适用则跳过写入，注明证据。严禁把上游数值无条件写入所有设备。
3. **再隔离遮罩和通用变换。** 在状态验证的基础上分别对照形状匹配的 ConfigIconMask、PointsMapping、原生通用 mask/pattern/border 及缩放。遵守图标包原始 alpha 和用户选择形状，禁止固定为圆角方形。不能因为上游关闭动态配置就破坏原主题日历、时钟、天气或 fancy_icons；应保留无关配置和归档内容，必要调整必须有证据。
4. **核实刷新链路。** 对照正常应用主题时系统如何让图标缓存失效及通知桌面；评估现有广播与上游原生刷新路径的效果。不能通过关闭动画、反复重启 Launcher、延长等待或全局 Hook 掩盖问题。先保持相同刷新条件完成因果对照，再判断是否需要改变刷新实现。

最小对照矩阵：
| 实验 | 主 PNG | 系统状态 | 遮罩/变换 | 刷新 | 结果记录 |
|---|---|---|---|---|---|
| A 正式版 | 不变 | 原值 | 原值 | 现有固定流程 | 已复现，重测 |
| B 状态单因素 | 不变 | 正常主题参照 | 原值 | 与 A 一致 | 待实测 |
| C 配置单因素 | 不变 | 原值 | 形状匹配的最小配置 | 与 A 一致 | 待实测 |
| D 必要组合 | 不变 | 已证实适用 | 已证实适用 | 与 A 一致 | 待实测 |
| E 刷新差异 | 不变 | 与可复现组一致 | 与该组一致 | 对比真实主题刷新 | 待实测 |

若单因素通过即优先最小改动；不得把多变量一起改变后声称确认唯一根因。若没有任何组通过，再回到正常主题的档案/实际资源路径调查，不强行增加 0.png/1.png。

## 系统状态与数据保护

- 若最终确实需要新增系统状态写入，纳入同一主题应用/恢复生命周期：首次修改前持久保存原值（区分不存在、0、1、其他值、不可读），后续换图标不覆盖最初快照；写入后回读核验，失败不报告成功。恢复/失败回退验证原值和原主题文件，同时保护用户/第三方后来修改的状态，不盲目覆盖。
- 结合 PR #2 的主题恢复事务边界；本热修复只需实现本次新增状态的必要安全保障，不能以依赖完整稳定性改版为由拖延 P0。模拟首次应用、连续重新应用、恢复、写入/刷新失败、进程重启、外部主题修改与状态缺失。无法可靠恢复时停止实验，不发布。
- 不引入 Xposed/LSPosed、DRM 绕过、额外系统进程注入、持续后台 Root、扩大授权或复制上游整套实现。只用现有已授权测试流程。

## 产品验收（与 PR #3 共用）

先确保 K90 设置图标在深色和黄色壁纸上同时满足：
- 原生打开与返回桌面的动画连续，窗口正常自然形变允许；图标交接无矩形伪影、断帧闪变或末帧跳形。
- 最终图标形状、大小、位置、图案及颜色匹配用户选择；圆外真实露出壁纸，不能出现黑框或额外背景。
- 恢复原主题后，原有/无活动主题状态、图标状态、归档校验与原生动画均恢复。

通过原始复现组合后，再完成 #3 的两种明显不同形状、Material You 模式、第三方 adaptive 与扁平来源、手动覆盖、Activity/别名、未替换图标、已有第三方主题、形状切换、开/闭应用、手势及可用三键导航矩阵。每个关键组合至少连续三次，提供 APK SHA、真机环境、原始帧/脱敏录屏及实际测试结果。120fps 重采样不等于采集120fps；亮区差值仅作辅助，不能代替视觉判断。CI 及对应归档/状态回归测试通过后提交产品复审。

**交付：** 可复现的状态/配置/刷新对照结果、最小实现、失败及回退证据、完整验收矩阵。Codex 未验证前不得宣称修复，不合并、不发布 APK。
