package com.example.wuocfloat

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Các thao tác dùng chung giữa cửa sổ soạn và danh sách ghi chú. */
fun Activity.copyNote(text: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(getString(R.string.notes), text))
    Toast.makeText(this, R.string.note_copied, Toast.LENGTH_SHORT).show()
}

fun Activity.shareNote(text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    startActivity(Intent.createChooser(send, null))
}

fun Activity.confirmDeleteNote(onConfirm: () -> Unit): AlertDialog = AlertDialog.Builder(this)
    .setMessage(R.string.note_delete_confirm)
    .setPositiveButton(R.string.note_delete) { _, _ -> onConfirm() }
    .setNegativeButton(android.R.string.cancel, null)
    .show()

fun formatNoteTime(time: Long): String = SimpleDateFormat("HH:mm dd/MM/yyyy", Locale.getDefault()).format(Date(time))
