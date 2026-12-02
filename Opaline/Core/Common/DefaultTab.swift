import Foundation

/// The tab the app opens on. The raw value is the `UITabBarItem.tag` of the
/// matching tab — cases are declared in tab-bar order, not tag order.
enum DefaultTab: Int, CaseIterable {
    case home = 0
    case myList = 4
    case shorts = 3
    case library = 2

    /// Shorts is offered only while its tab exists.
    static var available: [DefaultTab] {
        allCases.filter {
            $0 != .shorts
                || UserDefaults.standard.bool(forKey: UserDefaultsKeys.Feed.showShorts)
        }
    }

    static var selected: DefaultTab {
        get {
            let raw = UserDefaults.standard.integer(
                forKey: UserDefaultsKeys.Feed.defaultTab
            )
            // Legacy Subscriptions tag 1 and unknown values fall back to Home.
            let stored = DefaultTab(rawValue: raw) ?? .home
            // Shorts may have been turned off since — its tab is gone, so
            // the launch tab and the settings row both fall back to Home.
            return available.contains(stored) ? stored : .home
        }
        set {
            UserDefaults.standard.set(
                newValue.rawValue,
                forKey: UserDefaultsKeys.Feed.defaultTab
            )
        }
    }

    var tabTag: Int { rawValue }

    var displayName: String {
        switch self {
        case .home:
            return "home.title".localized
        case .myList:
            return "local.list.title".localized
        case .shorts:
            return "shorts.shelf.title".localized
        case .library:
            return "library.title".localized
        }
    }
}
