import SwiftUI

/// "Vergelijkbare zenders" (SPEC §4), max. 12, via Radio Browser (eigen User-Agent):
/// `/json/stations/search?tag=<eerste tag>&countrycode=<CC>&order=clickcount&reverse=true&hidebroken=true&limit=30`;
/// minder dan 8 → aanvullen met dezelfde tag wereldwijd; geen tags → zelfde land op `clickcount`.
/// De huidige zender, zenders met dezelfde genormaliseerde naam (SPEC §1) en dubbele namen gaan eruit.
/// Gecachet per zender-uuid (30 minuten).
final class SimilarStations: @unchecked Sendable {
    static let shared = SimilarStations()
    static let ttl: TimeInterval = 30 * 60
    static let maxCount = 12

    private let lock = NSLock()
    private var cache: [String: (date: Date, list: [Station])] = [:]

    func cached(for s: Station) -> [Station]? {
        lock.withLock {
            guard let hit = cache[s.id], Date().timeIntervalSince(hit.date) < Self.ttl else { return nil }
            return hit.list
        }
    }

    func stations(for s: Station) async -> [Station] {
        if let hit = cached(for: s) { return hit }
        let rb = RadioBrowser.shared
        let cc = s.countryCode.trimmingCharacters(in: .whitespaces).uppercased()
        let base = ["order": "clickcount", "reverse": "true", "hidebroken": "true", "limit": "30"]
        var found: [Station] = []
        var failed = false
        if let tag = s.tagList.first {
            if !cc.isEmpty {
                var p = base; p["tag"] = tag; p["countrycode"] = cc
                do { found = try await rb.search(p) } catch { failed = true }
            }
            if Self.filter(found, current: s).count < 8 {
                var p = base; p["tag"] = tag
                do { found += try await rb.search(p) } catch { failed = true }
            }
        } else if !cc.isEmpty {
            var p = base; p["countrycode"] = cc
            do { found = try await rb.search(p) } catch { failed = true }
        }
        let list = Self.filter(found, current: s)
        // bij een netwerkfout zonder resultaat niet onthouden (later opnieuw proberen)
        if !(failed && list.isEmpty) {
            lock.withLock {
                if cache.count > 200 { cache.removeAll() }
                cache[s.id] = (Date(), list)
            }
        }
        return list
    }

    static func filter(_ list: [Station], current: Station) -> [Station] {
        var seen: Set<String> = [StationNameKey.make(current.name)]
        var ids: Set<String> = [current.id]
        var out: [Station] = []
        for st in list {
            guard ids.insert(st.id).inserted else { continue }
            let key = StationNameKey.make(st.name)
            let nameKey = key.isEmpty ? st.name.lowercased() : key
            guard !nameKey.isEmpty, seen.insert(nameKey).inserted else { continue }
            out.append(st)
            if out.count == maxCount { break }
        }
        return out
    }
}

/// Horizontale rij "Vergelijkbare zenders" (speler en zenderinfo); tik = afspelen. Leeg = niets tonen.
struct SimilarStationsRow: View {
    let station: Station
    @State private var list: [Station]?

    var body: some View {
        StationShelf(title: L("detail.similar"),
                     stations: list ?? [],
                     loading: list == nil,
                     failed: false)
            .task(id: station.id) {
                if let hit = SimilarStations.shared.cached(for: station) {
                    list = hit
                    return
                }
                list = nil
                let result = await SimilarStations.shared.stations(for: station)
                guard !Task.isCancelled else { return }
                withAnimation { list = result }
            }
    }
}
