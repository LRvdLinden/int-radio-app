import SwiftUI

/// Hoofdscherm.
/// - iPhone: TabView met 5 tabbladen, miniplayer boven de tabbalk.
/// - iPad en Mac: NavigationSplitView met zijbalk, miniplayer onderaan.
/// - Apple TV: TabView bovenaan met 6 tabbladen (incl. Instellingen), geen miniplayer.
struct MainView: View {
    @EnvironmentObject private var app: AppState
    @EnvironmentObject private var player: RadioPlayer

    var body: some View {
        layout
            .modifier(PlayerPresentation())
            #if os(tvOS)
            // Apple TV: schermvullend (een blad is op tv te klein voor ~200 landen)
            .fullScreenCover(isPresented: $app.showCountryPicker) {
                CountryPickerView()
            }
            #else
            .sheet(isPresented: $app.showCountryPicker) {
                CountryPickerView()
            }
            #endif
            #if os(iOS)
            .sheet(isPresented: $app.showSettings) {
                NavigationStack {
                    SettingsView()
                        .toolbar {
                            ToolbarItem(placement: .confirmationAction) {
                                Button(L("action.done")) { app.showSettings = false }
                            }
                        }
                }
            }
            #endif
    }

    @ViewBuilder private var layout: some View {
        #if os(tvOS)
        TVTabs()
        #elseif os(macOS)
        SidebarLayout()
        #else
        if DeviceKind.isPad {
            SidebarLayout()
        } else {
            PhoneTabs()
        }
        #endif
    }
}

/// Inhoud per tabblad (elk met een eigen navigatiestapel)
struct TabRoot: View {
    let tab: AppTab

    var body: some View {
        switch tab {
        case .discover: NavStack { DiscoverView() }
        case .browse: NavStack(initial: ScreenshotMode.initialRoutes(for: .browse)) { BrowseView() }
        case .map: NavStack { MapExplorerView() }
        case .search: NavStack { SearchView() }
        case .library: NavStack { LibraryView() }
        case .settings: NavStack { SettingsView() }
        }
    }
}

#if os(iOS)
/// iPhone: 5 tabbladen onderaan, miniplayer erboven
struct PhoneTabs: View {
    @EnvironmentObject private var app: AppState
    @EnvironmentObject private var player: RadioPlayer

    var body: some View {
        TabView(selection: $app.tab) {
            ForEach(AppTab.main) { tab in
                TabRoot(tab: tab)
                    .safeAreaInset(edge: .bottom, spacing: 0) {
                        // ruimte zodat de miniplayer geen inhoud afdekt
                        if player.hasMedia { Color.clear.frame(height: 68) }
                    }
                    .tabItem { Label(tab.title, systemImage: tab.symbol) }
                    .tag(tab)
            }
        }
        .toolbarBackground(Theme.bg.opacity(0.94), for: .tabBar)
        .toolbarBackground(.visible, for: .tabBar)
        .overlay(alignment: .bottom) {
            MiniPlayer()
                .padding(.bottom, 49)   // hoogte van de tabbalk (boven het thuisbalkje)
                .animation(.spring(response: 0.4, dampingFraction: 0.85), value: miniKey)
        }
    }

    private var miniKey: String { player.episode?.id ?? player.station?.id ?? "" }
}
#endif

#if !os(tvOS)
/// iPad en Mac: zijbalk + detail, miniplayer onderaan
struct SidebarLayout: View {
    @EnvironmentObject private var app: AppState
    @EnvironmentObject private var player: RadioPlayer
    @State private var columns: NavigationSplitViewVisibility = .automatic

    var body: some View {
        NavigationSplitView(columnVisibility: $columns) {
            sidebar
        } detail: {
            TabRoot(tab: app.tab == .settings ? .discover : app.tab)
                .id(app.tab)
                .safeAreaInset(edge: .bottom, spacing: 0) {
                    if player.hasMedia {
                        MiniPlayer()
                            .padding(.top, 4)
                            .animation(.spring(response: 0.4, dampingFraction: 0.85), value: player.episode?.id ?? player.station?.id ?? "")
                    }
                }
        }
        .navigationSplitViewStyle(.balanced)
    }

    private var sidebar: some View {
        List(selection: Binding<AppTab?>(get: { app.tab }, set: { if let t = $0 { app.tab = t } })) {
            Section {
                ForEach(AppTab.main) { tab in
                    // tag van hetzelfde type als de selectie (AppTab, niet AppTab?):
                    // macOS negeert klikken als de typen niet gelijk zijn
                    Label(tab.title, systemImage: tab.symbol)
                        .tag(tab)
                }
            } header: {
                TunrLogo(size: 20)
                    .padding(.vertical, 10)
                    .padding(.leading, 4)
            }
        }
        .listStyle(.sidebar)
        .navigationTitle(Brand.name)
        #if os(macOS)
        .navigationSplitViewColumnWidth(min: 190, ideal: 220, max: 280)
        #else
        .navigationSplitViewColumnWidth(min: 240, ideal: 280, max: 340)
        .toolbar {
            ToolbarItem(placement: .bottomBar) {
                Button { app.showSettings = true } label: {
                    Label(L("tab.settings"), systemImage: "gearshape")
                }
            }
        }
        #endif
    }
}
#endif

#if os(tvOS)
/// Apple TV: tabbladen bovenaan, Instellingen als laatste tabblad
struct TVTabs: View {
    @EnvironmentObject private var app: AppState
    @EnvironmentObject private var player: RadioPlayer

    var body: some View {
        TabView(selection: $app.tab) {
            ForEach(AppTab.allCases) { tab in
                TabRoot(tab: tab)
                    .tabItem { Label(tab.title, systemImage: tab.symbol) }
                    .tag(tab)
            }
        }
        // Play/Pause op de Siri Remote werkt ook buiten de speler (tvOS stuurt die knop in de voorgrond
        // niet altijd door naar MPRemoteCommandCenter); niets aan het spelen = laatste zender
        .onPlayPauseCommand {
            if player.hasMedia { player.toggle() } else { _ = player.playLastStation() }
        }
    }
}
#endif

/// Volledige speler: iPhone/iPad/tv schermvullend (sleepbaar omlaag op iOS), Mac als blad
struct PlayerPresentation: ViewModifier {
    @EnvironmentObject private var app: AppState

    func body(content: Content) -> some View {
        #if os(macOS)
        content.sheet(isPresented: $app.showPlayer) {
            PlayerView()
                .frame(minWidth: 820, idealWidth: 960, minHeight: 600, idealHeight: 700)
        }
        #elseif os(tvOS)
        content.fullScreenCover(isPresented: $app.showPlayer) { PlayerView() }
        #else
        content.sheet(isPresented: $app.showPlayer) {
            PlayerView()
                .presentationDragIndicator(.visible)
                .presentationDetents([.large])
                .presentationBackground(Theme.bg)
        }
        #endif
    }
}

/// Info van een zender of aflevering vanuit de speler: op Apple TV schermvullend (een blad is op tv een smal kaartje
/// in het midden, dan valt alles in elkaar; Menu sluit het), elders een blad.
extension View {
    @ViewBuilder
    func infoPresentation<Sheet: View>(isPresented: Binding<Bool>, @ViewBuilder content: @escaping () -> Sheet) -> some View {
        #if os(tvOS)
        fullScreenCover(isPresented: isPresented) {
            content()
                .background(Theme.bg.ignoresSafeArea())
        }
        #else
        sheet(isPresented: isPresented, content: content)
        #endif
    }
}
