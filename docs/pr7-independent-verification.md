# 独立复核｜PR #7 双盲结论验证与全部 PR 审核记录

- 日期：2027-01-01。审核者：ZCode（GLM）独立复审，与此前两位 GPT-6.2 Astra 无共享分析过程；本文为只读审核产物，只新增文档与附录测试源码，不修改生产代码、其他 PR 分支或发布物。
- 审核输入：
  - #6 固定提交 `b7b558b13c3932a01a412ebe279375256036c430`（联合候选）
  - 本分支头 `b1fd41bbb1f21971a444c43c26aac9cf7fa69b1e`（#7 双盲工单）
  - 基线 #2 `03cfd551de148087a24efb89e02026ba598ff939`；#3 `86b943a9a9b7f348774db6f942c49829cd7569f4`；main `c2c0ea575fde63c8252b776e02f08e49194ceaf8`
- 方法：逐行审读 #1–#7 全部 diff（约 9,600 行）；在 `b7b558b` 的独立 worktree 上以 JDK 17 运行 `./gradlew :app:testDebugUnitTest`，并新增 5 项只读复现测试验证 #7 的结论（附录 A/B）。

## 一、R1–R4 独立验证（全部成立）

| 项 | 结论 | 独立证据 |
|---|---|---|
| R1 | 成立（P1） | `install()` 中 `store.save(published)` 位于 `root.replaceVerified(...)` 返回之后（ThemeBackupManager.kt L231–L251 @b7b558b）。发布成功后、持久化前进程死亡 → 记录缺 `pendingIdentity` → `owns()` 拒绝 → 恢复、重应用、rebase 全部受阻（rebase 另被 `recoveryNotice()` 的 transactionId 分支阻止）。同意 #7 修复方向：两阶段发布，暂存 inode 先行落盘；不退回 hash-only。 |
| R2 | 成立（P1），已可执行复现 | 受支持桌面（`iconMode()==STOCK`）+ 活动覆盖已被主题商店移除 + 无 transactionId 的 ACTIVE 会话：`restore()` 在 `current = observed ?: error("无法核实当前主题…")` 处失败；`rebaseToCurrentTheme()` 被 `stockModeChange == null` 检查阻止；`ownershipState()` 判 ExternalChanged。三条路径同时关闭，唯一出路是清除应用数据（同时丢失备份）。见附录 A `activeSessionDeadlocksAfterThemeStoreDefaultRestore`。 |
| R3 | 成立（P1），已可执行复现，根因已定位 | `install()` 发布前失败分支执行 `store.save(session)`，保存的是未回填 `installedIdentity` 的原始 legacy 会话；`FileThemeSessionStore.save()` 无条件写 `schema=1`，而 `legacy` 是派生字段（schema==null）→ 首次失败后 legacy 证据被静默清除，`owns()` 永久失配。修复方向同意 #7：失败分支改存 pending（含 identity），或迁移过程保留 legacy 判定且可回退。见附录 A `legacySessionBecomesUnownableAfterPrePublishFailure`。 |
| R4 | 成立（P2） | `owns()` 的 legacy fallback 以 SHA + 全元数据一致认领归档（ThemeBackupManager.kt L113–L134 @b7b558b），并进入普通/后台 install 路径而非仅主动恢复。同字节、同元数据、不同 inode 的外部文件可能被替换或 unlink。 |

## 二、实证记录

- 环境：macOS arm64（darwin 27.2.0）、JDK Temurin 17.0.21.1、SDK platform 35 / build-tools 34.0.0、独立 worktree @ `b7b558b`（主工作树未动；`local.properties` 为 git-ignored 本地文件）。
- 命令：`./gradlew :app:testDebugUnitTest`
- 结果：BUILD SUCCESSFUL；**284 项测试，失败/错误/跳过均为 0**。其中 279 项为项目既有测试（与 #6 描述声称一致，本次独立证实），另 5 项为复核新增的复现测试（附录），全部通过——即 R2、R3 与第三节 P2 发现均按预测复现。

## 三、本次全量审核的新发现

| 优先级 | 位置 | 发现 |
|---|---|---|
| P2 | #2 `IconPackProvider` 的 `catalogArray()` / `saveCatalog()` / `delete()`（03cfd551，#6 继承） | 目录 JSON 损坏时 `catalogLoaded` 永久为 false，`saveCatalog`/`delete` 的 `check(catalogLoaded)` 拒绝一切写路径；而设置页提示"请重新导入对应 APK"无法自愈，唯一出路是清除应用数据（丢失全部图标包、映射与目录）。已可执行复现（附录 B）。建议提供显式"重置损坏目录"逃生门并同步 UI 文案。 |
| P3 | #2 `IconConverterViewModel.deleteIconPack()` | 无异常捕获，`check` 抛出会崩；触发前提是目录在加载后损坏，概率低。 |
| P3 | #3 `IconMode.parse()`（86b943a；#6 同） | `run()` 以 `redirectErrorStream` 合并 stderr，`settings get` 输出带一行噪音即落入 `OTHER`，状态接管静默失效。fail-safe 方向正确；建议 `tail -1` 或显式剥离噪音，并对 `OTHER` 出现频率留诊断。 |
| P3 | #5 `HyperIconTheme.kt`（cb93c751） | 默认苹果深色主题 primary 由 `0x0A84FF` 改为 `0x82B7FF`，PR 描述未提及；属可见的默认外观变化（对比度更好），建议补充到描述。 |
| 记录 | #2 / #3 PR 描述 | 均声称"仅需求文档，不含生产代码"，与后续 commit 不符；Draft 下可接受，解除 Draft 前需更新描述。 |
| 记录 | #6 集成方式 | `86b943a` 不是 `b7b558b` 的 git 祖先：#6 将 #3 压缩为单 commit 叠加在 #2 上（内容完整带入，两 head 仅差 16 文件）。**#3 与 #6 只能合并其一**，另一个应关闭或改基，避免重复添加 IconMode.kt 等文件的冲突。 |

