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
                Para("connecting_note").arrive(1)
                NewPhone().frame(height: 440).padding(.top, 36).arrive(2)
            } actions: { Button("cancel") { move.cancel() }.quiet() }
        case .running: Running()
        case .done: Finished { move.cancel(); step = .welcome }
        case .failed(let e): Failed(error: e) { move.cancel(); step = .connect }
        case .joinNetwork(let link): JoinNetwork(link: link, again: { move.start(link, kinds) }, back: { move.cancel(); step = .connect })
        case .idle:
            switch step {
            case .welcome:
                Page(title: "welcome_title", picture: "StudioLook") {} actions: { Button("start") { step = .choose }.primary() }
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
            ForEach(0 ..< (Kind.shown.count + 1) / 2, id: \.self) { row in
                HStack(alignment: .top, spacing: 12) {
                    tile(Kind.shown[row * 2])
                    if row * 2 + 1 < Kind.shown.count { tile(Kind.shown[row * 2 + 1]) } else { Color.clear.frame(maxWidth: .infinity, maxHeight: 1) }
                }.fixedSize(horizontal: false, vertical: true).padding(.bottom, 12).arrive(row + 1)
            }
            if !off.contains(.docs) { Button("pick_files") { picking = true }.light().padding(.bottom, 8) }
            if asked, chosen.contains(where: { !PhoneData.granted($0) }) {
                Button("open_settings") { openURL(URL(string: UIApplication.openSettingsURLString)!) }.light().padding(.bottom, 8)
            }
            Text("apple_note").font(.small).lineSpacing(3).foregroundColor(Ink.muted).padding(.vertical, 10)
        } actions: {
            Button("next") {
                Task {
                    if !asked { await PhoneData.ask(chosen); asked = true; await count() } else { next() }
                    if chosen.allSatisfy(PhoneData.granted) { next() }
                }
            }.primary().disabled(chosen.isEmpty)
        }
        .fileImporter(isPresented: $picking, allowedContentTypes: [.pdf, .plainText, .rtf, .commaSeparatedText, .vCard, .epub] + ["docx", "xlsx", "pptx", "doc", "xls", "ppt", "odt", "ods", "odp"].compactMap { UTType(filenameExtension: $0) }, allowsMultipleSelection: true) { r in
            // Access lasts as long as the app is open, and the files themselves aren't copied.
            if case .success(let urls) = r { move.data.documents = urls.filter { $0.startAccessingSecurityScopedResource() }; Task { await count() } }
        }
        .task { await count() }
        .onChange(of: scene) { if $0 == .active { Task { await count() } } }
    }

    private func count() async { for k in Kind.shown where PhoneData.granted(k) { counts[k] = await move.data.part(k).count } }

    /// One thing to take: dark when it's on its way, with its number once the phone let us count.
    private func tile(_ kind: Kind) -> some View {
        let on = !off.contains(kind), number = kind == .settings || !PhoneData.granted(kind) ? 0 : counts[kind] ?? 0
        return Button { if on { off.insert(kind) } else { off.remove(kind) } } label: {
            VStack(alignment: .leading, spacing: 0) {
                HStack { Spacer(minLength: 0); Check(on: on) }
                Spacer(minLength: 14)
                if number > 0 { Text(verbatim: number.formatted(.number.locale(Locale(identifier: "en")))).font(.number).tracking(-0.7) }
                Text(kind.title).font(number > 0 ? .small : .row).opacity(number > 0 ? 0.72 : 1)
                if let n = note(kind) { n.font(.small).opacity(0.72) }
            }
            .foregroundColor(on ? .white : Ink.text).multilineTextAlignment(.leading)
            .padding(16).frame(maxWidth: .infinity, minHeight: 138, maxHeight: .infinity, alignment: .leading)
            .background(on ? Ink.text : Ink.tile, in: RoundedRectangle(cornerRadius: 28, style: .continuous))
            .animation(.easeOut(duration: 0.18), value: on)
        }
        .buttonStyle(Sink()).accessibilityIdentifier(kind.rawValue).accessibilityAddTraits(on ? .isSelected : [])
    }

    private func note(_ kind: Kind) -> Text? {
        if kind == .settings { return Text("kind_settings_note") }
        if !PhoneData.granted(kind) { return asked ? Text("needs_permission") : nil }
        guard let n = counts[kind] else { return Text("counting") }
        return n > 0 ? nil : Text(kind == .docs ? "docs_note" : "nothing_here")
    }
}

private struct Sink: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.scaleEffect(configuration.isPressed ? 0.96 : 1).animation(.spring(response: 0.25, dampingFraction: 0.7), value: configuration.isPressed)
    }
}

