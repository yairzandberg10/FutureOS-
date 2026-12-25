import AVFoundation
import Contacts
import EventKit
import MediaPlayer
import Photos
import UIKit

/// Everything Apple lets an app read, turned into the shape the new phone knows (protocol/Sessions.kt).
/// Calls, messages, alarms, the wallpaper and Wi-Fi passwords have no door at all; the new phone asks for
/// calls and messages over Bluetooth instead.
final class PhoneData: DataSource {
    var documents: [URL] = []

    // MARK: permission

    static func granted(_ kind: Kind) -> Bool {
        switch kind {
        case .contacts:
            let s = CNContactStore.authorizationStatus(for: .contacts)
            if #available(iOS 18, *) { return s == .authorized || s == .limited }
            return s == .authorized
        case .calendar:
            let s = EKEventStore.authorizationStatus(for: .event)
            if #available(iOS 17, *) { return s == .fullAccess }
            return s == .authorized
        case .photos, .videos:
            let s = PHPhotoLibrary.authorizationStatus(for: .readWrite)
            return s == .authorized || s == .limited
        case .music: return MPMediaLibrary.authorizationStatus() == .authorized
        case .docs, .settings: return true
        }
    }

    static func ask(_ kinds: [Kind]) async {
        if kinds.contains(.contacts) { _ = try? await CNContactStore().requestAccess(for: .contacts) }
        if kinds.contains(.calendar) {
            if #available(iOS 17, *) { _ = try? await EKEventStore().requestFullAccessToEvents() }
            else { _ = try? await EKEventStore().requestAccess(to: .event) }
        }
        if kinds.contains(.photos) || kinds.contains(.videos) { _ = await PHPhotoLibrary.requestAuthorization(for: .readWrite) }
        if kinds.contains(.music) { _ = await MPMediaLibrary.requestAuthorization() }
    }

