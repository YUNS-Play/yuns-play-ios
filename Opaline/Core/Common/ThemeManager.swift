import UIKit

// swiftlint:disable redundant_string_enum_value
enum ThemeMode: String {
    case dark = "dark"
    case light = "light"
    case auto = "auto"
}
// swiftlint:enable redundant_string_enum_value

class ThemeManager {
    static let shared = ThemeManager()
    static let didChangeNotification = Notification.Name("ThemeManagerDidChange")

    // Cached resolved colors
    private(set) var background: UIColor = .black
    private(set) var surface: UIColor = UIColor(white: 0.1, alpha: 1)
    private(set) var primaryText: UIColor = .white
    private(set) var secondaryText: UIColor = UIColor(white: 0.55, alpha: 1)
    private(set) var separator: UIColor = UIColor(white: 0.15, alpha: 1)
    private(set) var accent: UIColor = UIColor(red: 0, green: 0.85, blue: 1, alpha: 1)
    private(set) var durationBackground: UIColor = UIColor.black.withAlphaComponent(0.8)
    private(set) var liveBadgeBackground: UIColor = UIColor(red: 1, green: 0, blue: 0, alpha: 0.9)
    private(set) var thumbnailPlaceholder: UIColor = UIColor(white: 0.15, alpha: 1)
    private(set) var newContentDot: UIColor = UIColor(
        red: 62 / 255, green: 166 / 255, blue: 1, alpha: 1
    )
    private(set) var skeletonBase: UIColor = UIColor(white: 0.13, alpha: 1)
    private(set) var skeletonShimmer: UIColor = UIColor(white: 0.22, alpha: 1)
    private(set) var skeletonBlock: UIColor = UIColor(white: 0.18, alpha: 1)
    private(set) var barStyle: UIBarStyle = .black
    private(set) var statusBarStyle: UIStatusBarStyle = .lightContent

    private var resolvedDark = true
    private var boundaryTimer: Timer?

    var themeMode: ThemeMode {
        get {
            let raw = UserDefaults.standard.string(
                forKey: UserDefaultsKeys.Theme.mode
            ) ?? ThemeMode.dark.rawValue
            return ThemeMode(rawValue: raw) ?? .dark
        }
        set {
            UserDefaults.standard.set(newValue.rawValue, forKey: UserDefaultsKeys.Theme.mode)
            rebuildCache()
            applyGlobal()
            scheduleBoundaryRefresh()
            NotificationCenter.default.post(name: ThemeManager.didChangeNotification, object: nil)
        }
    }

    var isDark: Bool {
        get {
            switch themeMode {
            case .dark:
                return true
            case .light:
                return false
            case .auto:
                return autoResolvesDark
            }
        }
        set { themeMode = newValue ? .dark : .light }
    }

