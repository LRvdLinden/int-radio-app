import Foundation

/// Albumhoes bij "nu speelt" (SPEC §2), zonder sleutels:
/// 1. titel opschonen ("Now playing:", "NU:", jingles/station-id's, "(Radio Edit)", "[Explicit]", "feat. …" weg);
/// 2. "Artiest - Titel", bij geen treffer ook omgekeerd ("Titel - Artiest");
/// 3. bron 1 iTunes Search (`1000x1000bb`), bron 2 Deezer (`album.cover_xl`, 1000 px); de artiest van de treffer moet
///    lijken op de gezochte artiest (de een bevat de ander, of ≥ 60 % gemeenschappelijke woorden), anders geen hoes.
/// Gecachet per opgeschoonde titel (ook "niets gevonden").
final class ArtworkLookup: @unchecked Sendable {
    static let shared = ArtworkLookup()

    private let lock = NSLock()
    private var cache: [String: URL?] = [:]

    /// Splits een ICY-titel in artiest en titel (voor weergave). Lege titels en titels zonder " - " leveren nil op.
    static func split(_ raw: String) -> (artist: String, title: String)? {
        let t = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard t.count > 3 else { return nil }
        let parts = t.components(separatedBy: " - ")
        guard parts.count >= 2 else { return nil }
        let artist = parts[0].trimmingCharacters(in: .whitespaces)
        let title = parts.dropFirst().joined(separator: " - ").trimmingCharacters(in: .whitespaces)
        guard !artist.isEmpty, !title.isEmpty else { return nil }
        return (artist, title)
    }

    // MARK: - Opschonen

    /// Woorden die op een jingle, reclame of nieuws wijzen (dan geen hoes zoeken)
    static let jingleWords = ["reclame", "commercial", "advert", "jingle", "nieuws", "news", "verkeer"]

    /// Opgeschoonde artiest en titel om mee te zoeken; nil = niets zoeken (leeg, jingle, zendernaam, geen " - ")
    static func searchParts(_ raw: String, stationName: String? = nil) -> (artist: String, title: String)? {
        var t = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        // voorvoegsels als "Now playing:" en "NU:"
        t = t.replacingOccurrences(of: "^(now\\s*playing|nu\\s*speelt|nu|now|on\\s*air)\\s*:\\s*", with: "",
                                   options: [.regularExpression, .caseInsensitive])
            .trimmingCharacters(in: .whitespacesAndNewlines)
        guard t.count > 3 else { return nil }
        // station-id: titel gelijk aan de zendernaam
        if let stationName, !stationName.isEmpty {
            let k = StationNameKey.make(t)
            if t.caseInsensitiveCompare(stationName) == .orderedSame || (!k.isEmpty && k == StationNameKey.make(stationName)) {
                return nil
            }
        }
        let lower = t.lowercased()
        let words = Set(StationNameKey.words(t))
        for w in jingleWords {
            // "news" alleen als los woord (anders vallen "Newsboys" e.d. ook weg)
            if w == "news" ? words.contains(w) : lower.contains(w) { return nil }
        }
        // "Artiest - Titel" (ook met en/em-streep)
        let normalized = t.replacingOccurrences(of: " – ", with: " - ").replacingOccurrences(of: " — ", with: " - ")
        guard let p = split(normalized) else { return nil }
        let artist = cleanPart(p.artist), title = cleanPart(p.title)
        guard !artist.isEmpty, !title.isEmpty else { return nil }
        return (artist, title)
    }

    /// Haakjes-toevoegingen ("(Radio Edit)", "[Explicit]") en "feat./ft./featuring …" weg
    static func cleanPart(_ s: String) -> String {
        var t = s
        t = t.replacingOccurrences(of: "\\s*[\\(\\[\\{][^\\)\\]\\}]*[\\)\\]\\}]", with: " ", options: .regularExpression)
        t = t.replacingOccurrences(of: "\\s+(feat\\.?|ft\\.?|featuring)(\\s+|$).*$", with: "",
                                   options: [.regularExpression, .caseInsensitive])
        t = t.replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
        return t.trimmingCharacters(in: CharacterSet.whitespacesAndNewlines.union(CharacterSet(charactersIn: "-–—:")))
    }

