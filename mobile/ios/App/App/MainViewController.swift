import Capacitor
import UIKit

/// The app's window (requirement 120): registers the navigation rules, lets the user swipe back from the first page
/// of an installation to the list of the start page, and shows the files the installations hand over (decision 353).
class MainViewController: CAPBridgeViewController {
    /// Shows an installation's site inspection page without network (requirement 223); kept here, because the web
    /// view holds its navigation delegate weakly.
    private var offlineCopy: OfflineCopyNavigation?

    /// The surface colour of the start page and the installations (www/start.css, light and dark), shown in the
    /// safe areas around the pages (status bar, home indicator).
    private static let surface = UIColor { traits in
        traits.userInterfaceStyle == .dark
            ? UIColor(red: 0x11 / 255, green: 0x13 / 255, blue: 0x18 / 255, alpha: 1)
            : UIColor(red: 0xf9 / 255, green: 0xf9 / 255, blue: 1, alpha: 1)
    }

    override open func capacitorDidLoad() {
        bridge?.registerPluginInstance(InstallationNavigationPlugin())
        webView?.allowsBackForwardNavigationGestures = true
        view.backgroundColor = Self.surface
        webView?.isOpaque = false
        webView?.backgroundColor = Self.surface
        webView?.scrollView.backgroundColor = Self.surface
        if let webView, let startPage = bridge?.config.localURL {
            let offlineCopy = OfflineCopyNavigation(wrapping: webView.navigationDelegate) { webView, url in
                // No copy yet: the start page, still shown, says that the installation does not answer.
                guard webView.url?.absoluteString.hasPrefix(startPage.absoluteString) == true,
                      let address = try? JSONEncoder().encode(url.absoluteString),
                      let detail = String(data: address, encoding: .utf8) else { return }
                webView.evaluateJavaScript(
                    "window.dispatchEvent(new CustomEvent('ot-unreachable', { detail: \(detail) }))")
            }
            self.offlineCopy = offlineCopy
            webView.navigationDelegate = offlineCopy
        }
        guard let bridge = bridge as? CapacitorBridge, let contents = webView?.configuration.userContentController else {
            return
        }
        // Only the start page may call the app's plugins; the installations get the file channel (decision 353).
        contents.removeScriptMessageHandler(forName: StartPageOnlyBridge.channel)
        contents.add(
            StartPageOnlyBridge(target: bridge.webViewDelegationHandler, startPage: bridge.config.localURL),
            name: StartPageOnlyBridge.channel)
        contents.add(
            FileHandoff(controller: self, allowedOrigins: InstallationNavigationPlugin.allowedOrigins),
            name: FileHandoff.channel)
    }
}
