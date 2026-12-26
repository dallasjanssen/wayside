import Foundation

/// A station from Radio Browser (radio-browser.info), the free, open, community directory Layby for Android uses too.
struct Station: Codable, Identifiable, Hashable {
    let id: String
    let name: String
    let url: String
    let favicon: String
    let country: String
    let tags: String

    var subtitle: String {
        let t = tags.split(separator: ",").prefix(2).joined(separator: ", ")
        return [country, t].filter { !$0.isEmpty }.joined(separator: " · ")
    }
}

enum RadioAPI {
    static let genres = ["news", "talk", "pop", "rock", "dance", "jazz", "classical", "80s", "90s",
                         "chillout", "hits", "sport", "country", "hiphop", "electronic", "oldies"]
    private static let servers = ["de1", "de2", "nl1", "at1", "fi1"]

    /// The phone's region setting (never its location), for "Top stations in …".
    static var homeCountry: String { Locale.current.region?.identifier.uppercased() ?? "IT" }
    static func countryName(_ cc: String) -> String { Locale.current.localizedString(forRegionCode: cc) ?? cc }

    private static func get(_ path: String) async throws -> Data {
        for s in servers.shuffled() {
            guard let url = URL(string: "https://\(s).api.radio-browser.info\(path)") else { continue }
            var r = URLRequest(url: url)
            r.timeoutInterval = 10
            r.setValue("Layby (+https://getlayby.com)", forHTTPHeaderField: "User-Agent")
            if let res = try? await URLSession.shared.data(for: r),
               (res.1 as? HTTPURLResponse)?.statusCode == 200 {
                return res.0
            }
        }
        throw URLError(.cannotConnectToHost)
    }

    private static func list(_ path: String) async -> [Station] {
        guard let data = try? await get(path),
              let arr = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] else { return [] }
        var seen = Set<String>()
        return arr.compactMap { o in
            let resolved = (o["url_resolved"] as? String) ?? ""
            let url = (resolved.isEmpty ? (o["url"] as? String ?? "") : resolved).trimmingCharacters(in: .whitespaces)
            guard url.hasPrefix("http") else { return nil }
            let name = (o["name"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            guard !name.isEmpty else { return nil }
            let st = Station(id: o["stationuuid"] as? String ?? url, name: name, url: url,
                             favicon: o["favicon"] as? String ?? "", country: o["countrycode"] as? String ?? "",
                             tags: o["tags"] as? String ?? "")
            guard seen.insert(name.lowercased() + "|" + st.country).inserted else { return nil }
            return st
        }
    }

    private static func enc(_ s: String) -> String {
        s.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed.subtracting(CharacterSet(charactersIn: "&=+"))) ?? s
    }

    static func top(country: String) async -> [Station] {
        await list("/json/stations/search?countrycode=\(enc(country))&order=clickcount&reverse=true&hidebroken=true&limit=40")
    }
    static func search(_ q: String) async -> [Station] {
        await list("/json/stations/search?name=\(enc(q))&order=clickcount&reverse=true&hidebroken=true&limit=40")
    }
    static func genre(_ tag: String, country: String? = nil) async -> [Station] {
        let cc = country.map { "&countrycode=\(enc($0))" } ?? ""
        return await list("/json/stations/search?tag=\(enc(tag))&tagExact=true\(cc)&order=clickcount&reverse=true&hidebroken=true&limit=40")
    }
}

/// Saved stations, on this phone only.
@MainActor
final class Saved: ObservableObject {
    static let shared = Saved()
    @Published private(set) var stations: [Station] = []
    private let key = "saved_stations"

    private init() {
        if let d = UserDefaults.standard.data(forKey: key), let s = try? JSONDecoder().decode([Station].self, from: d) {
            stations = s
        }
    }
    func contains(_ s: Station) -> Bool { stations.contains { $0.id == s.id } }
    func toggle(_ s: Station) {
        if contains(s) { stations.removeAll { $0.id == s.id } } else { stations.insert(s, at: 0) }
        if let d = try? JSONEncoder().encode(stations) { UserDefaults.standard.set(d, forKey: key) }
        NotificationCenter.default.post(name: .laybySavedChanged, object: nil)
    }
}

extension Notification.Name {
    static let laybySavedChanged = Notification.Name("laybySavedChanged")
    static let laybyPlayerChanged = Notification.Name("laybyPlayerChanged")
}
