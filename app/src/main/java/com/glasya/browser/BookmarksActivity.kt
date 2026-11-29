package com.glasya.browser

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.glasya.browser.databinding.ActivityListBinding

/**
 * Yer imleri: ekle (ana ekrandaki yıldızla), listele, düzenle, sil,
 * dokununca aç. Veriler SQLite'da kalıcıdır.
 */
class BookmarksActivity : AppCompatActivity() {

    private lateinit var binding: ActivityListBinding
    private lateinit var db: BrowserDatabase
    private var entries: List<BrowserDatabase.Entry> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        db = BrowserDatabase(this)
        binding.listTitle.text = getString(R.string.bookmarks_title)
        binding.btnClearAll.visibility = View.GONE
        refresh()

        binding.listView.onItemClickListener =
            AdapterView.OnItemClickListener { _, _, position, _ ->
                val intent = Intent()
                intent.putExtra(MainActivity.EXTRA_OPEN_URL, entries[position].url)
                setResult(Activity.RESULT_OK, intent)
                finish()
            }
        binding.listView.onItemLongClickListener =
            AdapterView.OnItemLongClickListener { _, _, position, _ ->
                showEntryMenu(entries[position])
                true
            }
    }

    private fun refresh() {
        entries = db.getBookmarks()
        binding.listView.adapter = EntryAdapter(entries)
        binding.emptyView.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        binding.emptyView.text = getString(R.string.no_bookmarks)
    }

    private fun showEntryMenu(entry: BrowserDatabase.Entry) {
        val options = arrayOf(
            getString(R.string.open),
            getString(R.string.edit),
            getString(R.string.delete)
        )
        AlertDialog.Builder(this)
            .setTitle(entry.title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        val intent = Intent()
                        intent.putExtra(MainActivity.EXTRA_OPEN_URL, entry.url)
                        setResult(Activity.RESULT_OK, intent)
                        finish()
                    }
                    1 -> showEditDialog(entry)
                    2 -> {
                        db.deleteBookmark(entry.id)
                        refresh()
                    }
                }
            }
            .show()
    }

    private fun showEditDialog(entry: BrowserDatabase.Entry) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_edit, null)
        val titleInput = view.findViewById<EditText>(R.id.editTitle)
        val urlInput = view.findViewById<EditText>(R.id.editUrl)
        titleInput.setText(entry.title)
        urlInput.setText(entry.url)
        AlertDialog.Builder(this)
            .setTitle(R.string.edit_bookmark)
            .setView(view)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val title = titleInput.text.toString().trim()
                var url = urlInput.text.toString().trim()
                if (title.isEmpty() || url.isEmpty()) return@setPositiveButton
                if (!url.startsWith("http://") && !url.startsWith("https://")) {
                    url = "https://$url"
                }
                db.updateBookmark(entry.id, title, url)
                refresh()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** İki satırlı satır: başlık + URL (programatik, ek layout gerektirmez). */
    private inner class EntryAdapter(
        private val items: List<BrowserDatabase.Entry>
    ) : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = items[position].id
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView ?: LayoutInflater.from(this@BookmarksActivity)
                .inflate(android.R.layout.simple_list_item_2, parent, false)
            val item = items[position]
            row.findViewById<TextView>(android.R.id.text1).text = item.title
            row.findViewById<TextView>(android.R.id.text2).text = item.url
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
