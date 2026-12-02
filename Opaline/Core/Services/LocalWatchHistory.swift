import UIKit

final class LocalWatchHistory {
    struct Entry: Codable {
        let video: Video
        let watchedAt: Date
        let fraction: Double
    }

    static let shared = LocalWatchHistory()
    static let didChange = Notification.Name("LocalWatchHistory.didChange")

    private let key = "LocalWatchHistory.entries.v1"
    private let lock = NSLock()
    private var entries: [Entry] = []
    private var lastWrite = Date.distantPast
    private var dirty = false

    var recent: [Entry] {
        lock.lock()
        defer { lock.unlock() }
        return entries
    }

    private init() {
        if let data = UserDefaults.standard.data(forKey: key),
           let saved = try? JSONDecoder().decode([Entry].self, from: data) {
            entries = saved
        }
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(flush),
            name: UIApplication.didEnterBackgroundNotification,
            object: nil
        )
    }

    func record(_ video: Video, fraction: Double) {
        guard fraction.isFinite, fraction >= 0 else {
            return
        }
        let fraction = min(fraction, 1)
        let now = Date()
        lock.lock()
        let index = entries.firstIndex { $0.video.id == video.id }
        let previous = index.map { entries[$0] }
        let metadata = video.title.isEmpty ? previous?.video ?? video : video
        let updatedMetadata = previous?.video.title != metadata.title
        guard previous?.fraction != fraction || index != 0 || updatedMetadata else {
            lock.unlock()
            return
        }
        if let index {
            entries.remove(at: index)
        }
        let reference = updatedMetadata ? metadata.localReference : (previous?.video ?? metadata)
        entries.insert(Entry(video: reference, watchedAt: now, fraction: fraction), at: 0)
        entries.removeLast(max(0, entries.count - 200))
        dirty = true
        let finished = fraction >= 0.97 && (previous?.fraction ?? 0) < 0.97
        if index != 0 || finished || updatedMetadata || now.timeIntervalSince(lastWrite) >= 5 {
            writeLocked()
        }
        lock.unlock()
        if index != 0 || updatedMetadata {
            notifyChange()
        }
    }

    func progress(for videoId: String) -> WatchProgress? {
        lock.lock()
        defer { lock.unlock() }
        let entry = entries.first { $0.video.id == videoId }
        return entry.map { WatchProgress(fraction: $0.fraction) }
    }

    func clear() {
        lock.lock()
        entries.removeAll()
        dirty = false
        UserDefaults.standard.removeObject(forKey: key)
        lock.unlock()
        notifyChange()
    }

    @objc
    func flush() {
        lock.lock()
        defer { lock.unlock() }
        if dirty {
            writeLocked()
        }
    }

    private func writeLocked() {
        guard let data = try? JSONEncoder().encode(entries) else {
            return
        }
        UserDefaults.standard.set(data, forKey: key)
        lastWrite = Date()
        dirty = false
    }

    private func notifyChange() {
        DispatchQueue.main.async {
            NotificationCenter.default.post(name: Self.didChange, object: nil)
        }
    }
}
