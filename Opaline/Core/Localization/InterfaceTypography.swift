import UIKit

enum InterfaceTypography {
    enum Role: String {
        case secondary = "Alexandria-ExtraLight"
        case standard = "Alexandria-Light"
        case prominent = "Alexandria-Regular"

        var fallbackWeight: UIFont.Weight {
            self == .prominent ? .semibold : .regular
        }
    }

    static var isArabic: Bool { AppLanguage.effective == .arabic }

    private static var layoutDirection: UISemanticContentAttribute {
        if isArabic {
            return .forceRightToLeft
        }
        return AppLanguage.override == nil ? .unspecified : .forceLeftToRight
    }

    static func applyLayout(to window: UIWindow?) {
        let direction = layoutDirection
        window?.semanticContentAttribute = direction
        UINavigationBar.appearance().semanticContentAttribute = direction
        UITabBar.appearance().semanticContentAttribute = direction
    }

    static func apply(
        _ role: Role,
        to label: UILabel?,
        style: UIFont.TextStyle = .body
    ) {
        guard isArabic, let label else {
            return
        }
        let size = label.font?.pointSize ?? UIFont.systemFontSize
        label.font = font(role, size: size, style: style)
        label.adjustsFontForContentSizeCategory = true
    }

    static func apply(
        _ role: Role,
        to textView: UITextView,
        style: UIFont.TextStyle = .body
    ) {
        guard isArabic else {
            return
        }
        let size = textView.font?.pointSize ?? UIFont.systemFontSize
        textView.font = font(role, size: size, style: style)
        textView.adjustsFontForContentSizeCategory = true
    }

    static func titleAttributes(
        color: UIColor,
        role: Role,
        size: CGFloat,
        style: UIFont.TextStyle
    ) -> [NSAttributedString.Key: Any] {
        var attributes: [NSAttributedString.Key: Any] = [.foregroundColor: color]
        if isArabic {
            attributes[.font] = font(role, size: size, style: style)
        }
        return attributes
    }

    static func font(_ role: Role, size: CGFloat, style: UIFont.TextStyle) -> UIFont {
        let base = UIFont(name: role.rawValue, size: size)
            ?? .systemFont(ofSize: size, weight: role.fallbackWeight)
        return UIFontMetrics(forTextStyle: style).scaledFont(for: base)
    }
}
