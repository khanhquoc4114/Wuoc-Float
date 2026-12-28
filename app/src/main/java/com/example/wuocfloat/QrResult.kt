package com.example.wuocfloat

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow

/** Giữ kết quả quét để không mất khi xoay màn hình lúc trình quét đang mở. */
class QrViewModel : ViewModel() {
    val result = MutableStateFlow<String?>(null)
}

object QrResult {
    /** Trả về liên kết web trong mã QR, null nếu là nội dung khác. Không mở các loại liên kết lạ. */
    fun webLink(text: String): String? = text.trim().takeIf {
        Regex("https?://\\S+", RegexOption.IGNORE_CASE).matches(it)
    }
}
