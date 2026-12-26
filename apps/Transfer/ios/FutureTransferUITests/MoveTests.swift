import XCTest

/// The whole way through the app, against the new phone's own code running on the same machine
/// (.github/scripts/transfer-iphone.sh). The simulator has a gallery and contacts of its own.
final class MoveTests: XCTestCase {
    private let app = XCUIApplication()

    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name; a.lifetime = .keepAlways
        add(a)
    }

    /// Says yes to the questions iOS asks. For photos the full answer is the middle one of three.
    private func allow(until next: XCUIElement?) {
        let system = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for _ in 0 ..< 6 {
            let alert = system.alerts.firstMatch
            guard alert.waitForExistence(timeout: 4) else { if next?.exists ?? true { return }; continue }
            shot("iphone-question")
            let n = alert.buttons.count
            alert.buttons.element(boundBy: n == 3 ? 1 : n - 1).tap()
            sleep(1)
        }
    }

    /// The page moves up for the keyboard, and a tap in that moment misses the field.
    private func write(_ text: String, in id: String) {
        let field = app.textFields[id]
        for _ in 0 ..< 4 {
            field.tap()
            let focused = NSPredicate { _, _ in (field.value(forKey: "hasKeyboardFocus") as? Bool) ?? false }
            if XCTWaiter.wait(for: [expectation(for: focused, evaluatedWith: nil)], timeout: 4) == .completed { break }
        }
        field.typeText(text)
    }

    func testMove() throws {
        let code = try XCTUnwrap(ProcessInfo.processInfo.environment["TRANSFER_CODE"], "run through transfer-iphone.sh")
        continueAfterFailure = false
        app.launchArguments = ["-AppleLanguages", "(he)", "-AppleLocale", "he_IL"]
        app.launch()
        XCTAssertTrue(app.buttons["מתחילים"].waitForExistence(timeout: 30))
        shot("iphone-01-welcome")
        app.buttons["מתחילים"].tap()
        XCTAssertTrue(app.staticTexts["מה לוקחים?"].waitForExistence(timeout: 10))
        // Music asks a question of its own that a simulator has no answer for.
        app.buttons["music"].tap()
        sleep(3)
        shot("iphone-02-choose")
        app.buttons["להעביר"].tap()
        allow(until: app.staticTexts["כוונו אל הקוד"])
        XCTAssertTrue(app.staticTexts["כוונו אל הקוד"].waitForExistence(timeout: 20))
        allow(until: nil)
        shot("iphone-03-scan")
        app.buttons["הקלדת הקוד"].tap()
        write(code, in: "code")
        write("127.0.0.1:47800\n", in: "address")
        shot("iphone-04-code")
        app.buttons["התחברות"].tap()
        allow(until: nil)
        if app.buttons["ביטול"].waitForExistence(timeout: 15) {
            for i in 0 ..< 6 where !app.buttons["סיום"].exists { shot("iphone-05-moving-\(i)"); usleep(300_000) }
        }
        XCTAssertTrue(app.buttons["סיום"].waitForExistence(timeout: 180))
        sleep(2)
        shot("iphone-06-done")
    }
}
