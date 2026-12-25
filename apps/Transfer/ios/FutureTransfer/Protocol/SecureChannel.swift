import CryptoKit
import Foundation
import Network

enum TransferError: Error, Equatable { case notFound, wrongCode, disconnected, cancelled }

/// The encrypted line to the new phone. The same handshake and records as protocol/SecureChannel.kt:
/// one-time P-256 keys, a proof of the pairing code, then AES-256-GCM records with a counter.
actor SecureChannel {
    enum FrameType: UInt8 { case json = 1, data = 2, ping = 3 }

    static let chunk = 256 * 1024
    private static let maxRecord = 4 * 1024 * 1024
    private static let magic = Data("FPT1".utf8) + Data([1])

    private let connection: NWConnection
    private var sendKey = SymmetricKey(size: .bits256)
    private var receiveKey = SymmetricKey(size: .bits256)
    private var sent: UInt64 = 0
    private var received: UInt64 = 0

    private init(_ connection: NWConnection) { self.connection = connection }

    static func connect(host: String, port: UInt16, code: String, timeout: Double = 4) async throws -> SecureChannel {
        let options = NWProtocolTCP.Options()
        options.noDelay = true
        options.connectionTimeout = Int(timeout)
        options.enableKeepalive = true
        let c = NWConnection(host: NWEndpoint.Host(host), port: NWEndpoint.Port(rawValue: port)!, using: NWParameters(tls: nil, tcp: options))
        try await open(c, timeout: timeout)
        return try await start(c, code: code)
    }

    static func connect(to endpoint: NWEndpoint, code: String) async throws -> SecureChannel {
        let c = NWConnection(to: endpoint, using: .tcp)
        try await open(c, timeout: 6)
        return try await start(c, code: code)
    }

    private static func start(_ c: NWConnection, code: String) async throws -> SecureChannel {
        let channel = SecureChannel(c)
        do { try await channel.handshake(code) } catch { c.cancel(); throw error }
        return channel
    }

    private static func open(_ c: NWConnection, timeout: Double) async throws {
        final class Once: @unchecked Sendable {
            private let lock = NSLock()
            private var done = false
            func first() -> Bool { lock.lock(); defer { lock.unlock() }; if done { return false }; done = true; return true }
        }
        let once = Once()
        try await withCheckedThrowingContinuation { (k: CheckedContinuation<Void, Error>) in
            c.stateUpdateHandler = { state in
                switch state {
                case .ready: if once.first() { k.resume() }
                case .failed, .cancelled: if once.first() { k.resume(throwing: TransferError.notFound) }
                default: break
                }
            }
            c.start(queue: .global(qos: .userInitiated))
            // "Waiting" can last for ever: no such address, or the local network question not answered yet.
            DispatchQueue.global().asyncAfter(deadline: .now() + timeout) { if once.first() { c.cancel(); k.resume(throwing: TransferError.notFound) } }
        }
    }

    // MARK: handshake

    struct Keys { var clientToServer, serverToClient, serverTag, clientTag: Data }

    static func derive(shared: Data, code: String, transcript: Data) -> Keys {
        let okm = HKDF<SHA256>.deriveKey(inputKeyMaterial: SymmetricKey(data: shared + Data(code.utf8)), salt: transcript, info: Data("future-transfer v1".utf8), outputByteCount: 128)
            .withUnsafeBytes { Data($0) }
        func part(_ i: Int) -> Data { okm.subdata(in: i * 32 ..< (i + 1) * 32) }
        func tag(_ key: Data, _ who: String) -> Data { Data(HMAC<SHA256>.authenticationCode(for: Data(who.utf8) + transcript, using: SymmetricKey(data: key))) }
        return Keys(clientToServer: part(0), serverToClient: part(1), serverTag: tag(part(2), "server"), clientTag: tag(part(3), "client"))
    }

    private func handshake(_ code: String) async throws {
        let mine = P256.KeyAgreement.PrivateKey()
        var nonce = Data(count: 16)
        _ = nonce.withUnsafeMutableBytes { SecRandomCopyBytes(kSecRandomDefault, 16, $0.baseAddress!) }
        let hello = Self.magic + nonce + mine.publicKey.x963Representation
        try await write(hello)
        let answer = try await read(hello.count + 32)
        let theirs = answer.subdata(in: 0 ..< hello.count)
        guard theirs.prefix(Self.magic.count) == Self.magic,
              let key = try? P256.KeyAgreement.PublicKey(x963Representation: theirs.subdata(in: 21 ..< hello.count)),
              let shared = try? mine.sharedSecretFromKeyAgreement(with: key) else { throw TransferError.notFound }
        let k = Self.derive(shared: shared.withUnsafeBytes { Data($0) }, code: code, transcript: Data(SHA256.hash(data: hello + theirs)))
        // Constant time, through CryptoKit's own comparison.
        guard SymmetricKey(data: answer.subdata(in: hello.count ..< hello.count + 32)) == SymmetricKey(data: k.serverTag) else { throw TransferError.wrongCode }
        try await write(k.clientTag)
        sendKey = SymmetricKey(data: k.clientToServer)
        receiveKey = SymmetricKey(data: k.serverToClient)
    }

    // MARK: records

    private static func nonce(_ n: UInt64) -> AES.GCM.Nonce {
        var d = Data(count: 4)
        withUnsafeBytes(of: n.bigEndian) { d.append(contentsOf: $0) }
        return try! AES.GCM.Nonce(data: d)
    }

    private static func head(_ n: Int) -> Data { withUnsafeBytes(of: UInt32(n).bigEndian) { Data($0) } }

    func send(_ type: FrameType, _ data: Data) async throws {
        let head = Self.head(1 + data.count + 16)
        let n = sent
        sent += 1
        let box = try AES.GCM.seal(Data([type.rawValue]) + data, using: sendKey, nonce: Self.nonce(n), authenticating: head)
        try await write(head + box.ciphertext + box.tag)
    }

    func send(_ message: [String: Any]) async throws { try await send(.json, JSONSerialization.data(withJSONObject: message)) }

    func receive() async throws -> [String: Any] {
        while true {
            let head = try await read(4)
            let total = head.reduce(0) { $0 << 8 | Int($1) }
            guard total > 16, total <= Self.maxRecord else { throw TransferError.disconnected }
            let sealed = try await read(total)
            let box = try AES.GCM.SealedBox(nonce: Self.nonce(received), ciphertext: sealed.dropLast(16), tag: sealed.suffix(16))
            received += 1
            let plain = try AES.GCM.open(box, using: receiveKey, authenticating: head)
            guard let type = plain.first, type != FrameType.ping.rawValue else { continue }
            guard type == FrameType.json.rawValue, let o = try JSONSerialization.jsonObject(with: plain.dropFirst()) as? [String: Any] else { throw TransferError.disconnected }
            return o
        }
    }

    func expect(_ type: String) async throws -> [String: Any] {
        let m = try await receive()
        guard m["t"] as? String == type else { throw TransferError.disconnected }
        return m
    }

    private func write(_ data: Data) async throws {
        try await withCheckedThrowingContinuation { (k: CheckedContinuation<Void, Error>) in
            connection.send(content: data, completion: .contentProcessed { e in e == nil ? k.resume() : k.resume(throwing: TransferError.disconnected) })
        }
    }

    private func read(_ n: Int) async throws -> Data {
        try await withCheckedThrowingContinuation { (k: CheckedContinuation<Data, Error>) in
            connection.receive(minimumIncompleteLength: n, maximumLength: n) { data, _, _, _ in
                if let data, data.count == n { k.resume(returning: Data(data)) } else { k.resume(throwing: TransferError.disconnected) }
            }
        }
    }

    nonisolated func close() { connection.cancel() }
}
