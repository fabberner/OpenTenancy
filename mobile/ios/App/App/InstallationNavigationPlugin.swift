import Capacitor
import UIKit
import WebKit

/// Keeps the installations in the app's window (requirement 120). Capacitor asks plugins first
/// (`shouldOverrideLoad`): nil leaves the bundled start page to Capacitor, false allows, true cancels.
@objc(InstallationNavigationPlugin)
public class InstallationNavigationPlugin: CAPPlugin, CAPBridgedPlugin {
    public let identifier = "InstallationNavigationPlugin"
    public let jsName = "InstallationNavigation"
    public let pluginMethods: [CAPPluginMethod] = []

    /// Written by the start page through Capacitor's Preferences (src/start.ts, ALLOWED_KEY).
    private static let allowedKey = "CapacitorStorage.allowedOrigins"

    /// The origins of the saved installations and their logins.
    static func allowedOrigins() -> [String] {
        guard let json = UserDefaults.standard.string(forKey: allowedKey),
              let data = json.data(using: .utf8),
              let origins = try? JSONDecoder().decode([String].self, from: data) else {
            return []
        }
        return origins
    }

    @objc override public func shouldOverrideLoad(_ navigationAction: WKNavigationAction) -> NSNumber? {
        guard let url = navigationAction.request.url, let bridge = bridge else { return nil }
        if url.absoluteString.starts(with: bridge.config.localURL.absoluteString) {
            return nil
        }
        switch NavigationRules.classify(url, allowedOrigins: Self.allowedOrigins()) {
        case .app:
            return false
        case .external:
            let mainFrame = navigationAction.targetFrame == nil || navigationAction.targetFrame?.isMainFrame == true
            if mainFrame {
                DispatchQueue.main.async { UIApplication.shared.open(url) }
            }
            return true
        case .blocked:
            return true
        }
    }
}
