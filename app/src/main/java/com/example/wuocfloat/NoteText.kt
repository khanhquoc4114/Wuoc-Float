package com.example.wuocfloat

import java.text.Normalizer
import java.util.Locale

/** Danh sách việc được lưu ngay trong nội dung, mỗi dòng bắt đầu bằng ô đánh dấu, nên sao chép ra vẫn đọc được. */
object NoteText {

    data class Item(val text: String, val done: Boolean)

    private const val OPEN = "☐ "
    private const val DONE = "☑ "

    fun isChecklist(text: String) =
        text.isNotEmpty() && text.lines().all { it.startsWith(OPEN) || it.startsWith(DONE) }

    fun toItems(text: String): List<Item> = text.lines()
        .map { Item(it.removePrefix(OPEN).removePrefix(DONE), it.startsWith(DONE)) }
        .filter { it.text.isNotBlank() }

    fun fromItems(items: List<Item>): String = items
        .filter { it.text.isNotBlank() }
        .joinToString("\n") { (if (it.done) DONE else OPEN) + it.text.replace('\n', ' ') }

    fun toPlain(text: String): String = toItems(text).joinToString("\n") { it.text }

    /** Tìm không phân biệt hoa thường và dấu tiếng Việt, các từ có thể nằm rời nhau. */
    fun matches(text: String, query: String): Boolean {
        val content = simplify(text)
        return simplify(query).split(Regex("\\s+")).all { it in content }
    }

    private fun simplify(text: String) = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace('đ', 'd')
}
