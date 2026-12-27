package com.example.wuocfloat

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import kotlin.math.max

/** Chỉnh bản quét (áp dụng cho mọi trang), sau đó lưu và chia sẻ. */
class ScanEditActivity : ComponentActivity() {

    private class Preview(val filter: ScanFilter, val width: Int, val height: Int)

    private lateinit var pdf: Uri
    private lateinit var pages: List<Uri>
    private var pageIndex = 0
    private var preview: Preview? = null
    private var dialog: AlertDialog? = null
    private var isSaving = false

    // Chỉ giữ yêu cầu vẽ mới nhất để kéo thanh trượt không bị dồn việc
    private val renderRequests = Channel<Unit>(Channel.CONFLATED)

    private val image by lazy { findViewById<ImageView>(R.id.scanPreview) }
    private val whiten by lazy { findViewById<SeekBar>(R.id.whitenBar) }
    private val brightness by lazy { findViewById<SeekBar>(R.id.brightnessBar) }
    private val contrast by lazy { findViewById<SeekBar>(R.id.contrastBar) }
    private val grayscale by lazy { findViewById<CheckBox>(R.id.grayscaleBox) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_scan_edit)

        val pdfUri = IntentCompat.getParcelableExtra(intent, EXTRA_PDF, Uri::class.java)
        val pageUris = IntentCompat.getParcelableArrayListExtra(intent, EXTRA_PAGES, Uri::class.java)
        if (pdfUri == null || pageUris.isNullOrEmpty()) {
            finish()
            return
        }
        pdf = pdfUri
        pages = pageUris
        pageIndex = savedInstanceState?.getInt(STATE_PAGE) ?: 0

