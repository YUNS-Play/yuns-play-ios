import Foundation

enum LocalRecommendations {
    private struct Interests {
        var channels: [String: Int] = [:]
        var topics: [String: Int] = [:]
        var words: [String: Int] = [:]
        var videos: [String: Int] = [:]
    }

    static func suggest(
        from runs: [FeedRun],
        history: [LocalWatchHistory.Entry],
        showShorts: Bool
    ) -> [Video] {
        let watched = Set(history.map { $0.video.id })
        let interests = Self.interests(from: runs, history: history)
        var indices: [String: Int] = [:]
        var candidates: [(video: Video, score: Int)] = []
        for run in runs {
            for video in run.videos where showShorts || !video.isShort {
                guard !watched.contains(video.id) else {
                    continue
                }
                let rank = score(video, topic: run.title, interests: interests)
                if let index = indices[video.id] {
                    candidates[index].score = max(candidates[index].score, rank)
                } else {
                    indices[video.id] = candidates.count
                    candidates.append((video, rank))
                }
            }
        }
        let indexed = candidates.enumerated()
        let ranked = indexed.sorted { left, right in
            if left.element.score == right.element.score {
                return left.offset < right.offset
            }
            return left.element.score > right.element.score
        }
        return ranked.prefix(16).map { $0.element.video }
    }

    private static func interests(
        from runs: [FeedRun],
        history: [LocalWatchHistory.Entry]
    ) -> Interests {
        var interests = Interests()
        var weights: [String: Int] = [:]
        for (index, entry) in history.prefix(40).enumerated() {
            let weight = max(1, 4 - index / 10)
            weights[entry.video.id] = weight
            if let channel = channelKey(entry.video) {
                interests.channels[channel, default: 0] += weight
            }
            for word in keywords(entry.video.title) {
                interests.words[word, default: 0] += weight
            }
        }
        for run in runs {
            let ids = Set(run.videos.map(\.id))
            if let source = run.relatedTo, let weight = weights[source] {
                for id in ids {
                    interests.videos[id, default: 0] += weight
                }
            }
            guard let title = run.title else {
                continue
            }
            interests.topics[title, default: 0] += ids.reduce(0) { $0 + (weights[$1] ?? 0) }
        }
        return interests
    }

    private static func score(_ video: Video, topic: String?, interests: Interests) -> Int {
        let channel = channelKey(video).flatMap { interests.channels[$0] } ?? 0
        let topic = topic.flatMap { interests.topics[$0] } ?? 0
        let title = keywords(video.title).reduce(0) { $0 + min(interests.words[$1] ?? 0, 8) }
        return channel * 8 + topic * 2 + title + 4 * (interests.videos[video.id] ?? 0)
    }

    private static func channelKey(_ video: Video) -> String? {
        if let id = video.channelId, !id.isEmpty {
            return id
        }
        return video.channelName.isEmpty ? nil : video.channelName.lowercased()
    }

    private static func keywords(_ title: String) -> Set<String> {
        let stopWords: Set<String> = ["this", "that", "with", "from", "your", "video", "official"]
        let words = title.lowercased().split { !$0.isLetter && !$0.isNumber }
        let keywords = words.prefix(24).map(String.init).filter {
            $0.count >= 4 && !stopWords.contains($0)
        }
        return Set(keywords)
    }
}
