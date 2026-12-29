import Cocoa
import WebKit
import CommonCrypto

// ============================================================================
// Swarix Native macOS Desktop Player v3.17 (WKWebView + Streaming Proxy + Updater)
// ============================================================================

private final class StreamRelayHandler: NSObject, URLSessionDataDelegate {
    private let clientFd: Int32
    private var headersSent = false
    private var failed = false
    private let doneSem = DispatchSemaphore(value: 0)
    private let ioQueue = DispatchQueue(label: "com.swarix.stream.relay")

    init(clientFd: Int32) {
        self.clientFd = clientFd
    }

    func waitForCompletion(timeoutSeconds: Double = 90.0) {
        _ = doneSem.wait(timeout: .now() + timeoutSeconds)
    }

    private func rawWrite(_ data: Data) -> Bool {
        return data.withUnsafeBytes { rawBuf in
            guard let base = rawBuf.baseAddress else { return false }
            var sent = 0
            while sent < data.count {
                let n = Darwin.send(clientFd, base.advanced(by: sent), data.count - sent, 0)
                if n <= 0 { return false }
                sent += n
            }
            return true
        }
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive response: URLResponse, completionHandler: @escaping (URLSession.ResponseDisposition) -> Void) {
        ioQueue.async { [weak self] in
            guard let self = self, !self.failed else {
                completionHandler(.cancel)
                return
            }
            let hr = response as? HTTPURLResponse
            let status = hr?.statusCode ?? 200
            let reason = status == 206 ? "Partial Content" : (status == 200 ? "OK" : "Error")
            let ct = hr?.value(forHTTPHeaderField: "Content-Type") ?? "audio/mp4"
            let cl = hr?.value(forHTTPHeaderField: "Content-Length")
            let cr = hr?.value(forHTTPHeaderField: "Content-Range")

            var hdr = "HTTP/1.1 \(status) \(reason)\r\n"
            hdr += "Content-Type: \(ct)\r\n"
            if let cl = cl, !cl.isEmpty { hdr += "Content-Length: \(cl)\r\n" }
            if let cr = cr, !cr.isEmpty { hdr += "Content-Range: \(cr)\r\n" }
            hdr += "Accept-Ranges: bytes\r\n"
            hdr += "Access-Control-Allow-Origin: *\r\n"
            hdr += "Cache-Control: no-store\r\n"
            hdr += "Connection: close\r\n\r\n"

            if self.rawWrite(Data(hdr.utf8)) {
                self.headersSent = true
                completionHandler(.allow)
            } else {
                self.failed = true
                completionHandler(.cancel)
                self.doneSem.signal()
            }
        }
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        ioQueue.async { [weak self] in
            guard let self = self, !self.failed else {
                dataTask.cancel()
                return
            }
            if !self.rawWrite(data) {
                self.failed = true
                dataTask.cancel()
                self.doneSem.signal()
            }
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        ioQueue.async { [weak self] in
            guard let self = self else { return }
            if !self.headersSent && !self.failed {
                let errHdr = "HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n"
                _ = self.rawWrite(Data(errHdr.utf8))
            }
            self.doneSem.signal()
        }
    }
}

final class SwarixLocalServer {
    private var serverSocket: Int32 = -1
    private(set) var port: UInt16 = 0
    private let acceptQueue = DispatchQueue(label: "com.swarix.server.accept", qos: .userInitiated)
    private let workerQueue = DispatchQueue(label: "com.swarix.server.workers", qos: .utility, attributes: .concurrent)
    private let desktopDir: URL
    private let urlSession: URLSession

    private let scLock = NSLock()
    private var cachedScClientId: String = ""
    private var cachedScClientTs: Date = .distantPast

    init(desktopDir: URL) {
        self.desktopDir = desktopDir
        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 10
        cfg.timeoutIntervalForResource = 45
        cfg.httpMaximumConnectionsPerHost = 14
        cfg.requestCachePolicy = .returnCacheDataElseLoad
        self.urlSession = URLSession(configuration: cfg)
    }

    func start() -> Bool {
        signal(SIGPIPE, SIG_IGN)
        serverSocket = Darwin.socket(AF_INET, SOCK_STREAM, 0)
        guard serverSocket >= 0 else { return false }

        var yes: Int32 = 1
        setsockopt(serverSocket, SOL_SOCKET, SO_REUSEADDR, &yes, socklen_t(MemoryLayout<Int32>.size))

        var addr = sockaddr_in()
        addr.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        addr.sin_family = sa_family_t(AF_INET)
        addr.sin_port = 0
        addr.sin_addr = in_addr(s_addr: inet_addr("127.0.0.1"))

        let bindRes = withUnsafePointer(to: &addr) { ptr in
            ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sa in
                Darwin.bind(serverSocket, sa, socklen_t(MemoryLayout<sockaddr_in>.size))
            }
        }
        guard bindRes == 0, Darwin.listen(serverSocket, 128) == 0 else {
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

        var rawData = Data()
        var chunk = [UInt8](repeating: 0, count: 8192)
        let headerDelim = Data("\r\n\r\n".utf8)
        while rawData.count < 32768 {
            let n = Darwin.recv(fd, &chunk, chunk.count, 0)
            if n <= 0 { break }
            rawData.append(contentsOf: chunk[0..<n])
            if rawData.range(of: headerDelim) != nil { break }
        }
        guard !rawData.isEmpty,
              let rawReq = String(data: rawData, encoding: .utf8) else { return }

        let lines = rawReq.components(separatedBy: "\r\n")
        guard let firstLine = lines.first else { return }
        let parts = firstLine.split(separator: " ")
        guard parts.count >= 2 else { return }

        let rawTarget = String(parts[1])
        var headersMap: [String: String] = [:]
        for line in lines.dropFirst() {
            if line.isEmpty { break }
            if let colon = line.firstIndex(of: ":") {
                let k = line[..<colon].trimmingCharacters(in: .whitespaces).lowercased()
                let v = line[line.index(after: colon)...].trimmingCharacters(in: .whitespaces)
                headersMap[k] = v
            }
        }

        let safeTarget = rawTarget.replacingOccurrences(of: " ", with: "%20")
        guard let comps = URLComponents(string: "http://127.0.0.1" + safeTarget) else {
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
        case "/health":
            sendResponse(fd, status: 200, contentType: "application/json", body: Data("{\"ok\":true,\"version\":\"\(installedAppVersion())\"}".utf8))
        case "/api/version":
            let payload: [String: Any] = ["version": installedAppVersion(), "build": installedBuildCode()]
            let body = (try? JSONSerialization.data(withJSONObject: payload)) ?? Data("{\"version\":\"3.17\"}".utf8)
            sendResponse(fd, status: 200, contentType: "application/json", body: body)
        case "/api/update/check":
            handleUpdateCheck(fd)
        case "/api/update/install":
            handleUpdateInstall(fd, zipUrlStr: queryDict["zip"] ?? "", dmgUrlStr: queryDict["dmg"] ?? "")
        case "/api/saavn":
            handleSaavnSearch(fd, query: queryDict["q"] ?? "", limit: Int(queryDict["limit"] ?? "35") ?? 35, quality: queryDict["quality"] ?? "320")
        case "/api/album":
            handleAlbumDetails(fd, albumId: queryDict["id"] ?? "", title: queryDict["title"] ?? "", quality: queryDict["quality"] ?? "320")
        case "/api/artist":
            handleArtistCatalog(fd, name: queryDict["name"] ?? "", quality: queryDict["quality"] ?? "320")
        case "/api/sc/play":
            handleSoundCloudPlayRedirect(fd, transcodingUrl: queryDict["t"] ?? "")
        case "/api/sc/resolve":
            handleSoundCloudResolveJson(fd, transcodingUrl: queryDict["t"] ?? "")
        case "/api/itunes":
            handleItunesSearch(fd, term: queryDict["term"] ?? "", limit: Int(queryDict["limit"] ?? "18") ?? 18)
        case "/api/lyrics":
            handleLyricsLookup(fd, track: queryDict["track"] ?? "", artist: queryDict["artist"] ?? "")
        case "/api/lyrics/search":
            handleLyricsSearch(fd, query: queryDict["q"] ?? "")
        case "/api/stream":
            handleStreamProxy(fd, targetUrlStr: queryDict["url"] ?? "", rangeHeader: headersMap["range"])
        default:
            sendResponse(fd, status: 404, contentType: "text/plain", body: Data("Not Found".utf8))
        }
    }

