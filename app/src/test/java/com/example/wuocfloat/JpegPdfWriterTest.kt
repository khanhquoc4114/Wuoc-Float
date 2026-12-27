package com.example.wuocfloat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class JpegPdfWriterTest {
    @Test
    fun writesPagesWithValidOffsets() {
        val output = ByteArrayOutputStream()
        JpegPdfWriter(output).apply {
            addPage(ByteArray(500) { it.toByte() }, 200, 300)
            addPage(ByteArray(700) { it.toByte() }, 300, 200)
            finish()
        }
        val text = output.toString("ISO-8859-1")
        assertTrue(text.contains("/Count 2 /Kids [3 0 R 6 0 R]"))
        val xref = text.substringAfterLast("startxref\n").substringBefore("\n").toInt()
        assertTrue(text.startsWith("xref\n0 9\n", xref))
        val entries = text.substring(xref).lines().drop(3).take(8)
        entries.forEachIndexed { i, line ->
            assertTrue(text.startsWith("${i + 1} 0 obj\n", line.substring(0, 10).toInt()))
        }
        assertEquals(8, entries.size)
    }
}
