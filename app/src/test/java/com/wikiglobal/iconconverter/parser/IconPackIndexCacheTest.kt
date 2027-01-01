package com.wikiglobal.iconconverter.parser

import com.wikiglobal.iconconverter.model.IconEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IconPackIndexCacheTest {
    private val pack = "example.pack"
    private fun entry(name: String, id: Int, type: String = "drawable") =
        IconEntry(pack, name, id, type, setOf("com.example.app"), setOf(name, "com.example.app"))

    private val valid = listOf(entry("camera", 100), entry("clock", 101, "mipmap"))

    @Test fun validEntriesRequiresUniqueUsableResourcesOfTheSamePack() {
        assertTrue(IconPackIndexCache.validEntries(valid, pack))
        assertFalse(IconPackIndexCache.validEntries(emptyList(), pack))
        assertFalse(IconPackIndexCache.validEntries(valid, "other.pack"))
        assertFalse(IconPackIndexCache.validEntries(valid + entry(" ", 102), pack))
        assertFalse(IconPackIndexCache.validEntries(valid + entry("notes", 0), pack))
        assertFalse(IconPackIndexCache.validEntries(valid + entry("camera", 102), pack))
        assertFalse(IconPackIndexCache.validEntries(valid + entry("notes", 100, "mipmap"), pack))
        assertFalse(IconPackIndexCache.validEntries(valid + entry("notes", 102, "raw"), pack))
    }

    @Test fun encodedIndexOnlyDecodesForTheSameApkHashPackAndIntactEntries() {
        val raw = IconPackIndexCache.encode("abc123", pack, valid)
        assertEquals(valid, IconPackIndexCache.decode(raw, "abc123", pack))
        assertNull(IconPackIndexCache.decode(raw, "other-hash", pack))
        assertNull(IconPackIndexCache.decode(raw, "abc123", "other.pack"))
        assertNull(IconPackIndexCache.decode("{broken", "abc123", pack))
        val tampered = raw.replace("\"camera\"", "\"gallery\"")
        assertNull(IconPackIndexCache.decode(tampered, "abc123", pack))
        val duplicated = IconPackIndexCache.encode("abc123", pack, valid + entry("camera", 200))
        assertNull(IconPackIndexCache.decode(duplicated, "abc123", pack))
    }

    @Test fun decodedEntriesKeepMappingMetadata() {
        val decoded = IconPackIndexCache.decode(IconPackIndexCache.encode("h", pack, valid), "h", pack)
        assertNotNull(decoded)
        assertEquals(setOf("com.example.app"), decoded!!.first().mappedPackageNames)
        assertEquals(setOf("camera", "com.example.app"), decoded.first().searchableKeywords)
    }
}
