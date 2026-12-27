package com.example.wuocfloat

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Button
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.example.wuocfloat.ui.theme.WuocFloatTheme
import androidx.core.net.toUri
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult

class MainActivity : ComponentActivity() {

    private var isServiceRunning = false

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

    private fun toast(messageId: Int) {
        Toast.makeText(this, messageId, Toast.LENGTH_LONG).show()
    }

    private companion object {
        const val TAG = "MainActivity"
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