## 四、其余 PR 摘要

- **#1（已合并 v1.0.1 基线）**：CI 工作流为最小权限（`contents: read`、`persist-credentials: false`），签名密钥仅走环境变量；#1–#7 全部 diff 无硬编码密钥；自审文档（docs/pr-1-review.md、docs/audit.md）完整。无新发现。
- **#4**：纯工单文档（+104/-0），上游引用边界严谨（明确 HyperOS 3 已验证 ≠ HyperOS 4）。无问题。
- **#5**：纯 UI、无系统写入；持久化与"界面/桌面设置隔离"有测试。低风险。

## 五、审核边界

- 本文与附录测试基于静态审读 + JVM 单元测试；不构成 K90 真机动态验收，真机矩阵仍按 [pr6-blind-review-recovery-gates.md](pr6-blind-review-recovery-gates.md) 的验收要求执行。
- 全部 7 个 PR 的 CI 均绿但此前无任何评审记录；本文为该仓库第一份第三方独立复审记录。
- 复核在独立 worktree 完成，主工作树未改动；附录测试未提交到 #6 或 main，由 Codex 在修复 #6 时转正为验收用例。

## 附录 A｜复现测试源码（`app/src/test/java/com/wikiglobal/iconconverter/hyperos/ReviewReproTest.kt`）

```kotlin
package com.wikiglobal.iconconverter.hyperos

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Reviewer reproduction tests for the R2/R3 defects documented in docs/pr6-blind-review-recovery-gates.md,
 * executed against the unmodified PR #6 head. Read-only with respect to production code: this file only
 * demonstrates the reported failure conditions on a fake executor, so it is safe to keep or delete.
 */
class ReviewReproTest {
    @get:Rule val folder = TemporaryFolder()

    private val launcher = "RELEASE-8.01.02.9259-261013-11161138-R"
    private val installedSha = "b".repeat(64)
    private val identity = "254:7"
    private val backup by lazy { File(folder.root, "backup").apply { writeText("original-icons") } }
    private val originalSha by lazy { HyperOs3ThemePatcher.sha256(backup) }
    private var mode = IconMode.CUSTOM

    private fun metadata(sha: String, id: String?) =
        ThemeFileMetadata(sha, backup.length(), 6101, 6101, "644", "u:object_r:theme_data_file:s0", id)

    /** Byte-for-byte the record format PR #3 wrote: plain key=value, no checksum, no schema marker. */
    private fun legacyRecord() = """
        stockModeChange=ACTIVE
        originallyAbsent=true
        backup=${backup.absolutePath}
        sha=$originalSha
        size=${backup.length()}
        uid=6101
        gid=6101
        mode=644
        context=u:object_r:theme_data_file:s0
        installed=$installedSha
        palette=
        hyperOsVersion=OS4.0
        launcherVersion=$launcher
    """.trimIndent() + "\n"

    private val ownedRoot = object : ThemeRootExecutor {
        override fun isRootAvailable() = true
        override fun inspect(path: String) = metadata(installedSha, identity)
        override fun copySystemFileTo(source: String, destination: File) = error("unexpected copy")
        override fun atomicInstall(localArchive: File, target: String, original: ThemeFileMetadata) = error("unexpected install")
        override fun refreshIconCache() = error("unexpected refresh")
        override fun restartLauncher() = error("unexpected restart")
        override fun overlayAbsent() = false
        override fun iconMode() = mode
        override fun changeVerifiedMode(custom: Boolean, expected: ThemeFileMetadata): Boolean {
            assertEquals(installedSha, expected.sha256)
            mode = if (custom) IconMode.CUSTOM else IconMode.STOCK
            return true
        }
        override fun removeVerified(expected: ThemeFileMetadata): Boolean {
            assertEquals(identity, expected.identity)
            return true
        }
    }

    /** R3 before-state: a legacy PR #3 record can still be restored through the legacy fallback. */
    @Test fun legacyRestoreWorksBeforeTheFailedPublish() {
        val file = File(folder.root, "session")
        file.writeText(legacyRecord())
        val store = FileThemeSessionStore(file)
        assertTrue(requireNotNull(store.load()).legacy)
        ThemeBackupManager(folder.root, ownedRoot, store).restore().getOrThrow()
        assertFalse(file.exists())
    }

    /** R3: the pre-publish failure branch re-saves the loaded session; saving silently upgrades it to schema=1 without identity. */
    @Test fun legacySessionBecomesUnownableAfterPrePublishFailure() {
        val file = File(folder.root, "session")
        file.writeText(legacyRecord())
        val store = FileThemeSessionStore(file)
        val session = requireNotNull(store.load())
        assertTrue(session.legacy)
        // Exactly the sequence ThemeBackupManager.install() runs when replaceVerified fails before publishing.
        store.save(session.copy(pendingSha = installedSha, installedIdentity = identity, transactionId = "txn"))
        store.save(session)
        val after = requireNotNull(store.load())
        assertFalse("ownership evidence must survive a failed migration", after.legacy)
        assertEquals(null, after.installedIdentity)
        assertEquals(StockModeChange.ACTIVE, after.stockModeChange)
        val manager = ThemeBackupManager(folder.root, ownedRoot, store)
        assertTrue(manager.restore().isFailure)
        assertTrue(manager.rebaseToCurrentTheme("OS4.0", launcher).isFailure)
        assertTrue(manager.ownershipState() is ThemeOwnershipState.ExternalChanged)
    }

    /** R2: a supported launcher whose default was restored from the theme store locks the ACTIVE session out of every path. */
    @Test fun activeSessionDeadlocksAfterThemeStoreDefaultRestore() {
        val file = File(folder.root, "session")
        val store = FileThemeSessionStore(file)
        store.save(ThemeSession(
            backup, metadata(originalSha, null),
            lastInstalledSha256 = installedSha,
            installedIdentity = identity,
            originallyAbsent = true,
            hyperOsVersion = "OS4.0",
            launcherVersion = launcher,
            stockModeChange = StockModeChange.ACTIVE
        ))
        // The theme store removed the overlay and reset is_default_icon to 0; the launcher version is still supported.
        mode = IconMode.STOCK
        val emptyRoot = object : ThemeRootExecutor {
            override fun isRootAvailable() = true
            override fun inspect(path: String): ThemeFileMetadata? = null
            override fun copySystemFileTo(source: String, destination: File) = error("unexpected copy")
            override fun atomicInstall(localArchive: File, target: String, original: ThemeFileMetadata) = error("unexpected install")
            override fun refreshIconCache() = error("unexpected refresh")
            override fun restartLauncher() = error("unexpected restart")
            override fun overlayAbsent() = true
            override fun iconMode() = mode
        }
        val manager = ThemeBackupManager(folder.root, emptyRoot, store)
        assertTrue(manager.restore().isFailure)
        assertTrue(manager.rebaseToCurrentTheme("OS4.0", launcher).isFailure)
        assertTrue(manager.ownershipState() is ThemeOwnershipState.ExternalChanged)
    }
}
```

