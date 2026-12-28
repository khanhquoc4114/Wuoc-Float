package com.example.wuocfloat

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import java.io.File

/** Ghi âm ra file .m4a (AAC). Mỗi lúc chỉ ghi một bản. */
class AudioRecorder(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null

    val isRecording: Boolean get() = recorder != null

    /** Bắt đầu ghi; trả về true nếu mở được micro. */
    fun start(): Boolean {
        if (isRecording) return true
        val file = RecordingStore.newFile(context)
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        return try {
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioEncodingBitRate(128_000)
            rec.setAudioSamplingRate(44_100)
            rec.setOutputFile(file.absolutePath)
            rec.prepare()
            rec.start()
            recorder = rec
            outputFile = file
            true
        } catch (e: Exception) {
            Log.e(TAG, "Không thể bắt đầu ghi âm", e)
            runCatching { rec.release() }
            file.delete()
            false
        }
    }

    /** Dừng ghi; trả về true nếu lưu được bản ghi. */
    fun stop(): Boolean {
        val rec = recorder ?: return false
        val file = outputFile
        recorder = null
        outputFile = null
        return try {
            rec.stop()
            true
        } catch (e: RuntimeException) {
            // stop() ném lỗi khi bản ghi quá ngắn, chưa có dữ liệu
            Log.e(TAG, "Bản ghi không hợp lệ", e)
            file?.delete()
            false
        } finally {
            rec.release()
        }
    }

    private companion object {
        const val TAG = "AudioRecorder"
    }
}
