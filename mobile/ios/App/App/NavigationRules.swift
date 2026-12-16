import Foundation

/// Where a navigation of the app's window goes (requirement 120): the saved installations and their logins stay in
/// the app, other web addresses, mailto:, tel: and geo: open in the system, everything else is blocked. The same rule as
/// the start page (src/navigation.ts) and Android (NavigationRules.java), with the same cases.
enum NavigationRules {
    enum Target { case app, external, blocked }

    static func classify(_ url: URL, allowedOrigins: [String]) -> Target {
        switch url.scheme?.lowercased() {
        case "mailto", "tel", "geo":
            return .external
        case "http", "https":
            guard let origin = origin(of: url) else { return .external }
            return allowedOrigins.contains(origin) ? .app : .external
        default:
            return .blocked
        }
    }

    /// scheme://host[:port] without the default port, as browsers write an origin.
    static func origin(of url: URL) -> String? {
        guard let scheme = url.scheme?.lowercased(), let host = url.host?.lowercased(), url.user == nil else {
            return nil
        }
        let port = url.port
        let isDefault = port == nil || (scheme == "https" && port == 443) || (scheme == "http" && port == 80)
        return "\(scheme)://\(host)" + (isDefault ? "" : ":\(port!)")
    }
}
