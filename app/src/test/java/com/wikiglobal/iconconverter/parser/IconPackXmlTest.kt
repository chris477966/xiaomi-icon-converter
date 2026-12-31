package com.wikiglobal.iconconverter.parser

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class IconPackXmlTest {
    private fun apk(vararg entries: Pair<String, ByteArray>) = File.createTempFile("pack", ".apk").apply {
        deleteOnExit()
        ZipOutputStream(outputStream()).use { zip ->
            entries.forEach { (name, bytes) -> zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
        }
    }

    @Test fun assetWinsEvenWhenCompiledXmlIsFirst() {
        val xml = """<resources><item component="ComponentInfo{example.app/.Main}" drawable="example"/></resources>"""
        val file = apk("res/xml/appfilter.xml" to byteArrayOf(3,0,8,0),
            "assets/appfilter.xml" to xml.toByteArray(), "appfilter.xml" to "<resources/>".toByteArray())
        val source = requireNotNull(readTextXml(file, "appfilter.xml"))
        assertEquals("assets/appfilter.xml", source.first)
        assertEquals("example", AppFilterParser.parse(source.second.inputStream()).mappings.single().drawableName)
    }

    @Test fun skipBinaryAndKeepCaseInsensitiveTextFallback() {
        val file = apk("assets/drawable.xml" to byteArrayOf(3,0,8,0),
            "res/raw/Drawable.xml" to "<resources/>".toByteArray())
        assertEquals("res/raw/Drawable.xml", readTextXml(file, "drawable.xml")?.first)
        assertNull(readTextXml(file, "appfilter.xml"))
    }
}
