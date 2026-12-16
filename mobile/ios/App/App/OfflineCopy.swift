import CryptoKit
import Foundation
import WebKit

/// The site inspection page of an installation for use without network (requirement 223, gap L35; ADR-053). The web
/// view of iOS runs no service worker for the user's own addresses, so the app keeps the installation's
/// self-contained page `site-inspection-offline.html` (program code, no personal data) per origin, and shows it under
/// the address that failed when the installation cannot be reached. The page then has the installation's origin and
/// reads its IndexedDB and localStorage: the walk-throughs kept on this device.
enum OfflineCopyRules {
    static let path = "/site-inspection-offline.html"

    /// The connection errors after which the copy is shown: no network, the installation does not answer, or its name
    /// cannot be resolved (a NAS name outside the home network).
    static func servesCopy(after error: Error) -> Bool {
        let code = (error as? URLError)?.code
            ?? URLError.Code(rawValue: (error as NSError).domain == NSURLErrorDomain ? (error as NSError).code : 0)
        return [.notConnectedToInternet, .cannotConnectToHost, .timedOut, .networkConnectionLost, .cannotFindHost]
            .contains(code)
    }

    /// The address that failed, from the error of a navigation.
    static func failingURL(of error: Error) -> URL? {
        let info = (error as NSError).userInfo
        return info[NSURLErrorFailingURLErrorKey] as? URL
            ?? (info[NSURLErrorFailingURLStringErrorKey] as? String).flatMap(URL.init(string:))
    }
}

/// The copies on the device: one file and its ETag per origin in Application Support.
struct OfflineCopyStore {
    let folder: URL

    static func standard() -> OfflineCopyStore {
        let support = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        return OfflineCopyStore(folder: support.appendingPathComponent("OfflineCopies", isDirectory: true))
    }

    private func name(_ origin: String) -> String {
        SHA256.hash(data: Data(origin.utf8)).map { String(format: "%02x", $0) }.joined()
    }

    private func page(_ origin: String) -> URL { folder.appendingPathComponent(name(origin) + ".html") }
    private func etagFile(_ origin: String) -> URL { folder.appendingPathComponent(name(origin) + ".etag") }
    private func originFile(_ origin: String) -> URL { folder.appendingPathComponent(name(origin) + ".origin") }

    func copy(for origin: String) -> Data? { try? Data(contentsOf: page(origin)) }

    func etag(for origin: String) -> String? {
        (try? Data(contentsOf: etagFile(origin))).flatMap { String(data: $0, encoding: .utf8) }
    }

    func save(_ data: Data, etag: String?, for origin: String) throws {
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        try data.write(to: page(origin), options: .atomic)
        try Data(origin.utf8).write(to: originFile(origin), options: .atomic)
        if let etag {
            try Data(etag.utf8).write(to: etagFile(origin), options: .atomic)
        } else {
            try? FileManager.default.removeItem(at: etagFile(origin))
        }
    }

    func remove(_ origin: String) {
        for file in [page(origin), etagFile(origin), originFile(origin)] {
            try? FileManager.default.removeItem(at: file)
        }
    }

    /// The origins that have a copy.
    func origins() -> [String] {
        let files = (try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil)) ?? []
        return files.filter { $0.pathExtension == "origin" }
            .compactMap { (try? Data(contentsOf: $0)).flatMap { String(data: $0, encoding: .utf8) } }
    }

    /// Removes the copies of installations that were removed from the list.
    func prune(keeping allowed: [String]) {
        for origin in origins() where !allowed.contains(origin) {
            remove(origin)
        }
    }

    /// Fetches the page of an origin; with the ETag of the copy, an unchanged page is not sent again (304).
    func refresh(_ origin: String, session: URLSession) async {
        guard let url = URL(string: origin + OfflineCopyRules.path) else { return }
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 60)
        if let etag = etag(for: origin), copy(for: origin) != nil {
            request.setValue(etag, forHTTPHeaderField: "If-None-Match")
        }
        guard let (data, response) = try? await session.data(for: request),
              let http = response as? HTTPURLResponse,
              http.statusCode == 200,
              (http.value(forHTTPHeaderField: "Content-Type") ?? "").hasPrefix("text/html") else {
            return
        }
        try? save(data, etag: http.value(forHTTPHeaderField: "ETag"), for: origin)
    }
}

