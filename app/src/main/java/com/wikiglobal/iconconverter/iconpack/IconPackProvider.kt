package com.wikiglobal.iconconverter.iconpack

import android.content.Context
import android.net.Uri
import com.wikiglobal.iconconverter.model.AppIconAssignment
import com.wikiglobal.iconconverter.model.IconAssignmentType
import com.wikiglobal.iconconverter.model.IconEntry
import com.wikiglobal.iconconverter.model.IconMatch
import com.wikiglobal.iconconverter.model.IconPack
import com.wikiglobal.iconconverter.model.InstalledApp
import com.wikiglobal.iconconverter.parser.IconPackIndexCache
import com.wikiglobal.iconconverter.parser.IconPackParser
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.LinkedHashMap
import org.json.JSONArray
import org.json.JSONObject

/** Storage and resource loading boundary for icon packs. UI and matching do not know APK paths. */
class IconPackProvider(private val context: Context,
    private val parse: (File, List<IconEntry>?) -> IconPack = { file, entries -> IconPackParser(context).parseApk(file, entries) }
) {
    private val root = File(context.filesDir, "icon-packs")
    // Bumped whenever the cached entry format or its integrity fields change; older records are
    // rebuilt from the APK and rewritten instead of being trusted.
    private val CATALOG_INDEX_VERSION = 3
    private val catalog = context.getSharedPreferences("icon-pack-catalog", Context.MODE_PRIVATE)
    private val loaded = LinkedHashMap<String, IconPack>()
    private val catalogCache = LinkedHashMap<String, JSONObject>()
    private var catalogLoaded = false
    private var cachedRaw: String? = null
    private var needsRepair = false
    val catalogDamaged: Boolean get() = !catalogLoaded || needsRepair

    private val failures = linkedMapOf<String, String>()
    val issues get() = failures.map { (id, reason) -> "$id · $reason" }

    @Synchronized fun import(uri: Uri): IconPack {
        catalogArray()
        check(catalogLoaded) { "图标包索引损坏，请在设置中重建目录" }
        root.mkdirs()
        val temp = File(root, "import-${System.nanoTime()}.tmp")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(temp).use { output -> input.copyTo(output); output.fd.sync() }
            } ?: error("无法读取所选图标包")
            val parsed = parse(temp, null)
            check(parsed.entries.isNotEmpty()) { "未找到可用资源" }
            val previous = catalogArray().singleOrNull { it.optString("id") == parsed.id }
            val destination = File(root, "${safe(parsed.packageName)}-${java.util.UUID.randomUUID()}.apk")
            check(temp.renameTo(destination)) { "无法保存图标包" }
            val stable = try {
                parse(destination, null).also {
                    check(it.id == parsed.id && it.packageName == it.id && it.entries.size == parsed.entries.size)
                    saveCatalog(it, destination)
                }
            } catch (failure: Exception) {
                destination.delete()
                throw failure
            }
            loaded[stable.id] = stable
            failures.remove(stable.id)
            setActiveId(stable.id)
            if (previous != null && !removeExclusiveApk(previous, stable.id)) {
                failures[stable.id] = "无法确认旧 APK 的独占归属，已保留"
                needsRepair = true
            }
            return stable
        } finally { temp.delete() }
    }

    @Synchronized fun loadPersisted(): List<IconPack> {
        val result = mutableListOf<IconPack>()
        val packs = catalogArray()
        loaded.clear()
        failures.clear()
        val paths = packs.map { it.optString("path") }.toSet()
        needsRepair = paths.size != packs.size
        val isolated = linkedMapOf<String, String>()
        for (file in root.listFiles().orEmpty()) {
            if (!isManagedApk(file) || file.absolutePath in paths) continue
            val pack = try { parse(file, null) } catch (_: Exception) { null }
            when {
                pack == null || pack.id.isBlank() || pack.id != pack.packageName || pack.entries.isEmpty() ||
                    pack.entries.any { it.iconPackId != pack.id || it.resourceName.isBlank() } ->
                    isolated[file.name] = "已隔离，无法校验 APK，原文件已保留"
                pack.id in catalogCache -> isolated[file.name] = "已隔离同包名副本，原文件已保留"
                else -> needsRepair = true
            }
        }
        if (!catalogLoaded) failures["图标包目录"] = "索引损坏"
        for (item in packs) {
            val id = item.optString("id")
            try {
                val file = File(item.getString("path"))
                if (!file.isFile) {
                    failures[id] = "文件缺失"
                    continue
                }
                val signature = item.optString("signature")
                val fileSignature = sha256(file)
                val cachedEntries = runCatching {
                    if (signature.isBlank() || item.optInt("indexVersion") != CATALOG_INDEX_VERSION) null
                    else {
                        val array = item.getJSONArray("entries")
                        val entries = readEntries(array, id)
                        val intact = item.optInt("entryCount") == entries.size &&
                            item.optString("entriesSha256") == IconPackIndexCache.entriesChecksum(entries) &&
                            IconPackIndexCache.validEntries(entries, id)
                        entries.takeIf { intact }
                    }
                }.getOrNull()
                // Reuse validated catalog entries only for the exact APK bytes they were built from;
                // otherwise rebuild the index from the APK.
                val trustedEntries = cachedEntries?.takeIf { fileSignature == signature && item.optString("packageName", id) == id }
                val parsed = parse(file, trustedEntries)
                if (parsed.id != id || parsed.entries.isEmpty()) {
                    failures[id] = "包名不匹配或格式不支持"
                    continue
                }
                val conflict = (signature.isNotBlank() && fileSignature != signature) ||
                    item.optString("packageName", id) != parsed.packageName
                if (conflict) failures[id] = "目录与本地 APK 不一致，已保留原记录"
                val cached = trustedEntries
                if (!needsRepair && !conflict && cached == null) runCatching { saveCatalog(parsed, file) }.onFailure { failures[id] = "索引更新失败，当前使用 APK 解析结果" }
                loaded[id] = parsed
                result += parsed
            } catch (failure: Exception) {
                failures[id] = "读取失败（${failure.javaClass.simpleName}）"
            }
        }
        if (failures.isNotEmpty() && root.listFiles()?.any(::isManagedApk) == true) needsRepair = true
        failures.putAll(isolated)
        return result
    }

    fun loadedPacks(): List<IconPack> = loaded.values.toList()
    fun activeId(): String? = catalog.all["activeId"] as? String
    fun setActiveId(id: String) { if (loaded.containsKey(id) || catalogArray().any { it.optString("id") == id }) catalog.edit().putString("activeId", id).apply() }

    @Synchronized fun delete(id: String) {
        check(!needsRepair) { "目录异常，已停止删除。请先重建目录" }
        loadPersisted()
        check(!catalogDamaged && failures[id] == null) { "目录异常，已停止删除。请先重建目录" }
        val records = catalogCache.values.toList()
        val record = records.singleOrNull { it.optString("id") == id } ?: error("图标包不存在")
        val previous = File(record.getString("path"))
        check(isManagedApk(previous) && sha256(previous) == record.optString("signature")) {
            "图标包文件已变化，已停止删除"
        }
        publish(records - record, cachedRaw, clearActive = activeId() == id)
        loaded.remove(id)
        failures.remove(id)
        if (!removeExclusiveApk(record, id)) {
            failures[id] = "已从目录移除，无法确认独占归属，已保留 APK"
            needsRepair = true
        }
    }

    // Only reclaim an old file after the replacement catalog has been committed.
    // Missing records, unreadable paths and aliases all fail closed.
    private fun removeExclusiveApk(record: JSONObject, id: String): Boolean = try {
        val file = File(record.getString("path"))
        check(record.getString("id") == id && record.getString("packageName") == id)
        check(isManagedApk(file))
        val digest = record.getString("signature")
        check(sha256(file) == digest)
        val pack = parse(file, null)
        check(pack.id == id && pack.packageName == id && pack.entries.isNotEmpty())
        synchronized(catalog) {
            check(catalogLoaded && catalog.getString("packs", null) == cachedRaw)
            for (other in catalogCache.values) {
                val path = File(other.getString("path"))
                check(!java.nio.file.Files.isSameFile(file.toPath(), path.toPath()))
            }
            isManagedApk(file) && sha256(file) == digest && file.delete()
        }
    } catch (_: Exception) {
        false
    }

    private fun isManagedApk(file: File): Boolean =
        file.parentFile == root && file.extension.equals("apk", true) &&
            java.nio.file.Files.isRegularFile(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
            !java.nio.file.Files.isSymbolicLink(root.toPath())

    /** Explicit recovery only. Never erase APKs, assignments or the user's selected pack. */
    @Synchronized fun rebuildCatalog(): List<IconPack> {
        val previous = catalogArray()
        val damaged = catalog.all["packs"]
        check(!catalogLoaded || damaged == cachedRaw) { "目录已变化，请重试" }
        val files = if (java.nio.file.Files.notExists(root.toPath())) emptyList() else
            checkNotNull(root.listFiles()) { "图标包目录不可读" }.filter(::isManagedApk)
                .sortedWith(compareByDescending<File> { it.lastModified() }.thenBy { it.name })
        val restored = linkedMapOf<String, IconPack>()
        val records = mutableListOf<JSONObject>()
        val skipped = linkedMapOf<String, String>()
        for (file in files) {
            try {
                val digest = sha256(file)
                val pack = parse(file, null)
                check(pack.id.isNotBlank() && pack.id == pack.packageName && pack.entries.isNotEmpty())
                check(pack.entries.all { it.iconPackId == pack.id && it.resourceName.isNotBlank() })
                val record = recordFor(pack, file)
                check(isManagedApk(file) && digest == record.getString("signature"))
                if (pack.id in restored) {
                    skipped[file.name] = "已隔离同包名副本，原文件已保留"
                    continue
                }
                restored[pack.id] = pack
                records += record
            } catch (failure: Exception) {
                skipped[file.name] = "已隔离，无法校验 APK，原文件已保留"
            }
        }
        check(!catalogLoaded || previous.associate { it.getString("id") to it.toString() } !=
            records.associate { it.getString("id") to it.toString() }) { "目录已是最新，无需重建" }
        if (damaged != null) {
            val dir = File(context.filesDir, "catalog-backups")
            check(dir.isDirectory || dir.mkdirs()) { "无法建立目录备份，未做更改" }
            val backup = File.createTempFile("catalog-", ".bak", dir)
            val bytes = damaged.toString().toByteArray()
            backup.outputStream().use { it.write(bytes); it.fd.sync() }
            check(backup.readBytes().contentEquals(bytes)) { "目录备份校验失败" }
        }

        publish(records, damaged)
        needsRepair = false
        loaded.clear()
        loaded.putAll(restored)
        failures.clear()
        failures.putAll(skipped)
        return loadedPacks()
    }

    internal fun catalogSignature(id: String): String? =
        catalogArray().firstOrNull { it.optString("id") == id }?.optString("signature")

    fun sourceFile(id: String): File? = catalogArray().firstOrNull { it.optString("id") == id }?.optString("path")?.let(::File)

    private fun saveCatalog(pack: IconPack, file: File) {
        val next = catalogArray().filterNot { it.optString("id") == pack.id }.toMutableList()
        check(catalogLoaded) { "目录损坏，已停止写入" }
        next += recordFor(pack, file)
        publish(next, cachedRaw)
    }

    private fun recordFor(pack: IconPack, file: File): JSONObject =
        JSONObject().apply {
            put("id", pack.id); put("packageName", pack.packageName); put("displayName", pack.displayName)
            put("versionName", pack.versionName); put("versionCode", pack.versionCode ?: JSONObject.NULL)
            put("path", file.absolutePath); put("signature", sha256(file))
            put("indexVersion", CATALOG_INDEX_VERSION)
            put("entryCount", pack.entries.size)
            put("entriesSha256", IconPackIndexCache.entriesChecksum(pack.entries))
            put("entries", IconPackIndexCache.entriesArray(pack.entries))
        }

    private fun publish(next: List<JSONObject>, expected: Any?, clearActive: Boolean = false) {
        val encoded = JSONArray(next).toString()
        synchronized(catalog) {
            check(catalog.all["packs"] == expected) { "目录已变化，请重试" }
            val active = activeId()
            val edit = catalog.edit().putString("packs", encoded)
            if (clearActive) edit.remove("activeId")
            if (!edit.commit()) {
                // A failed SharedPreferences commit may still update the in-memory map.
                val rollback = catalog.edit()
                when (expected) {
                    null -> rollback.remove("packs")
                    is String -> rollback.putString("packs", expected)
                    is Int -> rollback.putInt("packs", expected)
                    is Boolean -> rollback.putBoolean("packs", expected)
                    is Long -> rollback.putLong("packs", expected)
                    is Float -> rollback.putFloat("packs", expected)
                    is Set<*> -> rollback.putStringSet("packs", expected.filterIsInstance<String>().toSet())
                }
                if (clearActive) rollback.putString("activeId", active)
                rollback.commit()
                error("目录写入失败，保留原文件")
            }
            catalogCache.clear()
            next.forEach { catalogCache[it.getString("id")] = it }
            cachedRaw = encoded
            catalogLoaded = true
        }
    }

    private fun readEntries(array: JSONArray, fallbackPackId: String): List<IconEntry> = (0 until array.length()).mapNotNull { index ->
        runCatching {
            val item = array.getJSONObject(index)
            IconEntry(
                iconPackId = item.optString("iconPackId", fallbackPackId),
                resourceName = item.getString("resourceName"),
                resourceIdentifier = item.optInt("resourceIdentifier", 0),
                resourceType = item.optString("resourceType", "drawable"),
                mappedPackageNames = item.optJSONArray("mappedPackageNames").toStringSet(),
                searchableKeywords = item.optJSONArray("searchableKeywords").toStringSet()
            )
        }.getOrNull()
    }
    private fun JSONArray?.toStringSet(): Set<String> = if (this == null) emptySet() else (0 until length()).mapNotNull { optString(it).takeIf(String::isNotBlank) }.toSet()
    @Synchronized private fun catalogArray(): List<JSONObject> = try {
        val raw = catalog.getString("packs", null)
        if (!catalogLoaded || raw != cachedRaw) {
            catalogCache.clear()
            val array = JSONArray(raw ?: "[]")
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                val id = item.getString("id")
                check(id.isNotBlank() && id !in catalogCache)
                catalogCache[id] = item
            }
            cachedRaw = raw
            catalogLoaded = true
        }
        catalogCache.values.toList()
    } catch (failure: Exception) {
        catalogLoaded = false
        catalogCache.clear()
        emptyList()
    }
    private fun safe(value: String) = value.replace(Regex("[^A-Za-z0-9._-]"), "_")
    private fun sha256(file: File): String = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
}

