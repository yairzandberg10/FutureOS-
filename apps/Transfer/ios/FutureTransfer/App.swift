import SwiftUI

@main
struct FutureTransferApp: App {
    @StateObject private var move = Move()

    var body: some Scene {
        WindowGroup {
            Root().environmentObject(move).onOpenURL { move.link = PairingLink($0.absoluteString) }
        }
    }
}
