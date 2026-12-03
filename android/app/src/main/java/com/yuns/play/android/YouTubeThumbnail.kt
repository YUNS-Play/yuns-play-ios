package com.yuns.play.android

import android.content.Context
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import java.net.URI

private val imageHosts = setOf(
    "i.ytimg.com", "i9.ytimg.com", "img.youtube.com", "yt3.ggpht.com", "yt3.googleusercontent.com",
)

private object ProviderImages {
    @Volatile private var instance: ImageLoader? = null

    fun loader(context: Context): ImageLoader = instance ?: synchronized(this) {
        instance ?: ImageLoader.Builder(context.applicationContext)
            .okHttpClient { ProviderHttp.client }
            .build().also { instance = it }
    }
}

@Composable
internal fun YouTubeThumbnail(url: String, modifier: Modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
    val context = LocalContext.current
    val request = remember(context, url) {
        val uri = runCatching { URI(url) }.getOrNull()
        if (uri == null || uri.scheme != "https" || uri.host !in imageHosts || uri.userInfo != null) null
        else ImageRequest.Builder(context).data(url).diskCachePolicy(CachePolicy.DISABLED).build()
    } ?: return
    AsyncImage(
        model = request, imageLoader = ProviderImages.loader(context), contentDescription = null,
        modifier = modifier, contentScale = ContentScale.Crop,
    )
}
