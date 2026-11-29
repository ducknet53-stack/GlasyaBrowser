package com.glasya.browser

import android.annotation.SuppressLint
import android.os.Build
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.SeekBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.glasya.browser.databinding.ActivitySettingsBinding

/**
 * Ayarlar: tema, arama motoru, yazı boyutu, masaüstü sitesi,
 * geçmiş/çerez/önbellek/site verisi temizleme, hakkında.
 * Her ayar SharedPreferences'ta kalıcıdır ve gerçekten uygulanır:
 * tema AppCompatDelegate ile, yazı boyutu ve masaüstü modu
 * MainActivity.onResume'da tüm sekmelere uygulanır.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var settings: SettingsStore
    private lateinit var db: BrowserDatabase

    override fun onCreate(savedInstanceState: Bundle?) {
        settings = SettingsStore(this)
        settings.applySavedTheme()
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        db = BrowserDatabase(this)

        // Tema
        when (settings.theme) {
            SettingsStore.THEME_LIGHT -> binding.themeLight.isChecked = true
            SettingsStore.THEME_DARK -> binding.themeDark.isChecked = true
            else -> binding.themeSystem.isChecked = true
        }
        binding.themeGroup.setOnCheckedChangeListener { _, checkedId ->
            val theme = when (checkedId) {
                R.id.themeLight -> SettingsStore.THEME_LIGHT
                R.id.themeDark -> SettingsStore.THEME_DARK
                else -> SettingsStore.THEME_SYSTEM
            }
            if (theme != settings.theme) {
                settings.theme = theme
                SettingsStore.applyTheme(theme)
                recreate()
            }
        }

        // Arama motoru
        when (settings.searchEngine) {
            SettingsStore.ENGINE_DUCKDUCKGO -> binding.engineDuckDuckGo.isChecked = true
            SettingsStore.ENGINE_BING -> binding.engineBing.isChecked = true
            else -> binding.engineGoogle.isChecked = true
        }
        binding.engineGroup.setOnCheckedChangeListener { _, checkedId ->
            settings.searchEngine = when (checkedId) {
                R.id.engineDuckDuckGo -> SettingsStore.ENGINE_DUCKDUCKGO
                R.id.engineBing -> SettingsStore.ENGINE_BING
                else -> SettingsStore.ENGINE_GOOGLE
            }
        }

        // Yazı boyutu: SeekBar 0-150 -> %50-%200
        binding.textSizeBar.progress = settings.textZoom - 50
        updateTextSizeLabel()
        binding.textSizeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                settings.textZoom = progress + 50
                updateTextSizeLabel()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {}
            override fun onStopTrackingTouch(seekBar: SeekBar) {}
        })

        // Masaüstü sitesi
        binding.desktopCheck.isChecked = settings.desktopMode
        binding.desktopCheck.setOnCheckedChangeListener { _, isChecked ->
            settings.desktopMode = isChecked
        }

        // Temizleme
        binding.btnClearHistory.setOnClickListener {
            db.clearHistory()
            Toast.makeText(this, R.string.history_cleared, Toast.LENGTH_SHORT).show()
        }
        binding.btnClearCookies.setOnClickListener {
            clearCookies()
            Toast.makeText(this, R.string.cookies_cleared, Toast.LENGTH_SHORT).show()
        }
        binding.btnClearCache.setOnClickListener {
            val tempWebView = WebView(this)
            tempWebView.clearCache(true)
            tempWebView.destroy()
            Toast.makeText(this, R.string.cache_cleared, Toast.LENGTH_SHORT).show()
        }
        binding.btnClearSiteData.setOnClickListener {
            clearCookies()
            WebStorage.getInstance().deleteAllData()
            val tempWebView = WebView(this)
            tempWebView.clearCache(true)
            tempWebView.destroy()
            Toast.makeText(this, R.string.site_data_cleared, Toast.LENGTH_SHORT).show()
        }

        binding.aboutText.text = getString(R.string.about_text, appVersionName())
    }

    private fun updateTextSizeLabel() {
        binding.textSizeLabel.text =
            getString(R.string.text_size_value, settings.textZoom)
    }

    /** Çerez temizleme: API 21+ yeni API, altı eski API (korumalı). */
    @Suppress("DEPRECATION")
    private fun clearCookies() {
        val cookieManager = CookieManager.getInstance()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            cookieManager.removeAllCookies(null)
            cookieManager.flush()
        } else {
            cookieManager.removeAllCookie()
            @Suppress("DEPRECATION")
            android.webkit.CookieSyncManager.createInstance(this)
            @Suppress("DEPRECATION")
            android.webkit.CookieSyncManager.getInstance().sync()
        }
    }

    @SuppressLint("PackageManagerGetSignatures")
    @Suppress("DEPRECATION")
    private fun appVersionName(): String {
        return try {
            val info = packageManager.getPackageInfo(packageName, 0)
            info.versionName ?: "?"
        } catch (e: Exception) {
            "?"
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
