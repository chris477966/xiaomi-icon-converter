# PR #6 双盲复审：恢复链路与旧会话归属

日期：2027-01-01。候选固定为 `b7b558b13c3932a01a412ebe279375256036c430`，基线为 #2 `03cfd551de148087a24efb89e02026ba598ff939`。关联 #4、#6。

## 审查结论与证据边界

两位 GPT-6.2 Astra 在无前序审查意见、互不见结论的条件下独立只读审查同一提交；产品主审随后交叉核对。两位共同确认 R1/R2（两位均评为 P1），A 独立发现 R3，B 独立发现 R4；主审也核对了 R3/R4 代码路径。四项均作为恢复链路的合并前必修门槛。这里描述的是静态分析得到的可复现条件，不是真机事故或发生率。

[CI 53101045693](https://github.com/chris477966/xiaomi-icon-converter/actions/runs/53101045693) 成功；该 CI 执行 clean test assembleDebug 及 APK/provider 校验。作者记录本地 Debug/Release 各 279 项通过，但固定提交的 K90 真实恢复矩阵尚未完成。保留 #6 的已取得成果（统一会话、归档身份检查、临时文件元数据准备、桌面升级手动恢复路径）。

## R1｜提交已经生效，事务身份尚未落盘（A+B）

证据：[ThemeBackupManager.kt#L231-L251](https://github.com/chris477966/xiaomi-icon-converter/blob/b7b558b13c3932a01a412ebe279375256036c430/app/src/main/java/com/wikiglobal/iconconverter/hyperos/ThemeBackupManager.kt#L231-L251)、[ThemeRootExecutor.kt#L201-L209](https://github.com/chris477966/xiaomi-icon-converter/blob/b7b558b13c3932a01a412ebe279375256036c430/app/src/main/java/com/wikiglobal/iconconverter/hyperos/ThemeRootExecutor.kt#L201-L209)。

复现：预先保存 pending SHA → Root 成功发布新覆盖归档 → 在把新 inode 写回应用事务记录之前进程终止、断电或持久化失败。重开后活动文件内容正确、身份非空，但 pendingIdentity 为空，恢复因不拥有活动归档而被拒绝；再应用与重新建立基底也受阻。现有 lostFinalRecord 覆盖较晚的保存失败，空 inode 的模拟器对象不能验证此窗口。

研发要求：
- 明确准备、待提交、已提交、已验收、恢复等阶段。在实际发布前，持久保存唯一事务、待提交归档可信身份、摘要、元数据、原始/上次已应用状态，并确保可读回。
- 提交前后都核对真实归档身份及当前归属；应用被杀后仍能辨别当前是原归档、本事务的归档还是外部文件，不得为提高恢复成功率退回只比 SHA。
- 不要把新 inode 的持久化依赖于 Root 命令成功返回之后。若无法确定发布结果，保留全部记录并给出可执行的安全恢复路径。
- 对默认无覆盖和第三方基底分别做故障注入：准备前、待提交身份持久化后但发布前、发布后尚未返回、返回后保存失败、恢复中断；重复启动和恢复应幂等。用真实非空且不同的模拟设备号/inode；同内容不同 inode 的外部文件为负对照，断言不删除不写入。

## R2｜同一受支持桌面手动恢复默认后仍被会话锁住（A+B）

证据：[ThemeBackupManager.kt#L320-L342](https://github.com/chris477966/xiaomi-icon-converter/blob/b7b558b13c3932a01a412ebe279375256036c430/app/src/main/java/com/wikiglobal/iconconverter/hyperos/ThemeBackupManager.kt#L320-L342)；rebase 在 L165–169，install 在 L215–220。

复现：K90 受支持 Launcher，正常应用并进入 ACTIVE → 用户通过系统主题商店恢复默认（系统覆盖已确认不存在，原系统设置回到 0）→ 回到应用点击恢复主题。现有只读对账仅适用于 UNSUPPORTED 或有 transactionId 的记录，正常 ACTIVE 遇到无活动文件直接报错；重新应用、rebase 又被旧会话阻止。

研发要求：
- 在受支持桌面也支持只读对账。只有原先为默认无覆盖、现在明确无覆盖、原系统状态确已恢复、备份完整等条件同时成立，才可以结束已恢复会话；保留原备份与必要审计，不修改系统主题。
- 原始第三方基底、有外部覆盖、无法确认缺席、系统值异常或无权读取时，拒绝销账，给出可操作指导；不要为了销账主动删除外部文件。
- 验收同一版本：默认 → 应用 → 主题商店恢复默认 → 应用内确认 → 再次应用 → 再恢复。验证无额外系统写入、无残留事务、原备份保留。与现有 Launcher 升级测试分开。

## R3｜旧会话首次重新应用失败后丢失可恢复性（A）

证据：[ThemeBackupManager.kt#L58-L67](https://github.com/chris477966/xiaomi-icon-converter/blob/b7b558b13c3932a01a412ebe279375256036c430/app/src/main/java/com/wikiglobal/iconconverter/hyperos/ThemeBackupManager.kt#L58-L67)、[L239-L244](https://github.com/chris477966/xiaomi-icon-converter/blob/b7b558b13c3932a01a412ebe279375256036c430/app/src/main/java/com/wikiglobal/iconconverter/hyperos/ThemeBackupManager.kt#L239-L244)。

复现：旧 #3 或旧 #2 会话仍有效，但无新格式 inode → 首次更新在发布前遭遇 COPY_FAIL / MV_FAIL → 保存旧 session 时统一写成 schema=1，丢失 legacy 判定且 installedIdentity 仍为空。现实设备非空 inode，原归档未改，却再也无法通过 owns/恢复。

研发要求：
- 旧版会话迁移须有明确、可回退状态，不能仅靠新 schema 号把原记录定义成已完成身份迁移。迁移中止或保存失败保留旧记录/可信状态。
- 测试两种真实 legacy 序列化格式，真实非空当前 inode；模拟首次重新应用发布前失败、同一测试重启、只读安全恢复；不能用 R4 的宽松归属推断伪造迁移成功。
- 未经确认不可删除原备份、清应用数据或重新建基线。

## R4｜未验证旧归档身份时可能认领外部同内容文件（B）

证据：[ThemeBackupManager.kt#L113-L134](https://github.com/chris477966/xiaomi-icon-converter/blob/b7b558b13c3932a01a412ebe279375256036c430/app/src/main/java/com/wikiglobal/iconconverter/hyperos/ThemeBackupManager.kt#L113-L134)、[L220-L228](https://github.com/chris477966/xiaomi-icon-converter/blob/b7b558b13c3932a01a412ebe279375256036c430/app/src/main/java/com/wikiglobal/iconconverter/hyperos/ThemeBackupManager.kt#L220-L228)。

旧会话未记录 inode 时，以 SHA、权限、SELinux 等相同来认领归档；这个回退实际上进入普通/后台 install 路径，不只主动恢复。如果第三方换成相同字节及元数据的新 inode，仍可能被替换或 unlink。

研发要求：
- 区分“旧版身份未验证”与“已确认归属”。在未验证时，不自动后台应用、不自动替换或删除当前活动归档。明确提示用户选择保留现状或经由系统主题恢复原状后核验。
- 对无法追溯旧 inode 的情况不声称已证明归属；前台明确迁移/接管也须有备份、独立验证与明确用户选择。不得重新套用 hash-only 保护。
- 测试旧会话 + 同 SHA 同元数据、不同 inode 外部归档：普通/后台应用、恢复均不得自动写入或删除。对真实可安全核验的旧会话，确认不损失原配置和备份。

## 验收、交付与分支边界

1. 四项独立提交或清晰工单对应，并覆盖正负对照。补用非空 inode 的模拟执行器测试；故障注入在测试环境完成，不在用户手机进行破坏性注入。
2. 运行 Debug/Release 单测、CI、APK/provider 校验。区分通过的单测与未实施的设备测试。
3. 同一最终候选在 K90 验证默认/第三方主题、浅深壁纸、圆/方圆形、两种导航、连续打开关闭、系统主题外部恢复、再次应用与完整恢复；记录候选 APK SHA、签名、版本、OS/Launcher、关键前后状态与证据。
4. #6 仍是 #2 后的联合候选，#5 独立 UI 不纳入本修复。正式签名与版本递增独立验收；若采用仅新安装，明确不承诺旧配置迁移，禁止未经授权卸载现有应用或清除数据。
5. 本 PR 只新增产品/研发需求，不能被视作修复通过；不修改其他 PR、设备、生产代码、发布物，不自行合并或发版。待 Codex 修复后的同一新提交，继续双盲独审再汇总。
