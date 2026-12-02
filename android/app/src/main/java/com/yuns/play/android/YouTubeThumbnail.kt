package com.yuns.play.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection

private val thumbnails = LruCache<String, Bitmap>(24)

@Composable
internal fun YouTubeThumbnail(url: String, modifier: Modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
    if (url.isBlank()) return
    val bitmap by produceState<Bitmap?>(null, url) {
        value = thumbnails.get(url)
        if (value == null) {
            value = withContext(Dispatchers.IO) { runCatching { loadThumbnail(url) }.getOrNull() }
        }
    }
    bitmap?.let {
        Image(
            it.asImageBitmap(), contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Crop,
        )
    }
}

private fun loadThumbnail(url: String): Bitmap? {
    val uri = URI(url)
    if (uri.scheme != "https" || uri.host !in setOf("i.ytimg.com", "i9.ytimg.com", "img.youtube.com",
            "yt3.ggpht.com", "yt3.googleusercontent.com") ||
        uri.userInfo != null) return null
    val connection = URL(url).openConnection() as HttpsURLConnection
    try {
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        connection.instanceFollowRedirects = false
        if (connection.responseCode != 200) return null
        val bytes = connection.inputStream.use { stream ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8_192)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                if (output.size() + count > 524_288) return null
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..1_280 || bounds.outHeight !in 1..720) return null
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { thumbnails.put(url, it) }
    } finally {
        connection.disconnect()
    }
}
