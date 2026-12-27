package com.example.wuocfloat

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** [whiten]: 0..100; [brightness] và [contrast]: -100..100. */
data class ScanAdjustments(
    val whiten: Int = 0,
    val brightness: Int = 0,
    val contrast: Int = 0,
    val grayscale: Boolean = false
) {
    val isNeutral get() = this == ScanAdjustments()
}

/**
 * Chỉnh ảnh tài liệu trên mảng pixel ARGB.
 *
 * Làm trắng: ước lượng màu nền giấy ở từng vùng rồi chia cho màu đó, nhờ vậy
 * bóng đổ và ám vàng biến mất mà chữ vẫn đậm.
 */
class ScanFilter(private val pixels: IntArray, private val width: Int, private val height: Int) {

    private val cell = max(1, (max(width, height) + GRID - 1) / GRID)
    private val cols = (width + cell - 1) / cell
    private val rows = (height + cell - 1) / cell

    /** Màu nền giấy theo lưới, một mảng cho mỗi kênh R, G, B. */
    private val background: Array<FloatArray> by lazy { estimateBackground() }

    /** Có thể truyền chính mảng gốc vào [out] để tiết kiệm bộ nhớ. */
    fun apply(adjustments: ScanAdjustments, out: IntArray = IntArray(pixels.size)): IntArray {
        val tone = toneCurve(adjustments)
        val strength = adjustments.whiten / 100f
        val paper = if (strength > 0f) background else null

        // Hệ số nội suy theo cột, tính một lần cho cả ảnh
        val left = IntArray(width)
        val fraction = FloatArray(width)
        for (x in 0 until width) {
            val position = gridPosition(x, cols)
            left[x] = min(position.toInt(), max(0, cols - 2))
            fraction[x] = position - left[x]
        }
        val rowPaper = Array(3) { FloatArray(cols + 1) }

        for (y in 0 until height) {
            if (paper != null) {
                val position = gridPosition(y, rows)
                val top = min(position.toInt(), max(0, rows - 2))
                val bottom = min(top + 1, rows - 1)
                val f = position - top
                for (c in 0..2) {
                    for (i in 0 until cols) {
                        rowPaper[c][i] = paper[c][top * cols + i] * (1 - f) + paper[c][bottom * cols + i] * f
                    }
                    rowPaper[c][cols] = rowPaper[c][cols - 1]
                }
            }
            for (x in 0 until width) {
                val index = y * width + x
                val pixel = pixels[index]
                var r = pixel shr 16 and 0xFF
                var g = pixel shr 8 and 0xFF
                var b = pixel and 0xFF
                if (paper != null) {
                    val i = left[x]
                    val f = fraction[x]
                    r = whiten(r, rowPaper[0], i, f, strength)
                    g = whiten(g, rowPaper[1], i, f, strength)
                    b = whiten(b, rowPaper[2], i, f, strength)
                }
                if (adjustments.grayscale) {
                    val gray = (r * 299 + g * 587 + b * 114) / 1000
                    r = gray
                    g = gray
                    b = gray
                }
                out[index] = (0xFF shl 24) or (tone[r] shl 16) or (tone[g] shl 8) or tone[b]
            }
        }
        return out
    }

    private fun whiten(value: Int, paper: FloatArray, i: Int, f: Float, strength: Float): Int {
        val local = paper[i] * (1 - f) + paper[i + 1] * f
        val gain = 1f + strength * (WHITE_TARGET / local - 1f)
        return (value * gain).toInt().coerceIn(0, 255)
    }

    private fun gridPosition(pixel: Int, count: Int) =
        ((pixel + 0.5f) / cell - 0.5f).coerceIn(0f, (count - 1).toFloat())

    private fun toneCurve(adjustments: ScanAdjustments): IntArray {
        val c = adjustments.contrast / 100f
        val factor = if (c >= 0) 1f + 2f * c else 1f + 0.8f * c
        return IntArray(256) {
            ((it - 128) * factor + 128 + adjustments.brightness).roundToInt().coerceIn(0, 255)
        }
    }

    private fun estimateBackground(): Array<FloatArray> {
        val levels = Array(3) { FloatArray(cols * rows) }
        val histograms = Array(3) { IntArray(256) }
        val step = max(1, cell / 40)
        for (row in 0 until rows) {
            for (col in 0 until cols) {
                histograms.forEach { it.fill(0) }
                var count = 0
                for (y in row * cell until min(height, (row + 1) * cell) step step) {
                    for (x in col * cell until min(width, (col + 1) * cell) step step) {
                        val pixel = pixels[y * width + x]
                        histograms[0][pixel shr 16 and 0xFF]++
                        histograms[1][pixel shr 8 and 0xFF]++
                        histograms[2][pixel and 0xFF]++
                        count++
                    }
                }
                for (c in 0..2) levels[c][row * cols + col] = brightLevel(histograms[c], count)
            }
        }
        return Array(3) { c ->
            val sorted = levels[c].sortedArray()
            // Giới hạn mức kéo sáng để hình màu hoặc vùng tối lớn không bị tẩy trắng
            val floor = max(1f, sorted[(sorted.size - 1) * 9 / 10] * MIN_PAPER_RATIO)
            // Lấy mức sáng nhất quanh ô để bỏ qua chữ dày, sau đó làm mượt
            val brightest = neighbours(levels[c]) { it.max() }
            val smooth = neighbours(brightest) { it.average().toFloat() }
            FloatArray(smooth.size) { max(smooth[it], floor) }
        }
    }

    /** Mức sáng mà 85% số pixel trong ô không vượt quá: màu giấy, không phải màu chữ. */
    private fun brightLevel(histogram: IntArray, count: Int): Float {
        val target = count * 85 / 100
        var seen = 0
        for (level in 0..255) {
            seen += histogram[level]
            if (seen > target) return level.toFloat()
        }
        return 255f
    }

    private fun neighbours(source: FloatArray, combine: (List<Float>) -> Float) =
        FloatArray(source.size) { index ->
            val row = index / cols
            val col = index % cols
            val values = ArrayList<Float>(9)
            for (r in max(0, row - 1)..min(rows - 1, row + 1)) {
                for (c in max(0, col - 1)..min(cols - 1, col + 1)) values += source[r * cols + c]
            }
            combine(values)
        }

    private companion object {
        const val GRID = 32
        const val WHITE_TARGET = 262f // Hơn 255 một chút để nhiễu trên giấy cũng thành trắng
        const val MIN_PAPER_RATIO = 0.45f
    }
}