    func part(_ kind: Kind) async -> Part {
        guard Self.granted(kind) else { return Part(kind: kind, count: 0) }
        switch kind {
        case .contacts:
            var n = 0
            try? CNContactStore().enumerateContacts(with: CNContactFetchRequest(keysToFetch: [CNContactIdentifierKey as CNKeyDescriptor])) { _, _ in n += 1 }
            return Part(kind: kind, count: n)
        case .calendar: return Part(kind: kind, count: events().count)
        case .settings: return Part(kind: kind, count: 1)
        case .photos, .videos: return Part(kind: kind, count: assets(kind).count)
        case .music: return Part(kind: kind, count: songs().count)
        case .docs:
            return Part(kind: kind, count: documents.count, bytes: documents.reduce(0) { $0 + Int64((try? $1.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0) })
        }
    }

    func items(_ kind: Kind) async -> [[[String: Any]]] {
        switch kind {
        case .contacts: return chunks(contacts(), 50)
        case .calendar: return chunks(events(), 100)
        case .settings: return [[await settings()]]
        default: return []
        }
    }

    private func chunks(_ a: [[String: Any]], _ n: Int) -> [[[String: Any]]] { stride(from: 0, to: a.count, by: n).map { Array(a[$0 ..< min($0 + n, a.count)]) } }

    // MARK: contacts

    private func contacts() -> [[String: Any]] {
        // The note field needs a special approval from Apple, so it isn't here.
        let keys: [CNKeyDescriptor] = [
            CNContactFormatter.descriptorForRequiredKeys(for: .fullName),
            CNContactGivenNameKey as CNKeyDescriptor, CNContactFamilyNameKey as CNKeyDescriptor, CNContactMiddleNameKey as CNKeyDescriptor,
            CNContactNamePrefixKey as CNKeyDescriptor, CNContactNameSuffixKey as CNKeyDescriptor, CNContactNicknameKey as CNKeyDescriptor,
            CNContactOrganizationNameKey as CNKeyDescriptor, CNContactJobTitleKey as CNKeyDescriptor, CNContactBirthdayKey as CNKeyDescriptor,
            CNContactPhoneNumbersKey as CNKeyDescriptor, CNContactEmailAddressesKey as CNKeyDescriptor, CNContactPostalAddressesKey as CNKeyDescriptor,
            CNContactUrlAddressesKey as CNKeyDescriptor, CNContactThumbnailImageDataKey as CNKeyDescriptor,
        ]
        var out: [[String: Any]] = []
        try? CNContactStore().enumerateContacts(with: CNContactFetchRequest(keysToFetch: keys)) { c, _ in
            var o: [String: Any] = ["name": CNContactFormatter.string(from: c, style: .fullName) ?? ""]
            func put(_ k: String, _ v: String) { if !v.isEmpty { o[k] = v } }
            put("given", c.givenName); put("family", c.familyName); put("middle", c.middleName); put("prefix", c.namePrefix); put("suffix", c.nameSuffix)
            put("nick", c.nickname); put("org", c.organizationName); put("title", c.jobTitle)
            if let b = c.birthday, let m = b.month, let d = b.day {
                put("bday", b.year.map { String(format: "%04d-%02d-%02d", $0, m, d) } ?? String(format: "--%02d-%02d", m, d))
            }
            o["phones"] = c.phoneNumbers.map { p -> [String: Any] in
                let t = Self.phoneType(p.label)
                return ["n": p.value.stringValue, "t": t, "l": t == "other" ? Self.label(p.label) : ""]
            }
            o["emails"] = c.emailAddresses.map { ["a": $0.value as String, "t": Self.plainType($0.label), "l": ""] }
            o["addr"] = c.postalAddresses.map { ["s": CNPostalAddressFormatter.string(from: $0.value, style: .mailingAddress), "t": Self.plainType($0.label)] }
            o["urls"] = c.urlAddresses.map { ["u": $0.value as String] }
            if let image = c.thumbnailImageData, let jpeg = UIImage(data: image)?.jpegData(compressionQuality: 0.85) { o["photo"] = jpeg.base64EncodedString() }
            out.append(o)
        }
        return out
    }

    private static func label(_ l: String?) -> String { l.map { CNLabeledValue<NSString>.localizedString(forLabel: $0) } ?? "" }
    private static func plainType(_ l: String?) -> String { l == CNLabelHome ? "home" : l == CNLabelWork ? "work" : "other" }
    private static func phoneType(_ l: String?) -> String {
        switch l {
        case CNLabelPhoneNumberMobile, CNLabelPhoneNumberiPhone, nil: return "mobile"
        case CNLabelPhoneNumberMain: return "main"
        case CNLabelPhoneNumberHomeFax, CNLabelPhoneNumberWorkFax, CNLabelPhoneNumberOtherFax: return "fax"
        default: return plainType(l)
        }
    }

    // MARK: calendar

    /// From half a year back to three years on. A repeating event goes once, with its rule.
    private func events() -> [[String: Any]] {
        let store = EKEventStore()
        // Holidays and birthdays are made again by the new phone.
        let own = store.calendars(for: .event).filter { $0.type != .birthday && $0.type != .subscription }
        guard !own.isEmpty else { return [] }
        let now = Date()
        let all = store.events(matching: store.predicateForEvents(withStart: now.addingTimeInterval(-183 * 86400), end: now.addingTimeInterval(3 * 365 * 86400), calendars: own))
        var out: [[String: Any]] = []
        var series: [String: Int] = [:]
        for e in all {
            var o = Self.event(e)
            if let rule = e.recurrenceRules?.first, !e.isDetached, let text = Rule.text(rule), let id = e.calendarItemIdentifier as String? {
                if series[id] != nil { continue }
                series[id] = out.count
                o["rrule"] = text
            }
            out.append(o)
        }
        // A changed day of a series is an event of its own, so the series skips it.
        for e in all where e.isDetached {
            if let i = series[e.calendarItemIdentifier] { out[i]["skip"] = (out[i]["skip"] as? [Int64] ?? []) + [Self.ms(e.occurrenceDate)] }
        }
        return out
    }

    private static func ms(_ d: Date) -> Int64 { Int64(d.timeIntervalSince1970 * 1000) }

    private static func event(_ e: EKEvent) -> [String: Any] {
        var start = e.startDate ?? Date(), end = e.endDate ?? start
        if e.isAllDay {
            // Android keeps a whole day as midnight to midnight in UTC, with the end on the day after.
            var utc = Calendar(identifier: .gregorian); utc.timeZone = TimeZone(identifier: "UTC")!
            let here = Calendar.current
            func day(_ d: Date) -> Date { utc.date(from: here.dateComponents([.year, .month, .day], from: d)) ?? d }
            start = day(start); end = utc.date(byAdding: .day, value: 1, to: day(end)) ?? end
        }
        return [
            "title": e.title ?? "", "desc": e.notes ?? "", "loc": e.location ?? "", "start": ms(start), "end": ms(end), "allDay": e.isAllDay,
            "tz": (e.timeZone ?? .current).identifier,
            "alerts": (e.alarms ?? []).filter { $0.absoluteDate == nil && $0.relativeOffset <= 0 }.map { Int(-$0.relativeOffset / 60) },
        ]
    }

    // MARK: settings

    @MainActor private func settings() -> [String: Any] {
        let hours = DateFormatter.dateFormat(fromTemplate: "j", options: 0, locale: .current) ?? ""
        let sizes: [UIContentSizeCategory: Double] = [.extraSmall: 0.85, .small: 0.9, .medium: 0.95, .large: 1, .extraLarge: 1.1, .extraExtraLarge: 1.2, .extraExtraExtraLarge: 1.3]
        return [
            "lang": Locale.preferredLanguages.first ?? "he", "tz": TimeZone.current.identifier, "h24": !hours.contains("a"),
            "dark": UIScreen.main.traitCollection.userInterfaceStyle == .dark,
            "font": sizes[UIScreen.main.traitCollection.preferredContentSizeCategory] ?? 1.4,
            "bright": Double(UIScreen.main.brightness), "invert": UIAccessibility.isInvertColorsEnabled,
        ]
    }

    // MARK: files

    func files(_ kind: Kind) async -> [OfferedFile] {
        switch kind {
        case .photos, .videos:
            let albums = albumNames()
            return assets(kind).enumerated().compactMap { i, a in
                guard let r = Self.resource(a) else { return nil }
                let shot = a.mediaSubtypes.contains(.photoScreenshot)
                return OfferedFile(id: i, name: Self.name(r, a), modified: a.creationDate, uid: a.localIdentifier, folder: shot ? "Screenshots" : albums[a.localIdentifier] ?? "")
            }
        case .music:
            return songs().enumerated().map { i, s in
                OfferedFile(id: i, name: [s.artist, s.title].compactMap { $0 }.joined(separator: " - ") + ".m4a", modified: s.dateAdded, uid: "song/\(s.persistentID)")
            }
        case .docs:
            return documents.enumerated().map { i, u in
                let v = try? u.resourceValues(forKeys: [.fileSizeKey, .contentModificationDateKey])
                return OfferedFile(id: i, name: u.lastPathComponent, size: Int64(v?.fileSize ?? -1), modified: v?.contentModificationDate, uid: "doc/\(u.lastPathComponent)")
            }
        default: return []
        }
    }

    func open(_ kind: Kind, _ file: OfferedFile) async -> (url: URL, temporary: Bool)? {
        switch kind {
        case .photos, .videos:
            guard let a = PHAsset.fetchAssets(withLocalIdentifiers: [file.uid], options: nil).firstObject, let r = Self.resource(a) else { return nil }
            let options = PHAssetResourceRequestOptions()
            options.isNetworkAccessAllowed = true // what is only in iCloud comes down first
            let url = Self.temporary()
            do { try await PHAssetResourceManager.default().writeData(for: r, toFile: url, options: options); return (url, true) }
            catch { try? FileManager.default.removeItem(at: url); return nil }
        case .music:
            guard file.id < songs().count, let source = songs()[file.id].assetURL,
                  let export = AVAssetExportSession(asset: AVURLAsset(url: source), presetName: AVAssetExportPresetAppleM4A) else { return nil }
            let url = Self.temporary()
            export.outputURL = url
            export.outputFileType = .m4a
            await export.export()
            return export.status == .completed ? (url, true) : nil
        case .docs:
            return file.id < documents.count ? (documents[file.id], false) : nil
        default: return nil
        }
    }

    private static func temporary() -> URL { FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString) }