## 附录 B｜复现测试源码（`app/src/test/java/com/wikiglobal/iconconverter/iconpack/CorruptCatalogReproTest.kt`）

```kotlin
package com.wikiglobal.iconconverter.iconpack

import android.content.Context
import android.net.Uri
import com.wikiglobal.iconconverter.model.IconEffects
import com.wikiglobal.iconconverter.model.IconEntry
import com.wikiglobal.iconconverter.model.IconPack
import java.io.File
import java.io.FileInputStream
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.Shadows

/**
 * Reviewer reproduction for a PR #2 finding, executed against the unmodified PR #6 head (which carries
 * the same IconPackProvider): once the catalog JSON is corrupt, every write path — including the
 * re-import the UI advises — is permanently rejected, and only clearing app data recovers.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CorruptCatalogReproTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before fun cleanCatalog() {
        context.getSharedPreferences("icon-pack-catalog", 0).edit().clear().commit()
    }

    private fun pack(id: String) = IconPack(id, id, emptyList(), emptyList(), IconEffects(), { null },
        entries = listOf(IconEntry(id, "sample", 1)))

    @Test fun corruptCatalogIsDiagnosedButDeleteIsRejectedForever() {
        context.getSharedPreferences("icon-pack-catalog", 0).edit().putString("packs", "{not json").commit()
        val provider = IconPackProvider(context) { _ -> error("a corrupt catalog must not parse any APK") }
        assertTrue(provider.loadPersisted().isEmpty())
        assertTrue(provider.issues.single().contains("索引损坏"))
        assertThrows(IllegalStateException::class.java) { provider.delete("any") }
    }

    @Test fun reimportFailsWithTheSameCorruptionDespiteTheUiAdvice() {
        context.getSharedPreferences("icon-pack-catalog", 0).edit().putString("packs", "{not json").commit()
        val source = File(context.cacheDir, "pack.apk").apply { writeText("apk-bytes") }
        val uri = Uri.parse("file://" + source.absolutePath)
        Shadows.shadowOf(context.contentResolver).registerInputStream(uri, FileInputStream(source))
        val provider = IconPackProvider(context) { _ -> pack("X") }
        provider.loadPersisted()
        assertThrows(IllegalStateException::class.java) { provider.import(uri) }
        assertTrue(provider.issues.single().contains("索引损坏"))
    }
}
```
