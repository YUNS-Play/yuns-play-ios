import UIKit

final class MyListFolderPicker: UITableViewController {
    private let store = MyListStore.shared
    private let parentID: UUID?
    private let video: Video
    private let selectionTitle: String
    private let completion: (UUID?) -> Void

    init(
        parentID: UUID?,
        video: Video,
        selectionTitle: String,
        completion: @escaping (UUID?) -> Void
    ) {
        self.parentID = parentID
        self.video = video
        self.selectionTitle = selectionTitle
        self.completion = completion
        super.init(style: .plain)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) {
        fatalError("init(coder:) is not supported")
    }

    static func save(_ video: Video, from presenter: UIViewController) {
        let selectionTitle = "local.list.chooseFolder".localized
        present(video, from: presenter, selectionTitle: selectionTitle) { destination in
            MyListStore.shared.save(video, in: destination)
        }
    }

    static func present(
        _ video: Video,
        from presenter: UIViewController,
        selectionTitle: String,
        completion: @escaping (UUID?) -> Void
    ) {
        let picker = MyListFolderPicker(
            parentID: nil,
            video: video,
            selectionTitle: selectionTitle,
            completion: completion
        )
        let navigation = UINavigationController(rootViewController: picker)
        navigation.modalPresentationStyle = .formSheet
        presenter.present(navigation, animated: true)
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        title = parentID.flatMap { store.folder($0)?.name } ?? "local.list.title".localized
        if parentID == nil {
            navigationItem.leftBarButtonItem = UIBarButtonItem(
                barButtonSystemItem: .cancel,
                target: self,
                action: #selector(cancel)
            )
        }
        let theme = ThemeManager.shared
        tableView.backgroundColor = theme.background
        tableView.separatorColor = theme.separator
        navigationController?.navigationBar.tintColor = theme.accent
    }

    override func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int {
        store.folders(in: parentID).count + 1
    }

    override func tableView(
        _ tableView: UITableView,
        cellForRowAt indexPath: IndexPath
    ) -> UITableViewCell {
        let cell = UITableViewCell(style: .default, reuseIdentifier: nil)
        let theme = ThemeManager.shared
        cell.backgroundColor = theme.surface
        InterfaceTypography.apply(indexPath.row == 0 ? .prominent : .standard, to: cell.textLabel)
        if indexPath.row == 0 {
            let saved = store.videos(in: parentID).contains { $0.id == video.id }
            cell.textLabel?.text = saved ? "local.list.alreadySaved".localized : selectionTitle
            cell.textLabel?.textColor = saved ? theme.secondaryText : theme.accent
            cell.selectionStyle = saved ? .none : .default
            if saved {
                cell.accessibilityTraits.insert(.notEnabled)
            }
        } else {
            cell.textLabel?.text = store.folders(in: parentID)[indexPath.row - 1].name
            cell.textLabel?.textColor = theme.primaryText
            cell.accessoryType = .disclosureIndicator
        }
        return cell
    }

    override func tableView(_ tableView: UITableView, didSelectRowAt indexPath: IndexPath) {
        tableView.deselectRow(at: indexPath, animated: true)
        if indexPath.row == 0 {
            guard !store.videos(in: parentID).contains(where: { $0.id == video.id }) else {
                return
            }
            completion(parentID)
            dismiss(animated: true)
        } else {
            let folder = store.folders(in: parentID)[indexPath.row - 1]
            let picker = MyListFolderPicker(
                parentID: folder.id,
                video: video,
                selectionTitle: selectionTitle,
                completion: completion
            )
            navigationController?.pushViewController(picker, animated: true)
        }
    }

    @objc
    private func cancel() {
        dismiss(animated: true)
    }
}