    private var autoResolvesDark: Bool {
        if #available(iOS 13.0, *) {
            return UIScreen.main.traitCollection.userInterfaceStyle == .dark
        }
        return Self.scheduleSaysDark(
            hour: Calendar.current.component(.hour, from: Date()),
            start: autoDarkStartHour,
            end: autoDarkEndHour
        )
    }

    var autoDarkStartHour: Int {
        get {
            UserDefaults.standard.object(
                forKey: UserDefaultsKeys.Theme.autoDarkStartHour
            ) as? Int ?? 19
        }
        set {
            UserDefaults.standard.set(
                newValue, forKey: UserDefaultsKeys.Theme.autoDarkStartHour
            )
            refreshAutoTheme()
        }
    }

    var autoDarkEndHour: Int {
        get {
            UserDefaults.standard.object(
                forKey: UserDefaultsKeys.Theme.autoDarkEndHour
            ) as? Int ?? 7
        }
        set {
            UserDefaults.standard.set(
                newValue, forKey: UserDefaultsKeys.Theme.autoDarkEndHour
            )
            refreshAutoTheme()
        }
    }

    private init() {
        rebuildCache()
        scheduleBoundaryRefresh()
    }

    static func scheduleSaysDark(hour: Int, start: Int, end: Int) -> Bool {
        if start == end {
            return false
        }
        if start < end {
            return hour >= start && hour < end
        }
        return hour >= start || hour < end
    }

    @available(iOS 13.0, *)
    static func navChevron(systemName: String) -> UIImage? {
        let cfg = UIImage.SymbolConfiguration(pointSize: 21, weight: .semibold)
        return UIImage(systemName: systemName, withConfiguration: cfg)
    }

    private static func color(_ hex: UInt32) -> UIColor {
    UIColor(
        red: CGFloat((hex >> 16) & 0xFF) / 255.0,
        green: CGFloat((hex >> 8) & 0xFF) / 255.0,
        blue: CGFloat(hex & 0xFF) / 255.0,
        alpha: 1.0
    )
    }

    func refreshAutoTheme() {
        scheduleBoundaryRefresh()
        guard themeMode == .auto, isDark != resolvedDark else {
            return
        }
        rebuildCache()
        applyGlobal()
        NotificationCenter.default.post(
            name: ThemeManager.didChangeNotification, object: nil
        )
    }

    private func scheduleBoundaryRefresh() {
        boundaryTimer?.invalidate()
        boundaryTimer = nil
        if #available(iOS 13.0, *) {
            return
        }
        guard themeMode == .auto else {
            return
        }
        let now = Date()
        let next = [autoDarkStartHour, autoDarkEndHour]
            .compactMap {
                Calendar.current.nextDate(
                    after: now,
                    matching: DateComponents(hour: $0, minute: 0),
                    matchingPolicy: .nextTime
                )
            }
            .min()
        guard let next else {
            return
        }
        let timer = Timer(
            fire: next.addingTimeInterval(1), interval: 0, repeats: false
        ) { [weak self] _ in
            self?.refreshAutoTheme()
        }
        RunLoop.main.add(timer, forMode: .common)
        boundaryTimer = timer
    }

    private func rebuildCache() {
        let dark = isDark
        resolvedDark = dark

        // YUNS Play — Core Colors
        background = Self.color(dark ? 0x080B1C : 0xF4F6FC)
        surface = Self.color(dark ? 0x14182B : 0xFFFFFF)
        primaryText = Self.color(dark ? 0xF5F7FF : 0x101426)
        secondaryText = Self.color(dark ? 0xA0A8C0 : 0x59647C)
        separator = Self.color(dark ? 0x252B43 : 0xDDE2EF)
        accent = Self.color(dark ? 0x00D9FF : 0x2454D8)

        // Video overlays
        durationBackground = UIColor.black.withAlphaComponent(0.8)
        liveBadgeBackground = UIColor(red: 1, green: 0, blue: 0, alpha: 0.9)
        thumbnailPlaceholder = Self.color(dark ? 0x252B43 : 0xE2E6F0)
        newContentDot = Self.color(dark ? 0x00D9FF : 0x2454D8)

        // Loading placeholders
        skeletonBase = Self.color(dark ? 0x14182B : 0xE5E9F3)
        skeletonShimmer = Self.color(dark ? 0x303A55 : 0xF2F4FA)
        skeletonBlock = Self.color(dark ? 0x222A42 : 0xD8DEEB)

        barStyle = dark ? .black : .default
        statusBarStyle = dark ? .lightContent : .default
    }
}

// MARK: - UIKit appearance

extension ThemeManager {
    func applyGlobal() {
        let nav = UINavigationBar.appearance()
        nav.barStyle = barStyle
        nav.barTintColor = background
        nav.tintColor = accent
        nav.titleTextAttributes = InterfaceTypography.titleAttributes(
            color: primaryText,
            role: .prominent,
            size: 17,
            style: .headline
        )

        let tab = UITabBar.appearance()
        tab.barStyle = barStyle
        tab.barTintColor = surface
        tab.tintColor = accent
        tab.unselectedItemTintColor = secondaryText
        if InterfaceTypography.isArabic {
            let item = UITabBarItem.appearance()
            item.setTitleTextAttributes(tabTitleAttributes(selected: false), for: .normal)
            item.setTitleTextAttributes(tabTitleAttributes(selected: true), for: .selected)
        }

        UITextField.appearance().keyboardAppearance = isDark ? .dark : .default
    }

    func tabTitleAttributes(selected: Bool) -> [NSAttributedString.Key: Any] {
        InterfaceTypography.titleAttributes(
            color: selected ? accent : secondaryText,
            role: selected ? .prominent : .standard,
            size: 10,
            style: .caption2
        )
    }
}
