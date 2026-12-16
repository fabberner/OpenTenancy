import XCTest

/// The flow of e2e/android.spec.ts on iPhone and iPad (requirement 120), against the Docker stack on the Mac
/// (`docker compose -f infra/docker-compose.yml --profile app up -d`; the simulator reaches it as localhost).
/// Without the stack the test is skipped; the address can be changed with OPENTENANCY_INSTALLATION.
final class InstallationFlowUITests: XCTestCase {
    private let installation = ProcessInfo.processInfo.environment["OPENTENANCY_INSTALLATION"]
        ?? "http://localhost:8000"
    private var app: XCUIApplication!

    override func setUpWithError() throws {
        continueAfterFailure = false
        try XCTSkipUnless(reachable("\(installation)/api/v1/system/version"), "No installation at \(installation)")
        app = XCUIApplication()
        app.launchArguments = ["-opentenancy-reset", "-AppleLanguages", "(en)", "-AppleLocale", "en_US"]
        app.launch()
    }

    override func tearDownWithError() throws {
        if let run = testRun, run.failureCount > 0, let app {
            let shot = XCTAttachment(screenshot: app.screenshot())
            shot.lifetime = .keepAlways
            add(shot)
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = "accessibility tree"
            tree.lifetime = .keepAlways
            add(tree)
        }
    }

