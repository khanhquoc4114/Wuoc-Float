package com.example.wuocfloat

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** [remindAt] bằng 0 nghĩa là không nhắc. */
data class Note(val id: Long, val text: String, val pinned: Boolean, val remindAt: Long, val updatedAt: Long)

class NoteStore private constructor(context: Context) : SQLiteOpenHelper(context, "notes.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        // AUTOINCREMENT để không dùng lại id của ghi chú đã xóa (lịch nhắc và thông báo gắn theo id)
        db.execSQL(
            "CREATE TABLE notes (id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, " +
                "pinned INTEGER NOT NULL DEFAULT 0, remind_at INTEGER NOT NULL DEFAULT 0, updated_at INTEGER NOT NULL)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun all(): List<Note> = query(null)

    fun find(id: Long): Note? = query("id = $id").firstOrNull()

    fun withReminder(): List<Note> = query("remind_at > 0")

    fun add(text: String): Long = writableDatabase.insertOrThrow("notes", null, textValues(text))

    fun setText(id: Long, text: String) = update(id, textValues(text))

    fun setPinned(id: Long, pinned: Boolean) =
        update(id, ContentValues().apply { put("pinned", if (pinned) 1 else 0) })

    fun setReminder(id: Long, time: Long) = update(id, ContentValues().apply { put("remind_at", time) })

    fun delete(id: Long) {
        writableDatabase.delete("notes", "id = $id", null)
    }

    private fun textValues(text: String) = ContentValues().apply {
        put("text", text)
        put("updated_at", System.currentTimeMillis())
    }

    private fun update(id: Long, values: ContentValues) {
        writableDatabase.update("notes", values, "id = $id", null)
    }

    private fun query(where: String?): List<Note> = readableDatabase.query(
        "notes", arrayOf("id", "text", "pinned", "remind_at", "updated_at"),
        where, null, null, null, "pinned DESC, updated_at DESC"
    ).use { cursor -> generateSequence { if (cursor.moveToNext()) read(cursor) else null }.toList() }

    private fun read(c: Cursor) = Note(c.getLong(0), c.getString(1), c.getInt(2) != 0, c.getLong(3), c.getLong(4))

    companion object {
        @Volatile
        private var instance: NoteStore? = null

        fun get(context: Context): NoteStore = instance ?: synchronized(this) {
            instance ?: NoteStore(context.applicationContext).also { instance = it }
        }
    }
}
