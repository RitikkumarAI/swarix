import Cocoa
import WebKit
import CommonCrypto

// ============================================================================
// Swarix Native macOS Desktop Player (WKWebView + Local CORS/DES Proxy)
// ============================================================================

final class SwarixLocalServer {
    private var serverSocket: Int32 = -1
    private(set) var port: UInt16 = 0
    private let acceptQueue = DispatchQueue(label: "com.swarix.server.accept", qos: .userInitiated)
    private let workerQueue = DispatchQueue(label: "com.swarix.server.workers", qos: .utility, attributes: .concurrent)
    private let desktopDir: URL
    private let urlSession: URLSession

    init(desktopDir: URL) {
        self.desktopDir = desktopDir
        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 15
        cfg.timeoutIntervalForResource = 60
        self.urlSession = URLSession(configuration: cfg)
    }

    func start() -> Bool {
        serverSocket = Darwin.socket(AF_INET, SOCK_STREAM, 0)
        guard serverSocket >= 0 else { return false }

        var yes: Int32 = 1
        setsockopt(serverSocket, SOL_SOCKET, SO_REUSEADDR, &yes, socklen_t(MemoryLayout<Int32>.size))

        var addr = sockaddr_in()
        addr.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        addr.sin_family = sa_family_t(AF_INET)
        addr.sin_port = 0 // Ephemeral port
        addr.sin_addr = in_addr(s_addr: inet_addr("127.0.0.1"))

        let bindRes = withUnsafePointer(to: &addr) { ptr in
            ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sa in
                Darwin.bind(serverSocket, sa, socklen_t(MemoryLayout<sockaddr_in>.size))
            }
        }
        guard bindRes == 0, Darwin.listen(serverSocket, 64) == 0 else {
            close(serverSocket)
            serverSocket = -1
            return false
        }

