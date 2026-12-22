package com.bacojaco.galleryscroll

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Decision(
    val kept: Boolean,
    val kind: Kind,
    val size: Long,
    /** True once Android has confirmed the move to the trash. */
    val trashed: Boolean = false,
)

/** Remembers what was kept and removed between sessions. */
class Decisions(context: Context) : SQLiteOpenHelper(context, "decisions.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) = db.execSQL(
        "CREATE TABLE decisions (id INTEGER PRIMARY KEY, kept INTEGER NOT NULL, " +
            "kind TEXT NOT NULL, size INTEGER NOT NULL, trashed INTEGER NOT NULL)"
    )

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = Unit

    fun all(): Map<Long, Decision> = buildMap {
        readableDatabase.rawQuery("SELECT id, kept, kind, size, trashed FROM decisions", null).use {
            while (it.moveToNext()) {
                put(it.getLong(0), Decision(it.getInt(1) == 1, Kind.valueOf(it.getString(2)), it.getLong(3), it.getInt(4) == 1))
            }
        }
    }

    /** Saves each decision; null forgets it. */
    fun save(changes: Map<Long, Decision?>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for ((id, decision) in changes) {
                if (decision == null) {
                    db.delete("decisions", "id = $id", null)
                } else {
                    db.insertWithOnConflict("decisions", null, ContentValues().apply {
                        put("id", id)
                        put("kept", decision.kept)
                        put("kind", decision.kind.name)
                        put("size", decision.size)
                        put("trashed", decision.trashed)
                    }, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
