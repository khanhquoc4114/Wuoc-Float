package com.example.wuocfloat

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Danh sách bản ghi âm: nghe lại, chia sẻ, xóa. */
class RecordingsActivity : ComponentActivity() {

    private val adapter = RecordingsAdapter()
    private lateinit var list: ListView
    private var player: MediaPlayer? = null
    private var playingFile: File? = null
    private var userSeeking = false
    private val handler = Handler(Looper.getMainLooper())
    private var dialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_recordings)
        list = findViewById<ListView>(R.id.recordingList).apply {
            adapter = this@RecordingsActivity.adapter
            emptyView = this@RecordingsActivity.findViewById(R.id.recordingsEmpty)
            setOnItemClickListener { _, _, position, _ -> togglePlay(this@RecordingsActivity.adapter.items[position]) }
            setOnItemLongClickListener { _, view, position, _ ->
                showMenu(view, this@RecordingsActivity.adapter.items[position])
                true
            }
        }
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    override fun onStop() {
        super.onStop()
        stopPlayback()
    }

    override fun onDestroy() {
        dialog?.dismiss()
        super.onDestroy()
    }

    private fun reload() {
        adapter.items = RecordingStore.all(this)
    }

    // --- Phát lại ---

    private fun togglePlay(recording: Recording) {
        if (playingFile == recording.file) {
            stopPlayback()
            return
        }
        stopPlayback()
        player = MediaPlayer().apply {
            try {
                setDataSource(recording.file.absolutePath)
                setOnCompletionListener { stopPlayback() }
                prepare()
                start()
            } catch (e: Exception) {
                release()
                player = null
                toast(R.string.recording_play_failed)
                return
            }
        }
        playingFile = recording.file
        userSeeking = false
        adapter.notifyDataSetChanged()
        trackProgress()
    }

    private fun trackProgress() {
        handler.removeCallbacksAndMessages(null)
        val tick = object : Runnable {
            override fun run() {
                if (player?.isPlaying != true) return
                // Chỉ cập nhật đúng dòng đang phát, không dựng lại cả danh sách để không cản thao tác kéo
                if (!userSeeking) updatePlayingRow()
                handler.postDelayed(this, 250)
            }
        }
        handler.post(tick)
    }

    /** Cập nhật thanh tua và thời gian của dòng đang phát đang hiển thị. */
    private fun updatePlayingRow() {
        val position = adapter.items.indexOfFirst { it.file == playingFile }
        if (position < 0) return
        val row = list.getChildAt(position - list.firstVisiblePosition) ?: return
        val recording = adapter.items[position]
        val current = player?.currentPosition ?: 0
        row.findViewById<SeekBar>(R.id.recordingProgress).progress = current
        row.findViewById<TextView>(R.id.recordingDuration).text = progressText(current.toLong(), recording.durationMs)
    }

    private fun stopPlayback() {
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        playingFile = null
        userSeeking = false
        adapter.notifyDataSetChanged()
    }

    // --- Menu ---

    private fun showMenu(anchor: View, recording: Recording) {
        PopupMenu(this, anchor).apply {
            menu.add(R.string.note_share).setOnMenuItemClickListener { share(recording); true }
            menu.add(R.string.note_delete).setOnMenuItemClickListener {
                dialog = AlertDialog.Builder(this@RecordingsActivity)
                    .setMessage(R.string.recording_delete_confirm)
                    .setPositiveButton(R.string.note_delete) { _, _ -> delete(recording) }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
                true
            }
        }.show()
    }

    private fun share(recording: Recording) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", recording.file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("audio/mp4")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(Intent.createChooser(send, null))
        } catch (e: ActivityNotFoundException) {
            toast(R.string.recording_no_share_app)
        }
    }

    private fun delete(recording: Recording) {
        if (playingFile == recording.file) stopPlayback()
        recording.file.delete()
        reload()
    }

    private fun toast(messageId: Int) =
        android.widget.Toast.makeText(this, messageId, android.widget.Toast.LENGTH_LONG).show()

    private inner class RecordingsAdapter : BaseAdapter() {
        var items = emptyList<Recording>()
            set(value) {
                field = value
                notifyDataSetChanged()
            }

        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: layoutInflater.inflate(R.layout.item_recording, parent, false)
            val recording = items[position]
            val playing = playingFile == recording.file
            view.findViewById<TextView>(R.id.recordingName).text =
                SimpleDateFormat("HH:mm dd/MM/yyyy", Locale.getDefault()).format(recording.createdAt)
            view.findViewById<TextView>(R.id.recordingPlayIcon).text = if (playing) "⏸" else "▶"
            val duration = view.findViewById<TextView>(R.id.recordingDuration)
            val bar = view.findViewById<SeekBar>(R.id.recordingProgress)
            bar.visibility = if (playing) View.VISIBLE else View.GONE
            if (playing) {
                val current = player?.currentPosition ?: 0
                bar.max = (recording.durationMs.takeIf { it > 0 } ?: player?.duration?.toLong() ?: 1L).toInt()
                bar.progress = current
                bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                        if (fromUser) duration.text = progressText(value.toLong(), recording.durationMs)
                    }

                    override fun onStartTrackingTouch(bar: SeekBar) {
                        userSeeking = true
                    }

                    override fun onStopTrackingTouch(bar: SeekBar) {
                        player?.seekTo(bar.progress)
                        userSeeking = false
                    }
                })
                duration.text = progressText(current.toLong(), recording.durationMs)
            } else {
                bar.setOnSeekBarChangeListener(null)
                duration.text = formatDuration(recording.durationMs)
            }
            return view
        }
    }

    private companion object {
        fun formatDuration(ms: Long): String {
            val totalSeconds = TimeUnit.MILLISECONDS.toSeconds(ms.coerceAtLeast(0))
            return String.format(Locale.getDefault(), "%d:%02d", totalSeconds / 60, totalSeconds % 60)
        }

        /** Dạng "0:05 / 0:21" khi đang phát. */
        fun progressText(currentMs: Long, totalMs: Long): String =
            "${formatDuration(currentMs)} / ${formatDuration(totalMs)}"
    }
}