    private func installedAppVersion() -> String {
        let info = Bundle.main.infoDictionary
        return (info?["CFBundleShortVersionString"] as? String) ?? "3.17"
    }

    private func installedBuildCode() -> String {
        let info = Bundle.main.infoDictionary
        return (info?["CFBundleVersion"] as? String) ?? "38"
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
        let reason = status == 200 ? "OK" : (status == 206 ? "Partial Content" : (status == 302 ? "Found" : "Error"))
        var hdr = "HTTP/1.1 \(status) \(reason)\r\n"
        hdr += "Content-Type: \(contentType)\r\n"
        hdr += "Content-Length: \(body.count)\r\n"
        hdr += "Access-Control-Allow-Origin: *\r\n"
        hdr += "Cache-Control: no-store\r\n"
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

    private func fetchRemoteSync(
        urlStr: String,
        range: String? = nil,
        timeout: Double = 10,
        ignoreCache: Bool = false
    ) -> (Int, HTTPURLResponse?, Data?) {
        guard let url = URL(string: urlStr) else { return (400, nil, nil) }
        var req = URLRequest(url: url, cachePolicy: ignoreCache ? .reloadIgnoringLocalAndRemoteCacheData : .useProtocolCachePolicy, timeoutInterval: timeout)
        req.setValue("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36", forHTTPHeaderField: "User-Agent")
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

        _ = sem.wait(timeout: .now() + timeout)
        return (status, httpResp, outData)
    }

    // =========================================================================
    // LIVE VERSION CHECK & ONE-CLICK MACOS UPDATER
    // =========================================================================
    private func isVersionNewer(_ remote: String, local: String) -> Bool {
        let rParts = remote.replacingOccurrences(of: "v", with: "", options: .caseInsensitive)
            .split(separator: ".").compactMap { Int($0.trimmingCharacters(in: .whitespacesAndNewlines)) }
        let lParts = local.replacingOccurrences(of: "v", with: "", options: .caseInsensitive)
            .split(separator: ".").compactMap { Int($0.trimmingCharacters(in: .whitespacesAndNewlines)) }
        let n = max(rParts.count, lParts.count)
        for i in 0..<n {
            let rv = i < rParts.count ? rParts[i] : 0
            let lv = i < lParts.count ? lParts[i] : 0
            if rv > lv { return true }
            if rv < lv { return false }
        }
        return false
    }

    private func handleUpdateCheck(_ fd: Int32) {
        let currentVer = installedAppVersion()
        let cb = Int(Date().timeIntervalSince1970 * 1000)
        let endpoints = [
            "https://raw.githubusercontent.com/RitikkumarAI/swarix/main/docs/version.json?cb=\(cb)",
            "https://ritikkumarai.github.io/swarix/version.json?cb=\(cb)"
        ]
        var remoteVer = ""
        var title = ""
        var changelog = ""
        var releaseUrl = "https://github.com/RitikkumarAI/swarix/releases/latest"

        for ep in endpoints {
            let (st, _, raw) = fetchRemoteSync(urlStr: ep, timeout: 7, ignoreCache: true)
            if st == 200, let d = raw,
               let json = try? JSONSerialization.jsonObject(with: d) as? [String: Any] {
                let v = ((json["versionName"] as? String) ?? "").trimmingCharacters(in: CharacterSet(charactersIn: "vV "))
                if !v.isEmpty && (remoteVer.isEmpty || isVersionNewer(v, local: remoteVer)) {
                    remoteVer = v
                    title = (json["releaseTitle"] as? String) ?? "Swarix v\(v)"
                    changelog = (json["changelog"] as? String) ?? "Streaming, Bollywood & UI updates"
                    if let rp = json["releasePageUrl"] as? String, !rp.isEmpty { releaseUrl = rp }
                }
            }
        }

        if remoteVer.isEmpty {
            let (st, _, raw) = fetchRemoteSync(urlStr: "https://api.github.com/repos/RitikkumarAI/swarix/releases/latest", timeout: 7, ignoreCache: true)
            if st == 200, let d = raw,
               let json = try? JSONSerialization.jsonObject(with: d) as? [String: Any] {
                remoteVer = ((json["tag_name"] as? String) ?? "").trimmingCharacters(in: CharacterSet(charactersIn: "vV "))
                title = (json["name"] as? String) ?? "Swarix v\(remoteVer)"
                changelog = (json["body"] as? String) ?? ""
                if let html = json["html_url"] as? String { releaseUrl = html }
            }
        }

        let hasUpdate = !remoteVer.isEmpty && isVersionNewer(remoteVer, local: currentVer)
        let tagStr = remoteVer.isEmpty ? "latest" : "v\(remoteVer)"
        let payload: [String: Any] = [
            "currentVersion": currentVer,
            "currentBuild": installedBuildCode(),
            "latestVersion": remoteVer.isEmpty ? currentVer : remoteVer,
            "hasUpdate": hasUpdate,
            "releaseTitle": title.isEmpty ? "Swarix v\(currentVer)" : title,
            "changelog": changelog,
            "macZipUrl": remoteVer.isEmpty ? "https://github.com/RitikkumarAI/swarix/releases/latest/download/Swarix-for-Mac.zip" : "https://github.com/RitikkumarAI/swarix/releases/download/\(tagStr)/Swarix-for-Mac.zip",
            "dmgUrl": remoteVer.isEmpty ? "https://github.com/RitikkumarAI/swarix/releases/latest/download/swarix.dmg" : "https://github.com/RitikkumarAI/swarix/releases/download/\(tagStr)/swarix.dmg",
            "releaseUrl": releaseUrl
        ]
        let body = (try? JSONSerialization.data(withJSONObject: payload)) ?? Data("{}".utf8)
        sendResponse(fd, status: 200, contentType: "application/json", body: body)
    }

    private func handleUpdateInstall(_ fd: Int32, zipUrlStr: String, dmgUrlStr: String) {
        let zipUrl = zipUrlStr.isEmpty ? "https://github.com/RitikkumarAI/swarix/releases/latest/download/Swarix-for-Mac.zip" : zipUrlStr
        let dmgUrl = dmgUrlStr.isEmpty ? "https://github.com/RitikkumarAI/swarix/releases/latest/download/swarix.dmg" : dmgUrlStr

        let (st, _, zipData) = fetchRemoteSync(urlStr: zipUrl, timeout: 45, ignoreCache: true)
        if st == 200, let data = zipData, data.count > 200_000 {
            let tmpZip = URL(fileURLWithPath: "/tmp/swarix_mac_update.zip")
            let tmpStage = URL(fileURLWithPath: "/tmp/swarix_mac_stage")
            let fm = FileManager.default
            do {
                try? fm.removeItem(at: tmpZip)
                try? fm.removeItem(at: tmpStage)
                try data.write(to: tmpZip)
                try fm.createDirectory(at: tmpStage, withIntermediateDirectories: true)

                let unzip = Process()
                unzip.executableURL = URL(fileURLWithPath: "/usr/bin/ditto")
                unzip.arguments = ["-x", "-k", tmpZip.path, tmpStage.path]
                try unzip.run()
                unzip.waitUntilExit()

                let stagedApp = tmpStage.appendingPathComponent("Swarix.app")
                let targetApp = Bundle.main.bundleURL.path.hasSuffix(".app") ? Bundle.main.bundleURL : URL(fileURLWithPath: "/Applications/Swarix.app")
                if unzip.terminationStatus == 0 && fm.fileExists(atPath: stagedApp.path) {
                    let backupApp = URL(fileURLWithPath: "/tmp/Swarix_prev.app")
                    try? fm.removeItem(at: backupApp)
                    if fm.fileExists(atPath: targetApp.path) {
                        _ = try? fm.moveItem(at: targetApp, to: backupApp)
                    }
                    try fm.copyItem(at: stagedApp, to: targetApp)
                    try? fm.removeItem(at: tmpZip)
                    try? fm.removeItem(at: tmpStage)

                    let xattr = Process()
                    xattr.executableURL = URL(fileURLWithPath: "/usr/bin/xattr")
                    xattr.arguments = ["-cr", targetApp.path]
                    try? xattr.run()
                    xattr.waitUntilExit()

                    let okData = (try? JSONSerialization.data(withJSONObject: [
                        "ok": true,
                        "relaunching": true,
                        "message": "Update installed! Relaunching Swarix..."
                    ])) ?? Data("{\"ok\":true}".utf8)
                    sendResponse(fd, status: 200, contentType: "application/json", body: okData)

                    DispatchQueue.global().asyncAfter(deadline: .now() + 0.6) {
                        let relaunch = Process()
                        relaunch.executableURL = URL(fileURLWithPath: "/bin/sh")
                        relaunch.arguments = ["-c", "sleep 1; open -n \"\(targetApp.path)\""]
                        try? relaunch.run()
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) {
                            NSApp.terminate(nil)
                        }
                    }
                    return
                }
            } catch {}
        }

        // Fallback: download swarix.dmg into Downloads or open releases page cleanly
        let (dst, _, dmgData) = fetchRemoteSync(urlStr: dmgUrl, timeout: 45, ignoreCache: true)
        if dst == 200, let d = dmgData, d.count > 200_000,
           let dlDir = FileManager.default.urls(for: .downloadsDirectory, in: .userDomainMask).first {
            let outDmg = dlDir.appendingPathComponent("swarix-latest.dmg")
            try? d.write(to: outDmg)
            DispatchQueue.main.async { NSWorkspace.shared.open(outDmg) }
            let respData = (try? JSONSerialization.data(withJSONObject: [
                "ok": true,
                "dmgOpened": true,
                "message": "Opened swarix-latest.dmg from Downloads — drag Swarix to Applications!"
            ])) ?? Data("{\"ok\":true}".utf8)
            sendResponse(fd, status: 200, contentType: "application/json", body: respData)
            return
        }

        if let u = URL(string: "https://github.com/RitikkumarAI/swarix/releases/latest") {
            DispatchQueue.main.async { NSWorkspace.shared.open(u) }
        }
        let fbData = (try? JSONSerialization.data(withJSONObject: [
            "ok": false,
            "openedBrowser": true,
            "message": "Opening GitHub Releases download page..."
        ])) ?? Data("{\"ok\":false}".utf8)
        sendResponse(fd, status: 200, contentType: "application/json", body: fbData)
    }