class AppIconAssignmentStore(context: Context) {
    private val prefs = context.getSharedPreferences("app-icon-assignments", Context.MODE_PRIVATE)
    private val cache = LinkedHashMap<String, AppIconAssignment>()
    private var loaded = false

    fun loadAll() {
        cache.clear()
        prefs.all.keys.filter { it.startsWith("assignment:") }.mapNotNull { key -> read(key.removePrefix("assignment:")) }.forEach { cache[it.appIdentifier] = it }
        loaded = true
    }

    fun get(appIdentifier: String): AppIconAssignment? {
        if (!loaded) loadAll()
        return cache[appIdentifier]
    }

    fun all(): List<AppIconAssignment> {
        if (!loaded) loadAll()
        return cache.values.toList()
    }

    private fun read(appIdentifier: String): AppIconAssignment? = runCatching {
        val value = prefs.getString(key(appIdentifier), null) ?: return null
        val json = JSONObject(value)
        AppIconAssignment(
            appIdentifier = json.getString("appIdentifier"), iconPackId = json.getString("iconPackId"),
            resourceName = json.getString("resourceName"),
            assignmentType = IconAssignmentType.valueOf(json.getString("assignmentType")),
            sourceAvailable = json.optBoolean("sourceAvailable", true),
            resourceIdentifier = json.optInt("resourceIdentifier", 0)
        )
    }.getOrNull()
    fun save(assignment: AppIconAssignment) {
        cache[assignment.appIdentifier] = assignment
        loaded = true
        prefs.edit().putString(key(assignment.appIdentifier), JSONObject().apply {
            put("appIdentifier", assignment.appIdentifier); put("iconPackId", assignment.iconPackId)
            put("resourceName", assignment.resourceName); put("assignmentType", assignment.assignmentType.name)
            put("sourceAvailable", assignment.sourceAvailable); put("resourceIdentifier", assignment.resourceIdentifier)
        }.toString()).apply()
    }
    fun remove(appIdentifier: String) { cache.remove(appIdentifier); loaded = true; prefs.edit().remove(key(appIdentifier)).apply() }
    fun removeForPack(iconPackId: String) { all().filter { it.iconPackId == iconPackId }.forEach { remove(it.appIdentifier) } }
    private fun key(appIdentifier: String) = "assignment:$appIdentifier"
}

