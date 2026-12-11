import SwiftUI
import ImageIO
#if canImport(UIKit)
import UIKit
#elseif canImport(AppKit)
import AppKit
#endif

// Advertenties (tunr-beheer/docs/CONTRACT.md, Advertenties). Lijst van `{statsURL}/functions/v1/ads`, beheerd in
// beheer.tunr.online. Drie plekken met een vast formaat: discover (1200×300), player (1200×200), library (1200×300).
// Geen install-id, geen tracking: alleen een klik telt anoniem via de doorstuurlink `url`. Niet op Apple TV,
// Apple Watch en CarPlay. Geen actieve advertentie = de plek is onzichtbaar.

struct Ad: Decodable, Identifiable, Equatable {
    let id: String
    let spot: String
    let title: String
    let image: String
    let url: String
    let w: Int
    let h: Int

    var ratio: CGFloat { h > 0 && w > 0 ? CGFloat(w) / CGFloat(h) : 4 }
    var imageURL: URL? { URL(string: image).flatMap { $0.scheme == "https" ? $0 : nil } }
    var linkURL: URL? { URL(string: url).flatMap { $0.scheme == "https" ? $0 : nil } }
}

enum AdSpot: String { case discover, player, library }

@MainActor
final class AdStore: ObservableObject {
    static let shared = AdStore()

    @Published private(set) var picks: [String: Ad] = [:]
    private var loadedAt: Date?
    private var loading = false
    private static let refresh: TimeInterval = 15 * 60

    private init() {}

    func ad(for spot: AdSpot) -> Ad? { picks[spot.rawValue] }

    private var lastViews: [String: Date] = [:]
    /// Weergave tellen als de banner in beeld komt: hoogstens 1× per 10 minuten per advertentie (anoniem, geen id).
    func recordView(_ ad: Ad) {
        #if os(iOS) || os(macOS)
        guard !ScreenshotMode.isActive else { return }
        if let at = lastViews[ad.id], Date().timeIntervalSince(at) < 600 { return }
        var base = Brand.statsURL.trimmingCharacters(in: .whitespaces)
        while base.hasSuffix("/") { base.removeLast() }
        guard !base.isEmpty, let id = ad.id.addingPercentEncoding(withAllowedCharacters: .alphanumerics.union(["-"])),
              let url = URL(string: base + "/functions/v1/ads?view=" + id) else { return }
        lastViews[ad.id] = Date()
        var req = URLRequest(url: url, timeoutInterval: 15)
        req.httpMethod = "POST"
        req.setValue(Brand.userAgent, forHTTPHeaderField: "User-Agent")
        Task.detached { _ = try? await URLSession.shared.data(for: req) }
        #endif
    }

    /// Bij het starten en bij terugkomen naar de voorgrond (hoogstens elke 15 minuten). Fouten: laatste lijst houden.
    func refreshIfDue() {
        #if os(iOS) || os(macOS)
        guard !ScreenshotMode.isActive, !loading else { return }
        if let at = loadedAt, Date().timeIntervalSince(at) < Self.refresh { return }
        var base = Brand.statsURL.trimmingCharacters(in: .whitespaces)
        while base.hasSuffix("/") { base.removeLast() }
        guard !base.isEmpty, let url = URL(string: base + "/functions/v1/ads") else { return }
        loading = true
        Task {
            defer { self.loading = false }
            var req = URLRequest(url: url, timeoutInterval: 15)
            req.setValue(Brand.userAgent, forHTTPHeaderField: "User-Agent")
            guard let (data, resp) = try? await URLSession.shared.data(for: req),
                  (resp as? HTTPURLResponse)?.statusCode == 200,
                  let list = try? JSONDecoder().decode(AdList.self, from: data) else { return }
            self.loadedAt = Date()
            var next: [String: Ad] = [:]
            for spot in Set(list.ads.map(\.spot)) {
                let options = list.ads.filter { $0.spot == spot && $0.imageURL != nil && $0.linkURL != nil }
                // zelfde advertentie houden zolang hij nog meedoet (geen wissel bij elke verversing)
                if let current = self.picks[spot], options.contains(current) { next[spot] = current }
                else if let pick = options.randomElement() { next[spot] = pick }
            }
            if next != self.picks { withAnimation(.easeOut(duration: 0.25)) { self.picks = next } }
        }
        #endif
    }

