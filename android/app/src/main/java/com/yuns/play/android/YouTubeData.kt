package com.yuns.play.android

import android.net.Uri
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

internal object YoutubeVideoLink {
    private val videoId = Regex("[A-Za-z0-9_-]{11}")
    private val youtubeHosts = setOf("www.youtube.com", "youtube.com", "m.youtube.com")

    fun id(value: String): String? {
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", true) || uri.userInfo != null) return null
        val host = uri.host?.lowercase() ?: return null
        val path = uri.path.orEmpty()
        val candidate = when {
            host == "youtu.be" -> path.removePrefix("/")
            host in youtubeHosts && path == "/watch" -> Uri.parse(value).getQueryParameter("v")
            host in youtubeHosts && path.startsWith("/shorts/") -> path.removePrefix("/shorts/")
            host in youtubeHosts && path.startsWith("/live/") -> path.removePrefix("/live/")
            else -> null
        }
        return candidate?.takeIf(videoId::matches)
    }

    fun url(id: String): String {
        require(videoId.matches(id))
        return "https://www.youtube.com/watch?v=$id"
    }
}

internal class YouTubeApiException(val status: Int) : IOException()

internal object ProviderHttp {
    val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()
}

@Serializable
private data class DataPage(val items: List<DataItem> = emptyList(), val nextPageToken: String? = null)

@Serializable
private data class DataItem(
    val id: JsonElement? = null,
    val snippet: Snippet? = null,
    val status: VideoStatus? = null,
)

@Serializable
private data class VideoStatus(val embeddable: Boolean = false)

@Serializable
private data class Snippet(
    val title: String = "",
    val description: String = "",
    val channelId: String = "",
    val channelTitle: String = "",
    val categoryId: String = "",
    val publishedAt: String = "",
    val thumbnails: Map<String, Thumbnail> = emptyMap(),
) {
    fun image() = thumbnails["medium"]?.url ?: thumbnails["default"]?.url.orEmpty()
}

@Serializable
private data class Thumbnail(val url: String = "")

/** Read-only Data API v3 client. Media formats and user-account APIs are separate. */
internal class YouTubeData(private val apiKey: String) : ContentProvider {
    override fun search(query: String, language: String, token: String?, channelId: String?): ContentPage {
        val parameters = linkedMapOf(
            "part" to "snippet", "type" to "video", "maxResults" to "20",
            "videoEmbeddable" to "true", "relevanceLanguage" to language, "safeSearch" to "moderate",
        )
        if (channelId == null) parameters["q"] = query
        else {
            parameters["channelId"] = channelId
            parameters["order"] = "date"
        }
        token?.let { parameters["pageToken"] = it }
        val response = request("search", parameters)
        val ids = response.items.mapNotNull { item ->
            ((item.id as? JsonObject)?.get("videoId") as? JsonPrimitive)?.content
        }.distinct()
        if (ids.isEmpty()) return ContentPage(emptyList(), response.nextPageToken)
        val details = request("videos", mapOf(
            "part" to "snippet,status", "id" to ids.joinToString(","), "hl" to language,
        ))
        val videos = videos(details).associateBy { it.youtubeId }
        return ContentPage(withAvatars(ids.mapNotNull { videos[it] }), response.nextPageToken)
    }

    override fun popular(region: String, language: String, token: String?): ContentPage {
        val parameters = linkedMapOf(
            "part" to "snippet,status", "chart" to "mostPopular", "maxResults" to "20",
            "regionCode" to region, "hl" to language,
        )
        token?.let { parameters["pageToken"] = it }
        val response = request("videos", parameters)
        return ContentPage(withAvatars(videos(response)), response.nextPageToken)
    }

    override fun channel(id: String, language: String): ChannelProfile? {
        val response = request("channels", mapOf("part" to "snippet", "id" to id, "hl" to language))
        val snippet = response.items.firstOrNull()?.snippet ?: return null
        return ChannelProfile(snippet.title, snippet.description, snippet.image())
    }

    private fun withAvatars(videos: List<Video>): List<Video> {
        val channels = videos.map(Video::channelId).filter(String::isNotBlank).distinct()
        if (channels.isEmpty()) return videos
        val response = runCatching {
            request("channels", mapOf("part" to "snippet", "id" to channels.joinToString(",")))
        }.getOrNull() ?: return videos
        val avatars = response.items.mapNotNull { item ->
            val id = (item.id as? JsonPrimitive)?.content ?: return@mapNotNull null
            id to item.snippet?.image().orEmpty()
        }.toMap()
        return videos.map { it.copy(channelAvatar = avatars[it.channelId].orEmpty()) }
    }

    private fun videos(response: DataPage): List<Video> = response.items.mapNotNull { item ->
        if (item.status?.embeddable != true) return@mapNotNull null
        val snippet = item.snippet ?: return@mapNotNull null
        val id = (item.id as? JsonPrimitive)?.content ?: return@mapNotNull null
        val url = runCatching { YoutubeVideoLink.url(id) }.getOrNull() ?: return@mapNotNull null
        Video(
            id = "youtube:$id", url = url, title = snippet.title.ifBlank { id },
            channel = snippet.channelTitle, category = snippet.categoryId,
            channelId = snippet.channelId, thumbnail = snippet.image(),
            publishedAt = snippet.publishedAt, providerFetchedAt = System.currentTimeMillis(),
        )
    }.distinctBy(Video::id)

    private fun request(resource: String, parameters: Map<String, String>): DataPage {
        val url = "https://www.googleapis.com/youtube/v3/".toHttpUrl().newBuilder()
            .addPathSegment(resource)
        parameters.forEach { (name, value) -> url.addQueryParameter(name, value) }
        val request = Request.Builder().url(url.build()).header("Accept", "application/json")
            .header("X-Goog-Api-Key", apiKey).build()
        return ProviderHttp.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw YouTubeApiException(response.code)
            val source = response.body?.source() ?: throw IOException()
            if (source.request(1_048_577L)) throw IOException()
            decoder.decodeFromString(DataPage.serializer(), source.readUtf8())
        }
    }

    private companion object {
        val decoder = Json { ignoreUnknownKeys = true }
    }
}