private struct Check: View {
    let on: Bool
    var body: some View {
        ZStack {
            Circle().strokeBorder(Ink.text.opacity(on ? 0 : 0.25), lineWidth: 2)
            Circle().fill(.white).scaleEffect(on ? 1 : 0.01)
            Path { $0.move(to: CGPoint(x: 8.2, y: 14.7)); $0.addLine(to: CGPoint(x: 12.4, y: 18.9)); $0.addLine(to: CGPoint(x: 20.3, y: 10)) }
                .stroke(Ink.text, style: StrokeStyle(lineWidth: 3, lineCap: .round, lineJoin: .round)).opacity(on ? 1 : 0)
        }
        .frame(width: 28, height: 28).environment(\.layoutDirection, .leftToRight).animation(.spring(response: 0.3, dampingFraction: 0.7), value: on)
    }
}

/// The four red corners around the code, breathing slowly while it looks.
private struct Corners: View {
    @State private var out = false
    @Environment(\.accessibilityReduceMotion) private var still
    var body: some View {
        GeometryReader { g in
            let s = g.size.width, r: CGFloat = 30, arm: CGFloat = 30
            ForEach(0 ..< 4, id: \.self) { i in
                Path { p in
                    p.move(to: CGPoint(x: 0, y: r + arm)); p.addLine(to: CGPoint(x: 0, y: r))
                    p.addArc(center: CGPoint(x: r, y: r), radius: r, startAngle: .degrees(180), endAngle: .degrees(270), clockwise: false)
                    p.addLine(to: CGPoint(x: r + arm, y: 0))
                }
                .stroke(Ink.red, style: StrokeStyle(lineWidth: 6, lineCap: .round))
                .frame(width: s, height: s).rotationEffect(.degrees(Double(i) * 90))
            }
        }
        .aspectRatio(1, contentMode: .fit).scaleEffect(out ? 1 : 0.95).environment(\.layoutDirection, .leftToRight)
        .onAppear { if !still { withAnimation(.easeInOut(duration: 1.1).repeatForever()) { out = true } } }.accessibilityHidden(true)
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
                    Text("code_invalid").font(.small).foregroundColor(Ink.redText).padding(.top, 6)
                }
                field("address_label", $address, "address")
            } actions: {
                Button("connect") { if let c = PairingCode.normalize(code) { onCode(c, address) } }.primary().disabled(PairingCode.normalize(code) == nil)
                Button("use_camera") { typing = false }.quiet()
            }
        } else {
            ZStack {
                Color(white: 0.09).ignoresSafeArea()
                Scanner { if let l = PairingLink($0) { onLink(l) } }.ignoresSafeArea()
                LinearGradient(stops: [.init(color: .black.opacity(0.6), location: 0), .init(color: .clear, location: 0.34), .init(color: .clear, location: 0.7), .init(color: .black.opacity(0.6), location: 1)], startPoint: .top, endPoint: .bottom)
                    .ignoresSafeArea().allowsHitTesting(false)
                Corners().frame(maxWidth: 260)
                VStack(alignment: .leading, spacing: 8) {
                    Text("connect_title").font(.pageTitle).tracking(-0.9).foregroundColor(.white).padding(.top, 28).accessibilityAddTraits(.isHeader).arrive()
                    Spacer()
                    Button("type_code") { typing = true }.light()
                    Button("back", action: back).buttonStyle(.plain).font(.action).foregroundColor(.white).frame(maxWidth: .infinity, minHeight: 56).padding(.bottom, 8)
                }.frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 24)
            }.preferredColorScheme(.dark)
        }
    }

    private func field(_ label: LocalizedStringKey, _ value: Binding<String>, _ id: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(label).font(.small).foregroundColor(Ink.muted)
            // Codes and addresses are read left to right in every language.
            TextField("", text: value).font(.row).foregroundColor(Ink.text).tint(Ink.red).autocorrectionDisabled().textInputAutocapitalization(.characters)
                .environment(\.layoutDirection, .leftToRight).multilineTextAlignment(.leading)
                .padding(20).background(Ink.tile, in: RoundedRectangle(cornerRadius: 20, style: .continuous)).accessibilityIdentifier(id)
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
                Text(verbatim: link.ssid ?? "").font(.row).foregroundColor(Ink.text)
                Text(verbatim: link.password ?? "").font(.row).foregroundColor(Ink.text).textSelection(.enabled)
            }.environment(\.layoutDirection, .leftToRight).frame(maxWidth: .infinity, alignment: .leading)
                .padding(20).background(Ink.tile, in: RoundedRectangle(cornerRadius: 20, style: .continuous)).padding(.top, 20)
            Button(copied ? "copied" : "copy_password") { UIPasteboard.general.string = link.password; copied = true }.light().padding(.top, 12)
        } actions: {
            Button("joined", action: again).primary()
            Button("back", action: back).quiet()
        }
    }
}

