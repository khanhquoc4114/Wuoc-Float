package com.example.wuocfloat

import java.io.OutputStream
import kotlin.math.max

/**
 * Ghi PDF với mỗi trang là một ảnh JPEG (RGB) giữ nguyên dữ liệu nén.
 * PdfDocument của Android lưu ảnh không nén JPEG nên file lớn hơn nhiều.
 */
class JpegPdfWriter(private val output: OutputStream) {

    private var position = 0L
    private val offsets = sortedMapOf<Int, Long>()
    private val pageIds = mutableListOf<Int>()

    init {
        write("%PDF-1.4\n")
    }

    fun addPage(jpeg: ByteArray, width: Int, height: Int) {
        val pageId = 3 + pageIds.size * 3
        val contentId = pageId + 1
        val imageId = pageId + 2
        pageIds += pageId

        // Cạnh dài bằng cạnh dài khổ A4
        val pageWidth = A4_LONG_EDGE * width / max(width, height)
        val pageHeight = A4_LONG_EDGE * height / max(width, height)
        val content = "q $pageWidth 0 0 $pageHeight 0 0 cm /Im0 Do Q"

        writeObject(pageId) {
            write(
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $pageWidth $pageHeight] " +
                    "/Resources << /XObject << /Im0 $imageId 0 R >> >> /Contents $contentId 0 R >>"
            )
        }
        writeObject(contentId) {
            write("<< /Length ${content.length} >>\nstream\n$content\nendstream")
        }
        writeObject(imageId) {
            write(
                "<< /Type /XObject /Subtype /Image /Width $width /Height $height " +
                    "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpeg.size} >>\nstream\n"
            )
            write(jpeg)
            write("\nendstream")
        }
    }

    /** Ghi phần cuối file. Không đóng [output]. */
    fun finish() {
        writeObject(1) { write("<< /Type /Catalog /Pages 2 0 R >>") }
        writeObject(2) {
            write("<< /Type /Pages /Count ${pageIds.size} /Kids [${pageIds.joinToString(" ") { "$it 0 R" }}] >>")
        }
        val xref = position
        write("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
        offsets.values.forEach { write(it.toString().padStart(10, '0') + " 00000 n \n") }
        write("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        output.flush()
    }

    private fun writeObject(id: Int, body: () -> Unit) {
        offsets[id] = position
        write("$id 0 obj\n")
        body()
        write("\nendobj\n")
    }

    private fun write(text: String) = write(text.toByteArray(Charsets.US_ASCII))

    private fun write(bytes: ByteArray) {
        output.write(bytes)
        position += bytes.size
    }

    private companion object {
        const val A4_LONG_EDGE = 842
    }
}