/// Wraps Capacitor's navigation delegate: after a page of an installation loaded, the copy is refreshed; when an
/// installation cannot be reached, its copy is shown under the address that failed. Every other call is passed on
/// unchanged.
final class OfflineCopyNavigation: NSObject, WKNavigationDelegate {
    private weak var inner: WKNavigationDelegate?
    private let store: OfflineCopyStore
    private let allowedOrigins: () -> [String]
    private let session: URLSession
    /// Called when an installation cannot be reached and has no copy yet: the start page says so.
    private let unreachable: (WKWebView, URL) -> Void
    /// The navigation of the copy itself; its "finish" is no page of the installation.
    private var simulated: WKNavigation?
    private var observer: NSObjectProtocol?

    init(
        wrapping inner: WKNavigationDelegate?,
        store: OfflineCopyStore = .standard(),
        allowedOrigins: @escaping () -> [String] = InstallationNavigationPlugin.allowedOrigins,
        session: URLSession = .shared,
        unreachable: @escaping (WKWebView, URL) -> Void
    ) {
        self.inner = inner
        self.store = store
        self.allowedOrigins = allowedOrigins
        self.session = session
        self.unreachable = unreachable
        super.init()
        store.prune(keeping: allowedOrigins())
        // The start page writes the list of origins through Capacitor's Preferences: a removed installation loses its
        // copy at once.
        observer = NotificationCenter.default.addObserver(
            forName: UserDefaults.didChangeNotification, object: nil, queue: .main
        ) { [store, allowedOrigins] _ in
            store.prune(keeping: allowedOrigins())
        }
    }

    deinit {
        if let observer { NotificationCenter.default.removeObserver(observer) }
    }

    /// The copy to show for a failed navigation, or nil.
    func replacement(for error: Error) -> (url: URL, page: Data)? {
        guard OfflineCopyRules.servesCopy(after: error),
              let url = OfflineCopyRules.failingURL(of: error),
              let origin = NavigationRules.origin(of: url),
              allowedOrigins().contains(origin),
              let page = store.copy(for: origin) else {
            return nil
        }
        return (url, page)
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        inner?.webView?(webView, didFinish: navigation)
        if navigation != nil && navigation === simulated {
            simulated = nil
            return
        }
        guard let url = webView.url, let origin = NavigationRules.origin(of: url),
              allowedOrigins().contains(origin) else {
            return
        }
        let store = store, session = session
        Task.detached(priority: .utility) { await store.refresh(origin, session: session) }
    }

    func webView(
        _ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error
    ) {
        if let (url, page) = replacement(for: error),
           let response = HTTPURLResponse(
               url: url, statusCode: 200, httpVersion: "HTTP/1.1",
               headerFields: ["Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store"]) {
            simulated = webView.loadSimulatedRequest(URLRequest(url: url), response: response, responseData: page)
            return
        }
        inner?.webView?(webView, didFailProvisionalNavigation: navigation, withError: error)
        if OfflineCopyRules.servesCopy(after: error), let url = OfflineCopyRules.failingURL(of: error),
           let origin = NavigationRules.origin(of: url), allowedOrigins().contains(origin) {
            unreachable(webView, url)
        }
    }

    // Everything else goes to Capacitor's delegate unchanged.
    override func responds(to aSelector: Selector!) -> Bool {
        super.responds(to: aSelector) || (inner?.responds(to: aSelector) ?? false)
    }

    override func forwardingTarget(for aSelector: Selector!) -> Any? {
        if let inner, inner.responds(to: aSelector), !super.responds(to: aSelector) {
            return inner
        }
        return super.forwardingTarget(for: aSelector)
    }
}
