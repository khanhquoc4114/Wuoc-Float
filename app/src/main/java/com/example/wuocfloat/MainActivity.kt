package com.example.wuocfloat

import android.Manifest
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.example.wuocfloat.ui.theme.WuocFloatTheme
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var isServiceRunning = false
    private val qr: QrViewModel by viewModels()
    private var qrDialog: AlertDialog? = null

    private val scannerLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val scan = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val pdf = scan?.pdf?.uri
            val pages = scan?.pages.orEmpty().map { it.imageUri }
            if (pdf != null && pages.isNotEmpty()) {
                startActivity(ScanEditActivity.intent(this, pdf, pages))
            } else {
                toast(R.string.scan_read_failed)
            }
        }
    }

    private val storagePermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) openScanner() else toast(R.string.scan_storage_denied)
    }

    // Xin trước quyền ghi âm để nút nổi ghi được ngay; kết quả xử lý lúc ghi
    private val audioPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private val overlayPermissionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        // Màn hình cấp quyền không trả về RESULT_OK, nên kiểm tra quyền trực tiếp
        if (Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Đã cấp quyền hiển thị nổi", Toast.LENGTH_SHORT).show()
            if (!isServiceRunning) {
                startVolumeService()
                isServiceRunning = true
                updateButtonText()
            }
        } else {
            Toast.makeText(this, "Chưa cấp quyền, không thể chạy service", Toast.LENGTH_LONG).show()
        }
    }

    private fun requestOverlayPermission() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            "package:$packageName".toUri()
        )
        overlayPermissionLauncher.launch(intent)
    }

    private fun checkAndStartService() {
        if (!Settings.canDrawOverlays(this)) {
            requestOverlayPermission()
        } else {
            if (!isServiceRunning) {
                startVolumeService()
                isServiceRunning = true
                findViewById<Button>(R.id.startServiceBtn)?.text = "Stop Service"
            } else {
                stopVolumeService()
                isServiceRunning = false
                findViewById<Button>(R.id.startServiceBtn)?.text = "Start Service"
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main) // Giả sử bạn có layout

        savedInstanceState?.let {
            isServiceRunning = it.getBoolean("isServiceRunning", false)
            updateButtonText()
        }

        val startButton: Button = findViewById(R.id.startServiceBtn) // Giả sử có nút này
        startButton.setOnClickListener {
            checkAndStartService()
        }

        findViewById<Button>(R.id.scanDocumentBtn).setOnClickListener { startScan() }
        findViewById<Button>(R.id.scanQrBtn).setOnClickListener { scanQr() }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                qr.result.collect { showQrResult(it) }
            }
        }
        // Một số máy (Realme, Xiaomi…) chặn app tự chạy sau khi khởi động lại, nên đặt lại lịch nhắc khi mở app
        NoteReminder.scheduleAll(this)
        findViewById<Button>(R.id.notesBtn).setOnClickListener {
            startActivity(Intent(this, NotesActivity::class.java))
        }
        findViewById<Button>(R.id.recordingsBtn).setOnClickListener {
            startActivity(Intent(this, RecordingsActivity::class.java))
        }
        findViewById<Button>(R.id.batteryBtn).setOnClickListener {
            startActivity(Intent(this, BatteryActivity::class.java))
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    showBatteryInfo()
                    delay(BATTERY_REFRESH_MS)
                }
            }
        }
    }

    override fun onDestroy() {
        qrDialog?.dismiss()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("isServiceRunning", isServiceRunning) // Lưu trạng thái
    }

    override fun onStart() {
        super.onStart()
        // Kiểm tra dịch vụ đang chạy để đồng bộ trạng thái
        isServiceRunning = isServiceRunning() // Hàm kiểm tra dịch vụ
        updateButtonText()
    }

    // Hàm kiểm tra xem dịch vụ có đang chạy không
    private fun isServiceRunning(): Boolean {
        val manager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        for (service in manager.getRunningServices(Int.MAX_VALUE)) {
            if (VolumeService::class.java.name == service.service.className) {
                return true
            }
        }
        return false
    }

    private fun startVolumeService() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        val intent = Intent(this, VolumeService::class.java)
        startForegroundService(intent)
        Toast.makeText(this, "Đã chạy Volume Service", Toast.LENGTH_SHORT).show()
    }

    private fun stopVolumeService() {
        val intent = Intent(this, VolumeService::class.java)
        stopService(intent)
        Toast.makeText(this, "Đã dừng Volume Service", Toast.LENGTH_SHORT).show()
    }

    private fun updateButtonText() {
        val startButton = findViewById<Button>(R.id.startServiceBtn)
        startButton?.text = if (isServiceRunning) "Stop Service" else "Start Service"
    }

    private fun showBatteryInfo() {
        val status = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val manager = getSystemService(BatteryManager::class.java)
        val scale = status.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val percent = status.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / scale

        val state = when (status.getIntExtra(BatteryManager.EXTRA_STATUS, 0)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> R.string.battery_charging
            BatteryManager.BATTERY_STATUS_FULL -> R.string.battery_full
            BatteryManager.BATTERY_STATUS_DISCHARGING -> R.string.battery_discharging
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> R.string.battery_not_charging
            else -> R.string.battery_unknown
        }
        val health = when (status.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> R.string.battery_health_good
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> R.string.battery_health_overheat
            BatteryManager.BATTERY_HEALTH_COLD -> R.string.battery_health_cold
            BatteryManager.BATTERY_HEALTH_DEAD -> R.string.battery_health_dead
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> R.string.battery_health_over_voltage
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> R.string.battery_health_failure
            else -> R.string.battery_unknown
        }
        val current = BatteryInfo.currentMilliAmps(
            manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        )

        findViewById<TextView>(R.id.batteryPercent).text = getString(R.string.battery_percent, percent)
        findViewById<TextView>(R.id.batteryState).setText(state)
        findViewById<TextView>(R.id.batteryDetails).text = listOf(
            getString(
                R.string.battery_temperature,
                status.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
            ),
            getString(R.string.battery_voltage, status.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1000f),
            getString(R.string.battery_health, getString(health)),
            getString(R.string.battery_current, current?.let { "$it mA" } ?: getString(R.string.battery_unsupported))
        ).joinToString("\n")
    }

    private fun startScan() {
        val needsStoragePermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        if (needsStoragePermission) {
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            openScanner()
        }
    }

    private fun openScanner() {
        val options = GmsDocumentScannerOptions.Builder()
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .setGalleryImportAllowed(true)
            .setResultFormats(
                GmsDocumentScannerOptions.RESULT_FORMAT_PDF,
                GmsDocumentScannerOptions.RESULT_FORMAT_JPEG
            )
            .build()

        GmsDocumentScanning.getClient(options)
            .getStartScanIntent(this)
            .addOnSuccessListener(this) { intentSender ->
                scannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            }
            .addOnFailureListener(this) { e ->
                Log.e(TAG, "Cannot open document scanner", e)
                toast(R.string.scan_open_failed)
            }
    }

    private fun scanQr() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .enableAutoZoom()
            .build()
        // Không gắn listener với activity: trình quét che màn hình này nên listener sẽ bị gỡ trước khi có kết quả
        val model = qr
        val app = applicationContext
        GmsBarcodeScanning.getClient(this, options).startScan()
            .addOnSuccessListener { barcode ->
                val text = barcode.rawValue
                if (text.isNullOrBlank()) {
                    Toast.makeText(app, R.string.qr_unreadable, Toast.LENGTH_LONG).show()
                } else {
                    model.result.value = text
                }
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Cannot scan QR code", e)
                Toast.makeText(app, R.string.qr_open_failed, Toast.LENGTH_LONG).show()
            }
    }

    private fun showQrResult(text: String?) {
        qrDialog?.dismiss()
        qrDialog = null
        if (text == null) return
        val link = QrResult.webLink(text)
        val done = { qr.result.value = null }
        val builder = AlertDialog.Builder(this)
            .setTitle(R.string.qr_result)
            .setMessage(text)
            .setOnCancelListener { done() }
            .setNegativeButton(R.string.qr_copy) { _, _ ->
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText(getString(R.string.qr_result), text))
                toast(R.string.qr_copied)
                done()
            }
            .setNeutralButton(R.string.qr_share) { _, _ ->
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                startActivity(Intent.createChooser(send, null))
                done()
            }
        if (link != null) {
            builder.setPositiveButton(R.string.qr_open_link) { _, _ ->
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, link.toUri().normalizeScheme()))
                } catch (e: ActivityNotFoundException) {
                    toast(R.string.qr_no_app)
                }
                done()
            }
        } else {
            builder.setPositiveButton(R.string.qr_close) { _, _ -> done() }
        }
        qrDialog = builder.show()
    }

    private fun toast(messageId: Int) {
        Toast.makeText(this, messageId, Toast.LENGTH_LONG).show()
    }

    private companion object {
        const val TAG = "MainActivity"
        const val BATTERY_REFRESH_MS = 2_000L
    }
}

@Composable
fun Greeting(name: String, modifier: Modifier = Modifier) {
    Text(
        text = "Hello $name!",
        modifier = modifier
    )
}

@Preview(showBackground = true)
@Composable
fun GreetingPreview() {
    WuocFloatTheme {
        Greeting("Android")
    }
}