package com.example.wuocfloat

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanFilterTest {
    private val width = 320
    private val height = 400

    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun red(p: Int) = p shr 16 and 0xFF
    private fun green(p: Int) = p shr 8 and 0xFF
    private fun blue(p: Int) = p and 0xFF
    private fun isText(x: Int, y: Int) = y % 20 < 4 && x % 10 < 5

    /** Giấy ám vàng, bị bóng tối dần sang phải, có các dòng chữ. */
    private fun shadowedPage() = IntArray(width * height) {
        val x = it % width
        val light = 1f - 0.45f * x / width
        val ink = if (isText(x, it / width)) 0.2f else 1f
        rgb((230 * light * ink).toInt(), (220 * light * ink).toInt(), (190 * light * ink).toInt())
    }

    @Test
    fun neutralKeepsImage() {
        val page = shadowedPage()
        assertArrayEquals(page, ScanFilter(page, width, height).apply(ScanAdjustments()))
    }

    @Test
    fun whitenRemovesShadowAndTintButKeepsText() {
        val result = ScanFilter(shadowedPage(), width, height).apply(ScanAdjustments(whiten = 100))
        result.forEachIndexed { i, p ->
            val channels = listOf(red(p), green(p), blue(p))
            if (isText(i % width, i / width)) assertTrue("text $i $channels", channels.all { it < 80 })
            else assertTrue("paper $i $channels", channels.all { it >= 235 })
        }
    }

    @Test
    fun applyingInPlaceGivesSameResult() {
        val adjustments = ScanAdjustments(70, 10, 20, true)
        val expected = ScanFilter(shadowedPage(), width, height).apply(adjustments)
        val page = shadowedPage()
        ScanFilter(page, width, height).apply(adjustments, out = page)
        assertArrayEquals(expected, page)
    }

    @Test
    fun brightnessContrastAndGrayscale() {
        fun one(a: ScanAdjustments) = ScanFilter(intArrayOf(rgb(200, 100, 50)), 1, 1).apply(a)[0]
        assertEquals(rgb(230, 130, 80), one(ScanAdjustments(brightness = 30)))
        assertEquals(rgb(255, 72, 0), one(ScanAdjustments(contrast = 50)))
        val gray = one(ScanAdjustments(grayscale = true))
        assertEquals(rgb(124, 124, 124), gray)
    }

    @Test
    fun handlesTinyAndBlackImages() {
        for ((w, h) in listOf(1 to 1, 1 to 500, 500 to 1, 33 to 31)) {
            val black = IntArray(w * h) { rgb(0, 0, 0) }
            assertArrayEquals(black, ScanFilter(black, w, h).apply(ScanAdjustments(whiten = 100)))
        }
    }
}
