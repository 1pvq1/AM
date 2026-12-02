import AppKit
import WebKit

private let viewerURL = URL(string: "amviewer://local/index.html")!

final class ViewerApp: NSObject, NSApplicationDelegate, WKURLSchemeHandler, WKScriptMessageHandler, WKNavigationDelegate {
    private var library = ModelLibrary()
    private var window: NSWindow!
    private var webView: WKWebView!
    private var ownerMonitor: Timer?

    func applicationDidFinishLaunching(_ notification: Notification) {
        let arguments = Array(CommandLine.arguments.dropFirst())
        let argumentFolder = arguments.dropFirst().first
        let savedFolder = UserDefaults.standard.string(forKey: "modelLibrary")
        let root = (savedFolder ?? argumentFolder).flatMap { path -> URL? in
            var isDirectory: ObjCBool = false
            guard FileManager.default.fileExists(atPath: path, isDirectory: &isDirectory), isDirectory.boolValue
            else { return nil }
            return URL(fileURLWithPath: path, isDirectory: true).standardizedFileURL
        }
        library.scan(root)

        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        config.setURLSchemeHandler(self, forURLScheme: "amviewer")
        config.userContentController.add(self, name: "library")
        webView = WKWebView(frame: .zero, configuration: config)
        webView.navigationDelegate = self
        window = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 1060, height: 710),
                          styleMask: [.titled, .closable, .miniaturizable, .resizable],
                          backing: .buffered, defer: false)
        window.title = "AndroidMaiden 3D Viewer"
        window.minSize = NSSize(width: 620, height: 470)
        window.contentView = webView
        window.center()
        window.makeKeyAndOrderFront(nil)
        NSApp.activate(ignoringOtherApps: true)
        webView.load(URLRequest(url: viewerURL))

        if let text = arguments.first, let owner = pid_t(text), owner > 1 {
            ownerMonitor = Timer.scheduledTimer(withTimeInterval: 2, repeats: true) { _ in
                if kill(owner, 0) != 0 && errno == ESRCH { NSApplication.shared.terminate(nil) }
            }
        }
    }

    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool { true }

    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
                 decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        decisionHandler(action.request.url == viewerURL ? .allow : .cancel)
    }

    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        guard message.frameInfo.isMainFrame, message.frameInfo.request.url == viewerURL,
              let action = message.body as? String else { return }
        switch action {
        case "choose":
            guard window.attachedSheet == nil else { return }
            let panel = NSOpenPanel()
            panel.title = "Choose a 3D model library"
            panel.canChooseFiles = false
            panel.canChooseDirectories = true
            panel.allowsMultipleSelection = false
            panel.directoryURL = library.folder
            panel.beginSheetModal(for: window) { [weak self] response in
                guard response == .OK, let root = panel.url?.standardizedFileURL else { return }
                UserDefaults.standard.set(root.path, forKey: "modelLibrary")
                self?.reload(root)
            }
        case "refresh":
            reload(library.folder)
        default:
            break
        }
    }

    private func reload(_ folder: URL?) {
        library.scan(folder)
        webView.evaluateJavaScript("window.refreshLibrary()")
    }

    func webView(_ webView: WKWebView, start urlSchemeTask: WKURLSchemeTask) {
        guard let url = urlSchemeTask.request.url, url.host == "local" else {
            urlSchemeTask.didFailWithError(URLError(.badURL))
            return
        }
        do {
            let data: Data
            let type: String
            switch url.path {
            case "/catalog":
                data = try JSONEncoder().encode(library.catalog)
                type = "application/json"
            case let path where path.hasPrefix("/model/"):
                guard let id = Int(url.lastPathComponent), let file = library.file(id: id) else {
                    throw URLError(.fileDoesNotExist)
                }
                data = try Data(contentsOf: file, options: .mappedIfSafe)
                type = "model/gltf-binary"
            default:
                let path = url.path
                guard !path.contains(".."), let root = Bundle.main.resourceURL,
                      path == "/index.html" || path == "/viewer.js" || path == "/viewer.css" ||
                      (path.hasPrefix("/vendor/three/") && url.pathExtension == "js")
                else { throw URLError(.resourceUnavailable) }
                data = try Data(contentsOf: root.appendingPathComponent("web").appendingPathComponent(String(path.dropFirst())))
                type = url.pathExtension == "js" ? "text/javascript" :
                    url.pathExtension == "css" ? "text/css" : "text/html; charset=utf-8"
            }
            let response = HTTPURLResponse(url: url, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: [
                "Content-Type": type, "Content-Length": String(data.count),
                "Access-Control-Allow-Origin": "*", "Cache-Control": "no-store"
            ])!
            urlSchemeTask.didReceive(response)
            urlSchemeTask.didReceive(data)
            urlSchemeTask.didFinish()
        } catch {
            urlSchemeTask.didFailWithError(error)
        }
    }

    func webView(_ webView: WKWebView, stop urlSchemeTask: WKURLSchemeTask) {}
}

let app = NSApplication.shared
let viewer = ViewerApp()
app.setActivationPolicy(.regular)
app.delegate = viewer
app.run()
