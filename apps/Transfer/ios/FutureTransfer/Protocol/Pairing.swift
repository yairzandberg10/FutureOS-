import Foundation

/// The secret on the new phone's screen: 16 characters out of 32, without 0, O, 1 and I.
enum PairingCode {
    static let length = 16
    private static let alphabet = Set("23456789ABCDEFGHJKLMNPQRSTUVWXYZ")

    static func normalize(_ input: String) -> String? {
        let clean = input.uppercased().filter { !$0.isWhitespace && $0 != "-" }
        return clean.count == length && clean.allSatisfy(alphabet.contains) ? clean : nil
    }
}

/// What the QR on the new phone holds.
struct PairingLink: Equatable {
    var hosts: [String]
    var port: UInt16
    var code: String
    var ssid: String?
    var password: String?

    static let scheme = "futurephone"
    static let defaultPort: UInt16 = 47800

    init(hosts: [String], port: UInt16, code: String, ssid: String? = nil, password: String? = nil) {
        self.hosts = hosts; self.port = port; self.code = code; self.ssid = ssid; self.password = password
    }

    init?(_ text: String) {
        guard let c = URLComponents(string: text.trimmingCharacters(in: .whitespacesAndNewlines)),
              c.scheme?.lowercased() == Self.scheme, c.host == "transfer" else { return nil }
        var q: [String: String] = [:]
        for i in c.queryItems ?? [] { q[i.name] = i.value ?? "" }
        guard q["v"] == "1", let code = PairingCode.normalize(q["c"] ?? ""), let port = UInt16(q["p"] ?? ""), port > 0 else { return nil }
        let allowed = CharacterSet(charactersIn: "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ.:-")
        let hosts = (q["h"] ?? "").split(separator: ",").map(String.init).filter { $0.count <= 64 && $0.unicodeScalars.allSatisfy(allowed.contains) }
        guard !hosts.isEmpty else { return nil }
        self.init(hosts: hosts, port: port, code: code, ssid: q["s"].flatMap { $0.isEmpty ? nil : $0 }, password: q["w"].flatMap { $0.isEmpty ? nil : $0 })
    }
}

/// The names travel between the phones, so they never change (protocol/Kinds.kt).
enum Kind: String, CaseIterable, Identifiable {
    case contacts, calendar, settings, photos, docs, music, videos
    var id: String { rawValue }
    /// Sent as JSON records. The rest are files.
    var isItems: Bool { self == .contacts || self == .calendar || self == .settings }
    /// Small and important first: if the connection drops, contacts are already there.
    static let order: [Kind] = [.contacts, .calendar, .settings, .photos, .docs, .music, .videos]
}

/// What happened to one kind on the new phone.
struct Tally: Equatable {
    var added = 0, existing = 0, refused = 0, failed = 0
    var total: Int { added + existing + refused + failed }
    static func += (l: inout Tally, r: Tally) { l.added += r.added; l.existing += r.existing; l.refused += r.refused; l.failed += r.failed }
    init(added: Int = 0, existing: Int = 0, refused: Int = 0, failed: Int = 0) {
        self.added = added; self.existing = existing; self.refused = refused; self.failed = failed
    }
    init(_ o: [String: Any]) {
        func n(_ k: String) -> Int { (o[k] as? NSNumber)?.intValue ?? 0 }
        self.init(added: n("added"), existing: n("existing"), refused: n("refused"), failed: n("failed"))
    }
}

struct Part: Equatable { var kind: Kind; var count: Int; var bytes: Int64 = 0 }

struct OfferedFile {
    var id: Int
    var name: String
    var size: Int64 = -1
    var modified: Date?
    var uid: String
    var folder = ""
    var json: [String: Any] {
        ["id": id, "name": name, "size": size, "mtime": Int64((modified?.timeIntervalSince1970 ?? 0) * 1000), "uid": uid, "dir": folder, "role": ""]
    }
}
