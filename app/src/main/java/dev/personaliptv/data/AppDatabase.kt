package dev.personaliptv.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject

class AppDatabase(context: Context) : SQLiteOpenHelper(context, "personal_iptv.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE channels(id TEXT PRIMARY KEY, name TEXT NOT NULL, grp TEXT NOT NULL, tvg_id TEXT NOT NULL, logo TEXT NOT NULL, url TEXT NOT NULL, headers TEXT NOT NULL, favorite INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE INDEX channels_group ON channels(grp, name)")
        db.execSQL("CREATE TABLE recordings(id TEXT PRIMARY KEY, channel_name TEXT NOT NULL, started_at INTEGER NOT NULL, ended_at INTEGER, bytes INTEGER NOT NULL, status TEXT NOT NULL, tree_uri TEXT NOT NULL, folder_uri TEXT NOT NULL, error TEXT)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun replaceChannels(channels: List<Channel>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("CREATE TEMP TABLE old_favorites AS SELECT id FROM channels WHERE favorite=1")
            db.delete("channels", null, null)
            val statement = db.compileStatement("INSERT INTO channels(id,name,grp,tvg_id,logo,url,headers,favorite) VALUES(?,?,?,?,?,?,?,EXISTS(SELECT 1 FROM old_favorites WHERE id=?))")
            for (channel in channels) {
                statement.clearBindings()
                statement.bindString(1, channel.id)
                statement.bindString(2, channel.name)
                statement.bindString(3, channel.group)
                statement.bindString(4, channel.tvgId)
                statement.bindString(5, channel.logo)
                statement.bindString(6, channel.url)
                statement.bindString(7, JSONObject(channel.headers).toString())
                statement.bindString(8, channel.id)
                statement.executeInsert()
            }
            db.execSQL("DROP TABLE old_favorites")
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun channels(favoritesOnly: Boolean = false): List<Channel> {
        val result = ArrayList<Channel>()
        val where = if (favoritesOnly) "WHERE favorite=1" else ""
        readableDatabase.rawQuery(
            "SELECT id,name,grp,tvg_id,logo,url,headers,favorite FROM channels $where ORDER BY grp COLLATE NOCASE,name COLLATE NOCASE",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val json = JSONObject(cursor.getString(6))
                val headers = json.keys().asSequence().associateWith { json.getString(it) }
                result += Channel(cursor.getString(0), cursor.getString(1), cursor.getString(2),
                    cursor.getString(3), cursor.getString(4), cursor.getString(5), headers, cursor.getInt(7) != 0)
            }
        }
        return result
    }

    fun favorite(id: String, value: Boolean) {
        val cv = ContentValues().apply { put("favorite", if (value) 1 else 0) }
        writableDatabase.update("channels", cv, "id=?", arrayOf(id))
    }

    fun addRecording(recording: Recording) = saveRecording(recording)

    fun saveRecording(recording: Recording) {
        val cv = ContentValues().apply {
            put("id", recording.id); put("channel_name", recording.channelName)
            put("started_at", recording.startedAt); put("ended_at", recording.endedAt)
            put("bytes", recording.bytes); put("status", recording.status)
            put("tree_uri", recording.treeUri); put("folder_uri", recording.folderUri)
            put("error", recording.error)
        }
        writableDatabase.insertWithOnConflict("recordings", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun recordings(): List<Recording> {
        val result = ArrayList<Recording>()
        readableDatabase.rawQuery("SELECT id,channel_name,started_at,ended_at,bytes,status,tree_uri,folder_uri,error FROM recordings ORDER BY started_at DESC", null).use { c ->
            while (c.moveToNext()) result += Recording(c.getString(0), c.getString(1), c.getLong(2),
                if (c.isNull(3)) null else c.getLong(3), c.getLong(4), c.getString(5), c.getString(6), c.getString(7), c.getString(8))
        }
        return result
    }

    fun recording(id: String) = recordings().firstOrNull { it.id == id }
    fun deleteRecording(id: String) { writableDatabase.delete("recordings", "id=?", arrayOf(id)) }

    fun reconcile() {
        val db = writableDatabase
        db.execSQL("UPDATE recordings SET status='PARTIAL', ended_at=strftime('%s','now')*1000, error='Interrupted' WHERE status='RECORDING'")
    }
}
