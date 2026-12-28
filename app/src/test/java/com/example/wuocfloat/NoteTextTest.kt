package com.example.wuocfloat

import com.example.wuocfloat.NoteText.Item
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteTextTest {
    @Test
    fun checklistRoundTrip() {
        val items = listOf(Item("Gửi báo cáo", true), Item("Gọi anh Nam", false))
        val text = NoteText.fromItems(items + Item("  ", false))
        assertEquals("☑ Gửi báo cáo\n☐ Gọi anh Nam", text)
        assertTrue(NoteText.isChecklist(text))
        assertEquals(items, NoteText.toItems(text))
        assertEquals("Gửi báo cáo\nGọi anh Nam", NoteText.toPlain(text))
    }

    @Test
    fun plainTextIsNotChecklist() {
        assertFalse(NoteText.isChecklist(""))
        assertFalse(NoteText.isChecklist("☐ một\nhai"))
        assertEquals(listOf(Item("một", false), Item("hai", false)), NoteText.toItems("một\n\nhai"))
        assertEquals("", NoteText.fromItems(listOf(Item("", false))))
    }

    @Test
    fun searchIgnoresCaseAndAccents() {
        assertTrue(NoteText.matches("Đặt phòng họp Hà Nội", "dat hop"))
        assertTrue(NoteText.matches("Đặt phòng họp", "ĐẶT"))
        assertTrue(NoteText.matches("abc", " "))
        assertFalse(NoteText.matches("Đặt phòng", "xe"))
    }
}