object IconPackIndex {
    fun enrich(pack: IconPack, apps: List<InstalledApp>): IconPack {
        val labelsByPackage = apps.groupBy { it.packageName.lowercase() }.mapValues { (_, values) -> values.map { it.label }.toSet() }
        return pack.copy(entries = pack.entries.map { entry ->
            val labels = entry.mappedPackageNames.flatMap { labelsByPackage[it.lowercase()].orEmpty() }
            entry.copy(searchableKeywords = (entry.searchableKeywords + labels).filter { it.isNotBlank() }.toSet())
        })
    }

    fun search(entries: List<IconEntry>, query: String, currentApp: InstalledApp? = null): List<IconEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return entries
        val appPackage = currentApp?.packageName?.lowercase()
        val appLabel = currentApp?.label?.lowercase()
        fun score(entry: IconEntry): Int? {
            val resource = entry.resourceName.lowercase()
            val packages = entry.mappedPackageNames.map(String::lowercase)
            val keywords = entry.searchableKeywords.map(String::lowercase)
            val rank = when {
                appPackage != null && q == appPackage && appPackage in packages -> 0
                appLabel != null && q == appLabel && keywords.any { it == q } -> 1
                packages.any { it == q } -> 2
                keywords.any { it == q } -> 3
                packages.any { it.startsWith(q) } -> 4
                keywords.any { it.startsWith(q) } -> 5
                resource.startsWith(q) -> 6
                packages.any { it.contains(q) } -> 7
                keywords.any { it.contains(q) } || resource.contains(q) -> 8
                else -> null
            }
            return rank
        }
        return entries.mapNotNull { entry -> score(entry)?.let { it to entry } }
            .sortedWith(compareBy<Pair<Int, IconEntry>> { it.first }.thenBy { it.second.resourceName })
            .map { it.second }
    }
}

