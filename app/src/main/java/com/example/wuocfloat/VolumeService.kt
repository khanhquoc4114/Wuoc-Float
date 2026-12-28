package com.example.wuocfloat

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.Toast
import androidx.core.app.NotificationCompat

class VolumeService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var downButton: Button
    private lateinit var noteButton: Button
    private lateinit var downView: View
    private lateinit var noteView: View
    private lateinit var stopButton: Button
    private var quickNote: QuickNoteDialog? = null

    private val recorder by lazy { AudioRecorder(this) }
    private val handler = Handler(Looper.getMainLooper())
    private var longPressFired = false
    private val longPressRunnable = Runnable { onLongPress() }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Phải gọi startForeground trước, kể cả khi sắp dừng service
        startForeground(NOTIFICATION_ID, buildNotification())

        // Quyền có thể đã bị thu hồi khi hệ thống khởi động lại service
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        showFloatingButtons()
        return START_STICKY
    }

    // Giữ nguyên nội dung thông báo khi ghi âm để không lộ trạng thái ghi
    private fun buildNotification(): Notification {
        val channelId = "volume_service"
        val channelName = "Volume Button Service"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val chan = NotificationChannel(channelId, channelName, NotificationManager.IMPORTANCE_NONE)
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(chan)
        }

        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("Volume Button Running")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()
    }

    private fun showFloatingButtons() {
        // onStartCommand có thể được gọi nhiều lần, tránh thêm trùng nút
        if (::downButton.isInitialized) return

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


        downButton = Button(this).apply {
            text = "-"
            alpha = BUTTON_ALPHA
            contentDescription = getString(R.string.recordings)
            // Nhấn: giảm âm lượng. Giữ 1–2 giây: bật/tắt ghi âm.
            setOnTouchListener { v, event -> handleVolumeTouch(v, event) }
        }

//        stopButton = Button(this).apply {
//            text = "Stop Service"
//            setOnClickListener {
//                stopSelf() // Dừng dịch vụ
//            }
//        }

        noteButton = Button(this).apply {
            text = "✎"
            contentDescription = getString(R.string.note_new)
            alpha = BUTTON_ALPHA
            setOnClickListener { showQuickNote() }
        }
        // Nền nút mặc định có lề trong suốt 6dp trên và dưới; cắt lề ở giữa để hai nút chỉ cách nhau 1px
        val insetInPx = (6 * density).toInt()
        layoutParams.height = heightInPx - insetInPx
        val noteParams = WindowManager.LayoutParams().apply {
            copyFrom(layoutParams)
            y = layoutParams.height + 1
        }

        downView = cropped(downButton, widthInPx, heightInPx, Gravity.TOP)
        noteView = cropped(noteButton, widthInPx, heightInPx, Gravity.BOTTOM)
        windowManager.addView(downView, layoutParams)
        windowManager.addView(noteView, noteParams)
    }

    /** Giữ nguyên cỡ nút, phần cao hơn cửa sổ bị cắt ở phía đối diện [gravity]. */
    private fun cropped(button: Button, width: Int, height: Int, gravity: Int) = FrameLayout(this).apply {
        addView(button, FrameLayout.LayoutParams(width, height, gravity))
    }

    private fun showQuickNote() {
        // Quyền hiển thị nổi có thể vừa bị thu hồi
        if (quickNote?.isShowing == true || !Settings.canDrawOverlays(this)) return
        quickNote = QuickNoteDialog(this).apply { show() }
    }

    private fun changeVolume(direction: Int) {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            direction,
            AudioManager.FLAG_SHOW_UI
        )
    }

    // --- Ghi âm khi giữ nút âm lượng ---

    @SuppressLint("ClickableViewAccessibility")
    private fun handleVolumeTouch(view: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                longPressFired = false
                view.isPressed = true
                handler.postDelayed(longPressRunnable, LONG_PRESS_MS)
            }
            MotionEvent.ACTION_UP -> {
                view.isPressed = false
                handler.removeCallbacks(longPressRunnable)
                // Nhấn nhanh (chưa đủ giữ) thì giảm âm lượng như cũ
                if (!longPressFired) changeVolume(AudioManager.ADJUST_LOWER)
            }
            MotionEvent.ACTION_CANCEL -> {
                view.isPressed = false
                handler.removeCallbacks(longPressRunnable)
            }
        }
        return true
    }

    private fun onLongPress() {
        longPressFired = true
        downButton.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        toggleRecording()
    }

    private fun toggleRecording() {
        if (recorder.isRecording) {
            recorder.stop()
            setMicForeground(false)
            setRecordingIndicator(false)
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, R.string.recording_permission_denied, Toast.LENGTH_LONG).show()
            return
        }
        // Android 14 trở lên bắt buộc foreground service có kiểu micro mới được ghi ở nền
        setMicForeground(true)
        if (recorder.start()) setRecordingIndicator(true) else setMicForeground(false)
    }

    /** Đang ghi: nút âm lượng chuyển đỏ (vẫn giữ độ mờ của nút). */
    private fun setRecordingIndicator(recording: Boolean) {
        downButton.backgroundTintList = if (recording) ColorStateList.valueOf(Color.RED) else null
    }

    private fun setMicForeground(withMic: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val base = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        val type = if (withMic) base or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else base
        startForeground(NOTIFICATION_ID, buildNotification(), type)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(longPressRunnable)
        if (recorder.isRecording) recorder.stop()
        quickNote?.dismiss()
        if (::downButton.isInitialized) {
            windowManager.removeView(downView)
            windowManager.removeView(noteView)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private companion object {
        const val BUTTON_ALPHA = 0.5f
        const val NOTIFICATION_ID = 1
        const val LONG_PRESS_MS = 1500L
    }
}
