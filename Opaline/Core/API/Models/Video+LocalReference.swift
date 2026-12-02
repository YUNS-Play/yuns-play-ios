extension Video {
    var localReference: Video {
        Video(
            id: id,
            title: title,
            channelId: channelId,
            channelName: channelName,
            channelAvatarURL: nil,
            thumbnailURL: thumbnailURL,
            viewCount: nil,
            publishedAt: nil,
            duration: duration,
            isLive: isLive,
            isShort: isShort
        )
    }
}
