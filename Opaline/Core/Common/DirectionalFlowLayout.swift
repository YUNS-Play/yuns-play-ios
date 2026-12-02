import UIKit

final class DirectionalFlowLayout: UICollectionViewFlowLayout {
    override var flipsHorizontallyInOppositeLayoutDirection: Bool { true }

    static func mirrorFrames(_ views: [UIView], in container: UIView) {
        guard container.effectiveUserInterfaceLayoutDirection == .rightToLeft else {
            return
        }
        for view in views where !view.isHidden {
            view.frame.origin.x = container.bounds.width - view.frame.maxX
        }
    }
}
