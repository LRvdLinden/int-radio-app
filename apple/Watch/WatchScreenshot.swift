import Foundation

/// App Store-schermafbeeldingen van de Watch-app (workflow *App Store media*, toestel `watchultra3`).
/// Start met `-TunrScreenshot <scène>` (`xcrun simctl launch … nl.lrvdlinden.tunr.watchkitapp -TunrScreenshot library`).
/// Dan: land Nederland, favorieten en recent uit de populaire zenders (alleen in het geheugen, niets naar iCloud of
/// UserDefaults), geen gebruiksping, geen verbinding met de iPhone en meteen de gevraagde pagina. Bij `nowplaying`
/// staat een zender in Nu speelt zonder dat er geluid speelt. Zonder dat argument doet dit niets.
enum WatchScreenshot {
    enum Scene: String, CaseIterable {
        case nowplaying, library, discover
    }

    static let scene: Scene? = {
        let args = ProcessInfo.processInfo.arguments
        guard let i = args.firstIndex(of: "-TunrScreenshot") else { return nil }
        let value = i + 1 < args.count ? args[i + 1].lowercased() : ""
        return Scene(rawValue: value) ?? .nowplaying
    }()

    static var isActive: Bool { scene != nil }

    static let countryCode = "NL"
    /// Zender voor Nu speelt (eerste treffer in de populaire zenders; anders de populairste met een logo)
    static let playerStation = "Qmusic"
    static let favoriteCount = 6

    /// Pagina waarop de app opent (volgorde van de TabView in TunrWatchApp)
    static var page: Int {
        switch scene {
        case .library: return 1
        case .discover: return 2
        default: return 0
        }
    }

    /// Gegevens ophalen (live van Radio Browser, een paar seconden) en de scène klaarzetten
    @MainActor static func prepare() {
        guard let scene else { return }
        WatchStore.shared.applyScreenshot(country: countryCode, favorites: [], recents: [])
        Task { @MainActor in
            let popular = (try? await WatchRadioBrowser.shared.popular(country: countryCode, limit: 40)) ?? []
            let withLogo = popular.filter { !$0.favicon.isEmpty }
            let pool = withLogo.count >= favoriteCount ? withLogo : popular
            let favs = Array(pool.prefix(favoriteCount))
            let recents = Array(pool.dropFirst(favoriteCount).prefix(4))
            WatchStore.shared.applyScreenshot(country: countryCode, favorites: favs, recents: recents)
            if scene == .nowplaying {
                let pick = popular.first(where: { $0.name.localizedCaseInsensitiveContains(playerStation) }) ?? favs.first
                if let s = pick { WatchPlayer.shared.showForScreenshot(s) }
            }
        }
    }
}
