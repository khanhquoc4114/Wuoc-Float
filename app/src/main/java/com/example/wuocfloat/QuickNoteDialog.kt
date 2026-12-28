package com.example.wuocfloat

import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import androidx.core.content.ContextCompat

/**
 * Ô ghi chú nhanh do service tự vẽ. Không dùng activity vì Android 11 trở xuống bắt app chạy nền
 * chờ hết 5 giây sau khi bấm Home mới được mở activity.
 */
class QuickNoteDialog(context: Context) : Dialog(context, R.style.Theme_WuocFloat_Note) {

    private val store = NoteStore.get(context)
    private var noteId = 0L
    private var savedText = ""
    private val editor by lazy { findViewById<EditText>(R.id.quickNoteText) }

    // Bấm Home, đa nhiệm hoặc tắt màn hình thì đóng lại
    private val closeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = dismiss()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.dialog_quick_note)
        val metrics = context.resources.displayMetrics
        // Theo cạnh ngắn để vẫn vừa khi xoay màn hình
        val width = minOf(metrics.widthPixels, metrics.heightPixels) * 0.94f
        window?.apply {
            setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
            setLayout(minOf(width, MAX_WIDTH_DP * metrics.density).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
            setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            )
        }
        editor.requestFocus()
        findViewById<View>(R.id.quickNoteDoneBtn).setOnClickListener { dismiss() }
        findViewById<View>(R.id.quickNoteMoreBtn).setOnClickListener {
            save()
            context.startActivity(NoteEditActivity.intent(context, noteId))
            dismiss()
        }
    }

    override fun onStart() {
        super.onStart()
        @Suppress("DEPRECATION")
        val filter = IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS).apply { addAction(Intent.ACTION_SCREEN_OFF) }
        ContextCompat.registerReceiver(context, closeReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStop() {
        context.unregisterReceiver(closeReceiver)
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) save()
    }

    override fun dismiss() {
        // Lưu trước khi đóng để danh sách ghi chú bên dưới đọc được ngay
        if (isShowing) save()
        super.dismiss()
    }

    private fun save() {
        val text = editor.text.toString()
        if (text == savedText) return
        when {
            noteId == 0L -> if (text.isNotBlank()) noteId = store.add(text)
            text.isBlank() -> {
                store.delete(noteId)
                noteId = 0
            }
            else -> store.setText(noteId, text)
        }
        savedText = text
    }

    private companion object {
        const val MAX_WIDTH_DP = 520
    }
}
