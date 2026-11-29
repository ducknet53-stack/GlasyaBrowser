package com.glasya.browser

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.glasya.browser.databinding.ActivityListBinding
import java.text.DateFormat
import java.util.Date

/**
 * Geçmiş: ziyaretleri listele, ara, tek kayıt sil, tümünü temizle,
 * dokununca yeniden aç. Gizli sekme ziyaretleri buraya yazılmaz.
 */
class HistoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityListBinding
    private lateinit var db: BrowserDatabase
    private var entries: List<BrowserDatabase.HistoryEntry> = emptyList()
    private val dateFormat: DateFormat = DateFormat.getDateTimeInstance(
        DateFormat.MEDIUM, DateFormat.SHORT
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        db = BrowserDatabase(this)
        binding.listTitle.text = getString(R.string.history_title)
        binding.searchBox.visibility = View.VISIBLE
        binding.btnClearAll.visibility = View.VISIBLE
        binding.btnClearAll.text = getString(R.string.clear_all_history)
        refresh("")

        binding.searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                refresh(s.toString())
            }
            override fun afterTextChanged(s: Editable) {}
        })
        binding.listView.onItemClickListener =
            AdapterView.OnItemClickListener { _, _, position, _ ->
                val intent = Intent()
                intent.putExtra(MainActivity.EXTRA_OPEN_URL, entries[position].url)
                setResult(Activity.RESULT_OK, intent)
                finish()
            }
        binding.listView.onItemLongClickListener =
            AdapterView.OnItemLongClickListener { _, _, position, _ ->
                val entry = entries[position]
                AlertDialog.Builder(this)
                    .setTitle(entry.title)
                    .setItems(
                        arrayOf(getString(R.string.open), getString(R.string.delete))
                    ) { _, which ->
                        when (which) {
                            0 -> {
                                val intent = Intent()
                                intent.putExtra(MainActivity.EXTRA_OPEN_URL, entry.url)
                                setResult(Activity.RESULT_OK, intent)
                                finish()
                            }
                            1 -> {
                                db.deleteHistory(entry.id)
                                refresh(binding.searchBox.text.toString())
                            }
                        }
                    }
                    .show()
                true
            }
        binding.btnClearAll.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(R.string.clear_all_history)
                .setMessage(R.string.clear_history_confirm)
                .setPositiveButton(R.string.delete) { _, _ ->
                    db.clearHistory()
                    refresh("")
                    binding.searchBox.setText("")
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private fun refresh(query: String) {
        entries = db.searchHistory(query)
        binding.listView.adapter = HistoryAdapter(entries)
        binding.emptyView.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        binding.emptyView.text = getString(R.string.no_history)
    }

    private inner class HistoryAdapter(
        private val items: List<BrowserDatabase.HistoryEntry>
    ) : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = items[position].id
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView ?: LayoutInflater.from(this@HistoryActivity)
                .inflate(android.R.layout.simple_list_item_2, parent, false)
            val item = items[position]
            row.findViewById<TextView>(android.R.id.text1).text = item.title
            row.findViewById<TextView>(android.R.id.text2).text =
                item.url + "\n" + dateFormat.format(Date(item.visitedAt))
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
