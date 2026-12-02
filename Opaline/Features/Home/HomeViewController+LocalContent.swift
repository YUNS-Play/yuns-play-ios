import UIKit

extension HomeViewController {
    private var canRefreshGuestFeed: Bool {
        !isLoadingMore && loadingRailSections.isEmpty && !isLoadingInitial && !chipDiscoveryActive
            && collectionView?.hasUncommittedUpdates != true
    }

    func observeGuestContentChanges() {
        for name in [LocalWatchHistory.didChange, .showShortsSettingDidChange] {
            NotificationCenter.default.addObserver(
                self,
                selector: #selector(handleLocalHistoryChange),
                name: name,
                object: nil
            )
        }
    }

    func showAllPage(_ page: FeedPage) {
        guard !OAuthClient.shared.isSignedIn else {
            setPage(page)
            return
        }
        let history = localVideos(for: .recent)
        let suggestions = localVideos(for: .suggested)
        var decorated = page
        let shelves = page.shelves ?? [FeedShelf(title: nil, count: page.videos.count)]
        decorated.shelves = [
            FeedShelf(title: HomeCategory.recent.label, count: history.count),
            FeedShelf(title: HomeCategory.suggested.label, count: suggestions.count)
        ] + shelves
        decorated.videos = history + suggestions + page.videos
        setPage(decorated)
    }

    func showLocalCategory(_ kind: HomeCategory.Kind) {
        selectedShelfTitle = nil
        chipTokens = []
        let videos = localVideos(for: kind)
        setPage(FeedPage(videos: videos, continuation: nil))
        endRefreshing()
        let emptyKey = kind == .recent ? "local.history.empty" : "local.suggestions.empty"
        errorLabel.text = emptyKey.localized
        errorLabel.isHidden = !videos.isEmpty
    }

    @objc
    private func handleLocalHistoryChange() {
        guard !OAuthClient.shared.isSignedIn else {
            return
        }
        switch categories[selectedCategoryIndex].kind {
        case .recent:
            showLocalCategory(.recent)
        case .suggested:
            showLocalCategory(.suggested)
        case .feed where canRefreshGuestFeed:
            restoreAllFeed()
            if videoCount > 0 {
                signInEmptyView.isHidden = true
            }
        case .feed where !guestRefreshScheduled:
            guestRefreshScheduled = true
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { [weak self] in
                self?.guestRefreshScheduled = false
                self?.handleLocalHistoryChange()
            }
        default:
            break
        }
    }

    func fetchGuestDiscovery(
        at index: Int,
        generation: Int,
        completion: @escaping (FeedPage?) -> Void
    ) {
        let destinations = HomeCategory.destinations
        guard index < 3, destinations.indices.contains(index),
              case .destination(let browseId) = destinations[index].kind else {
            completion(nil)
            return
        }
        service.fetchCategoryFeed(browseId: browseId) { [weak self] result in
            DispatchQueue.main.async {
                guard let self, self.feedGeneration == generation else {
                    return
                }
                guard var page = try? result.get(), !page.videos.isEmpty else {
                    self.fetchGuestDiscovery(
                        at: index + 1,
                        generation: generation,
                        completion: completion
                    )
                    return
                }
                self.categoryCache[browseId] = page
                if page.shelves == nil {
                    page.shelves = [
                        FeedShelf(title: destinations[index].label, count: page.videos.count)
                    ]
                }
                completion(page)
            }
        }
    }

    private func localVideos(for kind: HomeCategory.Kind) -> [Video] {
        let history = LocalWatchHistory.shared.recent
        let showShorts = UserDefaults.standard.bool(forKey: UserDefaultsKeys.Feed.showShorts)
        if kind == .recent {
            let videos = history.lazy.map(\.video).filter { showShorts || !$0.isShort }
            return Array(videos.prefix(20))
        }
        let candidates = feedRuns + cachedCategoryRuns() + cachedRelatedRuns(for: history)
        return LocalRecommendations.suggest(
            from: candidates,
            history: history,
            showShorts: showShorts
        )
    }

    private func cachedCategoryRuns() -> [FeedRun] {
        HomeCategory.destinations.compactMap { category -> FeedRun? in
            guard case .destination(let id) = category.kind,
                  let page = categoryCache[id] else {
                return nil
            }
            return FeedRun(title: category.label, videos: page.videos)
        }
    }

    private func cachedRelatedRuns(for history: [LocalWatchHistory.Entry]) -> [FeedRun] {
        history.prefix(8).compactMap { entry in
            guard let page = cache.cachedWatchPage(videoId: entry.video.id) else {
                return nil
            }
            return FeedRun(
                title: nil,
                videos: Array(page.relatedVideos.prefix(12)),
                relatedTo: entry.video.id
            )
        }
    }
}