    private struct AdList: Decodable {
        let ads: [Ad]
        init(from d: Decoder) throws {
            let c = try d.container(keyedBy: CodingKeys.self)
            // één kapotte regel mag de rest niet breken
            ads = ((try? c.decode([Failable<Ad>].self, forKey: .ads)) ?? []).compactMap(\.value)
        }
        enum CodingKeys: String, CodingKey { case ads }
    }
    private struct Failable<T: Decodable>: Decodable {
        let value: T?
        init(from d: Decoder) throws { value = try? T(from: d) }
    }
}

/// Banner van een plek: afbeelding in de verhouding van de plek (bijgesneden), label "Advertentie", tik = link openen.
/// Een GIF beweegt (niet met Beweging beperken).
struct AdBanner: View {
    let spot: AdSpot
    @ObservedObject private var store = AdStore.shared
    @Environment(\.openURL) private var openURL

    var body: some View {
        #if os(iOS) || os(macOS)
        if let ad = store.ad(for: spot) {
            Button {
                if let u = ad.linkURL { openURL(u) }
            } label: {
                AdImage(url: ad.imageURL)
                    .aspectRatio(ad.ratio, contentMode: .fit)
                    .frame(maxWidth: 900)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(Theme.stroke))
                    .overlay(alignment: .topLeading) {
                        Text(L("ad.label"))
                            .font(.system(size: 10, weight: .heavy))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 6).padding(.vertical, 2)
                            .background(.black.opacity(0.6), in: RoundedRectangle(cornerRadius: 5, style: .continuous))
                            .padding(6)
                            .accessibilityHidden(true)
                    }
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(ad.title.isEmpty ? L("ad.label") : "\(L("ad.label")): \(ad.title)")
            .accessibilityHint(L("ad.hint"))
            .transition(.opacity)
            .onAppear { store.recordView(ad) }
            .onChange(of: ad.id) { _, _ in store.recordView(ad) }
        }
        #endif
    }
}

/// Afbeelding van een advertentie: PNG/JPEG/WebP stil, GIF bewegend. Eigen kleine cache (gedeeld met URLCache).
struct AdImage: View {
    let url: URL?
    @State private var data: Data?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        ZStack {
            Theme.surface
            if let data {
                AnimatedImageView(data: data, animate: !reduceMotion)
                    .transition(.opacity)
            }
        }
        .task(id: url) {
            guard let url else { return }
            if let hit = AdImageCache.shared.object(forKey: url as NSURL) { data = hit as Data; return }
            var req = URLRequest(url: url, cachePolicy: .returnCacheDataElseLoad, timeoutInterval: 20)
            req.setValue(Brand.userAgent, forHTTPHeaderField: "User-Agent")
            guard let (d, resp) = try? await URLSession.shared.data(for: req),
                  (resp as? HTTPURLResponse).map({ (200..<300).contains($0.statusCode) }) ?? false,
                  d.count <= 12 * 1024 * 1024 else { return }
            AdImageCache.shared.setObject(d as NSData, forKey: url as NSURL, cost: d.count)
            withAnimation(.easeIn(duration: 0.2)) { data = d }
        }
    }
}

enum AdImageCache {
    static let shared: NSCache<NSURL, NSData> = {
        let c = NSCache<NSURL, NSData>()
        c.totalCostLimit = 40 * 1024 * 1024
        return c
    }()
}

#if os(iOS)
/// UIImageView met *aspect fill*; GIF-frames met hun eigen duur.
struct AnimatedImageView: UIViewRepresentable {
    let data: Data
    let animate: Bool

    func makeUIView(context: Context) -> UIImageView {
        let v = UIImageView()
        v.contentMode = .scaleAspectFill
        v.clipsToBounds = true
        v.setContentHuggingPriority(.defaultLow, for: .horizontal)
        v.setContentHuggingPriority(.defaultLow, for: .vertical)
        v.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        v.setContentCompressionResistancePriority(.defaultLow, for: .vertical)
        return v
    }

    func updateUIView(_ v: UIImageView, context: Context) {
        v.image = AnimatedFrames.image(from: data, animate: animate)
    }
}
#elseif os(macOS)
/// NSImageView speelt een GIF zelf af; *aspect fill* via een laag.
struct AnimatedImageView: NSViewRepresentable {
    let data: Data
    let animate: Bool

