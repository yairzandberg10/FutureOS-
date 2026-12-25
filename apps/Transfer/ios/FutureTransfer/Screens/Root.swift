import SwiftUI
import UniformTypeIdentifiers

extension Kind {
    var title: LocalizedStringKey {
        switch self {
        case .contacts: return "kind_contacts"
        case .calendar: return "kind_calendar"
        case .settings: return "kind_settings"
        case .photos: return "kind_photos"
        case .videos: return "kind_videos"
        case .music: return "kind_music"
        case .docs: return "kind_docs"
        }
    }
    /// The order people think of them in, not the order they are sent in.
    static let shown: [Kind] = [.contacts, .photos, .videos, .calendar, .music, .docs, .settings]
}

struct Root: View {
    private enum Step { case welcome, choose, connect }
    @EnvironmentObject private var move: Move
    @State private var step = Step.welcome
    @State private var off: Set<Kind> = []

    private var kinds: [Kind] { Kind.shown.filter { !off.contains($0) && PhoneData.granted($0) } }

    var body: some View {
        switch move.phase {
        case .connecting:
            Page(title: "connecting") {
                Para("connecting_note")
                ProgressView().tint(Ink.red).controlSize(.large).padding(.top, 32)
            } actions: { Button("cancel") { move.cancel() }.buttonStyle(Quiet()) }
        case .running: Running()
        case .done: Finished { move.cancel(); step = .welcome }
        case .failed(let e): Failed(error: e) { move.cancel(); step = .connect }
        case .joinNetwork(let link): JoinNetwork(link: link, again: { move.start(link, kinds) }, back: { move.cancel(); step = .connect })
        case .idle:
            switch step {
            case .welcome:
                Page(title: "welcome_title") {
                    Para("welcome_body")
                    Text("welcome_note").font(.copy).foregroundColor(.white).padding(.top, 16)
                } actions: { Button("start") { step = .choose }.buttonStyle(Primary()) }
            case .choose: Choose(off: $off) { step = .connect }
            case .connect:
                Connect(back: { step = .choose }, onLink: { move.start($0, kinds) }, onCode: { move.start(code: $0, address: $1, kinds) })
                    .onAppear { if let l = move.link { move.link = nil; move.start(l, kinds) } }
                    .onChange(of: move.link) { l in if let l { move.link = nil; move.start(l, kinds) } }
            }
        }
    }
}

private struct Choose: View {
    @EnvironmentObject private var move: Move
    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var scene
    @Binding var off: Set<Kind>
    let next: () -> Void
    @State private var counts: [Kind: Int] = [:]
    @State private var picking = false
    @State private var asked = false

    private var chosen: [Kind] { Kind.shown.filter { !off.contains($0) } }

    var body: some View {
        Page(title: "choose_title") {
            ForEach(Kind.shown) { kind in
                Toggle(isOn: Binding(get: { !off.contains(kind) }, set: { if $0 { off.remove(kind) } else { off.insert(kind) } })) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(kind.title).font(.row).foregroundColor(.white)
                        note(kind).font(.small).foregroundColor(Ink.muted)
                    }
                }.tint(Ink.red).padding(.vertical, 12)
                if kind == .docs, !off.contains(.docs) {
                    Button { picking = true } label: { Text("pick_files").font(.row).foregroundColor(Ink.red) }.padding(.bottom, 14)
                }
                Line()
            }
            Text("apple_note").font(.small).lineSpacing(3).foregroundColor(Ink.muted).padding(.vertical, 16)
            if asked, chosen.contains(where: { !PhoneData.granted($0) }) {
                Button { openURL(URL(string: UIApplication.openSettingsURLString)!) } label: { Text("open_settings").font(.row).foregroundColor(Ink.red) }.padding(.bottom, 16)
            }
        } actions: {
            Button("next") {
                Task {
                    if !asked { await PhoneData.ask(chosen); asked = true; await count() } else { next() }
                    if chosen.allSatisfy(PhoneData.granted) { next() }
                }
            }.buttonStyle(Primary()).disabled(chosen.isEmpty)
        }
        .fileImporter(isPresented: $picking, allowedContentTypes: [.pdf, .plainText, .rtf, .commaSeparatedText, .vCard, .epub] + ["docx", "xlsx", "pptx", "doc", "xls", "ppt", "odt", "ods", "odp"].compactMap { UTType(filenameExtension: $0) }, allowsMultipleSelection: true) { r in
            // Access lasts as long as the app is open, and the files themselves aren't copied.
            if case .success(let urls) = r { move.data.documents = urls.filter { $0.startAccessingSecurityScopedResource() }; Task { await count() } }
        }
        .task { await count() }
        .onChange(of: scene) { if $0 == .active { Task { await count() } } }
    }

    private func count() async { for k in Kind.shown where PhoneData.granted(k) { counts[k] = await move.data.part(k).count } }

    private func note(_ kind: Kind) -> Text {
        if kind == .settings { return Text("kind_settings_note") }
        if !PhoneData.granted(kind) { return Text("needs_permission") }
        guard let n = counts[kind] else { return Text("counting") }
        if n == 0 { return Text(kind == .docs ? "docs_note" : "nothing_here") }
        return Text(verbatim: "\(n)")
    }
}

private struct Connect: View {
    let back: () -> Void
    let onLink: (PairingLink) -> Void
    let onCode: (String, String) -> Void
    @State private var typing = false
    @State private var code = ""
    @State private var address = ""