    private func assets(_ kind: Kind) -> [PHAsset] {
        let o = PHFetchOptions()
        o.sortDescriptors = [NSSortDescriptor(key: "creationDate", ascending: true)]
        let r = PHAsset.fetchAssets(with: kind == .photos ? .image : .video, options: o)
        return r.objects(at: IndexSet(integersIn: 0 ..< r.count))
    }

    /// The picture as it looks now, with the edits, and not the original under them.
    private static func resource(_ a: PHAsset) -> PHAssetResource? {
        let all = PHAssetResource.assetResources(for: a)
        let wanted: [PHAssetResourceType] = a.mediaType == .video ? [.fullSizeVideo, .video] : [.fullSizePhoto, .photo]
        return wanted.lazy.compactMap { t in all.first { $0.type == t } }.first
    }

    private static func name(_ r: PHAssetResource, _ a: PHAsset) -> String {
        // An edited picture is called FullSizeRender.jpg; the name people know is the original's.
        let original = PHAssetResource.assetResources(for: a).first { $0.type == .photo || $0.type == .video }?.originalFilename ?? r.originalFilename
        return (original as NSString).deletingPathExtension + "." + (r.originalFilename as NSString).pathExtension
    }

    private func albumNames() -> [String: String] {
        var out: [String: String] = [:]
        PHAssetCollection.fetchAssetCollections(with: .album, subtype: .albumRegular, options: nil).enumerateObjects { album, _, _ in
            guard let title = album.localizedTitle else { return }
            PHAsset.fetchAssets(in: album, options: nil).enumerateObjects { a, _, _ in if out[a.localIdentifier] == nil { out[a.localIdentifier] = title } }
        }
        return out
    }