private struct Running: View {
    @EnvironmentObject private var move: Move

    /// How much of everything is there, by what each kind weighs roughly.
    private var percent: Int {
        var all = 0.0, done = 0.0
        for p in move.parts {
            let weight = Double(p.count) * (p.kind == .videos ? 40 : p.kind == .music ? 5 : p.kind.isItems ? 0.1 : 2)
            all += weight
            done += weight * (past(p.kind) ? 1 : min(1, Double(move.progress[p.kind]?.tally.total ?? 0) / Double(max(p.count, 1))))
        }
        return all == 0 ? 0 : min(99, Int(done / all * 100))
    }

    var body: some View {
        let part = move.parts.first { $0.kind == move.current }
        VStack(spacing: 0) {
            HStack(alignment: .firstTextBaseline, spacing: 4) {
                Text(verbatim: "\(percent)").font(.custom("Heebo-ExtraBold", fixedSize: 108)).tracking(-5).monospacedDigit()
                Text(verbatim: "%").font(.custom("Heebo-ExtraBold", fixedSize: 48))
            }.environment(\.layoutDirection, .leftToRight).foregroundColor(Ink.text).frame(height: 112).padding(.top, 12).accessibilityElement(children: .combine)
            Text(part?.kind.title ?? "moving_title").font(.number).tracking(-0.7).foregroundColor(Ink.text)
            Group {
                if let part, part.kind != .settings { Text("n_of_m \(min(move.progress[part.kind]?.tally.total ?? 0, part.count)) \(part.count)") } else { Text(verbatim: " ") }
            }.font(.copy).foregroundColor(Ink.muted)
            NewPhone(kind: part?.kind).padding(.top, 20).frame(maxHeight: .infinity)
            Text("moving_note").font(.small).foregroundColor(Ink.muted).multilineTextAlignment(.center).padding(.top, 8)
            Button("cancel") { move.cancel() }.quiet()
        }
        .padding(.horizontal, 24).frame(maxWidth: .infinity, maxHeight: .infinity).background(Room())
    }

    private func past(_ k: Kind) -> Bool {
        guard let c = move.current, let a = Kind.order.firstIndex(of: k), let b = Kind.order.firstIndex(of: c) else { return false }
        return a < b
    }
}

/// Big numbers of what went over, and one quiet line for whatever didn't.
private struct Results: View {
    let result: [Kind: Tally]
    var body: some View {
        let kinds = Kind.shown.filter { $0 != .settings && (result[$0]?.total ?? 0) > 0 }
        ForEach(Array(kinds.enumerated()), id: \.element) { i, kind in
            let t = result[kind]!
            VStack(alignment: .leading, spacing: 0) {
                HStack(alignment: .firstTextBaseline, spacing: 12) {
                    Text(verbatim: (t.added + t.existing).formatted(.number.locale(Locale(identifier: "en")))).font(.pageTitle).tracking(-1.2).foregroundColor(Ink.text)
                    Text(kind.title).font(.custom("Heebo-Medium", size: 22, relativeTo: .body)).foregroundColor(Ink.muted)
                }
                if t.existing > 0 { Text("n_existing \(t.existing)").font(.small).foregroundColor(Ink.muted) }
                if t.refused + t.failed > 0 { Text("n_failed \(t.refused + t.failed)").font(.small).foregroundColor(Ink.muted) }
            }.padding(.vertical, 5).arrive(i + 1)
        }
        if result[.settings] != nil { Text("settings_moved").font(.row).foregroundColor(Ink.text).padding(.top, 8).arrive(kinds.count + 1) }
    }
}

private struct Finished: View {
    @EnvironmentObject private var move: Move
    let close: () -> Void
    var body: some View {
        Page(title: move.result.values.allSatisfy { $0.failed + $0.refused == 0 } ? "done_title" : "done_partial", titleFont: .heavy(68)) {
            Results(result: move.result)
            Text("done_calls").font(.small).lineSpacing(3).foregroundColor(Ink.muted).padding(.vertical, 16)
        } actions: {
            Text("welcome_note").font(.copy).foregroundColor(Ink.muted).frame(maxWidth: .infinity, alignment: .leading)
            Button("finish", action: close).primary()
        }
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
        Page(title: title) { Para(text) } actions: { Button("try_again", action: again).primary() }
    }
}
