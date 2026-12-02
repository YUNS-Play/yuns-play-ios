import Foundation

final class MyListStore {
    struct Folder: Codable {
        let id: UUID
        let parent: UUID?
        var name: String
        var videos: [Video] = []
    }

    private struct List: Codable {
        var videos: [Video] = []
        var folders: [Folder] = []
    }

    static let shared = MyListStore()
    static let didChange = Notification.Name("MyListStore.didChange")

    private let key = "MyListStore.list.v1"
    private var list = List()

    private init() {
        if let data = UserDefaults.standard.data(forKey: key),
           let saved = try? JSONDecoder().decode(List.self, from: data) {
            list = saved
        }
    }

    func folders(in parent: UUID?) -> [Folder] {
        list.folders.filter { $0.parent == parent }
    }

    func folder(_ id: UUID) -> Folder? {
        list.folders.first { $0.id == id }
    }

    func videos(in id: UUID?) -> [Video] {
        id.map { folder($0)?.videos ?? [] } ?? list.videos
    }

    func createFolder(_ name: String, in parent: UUID?) {
        guard parent == nil || list.folders.contains(where: { $0.id == parent }) else {
            return
        }
        list.folders.append(Folder(id: UUID(), parent: parent, name: name))
        persist()
    }

    func renameFolder(_ id: UUID, to name: String) {
        guard let index = list.folders.firstIndex(where: { $0.id == id }) else {
            return
        }
        list.folders[index].name = name
        persist()
    }

    func deleteFolder(_ id: UUID) {
        var removed: Set<UUID> = []
        var pending = [id]
        while let next = pending.popLast() {
            if removed.insert(next).inserted {
                pending.append(contentsOf: folders(in: next).map(\.id))
            }
        }
        list.folders.removeAll { removed.contains($0.id) }
        persist()
    }

    func save(_ video: Video, in destination: UUID?) {
        guard addReference(video, in: destination) else {
            return
        }
        persist()
    }

    func move(_ video: Video, from source: UUID?, to destination: UUID?) {
        guard source != destination, videos(in: source).contains(where: { $0.id == video.id }),
              addReference(video, in: destination) else {
            return
        }
        remove(video, from: source)
    }

    func remove(_ video: Video, from source: UUID?) {
        if let source {
            guard let index = list.folders.firstIndex(where: { $0.id == source }) else {
                return
            }
            list.folders[index].videos.removeAll { $0.id == video.id }
        } else {
            list.videos.removeAll { $0.id == video.id }
        }
        persist()
    }

    private func addReference(_ video: Video, in destination: UUID?) -> Bool {
        guard !videos(in: destination).contains(where: { $0.id == video.id }) else {
            return false
        }
        if let destination {
            guard let index = list.folders.firstIndex(where: { $0.id == destination }) else {
                return false
            }
            list.folders[index].videos.append(video.localReference)
        } else {
            list.videos.append(video.localReference)
        }
        return true
    }

    private func persist() {
        guard let data = try? JSONEncoder().encode(list) else {
            return
        }
        UserDefaults.standard.set(data, forKey: key)
        NotificationCenter.default.post(name: Self.didChange, object: nil)
    }
}
