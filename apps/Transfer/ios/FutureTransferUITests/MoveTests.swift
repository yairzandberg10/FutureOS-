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

    func testMove() throws {
        let code = try XCTUnwrap(ProcessInfo.processInfo.environment["TRANSFER_CODE"], "run through transfer-iphone.sh")
        continueAfterFailure = false
        app.launchArguments = ["-AppleLanguages", "(he)", "-AppleLocale", "he_IL"]
        app.launch()
        XCTAssertTrue(app.staticTexts["עוברים ל-Future Phone"].waitForExistence(timeout: 30))
        shot("iphone-01-welcome")
        app.buttons["מתחילים"].tap()
        XCTAssertTrue(app.staticTexts["מה להעביר?"].waitForExistence(timeout: 10))
        // Music asks a question of its own that a simulator has no answer for.
        app.switches.element(boundBy: 4).switches.firstMatch.tap()
        sleep(3)
        shot("iphone-02-choose")
        app.buttons["המשך"].tap()
        allow(until: app.staticTexts["סרקו את הקוד"])
        XCTAssertTrue(app.staticTexts["סרקו את הקוד"].waitForExistence(timeout: 20))
        allow(until: nil)
        shot("iphone-03-scan")
        app.buttons["הקלדת הקוד"].tap()
        app.textFields["code"].tap(); app.textFields["code"].typeText(code)
        app.textFields["address"].tap(); app.textFields["address"].typeText("127.0.0.1:47800\n")
        shot("iphone-04-code")
        app.buttons["התחברות"].tap()
        allow(until: nil)
        if app.staticTexts["מעביר"].waitForExistence(timeout: 15) { shot("iphone-05-moving") }
        XCTAssertTrue(app.buttons["סיום"].waitForExistence(timeout: 180))
        shot("iphone-06-done")
    }
}
