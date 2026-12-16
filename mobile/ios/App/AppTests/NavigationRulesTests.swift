import XCTest
@testable import App

/// The cases of mobile/test/navigation.spec.ts and NavigationRulesTest.java (requirement 120).
final class NavigationRulesTests: XCTestCase {
    private let allowed = ["https://nas.local:8443", "https://verwaltung.example.com", "https://login.example.com"]

    private func check(_ address: String, _ expected: NavigationRules.Target, line: UInt = #line) {
        guard let url = URL(string: address) else {
            XCTAssertEqual(expected, .blocked, address, line: line)
            return
        }
        XCTAssertEqual(NavigationRules.classify(url, allowedOrigins: allowed), expected, address, line: line)
    }

    func testInstallationsAndTheirLoginStayInTheApp() {
        check("https://nas.local:8443/tasks", .app)
        check("https://verwaltung.example.com/portal", .app)
        check("https://verwaltung.example.com:443/portal", .app)
        check("https://login.example.com/realms/x/protocol/openid-connect/auth", .app)
        check("HTTPS://Verwaltung.Example.com/portal", .app)
    }

    func testOtherAddressesOpenInTheSystem() {
        check("https://nas.local:9443/", .external)
        check("http://nas.local:8443/", .external)
        check("https://www.example.org/", .external)
        check("mailto:info@example.com", .external)
        check("tel:+49301234", .external)
        check("geo:0,0?q=Lindenstra%C3%9Fe%201%2C%2010115%20Berlin", .external)
        check("https://user@nas.local:8443/", .external)
    }

    func testEverythingElseIsBlocked() {
        check("file:///etc/passwd", .blocked)
        check("javascript:alert(1)", .blocked)
        check("intent://scan/#Intent;scheme=zxing;end", .blocked)
        check("not a url", .blocked)
    }
}
