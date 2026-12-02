import UIKit

final class MyListViewController: UITableViewController {
    private let store = MyListStore.shared
    private let folderID: UUID?
    private let showsToolbar: Bool

    private var folders: [MyListStore.Folder] { store.folders(in: folderID) }
    private var videos: [Video] { store.videos(in: folderID) }

    init(folderID: UUID? = nil, showsToolbar: Bool = false) {
        self.folderID = folderID
        self.showsToolbar = showsToolbar
        super.init(style: .plain)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) {
        fatalError("init(coder:) is not supported")
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        if showsToolbar {
            ToolbarManager.shared.install(in: self)
        }
        tableView.rowHeight = UITableView.automaticDimension
        tableView.estimatedRowHeight = 54
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(reloadList),
            name: MyListStore.didChange,
            object: nil
        )
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(reloadList),
            name: ThemeManager.didChangeNotification,
            object: nil
        )
        reloadList()
    }

    override func numberOfSections(in tableView: UITableView) -> Int { 2 }

    override func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int {
        section == 0 ? folders.count + 1 : videos.count
    }

    override func tableView(
        _ tableView: UITableView,
        cellForRowAt indexPath: IndexPath
    ) -> UITableViewCell {
        let isVideo = indexPath.section == 1
        let cell = UITableViewCell(style: isVideo ? .subtitle : .default, reuseIdentifier: nil)
        let theme = ThemeManager.shared
        cell.backgroundColor = theme.surface
        cell.tintColor = theme.accent
        cell.textLabel?.textColor = theme.primaryText
        cell.textLabel?.numberOfLines = 0
        InterfaceTypography.apply(.standard, to: cell.textLabel)
        InterfaceTypography.apply(.secondary, to: cell.detailTextLabel, style: .footnote)
        if isVideo {
            let video = videos[indexPath.row]
            cell.textLabel?.text = video.title.isEmpty ? video.id : video.title
            cell.detailTextLabel?.text = video.channelName
            cell.detailTextLabel?.textColor = theme.secondaryText
            cell.accessoryType = .detailButton
        } else if indexPath.row == 0 {
            cell.textLabel?.text = "local.list.newFolder".localized
            cell.textLabel?.textColor = theme.accent
        } else {
            cell.textLabel?.text = folders[indexPath.row - 1].name
            cell.accessoryType = .detailDisclosureButton
        }
        return cell
    }

    override func tableView(_ tableView: UITableView, didSelectRowAt indexPath: IndexPath) {
        tableView.deselectRow(at: indexPath, animated: true)
        if indexPath.section == 1 {
            VideoRouter.shared.open(video: videos[indexPath.row], from: self)
        } else if indexPath.row == 0 {
            editName(of: nil)
        } else {
            let folder = folders[indexPath.row - 1]
            visibleNavigationController?.pushViewController(
                MyListViewController(folderID: folder.id),
                animated: true
            )
        }
    }

    override func tableView(
        _ tableView: UITableView,
        accessoryButtonTappedForRowWith indexPath: IndexPath
    ) {
        guard let cell = tableView.cellForRow(at: indexPath) else {
            return
        }
        if indexPath.section == 1 {
            showVideoActions(videos[indexPath.row], anchor: cell)
        } else if indexPath.row > 0 {
            showFolderActions(folders[indexPath.row - 1], anchor: cell)
        }
    }

    @objc
    private func reloadList() {
        title = folderID.flatMap { store.folder($0)?.name } ?? "local.list.title".localized
        let theme = ThemeManager.shared
        tableView.backgroundColor = theme.background
        tableView.separatorColor = theme.separator
        tableView.reloadData()
    }
}

extension MyListViewController: ScrollableToTop {
    func scrollToTop() {
        tableView.setContentOffset(
            CGPoint(x: 0, y: -tableView.adjustedContentInset.top),
            animated: true
        )
    }
}

// MARK: - Folder and video actions

private extension MyListViewController {
    func showFolderActions(_ folder: MyListStore.Folder, anchor: UIView) {
        let sheet = actions(title: folder.name)
        let rename = UIAlertAction(
            title: "local.list.rename".localized,
            style: .default
        ) { [weak self] _ in
            self?.editName(of: folder)
        }
        let delete = UIAlertAction(
            title: "common.delete".localized,
            style: .destructive
        ) { [weak self] _ in
            self?.confirmDelete(folder)
        }
        sheet.addAction(rename)
        sheet.addAction(delete)
        VideoActionMenu.anchorPopover(sheet, to: anchor)
        present(sheet, animated: true)
    }

    func showVideoActions(_ video: Video, anchor: UIView) {
        let sheet = actions(title: video.title)
        let add = UIAlertAction(
            title: "local.list.addToFolder".localized,
            style: .default
        ) { [weak self] _ in
            guard let self else {
                return
            }
            MyListFolderPicker.save(video, from: self)
        }
        let move = UIAlertAction(
            title: "local.list.move".localized,
            style: .default
        ) { [weak self] _ in
            self?.chooseMoveDestination(for: video)
        }
        let remove = UIAlertAction(
            title: "local.list.remove".localized,
            style: .destructive
        ) { [weak self] _ in
            guard let self else {
                return
            }
            self.store.remove(video, from: self.folderID)
        }
        sheet.addAction(add)
        sheet.addAction(move)
        sheet.addAction(remove)
        VideoActionMenu.anchorPopover(sheet, to: anchor)
        present(sheet, animated: true)
    }

    func chooseMoveDestination(for video: Video) {
        let source = folderID
        MyListFolderPicker.present(
            video,
            from: self,
            selectionTitle: "local.list.moveHere".localized
        ) { destination in
            MyListStore.shared.move(video, from: source, to: destination)
        }
    }

    func editName(of folder: MyListStore.Folder?) {
        let key = folder == nil ? "local.list.newFolder" : "local.list.rename"
        let alert = UIAlertController(title: key.localized, message: nil, preferredStyle: .alert)
        alert.addTextField { field in
            field.text = folder?.name
            field.placeholder = "local.list.folderName".localized
        }
        alert.addAction(UIAlertAction(title: "common.cancel".localized, style: .cancel))
        let save = UIAlertAction(
            title: "common.save".localized,
            style: .default
        ) { [weak self, weak alert] _ in
            guard let self, let text = alert?.textFields?.first?.text else {
                return
            }
            let name = text.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !name.isEmpty else {
                return
            }
            if let folder {
                self.store.renameFolder(folder.id, to: name)
            } else {
                self.store.createFolder(name, in: self.folderID)
            }
        }
        alert.addAction(save)
        present(alert, animated: true)
    }

    func confirmDelete(_ folder: MyListStore.Folder) {
        let alert = UIAlertController(
            title: "local.list.deleteFolder".localized,
            message: "local.list.deleteFolder.message".localized,
            preferredStyle: .alert
        )
        alert.addAction(UIAlertAction(title: "common.cancel".localized, style: .cancel))
        let delete = UIAlertAction(
            title: "common.delete".localized,
            style: .destructive
        ) { [weak self] _ in
            self?.store.deleteFolder(folder.id)
        }
        alert.addAction(delete)
        present(alert, animated: true)
    }

    func actions(title: String) -> UIAlertController {
        let sheet = UIAlertController(title: title, message: nil, preferredStyle: .actionSheet)
        sheet.addAction(UIAlertAction(title: "common.cancel".localized, style: .cancel))
        return sheet
    }
}
