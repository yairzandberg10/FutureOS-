import SwiftUI
import UIKit

/// One move: what was chosen, where it stands, and what came out of it.
@MainActor
final class Move: ObservableObject {
    enum Phase: Equatable {
        case idle, connecting, running, done
        case failed(TransferError)
        /// The new phone opened a network of its own, and this iPhone has to join it.
        case joinNetwork(PairingLink)
    }

    @Published var phase = Phase.idle
    @Published var parts: [Part] = []
    @Published var progress: [Kind: Progress] = [:]
    @Published var current: Kind?
    @Published var result: [Kind: Tally] = [:]
    /// From the camera app, waiting until the person chose what to move.
    @Published var link: PairingLink?
    let data = PhoneData()
    private var task: Task<Void, Never>?
    private var channel: SecureChannel?

    func start(_ link: PairingLink, _ kinds: [Kind]) {
        start(kinds, missing: link.ssid == nil ? nil : link) { try await Finder.connect(link) }
    }

    func start(code: String, address: String, _ kinds: [Kind]) {
        start(kinds, missing: nil) { try await Finder.connect(code: code, address: address) }
    }

    private func start(_ kinds: [Kind], missing: PairingLink?, connect: @escaping () async throws -> SecureChannel) {
        cancel()
        phase = .connecting
        // iOS stops an app soon after its screen goes dark, so the screen stays on for the move.
        UIApplication.shared.isIdleTimerDisabled = true
        task = Task {
            defer { UIApplication.shared.isIdleTimerDisabled = false }
            do {
                let channel = try await connect()
                self.channel = channel
                defer { channel.close() }
                var parts: [Part] = []
                for k in kinds { let p = await data.part(k); if p.count > 0 { parts.append(p) } }
                self.parts = Kind.order.compactMap { k in parts.first { $0.kind == k } }
                let hello: [String: Any] = ["name": UIDevice.current.name, "model": UIDevice.current.model, "os": "iOS " + UIDevice.current.systemVersion]
                let sender = Sender(channel: channel, source: data)
                let all = try await sender.run(hello: hello, parts: self.parts, connected: { _ in Task { @MainActor in self.phase = .running } }) { p in
                    Task { @MainActor in self.current = p.kind; self.progress[p.kind] = p }
                }
                try Task.checkCancellation()
                result = all
                phase = .done
            } catch {
                guard !Task.isCancelled else { return }
                let e = error as? TransferError ?? .disconnected
                if e == .notFound, let missing { phase = .joinNetwork(missing) } else { phase = .failed(e) }
            }
        }
    }

    func cancel() {
        task?.cancel(); task = nil
        channel?.close(); channel = nil
        progress = [:]; current = nil; result = [:]
        phase = .idle
    }
}
