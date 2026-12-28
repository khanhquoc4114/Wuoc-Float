package com.example.wuocfloat

import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.widget.doAfterTextChanged

/** Danh sách ghi chú, ghi chú ghim nằm trên cùng. */
class NotesActivity : ComponentActivity() {

    private val store by lazy { NoteStore.get(this) }
    private val search by lazy { findViewById<EditText>(R.id.noteSearch) }
    private val adapter = NotesAdapter()
    private var allNotes = emptyList<Note>()
    private var dialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_notes)
        findViewById<View>(R.id.newNoteBtn).setOnClickListener { startActivity(NoteEditActivity.intent(this)) }
        findViewById<ListView>(R.id.noteList).apply {
            adapter = this@NotesActivity.adapter
            emptyView = this@NotesActivity.findViewById(R.id.notesEmpty)
            setOnItemClickListener { _, _, position, _ ->
                startActivity(NoteEditActivity.intent(this@NotesActivity, this@NotesActivity.adapter.notes[position].id))
            }
            setOnItemLongClickListener { _, view, position, _ ->
                showMenu(view, this@NotesActivity.adapter.notes[position])
                true
            }
        }
        search.doAfterTextChanged { filter() }
        // Phòng khi hệ thống đã hủy lịch nhắc, ví dụ do người dùng thu hồi quyền báo thức
        NoteReminder.scheduleAll(this)
    }

    // Không dùng onResume: ô ghi chú nhanh đè lên mà không làm màn hình này tạm dừng
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) reload()
    }

    override fun onDestroy() {
        dialog?.dismiss()
        super.onDestroy()
    }

    private fun reload() {
        allNotes = store.all()
        filter()
    }

    private fun filter() {
        val query = search.text.toString()
        adapter.notes = allNotes.filter { NoteText.matches(it.text, query) }
        findViewById<TextView>(R.id.notesEmpty)
            .setText(if (allNotes.isEmpty()) R.string.notes_empty else R.string.notes_not_found)
    }

    private fun showMenu(anchor: View, note: Note) {
        PopupMenu(this, anchor).apply {
            menu.add(if (note.pinned) R.string.note_unpin else R.string.note_pin).setOnMenuItemClickListener {
                store.setPinned(note.id, !note.pinned)
                reload()
                true
            }
            menu.add(R.string.note_copy).setOnMenuItemClickListener { copyNote(note.text); true }
            menu.add(R.string.note_share).setOnMenuItemClickListener { shareNote(note.text); true }
            menu.add(R.string.note_delete).setOnMenuItemClickListener {
                dialog = confirmDeleteNote {
                    NoteReminder.deleteNote(this@NotesActivity, note.id)
                    reload()
                }
                true
            }
        }.show()
    }

    private inner class NotesAdapter : BaseAdapter() {
        var notes = emptyList<Note>()
            set(value) {
                field = value
                notifyDataSetChanged()
            }

        override fun getCount() = notes.size
        override fun getItem(position: Int) = notes[position]
        override fun getItemId(position: Int) = notes[position].id

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: layoutInflater.inflate(R.layout.item_note, parent, false)
            val note = notes[position]
            view.findViewById<TextView>(R.id.noteContent).text = note.text
            view.findViewById<TextView>(R.id.noteInfo).text = listOfNotNull(
                getString(R.string.note_pinned).takeIf { note.pinned },
                getString(R.string.note_remind_at, formatNoteTime(note.remindAt)).takeIf { note.remindAt > 0 },
                getString(R.string.note_updated, formatNoteTime(note.updatedAt))
            ).joinToString(" · ")
            return view
        }
    }
}
