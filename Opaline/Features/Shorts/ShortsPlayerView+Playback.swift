import AVFoundation
import UIKit

// MARK: - PlaybackContext

extension ShortsPlayerView: PlaybackContext {
    func attachPrepared(_ prepared: PreparedPlayback, resumeAt: CMTime?) {
        play(entry: Entry(
            videoId: facade.currentVideoId ?? "",
            item: prepared.item,
            source: facade.activeVideoSource,
            loader: prepared.resourceLoader,
            startsAt: prepared.startsAt
        ))
    }

    func updateStatusLabel(_ text: String) {
        statusLabel.text = text
    }

    func showPlaybackError(_ message: String) {
        statusLabel.text = message
        // Nothing will draw, so stop waiting for a frame — the message lives
        // in this view and would stay invisible behind the hidden alpha.
        awaitedItem = nil
        alpha = 1
    }

    func startObservingPlayerItem(_ item: AVPlayerItem) {}

    func stopObservingPlayerItem(_ item: AVPlayerItem) {}

    func setCaptionTracks(_ tracks: [SubtitleTrack]) {}
}

// MARK: - Layer, gravity and progress

extension ShortsPlayerView {
    /// Fills its region unless the short is far off its shape. The region is
    /// the screen down to the tab bar, which the official app fills: a 9:16
    /// short gives up about a tenth of its width there, a crop it survives.
    /// A square one would give up half its height, so that is fitted instead.
    /// A landscape region — an iPad on its side — never fills: the crop there
    /// eats most of a portrait short, so it is fitted and takes side bands.
    func applyGravity() {
        guard let size = player.currentItem?.presentationSize,
              size.width > 0, size.height > 0,
              bounds.width > 0, bounds.height > bounds.width else {
            setGravity(.resizeAspect)
            return
        }
        let fits = size.height / size.width
            >= bounds.height / bounds.width * Self.minFillRatio
        setGravity(fits ? .resizeAspectFill : .resizeAspect)
    }

    /// Actions off: otherwise this is a quarter-second zoom that plays out
    /// after the layer is revealed rather than before it.
    func setGravity(_ gravity: AVLayerVideoGravity) {
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        playerLayer?.videoGravity = gravity
        CATransaction.commit()
    }

    func setupTimeObserver() {
        // Short interval because this also drives the reveal of the new
        // short — at 0.25s the poster lingers visibly after the swipe.
        let interval = CMTime(seconds: 0.05, preferredTimescale: 600)
        timeObserver = player.addPeriodicTimeObserver(
            forInterval: interval, queue: .main
        ) { [weak self] time in
            self?.reportProgress(at: time)
        }
    }

    private func reportProgress(at time: CMTime) {
        guard !isSeekingResume else {
            return
        }
        if time.seconds > 0, resumeIfNeeded(from: time.seconds) {
            return
        }
        // The awaited item is current and its clock has moved off zero: it is
        // decoding, so the layer no longer holds the previous short's frame.
        if let awaited = awaitedItem, player.currentItem === awaited,
           time.seconds > 0 {
            awaitedItem = nil
            applyGravity()
            alpha = 1
        }
        guard let duration = player.currentItem?.duration,
              duration.isNumeric, duration.seconds > 0 else {
            onProgress?(0)
            return
        }
        let fraction = time.seconds / duration.seconds
        onProgress?(fraction)
        if let entry = entries.first, entry.item === player.currentItem,
           player.rate > 0, fraction > 0 {
            onWatched?(entry.videoId, fraction)
        }
    }

    private func resumeIfNeeded(from currentTime: Double) -> Bool {
        guard resumePending, let entry = entries.first, entry.item === player.currentItem,
              entry.item.duration.isNumeric else {
            return false
        }
        resumePending = false
        guard (entry.startsAt ?? 0) <= 1,
              let seconds = WatchProgressStore.shared.resumeSeconds(
                  forVideoId: entry.videoId,
                  duration: entry.item.duration.seconds,
                  respectsQueue: false
              ), abs(seconds - currentTime) > 1 else {
            return false
        }
        isSeekingResume = true
        player.seek(to: CMTime(seconds: seconds, preferredTimescale: 600)) { [weak self] _ in
            DispatchQueue.main.async {
                guard let self, self.player.currentItem === entry.item else {
                    return
                }
                self.isSeekingResume = false
            }
        }
        return true
    }

    func setupStatusLabel() {
        statusLabel.translatesAutoresizingMaskIntoConstraints = false
        statusLabel.textColor = .white
        statusLabel.font = .systemFont(ofSize: 13)
        statusLabel.textAlignment = .center
        statusLabel.numberOfLines = 2
        addSubview(statusLabel)
        NSLayoutConstraint.activate([
            statusLabel.centerXAnchor.constraint(equalTo: centerXAnchor),
            statusLabel.centerYAnchor.constraint(equalTo: centerYAnchor),
            statusLabel.leadingAnchor.constraint(
                greaterThanOrEqualTo: leadingAnchor, constant: 16
            )
        ])
    }
}
