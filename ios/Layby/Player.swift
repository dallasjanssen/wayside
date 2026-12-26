import AVFoundation
import MediaPlayer
import UIKit

/// Plays a station; shows it on the lock screen, in Control Center and on CarPlay's Now Playing screen.
@MainActor
final class Player: NSObject, ObservableObject, AVPlayerItemMetadataOutputPushDelegate {
    static let shared = Player()

    @Published private(set) var station: Station?
    @Published private(set) var song: String = ""
    @Published private(set) var playing = false

    private let player = AVPlayer()
    private var artwork: MPMediaItemArtwork?
    private var lastKey = "last_station"

    private override init() {
        super.init()
        let rc = MPRemoteCommandCenter.shared()
        rc.playCommand.addTarget { [weak self] _ in self?.resume(); return .success }
        rc.pauseCommand.addTarget { [weak self] _ in self?.pause(); return .success }
        rc.togglePlayPauseCommand.addTarget { [weak self] _ in self?.toggle(); return .success }
        rc.stopCommand.addTarget { [weak self] _ in self?.pause(); return .success }
        if let d = UserDefaults.standard.data(forKey: lastKey), let s = try? JSONDecoder().decode(Station.self, from: d) {
            station = s
        }
    }

    func play(_ s: Station) {
        guard let url = URL(string: s.url) else { return }
        // Off the main thread: activating the audio session can take a moment.
        DispatchQueue.global(qos: .userInitiated).async {
            try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default)
            try? AVAudioSession.sharedInstance().setActive(true)
        }
        let item = AVPlayerItem(url: url)
        let out = AVPlayerItemMetadataOutput(identifiers: nil)
        out.setDelegate(self, queue: .main)
        item.add(out)
        player.replaceCurrentItem(with: item)
        player.play()
        station = s; song = ""; playing = true; artwork = nil
        if let d = try? JSONEncoder().encode(s) { UserDefaults.standard.set(d, forKey: lastKey) }
        updateInfo()
        loadArtwork(s)
        changed()
    }

    func toggle() { playing ? pause() : resume() }
    func pause() { player.pause(); playing = false; updateInfo(); changed() }
    func resume() {
        if player.currentItem == nil, let s = station { play(s); return }
        player.play(); playing = true; updateInfo(); changed()
    }

    private func changed() { NotificationCenter.default.post(name: .laybyPlayerChanged, object: nil) }

    // The song now on air, from the stream's own metadata (ICY StreamTitle or ID3), when the station sends it.
    nonisolated func metadataOutput(_ output: AVPlayerItemMetadataOutput, didOutputTimedMetadataGroups groups: [AVTimedMetadataGroup],
                                    from track: AVPlayerItemTrack?) {
        let items = groups.flatMap { $0.items }
        Task { @MainActor in
            var title = ""
            for i in items {
                if let v = try? await i.load(.stringValue), !v.isEmpty { title = v; break }
            }
            guard !title.isEmpty, title != self.song else { return }
            self.song = title
            self.updateInfo()
            self.changed()
        }
    }

    private func updateInfo() {
        guard let s = station else { MPNowPlayingInfoCenter.default().nowPlayingInfo = nil; return }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: song.isEmpty ? s.name : song,
            MPMediaItemPropertyArtist: song.isEmpty ? tr("Radio") : s.name,
            MPNowPlayingInfoPropertyIsLiveStream: true,
            MPNowPlayingInfoPropertyPlaybackRate: playing ? 1.0 : 0.0,
        ]
        if let a = artwork { info[MPMediaItemPropertyArtwork] = a }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
        MPNowPlayingInfoCenter.default().playbackState = playing ? .playing : .paused
    }

    private func loadArtwork(_ s: Station) {
        Task {
            guard let img = await Images.load(s.favicon) else { return }
            guard self.station?.id == s.id else { return }
            self.artwork = MPMediaItemArtwork(boundsSize: img.size) { _ in img }
            self.updateInfo()
        }
    }
}

/// Station logos, small and cached in memory.
enum Images {
    private static let cache = NSCache<NSString, UIImage>()
    static func load(_ s: String) async -> UIImage? {
        // Only https: plain http is blocked by iOS outside audio and video, so http logos are tried over https.
        let https = s.hasPrefix("http://") ? "https://" + s.dropFirst(7) : s
        guard !https.isEmpty, let url = URL(string: https), url.scheme == "https" else { return nil }
        if let c = cache.object(forKey: s as NSString) { return c }
        var r = URLRequest(url: url); r.timeoutInterval = 8
        guard let res = try? await URLSession.shared.data(for: r), let img = UIImage(data: res.0) else { return nil }
        cache.setObject(img, forKey: s as NSString)
        return img
    }
}
