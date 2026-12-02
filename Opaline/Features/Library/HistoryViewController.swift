import UIKit

final class HistoryViewController: UIViewController {
    static let skeletonCount = 6
    private let service: HistoryService
    let cache: AppCache
    let channelViewControllerFactory: (
        String,
        String
    ) -> UIViewController
    let videoRouter: VideoRouter
    var videos: [Video] = []
    var continuationToken: String?
    var isLoadingMore = false
    var isLoadingInitial = true
    let tableView = UITableView()
    private let spinner = UIActivityIndicatorView(style: .white)
    private let emptyLabel = UILabel()
    private lazy var topBarHider = TopBarAutoHider(owner: self)

    init(
        service: HistoryService,
        cache: AppCache = .shared,
        channelViewControllerFactory: @escaping (
            String,
            String
        ) -> UIViewController,
        videoRouter: VideoRouter = .shared
    ) {
        self.service = service
        self.cache = cache
        self.channelViewControllerFactory = channelViewControllerFactory
        self.videoRouter = videoRouter
        super.init(nibName: nil, bundle: nil)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        title = "library.history".localized
        setupTableView()
        setupSpinner()
        setupEmpty()
        setupLocalHistory()
        applyTheme()
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(applyTheme),
            name: ThemeManager.didChangeNotification,
            object: nil
        )
        if OAuthClient.shared.isSignedIn {
            loadFromCacheThenFetch()
        }
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        topBarHider.showBars()
    }

    func scrollViewDidScroll(_ scrollView: UIScrollView) {
        guard scrollView === tableView else {
            return
        }
        topBarHider.handleScroll(scrollView)
    }
}

// MARK: - View setup

private extension HistoryViewController {
    func setupTableView() {
        tableView.register(
            SubscriptionVideoCell.self,
            forCellReuseIdentifier: SubscriptionVideoCell.reuseId
        )
        tableView.dataSource = self
        tableView.delegate = self
        // Heights come from `heightForRowAt`; the estimate keeps the table
        // asking only for visible rows instead of all of them on reload.
        tableView.estimatedRowHeight = 220
        tableView.separatorStyle = .none
        tableView.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(tableView)
        NSLayoutConstraint.activate([
            tableView.topAnchor.constraint(equalTo: view.topAnchor),
            tableView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            tableView.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            tableView.bottomAnchor.constraint(equalTo: view.bottomAnchor)
        ])
        let refresh = UIRefreshControl()
        refresh.addTarget(self, action: #selector(handleRefresh), for: .valueChanged)
        tableView.refreshControl = refresh
    }

    func setupSpinner() {
        spinner.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(spinner)
        NSLayoutConstraint.activate([
            spinner.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            spinner.centerYAnchor.constraint(equalTo: view.centerYAnchor)
        ])
        spinner.startAnimating()
    }

    func setupEmpty() {
        emptyLabel.textColor = .lightGray
        emptyLabel.font = UIFont.systemFont(ofSize: 15)
        emptyLabel.textAlignment = .center
        emptyLabel.numberOfLines = 0
        emptyLabel.isHidden = true
        emptyLabel.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(emptyLabel)
        NSLayoutConstraint.activate([
            emptyLabel.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            emptyLabel.centerYAnchor.constraint(equalTo: view.centerYAnchor),
            emptyLabel.leadingAnchor.constraint(equalTo: view.leadingAnchor, constant: 32),
            emptyLabel.trailingAnchor.constraint(equalTo: view.trailingAnchor, constant: -32)
        ])
    }
}

extension HistoryViewController {
    func reloadLocalHistory() {
        spinner.stopAnimating()
        tableView.refreshControl?.endRefreshing()
        isLoadingInitial = false
        isLoadingMore = false
        continuationToken = nil
        videos = LocalWatchHistory.shared.recent.map(\.video)
        emptyLabel.text = "local.history.empty".localized
        emptyLabel.isHidden = !videos.isEmpty
        tableView.reloadData()
    }
}

private extension HistoryViewController {
    // MARK: - Theme

