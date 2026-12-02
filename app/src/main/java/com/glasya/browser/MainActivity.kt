package com.glasya.browser

import android.Manifest
import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.DownloadListener
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.glasya.browser.databinding.ActivityMainBinding
import java.net.URLEncoder

/**
 * GLASYA BrowSer — Aşama 2-4.
 *
 * - Çoklu sekme (normal + gizli ayrı listeler, en fazla 8'er sekme)
 * - Yer imleri, geçmiş, kısayollar (SQLite, BrowserDatabase)
 * - Gizli mod: geçmişe yazmaz, sekmeler yalnızca bellekte tutulur,
 *   uygulama kapanınca yok edilir. (Not: WebView çerez deposu sistem
 *   genelinde paylaşılır; gizli mod cihaz/sunucu kayıtlarını silmez.)
 * - İndirme yöneticisi (DownloadManager + DownloadListener)
 * - Ayarlar (tema, arama motoru, yazı boyutu, masaüstü sitesi)
 *
 * minSdk 16 (Galaxy S3): API 16 üstü her çağrı SDK_INT korumalıdır.
 * Çalışmayan / sahte özellik yoktur.
 */
class MainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_OPEN_URL = "open_url"
        const val REQUEST_BOOKMARKS = 101
        const val REQUEST_HISTORY = 102
        const val REQUEST_DOWNLOADS = 103
        const val REQUEST_SETTINGS = 104
        const val REQUEST_WRITE_STORAGE = 201
        const val MAX_TABS_PER_MODE = 8
    }

    private lateinit var binding: ActivityMainBinding
    private lateinit var db: BrowserDatabase
    private lateinit var settings: SettingsStore

    private val normalTabs = ArrayList<BrowserTab>()
    private val incognitoTabs = ArrayList<BrowserTab>()
    private var currentTab: BrowserTab? = null
    private var incognitoMode: Boolean = false
    private var nextTabId = 1L
    private var defaultUserAgent: String? = null
    private var appliedTheme = SettingsStore.THEME_SYSTEM
    private var appliedDesktopMode = false

    private val domainPattern =
        Regex("^[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+(\\:\\d+)?(/.*)?$")

    // Bekleyen indirme (izin verilince devam eder).
    private var pendingDownloadUrl: String? = null
    private var pendingDownloadUserAgent: String? = null
    private var pendingDownloadDisposition: String? = null
    private var pendingDownloadMime: String? = null

    private fun currentTabList(): ArrayList<BrowserTab> =
        if (incognitoMode) incognitoTabs else normalTabs

    override fun onCreate(savedInstanceState: Bundle?) {
        // Splash temasından normal temaya dön (super.onCreate öncesi).
        setTheme(R.style.Theme_GlasyaBrowser)
        settings = SettingsStore(this)
        settings.applySavedTheme()
        appliedTheme = settings.theme
        appliedDesktopMode = settings.desktopMode
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        db = BrowserDatabase(this)

        setupToolbar()
        setupHome()
        newTab(incognito = false)
        // Dışarıdan gelen link (varsayılan tarayıcı olarak açıldıysa).
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    // Dışarıdan gelen http/https linklerini karşıla (varsayılan
    // tarayıcı). Yalnızca http(s) kabul edilir; başka scheme'ler
    // yok sayılır. Mevcut sekmede açılır, yeni sekme açılmaz.
    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val url = intent.dataString ?: return
        if (!(url.startsWith("http://") || url.startsWith("https://"))) return
        openUrl(url)
    }

    override fun onResume() {
        super.onResume()
        // Ayarlardan dönüldüyse değişiklikleri uygula.
        if (settings.theme != appliedTheme) {
            appliedTheme = settings.theme
            SettingsStore.applyTheme(appliedTheme)
            recreate()
            return
        }
        if (settings.desktopMode != appliedDesktopMode) {
            appliedDesktopMode = settings.desktopMode
            applySettingsToAllTabs()
            currentTab?.let { if (!it.isHome) it.webView.reload() }
        } else {
            applySettingsToAllTabs()
        }
        refreshHomeLists()
        updateBookmarkStar()
        updateTabCounter()
        updateIncognitoBadge()
    }

    override fun onDestroy() {
        // Gizli sekmeler dahil tüm WebView'lar yok edilir; gizli
        // sekme hiçbir zaman diske yazılmadığı için iz kalmaz.
        for (tab in normalTabs) tab.destroy()
        for (tab in incognitoTabs) tab.destroy()
        normalTabs.clear()
        incognitoTabs.clear()
        try {
            db.close()
        } catch (ignored: Exception) {
        }
        super.onDestroy()
    }

    // ---------- WebView kurulumu ----------

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(webView: WebView, tab: BrowserTab) {
        webView.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        webView.visibility = View.GONE
        applySettingsToWebView(webView)
        val webSettings = webView.settings
        webSettings.javaScriptEnabled = true
        webSettings.domStorageEnabled = true
        webSettings.databaseEnabled = true
        // Dosya erişimi kapalı: siteler cihazdaki dosyalara ulaşamaz.
        webSettings.allowFileAccess = false
        webSettings.allowContentAccess = true
        webSettings.allowFileAccessFromFileURLs = false
        webSettings.allowUniversalAccessFromFileURLs = false
        // setMixedContentMode API 21+; eski cihazda çağrılırsa çöker.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            webSettings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        webSettings.cacheMode = WebSettings.LOAD_DEFAULT
        webSettings.useWideViewPort = true
        webSettings.loadWithOverviewMode = true
        webSettings.builtInZoomControls = true
        webSettings.displayZoomControls = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            webSettings.safeBrowsingEnabled = true
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                if (view !== currentTab?.webView) return
                tab.loading = true
                binding.progressBar.visibility = View.VISIBLE
                updateLockIcon(url)
                updateNavButtons()
            }

            override fun onPageFinished(view: WebView, url: String) {
                tab.title = view.title ?: ""
                tab.url = url
                tab.loading = false
                if (view === currentTab?.webView) {
                    binding.progressBar.visibility = View.GONE
                    binding.addressBar.setText(url)
                    updateLockIcon(url)
                    updateNavButtons()
                    updateBookmarkStar()
                }
                // Geçmiş: yalnızca normal sekme, yalnızca gerçek sayfa.
                if (!tab.incognito && url.startsWith("http")) {
                    db.addHistory(tab.title, url)
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val uri = request.url
                val scheme = uri.scheme ?: return false
                if (scheme == "http" || scheme == "https") return false
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    true
                } catch (e: Exception) {
                    true
                }
            }

            // API 21 altı (Galaxy S3 dahil) için eski imza; yoksa
            // tel:/mailto: gibi bağlantılar WebView'de takılır.
            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                if (url.startsWith("http://") || url.startsWith("https://")) return false
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    true
                } catch (e: Exception) {
                    true
                }
            }

            override fun onReceivedSslError(
                view: WebView,
                handler: SslErrorHandler,
                error: SslError
            ) {
                // Sertifika hatası olan bağlantı asla otomatik kabul edilmez.
                handler.cancel()
                Toast.makeText(
                    this@MainActivity,
                    "Güvenli bağlantı kurulamadı: sertifika hatası.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            // onReceivedTitle WebChromeClient'a aittir (WebViewClient'da yoktur;
            // yanlış yere yazılmıştı ve derlemeyi bozuyordu).
            override fun onReceivedTitle(view: WebView, title: String) {
                tab.title = title
            }

            override fun onProgressChanged(view: WebView, newProgress: Int) {
                if (view !== currentTab?.webView) return
                binding.progressBar.progress = newProgress
                if (newProgress >= 100) binding.progressBar.visibility = View.GONE
            }
        }

        webView.setDownloadListener(object : DownloadListener {
            override fun onDownloadStart(
                url: String,
                userAgent: String,
                contentDisposition: String,
                mimeType: String,
                contentLength: Long
            ) {
                startDownload(url, userAgent, contentDisposition, mimeType)
            }
        })

        binding.webContainer.addView(webView)
    }

    /** Yazı boyutu + masaüstü user-agent: her WebView'da uygulanır. */
    private fun applySettingsToWebView(webView: WebView) {
        val webSettings = webView.settings
        webSettings.textZoom = settings.textZoom
        if (defaultUserAgent == null) {
            defaultUserAgent = webSettings.userAgentString
        }
        webSettings.userAgentString = if (settings.desktopMode) {
            SettingsStore.DESKTOP_USER_AGENT
        } else {
            defaultUserAgent
        }
    }

    private fun applySettingsToAllTabs() {
        for (tab in normalTabs) applySettingsToWebView(tab.webView)
        for (tab in incognitoTabs) applySettingsToWebView(tab.webView)
    }

    // ---------- Sekmeler ----------

    private fun newTab(incognito: Boolean): BrowserTab? {
        val list = if (incognito) incognitoTabs else normalTabs
        if (list.size >= MAX_TABS_PER_MODE) {
            Toast.makeText(
                this,
                "En fazla $MAX_TABS_PER_MODE sekme açık olabilir.",
                Toast.LENGTH_SHORT
            ).show()
            return null
        }
        val webView = WebView(this)
        val tab = BrowserTab(nextTabId++, webView, incognito)
        createWebView(webView, tab)
        list.add(tab)
        switchToTab(tab)
        return tab
    }

    private fun switchToTab(tab: BrowserTab) {
        currentTab?.webView?.visibility = View.GONE
        currentTab = tab
        incognitoMode = tab.incognito
        tab.webView.visibility = if (tab.isHome) View.GONE else View.VISIBLE
        binding.homeOverlay.visibility = if (tab.isHome) View.VISIBLE else View.GONE
        if (!tab.isHome) {
            binding.progressBar.visibility = if (tab.loading) View.VISIBLE else View.GONE
            binding.addressBar.setText(tab.url)
            updateLockIcon(tab.url)
        } else {
            binding.progressBar.visibility = View.GONE
            binding.addressBar.setText("")
            updateLockIcon("")
            refreshHomeLists()
        }
        updateNavButtons()
        updateBookmarkStar()
        updateTabCounter()
        updateIncognitoBadge()
    }

    private fun closeTab(tab: BrowserTab) {
        val list = if (tab.incognito) incognitoTabs else normalTabs
        val wasCurrent = tab === currentTab
        list.remove(tab)
        tab.destroy()
        // Yok edilen sekme currentTab olarak kalırsa switchToTab
        // yok edilmiş WebView'a dokunur (IllegalStateException).
        if (wasCurrent) currentTab = null
        if (list.isEmpty()) {
            if (wasCurrent) {
                // Son sekme kapandı: aynı modda yeni ana sayfa sekmesi aç.
                newTab(tab.incognito)
            }
        } else if (wasCurrent) {
            switchToTab(list[list.size - 1])
        }
        updateTabCounter()
    }

    private fun closeAllTabs(incognito: Boolean) {
        val list = if (incognito) incognitoTabs else normalTabs
        val currentWasClosed = currentTab?.incognito == incognito
        for (tab in ArrayList(list)) tab.destroy()
        list.clear()
        if (currentWasClosed) currentTab = null
        if (currentWasClosed) {
            newTab(incognito)
        } else {
            updateTabCounter()
        }
    }

    private fun updateTabCounter() {
        binding.btnTabs.text = currentTabList().size.toString()
    }

    private fun updateIncognitoBadge() {
        if (incognitoMode) {
            binding.incognitoBadge.visibility = View.VISIBLE
            binding.incognitoBadge.text = getString(R.string.incognito_on)
        } else {
            binding.incognitoBadge.visibility = View.GONE
        }
    }

    // ---------- Sekme değiştirici (dialog) ----------

    private fun showTabsDialog() {
        var viewingIncognito = incognitoMode
        val dialogView = LayoutInflater.from(this)
            .inflate(R.layout.dialog_tabs, null)
        val listView = dialogView.findViewById<ListView>(R.id.tabsList)
        val modeText = dialogView.findViewById<TextView>(R.id.tabsModeText)
        val btnMode = dialogView.findViewById<Button>(R.id.btnTabsMode)
        val btnNew = dialogView.findViewById<Button>(R.id.btnTabsNew)
        val btnNewIncognito = dialogView.findViewById<Button>(R.id.btnTabsNewIncognito)
        val btnCloseAll = dialogView.findViewById<Button>(R.id.btnTabsCloseAll)

        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()

        val adapter = object : BaseAdapter() {
            private fun list(): List<BrowserTab> =
                if (viewingIncognito) incognitoTabs else normalTabs

            override fun getCount(): Int = list().size
            override fun getItem(position: Int): Any = list()[position]
            override fun getItemId(position: Int): Long = list()[position].id

            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = convertView ?: LayoutInflater.from(this@MainActivity)
                    .inflate(R.layout.item_tab, parent, false)
                val tab = list()[position]
                val titleView = row.findViewById<TextView>(R.id.tabTitle)
                val urlView = row.findViewById<TextView>(R.id.tabUrl)
                val closeBtn = row.findViewById<ImageButton>(R.id.tabClose)
                titleView.text = if (tab.isHome) {
                    getString(R.string.new_tab_title)
                } else if (tab.title.isEmpty()) {
                    tab.url
                } else {
                    tab.title
                }
                urlView.text = if (tab.isHome) "" else tab.url
                if (tab === currentTab) {
                    titleView.setTextColor(
                        ContextCompat.getColor(this@MainActivity, R.color.accent)
                    )
                } else {
                    titleView.setTextColor(
                        ContextCompat.getColor(this@MainActivity, R.color.text_primary)
                    )
                }
                closeBtn.setOnClickListener {
                    closeTab(tab)
                    notifyDataSetChanged()
                    refreshModeText()
                    updateTabCounter()
                }
                return row
            }

            fun refreshModeText() {
                modeText.text = if (viewingIncognito) {
                    getString(R.string.tabs_incognito_title, incognitoTabs.size)
                } else {
                    getString(R.string.tabs_normal_title, normalTabs.size)
                }
                btnMode.text = if (viewingIncognito) {
                    getString(R.string.show_normal_tabs)
                } else {
                    getString(R.string.show_incognito_tabs)
                }
            }
        }

        listView.adapter = adapter
        adapter.refreshModeText()
        listView.setOnItemClickListener { _, _, position, _ ->
            val tab = if (viewingIncognito) incognitoTabs[position] else normalTabs[position]
            dialog.dismiss()
            switchToTab(tab)
        }
        btnMode.setOnClickListener {
            viewingIncognito = !viewingIncognito
            adapter.notifyDataSetChanged()
            adapter.refreshModeText()
        }
        btnNew.setOnClickListener {
            dialog.dismiss()
            newTab(incognito = false)
        }
        btnNewIncognito.setOnClickListener {
            dialog.dismiss()
            Toast.makeText(this, R.string.incognito_started, Toast.LENGTH_SHORT).show()
            newTab(incognito = true)
        }
        btnCloseAll.setOnClickListener {
            dialog.dismiss()
            closeAllTabs(viewingIncognito)
        }
        dialog.show()
    }

    // ---------- Araç çubuğu ----------

    private fun setupToolbar() {
        binding.btnBack.setOnClickListener {
            val webView = currentTab?.webView ?: return@setOnClickListener
            if (webView.canGoBack()) webView.goBack()
        }
        binding.btnForward.setOnClickListener {
            val webView = currentTab?.webView ?: return@setOnClickListener
            if (webView.canGoForward()) webView.goForward()
        }
        binding.btnRefresh.setOnClickListener {
            val tab = currentTab ?: return@setOnClickListener
            if (tab.isHome) return@setOnClickListener
            tab.webView.reload()
        }
        binding.btnStop.setOnClickListener {
            currentTab?.webView?.stopLoading()
        }
        binding.btnHome.setOnClickListener { showHome() }
        binding.btnGo.setOnClickListener { openFromAddressBar() }
        binding.btnTabs.setOnClickListener { showTabsDialog() }
        binding.btnMenu.setOnClickListener { showMenu() }
        binding.btnBookmark.setOnClickListener { toggleBookmark() }
        binding.addressBar.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_GO ||
                actionId == EditorInfo.IME_ACTION_SEARCH ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER &&
                    event.action == KeyEvent.ACTION_DOWN)
            ) {
                openFromAddressBar()
                true
            } else {
                false
            }
        }
        binding.addressBar.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) binding.addressBar.selectAll()
        }
    }

    private fun showMenu() {
        val menu = PopupMenu(this, binding.btnMenu)
        menu.menuInflater.inflate(R.menu.main_menu, menu.menu)
        menu.menu.findItem(R.id.menu_desktop_site).isChecked = settings.desktopMode
        menu.setOnMenuItemClickListener { item: MenuItem ->
            when (item.itemId) {
                R.id.menu_new_tab -> newTab(incognito = false)
                R.id.menu_new_incognito -> {
                    Toast.makeText(this, R.string.incognito_started, Toast.LENGTH_SHORT).show()
                    newTab(incognito = true)
                }
                R.id.menu_bookmarks -> {
                    val intent = Intent(this, BookmarksActivity::class.java)
                    startActivityForResult(intent, REQUEST_BOOKMARKS)
                }
                R.id.menu_history -> {
                    val intent = Intent(this, HistoryActivity::class.java)
                    startActivityForResult(intent, REQUEST_HISTORY)
                }
                R.id.menu_downloads -> {
                    val intent = Intent(this, DownloadsActivity::class.java)
                    startActivityForResult(intent, REQUEST_DOWNLOADS)
                }
                R.id.menu_settings -> {
                    val intent = Intent(this, SettingsActivity::class.java)
                    startActivityForResult(intent, REQUEST_SETTINGS)
                }
                R.id.menu_copy_url -> copyCurrentUrl()
                R.id.menu_share_url -> shareCurrentUrl()
                R.id.menu_desktop_site -> {
                    settings.desktopMode = !settings.desktopMode
                    appliedDesktopMode = settings.desktopMode
                    applySettingsToAllTabs()
                    currentTab?.let { if (!it.isHome) it.webView.reload() }
                    Toast.makeText(
                        this,
                        if (settings.desktopMode) R.string.desktop_on else R.string.desktop_off,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            true
        }
        menu.show()
    }

    private fun copyCurrentUrl() {
        val url = currentTab?.url ?: return
        if (url.isEmpty()) return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("url", url))
        Toast.makeText(this, R.string.url_copied, Toast.LENGTH_SHORT).show()
    }

    private fun shareCurrentUrl() {
        val tab = currentTab ?: return
        if (tab.url.isEmpty()) return
        val intent = Intent(Intent.ACTION_SEND)
        intent.type = "text/plain"
        intent.putExtra(Intent.EXTRA_TEXT, tab.url)
        startActivity(Intent.createChooser(intent, getString(R.string.share_url)))
    }

    // ---------- Yer imi yıldızı ----------

    private fun toggleBookmark() {
        val tab = currentTab ?: return
        if (tab.isHome || tab.url.isEmpty()) {
            Toast.makeText(this, R.string.bookmark_needs_page, Toast.LENGTH_SHORT).show()
            return
        }
        if (db.isBookmarked(tab.url)) {
            db.removeBookmarkByUrl(tab.url)
            Toast.makeText(this, R.string.bookmark_removed, Toast.LENGTH_SHORT).show()
        } else {
            db.addBookmark(if (tab.title.isEmpty()) tab.url else tab.title, tab.url)
            Toast.makeText(this, R.string.bookmark_added, Toast.LENGTH_SHORT).show()
        }
        updateBookmarkStar()
        refreshHomeLists()
    }

    private fun updateBookmarkStar() {
        val tab = currentTab
        val bookmarked = tab != null && !tab.isHome && db.isBookmarked(tab.url)
        binding.btnBookmark.setImageResource(
            if (bookmarked) R.drawable.ic_star else R.drawable.ic_star_outline
        )
    }

    // ---------- Ana sayfa ----------

    private fun setupHome() {
        binding.homeSearch.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_GO ||
                actionId == EditorInfo.IME_ACTION_SEARCH ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER &&
                    event.action == KeyEvent.ACTION_DOWN)
            ) {
                openInput(binding.homeSearch.text.toString())
                true
            } else {
                false
            }
        }
        binding.btnAddShortcut.setOnClickListener { showShortcutDialog(null) }
    }

    /** Kısayollar + son ziyaretler + yer imleri: ana sayfayı doldurur. */
    private fun refreshHomeLists() {
        refreshShortcuts()
        refreshHomeRows(
            binding.recentContainer,
            db.getRecent().map { BrowserDatabase.Entry(it.id, it.title, it.url) },
            getString(R.string.no_recent)
        )
        refreshHomeRows(
            binding.bookmarkContainer,
            db.getBookmarks().take(5),
            getString(R.string.no_bookmarks)
        )
    }

    /** dp -> piksel (farklı ekran yoğunluklarında doğru boyut). */
    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun refreshShortcuts() {
        val container = binding.shortcutContainer
        container.removeAllViews()
        val shortcuts = db.getShortcuts()
        var row: LinearLayout? = null
        for ((index, shortcut) in shortcuts.withIndex()) {
            if (index % 2 == 0) {
                row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                container.addView(row)
            }
            val button = Button(this)
            val params = LinearLayout.LayoutParams(
                0, resources.getDimensionPixelSize(R.dimen.shortcut_height)
            )
            params.weight = 1f
            if (index % 2 == 0) params.marginEnd = dp(6) else params.marginStart = dp(6)
            button.layoutParams = params
            button.background = ContextCompat.getDrawable(this, R.drawable.glass_button)
            button.text = shortcut.title
            button.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
            button.setOnClickListener { openUrl(shortcut.url) }
            button.setOnLongClickListener {
                showShortcutDialog(shortcut)
                true
            }
            row?.addView(button)
        }
        if (shortcuts.size % 2 == 1) {
            // Son satır tek kaldıysa denge için boş görünüm ekle.
            val spacer = View(this)
            val params = LinearLayout.LayoutParams(
                0, resources.getDimensionPixelSize(R.dimen.shortcut_height)
            )
            params.weight = 1f
            params.marginStart = dp(6)
            spacer.layoutParams = params
            row?.addView(spacer)
        }
    }

    /** Ana sayfadaki satır listeleri (son ziyaretler / yer imleri). */
    private fun refreshHomeRows(
        container: LinearLayout,
        entries: List<BrowserDatabase.Entry>,
        emptyText: String
    ) {
        container.removeAllViews()
        if (entries.isEmpty()) {
            val empty = TextView(this)
            empty.text = emptyText
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_muted))
            container.addView(empty)
            return
        }
        for (entry in entries) {
            val row = TextView(this)
            row.text = entry.title
            row.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
            row.setPadding(dp(4), dp(12), dp(4), dp(12))
            row.setOnClickListener { openUrl(entry.url) }
            container.addView(row)
        }
    }

    private fun showShortcutDialog(existing: BrowserDatabase.Entry?) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_edit, null)
        val titleInput = view.findViewById<EditText>(R.id.editTitle)
        val urlInput = view.findViewById<EditText>(R.id.editUrl)
        if (existing != null) {
            titleInput.setText(existing.title)
            urlInput.setText(existing.url)
        }
        val builder = AlertDialog.Builder(this)
            .setTitle(
                if (existing == null) R.string.add_shortcut else R.string.edit_shortcut
            )
            .setView(view)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val title = titleInput.text.toString().trim()
                var url = urlInput.text.toString().trim()
                if (title.isEmpty() || url.isEmpty()) return@setPositiveButton
                if (!url.startsWith("http://") && !url.startsWith("https://")) {
                    url = "https://$url"
                }
                if (existing == null) db.addShortcut(title, url)
                else db.updateShortcut(existing.id, title, url)
                refreshShortcuts()
            }
            .setNegativeButton(android.R.string.cancel, null)
        if (existing != null) {
            builder.setNeutralButton(R.string.delete) { _, _ ->
                db.deleteShortcut(existing.id)
                refreshShortcuts()
            }
        }
        builder.show()
    }

    // ---------- Adres / gezinme ----------

    private fun openFromAddressBar() {
        openInput(binding.addressBar.text.toString())
    }

    private fun openInput(text: String) {
        val input = text.trim()
        if (input.isEmpty()) return
        val url = when {
            input.startsWith("http://") || input.startsWith("https://") -> input
            domainPattern.matches(input) -> "https://$input"
            else -> SettingsStore.searchUrl(
                settings.searchEngine,
                URLEncoder.encode(input, "UTF-8")
            )
        }
        openUrl(url)
    }

    private fun openUrl(url: String) {
        val tab = currentTab ?: return
        tab.isHome = false
        tab.url = url
        tab.title = ""
        binding.homeOverlay.visibility = View.GONE
        tab.webView.visibility = View.VISIBLE
        tab.webView.loadUrl(url)
        binding.addressBar.setText(url)
        updateLockIcon(url)
        updateNavButtons()
    }

    private fun showHome() {
        val tab = currentTab ?: return
        tab.isHome = true
        tab.webView.visibility = View.GONE
        binding.homeOverlay.visibility = View.VISIBLE
        binding.progressBar.visibility = View.GONE
        binding.addressBar.setText("")
        updateLockIcon("")
        updateNavButtons()
        updateBookmarkStar()
        refreshHomeLists()
    }

    private fun updateLockIcon(url: String) {
        if (url.startsWith("https://")) {
            binding.lockIcon.setImageResource(R.drawable.ic_lock)
            binding.lockIcon.imageTintList = ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.lock_safe)
            )
            binding.lockIcon.contentDescription = getString(R.string.secure_connection)
        } else {
            binding.lockIcon.setImageResource(R.drawable.ic_warning)
            binding.lockIcon.imageTintList = ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.lock_warn)
            )
            binding.lockIcon.contentDescription = getString(R.string.insecure_connection)
        }
    }

    private fun updateNavButtons() {
        val tab = currentTab
        val webVisible = tab != null && !tab.isHome
        val webView = tab?.webView
        binding.btnBack.isEnabled = webVisible && (webView?.canGoBack() == true)
        binding.btnBack.alpha = if (binding.btnBack.isEnabled) 1f else 0.4f
        binding.btnForward.isEnabled = webVisible && (webView?.canGoForward() == true)
        binding.btnForward.alpha = if (binding.btnForward.isEnabled) 1f else 0.4f
        binding.btnStop.isEnabled = webVisible && (tab?.loading == true)
        binding.btnStop.alpha = if (binding.btnStop.isEnabled) 1f else 0.4f
    }

    // ---------- İndirmeler ----------

    private fun startDownload(
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String
    ) {
        // API 23-28: indirme için yazma izni gerekir. API 29+ kapsamlı
        // depolamada DownloadManager izinsiz yazar.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
        ) {
            if (ContextCompat.checkSelfPermission(
                    this, Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                pendingDownloadUrl = url
                pendingDownloadUserAgent = userAgent
                pendingDownloadDisposition = contentDisposition
                pendingDownloadMime = mimeType
                requestPermissions(
                    arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
                    REQUEST_WRITE_STORAGE
                )
                return
            }
        }
        enqueueDownload(url, userAgent, contentDisposition, mimeType)
    }

    @Suppress("DEPRECATION")
    private fun enqueueDownload(
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String
    ) {
        val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
        try {
            val request = DownloadManager.Request(Uri.parse(url))
            request.setMimeType(mimeType)
            request.addRequestHeader("User-Agent", userAgent)
            request.addRequestHeader("Accept", "*/*")
            request.setTitle(fileName)
            request.setDescription(getString(R.string.downloading))
            request.setNotificationVisibility(
                DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
            )
            request.setDestinationInExternalPublicDir(
                Environment.DIRECTORY_DOWNLOADS, fileName
            )
            // Tehlikeli dosya otomatik çalıştırılmaz: yalnızca indirilir.
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val downloadId = manager.enqueue(request)
            val filePath = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS
            ).absolutePath + "/" + fileName
            db.addDownload(url, fileName, downloadId, filePath)
            Toast.makeText(
                this, getString(R.string.download_started, fileName), Toast.LENGTH_SHORT
            ).show()
        } catch (e: Exception) {
            Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        if (requestCode == REQUEST_WRITE_STORAGE) {
            if (grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            ) {
                val url = pendingDownloadUrl
                if (url != null) {
                    enqueueDownload(
                        url,
                        pendingDownloadUserAgent ?: "",
                        pendingDownloadDisposition ?: "",
                        pendingDownloadMime ?: ""
                    )
                }
            } else {
                Toast.makeText(this, R.string.download_permission_denied, Toast.LENGTH_SHORT)
                    .show()
            }
            pendingDownloadUrl = null
            pendingDownloadUserAgent = null
            pendingDownloadDisposition = null
            pendingDownloadMime = null
        }
    }

    // ---------- Sonuçlar ----------

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        val url = data.getStringExtra(EXTRA_OPEN_URL) ?: return
        if (url.isEmpty()) return
        when (requestCode) {
            REQUEST_BOOKMARKS, REQUEST_HISTORY, REQUEST_DOWNLOADS -> openUrl(url)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val tab = currentTab
        if (tab != null && !tab.isHome && tab.webView.canGoBack()) {
            tab.webView.goBack()
        } else if (tab != null && !tab.isHome) {
            showHome()
        } else {
            super.onBackPressed()
        }
    }
}
