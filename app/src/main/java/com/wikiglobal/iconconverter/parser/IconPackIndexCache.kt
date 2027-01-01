package com.wikiglobal.iconconverter.parser

import com.wikiglobal.iconconverter.model.IconEntry
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/**
 * Content-addressed index cache for icon packs. Entries are only reused when they are structurally
 * valid and the stored checksum, APK hash and package name all match the request.
 */
internal object IconPackIndexCache {
    private const val VERSION = 1
    private const val MAX_ENTRIES = 200_000

    fun validEntries(entries: List<IconEntry>, packageName: String): Boolean {
        if (packageName.isBlank() || entries.isEmpty() || entries.size > MAX_ENTRIES) return false
        val names = HashSet<String>(entries.size * 2)
        val ids = HashSet<Int>(entries.size * 2)
        for (entry in entries) {
            if (entry.iconPackId != packageName) return false
            if (entry.resourceName.isBlank()) return false
            if (entry.resourceIdentifier == 0) return false
            if (entry.resourceType != "drawable" && entry.resourceType != "mipmap") return false
            if (!names.add(entry.resourceType + ":" + entry.resourceName)) return false
            if (!ids.add(entry.resourceIdentifier)) return false
        }
        return true
    }

    fun entriesArray(entries: List<IconEntry>): JSONArray = JSONArray(entries.map { entry ->
        JSONObject().apply {
            put("iconPackId", entry.iconPackId)
            put("resourceName", entry.resourceName)
            put("resourceIdentifier", entry.resourceIdentifier)
            put("resourceType", entry.resourceType)
            put("mappedPackageNames", JSONArray(entry.mappedPackageNames.sorted()))
            put("searchableKeywords", JSONArray(entry.searchableKeywords.sorted()))
        }
    })

    /** Content checksum of the canonical entries array; also stored with the main catalog records. */
    fun entriesChecksum(entries: List<IconEntry>): String = sha256Hex(entriesArray(entries).toString().toByteArray())

    fun encode(apkSha256: String, packageName: String, entries: List<IconEntry>): String {
        val array = entriesArray(entries)
        return JSONObject().apply {
            put("version", VERSION)
            put("apkSha256", apkSha256)
            put("packageName", packageName)
            put("entriesSha256", sha256Hex(array.toString().toByteArray()))
            put("entries", array)
        }.toString()
    }

    fun decode(raw: String, apkSha256: String, packageName: String): List<IconEntry>? = runCatching {
        val root = JSONObject(raw)
        if (root.getInt("version") != VERSION) return null
        if (root.getString("apkSha256") != apkSha256) return null
        if (root.getString("packageName") != packageName) return null
        val array = root.getJSONArray("entries")
        if (sha256Hex(array.toString().toByteArray()) != root.getString("entriesSha256")) return null
        val entries = (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            IconEntry(
                iconPackId = item.getString("iconPackId"),
                resourceName = item.getString("resourceName"),
                resourceIdentifier = item.getInt("resourceIdentifier"),
                resourceType = item.getString("resourceType"),
                mappedPackageNames = item.getJSONArray("mappedPackageNames").toStringSet(),
                searchableKeywords = item.getJSONArray("searchableKeywords").toStringSet()
            )
        }
        entries.takeIf { validEntries(it, packageName) }
    }.getOrNull()

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun JSONArray.toStringSet(): Set<String> = (0 until length()).map { getString(it) }.toSet()
}
