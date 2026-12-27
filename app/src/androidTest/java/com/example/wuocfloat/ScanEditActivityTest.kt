package com.example.wuocfloat

import android.accessibilityservice.AccessibilityService
import android.content.ContentUris
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.MediaStore
import android.widget.ImageView
import android.widget.SeekBar
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Chạy toàn bộ luồng chỉnh và lưu với trang giấy giả lập có bóng đổ. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class ScanEditActivityTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun samplePage(name: String): Uri {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val paint = Paint()
        paint.shader = LinearGradient(
            0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
            Color.rgb(235, 225, 195), Color.rgb(130, 125, 110), Shader.TileMode.CLAMP
        )
        val canvas = Canvas(bitmap)
        canvas.drawPaint(paint)
        val ink = Paint().apply { color = Color.rgb(35, 35, 40); textSize = 60f }
        for (line in 1..25) canvas.drawText("Dòng chữ thử nghiệm số $line - $name", 150f, 100f * line + 100f, ink)
        val file = File(context.cacheDir, "$name.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        return Uri.fromFile(file)
    }

    private fun <T> waitFor(what: String, seconds: Int = 20, block: () -> T?): T {
        repeat(seconds * 5) {
            block()?.let { return it }
            Thread.sleep(200)
        }
        throw AssertionError("Timed out: $what")
    }

    private fun assertWhitePaper(bitmap: Bitmap) {
        // Lề trái, lề phải và góc tối nhất
        for ((fx, fy) in listOf(0.03f to 0.5f, 0.97f to 0.5f, 0.97f to 0.98f)) {
            val c = bitmap.getPixel((bitmap.width * fx).toInt(), (bitmap.height * fy).toInt())
            assertTrue("$fx,$fy ${Integer.toHexString(c)}", minOf(Color.red(c), Color.green(c), Color.blue(c)) >= 235)
        }
    }

    private fun newestScan(): Uri? = context.contentResolver.query(
        MediaStore.Downloads.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.MediaColumns._ID),
        "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE 'Scan_%.pdf'", null, "${MediaStore.MediaColumns._ID} DESC"
    )!!.use {
        if (it.moveToFirst()) ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, it.getLong(0)) else null
    }

    @Test
    fun whitensPreviewAndSavedPdf() {
        val pages = listOf(samplePage("trang1"), samplePage("trang2"))
        val before = newestScan()
        ActivityScenario.launch<ScanEditActivity>(ScanEditActivity.intent(context, pages[0], pages)).use { scenario ->
            scenario.onActivity { it.findViewById<SeekBar>(R.id.whitenBar).progress = 100 }
            waitFor("white preview") {
                var ready: Bitmap? = null
                scenario.onActivity {
                    val shown = (it.findViewById<ImageView>(R.id.scanPreview).drawable as? BitmapDrawable)?.bitmap
                    if (shown != null && Color.blue(shown.getPixel(shown.width * 97 / 100, shown.height / 2)) >= 235) ready = shown
                }
                ready
            }.let(::assertWhitePaper)
            scenario.onActivity {
                val root = it.window.decorView
                val shot = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                root.draw(Canvas(shot))
                File(context.cacheDir, "edit_screen.png").outputStream().use { o -> shot.compress(Bitmap.CompressFormat.PNG, 100, o) }
            }

            onView(withId(R.id.saveScanBtn)).perform(click())
            val start = System.currentTimeMillis()
            onView(withText(R.string.scan_format_pdf)).perform(click())
            val saved = waitFor("saved pdf") { newestScan()?.takeIf { it != before } }
            try {
                val descriptor = waitFor("readable pdf") {
                    context.contentResolver.query(saved, arrayOf(MediaStore.MediaColumns.IS_PENDING), null, null, null)!!
                        .use { it.moveToFirst() && it.getInt(0) == 0 }
                        .let { done -> if (done) context.contentResolver.openFileDescriptor(saved, "r") else null }
                }
                android.util.Log.i("ScanEditTest", "saved in ${System.currentTimeMillis() - start} ms, ${descriptor.statSize} bytes")
                PdfRenderer(descriptor).use { pdf ->
                    assertEquals(2, pdf.pageCount)
                    for (i in 0 until pdf.pageCount) pdf.openPage(i).use { page ->
                        val out = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                        page.render(out, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        assertWhitePaper(out)
                        // Phải có cả chữ đậm, không phải trang trắng
                        val dark = (0 until out.width * out.height).count {
                            val c = out.getPixel(it % out.width, it / out.width)
                            Color.alpha(c) == 255 && Color.red(c) < 110
                        }
                        assertTrue("dark=$dark", dark > 1000)
                    }
                }
            } finally {
                context.contentResolver.delete(saved, null, null)
                Thread.sleep(1500)
                instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) // Đóng bảng chia sẻ
            }
        }
    }

    private companion object {
        const val WIDTH = 2008
        const val HEIGHT = 2822
    }
}
