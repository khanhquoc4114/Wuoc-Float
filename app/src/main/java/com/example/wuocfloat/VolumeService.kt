package com.example.wuocfloat

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import androidx.core.app.NotificationCompat

class VolumeService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var upButton: Button
    private lateinit var downButton: Button
    private lateinit var stopButton: Button

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Phải gọi startForeground trước, kể cả khi sắp dừng service
        createNotification()

        // Quyền có thể đã bị thu hồi khi hệ thống khởi động lại service
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        showFloatingButtons()
        return START_STICKY
    }

    private fun createNotification() {
        val channelId = "volume_service"
        val channelName = "Volume Button Service"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val chan = NotificationChannel(channelId, channelName, NotificationManager.IMPORTANCE_NONE)
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(chan)
        }

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Volume Button Running")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()

        startForeground(1, notification)
    }

    private fun showFloatingButtons() {
        // onStartCommand có thể được gọi nhiều lần, tránh thêm trùng nút
        if (::upButton.isInitialized) return

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val widthInDp = 50
        val heightInDp = 50

        val density = resources.displayMetrics.density


        val widthInPx = (widthInDp * density).toInt()
        val heightInPx = (heightInDp * density).toInt()

        val layoutParams = WindowManager.LayoutParams(
//            WindowManager.LayoutParams.WRAP_CONTENT,
//            WindowManager.LayoutParams.WRAP_CONTENT,
            widthInPx,
            heightInPx,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )


        layoutParams.gravity = Gravity.TOP or Gravity.START
        layoutParams.x = 0
        layoutParams.y = 0

        upButton = Button(this).apply {
            text = "+"
            alpha = 0.2f
            setOnClickListener { changeVolume(AudioManager.ADJUST_RAISE) }
        }

        downButton = Button(this).apply {
            text = "-"
            alpha = 0.2f
            setOnClickListener { changeVolume(AudioManager.ADJUST_LOWER) }
        }

//        stopButton = Button(this).apply {
//            text = "Stop Service"
//            setOnClickListener {
//                stopSelf() // Dừng dịch vụ
//            }
//        }

        windowManager.addView(upButton, layoutParams)

        layoutParams.y += heightInPx // Dịch chuyển nút xuống để không chồng lên nút tăng
        windowManager.addView(downButton, layoutParams)
    }

    private fun changeVolume(direction: Int) {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            direction,
            AudioManager.FLAG_SHOW_UI
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::upButton.isInitialized) {
            windowManager.removeView(upButton)
        }
        if (::downButton.isInitialized) {
            windowManager.removeView(downButton)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