    var body: some View {
        if typing {
            Page(title: "type_code") {
                field("code_label", $code, "code")
                if code.filter({ $0.isLetter || $0.isNumber }).count >= PairingCode.length, PairingCode.normalize(code) == nil {
                    Text("code_invalid").font(.small).foregroundColor(Ink.red).padding(.top, 6)
                }
                field("address_label", $address, "address")
            } actions: {
                Button("connect") { if let c = PairingCode.normalize(code) { onCode(c, address) } }.buttonStyle(Primary()).disabled(PairingCode.normalize(code) == nil)
                Button("use_camera") { typing = false }.buttonStyle(Quiet())
            }
        } else {
            Page(title: "connect_title") {
                Para("connect_body")
                Scanner { if let l = PairingLink($0) { onLink(l) } }
                    .aspectRatio(1, contentMode: .fit).background(Ink.surface).clipShape(RoundedRectangle(cornerRadius: 28)).padding(.vertical, 20)
            } actions: {
                Button("type_code") { typing = true }.buttonStyle(Quiet())
                Button("back", action: back).buttonStyle(Quiet())
            }
        }
    }

    private func field(_ label: LocalizedStringKey, _ value: Binding<String>, _ id: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(label).font(.small).foregroundColor(Ink.muted)
            // Codes and addresses are read left to right in every language.
            TextField("", text: value).font(.row).foregroundColor(.white).tint(Ink.red).autocorrectionDisabled().textInputAutocapitalization(.characters)
                .environment(\.layoutDirection, .leftToRight).multilineTextAlignment(.leading)
                .padding(18).background(Ink.surface, in: RoundedRectangle(cornerRadius: 16)).accessibilityIdentifier(id)
        }.padding(.top, 20)
    }
}

/// An app may join a network for the person only with a paid approval from Apple, so this explains it instead.
private struct JoinNetwork: View {
    let link: PairingLink
    let again: () -> Void
    let back: () -> Void
    @State private var copied = false

    var body: some View {
        Page(title: "join_title") {
            Para("join_body")
            VStack(alignment: .leading, spacing: 6) {
                Text(verbatim: link.ssid ?? "").font(.row).foregroundColor(.white)
                Text(verbatim: link.password ?? "").font(.row).foregroundColor(.white).textSelection(.enabled)
            }.environment(\.layoutDirection, .leftToRight).frame(maxWidth: .infinity, alignment: .leading)
                .padding(18).background(Ink.surface, in: RoundedRectangle(cornerRadius: 16)).padding(.top, 20)
            Button { UIPasteboard.general.string = link.password; copied = true } label: { Text(copied ? "copied" : "copy_password").font(.row).foregroundColor(Ink.red) }.padding(.top, 16)
        } actions: {
            Button("joined", action: again).buttonStyle(Primary())
            Button("back", action: back).buttonStyle(Quiet())
        }
    }
}

private struct Running: View {
    @EnvironmentObject private var move: Move
    var body: some View {
        Page(title: "moving_title") {
            Para("moving_note").padding(.bottom, 12)
            ForEach(move.parts, id: \.kind) { part in
                let p = move.progress[part.kind]
                let finished = done(part.kind)
                let n = finished ? part.count : min(p?.tally.total ?? 0, part.count)
                VStack(spacing: 8) {
                    HStack {
                        Text(part.kind.title).font(.row).foregroundColor(.white)
                        Spacer()
                        if part.kind != .settings { (p == nil ? Text("waiting") : Text("n_of_m \(n) \(part.count)")).font(.small).foregroundColor(Ink.muted) }
                    }
                    GeometryReader { g in
                        Capsule().fill(Ink.surface)
                        Capsule().fill(finished ? Ink.green : Ink.red).frame(width: g.size.width * (finished ? 1 : CGFloat(n) / CGFloat(max(part.count, 1))))
                    }.frame(height: 6)
                }.padding(.vertical, 12)
            }
        } actions: { Button("cancel") { move.cancel() }.buttonStyle(Quiet()) }
    }

    private func done(_ k: Kind) -> Bool {
        guard let c = move.current, let a = Kind.order.firstIndex(of: k), let b = Kind.order.firstIndex(of: c) else { return false }
        return a < b
    }
}

private struct Results: View {
    let result: [Kind: Tally]
    var body: some View {
        ForEach(Kind.order.filter { result[$0] != nil }) { kind in
            let t = result[kind]!
            VStack(alignment: .leading, spacing: 2) {
                Text(kind.title).font(.row).foregroundColor(.white)
                if kind == .settings { Text("kind_settings_note").font(.small).foregroundColor(Ink.muted) } else {
                    if t.added > 0 { Text("n_moved \(t.added)").font(.small).foregroundColor(Ink.muted) }
                    if t.existing > 0 { Text("n_existing \(t.existing)").font(.small).foregroundColor(Ink.muted) }
                    if t.refused + t.failed > 0 { Text("n_failed \(t.refused + t.failed)").font(.small).foregroundColor(Ink.muted) }
                }
            }.padding(.vertical, 12)
            Line()
        }
    }
}

private struct Finished: View {
    @EnvironmentObject private var move: Move
    let close: () -> Void
    var body: some View {
        Page(title: move.result.values.allSatisfy { $0.failed + $0.refused == 0 } ? "done_title" : "done_partial") {
            Results(result: move.result)
            Text("done_calls").font(.small).lineSpacing(3).foregroundColor(Ink.muted).padding(.vertical, 16)
        } actions: { Button("finish", action: close).buttonStyle(Primary()) }
    }
}

private struct Failed: View {
    let error: TransferError
    let again: () -> Void
    var body: some View {
        switch error {
        case .notFound: page("failed_not_found", "failed_not_found_body")
        case .wrongCode: page("failed_code", "failed_code_body")
        default: page("failed_disconnected", "failed_disconnected_body")
        }
    }
    private func page(_ title: LocalizedStringKey, _ text: LocalizedStringKey) -> some View {
        Page(title: title) { Para(text) } actions: { Button("try_again", action: again).buttonStyle(Primary()) }
    }
}