    /// Lijkt de artiest van een treffer op de gezochte artiest? (genormaliseerd: de een bevat de ander, of
    /// ≥ 60 % gemeenschappelijke woorden)
    static func artistMatches(_ found: String, _ wanted: String) -> Bool {
        let fw = StationNameKey.words(found), ww = StationNameKey.words(wanted)
        let f = fw.joined(), w = ww.joined()
        guard !f.isEmpty, !w.isEmpty else { return false }
        if f.contains(w) || w.contains(f) { return true }
        let a = Set(fw), b = Set(ww)
        let common = a.intersection(b).count
        let base = max(1, min(a.count, b.count))
        return Double(common) / Double(base) >= 0.6
    }

    // MARK: - Zoeken

    func artwork(for streamTitle: String, stationName: String? = nil) async -> URL? {
        guard let parts = Self.searchParts(streamTitle, stationName: stationName) else { return nil }
        let key = (parts.artist + " - " + parts.title).lowercased()
        if let hit = lock.withLock({ cache[key] }) { return hit }

        var found: URL?
        let attempts: [(String, String)] = [(parts.artist, parts.title), (parts.title, parts.artist)]
        for (artist, title) in attempts {
            found = await itunes(artist: artist, title: title)
            if found != nil || Task.isCancelled { break }
        }
        if found == nil, !Task.isCancelled {
            for (artist, title) in attempts {
                found = await deezer(artist: artist, title: title)
                if found != nil || Task.isCancelled { break }
            }
        }
        // geannuleerd (nieuw nummer): niet onthouden als "niets gevonden"
        if found == nil, Task.isCancelled { return nil }
        lock.withLock {
            if cache.count > 300 { cache.removeAll() }
            cache[key] = .some(found)
        }
        return found
    }

    private func fetch(_ url: URL) async -> Data? {
        var req = URLRequest(url: url, timeoutInterval: 10)
        req.setValue(Brand.userAgent, forHTTPHeaderField: "User-Agent")
        guard let (data, response) = try? await URLSession.shared.data(for: req),
              ((response as? HTTPURLResponse)?.statusCode ?? 200) == 200 else { return nil }
        return data
    }

    /// Bron 1: iTunes Search API, `artworkUrl100` → `1000x1000bb`
    private func itunes(artist: String, title: String) async -> URL? {
        var comps = URLComponents(string: "https://itunes.apple.com/search")
        comps?.queryItems = [
            URLQueryItem(name: "term", value: artist + " " + title),
            URLQueryItem(name: "entity", value: "song"),
            URLQueryItem(name: "limit", value: "5"),
        ]
        guard let url = comps?.url, let data = await fetch(url) else { return nil }
        struct Response: Decodable {
            struct Item: Decodable { let artistName: String?; let artworkUrl100: String? }
            let results: [Item]
        }
        guard let r = try? JSONDecoder().decode(Response.self, from: data) else { return nil }
        for item in r.results {
            guard let art = item.artworkUrl100, art.hasPrefix("http"),
                  Self.artistMatches(item.artistName ?? "", artist) else { continue }
            let big = art.replacingOccurrences(of: "[0-9]{2,4}x[0-9]{2,4}bb", with: "1000x1000bb", options: .regularExpression)
            if let u = URL(string: big) { return u }
        }
        return nil
    }

    /// Bron 2: Deezer (sleutelloos), `data[].album.cover_xl` (1000 px)
    private func deezer(artist: String, title: String) async -> URL? {
        var comps = URLComponents(string: "https://api.deezer.com/search")
        let q = "artist:\"\(artist.replacingOccurrences(of: "\"", with: ""))\" track:\"\(title.replacingOccurrences(of: "\"", with: ""))\""
        comps?.queryItems = [URLQueryItem(name: "q", value: q), URLQueryItem(name: "limit", value: "5")]
        guard let url = comps?.url, let data = await fetch(url) else { return nil }
        struct Response: Decodable {
            struct Item: Decodable {
                struct Artist: Decodable { let name: String? }
                struct Album: Decodable { let cover_xl: String? }
                let artist: Artist?
                let album: Album?
            }
            let data: [Item]?
        }
        guard let r = try? JSONDecoder().decode(Response.self, from: data) else { return nil }
        for item in r.data ?? [] {
            guard let cover = item.album?.cover_xl, cover.hasPrefix("http"),
                  Self.artistMatches(item.artist?.name ?? "", artist) else { continue }
            if let u = URL(string: cover) { return u }
        }
        return nil
    }
}
