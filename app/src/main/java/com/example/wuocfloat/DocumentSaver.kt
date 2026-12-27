package com.example.wuocfloat

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Lưu tài liệu đã quét vào bộ nhớ chung của máy. Gọi từ luồng nền. */
class DocumentSaver(private val context: Context) {

    /** Lưu vào Download/WuocFloat. */
    fun savePdf(write: (OutputStream) -> Unit): Uri =
        save("${newBaseName()}.pdf", MIME_PDF, Environment.DIRECTORY_DOWNLOADS, write)

    /** Lưu mỗi trang thành một ảnh trong Pictures/WuocFloat. */
    fun saveImages(count: Int, write: (index: Int, OutputStream) -> Unit): List<Uri> {
        val baseName = newBaseName()
        val saved = mutableListOf<Uri>()
        try {
            repeat(count) { index ->
                saved += save("${baseName}_${index + 1}.jpg", MIME_JPEG, Environment.DIRECTORY_PICTURES) {
                    write(index, it)
                }
            }
        } catch (e: Exception) {
            // Không để lại bộ ảnh thiếu trang
            saved.forEach { context.contentResolver.delete(it, null, null) }
            throw e
        }
        return saved
    }

    private fun save(
        fileName: String,
        mimeType: String,
        directory: String,
        write: (OutputStream) -> Unit
    ): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
        }

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, "$directory/$FOLDER")
            values.put(MediaStore.MediaColumns.IS_PENDING, 1)
            if (mimeType == MIME_PDF) MediaStore.Downloads.EXTERNAL_CONTENT_URI
            else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        } else {
            // Android 9: phải tự chỉ định đường dẫn, cần quyền WRITE_EXTERNAL_STORAGE
            @Suppress("DEPRECATION")
            val folder = File(Environment.getExternalStoragePublicDirectory(directory), FOLDER)
            if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Cannot create $folder")
            @Suppress("DEPRECATION")
            values.put(MediaStore.MediaColumns.DATA, File(folder, fileName).path)
            if (mimeType == MIME_PDF) MediaStore.Files.getContentUri("external")
            else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val target = resolver.insert(collection, values) ?: throw IOException("Cannot create $fileName")
        try {
            val output = resolver.openOutputStream(target) ?: throw IOException("Cannot write $target")
            output.buffered().use(write)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(target, done, null, null)
            }
        } catch (e: Exception) {
            resolver.delete(target, null, null)
            throw e
        }
        return target
    }

    private fun newBaseName() =
        "Scan_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    companion object {
        const val MIME_PDF = "application/pdf"
        const val MIME_JPEG = "image/jpeg"
        private const val FOLDER = "WuocFloat"
    }
}
