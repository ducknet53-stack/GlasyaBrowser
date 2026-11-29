package com.glasya.browser

import android.webkit.WebView

/**
 * Bir tarayıcı sekmesi: kendi WebView'ı, kendi geçmişi, kendi durumu.
 * Gizli sekmeler ayrı listede tutulur (MainActivity.incognitoTabs) ve
 * hiçbir zaman diske yazılmaz; uygulama kapanınca WebView'ları yok edilir.
 */
class BrowserTab(
    val id: Long,
    val webView: WebView,
    val incognito: Boolean
) {
    var title: String = ""
    var url: String = ""
    var isHome: Boolean = true
    var loading: Boolean = false

    fun destroy() {
        try {
            webView.stopLoading()
        } catch (ignored: Exception) {
        }
        try {
            val parent = webView.parent
            if (parent is android.view.ViewGroup) parent.removeView(webView)
        } catch (ignored: Exception) {
        }
        webView.destroy()
    }
}
