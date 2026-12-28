package com.example.wuocfloat

import kotlin.math.abs

/** Quy đổi số liệu pin thô của hệ thống, trả về null khi máy không hỗ trợ hoặc số liệu vô lý. */
object BatteryInfo {

    /** Chuẩn là µA nhưng một số máy (nhất là Samsung) trả về mA. Màn hình đang bật thì dòng luôn trên 10 mA. */
    fun currentMilliAmps(raw: Int): Int? {
        if (raw == 0 || raw == Int.MIN_VALUE || raw == Int.MAX_VALUE) return null
        val value = abs(raw)
        return if (value >= 10_000) value / 1000 else value
    }
}
