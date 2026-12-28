package com.example.wuocfloat

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Tối ưu nhanh, app dùng nhiều và lối tắt cài đặt. Chỉ hoạt động khi đang mở. */
class BatteryActivity : ComponentActivity() {

    private class AppRow(val packageName: String, val label: CharSequence, val icon: Drawable, val millis: Long)

    private lateinit var tweaks: BatteryTweaks
    private var pendingTweak: Tweak? = null

    private val switches by lazy {
        mapOf<Tweak, CompoundButton>(
            Tweak.BRIGHTNESS to findViewById(R.id.brightnessSwitch),
            Tweak.TIMEOUT to findViewById(R.id.timeoutSwitch)
        )
    }

    private val writeSettingsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        // Màn hình cấp quyền không trả về RESULT_OK, nên kiểm tra quyền trực tiếp
        val tweak = pendingTweak
        pendingTweak = null
        if (tweak != null && Settings.System.canWrite(this)) toggle(tweak) else toast(R.string.battery_write_denied)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_battery)

        tweaks = BatteryTweaks(SystemStore(), SavedStore())
        pendingTweak = savedInstanceState?.getString(STATE_PENDING)?.let(Tweak::valueOf)

        // Dùng click thay vì checkedChange để cập nhật trạng thái không kích hoạt lại thao tác
        switches.forEach { (tweak, view) -> view.setOnClickListener { onTweakClick(tweak) } }

        findViewById<View>(R.id.usageAccessBtn).setOnClickListener {
            val access = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            open(Intent(access).setData("package:$packageName".toUri()), access)
        }
        findViewById<View>(R.id.batterySaverBtn).setOnClickListener {
            open(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS), Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
        }
        findViewById<View>(R.id.batteryUsageBtn).setOnClickListener {
            open(Intent(Intent.ACTION_POWER_USAGE_SUMMARY), Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        }
        findViewById<View>(R.id.batteryOptimizationBtn).setOnClickListener {
            open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) { showAppUsage() }
        }
    }

    override fun onResume() {
        super.onResume()
        showSwitches()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_PENDING, pendingTweak?.name)
    }

    // --- Tối ưu nhanh ---

    private fun onTweakClick(tweak: Tweak) {
        if (Settings.System.canWrite(this)) {
            toggle(tweak)
            return
        }
        showSwitches() // Chưa đổi được gì nên trả công tắc về trạng thái thật
        pendingTweak = tweak
        toast(R.string.battery_write_needed)
        try {
            writeSettingsLauncher.launch(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, "package:$packageName".toUri())
            )
        } catch (e: ActivityNotFoundException) {
            pendingTweak = null
            toast(R.string.battery_open_failed)
        }
    }

    private fun toggle(tweak: Tweak) {
        if (tweaks.isOn(tweak)) tweaks.turnOff(tweak) else tweaks.turnOn(tweak)
        showSwitches()
    }

    private fun showSwitches() {
        switches.forEach { (tweak, view) -> view.isChecked = tweaks.isOn(tweak) }
    }

    private inner class SystemStore : IntStore {
        override fun get(key: String): Int? = try {
            Settings.System.getInt(contentResolver, key)
        } catch (e: Settings.SettingNotFoundException) {
            null
        }

        override fun put(key: String, value: Int) {
            Settings.System.putInt(contentResolver, key, value)
        }

        override fun remove(key: String) = Unit // Không xóa cài đặt hệ thống
    }

    private inner class SavedStore : IntStore {
        private val prefs = getSharedPreferences("battery_tweaks", Context.MODE_PRIVATE)
        override fun get(key: String) = if (prefs.contains(key)) prefs.getInt(key, 0) else null
        override fun put(key: String, value: Int) = prefs.edit { putInt(key, value) }
        override fun remove(key: String) = prefs.edit { remove(key) }
    }

    // --- App dùng nhiều ---

    @Suppress("DEPRECATION") // unsafeCheckOpNoThrow chỉ có từ Android 10
    private fun hasUsageAccess() = getSystemService(AppOpsManager::class.java)
        .checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) ==
        AppOpsManager.MODE_ALLOWED

    private suspend fun showAppUsage() {
        val message = findViewById<TextView>(R.id.usageMessage)
        val list = findViewById<ViewGroup>(R.id.usageList)
        val granted = hasUsageAccess()
        findViewById<View>(R.id.usageAccessBtn).visibility = if (granted) View.GONE else View.VISIBLE
        if (!granted) {
            list.removeAllViews()
            message.setText(R.string.battery_usage_needed)
            return
        }

        val rows = withContext(Dispatchers.IO) { loadAppUsage() }
        message.setText(if (rows.isEmpty()) R.string.battery_usage_empty else R.string.battery_usage_hint)
        list.removeAllViews()
        for (row in rows) {
            val view = layoutInflater.inflate(R.layout.item_app_usage, list, false)
            view.findViewById<ImageView>(R.id.appIcon).setImageDrawable(row.icon)
            view.findViewById<TextView>(R.id.appName).text = row.label
            val minutes = (row.millis / 60_000).toInt()
            view.findViewById<TextView>(R.id.appTime).text =
                if (minutes >= 60) getString(R.string.battery_hours_minutes, minutes / 60, minutes % 60)
                else getString(R.string.battery_minutes, minutes)
            view.setOnClickListener {
                open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${row.packageName}".toUri()))
            }
            list.addView(view)
        }
    }

    private fun loadAppUsage(): List<AppRow> {
        val to = System.currentTimeMillis()
        val from = to - DAY_MS
        val source = getSystemService(UsageStatsManager::class.java).queryEvents(from, to) ?: return emptyList()
        val events = ArrayList<AppUsage.Event>()
        val event = UsageEvents.Event()
        while (source.getNextEvent(event)) {
            val type = when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> AppUsage.Type.RESUMED
                UsageEvents.Event.ACTIVITY_PAUSED -> AppUsage.Type.PAUSED
                UsageEvents.Event.ACTIVITY_STOPPED -> AppUsage.Type.STOPPED
                UsageEvents.Event.SCREEN_INTERACTIVE -> AppUsage.Type.SCREEN_ON
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> AppUsage.Type.SCREEN_OFF
                UsageEvents.Event.DEVICE_SHUTDOWN, UsageEvents.Event.DEVICE_STARTUP -> AppUsage.Type.SHUTDOWN
                else -> continue
            }
            events += AppUsage.Event(event.packageName.orEmpty(), event.className.orEmpty(), type, event.timeStamp)
        }
        return AppUsage.foregroundMillis(events, from, to).entries.asSequence()
            .filter { it.key != packageName && it.value >= 60_000 }
            .sortedByDescending { it.value }
            .mapNotNull { (app, millis) ->
                // Bỏ qua thành phần hệ thống không có biểu tượng khởi chạy
                if (packageManager.getLaunchIntentForPackage(app) == null) return@mapNotNull null
                try {
                    val info = packageManager.getApplicationInfo(app, 0)
                    AppRow(app, info.loadLabel(packageManager), info.loadIcon(packageManager), millis)
                } catch (e: PackageManager.NameNotFoundException) {
                    null
                }
            }
            .take(MAX_APPS)
            .toList()
    }

    /** Mở trang đầu tiên mà máy hỗ trợ. */
    private fun open(vararg intents: Intent) {
        for (intent in intents) {
            try {
                startActivity(intent)
                return
            } catch (e: ActivityNotFoundException) {
                continue
            } catch (e: SecurityException) {
                continue
            }
        }
        toast(R.string.battery_open_failed)
    }

    private fun toast(messageId: Int) {
        Toast.makeText(this, messageId, Toast.LENGTH_LONG).show()
    }

    private companion object {
        const val STATE_PENDING = "pendingTweak"
        const val DAY_MS = 24 * 60 * 60 * 1000L
        const val MAX_APPS = 10
    }
}
