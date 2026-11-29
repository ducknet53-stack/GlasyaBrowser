package com.glasya.browser

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate

/**
 * GLASYA BrowSer — kalıcı ayarlar (SharedPreferences).
 * API 1'den beri vardır, API 16'da sorunsuz çalışır.
 * Tema AppCompatDelegate üzerinden uygulanır; değişiklikten sonra
 * activity yeniden oluşturulur (recreate), ayar hemen yürürlüğe girer.
 */
class SettingsStore(context: Context) {

    companion object {
        const val THEME_SYSTEM = 0
        const val THEME_LIGHT = 1
        const val THEME_DARK = 2

        const val ENGINE_GOOGLE = "google"
        const val ENGINE_DUCKDUCKGO = "duckduckgo"
        const val ENGINE_BING = "bing"

        const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

        fun searchUrl(engine: String, encodedQuery: String): String {
            return when (engine) {
                ENGINE_DUCKDUCKGO -> "https://duckduckgo.com/?q=$encodedQuery"
                ENGINE_BING -> "https://www.bing.com/search?q=$encodedQuery"
                else -> "https://www.google.com/search?q=$encodedQuery"
            }
        }

        fun applyTheme(theme: Int) {
            when (theme) {
                THEME_LIGHT -> AppCompatDelegate.setDefaultNightMode(
                    AppCompatDelegate.MODE_NIGHT_NO
                )
                THEME_DARK -> AppCompatDelegate.setDefaultNightMode(
                    AppCompatDelegate.MODE_NIGHT_YES
                )
                else -> AppCompatDelegate.setDefaultNightMode(
                    AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                )
            }
        }
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences("glasya_settings", Context.MODE_PRIVATE)

    var theme: Int
        get() = prefs.getInt("theme", THEME_SYSTEM)
        set(value) = prefs.edit().putInt("theme", value).apply()

    var searchEngine: String
        get() = prefs.getString("search_engine", ENGINE_GOOGLE) ?: ENGINE_GOOGLE
        set(value) = prefs.edit().putString("search_engine", value).apply()

    /** WebSettings.textZoom değeri, % olarak (50-200). */
    var textZoom: Int
        get() = prefs.getInt("text_zoom", 100)
        set(value) = prefs.edit().putInt("text_zoom", value).apply()

    /** Masaüstü sitesi isteği: masaüstü user-agent gönderilir. */
    var desktopMode: Boolean
        get() = prefs.getBoolean("desktop_mode", false)
        set(value) = prefs.edit().putBoolean("desktop_mode", value).apply()

    fun applySavedTheme() {
        applyTheme(theme)
    }
}
