import Foundation
import Network

/// Reaches the new phone: the addresses in the QR, or a search on this network when the code was typed.
enum Finder {
    static func connect(_ link: PairingLink) async throws -> SecureChannel {
        for host in link.hosts {
            do { return try await SecureChannel.connect(host: host, port: link.port, code: link.code) }
            catch TransferError.notFound { continue }
        }
        throw TransferError.notFound
    }

    static func connect(code: String, address: String) async throws -> SecureChannel {
        let typed = address.trimmingCharacters(in: .whitespaces)
        if !typed.isEmpty {
            let p = typed.split(separator: ":", maxSplits: 1).map(String.init)
            return try await connect(PairingLink(hosts: [p[0]], port: p.count > 1 ? UInt16(p[1]) ?? PairingLink.defaultPort : PairingLink.defaultPort, code: code))
        }
        var wrong = false
        for phone in await search() {
            do { return try await SecureChannel.connect(to: phone, code: code) }
            catch TransferError.wrongCode { wrong = true }
            catch { continue }
        }
        throw wrong ? TransferError.wrongCode : TransferError.notFound
    }

    private static func search() async -> [NWEndpoint] {
        let browser = NWBrowser(for: .bonjour(type: "_futuretransfer._tcp", domain: nil), using: .tcp)
        browser.start(queue: .global())
        defer { browser.cancel() }
        for _ in 0 ..< 16 {
            try? await Task.sleep(nanoseconds: 500_000_000)
            let found = browser.browseResults.map(\.endpoint)
            if !found.isEmpty { return found }
        }
        return []
    }
}
