package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.EpubEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EpubEngineTest {

    private fun buildZipBytes(entries: List<Pair<String, ByteArray>>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, data) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    @Test
    fun `parses namespaced single-quoted OPF with relative URL-encoded hrefs and styled spans`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val containerXml = """<?xml version="1.0"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile media-type='application/oebps-package+xml' full-path='EPUB/package/content.opf'/>
              </rootfiles>
            </container>""".toByteArray(Charsets.UTF_8)

        val opfXml = """<?xml version="1.0" encoding="utf-8"?>
            <opf:package xmlns:opf="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/">
              <opf:metadata>
                <dc:title>Starlight Archive</dc:title>
                <dc:creator>Lumina Author</dc:creator>
              </opf:metadata>
              <opf:manifest>
                <opf:item media-type='application/xhtml+xml' href='../Text/Chapter%201.xhtml#start' id='ch1'/>
              </opf:manifest>
              <opf:spine>
                <opf:itemref idref='ch1'/>
              </opf:spine>
            </opf:package>""".toByteArray(Charsets.UTF_8)

        val chapterXhtml = """<?xml version="1.0" encoding="UTF-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml">
              <head><title>Chapter 1</title></head>
              <body>
                <h1>The First Lantern</h1>
                <p>The <span style="font-size: 0.9em; opacity: 0.85;">ancient library</span> stood silent beneath twin moons.</p>
                <p><span style="display: none;">hidden watermark text</span>Dawn broke over the outer wall with a golden gleam.</p>
              </body>
            </html>""".toByteArray(Charsets.UTF_8)

        val epubBytes = buildZipBytes(
            listOf(
                "META-INF/container.xml" to containerXml,
                "EPUB/package/content.opf" to opfXml,
                "EPUB/Text/Chapter 1.xhtml" to chapterXhtml,
            )
        )

        val tempFile = File.createTempFile("test_epubs_1", ".epub", context.cacheDir)
        FileOutputStream(tempFile).use { it.write(epubBytes) }
        try {
            val res = EpubEngine.parseEpubFile(context, tempFile, "Fallback")
            assertEquals("Starlight Archive", res.book.title)
            assertEquals("Lumina Author", res.book.author)
            assertEquals(1, res.chapters.size)
            val content = res.chapters.first().content
            assertTrue("Expected prose inside 0.9em span to survive, got: $content", content.contains("ancient library"))
            assertTrue(content.contains("twin moons"))
            assertFalse("Expected display:none watermark to be stripped", content.contains("hidden watermark text"))
            assertFalse(res.chapters.first().isBroken)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun `parses UTF-16LE BOM chapters even when image budget is heavy and spine paths fail`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val brokenOpf = """<package><metadata><dc:title>UTF16 Test</dc:title></metadata>
            <manifest><item id="missing" href="does_not_exist.xhtml" media-type="application/xhtml+xml"/></manifest>
            <spine><itemref idref="missing"/></spine></package>""".toByteArray(Charsets.UTF_8)

        val htmlText = """<html><body><h1>Prologue</h1><p>This chapter is encoded in UTF-16LE with a byte order mark and lots of prose to read.</p></body></html>"""
        val bom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        val utf16Bytes = bom + htmlText.toByteArray(Charsets.UTF_16LE)
        val dummyImage = ByteArray(1024 * 1024) { 0x42 }

        val epubBytes = buildZipBytes(
            listOf(
                "./OEBPS/content.opf" to brokenOpf,
                "OEBPS/images/big_art_1.jpg" to dummyImage,
                "./OEBPS/chap_1.html" to utf16Bytes,
            )
        )

        val res = EpubEngine.parseEpubStream(context, ByteArrayInputStream(epubBytes), "Fallback")
        assertEquals("UTF16 Test", res.book.title)
        assertEquals(1, res.chapters.size)
        assertTrue(res.chapters.first().content.contains("UTF-16LE with a byte order mark"))
        assertFalse(res.chapters.first().isBroken)
    }
}
