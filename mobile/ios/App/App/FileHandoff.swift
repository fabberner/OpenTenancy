import Foundation
import QuickLook
import UIKit
import UniformTypeIdentifiers
import WebKit

/// A file the page of an installation hands to the app (frontend core/files/app-files.ts, decision 353).
enum HandedFile: Equatable {
    case file(name: String, type: String, data: Data)
    case tooLarge(name: String)

    /// `{name, type, data}` with the content in Base64, or `{name, tooLarge: true}`; nil for anything else.
    static func parse(_ body: Any) -> HandedFile? {
        guard let text = body as? String, let json = text.data(using: .utf8),
              let object = try? JSONSerialization.jsonObject(with: json) as? [String: Any],
              let name = object["name"] as? String else {
            return nil
        }
        if object["tooLarge"] as? Bool == true {
            return .tooLarge(name: name)
        }
        guard let encoded = object["data"] as? String, let data = Data(base64Encoded: encoded) else {
            return nil
        }
        return .file(name: name, type: object["type"] as? String ?? "", data: data)
    }
}

/// The rules of decision 353, kept apart from UIKit for the tests.
enum FileHandoffRules {
    /// PDFs and pictures open in the preview (QuickLook), everything else in the share menu.
    static func preview(type: String, name: String) -> Bool {
        let lower = type.lowercased()
        if lower == "application/pdf" || lower.hasPrefix("image/") {
            return true
        }
        let ext = (name as NSString).pathExtension.lowercased()
        return ["pdf", "png", "jpg", "jpeg", "gif", "webp", "heic"].contains(ext)
    }

    /// The last path component without control characters, with an extension for its type (QuickLook needs it).
    static func safeName(_ name: String, type: String) -> String {
        var base = (name.replacingOccurrences(of: "\\", with: "/") as NSString).lastPathComponent
        base = String(base.unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) && $0 != ":" })
            .trimmingCharacters(in: .whitespaces)
        if base.isEmpty || base == "." || base == ".." {
            base = "file"
        }
        if (base as NSString).pathExtension.isEmpty,
           let ext = UTType(mimeType: type)?.preferredFilenameExtension {
            base += "." + ext
        }
        return base
    }

    /// Whether a frame may use a channel: its origin is one of the given ones (scheme://host[:port]).
    static func accepts(scheme: String, host: String, port: Int, allowed: [String]) -> Bool {
        var components = URLComponents()
        components.scheme = scheme
        components.host = host
        components.port = port == 0 ? nil : port
        guard let url = components.url, let origin = NavigationRules.origin(of: url) else {
            return false
        }
        return allowed.contains(origin)
    }

    static func accepts(_ origin: WKSecurityOrigin, allowed: [String]) -> Bool {
        accepts(scheme: origin.protocol, host: origin.host, port: origin.port, allowed: allowed)
    }
}

/// Receives the files of the installations' pages and shows them (decision 353).
final class FileHandoff: NSObject, WKScriptMessageHandler, QLPreviewControllerDataSource {
    static let channel = "opentenancyFiles"

    private weak var controller: UIViewController?
    private let allowedOrigins: () -> [String]
    private var previewed: URL?

    init(controller: UIViewController, allowedOrigins: @escaping () -> [String]) {
        self.controller = controller
        self.allowedOrigins = allowedOrigins
        super.init()
        try? FileManager.default.removeItem(at: Self.folder)
    }

    /// The app's cache for handed files, emptied at every start.
    static var folder: URL {
        FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("files")
    }

    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        guard message.frameInfo.isMainFrame,
              FileHandoffRules.accepts(message.frameInfo.securityOrigin, allowed: allowedOrigins()),
              let file = HandedFile.parse(message.body) else {
            return
        }
        switch file {
        case let .tooLarge(name):
            alert(Texts.tooLarge(name))
        case let .file(name, type, data):
            let folder = Self.folder.appendingPathComponent(UUID().uuidString)
            let url = folder.appendingPathComponent(FileHandoffRules.safeName(name, type: type))
            do {
                try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
                try data.write(to: url, options: [.atomic, .completeFileProtection])
            } catch {
                alert(Texts.failed)
                return
            }
            FileHandoffRules.preview(type: type, name: url.lastPathComponent) ? preview(url) : share(url)
        }
    }

    private func preview(_ url: URL) {
        previewed = url
        let preview = QLPreviewController()
        preview.dataSource = self
        controller?.present(preview, animated: true)
    }

    private func share(_ url: URL) {
        guard let controller else { return }
        let share = UIActivityViewController(activityItems: [url], applicationActivities: nil)
        // iPad: the menu points at the middle of the window.
        share.popoverPresentationController?.sourceView = controller.view
        share.popoverPresentationController?.sourceRect = CGRect(
            x: controller.view.bounds.midX, y: controller.view.bounds.midY, width: 0, height: 0)
        share.popoverPresentationController?.permittedArrowDirections = []
        controller.present(share, animated: true)
    }

    private func alert(_ text: String) {
        let alert = UIAlertController(title: nil, message: text, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "OK", style: .default))
        controller?.present(alert, animated: true)
    }

    func numberOfPreviewItems(in controller: QLPreviewController) -> Int {
        previewed == nil ? 0 : 1
    }

    func previewController(_ controller: QLPreviewController, previewItemAt index: Int) -> QLPreviewItem {
        (previewed ?? URL(fileURLWithPath: "/dev/null")) as NSURL
    }

    /// Texts in the language of the device (German or English, as the start page).
    private enum Texts {
        static var german: Bool { Locale.preferredLanguages.first?.hasPrefix("de") ?? false }

        static func tooLarge(_ name: String) -> String {
            german
                ? "„\(name)“ ist größer als 50 MB und kann in der App nicht geöffnet werden. Laden Sie die Datei im Browser herunter."
                : "\"\(name)\" is larger than 50 MB and cannot be opened in the app. Download it in the browser."
        }

        static var failed: String {
            german ? "Die Datei konnte nicht geöffnet werden." : "The file could not be opened."
        }
    }
}

/// Capacitor's bridge answers every page in the window; only the bundled start page may use the app's plugins
/// (its Preferences hold the allowed origins), not the installations' pages (requirement 120).
final class StartPageOnlyBridge: NSObject, WKScriptMessageHandler {
    static let channel = "bridge"

    private weak var target: WKScriptMessageHandler?
    private let startOrigin: String

    init(target: WKScriptMessageHandler, startPage: URL) {
        self.target = target
        self.startOrigin = NavigationRules.origin(of: startPage) ?? ""
        super.init()
    }

    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        guard message.frameInfo.isMainFrame,
              FileHandoffRules.accepts(message.frameInfo.securityOrigin, allowed: [startOrigin]) else {
            return
        }
        target?.userContentController(userContentController, didReceive: message)
    }
}
