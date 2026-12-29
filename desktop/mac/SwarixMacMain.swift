import Cocoa
import WebKit
import CommonCrypto

// ============================================================================
// Swarix Native macOS Desktop Player (WKWebView + Streaming Chunked Proxy)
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

    init(desktopDir: URL) {
        self.desktopDir = desktopDir
        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 10
        cfg.timeoutIntervalForResource = 45
        cfg.httpMaximumConnectionsPerHost = 12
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
            sendResponse(fd, status: 200, contentType: "application/json", body: Data("{\"ok\":true}".utf8))
        case "/api/saavn":
            handleSaavnSearch(fd, query: queryDict["q"] ?? "", limit: Int(queryDict["limit"] ?? "35") ?? 35)
        case "/api/artist":
            handleArtistCatalog(fd, name: queryDict["name"] ?? "")
        case "/api/itunes":
            handleItunesSearch(fd, term: queryDict["term"] ?? "", limit: Int(queryDict["limit"] ?? "18") ?? 18)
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

    private func fetchRemoteSync(urlStr: String, range: String? = nil, timeout: Double = 10) -> (Int, HTTPURLResponse?, Data?) {
        guard let url = URL(string: urlStr) else { return (400, nil, nil) }
        var req = URLRequest(url: url, timeoutInterval: timeout)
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

        _ = sem.wait(timeout: .now() + timeout)
        return (status, httpResp, outData)
    }

    // Authenticity ranking: prefers official film/album OST cover over compilation spam ("Best Of", "World Music Day", "Collection")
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
        if !q.isEmpty {
            let cleanTitleKey = normTitleKey(title)
            let cleanQKey = normTitleKey(q)
            if !cleanQKey.isEmpty && cleanTitleKey == cleanQKey { score += 120 }
            else if title.contains(q) { score += 80 }
            if artist.contains(q) || album == q { score += 45 }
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

    private func parseSaavnSongItem(_ item: [String: Any]) -> [String: Any]? {
        let id = (item["id"] as? String) ?? ""
        let title = cleanHtml((item["title"] as? String) ?? (item["song"] as? String) ?? "")
        let more = item["more_info"] as? [String: Any]
        let encMedia = (more?["encrypted_media_url"] as? String) ?? (item["encrypted_media_url"] as? String) ?? ""
        let supports320 = !(((more?["320kbps"] as? String) ?? "true").lowercased() == "false")
        let decryptedPrimary = decryptSaavnMediaUrl(encMedia, bitrateSuffix: supports320 ? "_320.mp4" : "_160.mp4")
        if id.isEmpty || title.isEmpty || decryptedPrimary.isEmpty { return nil }

        let durVal = Int((more?["duration"] as? String) ?? (item["duration"] as? String) ?? "0") ?? 0
        if durVal > 0 && durVal < 60 { return nil }
        let lt = title.lowercased()
        if lt.contains("ringtone") || lt.contains("teaser") || lt.contains("promo") { return nil }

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
            "fallbackUrls": [stream160, stream96].filter { !$0.isEmpty && $0 != decryptedPrimary },
            "durationSec": safeDur,
            "durationStr": durStr,
            "playCount": plays
        ]
    }

    private func fetchSaavnPrimaryPage(query: String, limit: Int, page: Int) -> [[String: Any]] {
        let qEnc = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? query
        let apiUrl = "https://www.jiosaavn.com/api.php?__call=search.getResults&q=\(qEnc)&_format=json&_marker=0&api_version=4&ctx=android&n=\(min(limit, 40))&p=\(page)"
        let (status, _, data) = fetchRemoteSync(urlStr: apiUrl, timeout: 9)
        guard status == 200, let raw = data,
              let jsonObj = try? JSONSerialization.jsonObject(with: raw) as? [String: Any],
              let results = jsonObj["results"] as? [[String: Any]] else { return [] }
        return results.compactMap { parseSaavnSongItem($0) }
    }

    private func fetchSaavnAlbumSongs(query: String) -> [[String: Any]] {
        let qEnc = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? query
        let albSearchUrl = "https://www.jiosaavn.com/api.php?__call=search.getAlbumResults&q=\(qEnc)&_format=json&_marker=0&api_version=4&ctx=android&n=3&p=1"
        let (st, _, data) = fetchRemoteSync(urlStr: albSearchUrl, timeout: 8)
        guard st == 200, let raw = data,
              let jsonObj = try? JSONSerialization.jsonObject(with: raw) as? [String: Any],
              let results = jsonObj["results"] as? [[String: Any]] else { return [] }
        var out: [[String: Any]] = []
        for alb in results.prefix(2) {
            guard let aid = alb["id"] as? String, !aid.isEmpty else { continue }
            let detailUrl = "https://www.jiosaavn.com/api.php?__call=content.getAlbumDetails&_format=json&_marker=0&api_version=4&ctx=android&albumid=\(aid)"
            let (ds, _, dData) = fetchRemoteSync(urlStr: detailUrl, timeout: 8)
            if ds == 200, let dr = dData,
               let dJson = try? JSONSerialization.jsonObject(with: dr) as? [String: Any],
               let list = dJson["list"] as? [[String: Any]] {
                out.append(contentsOf: list.compactMap { parseSaavnSongItem($0) })
            }
        }
        return out
    }

    private func handleSaavnSearch(_ fd: Int32, query: String, limit: Int) {
        let cleanQ = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanQ.isEmpty else {
            sendResponse(fd, status: 200, contentType: "application/json", body: Data("{\"tracks\":[]}".utf8))
            return
        }

        let group = DispatchGroup()
        var p1: [[String: Any]] = []
        var p2: [[String: Any]] = []
        var albTracks: [[String: Any]] = []

        group.enter()
        workerQueue.async { p1 = self.fetchSaavnPrimaryPage(query: cleanQ, limit: 35, page: 1); group.leave() }
        group.enter()
        workerQueue.async { p2 = self.fetchSaavnPrimaryPage(query: cleanQ, limit: 30, page: 2); group.leave() }
        group.enter()
        workerQueue.async { albTracks = self.fetchSaavnAlbumSongs(query: cleanQ); group.leave() }
        _ = group.wait(timeout: .now() + 10)

        // Deduplicate preserving authentic soundtrack / movie cover over generic compilations
        var bestByKey: [String: [String: Any]] = [:]
        var keyOrder: [String] = []
        for t in (p1 + p2 + albTracks) {
            let title = (t["title"] as? String) ?? ""
            let artistFirst = ((t["artist"] as? String) ?? "").components(separatedBy: ",").first?.trimmingCharacters(in: .whitespaces).lowercased() ?? ""
            let k = normTitleKey(title) + "|" + String(artistFirst.prefix(12))
            if let existing = bestByKey[k] {
                if trackAuthenticityScore(t, query: cleanQ) > trackAuthenticityScore(existing, query: cleanQ) {
                    bestByKey[k] = t
                }
            } else {
                bestByKey[k] = t
                keyOrder.append(k)
            }
        }

        var merged = keyOrder.compactMap { bestByKey[$0] }
        merged.sort { trackAuthenticityScore($0, query: cleanQ) > trackAuthenticityScore($1, query: cleanQ) }
        let capped = Array(merged.prefix(max(limit, 30)))

        let payload = (try? JSONSerialization.data(withJSONObject: ["tracks": capped])) ?? Data("{\"tracks\":[]}".utf8)
        sendResponse(fd, status: 200, contentType: "application/json", body: payload)
    }

    private func handleArtistCatalog(_ fd: Int32, name: String) {
        let cleanName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanName.isEmpty else {
            sendResponse(fd, status: 200, contentType: "application/json", body: Data("{\"portraitUri\":\"\",\"songs\":[]}".utf8))
            return
        }

        let targetNorm = normalizeArtistToken(cleanName)
        let targetTokens = targetNorm.split(separator: " ").filter { $0.count >= 2 }

        var jioPortrait = ""
        var jioArtistId = ""
        var deezerPortrait = ""
        var artistSongs: [[String: Any]] = []

        let group = DispatchGroup()

        group.enter()
        workerQueue.async {
            let qEnc = cleanName.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? cleanName
            let url = "https://www.jiosaavn.com/api.php?__call=search.getArtistResults&q=\(qEnc)&_format=json&_marker=0&api_version=4&ctx=android&n=10&p=1"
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
                            jioPortrait = rawImg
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
                        deezerPortrait = pic
                        break
                    }
                }
            }
            group.leave()
        }

        group.enter()
        workerQueue.async {
            artistSongs = self.fetchSaavnPrimaryPage(query: cleanName, limit: 35, page: 1)
                .filter { ($0["artist"] as? String ?? "").localizedCaseInsensitiveContains(cleanName) || self.normalizeArtistToken($0["artist"] as? String ?? "").contains(targetNorm) }
            group.leave()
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
                    let parsed = topArr.compactMap { parseSaavnSongItem($0) }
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
        cfg.applicationNameForUserAgent = "SwarixMac/3.16"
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
        // CRITICAL: keep false so sliders, scrollbars & clicks inside WKWebView are never hijacked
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
