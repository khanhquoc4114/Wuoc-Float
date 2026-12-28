package com.example.wuocfloat

import android.provider.Settings.System
import com.example.wuocfloat.AppUsage.Event
import com.example.wuocfloat.AppUsage.Type.PAUSED
import com.example.wuocfloat.AppUsage.Type.RESUMED
import com.example.wuocfloat.AppUsage.Type.SHUTDOWN
import com.example.wuocfloat.AppUsage.Type.STOPPED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryTest {

    private class FakeStore(vararg values: Pair<String, Int>) : IntStore {
        val map = mutableMapOf(*values)
        override fun get(key: String) = map[key]
        override fun put(key: String, value: Int) { map[key] = value }
        override fun remove(key: String) { map.remove(key) }
    }

    private val saved = FakeStore()

    @Test
    fun brightnessIsAppliedAndRestoredWithAutoMode() {
        val system = FakeStore(System.SCREEN_BRIGHTNESS to 200, System.SCREEN_BRIGHTNESS_MODE to 1)
        val original = system.map.toMap()
        BatteryTweaks(system, saved).turnOn(Tweak.BRIGHTNESS)
        assertEquals(64, system.map[System.SCREEN_BRIGHTNESS])
        assertEquals(0, system.map[System.SCREEN_BRIGHTNESS_MODE])

        val reopened = BatteryTweaks(system, saved)
        assertTrue(reopened.isOn(Tweak.BRIGHTNESS))
        reopened.turnOff(Tweak.BRIGHTNESS)
        assertEquals(original, system.map)
        assertTrue(saved.map.isEmpty())
    }

    @Test
    fun shorterTimeoutIsNotExtended() {
        val system = FakeStore(System.SCREEN_OFF_TIMEOUT to 15_000)
        BatteryTweaks(system, saved).turnOn(Tweak.TIMEOUT)
        assertEquals(15_000, system.map[System.SCREEN_OFF_TIMEOUT])
    }

    @Test
    fun changeMadeElsewhereIsKept() {
        val system = FakeStore(System.SCREEN_OFF_TIMEOUT to 600_000)
        val tweaks = BatteryTweaks(system, saved)
        tweaks.turnOn(Tweak.TIMEOUT)
        system.put(System.SCREEN_OFF_TIMEOUT, 120_000)
        assertFalse(tweaks.isOn(Tweak.TIMEOUT))
        tweaks.turnOff(Tweak.TIMEOUT)
        assertEquals(120_000, system.map[System.SCREEN_OFF_TIMEOUT])
    }

    @Test
    fun batteryNumbers() {
        assertEquals(850, BatteryInfo.currentMilliAmps(-850_000))
        assertEquals(850, BatteryInfo.currentMilliAmps(850)) // Samsung trả về mA
        assertNull(BatteryInfo.currentMilliAmps(Int.MIN_VALUE))
    }

    @Test
    fun usageCountsOverlappingScreensOnce() {
        val events = listOf(
            Event("a", "1", RESUMED, 100), Event("a", "2", RESUMED, 150),
            Event("a", "1", PAUSED, 160), Event("a", "2", PAUSED, 300), Event("a", "2", STOPPED, 310)
        )
        assertEquals(mapOf("a" to 200L), AppUsage.foregroundMillis(events, 0, 1000))
    }

    @Test
    fun screenClosedAfterRebootIsNotCountedFromWindowStart() {
        val events = listOf(
            Event("android", "", SHUTDOWN, 500),
            Event("settings", "FallbackHome", PAUSED, 600), Event("settings", "FallbackHome", STOPPED, 610)
        )
        assertEquals(emptyMap<String, Long>(), AppUsage.foregroundMillis(events, 0, 1000))
    }

    @Test
    fun screenOffEndsUsageAndOldInstanceDoesNotCloseNewOne() {
        val events = listOf(
            Event("android", "", AppUsage.Type.SCREEN_ON, 50),
            Event("a", "1", RESUMED, 100), Event("a", "1", PAUSED, 110),
            Event("a", "1", RESUMED, 120), Event("a", "1", STOPPED, 130),
            Event("android", "", AppUsage.Type.SCREEN_OFF, 220), Event("a", "1", PAUSED, 230)
        )
        assertEquals(mapOf("a" to 110L), AppUsage.foregroundMillis(events, 0, 1000))
    }

    @Test
    fun usageHandlesWindowEdgesAndShutdown() {
        val events = listOf(
            Event("old", "1", STOPPED, 5),
            Event("open", "1", PAUSED, 50), Event("b", "1", RESUMED, 100),
            Event("android", "", SHUTDOWN, 200), Event("c", "1", RESUMED, 900)
        )
        assertEquals(
            mapOf("open" to 50L, "b" to 100L, "c" to 100L),
            AppUsage.foregroundMillis(events, 0, 1000)
        )
    }
}
