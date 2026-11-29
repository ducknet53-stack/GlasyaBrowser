package com.glasya.browser

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * GLASYA BrowSer — yerel veri deposu (SQLiteOpenHelper).
 *
 * Room kullanılmaz: Room 2.6+ minSdk 19 ister, bu proje minSdk 16
 * (Galaxy S3, Android 4.1) hedefler. SQLiteOpenHelper API 1'den beri
 * vardır ve API 16'da sorunsuz çalışır.
 *
 * Tablolar: bookmarks, history, shortcuts, downloads.
 * Gizli sekme ziyaretleri buraya ASLA yazılmaz.
 */
class BrowserDatabase(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        const val DATABASE_NAME = "glasya_browser.db"
        const val DATABASE_VERSION = 1
        const val MAX_HISTORY = 500
        const val MAX_RECENT = 5
    }

    data class Entry(val id: Long, val title: String, val url: String)
    data class HistoryEntry(val id: Long, val title: String, val url: String, val visitedAt: Long)
    data class DownloadEntry(
        val id: Long,
        val url: String,
        val fileName: String,
        val downloadId: Long,
        val filePath: String,
        val createdAt: Long
    )

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE bookmarks (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "title TEXT NOT NULL," +
                "url TEXT NOT NULL," +
                "created_at INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE history (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "title TEXT NOT NULL," +
                "url TEXT NOT NULL," +
                "visited_at INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE shortcuts (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "title TEXT NOT NULL," +
                "url TEXT NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE downloads (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "url TEXT NOT NULL," +
                "file_name TEXT NOT NULL," +
                "download_id INTEGER NOT NULL," +
                "file_path TEXT NOT NULL," +
                "created_at INTEGER NOT NULL)"
        )
        // Varsayılan kısayollar (ilk kurulum).
        insertShortcut(db, "Google", "https://www.google.com")
        insertShortcut(db, "YouTube", "https://www.youtube.com")
        insertShortcut(db, "Vikipedi", "https://tr.wikipedia.org")
        insertShortcut(db, "GitHub", "https://github.com")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v1: yükseltme yok.
    }

    // ---------- Yer imleri ----------

    fun addBookmark(title: String, url: String): Long {
        val values = ContentValues()
        values.put("title", title)
        values.put("url", url)
        values.put("created_at", System.currentTimeMillis())
        return writableDatabase.insert("bookmarks", null, values)
    }

    fun isBookmarked(url: String): Boolean {
        val cursor = readableDatabase.query(
            "bookmarks", arrayOf("id"), "url = ?",
            arrayOf(url), null, null, null
        )
        val found = cursor.count > 0
        cursor.close()
        return found
    }

    fun removeBookmarkByUrl(url: String) {
        writableDatabase.delete("bookmarks", "url = ?", arrayOf(url))
    }

    fun getBookmarks(): List<Entry> {
        val out = ArrayList<Entry>()
        val cursor = readableDatabase.query(
            "bookmarks", arrayOf("id", "title", "url"),
            null, null, null, null, "created_at DESC"
        )
        while (cursor.moveToNext()) {
            out.add(Entry(cursor.getLong(0), cursor.getString(1), cursor.getString(2)))
        }
        cursor.close()
        return out
    }

    fun updateBookmark(id: Long, title: String, url: String) {
        val values = ContentValues()
        values.put("title", title)
        values.put("url", url)
        writableDatabase.update("bookmarks", values, "id = ?", arrayOf(id.toString()))
    }

    fun deleteBookmark(id: Long) {
        writableDatabase.delete("bookmarks", "id = ?", arrayOf(id.toString()))
    }

    // ---------- Geçmiş ----------

    fun addHistory(title: String, url: String) {
        if (url.isEmpty()) return
        val db = writableDatabase
        // Aynı URL üst üste kaydolmasın: önce eski kaydı sil.
        db.delete("history", "url = ?", arrayOf(url))
        val values = ContentValues()
        values.put("title", if (title.isEmpty()) url else title)
        values.put("url", url)
        values.put("visited_at", System.currentTimeMillis())
        db.insert("history", null, values)
        // 500 kaydı aşan en eskileri sil.
        db.execSQL(
            "DELETE FROM history WHERE id NOT IN " +
                "(SELECT id FROM history ORDER BY visited_at DESC LIMIT " + MAX_HISTORY + ")"
        )
    }

    fun getHistory(): List<HistoryEntry> = queryHistory(null)

    fun searchHistory(query: String): List<HistoryEntry> {
        if (query.trim().isEmpty()) return getHistory()
        return queryHistory(query.trim())
    }

    private fun queryHistory(query: String?): List<HistoryEntry> {
        val out = ArrayList<HistoryEntry>()
        val cursor: Cursor = if (query == null) {
            readableDatabase.query(
                "history", arrayOf("id", "title", "url", "visited_at"),
                null, null, null, null, "visited_at DESC"
            )
        } else {
            readableDatabase.query(
                "history", arrayOf("id", "title", "url", "visited_at"),
                "title LIKE ? OR url LIKE ?",
                arrayOf("%$query%", "%$query%"), null, null, "visited_at DESC"
            )
        }
        while (cursor.moveToNext()) {
            out.add(
                HistoryEntry(
                    cursor.getLong(0), cursor.getString(1),
                    cursor.getString(2), cursor.getLong(3)
                )
            )
        }
        cursor.close()
        return out
    }

    fun getRecent(limit: Int = MAX_RECENT): List<HistoryEntry> {
        val out = ArrayList<HistoryEntry>()
        val cursor = readableDatabase.query(
            "history", arrayOf("id", "title", "url", "visited_at"),
            null, null, null, null, "visited_at DESC", limit.toString()
        )
        while (cursor.moveToNext()) {
            out.add(
                HistoryEntry(
                    cursor.getLong(0), cursor.getString(1),
                    cursor.getString(2), cursor.getLong(3)
                )
            )
        }
        cursor.close()
        return out
    }

    fun deleteHistory(id: Long) {
        writableDatabase.delete("history", "id = ?", arrayOf(id.toString()))
    }

    fun clearHistory() {
        writableDatabase.delete("history", null, null)
    }

    // ---------- Kısayollar ----------

    private fun insertShortcut(db: SQLiteDatabase, title: String, url: String) {
        val values = ContentValues()
        values.put("title", title)
        values.put("url", url)
        db.insert("shortcuts", null, values)
    }

    fun addShortcut(title: String, url: String): Long {
        val values = ContentValues()
        values.put("title", title)
        values.put("url", url)
        return writableDatabase.insert("shortcuts", null, values)
    }

    fun getShortcuts(): List<Entry> {
        val out = ArrayList<Entry>()
        val cursor = readableDatabase.query(
            "shortcuts", arrayOf("id", "title", "url"),
            null, null, null, null, "id ASC"
        )
        while (cursor.moveToNext()) {
            out.add(Entry(cursor.getLong(0), cursor.getString(1), cursor.getString(2)))
        }
        cursor.close()
        return out
    }

    fun updateShortcut(id: Long, title: String, url: String) {
        val values = ContentValues()
        values.put("title", title)
        values.put("url", url)
        writableDatabase.update("shortcuts", values, "id = ?", arrayOf(id.toString()))
    }

    fun deleteShortcut(id: Long) {
        writableDatabase.delete("shortcuts", "id = ?", arrayOf(id.toString()))
    }

    // ---------- İndirmeler ----------

    fun addDownload(url: String, fileName: String, downloadId: Long, filePath: String): Long {
        val values = ContentValues()
        values.put("url", url)
        values.put("file_name", fileName)
        values.put("download_id", downloadId)
        values.put("file_path", filePath)
        values.put("created_at", System.currentTimeMillis())
        return writableDatabase.insert("downloads", null, values)
    }

    fun getDownloads(): List<DownloadEntry> {
        val out = ArrayList<DownloadEntry>()
        val cursor = readableDatabase.query(
            "downloads",
            arrayOf("id", "url", "file_name", "download_id", "file_path", "created_at"),
            null, null, null, null, "created_at DESC"
        )
        while (cursor.moveToNext()) {
            out.add(
                DownloadEntry(
                    cursor.getLong(0), cursor.getString(1), cursor.getString(2),
                    cursor.getLong(3), cursor.getString(4), cursor.getLong(5)
                )
            )
        }
        cursor.close()
        return out
    }

    fun deleteDownload(id: Long) {
        writableDatabase.delete("downloads", "id = ?", arrayOf(id.toString()))
    }
}
