package com.jayveerraj.messages.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Messages kept outside the system store: deleted ones for 30 days (the recycle bin) and blocked
 * ones, so a message blocked by mistake can still be read and put back. Only SMS text is kept.
 */
class HeldStore(context: Context) : SQLiteOpenHelper(context.applicationContext, "held.db", null, 1) {
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE held (
                _id INTEGER PRIMARY KEY AUTOINCREMENT,
                kind TEXT NOT NULL,
                address TEXT NOT NULL,
                body TEXT NOT NULL,
                date INTEGER NOT NULL,
                type INTEGER NOT NULL,
                sub_id INTEGER NOT NULL,
                reason TEXT,
                held_at INTEGER NOT NULL
            )""",
        )
        db.execSQL("CREATE INDEX held_kind ON held(kind, held_at)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun add(kind: HeldKind, address: String, body: String, date: Long, type: Int, subId: Int, reason: String?) {
        writableDatabase.insert("held", null, ContentValues().apply {
            put("kind", kind.name)
            put("address", address)
            put("body", body)
            put("date", date)
            put("type", type)
            put("sub_id", subId)
            put("reason", reason)
            put("held_at", System.currentTimeMillis())
        })
        _version.value++
    }

    fun list(kind: HeldKind): List<HeldMessage> {
        val list = mutableListOf<HeldMessage>()
        readableDatabase.query("held", null, "kind = ?", arrayOf(kind.name), null, null, "held_at DESC").use { c ->
            while (c.moveToNext()) {
                list += HeldMessage(
                    id = c.getLong(c.getColumnIndexOrThrow("_id")),
                    kind = kind,
                    address = c.getString(c.getColumnIndexOrThrow("address")),
                    body = c.getString(c.getColumnIndexOrThrow("body")),
                    date = c.getLong(c.getColumnIndexOrThrow("date")),
                    type = c.getInt(c.getColumnIndexOrThrow("type")),
                    subId = c.getInt(c.getColumnIndexOrThrow("sub_id")),
                    reason = c.getString(c.getColumnIndexOrThrow("reason")),
                    heldAt = c.getLong(c.getColumnIndexOrThrow("held_at")),
                )
            }
        }
        return list
    }

    fun count(kind: HeldKind): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM held WHERE kind = ?", arrayOf(kind.name)).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun remove(id: Long) {
        writableDatabase.delete("held", "_id = ?", arrayOf(id.toString()))
        _version.value++
    }

    fun clear(kind: HeldKind) {
        writableDatabase.delete("held", "kind = ?", arrayOf(kind.name))
        _version.value++
    }

    /** Forgets what has been held longer than [maxAgeMs]. */
    fun purge(maxAgeMs: Long = KEEP_MS) {
        val removed = writableDatabase.delete("held", "held_at < ?", arrayOf((System.currentTimeMillis() - maxAgeMs).toString()))
        if (removed > 0) _version.value++
    }

    companion object {
        const val KEEP_MS = 30L * 24 * 60 * 60 * 1000
    }
}
