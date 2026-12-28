package com.example.wuocfloat

import android.content.Context
import android.media.MediaMetadataRetriever
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Một bản ghi âm nằm trong thư mục riêng của app. */
data class Recording(val file: File, val createdAt: Long, val durationMs: Long) {
    val name: String get() = file.nameWithoutExtension
}

/** Quản lý các file ghi âm; dùng file trên đĩa làm nguồn, không cần cơ sở dữ liệu. */
object RecordingStore {

    private const val FOLDER = "recordings"
    private const val EXT = ".m4a"
    private val nameFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)

    private fun dir(context: Context): File =
        File(context.filesDir, FOLDER).apply { mkdirs() }

    /** File mới để ghi vào, đặt tên theo thời điểm bắt đầu. */
    fun newFile(context: Context): File =
        File(dir(context), "GhiAm_${nameFormat.format(Date())}$EXT")

    fun all(context: Context): List<Recording> =
        dir(context).listFiles { f -> f.isFile && f.name.endsWith(EXT) }
            ?.map { Recording(it, it.lastModified(), durationOf(it)) }
            ?.sortedByDescending { it.createdAt }
            ?: emptyList()

    private fun durationOf(file: File): Long = runCatching {
        // Không dùng use{}: MediaMetadataRetriever chỉ là AutoCloseable từ API 29
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L
        } finally {
            retriever.release()
        }
    }.getOrDefault(0L)
}
