import SwiftUI
import ImageIO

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

/// Afbeelding van een advertentie: PNG/JPEG/WebP stil, GIF (en bewegende WebP) bewegend.
/// De frames worden buiten de hoofdthread gedecodeerd (verkleind tot wat nodig is) en in SwiftUI afgespeeld,
/// zodat het eerste beeld er altijd staat. Met Beweging beperken alleen het eerste beeld.
struct AdImage: View {
    let url: URL?
    @State private var anim: AdAnimation?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        ZStack {
            Theme.surface
            if let anim, let first = anim.frames.first {
                if anim.frames.count > 1 && !reduceMotion {
                    TimelineView(.animation(minimumInterval: 1.0 / 30.0)) { ctx in
                        frame(anim.frame(at: ctx.date))
                    }
                } else {
                    frame(first)
                }
            }
        }
        .clipped()
        .task(id: url) {
            guard let url else { return }
            if let hit = AdAnimation.cache.object(forKey: url as NSURL) { anim = hit; return }
            var req = URLRequest(url: url, cachePolicy: .returnCacheDataElseLoad, timeoutInterval: 60)
            req.setValue(Brand.userAgent, forHTTPHeaderField: "User-Agent")
            guard let (d, resp) = try? await URLSession.shared.data(for: req),
                  (resp as? HTTPURLResponse).map({ (200..<300).contains($0.statusCode) }) ?? false,
                  d.count <= 12 * 1024 * 1024 else { return }
            let decoded = await Task.detached(priority: .utility) { AdAnimation.decode(d) }.value
            guard let decoded, !Task.isCancelled else { return }
            AdAnimation.cache.setObject(decoded, forKey: url as NSURL, cost: decoded.bytes)
            withAnimation(.easeIn(duration: 0.2)) { anim = decoded }
        }
    }

    private func frame(_ cg: CGImage) -> some View {
        Image(decorative: cg, scale: 1)
            .resizable()
            .interpolation(.high)
            .scaledToFill()
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .clipped()
    }
}

/// Gedecodeerde frames van een (bewegende) afbeelding, met de duur per frame.
final class AdAnimation: @unchecked Sendable {
    let frames: [CGImage]
    let starts: [Double]   // begintijd per frame binnen één ronde
    let total: Double
    let bytes: Int

    init(frames: [CGImage], delays: [Double]) {
        self.frames = frames
        var t = 0.0, s: [Double] = []
        for d in delays { s.append(t); t += d }
        starts = s
        total = max(t, 0.01)
        bytes = frames.reduce(0) { $0 + $1.bytesPerRow * $1.height }
    }

    func frame(at date: Date) -> CGImage {
        guard frames.count > 1 else { return frames[0] }
        let t = date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: total)
        var lo = 0, hi = starts.count - 1
        while lo < hi { let mid = (lo + hi + 1) / 2; if starts[mid] <= t { lo = mid } else { hi = mid - 1 } }
        return frames[lo]
    }

    static let cache: NSCache<NSURL, AdAnimation> = {
        let c = NSCache<NSURL, AdAnimation>()
        c.totalCostLimit = 160 * 1024 * 1024
        return c
    }()

    /// Hoogstens 300 frames en ± 96 MB gedecodeerd: grote GIF's worden verkleind (nooit groter dan 1200 px breed).
    static func decode(_ data: Data) -> AdAnimation? {
        guard let src = CGImageSourceCreateWithData(data as CFData, [kCGImageSourceShouldCache: false] as CFDictionary) else { return nil }
        let n = min(CGImageSourceGetCount(src), 300)
        guard n > 0 else { return nil }
        let props = CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as? [CFString: Any]
        let w = (props?[kCGImagePropertyPixelWidth] as? Int) ?? 1200
        let h = (props?[kCGImagePropertyPixelHeight] as? Int) ?? 300
        let budget = 96.0 * 1024 * 1024
        let perFrame = Double(max(w, 1) * max(h, 1) * 4)
        let scale = min(1.0, 1200.0 / Double(max(w, 1)), sqrt(budget / (perFrame * Double(n))))
        let maxPixel = max(64, Int(Double(max(w, h)) * scale))
        let opts = [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceCreateThumbnailWithTransform: true,
                    kCGImageSourceShouldCacheImmediately: true, kCGImageSourceThumbnailMaxPixelSize: maxPixel] as CFDictionary
        var frames: [CGImage] = [], delays: [Double] = []
        for i in 0..<n {
            guard let cg = CGImageSourceCreateThumbnailAtIndex(src, i, opts) ?? CGImageSourceCreateImageAtIndex(src, i, nil) else { continue }
            frames.append(cg)
            delays.append(delay(src, i))
        }
        return frames.isEmpty ? nil : AdAnimation(frames: frames, delays: delays)
    }

    private static func delay(_ src: CGImageSource, _ i: Int) -> Double {
        let p = CGImageSourceCopyPropertiesAtIndex(src, i, nil) as? [CFString: Any]
        let gif = p?[kCGImagePropertyGIFDictionary] as? [CFString: Any]
        let webp = p?[kCGImagePropertyWebPDictionary] as? [CFString: Any]
        let png = p?[kCGImagePropertyPNGDictionary] as? [CFString: Any]
        let d = (gif?[kCGImagePropertyGIFUnclampedDelayTime] as? Double) ?? (gif?[kCGImagePropertyGIFDelayTime] as? Double)
            ?? (webp?[kCGImagePropertyWebPUnclampedDelayTime] as? Double) ?? (webp?[kCGImagePropertyWebPDelayTime] as? Double)
            ?? (png?[kCGImagePropertyAPNGUnclampedDelayTime] as? Double) ?? (png?[kCGImagePropertyAPNGDelayTime] as? Double) ?? 0.1
        // zoals browsers: heel korte vertragingen (< 20 ms) als 100 ms
        return d < 0.02 ? 0.1 : d
    }
}
