package com.glasya.browser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Kısayol favicon'ları.
 *
 * - Varsayılan siteler (Google, YouTube, Vikipedi, GitHub) için
 *   paketlenmiş gerçek marka logoları kullanılır.
 * - Kullanıcı kısayolları için favicon arka planda indirilir ve
 *   uygulamanın iç dosyalarında (filesDir/favicons/) saklanır.
 * - SQLite şeması değişmez, mevcut veri silinmez/sıfırlanmaz.
 * - Ağ işi asla UI iş parçacığında yapılmaz; hata sessizce
 *   varsayılan küre simgesine düşer.
 */
class FaviconStore(context: Context) {

    private val appContext = context.applicationContext
    private val dir = File(appContext.filesDir, "favicons").apply { mkdirs() }
    private val memoryCache = HashMap<Long, Bitmap>()
    private val inFlight = HashSet<Long>()
    private val failed = HashSet<Long>()

    companion object {
        const val MAX_FAVICON_BYTES = 512 * 1024
        const val CONNECT_TIMEOUT_MS = 5000
        const val READ_TIMEOUT_MS = 8000

        /** Paketlenmiş marka logosu olan host'lar (www. öneki yok sayılır). */
        fun bundledIconRes(host: String?): Int? {
            val h = normalizeHost(host) ?: return null
            return when (h) {
                "google.com" -> R.drawable.fav_google
                "youtube.com", "youtu.be" -> R.drawable.fav_youtube
                "github.com" -> R.drawable.fav_github
                "wikipedia.org" -> R.drawable.fav_wikipedia
                else -> if (h.endsWith(".wikipedia.org")) R.drawable.fav_wikipedia else null
            }
        }

        fun normalizeHost(host: String?): String? {
            if (host == null) return null
            var h = host.lowercase(Locale.US).trim()
            if (h.startsWith("www.")) h = h.substring(4)
            return if (h.isEmpty()) null else h
        }

        fun hostOf(url: String): String? = try {
            Uri.parse(url).host
        } catch (e: Exception) {
            null
        }
    }

    /** Bellekte veya dosyada kayıtlı favicon; yoksa null. */
    fun cachedIcon(id: Long): Bitmap? {
        memoryCache[id]?.let { return it }
        val file = File(dir, "favicon_$id.png")
        if (!file.exists()) return null
        return try {
            val bitmap = BitmapFactory.decodeFile(file.absolutePath)
            if (bitmap != null) memoryCache[id] = bitmap
            bitmap
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Bu kısayol için favicon hazırla. Önbellekte varsa hemen döner,
     * yoksa arka planda indirir; indirme bitince onReady UI
     * iş parçacığında çağrılır. Başarısızlık sessizdir ve URL
     * değişene kadar tekrar denenmez.
     */
    fun ensureIcon(id: Long, url: String, onReady: () -> Unit) {
        if (cachedIcon(id) != null || inFlight.contains(id) || failed.contains(id)) return
        if (bundledIconRes(hostOf(url)) != null) return
        inFlight.add(id)
        Thread {
            val bitmap = fetchFavicon(url)
            if (bitmap != null) {
                saveIcon(id, bitmap)
                memoryCache[id] = bitmap
            } else {
                failed.add(id)
            }
            inFlight.remove(id)
            if (bitmap != null) {
                Handler(Looper.getMainLooper()).post { onReady() }
            }
        }.start()
    }

    /** URL değişince eski önbelleği at; bir sonraki yenilemede yeniden indirilir. */
    fun invalidate(id: Long) {
        memoryCache.remove(id)
        failed.remove(id)
        inFlight.remove(id)
        try {
            File(dir, "favicon_$id.png").delete()
        } catch (ignored: Exception) {
        }
    }

    fun deleteIcon(id: Long) = invalidate(id)

    private fun saveIcon(id: Long, bitmap: Bitmap) {
        try {
            FileOutputStream(File(dir, "favicon_$id.png")).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } catch (ignored: Exception) {
        }
    }

    /** Önce sitenin kendi favicon.ico'su, sonra PNG dönen favicon servisi. */
    private fun fetchFavicon(url: String): Bitmap? {
        val host = normalizeHost(hostOf(url)) ?: return null
        downloadBitmap("https://$host/favicon.ico")?.let { return it }
        return downloadBitmap("https://www.google.com/s2/favicons?domain=$host&sz=128")
    }

    private fun downloadBitmap(url: String): Bitmap? {
        var connection: HttpURLConnection? = null
        try {
            connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", "GlasyaBrowser/1.1")
            connection.connect()
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val bytes = readCapped(connection) ?: return null
            if (bytes.isEmpty()) return null
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            // Çok küçük (izleme pikseli vb.) veya bozuk görseli alma.
            // Not: BitmapFactory ICO çözemez; .ico indirmesi burada
            // null döner ve s2 servisine düşülür.
            if (bitmap == null || bitmap.width < 8 || bitmap.height < 8) return null
            return bitmap
        } catch (e: Exception) {
            return null
        } finally {
            try {
                connection?.disconnect()
            } catch (ignored: Exception) {
            }
        }
    }

    private fun readCapped(connection: HttpURLConnection): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        try {
            val input = connection.inputStream
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (out.size() + read > MAX_FAVICON_BYTES) return null
                out.write(buffer, 0, read)
            }
        } catch (e: Exception) {
            return null
        }
        return out.toByteArray()
    }
}
