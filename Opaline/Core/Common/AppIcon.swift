import UIKit

/// The app icon the user forced, if any.
///
/// `auto` sets no alternate icon at all — from iOS 18 the system picks the
/// light or dark artwork from the asset catalog itself, so there is nothing
/// to do. Older systems restore the primary light artwork.
enum AppIcon: String, CaseIterable {
    case auto = "auto"
    case light = "AppIconLight"
    case dark = "AppIconDark"
    case clearLight = "AppIconClearLight"
    case clearDark = "AppIconClearDark"

    /// What the system currently shows, mapped back onto our options.
    static var selected: AppIcon {
        let name = UIApplication.shared.alternateIconName
        return name.flatMap(AppIcon.init(rawValue:)) ?? .auto
    }

    var alternateIconName: String? {
        self == .auto ? nil : rawValue
    }

    /// The artwork, for the picker rows. Auto has none of its own — it
    /// follows the system appearance on iOS 18 and later.
    var previewImage: UIImage? {
        guard self == .auto else {
            return UIImage(named: rawValue)
        }
        if #available(iOS 18.0, *), UIScreen.main.traitCollection.userInterfaceStyle == .dark {
            return UIImage(named: Self.dark.rawValue)
        }
        return UIImage(named: Self.light.rawValue)
    }

    var displayName: String {
        switch self {
        case .auto:
            return "settings.theme.auto".localized
        case .light:
            return "settings.theme.light".localized
        case .dark:
            return "settings.theme.dark".localized
        case .clearLight:
            return "settings.appIcon.clearLight".localized
        case .clearDark:
            return "settings.appIcon.clearDark".localized
        }
    }

    /// iOS shows its own confirmation alert on every change — unavoidable
    /// through the public API, so the completion only logs failures.
    func apply() {
        guard UIApplication.shared.supportsAlternateIcons else {
            AppLog.log("Icon", "alternate icons unsupported")
            return
        }
        UIApplication.shared.setAlternateIconName(alternateIconName) { error in
            if let error {
                AppLog.log("Icon", "app icon \(self.rawValue) failed: \(error)")
            }
        }
    }
}
