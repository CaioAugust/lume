package br.com.lume

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.View
import android.widget.ImageView
import java.lang.ref.WeakReference
import java.net.URI
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

object SportsArtwork {
    private const val MAX_BYTES = 256 * 1024
    private val images = LruCache<String, Bitmap>(48)
    private val queue = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private val pending = mutableMapOf<String, MutableList<Pair<WeakReference<ImageView>, WeakReference<View>>>>()

    fun show(url: String, image: ImageView, initials: View) {
        val uri = runCatching { URI(url) }.getOrNull() ?: return
        if (uri.scheme != "https" || uri.host != "a.espncdn.com" || uri.port != -1 ||
            uri.userInfo != null || !uri.path.startsWith("/i/teamlogos/")) return
        images.get(url)?.let {
            image.setImageBitmap(it)
            initials.visibility = View.INVISIBLE
            return
        }
        val request = WeakReference(image) to WeakReference(initials)
        pending[url]?.let { it.add(request); return }
        pending[url] = mutableListOf(request)
        queue.execute {
            val bitmap = runCatching { load(uri) }.getOrNull()
            main.post {
                val views = pending.remove(url).orEmpty()
                if (bitmap != null) {
                    images.put(url, bitmap)
                    for ((target, fallback) in views) {
                        target.get()?.setImageBitmap(bitmap)
                        fallback.get()?.visibility = View.INVISIBLE
                    }
                }
            }
        }
    }

    private fun load(uri: URI): Bitmap? {
        val http = uri.toURL().openConnection() as HttpsURLConnection
        try {
            http.connectTimeout = 3000
            http.readTimeout = 3000
            http.instanceFollowRedirects = false
            if (http.responseCode != 200 || !http.contentType.orEmpty().startsWith("image/")) return null
            val bytes = http.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count == -1) break
                    if (output.size() + count > MAX_BYTES) return null
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            val edge = maxOf(options.outWidth, options.outHeight)
            if (edge !in 1..2048) return null
            options.inSampleSize = (edge / 96).coerceAtLeast(1)
            options.inJustDecodeBounds = false
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } finally {
            http.disconnect()
        }
    }
}
