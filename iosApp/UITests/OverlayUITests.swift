import XCTest

final class OverlayUITests: XCTestCase {
    private var app: XCUIApplication!

    override func setUp() {
        continueAfterFailure = false
        XCUIDevice.shared.orientation = .portrait
        app = XCUIApplication()
        app.launch()
        XCTAssertTrue(waitFor { $0.overlay.width == 56 }, "bubble window never appeared: \(status())")
    }

    override func tearDown() {
        XCUIDevice.shared.orientation = .portrait
    }

    func testDragMovesBubbleWithFingerAndSnapsToEdge() {
        let start = status().overlay
        point(start.midX, start.midY).press(forDuration: 0.15, thenDragTo: point(120, 480), withVelocity: 600, thenHoldForDuration: 0.2)
        XCTAssertTrue(waitFor { $0.overlay.minX < 40 }, "did not snap left: \(status())")
        let end = status().overlay
        XCTAssertEqual(end.midY, 480, accuracy: 12, "bubble did not follow the finger: \(status())")
        XCTAssertEqual(status().key, "host")

        point(end.midX, end.midY).tap()
        XCTAssertTrue(waitFor { $0.overlay.height > 200 }, "panel did not open: \(status())")
        XCTAssertEqual(status().overlay.height, status().screen.height * 0.45, accuracy: 2)
        XCTAssertEqual(status().key, "host", "tapping the bubble must not make the overlay key")
    }

