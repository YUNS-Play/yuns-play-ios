import UIKit

extension HistoryViewController {
    func setupLocalHistory() {
        let button = UIButton(type: .system)
        button.setTitle("local.history.clear".localized, for: .normal)
        button.frame.size.height = 44
        button.addTarget(self, action: #selector(clearLocalHistory), for: .touchUpInside)
        tableView.tableHeaderView = button
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(localHistoryDidChange),
            name: LocalWatchHistory.didChange,
            object: nil
        )
        localHistoryDidChange()
    }

    @objc
    private func localHistoryDidChange() {
        if let button = tableView.tableHeaderView as? UIButton {
            button.isEnabled = !LocalWatchHistory.shared.recent.isEmpty
        }
        if !OAuthClient.shared.isSignedIn {
            reloadLocalHistory()
        }
    }

    @objc
    private func clearLocalHistory() {
        let alert = UIAlertController(
            title: "local.history.clear".localized,
            message: "local.history.clear.message".localized,
            preferredStyle: .alert
        )
        alert.addAction(UIAlertAction(title: "common.cancel".localized, style: .cancel))
        alert.addAction(UIAlertAction(title: "common.delete".localized, style: .destructive) { _ in
            LocalWatchHistory.shared.clear()
        })
        present(alert, animated: true)
    }
}
