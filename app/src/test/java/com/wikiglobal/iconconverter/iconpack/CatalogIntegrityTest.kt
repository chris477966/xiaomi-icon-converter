package com.wikiglobal.iconconverter.iconpack

import android.content.Context
import com.wikiglobal.iconconverter.model.IconEffects
import com.wikiglobal.iconconverter.model.IconEntry
import com.wikiglobal.iconconverter.model.IconPack
import com.wikiglobal.iconconverter.parser.IconPackIndexCache
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CatalogIntegrityTest {
    private lateinit var context: Context
    private val id = "example.pack"
    private val entries = listOf(
        IconEntry(id, "camera", 100, "drawable", setOf("com.example.camera"), setOf("camera")),
        IconEntry(id, "clock", 101, "mipmap", setOf("com.example.clock"), setOf("clock")),
    )
    private val rebuilt = listOf(IconEntry(id, "rebuilt", 200))
    private val prefs get() = context.getSharedPreferences("icon-pack-catalog", Context.MODE_PRIVATE)
    private val root get() = File(context.filesDir, "icon-packs").apply { mkdirs() }
    private val calls = mutableListOf<List<IconEntry>?>()

    @Before fun setUp() {
        context = RuntimeEnvironment.getApplication()
        calls.clear()
    }

    private fun provider() = IconPackProvider(context) { file, cached ->
        calls += cached
        val resolved = cached ?: rebuilt
        IconPack(id, id, emptyList(), emptyList(), IconEffects(), { null }, entries = resolved)
    }

    private fun record(
        entriesJson: JSONArray = IconPackIndexCache.entriesArray(entries),
        checksum: String = IconPackIndexCache.entriesChecksum(entries),
        count: Int = entries.size,
        version: Int = 3,
    ): JSONObject {
        val file = File(root, "example.apk").apply { writeText("A") }
        return JSONObject().apply {
            put("id", id); put("packageName", id); put("displayName", "Example")
            put("path", file.absolutePath)
            put("signature", IconPackIndexCache.sha256Hex(file.readBytes()))
            put("indexVersion", version)
            put("entryCount", count)
            put("entriesSha256", checksum)
            put("entries", entriesJson)
        }
    }

    private fun save(record: JSONObject) {
        prefs.edit().putString("packs", JSONArray().put(record).toString()).putString("activeId", id).commit()
    }

    @Test fun intactCatalogIndexIsReusedWithoutRebuilding() {
        save(record())
        val packs = provider().loadPersisted()
        assertEquals(listOf(entries), calls)
        assertEquals(entries, packs.single().entries)
    }

    @Test fun tamperedCatalogEntriesAreRebuiltAndRewritten() {
        val tampered = IconPackIndexCache.entriesArray(entries)
        tampered.getJSONObject(0).put("resourceIdentifier", 999)
        save(record(entriesJson = tampered))
        val packs = provider().loadPersisted()
        assertEquals(listOf(null), calls)
        assertEquals(rebuilt, packs.single().entries)
        val stored = JSONArray(prefs.getString("packs", "[]")).getJSONObject(0)
        assertEquals(3, stored.getInt("indexVersion"))
        assertEquals(rebuilt.size, stored.getInt("entryCount"))
        assertEquals(IconPackIndexCache.entriesChecksum(rebuilt), stored.getString("entriesSha256"))
    }

    @Test fun entryCountMismatchIsNotTrusted() {
        save(record(count = entries.size + 1))
        provider().loadPersisted()
        assertEquals(listOf(null), calls)
    }

    @Test fun checksumMismatchIsNotTrusted() {
        save(record(checksum = "0".repeat(64)))
        provider().loadPersisted()
        assertEquals(listOf(null), calls)
    }

    @Test fun olderIndexVersionIsRebuiltAndUpgraded() {
        val file = File(root, "example.apk").apply { writeText("A") }
        val legacy = JSONObject().apply {
            put("id", id); put("packageName", id); put("displayName", "Example")
            put("path", file.absolutePath)
            put("signature", IconPackIndexCache.sha256Hex(file.readBytes()))
            put("indexVersion", 2)
            put("entryCount", entries.size)
            put("entries", IconPackIndexCache.entriesArray(entries))
        }
        save(legacy)
        provider().loadPersisted()
        assertEquals(listOf(null), calls)
        val stored = JSONArray(prefs.getString("packs", "[]")).getJSONObject(0)
        assertEquals(3, stored.getInt("indexVersion"))
        assertEquals(IconPackIndexCache.entriesChecksum(rebuilt), stored.getString("entriesSha256"))
    }
}
