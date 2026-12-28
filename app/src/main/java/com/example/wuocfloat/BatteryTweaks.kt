package com.example.wuocfloat

import android.provider.Settings.System
import kotlin.math.abs

interface IntStore {
    fun get(key: String): Int?
    fun put(key: String, value: Int)
    fun remove(key: String)
}

enum class Tweak { BRIGHTNESS, TIMEOUT }

/** Bật thì lưu giá trị cũ rồi áp dụng giá trị tiết kiệm, tắt thì khôi phục giá trị cũ. */
class BatteryTweaks(private val system: IntStore, private val saved: IntStore) {

    /** Người dùng tự đổi cài đặt ở nơi khác thì coi như đã tắt và giữ lựa chọn mới của họ. */
    fun isOn(tweak: Tweak): Boolean {
        val applied = saved.get(appliedKey(tweak)) ?: return false
        val current = system.get(valueKey(tweak))
        val unchanged = when (tweak) {
            // Hệ thống có thể làm tròn độ sáng lệch một chút
            Tweak.BRIGHTNESS -> current != null && abs(current - applied) <= 2 &&
                system.get(System.SCREEN_BRIGHTNESS_MODE) != System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
            Tweak.TIMEOUT -> current == applied
        }
        if (!unchanged) forget(tweak)
        return unchanged
    }

    fun turnOn(tweak: Tweak) {
        if (isOn(tweak)) return
        val key = valueKey(tweak)
        val target = if (tweak == Tweak.BRIGHTNESS) LOW_BRIGHTNESS else SHORT_TIMEOUT_MS
        val old = system.get(key) ?: target
        // Không bao giờ tăng độ sáng hay kéo dài thời gian đang ngắn hơn
        val applied = minOf(old, target)
        saved.put(key, old)
        if (tweak == Tweak.BRIGHTNESS) {
            saved.put(
                System.SCREEN_BRIGHTNESS_MODE,
                system.get(System.SCREEN_BRIGHTNESS_MODE) ?: System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            system.put(System.SCREEN_BRIGHTNESS_MODE, System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        }
        system.put(key, applied)
        saved.put(appliedKey(tweak), applied)
    }

    fun turnOff(tweak: Tweak) {
        if (!isOn(tweak)) return
        saved.get(valueKey(tweak))?.let { system.put(valueKey(tweak), it) }
        if (tweak == Tweak.BRIGHTNESS) {
            saved.get(System.SCREEN_BRIGHTNESS_MODE)?.let { system.put(System.SCREEN_BRIGHTNESS_MODE, it) }
        }
        forget(tweak)
    }

    private fun forget(tweak: Tweak) {
        saved.remove(appliedKey(tweak))
        saved.remove(valueKey(tweak))
        if (tweak == Tweak.BRIGHTNESS) saved.remove(System.SCREEN_BRIGHTNESS_MODE)
    }

    private fun valueKey(tweak: Tweak) =
        if (tweak == Tweak.BRIGHTNESS) System.SCREEN_BRIGHTNESS else System.SCREEN_OFF_TIMEOUT

    private fun appliedKey(tweak: Tweak) = "applied_${tweak.name}"

    companion object {
        const val LOW_BRIGHTNESS = 64 // Trên thang 255
        const val SHORT_TIMEOUT_MS = 30_000
    }
}
