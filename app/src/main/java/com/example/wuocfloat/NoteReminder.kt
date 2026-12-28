package com.example.wuocfloat

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri

/** Báo ghi chú đến giờ, và đặt lại lịch nhắc sau khi máy khởi động lại hoặc app được cập nhật. */
class NoteReminder : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_REMIND) {
            scheduleAll(context)
            return
        }
        val store = NoteStore.get(context)
        val note = store.find(intent.getLongExtra(EXTRA_ID, 0)) ?: return
        // Lịch đã bị hủy hoặc dời sang giờ khác
        if (note.remindAt == 0L || note.remindAt > System.currentTimeMillis()) return
        notify(context, note)
        store.setReminder(note.id, 0)
    }

    private fun notify(context: Context, note: Note) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.note_reminder), NotificationManager.IMPORTANCE_HIGH)
        )
        val open = PendingIntent.getActivity(
            context, note.id.toInt(), NoteEditActivity.intent(context, note.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        manager.notify(
            TAG, note.id.toInt(),
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(context.getString(R.string.note_reminder))
                .setContentText(note.text.lineSequence().first())
                .setStyle(NotificationCompat.BigTextStyle().bigText(note.text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        )
    }

    companion object {
        private const val ACTION_REMIND = "com.example.wuocfloat.REMIND"
        private const val EXTRA_ID = "id"
        private const val CHANNEL = "note_reminders"
        private const val TAG = "note"

        /** Android 12 trở lên cần người dùng cho phép mới báo được đúng từng phút. */
        fun canBeExact(context: Context) = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

        fun set(context: Context, id: Long, time: Long) {
            NoteStore.get(context).setReminder(id, time)
            if (time > 0) schedule(context, id, time) else cancelAlarm(context, id)
        }

        fun deleteNote(context: Context, id: Long) {
            cancelAlarm(context, id)
            context.getSystemService(NotificationManager::class.java).cancel(TAG, id.toInt())
            NoteStore.get(context).delete(id)
        }

        /** Giờ nhắc đã qua (máy tắt lúc đó) sẽ được báo ngay. */
        fun scheduleAll(context: Context) =
            NoteStore.get(context).withReminder().forEach { schedule(context, it.id, it.remindAt) }

        private fun schedule(context: Context, id: Long, time: Long) {
            val alarms = context.getSystemService(AlarmManager::class.java)
            if (canBeExact(context)) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, alarmIntent(context, id))
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, alarmIntent(context, id))
            }
        }

        private fun cancelAlarm(context: Context, id: Long) =
            context.getSystemService(AlarmManager::class.java).cancel(alarmIntent(context, id))

        private fun alarmIntent(context: Context, id: Long) = PendingIntent.getBroadcast(
            context, id.toInt(),
            Intent(context, NoteReminder::class.java).setAction(ACTION_REMIND)
                .setData("note:$id".toUri()).putExtra(EXTRA_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
