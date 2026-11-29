package com.glasya.browser

import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.glasya.browser.databinding.ActivityListBinding
import java.io.File

/**
 * İndirme yöneticisi: DownloadManager ile indirilen dosyaları listele,
 * durumunu göster, iptal et, aç, paylaş.
 *
 * Durum, DownloadManager'a her listelemede sorulur (API 11+ sorgu API'si).
 * Dosya açma API 24+ için FileProvider, altı için Uri.fromFile kullanır.
 */
class DownloadsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityListBinding
    private lateinit var db: BrowserDatabase
    private lateinit var downloadManager: DownloadManager
    private var entries: List<BrowserDatabase.DownloadEntry> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        db = BrowserDatabase(this)
        downloadManager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        binding.listTitle.text = getString(R.string.downloads_title)
        binding.btnClearAll.visibility = View.GONE
        refresh()

        binding.listView.onItemClickListener =
            AdapterView.OnItemClickListener { _, _, position, _ ->
                openDownload(entries[position])
            }
        binding.listView.onItemLongClickListener =
            AdapterView.OnItemLongClickListener { _, _, position, _ ->
                showEntryMenu(entries[position])
                true
            }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        entries = db.getDownloads()
        binding.listView.adapter = DownloadAdapter(entries)
        binding.emptyView.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        binding.emptyView.text = getString(R.string.no_downloads)
    }

    /** DownloadManager'dan o indirmenin güncel durumu (API 11+). */
    private fun statusText(downloadId: Long, filePath: String): String {
        val file = File(filePath)
        val query = DownloadManager.Query().setFilterById(downloadId)
        var cursor: android.database.Cursor? = null
        try {
            cursor = downloadManager.query(query)
            if (cursor != null && cursor.moveToFirst()) {
                val statusIndex = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                val status = if (statusIndex >= 0) cursor.getInt(statusIndex) else -1
                return when (status) {
                    DownloadManager.STATUS_SUCCESSFUL ->
                        getString(R.string.download_done, formatSize(file.length()))
                    DownloadManager.STATUS_FAILED -> getString(R.string.download_failed_status)
                    DownloadManager.STATUS_PAUSED -> getString(R.string.download_paused)
                    DownloadManager.STATUS_PENDING -> getString(R.string.download_pending)
                    DownloadManager.STATUS_RUNNING -> getString(R.string.download_running)
                    else -> if (file.exists()) {
                        getString(R.string.download_done, formatSize(file.length()))
                    } else {
                        getString(R.string.download_unknown)
                    }
                }
            }
        } catch (ignored: Exception) {
        } finally {
            cursor?.close()
        }
        return if (file.exists()) {
            getString(R.string.download_done, formatSize(file.length()))
        } else {
            getString(R.string.download_unknown)
        }
    }

    private fun formatSize(bytes: Long): String {
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
            else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
        }
    }

    private fun openDownload(entry: BrowserDatabase.DownloadEntry) {
        val file = File(entry.filePath)
        if (!file.exists()) {
            Toast.makeText(this, R.string.download_file_missing, Toast.LENGTH_SHORT).show()
            return
        }
        val uri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            FileProvider.getUriForFile(
                this, "com.glasya.browser.fileprovider", file
            )
        } else {
            @Suppress("DEPRECATION")
            Uri.fromFile(file)
        }
        val intent = Intent(Intent.ACTION_VIEW)
        intent.setDataAndType(uri, guessMimeType(entry.fileName))
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_app_to_open, Toast.LENGTH_SHORT).show()
        }
    }

    private fun guessMimeType(fileName: String): String {
        return when {
            fileName.endsWith(".pdf", ignoreCase = true) -> "application/pdf"
            fileName.endsWith(".jpg", ignoreCase = true) ||
                fileName.endsWith(".jpeg", ignoreCase = true) -> "image/jpeg"
            fileName.endsWith(".png", ignoreCase = true) -> "image/png"
            fileName.endsWith(".mp3", ignoreCase = true) -> "audio/mpeg"
            fileName.endsWith(".mp4", ignoreCase = true) -> "video/mp4"
            fileName.endsWith(".zip", ignoreCase = true) -> "application/zip"
            fileName.endsWith(".apk", ignoreCase = true) ->
                "application/vnd.android.package-archive"
            fileName.endsWith(".txt", ignoreCase = true) -> "text/plain"
            fileName.endsWith(".html", ignoreCase = true) ||
                fileName.endsWith(".htm", ignoreCase = true) -> "text/html"
            else -> "*/*"
        }
    }

    private fun shareDownload(entry: BrowserDatabase.DownloadEntry) {
        val file = File(entry.filePath)
        if (!file.exists()) {
            Toast.makeText(this, R.string.download_file_missing, Toast.LENGTH_SHORT).show()
            return
        }
        val uri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            FileProvider.getUriForFile(
                this, "com.glasya.browser.fileprovider", file
            )
        } else {
            @Suppress("DEPRECATION")
            Uri.fromFile(file)
        }
        val intent = Intent(Intent.ACTION_SEND)
        intent.type = guessMimeType(entry.fileName)
        intent.putExtra(Intent.EXTRA_STREAM, uri)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(intent, getString(R.string.share_file)))
    }

    private fun showEntryMenu(entry: BrowserDatabase.DownloadEntry) {
        val options = arrayOf(
            getString(R.string.open),
            getString(R.string.share_file),
            getString(R.string.cancel_download),
            getString(R.string.delete_record)
        )
        AlertDialog.Builder(this)
            .setTitle(entry.fileName)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openDownload(entry)
                    1 -> shareDownload(entry)
                    2 -> {
                        try {
                            downloadManager.remove(entry.downloadId)
                        } catch (ignored: Exception) {
                        }
                        File(entry.filePath).delete()
                        db.deleteDownload(entry.id)
                        refresh()
                    }
                    3 -> {
                        db.deleteDownload(entry.id)
                        refresh()
                    }
                }
            }
            .show()
    }

    private inner class DownloadAdapter(
        private val items: List<BrowserDatabase.DownloadEntry>
    ) : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = items[position].id
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView ?: LayoutInflater.from(this@DownloadsActivity)
                .inflate(android.R.layout.simple_list_item_2, parent, false)
            val item = items[position]
            row.findViewById<TextView>(android.R.id.text1).text = item.fileName
            row.findViewById<TextView>(android.R.id.text2).text =
                statusText(item.downloadId, item.filePath)
            return row
        }
    }

    override fun onDestroy() {
        try {
            db.close()
        } catch (ignored: Exception) {
        }
        super.onDestroy()
    }
}
