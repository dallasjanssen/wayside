import Foundation

/// The same translations as Layby for Android (assets/i18n/<lang>.json, keyed by the English text).
enum L10n {
    static let lang: String = {
        let first = Locale.preferredLanguages.first ?? "en"
        return String(first.prefix(2))
    }()

    static let table: [String: String] = {
        guard lang != "en",
              let url = Bundle.main.url(forResource: lang, withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: String] else { return [:] }
        return obj
    }()
}

/// Translates [s]; Android's %1$s placeholders work as they are (turned into %1$@ for Swift).
func tr(_ s: String, _ args: CVarArg...) -> String {
    let t = L10n.table[s] ?? s
    if args.isEmpty { return t }
    let f = t.replacingOccurrences(of: "$s", with: "$@")
    return String(format: f, arguments: args)
}
