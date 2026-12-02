package com.yuns.play.android

import android.net.Uri
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection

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

internal data class YouTubePage(val videos: List<Video>, val nextToken: String?)

internal class YouTubeApiException(val status: Int) : IOException()

/** Read-only Data API v3 client. Media formats and user-account APIs are separate. */
internal class YouTubeData(private val apiKey: String) {
    fun search(query: String, language: String, token: String?, channelId: String? = null): YouTubePage {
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
        val hits = videos(response, searching = true)
        if (hits.isEmpty()) return YouTubePage(hits, response.nextToken())
        val details = request("videos", mapOf(
            "part" to "snippet,status", "id" to hits.mapNotNull(Video::youtubeId).joinToString(","),
            "hl" to language,
        ))
        val byId = videos(details, searching = false).associateBy(Video::id)
        return YouTubePage(withAvatars(hits.mapNotNull { byId[it.id] }), response.nextToken())
    }

    fun popular(region: String, language: String, token: String?): YouTubePage {
        val parameters = linkedMapOf(
            "part" to "snippet,status", "chart" to "mostPopular", "maxResults" to "20",
            "regionCode" to region, "hl" to language,
        )
        token?.let { parameters["pageToken"] = it }
        val response = request("videos", parameters)
        return YouTubePage(withAvatars(videos(response, searching = false)), response.nextToken())
    }

    private fun withAvatars(videos: List<Video>): List<Video> {
        val channels = videos.map(Video::channelId).filter(String::isNotBlank).distinct()
        if (channels.isEmpty()) return videos
        val response = runCatching {
            request("channels", mapOf("part" to "snippet", "id" to channels.joinToString(",")))
        }.getOrNull()?.optJSONArray("items") ?: return videos
        val avatars = buildMap {
            for (index in 0 until response.length()) {
                val item = response.optJSONObject(index) ?: continue
                val url = item.optJSONObject("snippet")?.optJSONObject("thumbnails")
                    ?.optJSONObject("default")?.optString("url").orEmpty()
                if (url.isNotBlank()) put(item.optString("id"), url)
            }
        }
        return videos.map { video -> video.copy(channelAvatar = avatars[video.channelId].orEmpty()) }
    }

    private fun videos(response: JSONObject, searching: Boolean): List<Video> {
        val items = response.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { index ->
            val item = items.optJSONObject(index) ?: return@mapNotNull null
            val snippet = item.optJSONObject("snippet") ?: return@mapNotNull null
            if (!searching && item.optJSONObject("status")?.optBoolean("embeddable") != true) {
                return@mapNotNull null
            }
            val id = if (searching) item.optJSONObject("id")?.optString("videoId").orEmpty()
                else item.optString("id")
            val url = runCatching { YoutubeVideoLink.url(id) }.getOrNull() ?: return@mapNotNull null
            val thumbs = snippet.optJSONObject("thumbnails")
            val thumbnail = thumbs?.optJSONObject("medium")?.optString("url")
                ?: thumbs?.optJSONObject("default")?.optString("url").orEmpty()
            Video(
                id = "youtube:$id", url = url, title = snippet.optString("title").ifBlank { id },
                channel = snippet.optString("channelTitle"), category = snippet.optString("categoryId"),
                channelId = snippet.optString("channelId"), thumbnail = thumbnail,
                publishedAt = snippet.optString("publishedAt"), providerFetchedAt = System.currentTimeMillis(),
            )
        }.distinctBy(Video::id)
    }

    private fun request(resource: String, parameters: Map<String, String>): JSONObject {
        val uri = Uri.parse("https://www.googleapis.com/youtube/v3/$resource").buildUpon()
        parameters.forEach { (name, value) -> uri.appendQueryParameter(name, value) }
        val connection = URL(uri.build().toString()).openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 12_000
            connection.readTimeout = 12_000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("X-Goog-Api-Key", apiKey)
            val status = connection.responseCode
            if (status !in 200..299) throw YouTubeApiException(status)
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buffer = CharArray(8_192)
                val response = StringBuilder()
                while (true) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    if (response.length + count > 1_048_576) throw IOException()
                    response.append(buffer, 0, count)
                }
                JSONObject(response.toString())
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun JSONObject.nextToken() = optString("nextPageToken").takeIf(String::isNotBlank)
}
