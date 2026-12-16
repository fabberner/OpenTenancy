import WebKit
import XCTest
@testable import App

/// The offline copy of the site inspection page (requirement 223, gap L35): which errors and origins load the copy,
/// one copy per origin, the ETag, and removal with the installation.
final class OfflineCopyTests: XCTestCase {
    private var folder: URL!
    private var store: OfflineCopyStore!
    private var allowed = ["https://nas.local:8443", "https://verwaltung.example.com"]

    override func setUpWithError() throws {
        folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        store = OfflineCopyStore(folder: folder)
        StubProtocol.responses = []
        StubProtocol.requests = []
    }

    override func tearDownWithError() throws {
        try? FileManager.default.removeItem(at: folder)
    }

    private func failure(_ code: URLError.Code, _ address: String) -> Error {
        URLError(code, userInfo: [NSURLErrorFailingURLErrorKey: URL(string: address)!])
    }

    private func navigation() -> OfflineCopyNavigation {
        OfflineCopyNavigation(wrapping: nil, store: store, allowedOrigins: { [unowned self] in allowed }) { _, _ in }
    }

    func testLoadsTheCopyOnlyWithoutConnectionAndForSavedInstallations() throws {
        try store.save(Data("nas page".utf8), etag: "\"1\"", for: "https://nas.local:8443")
        let copy = navigation()
        for code in [URLError.notConnectedToInternet, .cannotConnectToHost, .timedOut, .networkConnectionLost,
                     .cannotFindHost] {
            let found = copy.replacement(for: failure(code, "https://nas.local:8443/site-inspections/7"))
            XCTAssertEqual(found?.url.absoluteString, "https://nas.local:8443/site-inspections/7", "\(code)")
            XCTAssertEqual(found?.page, Data("nas page".utf8))
        }
        // A certificate the device does not trust or a cancelled load is no missing connection.
        XCTAssertNil(copy.replacement(for: failure(.serverCertificateUntrusted, "https://nas.local:8443/")))
        XCTAssertNil(copy.replacement(for: failure(.cancelled, "https://nas.local:8443/")))
        // Another site, and a saved installation without a copy.
        XCTAssertNil(copy.replacement(for: failure(.notConnectedToInternet, "https://example.org/")))
        XCTAssertNil(copy.replacement(for: failure(.notConnectedToInternet, "https://verwaltung.example.com/")))
        // The error as WebKit reports it (NSError with the address as string).
        let nsError = NSError(domain: NSURLErrorDomain, code: URLError.cannotConnectToHost.rawValue,
                              userInfo: [NSURLErrorFailingURLStringErrorKey: "https://nas.local:8443/"])
        XCTAssertNotNil(copy.replacement(for: nsError))
    }

    func testKeepsOneCopyPerOrigin() throws {
        try store.save(Data("a".utf8), etag: nil, for: "https://nas.local:8443")
        try store.save(Data("b".utf8), etag: "\"b\"", for: "https://verwaltung.example.com")
        XCTAssertEqual(store.copy(for: "https://nas.local:8443"), Data("a".utf8))
        XCTAssertEqual(store.copy(for: "https://verwaltung.example.com"), Data("b".utf8))
        XCTAssertNil(store.etag(for: "https://nas.local:8443"))
        XCTAssertNil(store.copy(for: "https://nas.local"))
        XCTAssertEqual(Set(store.origins()), ["https://nas.local:8443", "https://verwaltung.example.com"])
    }

