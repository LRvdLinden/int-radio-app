import SwiftUI

#if canImport(GoogleCast) && os(iOS)
import GoogleCast

/// Chromecast (alleen iPhone/iPad), via de Google Cast iOS SDK (Swift Package `google-cast-ios-sdk`, product
/// GoogleCastDynamic; zie apple/project.yml). Default Media Receiver (`CC1AD845`), geen sleutels.
/// - verbinden: de huidige zender (stream-URL, contentType volgens de codec, live) met titel = zender,
///   subtitel = "Titel - Artiest", afbeelding = hoes of logo naar de receiver; de lokale speler stopt;
/// - zolang de sessie loopt gaan afspelen/pauze/stop en zender wisselen naar de receiver (RadioPlayer);
/// - verbreken: lokaal verder (als hij speelde).
/// Afleveringen van podcasts blijven lokaal spelen.
final class CastController: NSObject, ObservableObject, GCKSessionManagerListener, GCKRemoteMediaClientListener {
    static let shared = CastController()

    /// Is er een Cast-sessie verbonden?
    @Published private(set) var isConnected = false

    private var configured = false

    /// Eén keer bij het starten van de app (TunrApp.init)
    static func setup() {
        guard !shared.configured else { return }
        shared.configured = true
        let criteria = GCKDiscoveryCriteria(applicationID: kGCKDefaultMediaReceiverApplicationID)
        let options = GCKCastOptions(discoveryCriteria: criteria)
        options.physicalVolumeButtonsWillControlDeviceVolume = true
        GCKCastContext.setSharedInstanceWith(options)
        GCKCastContext.sharedInstance().sessionManager.add(shared)
    }

    private var session: GCKCastSession? {
        guard configured else { return nil }
        return GCKCastContext.sharedInstance().sessionManager.currentCastSession
    }

    private var client: GCKRemoteMediaClient? { session?.remoteMediaClient }

    // MARK: - Bediening (vanuit RadioPlayer)

    /// Zender naar de receiver sturen
    func load(_ s: Station, url: URL, nowPlaying: String, artwork: URL?, autoplay: Bool) {
        guard let client else { return }
        let metadata = GCKMediaMetadata(metadataType: .generic)
        metadata.setString(s.displayName, forKey: kGCKMetadataKeyTitle)
        if let p = ArtworkLookup.split(nowPlaying) {
            metadata.setString(p.title + " - " + p.artist, forKey: kGCKMetadataKeySubtitle)
        } else if !nowPlaying.isEmpty {
            metadata.setString(nowPlaying, forKey: kGCKMetadataKeySubtitle)
        } else if !s.genreLine.isEmpty {
            metadata.setString(s.genreLine, forKey: kGCKMetadataKeySubtitle)
        }
        if let image = artwork ?? LogoSources.candidates(for: s).first {
            metadata.addImage(GCKImage(url: image, width: 600, height: 600))
        }
        let builder = GCKMediaInformationBuilder(contentURL: url)
        builder.streamType = .live
        builder.contentType = Self.contentType(for: s, url: url)
        builder.metadata = metadata
        let options = GCKMediaLoadOptions()
        options.autoplay = autoplay
        client.loadMedia(builder.build(), with: options)
    }

    func play() { client?.play() }
    func pause() { client?.pause() }
    func stop() { client?.stop() }

    /// MIME-type volgens de codec uit Radio Browser (standaard audio/mpeg)
    static func contentType(for s: Station, url: URL) -> String {
        if s.hls || url.pathExtension.lowercased() == "m3u8" { return "application/x-mpegURL" }
        let codec = s.codec.lowercased()
        if codec.contains("aac") { return "audio/aac" }
        if codec.contains("ogg") || codec.contains("vorbis") { return "audio/ogg" }
        if codec.contains("opus") { return "audio/ogg" }
        if codec.contains("flac") { return "audio/flac" }
        return "audio/mpeg"
    }

    // MARK: - GCKSessionManagerListener

    func sessionManager(_ sessionManager: GCKSessionManager, didStart session: GCKSession) {
        connected(session)
    }

    func sessionManager(_ sessionManager: GCKSessionManager, didResumeSession session: GCKSession) {
        connected(session)
    }

    func sessionManager(_ sessionManager: GCKSessionManager, didEnd session: GCKSession, withError error: Error?) {
        disconnected()
    }

    func sessionManager(_ sessionManager: GCKSessionManager, didFailToStart session: GCKSession, withError error: Error) {
        disconnected()
    }

    func sessionManager(_ sessionManager: GCKSessionManager, didSuspend session: GCKSession,
                        with reason: GCKConnectionSuspendReason) {
        // de SDK probeert zelf opnieuw te verbinden; lukt dat niet, dan volgt didEnd
    }

    private func connected(_ session: GCKSession) {
        session.remoteMediaClient?.add(self)
        Task { @MainActor in
            guard !self.isConnected else { return }
            self.isConnected = true
            RadioPlayer.shared.castDidConnect()
        }
    }

    private func disconnected() {
        Task { @MainActor in
            guard self.isConnected else { return }
            self.isConnected = false
            RadioPlayer.shared.castDidDisconnect()
        }
    }

    // MARK: - GCKRemoteMediaClientListener

    func remoteMediaClient(_ client: GCKRemoteMediaClient, didUpdate mediaStatus: GCKMediaStatus?) {
        guard let status = mediaStatus else { return }
        let state: PlaybackState?
        switch status.playerState {
        case .playing: state = .playing
        case .paused: state = .paused
        case .buffering, .loading: state = .loading
        case .idle: state = status.idleReason == .error ? .failed : nil
        default: state = nil
        }
        guard let state else { return }
        Task { @MainActor in RadioPlayer.shared.castStateChanged(state) }
    }
}

/// Cast-knop (GCKUICastButton) naast de AirPlay-knop in de speler
struct CastButton: UIViewRepresentable {
    func makeUIView(context: Context) -> GCKUICastButton {
        let b = GCKUICastButton(frame: CGRect(x: 0, y: 0, width: 24, height: 24))
        b.tintColor = .white
        return b
    }
    func updateUIView(_ uiView: GCKUICastButton, context: Context) {}
}
#endif

#if os(iOS) && !canImport(GoogleCast)
#error("GoogleCast ontbreekt in de iOS-build (controle, tijdelijk)")
#endif
