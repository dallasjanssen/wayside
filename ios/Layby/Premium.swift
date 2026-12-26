import CryptoKit
import Foundation
import Security

/// The same Layby Premium as on Android: one code works on up to 3 phones, Android or iPhone.
/// Only the code and an anonymous fingerprint of this phone are sent.
@MainActor
final class Premium: ObservableObject {
    static let shared = Premium()

    private nonisolated static let rpc = "https://lbxoiugztewxuozsrwda.supabase.co/rest/v1/rpc/"
    // Publishable key: it can only call the Premium and invite functions.
    private nonisolated static let key = "sb_publishable_zKf-Ah1pA7b2AJJQQk-iZw_IglNZfkS"

    @Published private(set) var forever = UserDefaults.standard.bool(forKey: "premium")
    @Published private(set) var until = UserDefaults.standard.double(forKey: "premium_until") // seconds since 1970, 0 = none
    @Published private(set) var member = UserDefaults.standard.bool(forKey: "premium_member")

    var unlocked: Bool { forever || Date().timeIntervalSince1970 < until }
    var untilText: String { Date(timeIntervalSince1970: until).formatted(date: .long, time: .omitted) }

    private init() {}

    /// A random id kept in the Keychain (it survives a reinstall); the server only ever sees a fingerprint of it.
    nonisolated static func device() -> String {
        let id = Keychain.get("layby-device") ?? {
            let n = UUID().uuidString
            Keychain.set("layby-device", n)
            return n
        }()
        let d = SHA256.hash(data: Data("layby-premium:ios:\(id)".utf8))
        return d.prefix(16).map { String(format: "%02x", $0) }.joined()
    }

    private nonisolated static func call(_ fn: String, _ body: [String: Any]) async throws -> [String: Any] {
        var r = URLRequest(url: URL(string: rpc + fn)!)
        r.httpMethod = "POST"; r.timeoutInterval = 12
        r.setValue(key, forHTTPHeaderField: "apikey")
        r.setValue("application/json", forHTTPHeaderField: "Content-Type")
        r.httpBody = try JSONSerialization.data(withJSONObject: body)
        let (d, _) = try await URLSession.shared.data(for: r)
        return (try JSONSerialization.jsonObject(with: d) as? [String: Any]) ?? [:]
    }

    private static func parseTime(_ v: Any?) -> Double {
        guard let s = v as? String, !s.isEmpty else { return 0 }
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let d = f.date(from: s) { return d.timeIntervalSince1970 }
        f.formatOptions = [.withInternetDateTime]
        return f.date(from: s)?.timeIntervalSince1970 ?? 0
    }

    /// Keeps what the server said. Never takes away Premium for life.
    private func keep(_ j: [String: Any]) {
        let ud = UserDefaults.standard
        if j["forever"] as? Bool == true { forever = true; ud.set(true, forKey: "premium") }
        let u = Self.parseTime(j["until"])
        if u > 0 || !(j["until"] is NSNull) { until = u; ud.set(u, forKey: "premium_until") }
        member = j["member"] as? Bool ?? false
        ud.set(member, forKey: "premium_member")
    }

    func refresh() async {
        guard !forever, until > 0 || member else { return }
        if let j = try? await Self.call("premium_status", ["p_device": Self.device()]), j["ok"] as? Bool == true { keep(j) }
    }

    /// Returns (ok, message for the person).
    func redeem(_ code: String) async -> (Bool, String) {
        do {
            let j = try await Self.call("redeem_premium2", ["p_code": code.trimmingCharacters(in: .whitespacesAndNewlines),
                                                             "p_device": Self.device()])
            if j["ok"] as? Bool == true {
                keep(j)
                let bonus = j["bonus"] as? Int ?? 0
                if forever { return (true, tr("Thank you! Games, Spaceship mode, lyrics and music videos are unlocked.")) }
                if bonus > 0 { return (true, tr("Thank you! Premium is on until %1$s, with %2$d bonus days.", untilText, bonus)) }
                if unlocked { return (true, tr("Thank you! Premium is on until %1$s.", untilText)) }
                return (false, tr("This code has already ended."))
            }
            if j["reason"] as? String == "used" { return (false, tr("This code is already used on the maximum number of phones.")) }
            return (false, tr("That code isn't valid. Check it and try again."))
        } catch {
            return (false, tr("Couldn't check the code. Check the connection and try again."))
        }
    }
}

enum Keychain {
    static func get(_ k: String) -> String? {
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrAccount as String: k,
                                kSecReturnData as String: true, kSecMatchLimit as String: kSecMatchLimitOne]
        var out: AnyObject?
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let d = out as? Data else { return nil }
        return String(data: d, encoding: .utf8)
    }
    static func set(_ k: String, _ v: String) {
        let base: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrAccount as String: k]
        SecItemDelete(base as CFDictionary)
        var add = base
        add[kSecValueData as String] = Data(v.utf8)
        add[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlock
        SecItemAdd(add as CFDictionary, nil)
    }
}