        val onSeek = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) = requestRender()
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        }
        listOf(whiten, brightness, contrast).forEach { it.setOnSeekBarChangeListener(onSeek) }
        grayscale.setOnCheckedChangeListener { _, _ -> requestRender() }

        findViewById<Button>(R.id.resetBtn).setOnClickListener {
            whiten.progress = 0
            brightness.progress = 0
            contrast.progress = 0
            grayscale.isChecked = false
        }
        findViewById<Button>(R.id.previousPageBtn).setOnClickListener { showPage(pageIndex - 1) }
        findViewById<Button>(R.id.nextPageBtn).setOnClickListener { showPage(pageIndex + 1) }
        findViewById<Button>(R.id.saveScanBtn).setOnClickListener { askFormat() }
        onBackPressedDispatcher.addCallback(this) { confirmDiscard() }

        lifecycleScope.launch {
            for (request in renderRequests) render()
        }
        showPage(pageIndex)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_PAGE, pageIndex)
    }

    override fun onDestroy() {
        dialog?.dismiss()
        super.onDestroy()
    }

    private fun currentAdjustments() =
        ScanAdjustments(whiten.progress, brightness.progress, contrast.progress, grayscale.isChecked)

    private fun requestRender() {
        renderRequests.trySend(Unit)
    }

    private fun showPage(index: Int) {
        pageIndex = index.coerceIn(pages.indices)
        preview = null
        findViewById<View>(R.id.pageControls).visibility = if (pages.size > 1) View.VISIBLE else View.GONE
        findViewById<View>(R.id.previousPageBtn).isEnabled = pageIndex > 0
        findViewById<View>(R.id.nextPageBtn).isEnabled = pageIndex < pages.lastIndex
        findViewById<TextView>(R.id.pageLabel).text = getString(R.string.scan_page, pageIndex + 1, pages.size)
        requestRender()
    }

    private suspend fun render() {
        val index = pageIndex
        val adjustments = currentAdjustments()
        try {
            val current = preview ?: withContext(Dispatchers.IO) {
                val bitmap = decode(pages[index], PREVIEW_MAX_EDGE)
                Preview(ScanFilter(bitmap.toPixels(), bitmap.width, bitmap.height), bitmap.width, bitmap.height)
            }
            if (index != pageIndex) return // Đã chuyển trang, yêu cầu mới đang chờ
            preview = current
            val result = withContext(Dispatchers.Default) {
                Bitmap.createBitmap(
                    current.filter.apply(adjustments), current.width, current.height, Bitmap.Config.ARGB_8888
                )
            }
            if (index == pageIndex) image.setImageBitmap(result)
        } catch (e: IOException) {
            Log.e(TAG, "Cannot show page $index", e)
            toast(R.string.scan_read_failed)
        }
    }

    private fun askFormat() {
        val formats = arrayOf(getString(R.string.scan_format_pdf), getString(R.string.scan_format_jpg))
        dialog = AlertDialog.Builder(this)
            .setTitle(R.string.scan_choose_format)
            .setItems(formats) { _, index -> save(asPdf = index == 0) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmDiscard() {
        if (isSaving) return
        dialog = AlertDialog.Builder(this)
            .setTitle(R.string.scan_discard_title)
            .setPositiveButton(R.string.scan_discard) { _, _ -> finish() }
            .setNegativeButton(R.string.scan_keep_editing, null)
            .show()
    }

    private fun save(asPdf: Boolean) {
        if (isSaving) return
        setSaving(true)
        val adjustments = currentAdjustments()
        val saver = DocumentSaver(applicationContext)

        lifecycleScope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    if (asPdf) {
                        listOf(saver.savePdf { writePdf(adjustments, it) })
                    } else {
                        saver.saveImages(pages.size) { index, output -> writeJpeg(pages[index], adjustments, output) }
                    }
                }
                toast(if (asPdf) R.string.scan_saved_pdf else R.string.scan_saved_jpg)
                share(saved, if (asPdf) DocumentSaver.MIME_PDF else DocumentSaver.MIME_JPEG)
                finish()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Cannot save scanned document", e)
                toast(R.string.scan_save_failed)
                setSaving(false)
            }
        }
    }

    private fun setSaving(saving: Boolean) {
        isSaving = saving
        findViewById<Button>(R.id.saveScanBtn).apply {
            isEnabled = !saving
            setText(if (saving) R.string.scan_saving else R.string.scan_save)
        }
    }

    private fun writePdf(adjustments: ScanAdjustments, output: OutputStream) {
        if (adjustments.isNeutral) return copy(pdf, output)
        val writer = JpegPdfWriter(output)
        for (page in pages) {
            val bitmap = adjustedBitmap(page, adjustments)
            val jpeg = ByteArrayOutputStream()
            bitmap.writeJpeg(jpeg)
            writer.addPage(jpeg.toByteArray(), bitmap.width, bitmap.height)
            bitmap.recycle()
        }
        writer.finish()
    }

    private fun writeJpeg(page: Uri, adjustments: ScanAdjustments, output: OutputStream) {
        if (adjustments.isNeutral) return copy(page, output)
        val bitmap = adjustedBitmap(page, adjustments)
        bitmap.writeJpeg(output)
        bitmap.recycle()
    }

    private fun adjustedBitmap(page: Uri, adjustments: ScanAdjustments): Bitmap {
        val bitmap = decode(page, SAVE_MAX_EDGE)
        val pixels = bitmap.toPixels()
        ScanFilter(pixels, bitmap.width, bitmap.height).apply(adjustments, out = pixels)
        bitmap.setPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return bitmap
    }

    private fun decode(uri: Uri, maxEdge: Int): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = true
            val longest = max(info.size.width, info.size.height)
            if (longest > maxEdge) {
                decoder.setTargetSize(
                    max(1, info.size.width * maxEdge / longest),
                    max(1, info.size.height * maxEdge / longest)
                )
            }
        }

    private fun Bitmap.toPixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    private fun Bitmap.writeJpeg(output: OutputStream) {
        if (!compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) throw IOException("Cannot encode JPEG")
    }

    private fun copy(source: Uri, output: OutputStream) {
        val input = contentResolver.openInputStream(source) ?: throw IOException("Cannot read $source")
        input.use { it.copyTo(output) }
    }

    private fun share(uris: List<Uri>, mimeType: String) {
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.first())
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        intent.type = mimeType
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(intent, getString(R.string.scan_share)))
    }

    private fun toast(messageId: Int) {
        Toast.makeText(this, messageId, Toast.LENGTH_LONG).show()
    }

    companion object {
        private const val TAG = "ScanEditActivity"
        private const val EXTRA_PDF = "pdf"
        private const val EXTRA_PAGES = "pages"
        private const val STATE_PAGE = "page"
        private const val PREVIEW_MAX_EDGE = 1200
        private const val SAVE_MAX_EDGE = 4096
        private const val JPEG_QUALITY = 90

        fun intent(context: Context, pdf: Uri, pages: List<Uri>): Intent =
            Intent(context, ScanEditActivity::class.java)
                .putExtra(EXTRA_PDF, pdf)
                .putParcelableArrayListExtra(EXTRA_PAGES, ArrayList(pages))
    }
}
