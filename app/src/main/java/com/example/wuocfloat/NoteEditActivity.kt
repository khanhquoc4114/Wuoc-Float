package com.example.wuocfloat

import android.Manifest
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.Dialog
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import java.util.Calendar

/** Cửa sổ nhỏ hiện đè lên app đang dùng. Tự lưu khi đóng hoặc chuyển đi. */
class NoteEditActivity : ComponentActivity() {

    private val store by lazy { NoteStore.get(this) }
    private var noteId = 0L
    private var savedText = ""
    private var isChecklist = false
    private var isDeleted = false
    private var dialog: Dialog? = null

    private val editor by lazy { findViewById<EditText>(R.id.noteText) }
    private val items by lazy { findViewById<LinearLayout>(R.id.noteItems) }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        checkReminderCanShow()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_note_edit)
        val metrics = resources.displayMetrics
        window.setLayout(
            minOf((metrics.widthPixels * 0.94f).toInt(), (MAX_WIDTH_DP * metrics.density).toInt()),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )

        findViewById<View>(R.id.noteDoneBtn).setOnClickListener { finish() }
        findViewById<View>(R.id.noteAllBtn).setOnClickListener {
            startActivity(
                Intent(this, NotesActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
            finish()
        }
        findViewById<View>(R.id.noteRemindBtn).setOnClickListener { chooseReminder() }
        findViewById<View>(R.id.noteReminderLabel).setOnClickListener { chooseReminder() }
        findViewById<View>(R.id.noteMoreBtn).setOnClickListener { showMenu(it) }
        findViewById<View>(R.id.noteAddItemBtn).setOnClickListener { addItem(NoteText.Item("", false), focus = true) }

        if (savedInstanceState == null) {
            open(intent)
        } else {
            noteId = savedInstanceState.getLong(STATE_ID)
            savedText = store.find(noteId)?.text.orEmpty()
            show(savedInstanceState.getString(STATE_TEXT).orEmpty(), savedInstanceState.getBoolean(STATE_CHECKLIST))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Nội dung đang soạn đã được lưu ở onPause
        setIntent(intent)
        dialog?.dismiss()
        open(intent)
    }

    override fun onResume() {
        super.onResume()
        showReminder()
    }

    override fun onPause() {
        super.onPause()
        save()
        // Ghi chú bị xóa hết chữ thì bỏ luôn
        if (isFinishing && noteId != 0L && !isDeleted && currentText().isBlank()) {
            NoteReminder.deleteNote(this, noteId)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(STATE_ID, noteId)
        outState.putString(STATE_TEXT, currentText())
        outState.putBoolean(STATE_CHECKLIST, isChecklist)
    }

    override fun onDestroy() {
        dialog?.dismiss()
        super.onDestroy()
    }

    private fun open(intent: Intent) {
        val note = store.find(intent.getLongExtra(EXTRA_ID, 0))
        noteId = note?.id ?: 0
        savedText = note?.text.orEmpty()
        isDeleted = false
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                if (note == null) WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                else WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
        )
        show(savedText, NoteText.isChecklist(savedText))
        showReminder()
    }

    private fun show(text: String, asChecklist: Boolean) {
        isChecklist = asChecklist
        editor.visibility = if (asChecklist) View.GONE else View.VISIBLE
        items.visibility = if (asChecklist) View.VISIBLE else View.GONE
        findViewById<View>(R.id.noteAddItemBtn).visibility = items.visibility
        items.removeAllViews()
        if (asChecklist) {
            NoteText.toItems(text).forEach { addItem(it, focus = false) }
            if (items.childCount == 0) addItem(NoteText.Item("", false), focus = true)
        } else {
            editor.setText(text)
            editor.setSelection(editor.length())
            editor.requestFocus()
        }
    }

    private fun currentText(): String {
        if (!isChecklist) return editor.text.toString()
        return NoteText.fromItems((0 until items.childCount).map { index ->
            val row = items.getChildAt(index)
            NoteText.Item(
                row.findViewById<EditText>(R.id.itemText).text.toString(),
                row.findViewById<CheckBox>(R.id.itemDone).isChecked
            )
        })
    }

    private fun save() {
        val text = currentText()
        if (isDeleted || text == savedText) return
        if (noteId != 0L) {
            store.setText(noteId, text)
        } else if (text.isNotBlank()) {
            noteId = store.add(text)
        }
        savedText = text
    }

    // --- Danh sách việc ---

    private fun addItem(item: NoteText.Item, focus: Boolean, index: Int = items.childCount) {
        val row = layoutInflater.inflate(R.layout.item_note_task, items, false)
        val done = row.findViewById<CheckBox>(R.id.itemDone)
        val text = row.findViewById<EditText>(R.id.itemText)
        done.isChecked = item.done
        text.setText(item.text)
        // Enter để thêm việc tiếp theo, xóa lùi ở dòng trống để bỏ dòng
        text.setOnEditorActionListener { _, action, event ->
            val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER
            if (enter && event?.action != KeyEvent.ACTION_DOWN) return@setOnEditorActionListener true
            if (action != EditorInfo.IME_ACTION_NEXT && !enter) return@setOnEditorActionListener false
            addItem(NoteText.Item("", false), focus = true, index = items.indexOfChild(row) + 1)
            true
        }
        text.setOnKeyListener { _, key, event ->
            val remove = key == KeyEvent.KEYCODE_DEL && event.action == KeyEvent.ACTION_DOWN &&
                text.length() == 0 && items.childCount > 1
            if (remove) {
                val position = items.indexOfChild(row)
                items.removeView(row)
                items.getChildAt(maxOf(position - 1, 0)).findViewById<EditText>(R.id.itemText).apply {
                    requestFocus()
                    setSelection(length())
                }
            }
            remove
        }
        items.addView(row, index)
        if (focus) text.requestFocus()
    }

    // --- Menu ---

    private fun showMenu(anchor: View) {
        save()
        val text = currentText()
        val pinned = store.find(noteId)?.pinned == true
        val hasText = text.isNotBlank()
        PopupMenu(this, anchor).apply {
            menu.add(if (isChecklist) R.string.note_to_text else R.string.note_to_checklist).setOnMenuItemClickListener {
                show(if (isChecklist) NoteText.toPlain(text) else text, !isChecklist)
                true
            }
            menu.add(if (pinned) R.string.note_unpin else R.string.note_pin).setEnabled(hasText)
                .setOnMenuItemClickListener { store.setPinned(noteId, !pinned); true }
            menu.add(R.string.note_copy).setEnabled(hasText).setOnMenuItemClickListener { copyNote(text); true }
            menu.add(R.string.note_share).setEnabled(hasText).setOnMenuItemClickListener { shareNote(text); true }
            menu.add(R.string.note_delete).setEnabled(noteId != 0L).setOnMenuItemClickListener {
                dialog = confirmDeleteNote {
                    isDeleted = true
                    NoteReminder.deleteNote(this@NoteEditActivity, noteId)
                    finish()
                }
                true
            }
        }.show()
    }

    // --- Nhắc giờ ---

    private fun showReminder() {
        val time = store.find(noteId)?.remindAt ?: 0
        findViewById<TextView>(R.id.noteReminderLabel).apply {
            visibility = if (time > 0) View.VISIBLE else View.GONE
            text = getString(R.string.note_remind_at, formatNoteTime(time))
        }
    }

    private fun chooseReminder() {
        if (currentText().isBlank()) {
            toast(R.string.note_remind_empty)
            return
        }
        save()
        val tomorrow = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 8)
            startOfMinute(0)
        }
        val choices = mutableListOf<Pair<Int, () -> Unit>>(
            R.string.note_remind_hour to { setReminder(System.currentTimeMillis() + 60 * 60 * 1000L) },
            R.string.note_remind_tomorrow to { setReminder(tomorrow.timeInMillis) },
            R.string.note_remind_pick to { pickDate() }
        )
        if ((store.find(noteId)?.remindAt ?: 0) > 0) choices += R.string.note_remind_off to {
            NoteReminder.set(this, noteId, 0)
            showReminder()
        }
        dialog = AlertDialog.Builder(this)
            .setTitle(R.string.note_remind)
            .setItems(choices.map { getString(it.first) }.toTypedArray()) { _, index -> choices[index].second() }
            .show()
    }

    private fun pickDate() {
        val time = Calendar.getInstance()
        dialog = DatePickerDialog(this, { _, year, month, day ->
            time.set(year, month, day)
            dialog = TimePickerDialog(this, { _, hour, minute ->
                time.set(Calendar.HOUR_OF_DAY, hour)
                time.startOfMinute(minute)
                if (time.timeInMillis > System.currentTimeMillis()) setReminder(time.timeInMillis)
                else toast(R.string.note_remind_past)
            }, time.get(Calendar.HOUR_OF_DAY), time.get(Calendar.MINUTE), true).apply { show() }
        }, time.get(Calendar.YEAR), time.get(Calendar.MONTH), time.get(Calendar.DAY_OF_MONTH)).apply {
            datePicker.minDate = System.currentTimeMillis()
            show()
        }
    }

    private fun Calendar.startOfMinute(minute: Int) {
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private fun setReminder(time: Long) {
        NoteReminder.set(this, noteId, time)
        showReminder()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsEnabled()) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            checkReminderCanShow()
        }
    }

    private fun notificationsEnabled() = getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    private fun checkReminderCanShow() {
        if (!notificationsEnabled()) {
            toast(R.string.note_remind_no_notifications)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !NoteReminder.canBeExact(this)) {
            dialog = AlertDialog.Builder(this)
                .setMessage(R.string.note_remind_inexact)
                .setPositiveButton(R.string.note_open_settings) { _, _ ->
                    try {
                        startActivity(
                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:$packageName".toUri())
                        )
                    } catch (e: ActivityNotFoundException) {
                        toast(R.string.battery_open_failed)
                    }
                }
                .setNegativeButton(R.string.note_later, null)
                .show()
        }
    }

    private fun toast(messageId: Int) {
        Toast.makeText(this, messageId, Toast.LENGTH_LONG).show()
    }

    companion object {
        private const val EXTRA_ID = "id"
        private const val STATE_ID = "id"
        private const val STATE_TEXT = "text"
        private const val STATE_CHECKLIST = "checklist"
        private const val MAX_WIDTH_DP = 520

        /** [id] bằng 0 để tạo ghi chú mới. */
        fun intent(context: Context, id: Long = 0): Intent = Intent(context, NoteEditActivity::class.java)
            .putExtra(EXTRA_ID, id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
