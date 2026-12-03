package com.yuns.play.android

internal data class ContentPage(val videos: List<Video>, val nextToken: String?)

internal data class ChannelProfile(
    val title: String, val description: String, val avatar: String,
)

internal interface ContentDiscovery {
    fun popular(region: String, language: String, token: String? = null): ContentPage
}

internal interface ContentSearch {
    fun search(query: String, language: String, token: String?, channelId: String? = null): ContentPage
}

internal interface ContentMetadata {
    fun channel(id: String, language: String): ChannelProfile?
}

internal interface ContentProvider : ContentDiscovery, ContentSearch, ContentMetadata

internal sealed interface PlaybackTarget {
    data class Direct(val url: String) : PlaybackTarget
    data class YouTube(val id: String) : PlaybackTarget
}

internal fun Video.playbackTarget(): PlaybackTarget =
    youtubeId?.let { PlaybackTarget.YouTube(it) } ?: PlaybackTarget.Direct(url)
