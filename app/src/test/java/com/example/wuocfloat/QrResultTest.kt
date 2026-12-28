package com.example.wuocfloat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QrResultTest {
    @Test
    fun onlyWebLinksCanBeOpened() {
        assertEquals("https://example.com/a?b=1", QrResult.webLink(" https://example.com/a?b=1\n"))
        assertEquals("HTTP://EXAMPLE.COM", QrResult.webLink("HTTP://EXAMPLE.COM"))
        assertNull(QrResult.webLink("WIFI:S:Office;T:WPA;P:secret;;"))
        assertNull(QrResult.webLink("intent://x#Intent;end"))
        assertNull(QrResult.webLink("Xem https://example.com nhé"))
        assertNull(QrResult.webLink("https://"))
    }
}