    func testAddsAnInstallationLogsInAndKeepsOtherSitesOut() throws {
        let web = app.webViews.firstMatch
        XCTAssertTrue(web.staticTexts["Choose an installation"].waitForExistence(timeout: 30))
        keep("start page")

        // Wrong addresses are explained and not stored.
        add(address: "ftp://nas.local")
        XCTAssertTrue(text(containing: "http:// or https://").waitForExistence(timeout: 10))
        add(address: "http://localhost:9")
        XCTAssertTrue(text(containing: "/device-setup").waitForExistence(timeout: 30))

        // The installation opens with its login in the app's window.
        let menu = addAndLogIn()
        keep("installation")

        // Another site (the source code in "About") opens in the system, the app keeps the installation.
        menu.tap()
        element(web.descendants(matching: .any), "About", "Über").tap()
        let source = web.links.matching(NSPredicate(format: "label BEGINSWITH 'https://'")).firstMatch
        XCTAssertTrue(source.waitForExistence(timeout: 30))
        source.tap()
        XCTAssertTrue(app.wait(for: .runningBackground, timeout: 30), "the link should open outside the app")
        app.activate()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30))
        XCTAssertTrue(element(web.staticTexts, "About OpenTenancy", "Über OpenTenancy").waitForExistence(timeout: 10))
        element(web.buttons, "Close", "Schließen").tap()

        // Logging out works as in the browser: straight back to the login (requirement 149).
        element(web.buttons, "Log out", "Abmelden").tap()
        XCTAssertTrue(web.secureTextFields.firstMatch.waitForExistence(timeout: 30))

        // The list kept the installation. (A swipe from the left edge back to the list is a check on a real
        // device, see TESTING.md: XCUITest's synthesized touches do not start WebKit's back gesture.)
        app.terminate()
        app.launchArguments = ["-AppleLanguages", "(en)", "-AppleLocale", "en_US"]
        app.launch()
        XCTAssertTrue(web.staticTexts["Choose an installation"].waitForExistence(timeout: 30))
        XCTAssertTrue(text(containing: "Docker stack").exists)
        XCTAssertTrue(text(containing: installation).exists)
    }

    /// Decision 353: an export opens the share menu, a PDF the preview – both in the app, not in Safari.
    func testFilesOpenInThePreviewOrTheShareMenu() throws {
        let web = app.webViews.firstMatch
        XCTAssertTrue(web.staticTexts["Choose an installation"].waitForExistence(timeout: 30))
        _ = addAndLogIn()

        navigate(to: "Leases", "Mietverträge")
        let export = element(web.otherElements, "Export", "Exportieren")
        XCTAssertTrue(export.waitForExistence(timeout: 30))
        export.tap()
        element(web.descendants(matching: .any), "CSV", "CSV").tap()
        let share = app.otherElements["ActivityListView"]
        XCTAssertTrue(share.waitForExistence(timeout: 30), "the export should open the share menu")
        keep("share menu")
        XCTAssertEqual(app.state, .runningForeground)
        dismissSheet()

        navigate(to: "Documents", "Dokumente")
        let pdf = web.descendants(matching: .any)
            .matching(NSPredicate(format: "label ENDSWITH[c] '.pdf'")).firstMatch
        XCTAssertTrue(pdf.waitForExistence(timeout: 30))
        pdf.tap()
        let preview = app.navigationBars.matching(NSPredicate(format: "identifier CONTAINS[c] 'QL'")).firstMatch
        XCTAssertTrue(
            preview.waitForExistence(timeout: 30) || app.otherElements["QLPreviewControllerView"].exists,
            "a PDF should open in the preview")
    }

    /// Adds the stack and logs in as the manager; returns the user menu.
    private func addAndLogIn() -> XCUIElement {
        let web = app.webViews.firstMatch
        add(address: installation, name: "Docker stack")
        let password = web.secureTextFields.firstMatch
        XCTAssertTrue(password.waitForExistence(timeout: 30), "the login of the installation should open in the app")
        let username = web.textFields.firstMatch
        username.enter("manager.a")
        password.enter("password\n")
        // A fresh installation offers the tour at the first login; it covers the page.
        let notNow = element(web.buttons, "Not now", "Jetzt nicht")
        if notNow.waitForExistence(timeout: 20) {
            notNow.tap()
        }
        // The installation speaks the language of the user or organization (German or English).
        let menu = element(web.otherElements, "Your menu", "Ihr Menü", prefix: true)
        XCTAssertTrue(menu.waitForExistence(timeout: 60))
        return menu
    }

    /// Opens a page through the navigation drawer of the phone layout.
    private func navigate(to english: String, _ german: String) {
        let web = app.webViews.firstMatch
        // A menu entry with a badge (e.g. the documents inbox) adds the count to its label: "Documents 5 …".
        let link = web.links.matching(NSPredicate(
            format: "label == %@ OR label == %@ OR label BEGINSWITH %@ OR label BEGINSWITH %@",
            english, german, english + " ", german + " ")).firstMatch
        // A tap while a sheet is still closing gets lost: try again.
        for _ in 0..<3 where !link.exists {
            element(web.buttons, "Toggle navigation", "Navigation ein-/ausblenden").tap()
            _ = link.waitForExistence(timeout: 5)
        }
        XCTAssertTrue(link.exists)
        link.tap()
    }

    /// Closes the share menu or the preview with a swipe down.
    private func dismissSheet() {
        let top = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.45))
        top.press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.98)))
        _ = app.otherElements["ActivityListView"].waitForNonExistence(timeout: 10)
    }

    private func add(address: String, name: String? = nil) {
        let web = app.webViews.firstMatch
        let field = web.textFields["Address"]
        XCTAssertTrue(field.waitForExistence(timeout: 10))
        field.clearText()
        field.typeText(address)
        if let name {
            let nameField = web.textFields["Name (optional)"]
            nameField.enter(name)
        }
        web.buttons["Add"].tap()
    }

    /// A screenshot in the test result, to check the layout (safe areas) by eye.
    private func keep(_ name: String) {
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = name
        shot.lifetime = .keepAlways
        add(shot)
    }

    /// The first element labelled with the English or the German text (or starting with it).
    private func element(
        _ query: XCUIElementQuery, _ english: String, _ german: String, prefix: Bool = false
    ) -> XCUIElement {
        let format = prefix ? "label BEGINSWITH %@ OR label BEGINSWITH %@" : "label == %@ OR label == %@"
        return query.matching(NSPredicate(format: format, english, german)).firstMatch
    }

    private func text(containing value: String) -> XCUIElement {
        app.webViews.firstMatch.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS[c] %@", value)).firstMatch
    }

    private func reachable(_ address: String) -> Bool {
        guard let url = URL(string: address) else { return false }
        let done = DispatchSemaphore(value: 0)
        var ok = false
        URLSession.shared.dataTask(with: url) { _, response, _ in
            ok = (response as? HTTPURLResponse)?.statusCode == 200
            done.signal()
        }.resume()
        _ = done.wait(timeout: .now() + 5)
        return ok
    }
}

private extension XCUIElement {
    /// Taps the field until it has the keyboard focus, then types. On the iPad a tap right after typing into another
    /// field of a web page can leave the focus where it was.
    func enter(_ text: String) {
        let focused = NSPredicate(format: "hasKeyboardFocus == true")
        for _ in 0..<3 where !focused.evaluate(with: self) {
            tap()
            _ = XCTWaiter.wait(for: [XCTNSPredicateExpectation(predicate: focused, object: self)], timeout: 2)
        }
        typeText(text)
    }

    /// Deletes what the field holds; the value a web view reports can lag behind, so a few more than its length.
    func clearText() {
        // A tap at the end puts the cursor behind the text, so the delete key removes it.
        coordinate(withNormalizedOffset: CGVector(dx: 0.97, dy: 0.5)).tap()
        let length = (value as? String).map { $0 == placeholderValue ? 0 : $0.count } ?? 0
        typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: length + 40))
    }
}