    func testSearchTakesKeyOnlyWhileFocusedAndStaysAboveKeyboard() {
        openPanel()
        let panel = status().overlay
        point(panel.maxX - 60, panel.minY + 72).tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 3), "keyboard never appeared")
        XCTAssertTrue(waitFor { $0.key == "overlay" }, "search focus did not make overlay key: \(status())")
        let keyboardTop = app.keyboards.firstMatch.frame.minY
        XCTAssertTrue(waitFor { $0.overlay.maxY <= keyboardTop + 1 }, "panel hidden by keyboard: \(status()) kb=\(keyboardTop)")
        app.typeText("burst")
        attachScreenshot("keyboard-typed")
        let search = app.descendants(matching: .any)["debugConsoleSearch"]
        XCTAssertTrue(search.exists, "search field not exposed to accessibility")
        XCTAssertEqual(search.value as? String, "burst")

        let raised = status().overlay
        point(raised.maxX - 18, raised.minY + 22 + 16).tap()
        XCTAssertTrue(waitFor { $0.overlay.width == 56 }, "close did not collapse: \(status())")
        XCTAssertTrue(waitFor { $0.key == "host" }, "host key window not restored: \(status())")

        let host = element("hostField")
        host.tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 3))
        host.typeText("abc")
        XCTAssertEqual(host.value as? String, "abc")

        scrollTo(element("keyWindowAlert")).tap()
        XCTAssertTrue(app.alerts["Key window alert"].waitForExistence(timeout: 3))
        app.alerts.buttons["OK"].tap()
    }

    func testNetworkTabListAndDetail() {
        element("fakeRequests").tap()
        openPanel()
        let networkTab = app.descendants(matching: .any)["networkTab"]
        XCTAssertTrue(networkTab.waitForExistence(timeout: 3), "network tab not exposed")
        tapInOverlay(networkTab)
        let rows = app.descendants(matching: .any).matching(identifier: "networkRow")
        XCTAssertTrue(rows.firstMatch.waitForExistence(timeout: 3), "no network rows")
        XCTAssertEqual(rows.count, 5)
        XCTAssertTrue(app.descendants(matching: .any)["networkSpinner"].exists, "in-flight spinner missing")
        Thread.sleep(forTimeInterval: 1)
        attachScreenshot("network-list")

        // Newest first: row 0 is the Mute mutation, row 1 the Accounts query; both share the /graphql URL.
        let chevrons = app.descendants(matching: .any).matching(identifier: "networkRowChevron")
        tapInOverlay(chevrons.element(boundBy: 1))
        let body = app.descendants(matching: .any)["networkRowBody"]
        XCTAssertTrue(body.waitForExistence(timeout: 3), "inline request body did not expand")
        XCTAssertFalse(app.descendants(matching: .any)["networkDetail"].exists, "chevron must not open the detail view")
        XCTAssertTrue(bodyText(contains: "query Accounts"), "expanded body should show the unescaped GraphQL query")
        tapInOverlay(chevrons.element(boundBy: 0))
        XCTAssertTrue(bodyText(contains: "mutation Mute"), "second row should expand independently")
        XCTAssertEqual(app.descendants(matching: .any).matching(identifier: "networkRowBody").count, 2)
        attachScreenshot("network-rows-expanded")
        tapInOverlay(chevrons.element(boundBy: 0))
        XCTAssertTrue(waitUntil { app.descendants(matching: .any).matching(identifier: "networkRowBody").count == 1 }, "collapse failed")

        tapInOverlay(rows.element(boundBy: 1))
        XCTAssertTrue(app.descendants(matching: .any)["networkDetail"].waitForExistence(timeout: 3), "row tap did not open detail")
        tapInOverlay(app.descendants(matching: .any)["networkSectionRequest"])
        attachScreenshot("network-detail-request")
        tapInOverlay(app.descendants(matching: .any)["networkSectionResponse"])
        attachScreenshot("network-detail-response")
        tapInOverlay(app.descendants(matching: .any)["networkBack"])
        XCTAssertTrue(rows.firstMatch.waitForExistence(timeout: 3), "back did not return to the list")
        XCTAssertEqual(app.descendants(matching: .any).matching(identifier: "networkRowBody").count, 1, "expanded state lost after detail")
        XCTAssertEqual(status().key, "host")
    }

    private func bodyText(contains text: String) -> Bool {
        let predicate = NSPredicate(format: "label CONTAINS %@ OR value CONTAINS %@", text, text)
        return app.descendants(matching: .any).matching(predicate).firstMatch.waitForExistence(timeout: 3)
    }

    private func waitUntil(_ timeout: TimeInterval = 3, _ condition: () -> Bool) -> Bool {
        let end = Date().addingTimeInterval(timeout)
        while Date() < end {
            if condition() { return true }
            Thread.sleep(forTimeInterval: 0.2)
        }
        return false
    }

    func testOverlayStaysAboveSecondScreenDialogAndSheet() {
        scrollTo(element("openSecondScreen")).tap()
        XCTAssertTrue(element("secondScreen").waitForExistence(timeout: 3), "second screen did not open")
        XCTAssertEqual(status().overlay.width, 56, "bubble missing on second screen: \(status())")
        element("back").tap()

        scrollTo(element("showDialog")).tap()
        XCTAssertTrue(element("sampleDialog").waitForExistence(timeout: 3), "dialog did not open")
        XCTAssertEqual(status().overlay.width, 56, "bubble missing over dialog: \(status())")
        attachScreenshot("bubble-over-dialog")
        app.descendants(matching: .any).matching(NSPredicate(format: "label == 'Close dialog'")).firstMatch.tap()

        scrollTo(element("showSheet")).tap()
        XCTAssertTrue(element("sampleSheet").waitForExistence(timeout: 3), "sheet did not open")
        openPanel()
        XCTAssertEqual(status().key, "host", "opening the panel over the sheet must not make the overlay key")
        attachScreenshot("panel-over-sheet")
    }

    /// Fires the real Ktor requests; asserts only that rows appear, because results depend on the network.
    func testCaptureLogsAndNetworkScreenshots() {
        for id in ["logINFO", "logWARN", "logERROR"] { scrollTo(element(id)).tap() }
        // "All of the above" is the last item, so swipe to the very end.
        for _ in 0..<5 { app.swipeUp() }
        Thread.sleep(forTimeInterval: 1.5)
        element("allRequests").tap()
        Thread.sleep(forTimeInterval: 6)
        openPanel()
        attachScreenshot("sample-logs-tab")

        tapInOverlay(element("networkTab"))
        let rows = app.descendants(matching: .any).matching(identifier: "networkRow")
        XCTAssertTrue(waitUntil(6) { rows.count >= 7 }, "expected the 7 sample requests, got \(rows.count)")
        let chevrons = app.descendants(matching: .any).matching(identifier: "networkRowChevron")
        var expanded = false
        for i in 0..<chevrons.count where !expanded {
            tapInOverlay(chevrons.element(boundBy: i))
            expanded = app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'mutation Mute'")).firstMatch.exists
            if !expanded { tapInOverlay(chevrons.element(boundBy: i)) }
        }
        XCTAssertTrue(expanded, "no GraphQL row found to expand")
        attachScreenshot("sample-network-graphql-expanded")
    }

    private func element(_ id: String) -> XCUIElement { app.descendants(matching: .any)[id] }

    private func scrollTo(_ element: XCUIElement) -> XCUIElement {
        var attempts = 0
        // Compose reports off-screen nodes as hittable, so check the frame is actually visible.
        func visible() -> Bool {
            guard element.exists else { return false }
            let f = element.frame, screen = app.frame
            return f.minY >= screen.minY + 60 && f.maxY <= screen.maxY - 80
        }
        while !visible() && attempts < 10 {
            app.swipeUp()
            attempts += 1
        }
        // A tap during Compose's fling only stops the fling instead of clicking.
        if attempts > 0 { Thread.sleep(forTimeInterval: 1.5) }
        return element
    }

    func testRotationReappliesFrames() {
        XCUIDevice.shared.orientation = .landscapeLeft
        XCTAssertTrue(waitFor(6) { $0.screen.width > $0.screen.height && $0.screen.contains($0.overlay) }, "bubble off-screen after rotation: \(status())")
        // The frame is reapplied ~0.5s after the orientation change; tap only once it has settled.
        Thread.sleep(forTimeInterval: 1.0)
        let bubble = status().overlay
        point(bubble.midX, bubble.midY).tap()
        XCTAssertTrue(waitFor { abs($0.overlay.height - $0.screen.height * 0.45) < 2 && $0.overlay.width == $0.screen.width },
                      "landscape panel frame wrong: \(status())")
        XCUIDevice.shared.orientation = .portrait
        XCTAssertTrue(waitFor(6) { $0.screen.height > $0.screen.width && abs($0.overlay.height - $0.screen.height * 0.45) < 2 && $0.overlay.width == $0.screen.width },
                      "portrait panel frame wrong after rotating back: \(status())")
    }

    /// Compose reports accessibility frames relative to the overlay window, not the screen, so offset them manually.
    private func tapInOverlay(_ element: XCUIElement) {
        XCTAssertTrue(element.waitForExistence(timeout: 3), "missing \(element)")
        let f = element.frame, overlay = status().overlay
        point(overlay.minX + f.midX, overlay.minY + f.midY).tap()
        Thread.sleep(forTimeInterval: 0.4)
    }

    private func attachScreenshot(_ name: String) {
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = name
        shot.lifetime = .keepAlways
        add(shot)
    }

    private func openPanel() {
        let b = status().overlay
        point(b.midX, b.midY).tap()
        XCTAssertTrue(waitFor { $0.overlay.height > 200 }, "panel did not open: \(status())")
    }

    private struct Status {
        let key: String
        let overlay: CGRect
        let screen: CGRect
    }

    private func status() -> Status {
        let label = app.staticTexts["status"].label
        func field(_ name: String) -> [Double] {
            guard let r = label.range(of: "\(name)=") else { return [] }
            return label[r.upperBound...].prefix { $0 != " " }.split(separator: ",").compactMap { Double($0) }
        }
        let key = label.range(of: "key=").map { String(label[$0.upperBound...].prefix { $0 != " " }) } ?? ""
        let f = field("frame"), s = field("screen")
        return Status(
            key: key,
            overlay: f.count == 4 ? CGRect(x: f[0], y: f[1], width: f[2], height: f[3]) : .zero,
            screen: s.count == 2 ? CGRect(x: 0, y: 0, width: s[0], height: s[1]) : .zero
        )
    }

    private func waitFor(_ timeout: TimeInterval = 4, _ predicate: (Status) -> Bool) -> Bool {
        let end = Date().addingTimeInterval(timeout)
        while Date() < end {
            if app.staticTexts["status"].exists, predicate(status()) { return true }
            Thread.sleep(forTimeInterval: 0.2)
        }
        return false
    }

    private func point(_ x: CGFloat, _ y: CGFloat) -> XCUICoordinate {
        app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: x, dy: y))
    }
}