object IconAssignmentResolver {
    fun resolve(app: InstalledApp, activePack: IconPack, packs: Map<String, IconPack>, assignments: Map<String, AppIconAssignment>, legacy: IconMatch): IconMatch {
        val manual = assignments[app.packageName]
        if (manual?.assignmentType == IconAssignmentType.MANUAL && manual.sourceAvailable) {
            val pack = packs[manual.iconPackId]
            val entry = pack?.entries?.firstOrNull { it.resourceName == manual.resourceName && (manual.resourceIdentifier == 0 || it.resourceIdentifier == manual.resourceIdentifier) }
            if (entry != null) return legacy.copy(
                status = com.wikiglobal.iconconverter.model.MatchStatus.PACKAGE,
                confidence = com.wikiglobal.iconconverter.model.MatchConfidence.HIGH,
                drawableName = entry.resourceName, detail = "用户手动选择", assignmentType = IconAssignmentType.MANUAL,
                sourceIconPackId = pack.id, resourceIdentifier = entry.resourceIdentifier
            )
        }
        val entry = activePack.entries.firstOrNull { it.resourceName == legacy.drawableName }
        return legacy.copy(assignmentType = IconAssignmentType.AUTOMATIC, sourceIconPackId = activePack.id, resourceIdentifier = entry?.resourceIdentifier ?: legacy.resourceIdentifier)
    }
}