        var boundAddr = sockaddr_in()
        var len = socklen_t(MemoryLayout<sockaddr_in>.size)
        _ = withUnsafeMutablePointer(to: &boundAddr) { ptr in
            ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sa in
                getsockname(serverSocket, sa, &len)
            }
        }
        self.port = UInt16(bigEndian: boundAddr.sin_port)

        acceptQueue.async { [weak self] in
            self?.acceptLoop()
        }
        return true
    }

    func stop() {
        if serverSocket >= 0 {
            close(serverSocket)
            serverSocket = -1
        }
    }

    private func acceptLoop() {
        while serverSocket >= 0 {
            var clientAddr = sockaddr_storage()
            var addrLen = socklen_t(MemoryLayout<sockaddr_storage>.size)
            let clientFd = withUnsafeMutablePointer(to: &clientAddr) { ptr in
                ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sa in
                    Darwin.accept(serverSocket, sa, &addrLen)
                }
            }
            if clientFd < 0 { break }
            workerQueue.async { [weak self] in
                self?.handleClient(clientFd)
            }
        }
    }

    private func handleClient(_ fd: Int32) {
        var sig: Int32 = 1
        setsockopt(fd, SOL_SOCKET, SO_NOSIGPIPE, &sig, socklen_t(MemoryLayout<Int32>.size))
        defer { close(fd) }

        var buffer = [UInt8](repeating: 0, count: 16384)
        let bytesRead = Darwin.recv(fd, &buffer, buffer.count, 0)
        guard bytesRead > 0 else { return }

        let rawReq = String(bytes: buffer[0..<bytesRead], encoding: .utf8) ?? ""
        let lines = rawReq.components(separatedBy: "\r\n")
        guard let firstLine = lines.first else { return }
        let parts = firstLine.split(separator: " ")
        guard parts.count >= 2 else { return }

        let rawTarget = String(parts[1])
        var headersMap: [String: String] = [:]
        for line in lines.dropFirst() {
            if let colon = line.firstIndex(of: ":") {
                let k = line[..<colon].trimmingCharacters(in: .whitespaces).lowercased()
                let v = line[line.index(after: colon)...].trimmingCharacters(in: .whitespaces)
                headersMap[k] = v
            }
        }

        guard let comps = URLComponents(string: "http://127.0.0.1" + rawTarget) else {
            sendResponse(fd, status: 400, contentType: "text/plain", body: Data("Bad Request".utf8))
            return
        }

        let path = comps.path
        let queryDict = Dictionary(uniqueKeysWithValues: (comps.queryItems ?? []).map { ($0.name, $0.value ?? "") })

        switch path {
        case "/", "/index.html":
            serveFile(fd, name: "index.html", contentType: "text/html; charset=utf-8")
        case "/logo.png":
            serveFile(fd, name: "logo.png", contentType: "image/png")
        case "/manifest.json":
            serveFile(fd, name: "manifest.json", contentType: "application/json")
        case "/api/saavn":
            handleSaavnSearch(fd, query: queryDict["q"] ?? "", limit: Int(queryDict["limit"] ?? "20") ?? 20)
        case "/api/itunes":
            handleItunesSearch(fd, term: queryDict["term"] ?? "", limit: Int(queryDict["limit"] ?? "16") ?? 16)
        case "/api/lyrics":
            handleLyricsLookup(fd, track: queryDict["track"] ?? "", artist: queryDict["artist"] ?? "")
        case "/api/stream":
            handleStreamProxy(fd, targetUrlStr: queryDict["url"] ?? "", rangeHeader: headersMap["range"])
        default:
            sendResponse(fd, status: 404, contentType: "text/plain", body: Data("Not Found".utf8))
        }
    }

    private func serveFile(_ fd: Int32, name: String, contentType: String) {
        let fileUrl = desktopDir.appendingPathComponent(name)
        guard let data = try? Data(contentsOf: fileUrl) else {
            sendResponse(fd, status: 404, contentType: "text/plain", body: Data("Asset missing: \(name)".utf8))
            return
        }
        sendResponse(fd, status: 200, contentType: contentType, body: data)
    }

    private func sendResponse(
        _ fd: Int32,
        status: Int,
        contentType: String,
        body: Data,
        extraHeaders: [String: String] = [:]
    ) {
        let reason = status == 200 ? "OK" : (status == 206 ? "Partial Content" : "Error")
        var hdr = "HTTP/1.1 \(status) \(reason)\r\n"
        hdr += "Content-Type: \(contentType)\r\n"
        hdr += "Content-Length: \(body.count)\r\n"
        hdr += "Access-Control-Allow-Origin: *\r\n"
        hdr += "Connection: close\r\n"
        for (k, v) in extraHeaders {
            hdr += "\(k): \(v)\r\n"
        }
        hdr += "\r\n"
        var payload = Data(hdr.utf8)
        payload.append(body)
        _ = writeAll(fd, data: payload)
    }

    private func writeAll(_ fd: Int32, data: Data) -> Bool {
        return data.withUnsafeBytes { rawBuf in
            guard let base = rawBuf.baseAddress else { return false }
            var sent = 0
            while sent < data.count {
                let n = Darwin.send(fd, base.advanced(by: sent), data.count - sent, 0)
                if n <= 0 { return false }
                sent += n
            }
            return true
        }
    }

    private func fetchRemoteSync(urlStr: String, range: String? = nil) -> (Int, HTTPURLResponse?, Data?) {
        guard let url = URL(string: urlStr) else { return (400, nil, nil) }
        var req = URLRequest(url: url)
        req.setValue("Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36", forHTTPHeaderField: "User-Agent")
        req.setValue("application/json, text/plain, */*", forHTTPHeaderField: "Accept")
        if let r = range, !r.isEmpty {
            req.setValue(r, forHTTPHeaderField: "Range")
        }

        let sem = DispatchSemaphore(value: 0)
        var status = 502
        var httpResp: HTTPURLResponse?
        var outData: Data?

        urlSession.dataTask(with: req) { data, resp, _ in
            if let hr = resp as? HTTPURLResponse {
                status = hr.statusCode
                httpResp = hr
            }
            outData = data
            sem.signal()
        }.resume()

        _ = sem.wait(timeout: .now() + 18)
        return (status, httpResp, outData)
    }

    private func handleSaavnSearch(_ fd: Int32, query: String, limit: Int) {
        let qEnc = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? query
        let apiUrl = "https://www.jiosaavn.com/api.php?__call=search.getResults&q=\(qEnc)&_format=json&_marker=0&api_version=4&ctx=android&n=\(min(limit, 30))&p=1"
        let (status, _, data) = fetchRemoteSync(urlStr: apiUrl)
        guard status == 200, let raw = data,
              let jsonObj = try? JSONSerialization.jsonObject(with: raw) as? [String: Any],
              let results = jsonObj["results"] as? [[String: Any]] else {
            sendResponse(fd, status: 200, contentType: "application/json", body: Data("{\"tracks\":[]}".utf8))
            return
        }

        var tracks: [[String: Any]] = []
        for item in results {
            let id = (item["id"] as? String) ?? ""
            let title = cleanHtml((item["title"] as? String) ?? (item["song"] as? String) ?? "")
            let more = item["more_info"] as? [String: Any]
            let encMedia = (more?["encrypted_media_url"] as? String) ?? ""
            let decrypted = decryptSaavnMediaUrl(encMedia)
            if id.isEmpty || title.isEmpty || decrypted.isEmpty { continue }

            var artistStr = ""
            if let artistMap = more?["artistMap"] as? [String: Any],
               let primary = artistMap["primary_artists"] as? [[String: Any]] {
                artistStr = primary.compactMap { $0["name"] as? String }.map(cleanHtml).joined(separator: ", ")
            }
            if artistStr.isEmpty {
                artistStr = cleanHtml((item["subtitle"] as? String) ?? "Artist")
            }

            let rawImg = ((item["image"] as? String) ?? "")
                .replacingOccurrences(of: "http://", with: "https://")
                .replacingOccurrences(of: "150x150", with: "500x500")
                .replacingOccurrences(of: "50x50", with: "500x500")

            let durVal = Int((more?["duration"] as? String) ?? "195") ?? 195
            let durStr = String(format: "%d:%02d", durVal / 60, durVal % 60)

            tracks.append([
                "id": "saavn_\(id)",
                "title": title,
                "artist": artistStr,
                "artworkUri": rawImg,
                "streamUrl": decrypted,
                "durationSec": durVal,
                "durationStr": durStr
            ])
        }

        let payload = (try? JSONSerialization.data(withJSONObject: ["tracks": tracks])) ?? Data("{\"tracks\":[]}".utf8)
        sendResponse(fd, status: 200, contentType: "application/json", body: payload)
    }

    private func handleItunesSearch(_ fd: Int32, term: String, limit: Int) {
        let enc = term.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? term
        let (_, _, data) = fetchRemoteSync(urlStr: "https://itunes.apple.com/search?term=\(enc)&country=IN&entity=song&limit=\(limit)")
        sendResponse(fd, status: 200, contentType: "application/json", body: data ?? Data("{\"results\":[]}".utf8))
    }

    private func handleLyricsLookup(_ fd: Int32, track: String, artist: String) {
        let tEnc = track.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? track
        let aEnc = artist.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? artist
        let directUrl = "https://lrclib.net/api/get?track_name=\(tEnc)&artist_name=\(aEnc)"
        let (st, _, data) = fetchRemoteSync(urlStr: directUrl)
        if st == 200, let d = data {
            sendResponse(fd, status: 200, contentType: "application/json", body: d)
            return
        }
        let searchEnc = "\(track) \(artist)".addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? track
        let (s2, _, d2) = fetchRemoteSync(urlStr: "https://lrclib.net/api/search?q=\(searchEnc)")
        if s2 == 200, let raw = d2,
           let arr = try? JSONSerialization.jsonObject(with: raw) as? [[String: Any]],
           let first = arr.first,
           let out = try? JSONSerialization.data(withJSONObject: first) {
            sendResponse(fd, status: 200, contentType: "application/json", body: out)
            return
        }
        sendResponse(fd, status: 200, contentType: "application/json", body: Data("{}".utf8))
    }

    private func handleStreamProxy(_ fd: Int32, targetUrlStr: String, rangeHeader: String?) {
        guard !targetUrlStr.isEmpty else {
            sendResponse(fd, status: 400, contentType: "text/plain", body: Data())
            return
        }
        let (status, resp, data) = fetchRemoteSync(urlStr: targetUrlStr, range: rangeHeader)
        guard let body = data else {
            sendResponse(fd, status: 502, contentType: "text/plain", body: Data())
            return
        }
        let ct = resp?.value(forHTTPHeaderField: "Content-Type") ?? "audio/mp4"
        var extra: [String: String] = ["Accept-Ranges": "bytes"]
        if let cr = resp?.value(forHTTPHeaderField: "Content-Range") {
            extra["Content-Range"] = cr
        }
        sendResponse(fd, status: status, contentType: ct, body: body, extraHeaders: extra)
    }

    private func decryptSaavnMediaUrl(_ encrypted: String) -> String {
        let trimmed = encrypted.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, let cipherData = Data(base64Encoded: trimmed) else { return "" }
        let keyBytes = Array("38346591".utf8)
        let outLength = cipherData.count + kCCBlockSizeDES
        var outBytes = [UInt8](repeating: 0, count: outLength)
        var numDecrypted = 0

        let status = cipherData.withUnsafeBytes { cipherPtr in
            CCCrypt(
                CCOperation(kCCDecrypt),
                CCAlgorithm(kCCAlgorithmDES),
                CCOptions(kCCOptionECBMode | kCCOptionPKCS7Padding),
                keyBytes,
                kCCKeySizeDES,
                nil,
                cipherPtr.baseAddress,
                cipherData.count,
                &outBytes,
                outLength,
                &numDecrypted
            )
        }
        guard status == kCCSuccess, let rawUrl = String(bytes: outBytes[0..<numDecrypted], encoding: .utf8) else {
            return ""
        }
        return rawUrl
            .replacingOccurrences(of: "http://", with: "https://")
            .replacingOccurrences(of: "preview.saavncdn.com", with: "aac.saavncdn.com")
            .replacingOccurrences(of: "_96_p.mp4", with: "_320.mp4")
            .replacingOccurrences(of: "_160_p.mp4", with: "_320.mp4")
            .replacingOccurrences(of: "_96.mp4", with: "_320.mp4")
            .replacingOccurrences(of: "_160.mp4", with: "_320.mp4")
    }

    func selfTestDecryptSample() -> String {
        return decryptSaavnMediaUrl("ID2ieOjcrwfgWvL5sXl4B1ImC5QfbsDyJm7N9V6o+8jM4B9R")
    }

    private func cleanHtml(_ s: String) -> String {
        return s
            .replacingOccurrences(of: "&quot;", with: "\"")
            .replacingOccurrences(of: "&amp;", with: "&")
            .replacingOccurrences(of: "&#039;", with: "'")
            .replacingOccurrences(of: "&lt;", with: "<")
            .replacingOccurrences(of: "&gt;", with: ">")
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

final class SwarixAppDelegate: NSObject, NSApplicationDelegate, WKUIDelegate, WKNavigationDelegate {
    private var window: NSWindow!
    private var webView: WKWebView!
    private var server: SwarixLocalServer!

    func applicationDidFinishLaunching(_ notification: Notification) {
        NSApp.setActivationPolicy(.regular)
        setupMenu()

        let resPath = Bundle.main.resourcePath ?? "."
        let desktopDir = URL(fileURLWithPath: resPath).appendingPathComponent("desktop")
        server = SwarixLocalServer(desktopDir: desktopDir)
        _ = server.start()

        let cfg = WKWebViewConfiguration()
        cfg.websiteDataStore = .default()
        cfg.mediaTypesRequiringUserActionForPlayback = []
        cfg.applicationNameForUserAgent = "SwarixMac/3.15"
        cfg.preferences.setValue(true, forKey: "developerExtrasEnabled")

        let contentRect = NSRect(x: 0, y: 0, width: 1380, height: 860)
        window = NSWindow(
            contentRect: contentRect,
            styleMask: [.titled, .closable, .miniaturizable, .resizable, .fullSizeContentView],
            backing: .buffered,
            defer: false
        )
        window.title = "Swarix"
        window.titlebarAppearsTransparent = true
        window.titleVisibility = .hidden
        window.isMovableByWindowBackground = true
        window.appearance = NSAppearance(named: .darkAqua)
        window.backgroundColor = NSColor(red: 0.043, green: 0.047, blue: 0.059, alpha: 1.0)
        window.minSize = NSSize(width: 1020, height: 680)
        window.center()

        webView = WKWebView(frame: contentRect, configuration: cfg)
        webView.autoresizingMask = [.width, .height]
        webView.setValue(false, forKey: "drawsBackground")
        webView.uiDelegate = self
        webView.navigationDelegate = self

        window.contentView = webView
        window.makeKeyAndOrderFront(nil)
        NSApp.activate(ignoringOtherApps: true)

        if server.port > 0, let url = URL(string: "http://127.0.0.1:\(server.port)/") {
            webView.load(URLRequest(url: url))
        } else {
            let indexFile = desktopDir.appendingPathComponent("index.html")
            webView.loadFileURL(indexFile, allowingReadAccessTo: desktopDir)
        }
    }

    func applicationShouldHandleReopen(_ sender: NSApplication, hasVisibleWindows flag: Bool) -> Bool {
        if !flag { window?.makeKeyAndOrderFront(nil) }
        return true
    }

    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool {
        return false
    }

    func applicationWillTerminate(_ notification: Notification) {
        server?.stop()
    }

    func webView(_ webView: WKWebView, runJavaScriptAlertPanelWithMessage message: String, initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping () -> Void) {
        let alert = NSAlert()
        alert.messageText = "Swarix"
        alert.informativeText = message
        alert.runModal()
        completionHandler()
    }

    // Handle external links (APK/DMG downloads) via default macOS handler
    func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        if let url = navigationAction.request.url,
           let host = url.host,
           host != "127.0.0.1" && host != "localhost",
           navigationAction.navigationType == .linkActivated {
            NSWorkspace.shared.open(url)
            decisionHandler(.cancel)
            return
        }
        decisionHandler(.allow)
    }

    private func setupMenu() {
        let mainMenu = NSMenu()

        let appItem = NSMenuItem()
        mainMenu.addItem(appItem)
        let appMenu = NSMenu()
        appMenu.addItem(withTitle: "About Swarix", action: #selector(NSApplication.orderFrontStandardAboutPanel(_:)), keyEquivalent: "")
        appMenu.addItem(.separator())
        appMenu.addItem(withTitle: "Hide Swarix", action: #selector(NSApplication.hide(_:)), keyEquivalent: "h")
        appMenu.addItem(withTitle: "Quit Swarix", action: #selector(NSApplication.terminate(_:)), keyEquivalent: "q")
        appItem.submenu = appMenu

        let playbackItem = NSMenuItem()
        mainMenu.addItem(playbackItem)
        let playMenu = NSMenu(title: "Playback")
        playMenu.addItem(withTitle: "Play / Pause", action: #selector(togglePlayback), keyEquivalent: " ")
        playMenu.addItem(withTitle: "Next Track", action: #selector(nextTrackAction), keyEquivalent: "n")
        playMenu.addItem(withTitle: "Previous Track", action: #selector(prevTrackAction), keyEquivalent: "p")
        playbackItem.submenu = playMenu

        let viewItem = NSMenuItem()
        mainMenu.addItem(viewItem)
        let viewMenu = NSMenu(title: "View")
        viewMenu.addItem(withTitle: "Reload", action: #selector(reloadAction), keyEquivalent: "r")
        viewMenu.addItem(withTitle: "Toggle Full Screen", action: #selector(NSWindow.toggleFullScreen(_:)), keyEquivalent: "f")
        viewItem.submenu = viewMenu

        let winItem = NSMenuItem()
        mainMenu.addItem(winItem)
        let winMenu = NSMenu(title: "Window")
        winMenu.addItem(withTitle: "Minimize", action: #selector(NSWindow.performMiniaturize(_:)), keyEquivalent: "m")
        winMenu.addItem(withTitle: "Close Window", action: #selector(NSWindow.performClose(_:)), keyEquivalent: "w")
        winItem.submenu = winMenu

        NSApp.mainMenu = mainMenu
    }

    @objc private func togglePlayback() { webView.evaluateJavaScript("togglePlay()", completionHandler: nil) }
    @objc private func nextTrackAction() { webView.evaluateJavaScript("nextTrack()", completionHandler: nil) }
    @objc private func prevTrackAction() { webView.evaluateJavaScript("prevTrack()", completionHandler: nil) }
    @objc private func reloadAction() { webView.reload() }
}

if CommandLine.arguments.contains("--self-test") {
    let resPath = Bundle.main.resourcePath ?? "."
    let desktopDir = URL(fileURLWithPath: resPath).appendingPathComponent("desktop")
    let srv = SwarixLocalServer(desktopDir: desktopDir)
    let started = srv.start()
    print("SWARIX_MAC_SELF_TEST started=\(started) port=\(srv.port) indexExists=\(FileManager.default.fileExists(atPath: desktopDir.appendingPathComponent("index.html").path))")
    srv.stop()
    exit(started ? 0 : 1)
}

let app = NSApplication.shared
let delegate = SwarixAppDelegate()
app.delegate = delegate
app.run()
