package dev.toby.pulse.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Small, best-effort favicon loader with an in-memory cache. Cards work fine without it. */
object Favicons {

    private val cache = LruCache<String, Bitmap>(96)

    suspend fun load(host: String): Bitmap? = withContext(Dispatchers.IO) {
        cache.get(host)?.let { return@withContext it }
        val encoded = URLEncoder.encode(host, "UTF-8")
        val sources = listOf(
            "https://www.google.com/s2/favicons?sz=128&domain=$encoded",
            "https://icons.duckduckgo.com/ip3/$host.ico",
        )
        for (source in sources) {
            val bitmap = runCatching { download(source) }.getOrNull()
            if (bitmap != null) {
                val scaled = if (bitmap.width > 96 || bitmap.height > 96) {
                    Bitmap.createScaledBitmap(bitmap, 96, 96, true)
                } else {
                    bitmap
                }
                cache.put(host, scaled)
                return@withContext scaled
            }
        }
        null
    }

    private fun download(address: String): Bitmap? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(address).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4_000
                readTimeout = 4_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15)")
            }
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.use { BitmapFactory.decodeStream(it) }
        } finally {
            connection?.disconnect()
        }
    }
}