    /// Songs that are really on the phone. Apple Music's own are locked and stay there.
    private func songs() -> [MPMediaItem] { (MPMediaQuery.songs().items ?? []).filter { $0.assetURL != nil && !$0.hasProtectedAsset && !$0.isCloudItem } }
}

/// iPhone's repeat rule in the words Android's calendar reads (RFC 5545).
enum Rule {
    private static let days = ["", "SU", "MO", "TU", "WE", "TH", "FR", "SA"]

    static func text(_ r: EKRecurrenceRule) -> String? {
        // "Ten times" counts from the first one, which may be before what is read here. Those go one by one.
        if let end = r.recurrenceEnd, end.occurrenceCount > 0 { return nil }
        var p: [String]
        switch r.frequency {
        case .daily: p = ["FREQ=DAILY"]
        case .weekly: p = ["FREQ=WEEKLY"]
        case .monthly: p = ["FREQ=MONTHLY"]
        case .yearly: p = ["FREQ=YEARLY"]
        @unknown default: return nil
        }
        if r.interval > 1 { p.append("INTERVAL=\(r.interval)") }
        if let end = r.recurrenceEnd?.endDate {
            let f = DateFormatter()
            f.locale = Locale(identifier: "en_US_POSIX"); f.timeZone = TimeZone(identifier: "UTC"); f.dateFormat = "yyyyMMdd'T'HHmmss'Z'"
            p.append("UNTIL=" + f.string(from: end))
        }
        func list(_ name: String, _ v: [NSNumber]?) { if let v, !v.isEmpty { p.append(name + "=" + v.map(\.stringValue).joined(separator: ",")) } }
        if let d = r.daysOfTheWeek, !d.isEmpty { p.append("BYDAY=" + d.map { ($0.weekNumber == 0 ? "" : "\($0.weekNumber)") + days[$0.dayOfTheWeek.rawValue] }.joined(separator: ",")) }
        list("BYMONTHDAY", r.daysOfTheMonth)
        list("BYMONTH", r.monthsOfTheYear)
        list("BYSETPOS", r.setPositions)
        return p.joined(separator: ";")
    }
}
