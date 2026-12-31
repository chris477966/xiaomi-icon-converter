package com.wikiglobal.iconconverter.autoadapt

import android.content.Context
import android.net.Uri
import com.wikiglobal.iconconverter.hyperos.HyperOs3ThemePatcher
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

// Compatibility only. Never use this single-pack copy as the active catalog.
data class SelectedIconPackMetadata(
    val packageName: String,
    val displayName: String,
    val sha256: String,
    val importedAt: Long,
)

sealed class SelectedIconPackValidation {
    data class Valid(val file: File, val metadata: SelectedIconPackMetadata) :
        SelectedIconPackValidation()

    data object Missing : SelectedIconPackValidation()

    data object ShaMismatch : SelectedIconPackValidation()
}

interface IconPackFileMover {
    fun move(source: File, target: File, atomic: Boolean)
}

object NioIconPackFileMover : IconPackFileMover {
    override fun move(source: File, target: File, atomic: Boolean) {
        val options =
            if (atomic) arrayOf(StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            else arrayOf(StandardCopyOption.REPLACE_EXISTING)
        Files.move(source.toPath(), target.toPath(), *options)
    }
}

class SelectedIconPackStore(
    private val context: Context,
    private val mover: IconPackFileMover = NioIconPackFileMover,
) {
    private val dir = File(context.filesDir, "icon-pack")
    private val apk
        get() = File(dir, "selected.apk")

    private val previous
        get() = File(dir, "selected.apk.prev")

    private val prefs = context.getSharedPreferences("selected-icon-pack", Context.MODE_PRIVATE)

    fun copyToTemporary(uri: Uri): File {
        dir.mkdirs()
        val temp = File(dir, "selected.apk.tmp")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(temp).use { output ->
                input.copyTo(output)
                output.fd.sync()
            }
        } ?: error("无法读取所选 APK")
        return temp
    }

    /** Never deletes the only known-good source before a same-directory replacement succeeds. */
    fun commitTemporary(temp: File, metadata: SelectedIconPackMetadata): File {
        check(temp.parentFile == dir && temp.isFile) { "临时图标包无效" }
        check(HyperOs3ThemePatcher.sha256(temp) == metadata.sha256) { "临时图标包校验失败" }
        dir.mkdirs()
        try {
            mover.move(temp, apk, true)
        } catch (_: AtomicMoveNotSupportedException) {
            replaceWithRollback(temp)
        }
        check(
            prefs
                .edit()
                .putString("package", metadata.packageName)
                .putString("label", metadata.displayName)
                .putString("sha", metadata.sha256)
                .putLong("imported", metadata.importedAt)
                .commit()
        ) {
            "图标包元数据保存失败"
        }
        return apk
    }

    private fun replaceWithRollback(temp: File) {
        if (previous.exists()) previous.delete()
        if (apk.exists()) mover.move(apk, previous, false)
        try {
            mover.move(temp, apk, false)
        } catch (error: Throwable) {
            if (previous.exists()) mover.move(previous, apk, false)
            throw error
        }
        previous.delete()
    }

    fun selectedApk(): File? = apk.takeIf { it.isFile }

    fun metadata(): SelectedIconPackMetadata? =
        if (!apk.isFile || !prefs.contains("sha")) null
        else
            SelectedIconPackMetadata(
                prefs.getString("package", "")!!,
                prefs.getString("label", "")!!,
                prefs.getString("sha", "")!!,
                prefs.getLong("imported", 0),
            )

    fun validateSelected(): SelectedIconPackValidation {
        val file = selectedApk() ?: return SelectedIconPackValidation.Missing
        val meta = metadata() ?: return SelectedIconPackValidation.Missing
        return if (HyperOs3ThemePatcher.sha256(file) == meta.sha256)
            SelectedIconPackValidation.Valid(file, meta)
        else SelectedIconPackValidation.ShaMismatch
    }
}
