import SwiftUI

@main
struct LaybyApp: App {
    var body: some Scene {
        WindowGroup {
            Root()
                .tint(Color("AccentColor"))
                .preferredColorScheme(.dark)
        }
    }
}

/// The popcorn opening once per launch, then the app.
struct Root: View {
    @State private var splash = true
    var body: some View {
        ZStack {
            PhoneRoot()
            if splash {
                Splash { withAnimation(.easeInOut(duration: 0.45)) { splash = false } }
                    .transition(.opacity)
                    .zIndex(1)
            }
        }
    }
}

struct PhoneRoot: View {
    var body: some View {
        TabView {
            RadioScreen()
                .tabItem { Label(tr("Radio"), systemImage: "radio") }
            PremiumScreen()
                .tabItem { Label(tr("Layby Premium"), systemImage: "star.circle") }
        }
        .safeAreaInset(edge: .bottom) { MiniPlayer().padding(.bottom, 52) }
    }
}

// MARK: - Radio on the phone

struct RadioScreen: View {
    @ObservedObject private var saved = Saved.shared
    @State private var query = ""
    @State private var results: [Station] = []
    @State private var loading = false
    @State private var genre: String?

    var body: some View {
        NavigationStack {
            List {
                if !saved.stations.isEmpty && query.isEmpty && genre == nil {
                    Section(tr("Favourites")) { ForEach(saved.stations) { StationRow(station: $0) } }
                }
                Section {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack {
                            chip(tr("Top in %1$s", RadioAPI.countryName(RadioAPI.homeCountry)), genre == nil) { genre = nil; load() }
                            ForEach(RadioAPI.genres, id: \.self) { g in chip(g, genre == g) { genre = g; load() } }
                        }
                    }
                    .listRowInsets(EdgeInsets(top: 6, leading: 12, bottom: 6, trailing: 12))
                }
                Section {
                    if loading { HStack { ProgressView(); Text(tr("Loading stations…")) } }
                    else if results.isEmpty { Text(tr("No stations found.")).foregroundStyle(.secondary) }
                    ForEach(results) { StationRow(station: $0) }
                }
            }
            .navigationTitle(tr("Radio"))
            .searchable(text: $query, prompt: tr("Search a station by name"))
            .onSubmit(of: .search) { load() }
            .onChange(of: query) { _, q in if q.isEmpty { load() } }
            .task { if results.isEmpty { load() } }
            .refreshable { load() }
        }
    }

    private func chip(_ t: String, _ on: Bool, _ tap: @escaping () -> Void) -> some View {
        Button(action: tap) {
            Text(t).font(.subheadline.weight(.semibold))
                .padding(.horizontal, 12).padding(.vertical, 7)
                .background(on ? Color("AccentColor") : Color.white.opacity(0.08), in: Capsule())
        }
        .buttonStyle(.plain)
    }

    private func load() {
        let q = query.trimmingCharacters(in: .whitespaces), g = genre
        loading = true
        Task {
            let list: [Station]
            if !q.isEmpty { list = await RadioAPI.search(q) }
            else if let g { list = await RadioAPI.genre(g, country: RadioAPI.homeCountry) }
            else { list = await RadioAPI.top(country: RadioAPI.homeCountry) }
            results = list
            loading = false
        }
    }
}

struct StationRow: View {
    let station: Station
    @ObservedObject private var saved = Saved.shared
    @ObservedObject private var player = Player.shared

    var body: some View {
        HStack(spacing: 12) {
            Logo(url: station.favicon).frame(width: 44, height: 44)
            VStack(alignment: .leading, spacing: 2) {
                Text(station.name).font(.body.weight(.semibold)).lineLimit(1)
                Text(station.subtitle).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer()
            if player.station?.id == station.id && player.playing {
                Image(systemName: "waveform").foregroundStyle(Color("AccentColor"))
            }
            Button { saved.toggle(station) } label: {
                Image(systemName: saved.contains(station) ? "heart.fill" : "heart")
                    .foregroundStyle(saved.contains(station) ? Color("AccentColor") : .secondary)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(tr("Favourite"))
        }
        .contentShape(Rectangle())
        .onTapGesture { player.play(station) }
    }
}

struct Logo: View {
    let url: String
    @State private var image: UIImage?
    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 10).fill(Color.white.opacity(0.08))
            if let image { Image(uiImage: image).resizable().scaledToFit().padding(4) }
            else { Image(systemName: "radio").foregroundStyle(.secondary) }
        }
        .task(id: url) { image = await Images.load(url) }
    }
}

struct MiniPlayer: View {
    @ObservedObject private var player = Player.shared
    var body: some View {
        if let s = player.station {
            HStack(spacing: 12) {
                Logo(url: s.favicon).frame(width: 40, height: 40)
                VStack(alignment: .leading, spacing: 1) {
                    Text(player.song.isEmpty ? s.name : player.song).font(.subheadline.weight(.semibold)).lineLimit(1)
                    Text(player.song.isEmpty ? tr("Radio") : s.name).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                }
                Spacer()
                Button { player.toggle() } label: {
                    Image(systemName: player.playing ? "pause.fill" : "play.fill").font(.title2)
                }
            }
            .padding(10)
            .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16))
            .padding(.horizontal, 10)
        }
    }
}

// MARK: - Premium

struct PremiumScreen: View {
    @ObservedObject private var premium = Premium.shared
    @State private var code = ""
    @State private var message = ""
    @State private var busy = false

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    if premium.forever {
                        Label(tr("Premium is on · thank you!"), systemImage: "checkmark.seal.fill").foregroundStyle(.green)
                        Text(tr("Premium is changing: Layby 6.0 brings monthly and yearly plans. You already have Premium, so it stays yours for life. Nothing to do."))
                            .font(.footnote).foregroundStyle(.secondary)
                    } else if premium.unlocked {
                        Label(tr("Premium is on until %1$s", premium.untilText), systemImage: "checkmark.seal.fill").foregroundStyle(.green)
                    } else {
                        Label(tr("Premium is off"), systemImage: "star.circle")
                    }
                }
                if !premium.forever {
                    // Development builds only: on the App Store, Premium on iPhone has to be sold with Apple's in-app purchase.
                    Section(tr("2 · Enter your code")) {
                        TextField("LAYBY-XXXX-XXXX-XXXX", text: $code)
                            .textInputAutocapitalization(.characters).autocorrectionDisabled()
                        Button(tr("Activate")) {
                            guard !code.trimmingCharacters(in: .whitespaces).isEmpty else { message = tr("Enter the code first"); return }
                            busy = true; message = tr("Checking…")
                            Task {
                                let (ok, msg) = await premium.redeem(code)
                                busy = false; message = msg
                                if ok { code = "" }
                            }
                        }
                        .disabled(busy)
                        if !message.isEmpty { Text(message).font(.footnote) }
                    }
                    Section {
                        Text(tr("A code works on up to 3 of your phones. Layby sends only the code and an anonymous fingerprint of this phone."))
                            .font(.footnote).foregroundStyle(.secondary)
                    }
                }
            }
            .navigationTitle(tr("Layby Premium"))
            .task { await premium.refresh() }
        }
    }
}