    @objc
    func applyTheme() {
        let theme = ThemeManager.shared
        view.backgroundColor = theme.background
        tableView.backgroundColor = theme.background
        tableView.separatorColor = theme.separator
        tableView.tableHeaderView?.tintColor = theme.accent
        if let rc = tableView.refreshControl {
            rc.tintColor = theme.secondaryText
        }
        tableView.reloadData()
    }

    // MARK: - Data

    /// Show cached data immediately, then silently refresh in background.
    func loadFromCacheThenFetch() {
        cache.loadHistoryFeed { [weak self] cached in
            guard let self, OAuthClient.shared.isSignedIn else {
                return
            }
            if let cached, !cached.videos.isEmpty {
                self.isLoadingInitial = false
                self.spinner.stopAnimating()
                self.videos = cached.videos
                self.continuationToken = cached.continuation
                self.tableView.reloadData()
                self.fetchHistory(showSpinner: false)
            } else {
                self.fetchHistory(showSpinner: true)
            }
        }
    }

    func fetchHistory(showSpinner: Bool) {
        if showSpinner {
            isLoadingInitial = true
            spinner.startAnimating()
        }
        service.fetchHistory { [weak self] result in
            DispatchQueue.main.async {
                guard OAuthClient.shared.isSignedIn else {
                    return
                }
                self?.spinner.stopAnimating()
                self?.tableView.refreshControl?.endRefreshing()
                self?.isLoadingInitial = false
                switch result {
                case .success(let page):
                    self?.applyHistoryPage(page)
                case .failure(let error):
                    self?.handleHistoryError(error)
                }
            }
        }
    }

    @objc
    func handleRefresh() {
        guard OAuthClient.shared.isSignedIn else {
            reloadLocalHistory()
            return
        }
        cache.clearHistoryFeed()
        fetchHistory(showSpinner: false)
    }
}

// MARK: - History pagination

extension HistoryViewController {
    func loadMore() {
        guard let continuation = continuationToken, !isLoadingMore else {
            return
        }
        isLoadingMore = true
        OAuthClient.shared.validToken { [weak self] result in
            guard let self, case .success(let token) = result else {
                self?.isLoadingMore = false
                return
            }
            self.fetchNextPage(continuation: continuation, token: token)
        }
    }

    private func fetchNextPage(continuation: String, token: String) {
        service.fetchHistoryNextPage(
            continuation: continuation,
            token: token
        ) { [weak self] result in
            DispatchQueue.main.async {
                guard OAuthClient.shared.isSignedIn else {
                    return
                }
                self?.isLoadingMore = false
                if case .success(let page) = result {
                    self?.applyNextPage(page)
                }
            }
        }
    }
}

extension HistoryViewController: ScrollableToTop {
    func scrollToTop() {
        topBarHider.showBars()
        tableView.setContentOffset(
            CGPoint(x: 0, y: -tableView.adjustedContentInset.top),
            animated: true
        )
    }
}

private extension HistoryViewController {
    func applyHistoryPage(_ page: FeedPage) {
        cache.setHistoryFeed(page)
        videos = page.videos
        continuationToken = page.continuation
        emptyLabel.isHidden = !page.videos.isEmpty
        if page.videos.isEmpty {
            emptyLabel.text = "library.history.empty".localized
        }
        tableView.reloadData()
    }

    func handleHistoryError(_ error: Error) {
        AppLog.log("History", "error: \(error)")
        if videos.isEmpty {
            emptyLabel.text = "library.history.loadFailed".localized
            emptyLabel.isHidden = false
        }
        tableView.reloadData()
    }

    func applyNextPage(_ page: FeedPage) {
        let startIndex = videos.count
        videos.append(contentsOf: page.videos)
        continuationToken = page.continuation
        let indexPaths = (startIndex..<videos.count).map {
            IndexPath(row: $0, section: 0)
        }
        UIView.performWithoutAnimation {
            tableView.insertRows(at: indexPaths, with: .none)
        }
        let updated = FeedPage(
            videos: videos,
            continuation: continuationToken
        )
        cache.setHistoryFeed(updated)
    }
}