    func makeNSView(context: Context) -> NSView {
        let v = NSView()
        v.wantsLayer = true
        v.layer?.masksToBounds = true
        let iv = NSImageView()
        iv.imageScaling = .scaleProportionallyUpOrDown
        iv.translatesAutoresizingMaskIntoConstraints = true
        iv.autoresizingMask = [.width, .height]
        v.addSubview(iv)
        return v
    }

    func updateNSView(_ v: NSView, context: Context) {
        guard let iv = v.subviews.first as? NSImageView else { return }
        let img = animate ? NSImage(data: data) : AnimatedFrames.firstFrame(data).map { NSImage(cgImage: $0, size: .zero) }
        iv.image = img
        iv.animates = animate
        // aspect fill: de afbeelding zo groot dat hij het vak vult, gecentreerd
        if let s = img?.size, s.width > 0, s.height > 0, v.bounds.width > 0 {
            let scale = max(v.bounds.width / s.width, v.bounds.height / s.height)
            let w = s.width * scale, h = s.height * scale
            iv.frame = CGRect(x: (v.bounds.width - w) / 2, y: (v.bounds.height - h) / 2, width: w, height: h)
        } else {
            iv.frame = v.bounds
        }
        iv.autoresizingMask = []
        context.coordinator.observe(v, iv)
    }

    func makeCoordinator() -> Coordinator { Coordinator() }

    /// Bij een andere grootte van het vak opnieuw schalen.
    final class Coordinator {
        private var token: NSObjectProtocol?
        func observe(_ v: NSView, _ iv: NSImageView) {
            guard token == nil else { return }
            v.postsFrameChangedNotifications = true
            token = NotificationCenter.default.addObserver(forName: NSView.frameDidChangeNotification, object: v, queue: .main) { [weak v, weak iv] _ in
                guard let v, let iv, let s = iv.image?.size, s.width > 0, s.height > 0 else { return }
                let scale = max(v.bounds.width / s.width, v.bounds.height / s.height)
                let w = s.width * scale, h = s.height * scale
                iv.frame = CGRect(x: (v.bounds.width - w) / 2, y: (v.bounds.height - h) / 2, width: w, height: h)
            }
        }
        deinit { if let token { NotificationCenter.default.removeObserver(token) } }
    }
}
#else
struct AnimatedImageView: View {
    let data: Data
    let animate: Bool
    var body: some View { EmptyView() }
}
#endif

enum AnimatedFrames {
    static func firstFrame(_ data: Data) -> CGImage? {
        guard let src = CGImageSourceCreateWithData(data as CFData, nil) else { return nil }
        return CGImageSourceCreateImageAtIndex(src, 0, nil)
    }

    #if os(iOS)
    static func image(from data: Data, animate: Bool) -> UIImage? {
        guard let src = CGImageSourceCreateWithData(data as CFData, nil) else { return UIImage(data: data) }
        let n = CGImageSourceGetCount(src)
        guard animate, n > 1 else { return firstFrame(data).map { UIImage(cgImage: $0) } ?? UIImage(data: data) }
        var frames: [UIImage] = []
        var total: Double = 0
        for i in 0..<min(n, 300) {
            guard let cg = CGImageSourceCreateImageAtIndex(src, i, nil) else { continue }
            frames.append(UIImage(cgImage: cg))
            total += delay(src, i)
        }
        return UIImage.animatedImage(with: frames, duration: max(total, 0.1))
    }

    private static func delay(_ src: CGImageSource, _ i: Int) -> Double {
        let props = CGImageSourceCopyPropertiesAtIndex(src, i, nil) as? [CFString: Any]
        let gif = props?[kCGImagePropertyGIFDictionary] as? [CFString: Any]
        let webp = props?[kCGImagePropertyWebPDictionary] as? [CFString: Any]
        let d = (gif?[kCGImagePropertyGIFUnclampedDelayTime] as? Double) ?? (gif?[kCGImagePropertyGIFDelayTime] as? Double)
            ?? (webp?[kCGImagePropertyWebPUnclampedDelayTime] as? Double) ?? (webp?[kCGImagePropertyWebPDelayTime] as? Double) ?? 0.1
        return d < 0.02 ? 0.1 : d
    }
    #endif
}
