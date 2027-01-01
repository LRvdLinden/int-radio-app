import SwiftUI

/// Tunr op de Apple Watch: Nu speelt (iPhone of Watch), favorieten en recent, ontdekken (populair in je land,
/// zoeken) en instellingen. Pagina's verticaal met de Digital Crown.
@main
struct TunrWatchApp: App {
    @StateObject private var store = WatchStore.shared
    @StateObject private var player = WatchPlayer.shared
    @StateObject private var phone = PhoneLink.shared
    @Environment(\.scenePhase) private var phase
    /// Pagina (0 Nu speelt, 1 Bibliotheek, 2 Ontdekken, 3 Instellingen); in de schermafbeeldingsmodus de gevraagde
    @State private var page = WatchScreenshot.page

    init() {
        if WatchScreenshot.isActive {
            Task { @MainActor in WatchScreenshot.prepare() }
        } else {
            PhoneLink.shared.start()
        }
    }

    var body: some Scene {
        WindowGroup {
            TabView(selection: $page) {
                NavigationStack { NowPlayingPage() }.tag(0)
                NavigationStack { LibraryPage() }.tag(1)
                NavigationStack { DiscoverPage() }.tag(2)
                NavigationStack { SettingsPage() }.tag(3)
            }
            .tabViewStyle(.verticalPage)
            .tint(WTheme.accent)
            .environmentObject(store)
            .environmentObject(player)
            .environmentObject(phone)
        }
        .onChange(of: phase) { _, p in
            if p == .active, !WatchScreenshot.isActive {
                WatchStats.pingIfDue()
                PhoneLink.shared.refresh()
            }
        }
    }
}