    // =========================================================================
    // DEVANAGARI -> ROMAN TRANSLITERATION & CURATED CAST / HORROR EXPANSION
    // =========================================================================
    private func hasDevanagari(_ text: String) -> Bool {
        return text.unicodeScalars.contains { $0.value >= 0x0900 && $0.value <= 0x097F }
    }

    private func transliterateDevanagari(_ input: String) -> String {
        guard hasDevanagari(input) else { return input }
        let scalars = Array(input.unicodeScalars)
        let indepVowels: [UInt32: String] = [
            0x0905: "a", 0x0906: "aa", 0x0907: "i", 0x0908: "ee", 0x0909: "u", 0x090A: "oo",
            0x090B: "ri", 0x090E: "e", 0x090F: "e", 0x0910: "ai", 0x0911: "o", 0x0912: "o", 0x0913: "o", 0x0914: "au"
        ]
        let consonants: [UInt32: String] = [
            0x0915: "k", 0x0916: "kh", 0x0917: "g", 0x0918: "gh", 0x0919: "n",
            0x091A: "ch", 0x091B: "chh", 0x091C: "j", 0x091D: "jh", 0x091E: "n",
            0x091F: "t", 0x0920: "th", 0x0921: "d", 0x0922: "dh", 0x0923: "n",
            0x0924: "t", 0x0925: "th", 0x0926: "d", 0x0927: "dh", 0x0928: "n",
            0x0929: "n", 0x092A: "p", 0x092B: "ph", 0x092C: "b", 0x092D: "bh", 0x092E: "m",
            0x092F: "y", 0x0930: "r", 0x0931: "r", 0x0932: "l", 0x0933: "l", 0x0935: "v",
            0x0936: "sh", 0x0937: "sh", 0x0938: "s", 0x0939: "h",
            0x0958: "q", 0x0959: "kh", 0x095A: "gh", 0x095B: "z", 0x095C: "r", 0x095D: "rh", 0x095E: "f", 0x095F: "y"
        ]
        let matras: [UInt32: String] = [
            0x093E: "a", 0x093F: "i", 0x0940: "i", 0x0941: "u", 0x0942: "u",
            0x0943: "ri", 0x0946: "e", 0x0947: "e", 0x0948: "ai", 0x0949: "o",
            0x094A: "o", 0x094B: "o", 0x094C: "au"
        ]
        let nuktaConsonants: [UInt32: String] = [
            0x0915: "q", 0x0916: "kh", 0x0917: "gh", 0x091C: "z", 0x0921: "r", 0x0922: "rh", 0x092B: "f"
        ]

        var out = ""
        var i = 0
        while i < scalars.count {
            let v = scalars[i].value
            if let iv = indepVowels[v] {
                out += iv
                i += 1
                continue
            }
            if v == 0x0902 || v == 0x0901 { out += "n"; i += 1; continue }
            if v == 0x0903 { out += "h"; i += 1; continue }
            if var base = consonants[v] {
                var nextIdx = i + 1
                if nextIdx < scalars.count && scalars[nextIdx].value == 0x093C {
                    if let nb = nuktaConsonants[v] { base = nb }
                    nextIdx += 1
                }
                if nextIdx < scalars.count {
                    let nv = scalars[nextIdx].value
                    if nv == 0x094D {
                        out += base
                        i = nextIdx + 1
                        continue
                    }
                    if let m = matras[nv] {
                        out += base + m
                        i = nextIdx + 1
                        continue
                    }
                }
                // Inherent 'a' unless at end of word
                let atWordEnd = nextIdx >= scalars.count || !(scalars[nextIdx].value >= 0x0900 && scalars[nextIdx].value <= 0x097F)
                out += atWordEnd ? base : (base + "a")
                i = nextIdx
                continue
            }
            if v >= 0x0966 && v <= 0x096F {
                out += String(v - 0x0966)
            } else if v < 0x0900 || v > 0x097F {
                out.unicodeScalars.append(scalars[i])
            }
            i += 1
        }
        return out.replacingOccurrences(of: "  ", with: " ").trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private func expandCuratedContext(_ rawQuery: String) -> (songQueries: [String], movieAlbums: [String], scQueries: [String]) {
        let trans = transliterateDevanagari(rawQuery)
        let combinedLower = (rawQuery + " " + trans).lowercased()
        var songs: [String] = []
        var movies: [String] = []
        var sc: [String] = []

        if combinedLower.contains("yadon se duri") || combinedLower.contains("yaadon se doori") ||
            combinedLower.contains("duri behtar") || combinedLower.contains("doori behtar") ||
            combinedLower.contains("teri yadon se") || combinedLower.contains("teri yaadon se") {
            songs.append(contentsOf: ["Teri Yaadon Se Doori Behtar Hai", "Teri Yaadon Se Pranay Rijia", "Blood Money"])
            sc.append(contentsOf: ["Teri Yaadon Se Blood Money", "Teri Yaadon Se Mustafa Zahid"])
            movies.append("Blood Money")
        }
        if combinedLower.contains("jo tere sang") || combinedLower.contains("sang kate") ||
            combinedLower.contains("sang kaate") || combinedLower.contains("kate raten") {
            songs.append(contentsOf: ["Jo Tere Sang Kaati Raatein", "Jo Tere Sang Blood Money", "Blood Money"])
            sc.append(contentsOf: ["Jo Tere Sang Blood Money", "Jo Tere Sang Mustafa Zahid"])
            movies.append("Blood Money")
        }
        if combinedLower.contains("blood money") || combinedLower.contains("kunal khemu") ||
            combinedLower.contains("kunal kemmu") || combinedLower.contains("amrita puri") {
            songs.append(contentsOf: ["Chaahat Blood Money", "Gunaah Unplugged Blood Money", "Arzoo Blood Money", "Jiya Dhadak Kalyug", "Kinna Sona Bhaag Johnny"])
            sc.append(contentsOf: ["Teri Yaadon Se Blood Money", "Jo Tere Sang Blood Money", "Gunaah Blood Money Mustafa Zahid"])
            movies.append(contentsOf: ["Blood Money", "Kalyug", "Bhaag Johnny"])
        }
        if combinedLower.contains("pranay") || combinedLower.contains("rijia") {
            songs.append(contentsOf: ["Maine Khud Ko Ragini MMS 2", "Get Ready To Fight", "Tere Bina Main Hu Hi Nahi"])
            sc.append(contentsOf: ["Teri Yaadon Se Mustafa Zahid Pranay M Rijia"])
            movies.append(contentsOf: ["Blood Money", "Ragini MMS 2"])
        }
        if combinedLower.contains("mustafa zahid") {
            songs.append(contentsOf: ["Toh Phir Aao Awarapan", "Tera Mera Rishta Awarapan", "Maine Khud Ko Ragini MMS 2", "Gunaah Blood Money", "Bhula Dena", "Hum Jee Lenge"])
            sc.append(contentsOf: ["Teri Yaadon Se Blood Money", "Jo Tere Sang Blood Money", "Mustafa Zahid Top Hits", "Hum Jee Lenge Murder 3", "Bhula Dena Mustafa Zahid"])
            movies.append(contentsOf: ["Blood Money", "Awarapan", "Murder 3"])
        }
        if combinedLower.contains("horror") || combinedLower.contains("bhoot") ||
            combinedLower.contains("ghost") || combinedLower.contains("daraw") ||
            combinedLower.contains("haunted") || combinedLower.contains("vikram bhatt") || combinedLower.contains("vishesh") {
            movies.append(contentsOf: ["Raaz", "Raaz Reboot", "Raaz 3", "1920", "1920 Evil Returns", "1920 London", "Haunted", "Murder 2", "Murder 3", "Alone", "Ek Thi Daayan", "Ragini MMS 2", "Khamoshiyan", "Stree 2", "Bhool Bhulaiyaa 2"])
            songs.append(contentsOf: ["Lo Maan Liya Raaz Reboot", "Apnaa Mujhe Tu Lagaa 1920", "Uska Hi Banana 1920", "Hale Dil Murder 2", "Tum Ho Mera Pyar Haunted", "Khamoshiyan"])
        }
        if combinedLower.contains("punjabi") {
            movies.append(contentsOf: ["Punjabi Top 50", "Ghost Diljit Dosanjh", "Making Memories Karan Aujla", "Moosetape Sidhu Moose Wala"])
            songs.append(contentsOf: ["Karan Aujla", "Sidhu Moose Wala", "Diljit Dosanjh", "Arjan Dhillon", "Shubh", "AP Dhillon", "Talwiinder"])
        }
        return (songs, movies, sc)
    }

    // =========================================================================
    // SOUNDCLOUD PUBLIC FULL-LENGTH AUDIO RESOLVER (>90s ONLY)
    // =========================================================================
    private func resolveSoundCloudClientId() -> String {
        scLock.lock()
        if !cachedScClientId.isEmpty && Date().timeIntervalSince(cachedScClientTs) < 21600 {
            let id = cachedScClientId
            scLock.unlock()
            return id
        }
        scLock.unlock()

        let (st, _, htmlData) = fetchRemoteSync(urlStr: "https://soundcloud.com/search?q=music", timeout: 7)
        guard st == 200, let data = htmlData, let html = String(data: data, encoding: .utf8),
              let reJs = try? NSRegularExpression(pattern: "https://a-v2\\.sndcdn\\.com/assets/[0-9a-zA-Z\\-]+\\.js"),
              let reCid = try? NSRegularExpression(pattern: "client_id:\"([a-zA-Z0-9]{32})\"") else {
            return ""
        }
        let matches = reJs.matches(in: html, range: NSRange(location: 0, length: (html as NSString).length))
        for m in matches.suffix(3).reversed() {
            let jsUrl = (html as NSString).substring(with: m.range)
            let (jst, _, jdata) = fetchRemoteSync(urlStr: jsUrl, timeout: 6)
            if jst == 200, let jd = jdata, let js = String(data: jd, encoding: .utf8),
               let cm = reCid.firstMatch(in: js, range: NSRange(location: 0, length: (js as NSString).length)),
               cm.numberOfRanges >= 2 {
                let cid = (js as NSString).substring(with: cm.range(at: 1))
                scLock.lock()
                cachedScClientId = cid
                cachedScClientTs = Date()
                scLock.unlock()
                return cid
            }
        }
        return ""
    }

    private func fetchSoundCloudTracks(query: String, limit: Int = 6) -> [[String: Any]] {
        let cid = resolveSoundCloudClientId()
        guard !cid.isEmpty else { return [] }
        let enc = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? query
        let url = "https://api-v2.soundcloud.com/search/tracks?q=\(enc)&client_id=\(cid)&limit=\(max(limit, 8))"
        let (st, _, data) = fetchRemoteSync(urlStr: url, timeout: 7)
        guard st == 200, let raw = data,
              let json = try? JSONSerialization.jsonObject(with: raw) as? [String: Any],
              let collection = json["collection"] as? [[String: Any]] else { return [] }

        var tracks: [[String: Any]] = []
        for item in collection {
            let durMs = (item["duration"] as? Int) ?? 0
            if durMs < 90_000 { continue } // Full songs only (>90s)
            guard let idVal = item["id"] else { continue }
            let idStr = String(describing: idVal)
            let title = cleanHtml((item["title"] as? String) ?? "")
            if title.isEmpty { continue }
            let user = item["user"] as? [String: Any]
            let artist = cleanHtml((user?["username"] as? String) ?? "Artist")
            let media = item["media"] as? [String: Any]
            let transcodings = (media?["transcodings"] as? [[String: Any]]) ?? []
            let progressive = transcodings.first { (($0["format"] as? [String: Any])?["protocol"] as? String) == "progressive" }
            let hlsAac = transcodings.first {
                let fmt = $0["format"] as? [String: Any]
                return (fmt?["protocol"] as? String) == "hls" && ((fmt?["mime_type"] as? String) ?? "").contains("mp4")
            }
            guard let picked = progressive ?? hlsAac ?? transcodings.first,
                  let tUrl = picked["url"] as? String, !tUrl.isEmpty else { continue }

            let tEnc = tUrl.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? tUrl
            let playUrl = "/api/sc/play?t=\(tEnc)"
            var art = ((item["artwork_url"] as? String) ?? "")
                .replacingOccurrences(of: "-large", with: "-t500x500")
            if art.isEmpty {
                art = ((user?["avatar_url"] as? String) ?? "").replacingOccurrences(of: "-large", with: "-t500x500")
            }
            let durSec = max(90, durMs / 1000)
            tracks.append([
                "id": "sc_\(idStr)",
                "title": title,
                "artist": artist,
                "album": query,
                "artworkUri": art,
                "streamUrl": playUrl,
                "fallbackUrls": [] as [String],
                "durationSec": durSec,
                "durationStr": String(format: "%d:%02d", durSec / 60, durSec % 60),
                "playCount": (item["playback_count"] as? Int) ?? 1000,
                "isHls": progressive == nil
            ])
            if tracks.count >= limit { break }
        }
        return tracks
    }

    private func resolveSoundCloudStreamUrl(_ transcodingUrl: String) -> String {
        let cid = resolveSoundCloudClientId()
        guard !cid.isEmpty, !transcodingUrl.isEmpty else { return "" }
        let sep = transcodingUrl.contains("?") ? "&" : "?"
        let (st, _, raw) = fetchRemoteSync(urlStr: "\(transcodingUrl)\(sep)client_id=\(cid)", timeout: 7, ignoreCache: true)
        guard st == 200, let d = raw,
              let json = try? JSONSerialization.jsonObject(with: d) as? [String: Any],
              let finalUrl = json["url"] as? String else { return "" }
        return finalUrl
    }

    private func handleSoundCloudPlayRedirect(_ fd: Int32, transcodingUrl: String) {
        let resolved = resolveSoundCloudStreamUrl(transcodingUrl)
        if !resolved.isEmpty {
            sendResponse(fd, status: 302, contentType: "text/plain", body: Data(), extraHeaders: ["Location": resolved])
        } else {
            sendResponse(fd, status: 404, contentType: "text/plain", body: Data("Stream unavailable".utf8))
        }
    }

    private func handleSoundCloudResolveJson(_ fd: Int32, transcodingUrl: String) {
        let resolved = resolveSoundCloudStreamUrl(transcodingUrl)
        let body = (try? JSONSerialization.data(withJSONObject: ["url": resolved])) ?? Data("{\"url\":\"\"}".utf8)
        sendResponse(fd, status: 200, contentType: "application/json", body: body)
    }

    // =========================================================================
    // AUTHENTICITY SCORING & PARSING
    // =========================================================================
    private func isCompilationAlbum(_ albumName: String) -> Bool {
        let a = albumName.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
        let spam = ["best of", "all time", "world music", "greatest", "collection",
                    "top 10", "top 20", "top 25", "top 50", "top 100", "jukebox", "evergreen",
                    "superhit", "non stop", "non-stop", "valentine", "monsoon", "sadabahar",
                    "hits of", "ultimate love", "special", "india tour", "tour hits",
                    "unwind", "rewind", "essentials", "tribute", "most played", "chartbuster"]
        return spam.contains { a.contains($0) } || a.hasSuffix(" hits") || a.contains(" hits ")
    }

    private func trackAuthenticityScore(_ track: [String: Any], query: String) -> Int {
        let title = ((track["title"] as? String) ?? "").lowercased()
        let artist = ((track["artist"] as? String) ?? "").lowercased()
        let album = ((track["album"] as? String) ?? "").lowercased()
        let q = query.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
        let wantsRemix = q.contains("lofi") || q.contains("lo-fi") || q.contains("remix") || q.contains("slowed") || q.contains("mashup") || q.contains("instrumental") || q.contains("flute") || q.contains("unplugged") || q.contains("cover")
        var score = isCompilationAlbum(album) ? -75 : 40
        if !wantsRemix && (title.contains("lofi") || title.contains("lo-fi") || title.contains("slowed") || title.contains("reverb") || title.contains("mashup") || title.contains("karaoke") || title.contains("instrumental") || title.contains("flute") || title.contains("unplugged") || title.contains("cover")) {
            score -= 55
        }
        if let r = title.range(of: #"\(from\s*["']([^"'\)]+)"#, options: .regularExpression) {
            let matched = String(title[r]).replacingOccurrences(of: "(from", with: "")
                .trimmingCharacters(in: CharacterSet(charactersIn: " \"'()"))
            if matched.count >= 3 {
                if album.contains(matched) { score += 65 } else { score -= 65 }
            }
        }
        if album.contains("original motion picture") || (!album.isEmpty && (title == album || title.contains(album))) {
            score += 24
        }
        let img = (track["artworkUri"] as? String) ?? ""
        if img.contains("500x500") || img.contains("1000x1000") { score += 10 }
        let plays = (track["playCount"] as? Int) ?? 0
        if plays > 50000 { score += 16 }
        if ((track["id"] as? String) ?? "").hasPrefix("saavn_") { score += 20 }
        if !q.isEmpty {
            let cleanTitleKey = normTitleKey(title)
            let cleanQKey = normTitleKey(q)
            if !cleanQKey.isEmpty && cleanTitleKey == cleanQKey { score += 120 }
            else if title.contains(q) { score += 80 }
            if artist.contains(q) || album == q { score += 75 }
            else if !album.isEmpty && album.contains(q) { score += 55 }
            let words = q.split(separator: " ").filter { $0.count >= 2 }
            let hay = "\(title) \(artist) \(album)"
            let hits = words.filter { hay.contains($0) }.count
            score += hits * 12
        }
        return score
    }

    private func normTitleKey(_ t: String) -> String {
        var s = t.lowercased()
        if let r = s.range(of: "(from") { s = String(s[..<r.lowerBound]) }
        if let r = s.range(of: "[from") { s = String(s[..<r.lowerBound]) }
        return s.unicodeScalars.filter { CharacterSet.alphanumerics.contains($0) }.map { String($0) }.joined()
    }

    private func normalizeArtistToken(_ s: String) -> String {
        var cleaned = s.lowercased()
            .replacingOccurrences(of: "&", with: " ")
            .replacingOccurrences(of: " and ", with: " ")
            .replacingOccurrences(of: ".", with: "")
            .replacingOccurrences(of: "-", with: " ")
        cleaned = cleaned.replacingOccurrences(of: "\\([^)]*\\)", with: "", options: .regularExpression)
        cleaned = cleaned.components(separatedBy: CharacterSet.alphanumerics.inverted).filter { !$0.isEmpty }.joined(separator: " ")
        return cleaned
    }

    private func parseSaavnSongItem(_ item: [String: Any], preferredQuality: String = "320") -> [String: Any]? {
        let id = (item["id"] as? String) ?? ""
        let title = cleanHtml((item["title"] as? String) ?? (item["song"] as? String) ?? "")
        let more = item["more_info"] as? [String: Any]
        let encMedia = (more?["encrypted_media_url"] as? String) ?? (item["encrypted_media_url"] as? String) ?? ""
        let supports320 = !(((more?["320kbps"] as? String) ?? "true").lowercased() == "false")
        let desiredSuffix: String
        switch preferredQuality {
        case "96": desiredSuffix = "_96.mp4"
        case "160": desiredSuffix = "_160.mp4"
        default: desiredSuffix = supports320 ? "_320.mp4" : "_160.mp4"
        }
        let decryptedPrimary = decryptSaavnMediaUrl(encMedia, bitrateSuffix: desiredSuffix)
        if id.isEmpty || title.isEmpty || decryptedPrimary.isEmpty { return nil }

        let durVal = Int((more?["duration"] as? String) ?? (item["duration"] as? String) ?? "0") ?? 0
        if durVal > 0 && durVal < 60 { return nil }
        let lt = title.lowercased()
        if lt.contains("ringtone") || lt.contains("teaser") || lt.contains("promo") { return nil }

        let stream320 = supports320 ? decryptSaavnMediaUrl(encMedia, bitrateSuffix: "_320.mp4") : ""
        let stream160 = decryptSaavnMediaUrl(encMedia, bitrateSuffix: "_160.mp4")
        let stream96 = decryptSaavnMediaUrl(encMedia, bitrateSuffix: "_96.mp4")

        var artistStr = ""
        if let artistMap = more?["artistMap"] as? [String: Any],
           let primary = artistMap["primary_artists"] as? [[String: Any]] {
            artistStr = primary.compactMap { $0["name"] as? String }.map(cleanHtml).joined(separator: ", ")
        }
        if artistStr.isEmpty {
            artistStr = cleanHtml((more?["music"] as? String) ?? (item["subtitle"] as? String) ?? "Artist")
        }
        let albumName = cleanHtml((more?["album"] as? String) ?? (item["album"] as? String) ?? title)
        let rawImg = ((item["image"] as? String) ?? "")
            .replacingOccurrences(of: "http://", with: "https://")
            .replacingOccurrences(of: "-150x150", with: "-500x500")
            .replacingOccurrences(of: "_150x150", with: "_500x500")
            .replacingOccurrences(of: "-50x50", with: "-500x500")
            .replacingOccurrences(of: "_50x50", with: "_500x500")
            .replacingOccurrences(of: "150x150", with: "500x500")
            .replacingOccurrences(of: "50x50", with: "500x500")

        let safeDur = durVal > 0 ? durVal : 195
        let durStr = String(format: "%d:%02d", safeDur / 60, safeDur % 60)
        let plays = Int((item["play_count"] as? String) ?? (more?["play_count"] as? String) ?? "0") ?? 0

        return [
            "id": "saavn_\(id)",
            "title": title,
            "artist": artistStr,
            "album": albumName,
            "artworkUri": rawImg,
            "streamUrl": decryptedPrimary,
            "fallbackUrls": [stream320, stream160, stream96].filter { !$0.isEmpty && $0 != decryptedPrimary },
            "durationSec": safeDur,
            "durationStr": durStr,
            "playCount": plays
        ]
    }

    private func fetchSaavnPrimaryPage(query: String, limit: Int, page: Int, quality: String = "320") -> [[String: Any]] {
        let qEnc = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? query
        let apiUrl = "https://www.jiosaavn.com/api.php?__call=search.getResults&q=\(qEnc)&_format=json&_marker=0&api_version=4&ctx=android&n=\(min(limit, 40))&p=\(page)"
        let (status, _, data) = fetchRemoteSync(urlStr: apiUrl, timeout: 9)
        guard status == 200, let raw = data,
              let jsonObj = try? JSONSerialization.jsonObject(with: raw) as? [String: Any],
              let results = jsonObj["results"] as? [[String: Any]] else { return [] }
        return results.compactMap { parseSaavnSongItem($0, preferredQuality: quality) }
    }

    private func fetchSaavnAlbumsMetaAndTracks(query: String, maxAlbums: Int = 3, quality: String = "320") -> ([[String: Any]], [[String: Any]]) {
        let qEnc = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? query
        let albSearchUrl = "https://www.jiosaavn.com/api.php?__call=search.getAlbumResults&q=\(qEnc)&_format=json&_marker=0&api_version=4&ctx=android&n=5&p=1"
        let (st, _, data) = fetchRemoteSync(urlStr: albSearchUrl, timeout: 8)
        guard st == 200, let raw = data,
              let jsonObj = try? JSONSerialization.jsonObject(with: raw) as? [String: Any],
              let results = jsonObj["results"] as? [[String: Any]] else { return ([], []) }

        var albumsMeta: [[String: Any]] = []
        var tracksOut: [[String: Any]] = []

        let scored = results.sorted { a, b in
            let ta = cleanHtml((a["title"] as? String) ?? "").lowercased()
            let tb = cleanHtml((b["title"] as? String) ?? "").lowercased()
            let ql = query.lowercased()
            let sa = (ta == ql ? 100 : (ta.contains(ql) ? 50 : 0)) - (isCompilationAlbum(ta) ? 80 : 0)
            let sb = (tb == ql ? 100 : (tb.contains(ql) ? 50 : 0)) - (isCompilationAlbum(tb) ? 80 : 0)
            return sa > sb
        }

        for (idx, alb) in scored.prefix(4).enumerated() {
            guard let aid = alb["id"] as? String, !aid.isEmpty else { continue }
            let albTitle = cleanHtml((alb["title"] as? String) ?? "")
            if albTitle.isEmpty { continue }
            let more = alb["more_info"] as? [String: Any]
            let musicBy = cleanHtml((more?["music"] as? String) ?? (alb["subtitle"] as? String) ?? "")
            if musicBy == "-" && isCompilationAlbum(albTitle) { continue }
            let year = (alb["year"] as? String) ?? (more?["year"] as? String) ?? ""
            let art = ((alb["image"] as? String) ?? "")
                .replacingOccurrences(of: "http://", with: "https://")
                .replacingOccurrences(of: "150x150", with: "500x500")
                .replacingOccurrences(of: "50x50", with: "500x500")
            albumsMeta.append([
                "id": aid,
                "title": albTitle,
                "subtitle": musicBy.isEmpty ? "Original Soundtrack" : musicBy,
                "year": year,
                "artworkUri": art
            ])

            if idx < maxAlbums {
                let detailUrl = "https://www.jiosaavn.com/api.php?__call=content.getAlbumDetails&_format=json&_marker=0&api_version=4&ctx=android&albumid=\(aid)"
                let (ds, _, dData) = fetchRemoteSync(urlStr: detailUrl, timeout: 8)
                if ds == 200, let dr = dData,
                   let dJson = try? JSONSerialization.jsonObject(with: dr) as? [String: Any],
                   let list = dJson["list"] as? [[String: Any]] {
                    tracksOut.append(contentsOf: list.compactMap { parseSaavnSongItem($0, preferredQuality: quality) })
                }
            }
        }
        return (albumsMeta, tracksOut)
    }

    private func handleAlbumDetails(_ fd: Int32, albumId: String, title: String, quality: String) {
        var tracks: [[String: Any]] = []
        var albTitle = title
        var albArt = ""

        if !albumId.isEmpty {
            let detailUrl = "https://www.jiosaavn.com/api.php?__call=content.getAlbumDetails&_format=json&_marker=0&api_version=4&ctx=android&albumid=\(albumId)"
            let (ds, _, dData) = fetchRemoteSync(urlStr: detailUrl, timeout: 9)
            if ds == 200, let dr = dData,
               let dJson = try? JSONSerialization.jsonObject(with: dr) as? [String: Any] {
                if let t = dJson["title"] as? String, !t.isEmpty { albTitle = cleanHtml(t) }
                albArt = ((dJson["image"] as? String) ?? "")
                    .replacingOccurrences(of: "http://", with: "https://")
                    .replacingOccurrences(of: "150x150", with: "500x500")
                    .replacingOccurrences(of: "50x50", with: "500x500")
                if let list = dJson["list"] as? [[String: Any]] {
                    tracks = list.compactMap { parseSaavnSongItem($0, preferredQuality: quality) }
                }
            }
        }

        // Enrich masked/incomplete movie albums (like Blood Money where Sony hid Mustafa Zahid tracks)
        if !albTitle.isEmpty && tracks.count < 5 {
            let extraJio = fetchSaavnPrimaryPage(query: albTitle, limit: 15, page: 1, quality: quality)
                .filter { (($0["album"] as? String) ?? "").localizedCaseInsensitiveContains(albTitle) || (($0["title"] as? String) ?? "").localizedCaseInsensitiveContains(albTitle) }
            let extraSc = albTitle.localizedCaseInsensitiveContains("blood money") || albTitle.localizedCaseInsensitiveContains("awarapan") || tracks.count <= 2
                ? fetchSoundCloudTracks(query: "\(albTitle) full song", limit: 6) : []
            var seen = Set(tracks.map { normTitleKey(($0["title"] as? String) ?? "") })
            for x in (extraJio + extraSc) {
                let k = normTitleKey((x["title"] as? String) ?? "")
                if !k.isEmpty && !seen.contains(k) {
                    seen.insert(k)
                    var mut = x
                    if ((mut["artworkUri"] as? String) ?? "").isEmpty && !albArt.isEmpty { mut["artworkUri"] = albArt }
                    tracks.append(mut)
                }
            }
        }

        let payload: [String: Any] = ["id": albumId, "title": albTitle, "artworkUri": albArt, "tracks": tracks]
        let body = (try? JSONSerialization.data(withJSONObject: payload)) ?? Data("{\"tracks\":[]}".utf8)
        sendResponse(fd, status: 200, contentType: "application/json", body: body)
    }

    private func handleSaavnSearch(_ fd: Int32, query: String, limit: Int, quality: String = "320") {
        let rawClean = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !rawClean.isEmpty else {
            sendResponse(fd, status: 200, contentType: "application/json", body: Data("{\"tracks\":[],\"albums\":[]}".utf8))
            return
        }

        let romanQ = hasDevanagari(rawClean) ? transliterateDevanagari(rawClean) : rawClean
        let cleanQ = romanQ.isEmpty ? rawClean : romanQ
        let expanded = expandCuratedContext(rawClean)

        let group = DispatchGroup()
        let resLock = NSLock()
        var p1: [[String: Any]] = []
        var p2: [[String: Any]] = []
        var albTracks: [[String: Any]] = []
        var albumsMeta: [[String: Any]] = []
        var extraSongHits: [[String: Any]] = []
        var scHits: [[String: Any]] = []
        var lrcHints: [String] = []

        group.enter()
        workerQueue.async {
            let res = self.fetchSaavnPrimaryPage(query: cleanQ, limit: 35, page: 1, quality: quality)
            resLock.lock(); p1 = res; resLock.unlock()
            group.leave()
        }
        group.enter()
        workerQueue.async {
            let res = self.fetchSaavnPrimaryPage(query: cleanQ, limit: 30, page: 2, quality: quality)
            resLock.lock(); p2 = res; resLock.unlock()
            group.leave()
        }
        group.enter()
        workerQueue.async {
            let (am, at) = self.fetchSaavnAlbumsMetaAndTracks(query: cleanQ, maxAlbums: 3, quality: quality)
            resLock.lock(); albumsMeta.append(contentsOf: am); albTracks.append(contentsOf: at); resLock.unlock()
            group.leave()
        }

        for sq in expanded.songQueries.prefix(4) {
            group.enter()
            workerQueue.async {
                let res = self.fetchSaavnPrimaryPage(query: sq, limit: 12, page: 1, quality: quality)
                resLock.lock(); extraSongHits.append(contentsOf: res); resLock.unlock()
                group.leave()
            }
        }

        for mq in expanded.movieAlbums.prefix(4) {
            group.enter()
            workerQueue.async {
                let (am, at) = self.fetchSaavnAlbumsMetaAndTracks(query: mq, maxAlbums: 1, quality: quality)
                resLock.lock(); albumsMeta.append(contentsOf: am); extraSongHits.append(contentsOf: at.prefix(5)); resLock.unlock()
                group.leave()
            }
        }

        // Always query SoundCloud for curated gaps OR multi-word Bollywood/masked queries
        let scTargets = expanded.scQueries.isEmpty ? [cleanQ] : expanded.scQueries.prefix(2).map { $0 }
        for scQ in scTargets {
            group.enter()
            workerQueue.async {
                let sc = self.fetchSoundCloudTracks(query: scQ, limit: 4)
                resLock.lock(); scHits.append(contentsOf: sc); resLock.unlock()
                group.leave()
            }
        }

        // When user types a lyric line (>=3 words or Devanagari), look up LRCLIB too
        if hasDevanagari(rawClean) || cleanQ.split(separator: " ").count >= 3 {
            group.enter()
            workerQueue.async {
                let enc = cleanQ.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? cleanQ
                let (st, _, raw) = self.fetchRemoteSync(urlStr: "https://lrclib.net/api/search?q=\(enc)", timeout: 6)
                if st == 200, let d = raw, let arr = try? JSONSerialization.jsonObject(with: d) as? [[String: Any]] {
                    let hints = arr.prefix(3).compactMap { obj -> String? in
                        let t = (obj["trackName"] as? String) ?? ""
                        let a = (obj["artistName"] as? String) ?? ""
                        return t.isEmpty ? nil : "\(t) \(a)".trimmingCharacters(in: .whitespaces)
                    }
                    resLock.lock(); lrcHints = hints; resLock.unlock()
                }
                group.leave()
            }
        }

        _ = group.wait(timeout: .now() + 10)

        if !lrcHints.isEmpty && (p1.count < 8 || hasDevanagari(rawClean)) {
            let lg = DispatchGroup()
            for hint in lrcHints.prefix(2) {
                lg.enter()
                workerQueue.async {
                    let jio = self.fetchSaavnPrimaryPage(query: hint, limit: 4, page: 1, quality: quality)
                    let sc = self.fetchSoundCloudTracks(query: hint, limit: 2)
                    resLock.lock(); extraSongHits.append(contentsOf: jio + sc); resLock.unlock()
                    lg.leave()
                }
            }
            _ = lg.wait(timeout: .now() + 6)
        }

        // Merge & deduplicate while dropping Tamil 'Mustafa Mustafa' junk when user searched Mustafa Zahid
        let isMustafaZahid = cleanQ.lowercased().contains("mustafa zahid")
        let isKunalOrBlood = cleanQ.lowercased().contains("kunal") || cleanQ.lowercased().contains("amrita puri")
        var rawPool = p1 + albTracks + extraSongHits + p2 + scHits
        if isMustafaZahid || isKunalOrBlood {
            // Prioritize curated & SoundCloud authentic hits over JioSaavn Tamil false-positives
            rawPool = extraSongHits + scHits + albTracks + p1.filter {
                !((($0["title"] as? String) ?? "").lowercased().contains("mustafa mustafa")) &&
                !((($0["title"] as? String) ?? "").lowercased().contains("naat"))
            }
        }

        var bestByKey: [String: [String: Any]] = [:]
        var keyOrder: [String] = []
        for t in rawPool {
            let title = (t["title"] as? String) ?? ""
            let artistFirst = ((t["artist"] as? String) ?? "").components(separatedBy: ",").first?.trimmingCharacters(in: .whitespaces).lowercased() ?? ""
            let k = normTitleKey(title) + "|" + String(artistFirst.prefix(12))
            if let existing = bestByKey[k] {
                if trackAuthenticityScore(t, query: cleanQ) > trackAuthenticityScore(existing, query: cleanQ) {
                    bestByKey[k] = t
                }
            } else if !title.isEmpty {
                bestByKey[k] = t
                keyOrder.append(k)
            }
        }

        var merged = keyOrder.compactMap { bestByKey[$0] }
        if !isMustafaZahid && !isKunalOrBlood {
            merged.sort { trackAuthenticityScore($0, query: cleanQ) > trackAuthenticityScore($1, query: cleanQ) }
        }
        let capped = Array(merged.prefix(max(limit, 36)))

        var seenAlb = Set<String>()
        let uniqueAlbums = albumsMeta.filter { a in
            let aid = (a["id"] as? String) ?? ""
            return !aid.isEmpty && seenAlb.insert(aid).inserted
        }.prefix(10)

        let payload = (try? JSONSerialization.data(withJSONObject: [
            "tracks": capped,
            "albums": Array(uniqueAlbums)
        ])) ?? Data("{\"tracks\":[],\"albums\":[]}".utf8)
        sendResponse(fd, status: 200, contentType: "application/json", body: payload)
    }

    private func handleArtistCatalog(_ fd: Int32, name: String, quality: String = "320") {
        let cleanName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanName.isEmpty else {
            sendResponse(fd, status: 200, contentType: "application/json", body: Data("{\"portraitUri\":\"\",\"songs\":[]}".utf8))
            return
        }

        let targetNorm = normalizeArtistToken(cleanName)
        let targetTokens = targetNorm.split(separator: " ").filter { $0.count >= 2 }
        let expanded = expandCuratedContext(cleanName)

        var jioPortrait = ""
        var jioArtistId = ""
        var deezerPortrait = ""
        var artistSongs: [[String: Any]] = []

        let group = DispatchGroup()
        let lock = NSLock()

        group.enter()
        workerQueue.async {
            let enc = cleanName.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? cleanName
            let url = "https://www.jiosaavn.com/api.php?__call=search.getArtistResults&q=\(enc)&_format=json&_marker=0&api_version=4&ctx=android&n=10&p=1"
            let (st, _, data) = self.fetchRemoteSync(urlStr: url, timeout: 7)
            if st == 200, let raw = data,
               let json = try? JSONSerialization.jsonObject(with: raw) as? [String: Any],
               let results = json["results"] as? [[String: Any]] {
                for obj in results {
                    let candName = self.cleanHtml((obj["name"] as? String) ?? "")
                    let candNorm = self.normalizeArtistToken(candName)
                    if candName.caseInsensitiveCompare(cleanName) == .orderedSame || (!targetNorm.isEmpty && candNorm == targetNorm) {
                        jioArtistId = (obj["id"] as? String) ?? ""
                        let rawImg = ((obj["image"] as? String) ?? "")
                            .replacingOccurrences(of: "http://", with: "https://")
                            .replacingOccurrences(of: "_50x50", with: "_500x500")
                            .replacingOccurrences(of: "_150x150", with: "_500x500")
                            .replacingOccurrences(of: "50x50", with: "500x500")
                            .replacingOccurrences(of: "150x150", with: "500x500")
                        if rawImg.contains("/artists/") && !rawImg.contains("artist-default") {
                            lock.lock(); jioPortrait = rawImg; lock.unlock()
                        }
                        break
                    }
                }
            }
            group.leave()
        }

        group.enter()
        workerQueue.async {
            let enc = cleanName.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? cleanName
            let url = "https://api.deezer.com/search/artist?q=\(enc)&limit=5"
            let (st, _, data) = self.fetchRemoteSync(urlStr: url, timeout: 7)
            if st == 200, let raw = data,
               let json = try? JSONSerialization.jsonObject(with: raw) as? [String: Any],
               let items = json["data"] as? [[String: Any]] {
                for item in items {
                    let candName = (item["name"] as? String) ?? ""
                    let candNorm = self.normalizeArtistToken(candName)
                    let strict = (candNorm == targetNorm) ||
                        (targetTokens.count >= 2 && targetTokens.allSatisfy { candNorm.contains($0) } && candNorm.count <= targetNorm.count + 8)
                    if !strict { continue }
                    let pic = ((item["picture_xl"] as? String) ?? (item["picture_big"] as? String) ?? "")
                        .replacingOccurrences(of: "http://", with: "https://")
                    if !pic.isEmpty && !pic.contains("artist//") && !pic.contains("/artist/000") {
                        lock.lock(); deezerPortrait = pic; lock.unlock()
                        break
                    }
                }
            }
            group.leave()
        }

        group.enter()
        workerQueue.async {
            let direct = self.fetchSaavnPrimaryPage(query: cleanName, limit: 35, page: 1, quality: quality)
                .filter { ($0["artist"] as? String ?? "").localizedCaseInsensitiveContains(cleanName) || self.normalizeArtistToken($0["artist"] as? String ?? "").contains(targetNorm) }
            lock.lock(); artistSongs.append(contentsOf: direct); lock.unlock()
            group.leave()
        }

        for sq in expanded.songQueries.prefix(4) {
            group.enter()
            workerQueue.async {
                let res = self.fetchSaavnPrimaryPage(query: sq, limit: 10, page: 1, quality: quality)
                lock.lock(); artistSongs.append(contentsOf: res); lock.unlock()
                group.leave()
            }
        }
        for scq in expanded.scQueries.prefix(2) {
            group.enter()
            workerQueue.async {
                let res = self.fetchSoundCloudTracks(query: scq, limit: 4)
                lock.lock(); artistSongs.append(contentsOf: res); lock.unlock()
                group.leave()
            }
        }

        _ = group.wait(timeout: .now() + 9)

        if !jioArtistId.isEmpty {
            let pageUrl = "https://www.jiosaavn.com/api.php?__call=artist.getArtistPageDetails&artistId=\(jioArtistId)&n_song=50&n_album=10&page=0&_format=json&_marker=0&api_version=4&ctx=web6dot0"
            let (st, _, d) = fetchRemoteSync(urlStr: pageUrl, timeout: 7)
            if st == 200, let raw = d,
               let json = try? JSONSerialization.jsonObject(with: raw) as? [String: Any] {
                if jioPortrait.isEmpty {
                    let img = ((json["image"] as? String) ?? "")
                        .replacingOccurrences(of: "http://", with: "https://")
                        .replacingOccurrences(of: "150x150", with: "500x500")
                        .replacingOccurrences(of: "50x50", with: "500x500")
                    if img.contains("/artists/") && !img.contains("artist-default") { jioPortrait = img }
                }
                if let topArr = json["topSongs"] as? [[String: Any]] {
                    let parsed = topArr.compactMap { parseSaavnSongItem($0, preferredQuality: quality) }
                    artistSongs = parsed + artistSongs
                }
            }
        }

        var bestByKey: [String: [String: Any]] = [:]
        var keys: [String] = []
        for s in artistSongs {
            let k = normTitleKey((s["title"] as? String) ?? "")
            if let ex = bestByKey[k] {
                if trackAuthenticityScore(s, query: cleanName) > trackAuthenticityScore(ex, query: cleanName) {
                    bestByKey[k] = s
                }
            } else if !k.isEmpty {
                bestByKey[k] = s
                keys.append(k)
            }
        }
        let uniqueSongs = keys.compactMap { bestByKey[$0] }
        let finalPortrait = !jioPortrait.isEmpty ? jioPortrait : (!deezerPortrait.isEmpty ? deezerPortrait : ((uniqueSongs.first?["artworkUri"] as? String) ?? ""))

        let payload: [String: Any] = [
            "name": cleanName,
            "portraitUri": finalPortrait,
            "songs": Array(uniqueSongs.prefix(40))
        ]
        let body = (try? JSONSerialization.data(withJSONObject: payload)) ?? Data("{}".utf8)
        sendResponse(fd, status: 200, contentType: "application/json", body: body)
    }

    private func handleItunesSearch(_ fd: Int32, term: String, limit: Int) {
        let enc = term.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? term
        let (_, _, data) = fetchRemoteSync(urlStr: "https://itunes.apple.com/search?term=\(enc)&country=IN&entity=song&limit=\(limit)", timeout: 8)
        sendResponse(fd, status: 200, contentType: "application/json", body: data ?? Data("{\"results\":[]}".utf8))
    }

    private func handleLyricsLookup(_ fd: Int32, track: String, artist: String) {
        let tEnc = track.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? track
        let aEnc = artist.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? artist
        let directUrl = "https://lrclib.net/api/get?track_name=\(tEnc)&artist_name=\(aEnc)"
        let (st, _, data) = fetchRemoteSync(urlStr: directUrl, timeout: 7)
        if st == 200, let d = data {
            sendResponse(fd, status: 200, contentType: "application/json", body: d)
            return
        }
        let searchEnc = "\(track) \(artist)".addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? track
        let (s2, _, d2) = fetchRemoteSync(urlStr: "https://lrclib.net/api/search?q=\(searchEnc)", timeout: 7)
        if s2 == 200, let raw = d2,
           let arr = try? JSONSerialization.jsonObject(with: raw) as? [[String: Any]],
           let first = arr.first,
           let out = try? JSONSerialization.data(withJSONObject: first) {
            sendResponse(fd, status: 200, contentType: "application/json", body: out)
            return
        }
        sendResponse(fd, status: 200, contentType: "application/json", body: Data("{}".utf8))
    }

    private func handleLyricsSearch(_ fd: Int32, query: String) {
        let clean = hasDevanagari(query) ? transliterateDevanagari(query) : query
        let enc = clean.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? clean
        let (st, _, data) = fetchRemoteSync(urlStr: "https://lrclib.net/api/search?q=\(enc)", timeout: 7)
        if st == 200, let d = data {
            sendResponse(fd, status: 200, contentType: "application/json", body: d)
            return
        }
        sendResponse(fd, status: 200, contentType: "application/json", body: Data("[]".utf8))
    }

    private func handleStreamProxy(_ fd: Int32, targetUrlStr: String, rangeHeader: String?) {
        guard !targetUrlStr.isEmpty, let url = URL(string: targetUrlStr) else {
            sendResponse(fd, status: 400, contentType: "text/plain", body: Data())
            return
        }
        var req = URLRequest(url: url, timeoutInterval: 20)
        req.setValue("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36", forHTTPHeaderField: "User-Agent")
        if let r = rangeHeader, !r.isEmpty {
            req.setValue(r, forHTTPHeaderField: "Range")
        }

        let handler = StreamRelayHandler(clientFd: fd)
        let cfg = URLSessionConfiguration.ephemeral
        cfg.timeoutIntervalForRequest = 12
        cfg.timeoutIntervalForResource = 90
        let streamSession = URLSession(configuration: cfg, delegate: handler, delegateQueue: nil)
        let task = streamSession.dataTask(with: req)
        task.resume()
        handler.waitForCompletion(timeoutSeconds: 90.0)
        streamSession.finishTasksAndInvalidate()
    }

    private func decryptSaavnMediaUrl(_ encrypted: String, bitrateSuffix: String = "_320.mp4") -> String {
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
            .replacingOccurrences(of: "_96_p.mp4", with: bitrateSuffix)
            .replacingOccurrences(of: "_160_p.mp4", with: bitrateSuffix)
            .replacingOccurrences(of: "_320_p.mp4", with: bitrateSuffix)
            .replacingOccurrences(of: "_96.mp4", with: bitrateSuffix)
            .replacingOccurrences(of: "_160.mp4", with: bitrateSuffix)
            .replacingOccurrences(of: "_320.mp4", with: bitrateSuffix)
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

final class SwarixAppDelegate: NSObject, NSApplicationDelegate, WKUIDelegate, WKNavigationDelegate, WKScriptMessageHandler {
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
        cfg.applicationNameForUserAgent = "SwarixMac/3.17"
        cfg.userContentController.add(self, name: "swarixWin")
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
        // Keep false so sliders, scrollbars & clicks inside WKWebView are never hijacked
        window.isMovableByWindowBackground = false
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

    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let body = message.body as? [String: Any],
              let action = body["action"] as? String else { return }
        DispatchQueue.main.async { [weak self] in
            guard let win = self?.window else { return }
            switch action {
            case "drag":
                if let ev = NSApp.currentEvent { win.performDrag(with: ev) }
            case "minimize":
                win.performMiniaturize(nil)
            case "zoom":
                win.performZoom(nil)
            case "fullscreen":
                win.toggleFullScreen(nil)
            case "close":
                win.performClose(nil)
            default:
                break
            }
        }
    }

    func applicationShouldHandleReopen(_ sender: NSApplication, hasVisibleWindows flag: Bool) -> Bool {
        if !flag { window?.makeKeyAndOrderFront(nil) }
        return true
    }

    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool {
        return false
    }

    func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        if let url = navigationAction.request.url,
           navigationAction.navigationType == .linkActivated,
           let host = url.host,
           host != "127.0.0.1" && host != "localhost" {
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
        appMenu.addItem(withTitle: "Settings...", action: #selector(openSettingsAction), keyEquivalent: ",")
        appMenu.addItem(withTitle: "Check for Updates...", action: #selector(checkUpdatesAction), keyEquivalent: "u")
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

    @objc private func openSettingsAction() { webView.evaluateJavaScript("switchView('settings')", completionHandler: nil) }
    @objc private func checkUpdatesAction() { webView.evaluateJavaScript("switchView('settings'); checkDesktopUpdate(false)", completionHandler: nil) }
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