    func testRefreshKeepsTheETagAndAnUnchangedCopy() async throws {
        let session = StubProtocol.session()
        StubProtocol.responses = [
            (200, ["Content-Type": "text/html", "ETag": "\"v1\""], Data("version 1".utf8)),
            (304, ["ETag": "\"v1\""], Data()),
            (200, ["Content-Type": "text/html", "ETag": "\"v2\""], Data("version 2".utf8)),
            (404, ["Content-Type": "text/html"], Data("not found".utf8)),
        ]
        let origin = "https://nas.local:8443"
        await store.refresh(origin, session: session)
        XCTAssertEqual(store.copy(for: origin), Data("version 1".utf8))
        XCTAssertEqual(store.etag(for: origin), "\"v1\"")
        await store.refresh(origin, session: session)
        XCTAssertEqual(store.copy(for: origin), Data("version 1".utf8))
        await store.refresh(origin, session: session)
        XCTAssertEqual(store.copy(for: origin), Data("version 2".utf8))
        // An installation without the page keeps the last copy.
        await store.refresh(origin, session: session)
        XCTAssertEqual(store.copy(for: origin), Data("version 2".utf8))

        XCTAssertEqual(StubProtocol.requests.map { $0.url?.absoluteString },
                       Array(repeating: "https://nas.local:8443/site-inspection-offline.html", count: 4))
        XCTAssertNil(StubProtocol.requests[0].value(forHTTPHeaderField: "If-None-Match"))
        XCTAssertEqual(StubProtocol.requests[1].value(forHTTPHeaderField: "If-None-Match"), "\"v1\"")
        XCTAssertEqual(StubProtocol.requests[3].value(forHTTPHeaderField: "If-None-Match"), "\"v2\"")
    }

    func testRemovesTheCopyWithTheInstallation() throws {
        try store.save(Data("a".utf8), etag: "\"a\"", for: "https://nas.local:8443")
        try store.save(Data("b".utf8), etag: "\"b\"", for: "https://verwaltung.example.com")
        allowed = ["https://verwaltung.example.com"]
        _ = navigation()
        XCTAssertNil(store.copy(for: "https://nas.local:8443"))
        XCTAssertNil(store.etag(for: "https://nas.local:8443"))
        XCTAssertEqual(store.copy(for: "https://verwaltung.example.com"), Data("b".utf8))
        XCTAssertEqual(store.origins(), ["https://verwaltung.example.com"])
    }

    @MainActor
    func testShowsTheCopyUnderTheAddressThatFailed() async throws {
        // Nothing listens on this port of the machine: the connection is refused at once.
        allowed = ["http://localhost:59321"]
        try store.save(Data("<!doctype html><title>copy</title><p>offline copy</p>".utf8), etag: nil,
                       for: "http://localhost:59321")
        let waiter = Waiter()
        let copy = OfflineCopyNavigation(wrapping: waiter, store: store, allowedOrigins: { [unowned self] in allowed }) { _, _ in }
        let webView = WKWebView(frame: CGRect(x: 0, y: 0, width: 320, height: 480))
        webView.navigationDelegate = copy
        webView.load(URLRequest(url: URL(string: "http://localhost:59321/site-inspections/7")!))
        try await waiter.finished()
        XCTAssertEqual(webView.url?.absoluteString, "http://localhost:59321/site-inspections/7")
        let text = try await webView.evaluateJavaScript("document.body.textContent + '|' + location.origin")
        XCTAssertEqual(text as? String, "offline copy|http://localhost:59321")
        XCTAssertFalse(waiter.failed, "the failure is not passed on when the copy is shown")
    }
}

/// Capacitor's delegate in the test: notes what is passed on.
private final class Waiter: NSObject, WKNavigationDelegate {
    var failed = false
    private var continuation: CheckedContinuation<Void, Never>?
    private var done = false

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        done = true
        continuation?.resume()
        continuation = nil
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        failed = true
    }

    func finished() async throws {
        if done { return }
        await withCheckedContinuation { continuation = $0 }
    }
}

/// Answers the requests of a URLSession with prepared responses, in order.
private final class StubProtocol: URLProtocol {
    static var responses: [(Int, [String: String], Data)] = []
    static var requests: [URLRequest] = []

    static func session() -> URLSession {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.protocolClasses = [StubProtocol.self]
        return URLSession(configuration: configuration)
    }

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        Self.requests.append(request)
        let (status, headers, data) = Self.responses.isEmpty ? (500, [:], Data()) : Self.responses.removeFirst()
        let response = HTTPURLResponse(url: request.url!, statusCode: status, httpVersion: "HTTP/1.1",
                                       headerFields: headers)!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: data)
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}
