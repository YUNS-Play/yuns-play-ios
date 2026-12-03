package com.yuns.play.android

import java.util.Locale

internal data class RecommendationShelf(
    val videos: List<Video>, val topic: String? = null, val relatedTo: String? = null,
)

/** Port of the platform-independent iOS LocalRecommendations scoring and tie behavior. */
internal object LocalRecommendations {
    private val delimiters = Regex("[^\\p{L}\\p{N}]+")
    private val stopWords = setOf("this", "that", "with", "from", "your", "video", "official")

    fun suggest(shelves: List<RecommendationShelf>, history: List<Watch>): List<Video> {
        val watched = history.map { it.video.id }.toSet()
        val recency = mutableMapOf<String, Int>()
        val channels = mutableMapOf<String, Int>()
        val topics = mutableMapOf<String, Int>()
        val words = mutableMapOf<String, Int>()
        val related = mutableMapOf<String, Int>()
        history.take(40).forEachIndexed { index, watch ->
            val weight = (4 - index / 10).coerceAtLeast(1)
            recency[watch.video.id] = weight
            channelKey(watch.video)?.let { channels.add(it, weight) }
            keywords(watch.video.title).forEach { words.add(it, weight) }
        }
        for (shelf in shelves) {
            val ids = shelf.videos.map(Video::id).toSet()
            val sourceWeight = shelf.relatedTo?.let { recency[it] } ?: 0
            if (sourceWeight > 0) ids.forEach { related.add(it, sourceWeight) }
            shelf.topic?.let { topics.add(it, ids.sumOf { id -> recency[id] ?: 0 }) }
        }
        val candidates = linkedMapOf<String, Pair<Video, Int>>()
        for (shelf in shelves) {
            for (video in shelf.videos) {
                if (video.id in watched) continue
                val channel = channelKey(video)?.let { channels[it] } ?: 0
                val topic = shelf.topic?.let { topics[it] } ?: 0
                val title = keywords(video.title).sumOf { (words[it] ?: 0).coerceAtMost(8) }
                val rank = 8 * channel + 2 * topic + title + 4 * (related[video.id] ?: 0)
                val previous = candidates[video.id]
                if (previous == null || rank > previous.second) {
                    candidates[video.id] = (previous?.first ?: video) to rank
                }
            }
        }
        return candidates.values.sortedByDescending { it.second }.take(16).map { it.first }
    }

    private fun channelKey(video: Video): String? =
        video.channelId.ifBlank { video.channel.lowercase(Locale.ROOT) }.takeIf(String::isNotBlank)

    private fun keywords(title: String): Set<String> = title.lowercase(Locale.ROOT)
        .splitToSequence(delimiters).filter(String::isNotEmpty).take(24)
        .filter { it.length >= 4 && it !in stopWords }.toSet()

    private fun MutableMap<String, Int>.add(key: String, weight: Int) {
        this[key] = (this[key] ?: 0) + weight
    }
}
