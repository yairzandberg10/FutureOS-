import EventKit
import XCTest
@testable import FutureTransfer

final class ProtocolTests: XCTestCase {
    private func hex(_ d: Data) -> String { d.map { String(format: "%02x", $0) }.joined() }

    /// The same numbers as TransferTest.kt: if either side changes, the phones no longer understand each other.
    func testKeysMatchTheNewPhone() {
        let k = SecureChannel.derive(shared: Data((0 ..< 32).map { UInt8($0) }), code: "ABCDEFGHJKLMNPQR", transcript: sha("transcript"))
        XCTAssertEqual(hex(k.clientToServer), "7d98a2aec21b32ddd3de5b006cec16bed653577e97d56dc6efc1e1f31664fb94")
        XCTAssertEqual(hex(k.serverToClient), "08d9e2ac29bcd374a705a9277b4e1942fc1228ffc93246abc29199be659117b3")
        XCTAssertEqual(hex(k.serverTag), "6bada2213bba6e4859dee9f256dcf1aebb90a73c771b119d06f8c92b70e3b438")
        XCTAssertEqual(hex(k.clientTag), "d4cf7f426d651b7c9b92baabfdd7fc8c6d8c94d024bd1020fe8dc63901beac1d")
    }

    func testCodeAndLink() {
        XCTAssertEqual(PairingCode.normalize("abcd efgh-jklm npqr"), "ABCDEFGHJKLMNPQR")
        XCTAssertNil(PairingCode.normalize("ABCD EFGH JKLM NPQ0"))
        let l = PairingLink("futurephone://transfer?v=1&h=192.168.1.20%2C10.0.0.5&p=47800&c=ABCDEFGHJKLMNPQR&s=AndroidShare%201&w=p%2Bw%26d")
        XCTAssertEqual(l, PairingLink(hosts: ["192.168.1.20", "10.0.0.5"], port: 47800, code: "ABCDEFGHJKLMNPQR", ssid: "AndroidShare 1", password: "p+w&d"))
        XCTAssertNil(PairingLink("https://transfer?v=1&h=1.1.1.1&p=1&c=ABCDEFGHJKLMNPQR"))
        XCTAssertNil(PairingLink("futurephone://transfer?v=1&h=a/b&p=1&c=ABCDEFGHJKLMNPQR"))
    }

    func testRepeatRules() {
        let weekly = EKRecurrenceRule(recurrenceWith: .weekly, interval: 2, daysOfTheWeek: [EKRecurrenceDayOfWeek(.sunday), EKRecurrenceDayOfWeek(.wednesday)], daysOfTheMonth: nil, monthsOfTheYear: nil, weeksOfTheYear: nil, daysOfTheYear: nil, setPositions: nil, end: nil)
        XCTAssertEqual(Rule.text(weekly), "FREQ=WEEKLY;INTERVAL=2;BYDAY=SU,WE")
        let until = EKRecurrenceRule(recurrenceWith: .yearly, interval: 1, end: EKRecurrenceEnd(end: Date(timeIntervalSince1970: 1_800_000_000)))
        XCTAssertEqual(Rule.text(until), "FREQ=YEARLY;UNTIL=20270115T080000Z")
        XCTAssertNil(Rule.text(EKRecurrenceRule(recurrenceWith: .daily, interval: 1, end: EKRecurrenceEnd(occurrenceCount: 5))))
    }

    func testEveryTextIsTranslated() throws {
        func keys(_ lang: String) throws -> Set<String> {
            let path = try XCTUnwrap(Bundle.main.path(forResource: "Localizable", ofType: "strings", inDirectory: nil, forLocalization: lang))
            return Set((NSDictionary(contentsOfFile: path) as? [String: String] ?? [:]).keys)
        }
        XCTAssertEqual(try keys("he"), try keys("en"))
        XCTAssertGreaterThan(try keys("he").count, 40)
    }
}

import CryptoKit
private func sha(_ s: String) -> Data { Data(SHA256.hash(data: Data(s.utf8))) }
