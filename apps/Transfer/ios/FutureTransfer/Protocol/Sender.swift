import CryptoKit
import Foundation

/// Where the data comes from: the phone itself, or a fixed list in the tests.
protocol DataSource {
    func items(_ kind: Kind) async -> [[[String: Any]]]
    func files(_ kind: Kind) async -> [OfferedFile]
    /// A copy on disk that is removed after it was sent, or nil when this one file can't be read.
    func open(_ kind: Kind, _ file: OfferedFile) async -> (url: URL, temporary: Bool)?
}

struct Progress { var kind: Kind; var tally: Tally; var bytes: Int64 }

/// The old phone's side of the conversation in protocol/Sessions.kt.
struct Sender {
    let channel: SecureChannel
    let source: DataSource

    func run(hello: [String: Any], parts: [Part], connected: @escaping (String) -> Void, progress: @escaping (Progress) -> Void) async throws -> [Kind: Tally] {
        try await channel.send(hello.merging(["t": "hello", "v": 1]) { $1 })
        let welcome = try await channel.expect("welcome")
        let accepts = Set(welcome["accepts"] as? [String] ?? [])
        connected(welcome["name"] as? String ?? "Future Phone")
        let sending = Kind.order.compactMap { k in parts.first { $0.kind == k && accepts.contains(k.rawValue) } }
        try await channel.send(["t": "plan", "parts": sending.map { ["k": $0.kind.rawValue, "n": $0.count, "b": $0.bytes] as [String: Any] }])
        _ = try await channel.expect("go")
        var done: [Kind: Tally] = [:]
        for part in sending {
            progress(Progress(kind: part.kind, tally: Tally(), bytes: 0))
            done[part.kind] = part.kind.isItems ? try await sendItems(part.kind, progress) : try await sendFiles(part.kind, progress)
        }
        try await channel.send(["t": "bye"])
        _ = try await channel.expect("summary")
        return done
    }

    private func sendItems(_ kind: Kind, _ progress: (Progress) -> Void) async throws -> Tally {
        var tally = Tally()
        for batch in await source.items(kind) where !batch.isEmpty {
            try Task.checkCancellation()
            try await channel.send(["t": "data", "k": kind.rawValue, "items": batch])
            tally += Tally(try await channel.expect("data_ok"))
            progress(Progress(kind: kind, tally: tally, bytes: 0))
        }
        return tally
    }

    private func sendFiles(_ kind: Kind, _ progress: (Progress) -> Void) async throws -> Tally {
        var tally = Tally()
        var bytes: Int64 = 0
        let all = await source.files(kind)
        for start in stride(from: 0, to: all.count, by: 100) {
            try Task.checkCancellation()
            let batch = Array(all[start ..< min(start + 100, all.count)])
            try await channel.send(["t": "offer", "k": kind.rawValue, "files": batch.map(\.json)])
            let want = try await channel.expect("want")
            tally += Tally(existing: want["existing"] as? Int ?? 0, refused: want["refused"] as? Int ?? 0)
            progress(Progress(kind: kind, tally: tally, bytes: bytes))
            let before = tally
            var here = 0
            for id in want["ids"] as? [Int] ?? [] {
                try Task.checkCancellation()
                guard let file = batch.first(where: { $0.id == id }) else { continue }
                // iCloud may take minutes to hand over one video. A ping keeps the new phone waiting.
                let alive = Task { [channel] in
                    while !Task.isCancelled {
                        try? await Task.sleep(nanoseconds: 20_000_000_000)
                        if !Task.isCancelled { try? await channel.send(.ping, Data()) }
                    }
                }
                let copy = await source.open(kind, file)
                alive.cancel()
                try await channel.send(["t": "file", "id": id])
                try await send(copy, id: id) { n in
                    bytes += Int64(n)
                    progress(Progress(kind: kind, tally: tally, bytes: bytes))
                }
                // The new phone's own count comes at the end of the batch; until then, show the files as they go.
                here += 1
                tally = before
                tally.added += here
                progress(Progress(kind: kind, tally: tally, bytes: bytes))
            }
            try await channel.send(["t": "batch_end"])
            tally = before
            tally += Tally(try await channel.expect("batch_ok"))
            progress(Progress(kind: kind, tally: tally, bytes: bytes))
        }
        return tally
    }

    private func send(_ copy: (url: URL, temporary: Bool)?, id: Int, sent: (Int) -> Void) async throws {
        defer { if let copy, copy.temporary { try? FileManager.default.removeItem(at: copy.url) } }
        var sha = SHA256()
        var ok = false
        if let copy, let handle = try? FileHandle(forReadingFrom: copy.url) {
            defer { try? handle.close() }
            ok = true
            while true {
                try Task.checkCancellation()
                let data: Data
                do {
                    guard let d = try handle.read(upToCount: SecureChannel.chunk), !d.isEmpty else { break }
                    data = d
                } catch { ok = false; break }
                sha.update(data: data)
                try await channel.send(.data, data)
                sent(data.count)
            }
        }
        let hex = sha.finalize().map { String(format: "%02x", $0) }.joined()
        try await channel.send(ok ? ["t": "eof", "id": id, "sha": hex] : ["t": "eof", "id": id, "abort": true])
    }
}
