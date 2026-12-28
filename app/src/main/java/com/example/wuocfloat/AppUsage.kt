package com.example.wuocfloat

/** Tính thời gian hiển thị của từng app từ chuỗi sự kiện mở/đóng màn hình. */
object AppUsage {

    enum class Type { RESUMED, PAUSED, STOPPED, SCREEN_ON, SCREEN_OFF, SHUTDOWN }

    class Event(val packageName: String, val screen: String, val type: Type, val time: Long)

    /** [events] phải theo thứ tự thời gian và nằm trong khoảng [from]..[to]. */
    fun foregroundMillis(events: List<Event>, from: Long, to: Long): Map<String, Long> {
        val totals = HashMap<String, Long>()
        val openScreens = HashMap<String, MutableSet<String>>()
        val openedAt = HashMap<String, Long>()
        val pausedScreens = HashMap<Pair<String, String>, Int>()
        // Chỉ đúng khi màn hình chưa bật/tắt và máy chưa khởi động lại từ đầu khoảng thời gian
        var mayBeOpenBefore = true

        fun close(app: String, time: Long) {
            val start = openedAt.remove(app) ?: return
            totals[app] = (totals[app] ?: 0) + (time - start)
        }

        for (event in events) {
            val app = event.packageName
            if (event.type == Type.SCREEN_ON) {
                mayBeOpenBefore = false
                continue
            }
            if (event.type == Type.SCREEN_OFF || event.type == Type.SHUTDOWN) {
                mayBeOpenBefore = false
                openedAt.keys.toList().forEach { close(it, event.time) }
                openScreens.values.forEach { it.clear() }
                pausedScreens.clear()
                continue
            }
            val firstEvent = app !in openScreens
            val screens = openScreens.getOrPut(app) { HashSet() }
            if (event.type == Type.RESUMED) {
                screens += event.screen
                if (app !in openedAt) openedAt[app] = event.time
            } else {
                val screen = app to event.screen
                val paused = pausedScreens[screen] ?: 0
                if (event.type == Type.PAUSED) {
                    pausedScreens[screen] = paused + 1
                } else if (paused > 0) {
                    // Bản cũ đã tạm dừng của màn hình này, có thể một bản mới cùng tên đang mở
                    pausedScreens[screen] = paused - 1
                    continue
                }
                // App đã mở sẵn từ trước khoảng thời gian đang xét
                if (mayBeOpenBefore && firstEvent && event.type == Type.PAUSED) openedAt[app] = from
                screens -= event.screen
                if (screens.isEmpty()) close(app, event.time)
            }
        }
        openedAt.keys.toList().forEach { close(it, to) }
        return totals
    }
}
