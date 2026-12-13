import Foundation

/// 古文岛 (guwendao.net) iOS 实时直连解析客户端 + WebDAV 同步
final class GuwendaoClient {
    static let shared = GuwendaoClient()

    private func fetchHTML(_ urlString: String) async -> String {
        guard let url = URL(string: urlString) else { return "" }
        var req = URLRequest(url: url, timeoutInterval: 14)
        req.setValue("Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15", forHTTPHeaderField: "User-Agent")
        guard let (data, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse, http.statusCode == 200,
              let str = String(data: data, encoding: .utf8) else { return "" }
        return str
    }

    private func firstMatch(_ pattern: String, in text: String, group: Int = 1) -> String {
        guard let regex = try? NSRegularExpression(pattern: pattern, options: [.dotMatchesLineSeparators, .caseInsensitive]) else { return "" }
        let ns = text as NSString
        guard let m = regex.firstMatch(in: text, range: NSRange(location: 0, length: ns.length)),
              m.numberOfRanges > group, m.range(at: group).location != NSNotFound else { return "" }
        return ns.substring(with: m.range(at: group))
    }

    private func allMatches(_ pattern: String, in text: String) -> [[String]] {
        guard let regex = try? NSRegularExpression(pattern: pattern, options: [.dotMatchesLineSeparators, .caseInsensitive]) else { return [] }
        let ns = text as NSString
        return regex.matches(in: text, range: NSRange(location: 0, length: ns.length)).map { m in
            (0..<m.numberOfRanges).map { i in
                m.range(at: i).location == NSNotFound ? "" : ns.substring(with: m.range(at: i))
            }
        }
    }

    private func stripTags(_ html: String) -> String {
        if html.isEmpty { return "" }
        var s = html.replacingOccurrences(of: "<br\\s*/?>", with: "\n", options: [.regularExpression, .caseInsensitive])
        s = s.replacingOccurrences(of: "</p\\s*>", with: "\n", options: [.regularExpression, .caseInsensitive])
        s = s.replacingOccurrences(of: "<[^>]+>", with: "", options: .regularExpression)
        s = s.replacingOccurrences(of: "&nbsp;", with: " ")
            .replacingOccurrences(of: "&ldquo;", with: "“")
            .replacingOccurrences(of: "&rdquo;", with: "”")
            .replacingOccurrences(of: "&mdash;", with: "—")
            .replacingOccurrences(of: "&middot;", with: "·")
            .replacingOccurrences(of: "\u{3000}", with: " ")
        return s.components(separatedBy: .newlines)
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
            .joined(separator: "\n")
    }

    func fetchRecommendationsWithArt(page: Int = 1) async -> ([Poem], [FeedIllustration]) {
        let html = await fetchHTML("https://www.guwendao.net/default_\(page).aspx")
        let poems = parsePoemList(from: html)
        let blocks = html.components(separatedBy: "<div class=\"contImg\">").dropFirst()
        var arts: [FeedIllustration] = []
        for b in blocks {
            let imgUrl = firstMatch("src=\"([^\"]*mingjuImg[^\"]*)\"", in: b)
            guard !imgUrl.isEmpty else { continue }
            let info = stripTags(firstMatch("<div class=\"info\">(.*?)</div>", in: b))
            let cap = stripTags(firstMatch("<div class=\"jucount\">(.*?)</div>", in: b))
            let source = stripTags(firstMatch("<div class=\"sourceimg\">(.*?)</div>", in: b))
            let pid = firstMatch("shiwenv_([a-zA-Z0-9]+)\\.aspx", in: b)
            arts.append(FeedIllustration(imageUrl: imgUrl, info: info, caption: cap, source: source, poemId: pid))
        }
        return (poems, arts)
    }

    func fetchRecommendations(page: Int = 1) async -> [Poem] {
        return await fetchRecommendationsWithArt(page: page).0
    }

    func searchOnlinePoems(_ query: String) async -> [Poem] {
        guard let encoded = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) else { return [] }
        let html = await fetchHTML("https://www.guwendao.net/search.aspx?value=\(encoded)")
        return parsePoemList(from: html)
    }

    private func parsePoemList(from html: String) -> [Poem] {
        let blocks = html.components(separatedBy: "<div class=\"sons\">").dropFirst()
        var out: [Poem] = []
        for b in blocks {
            let pid = firstMatch("/shiwenv_([a-zA-Z0-9]+)\\.aspx", in: b)
            guard !pid.isEmpty else { continue }
            let title = stripTags(firstMatch("href=\"/shiwenv_\(pid)\\.aspx\"[^>]*>(.*?)</a>", in: b))
            let srcHtml = firstMatch("<p class=\"source\">(.*?)</p>", in: b)
            let srcLinks = allMatches("<a[^>]*>(.*?)</a>", in: srcHtml).map { stripTags($0[1]) }
            let author = srcLinks.first ?? ""
            let dynasty = (srcLinks.count > 1 ? srcLinks[1] : "").trimmingCharacters(in: CharacterSet(charactersIn: "〔〕[] "))
            let avatarUrl = firstMatch("<p class=\"source\">.*?<img[^>]*src=\"([^\"]*authorImg[^\"]*)\"", in: b)
            let content = stripTags(firstMatch("<div class=\"contson\"[^>]*>(.*?)</div>", in: b))
            let tagLinks = allMatches("<div class=\"tag\">(.*?)</div>", in: b).first?[1] ?? ""
            let tags = allMatches("<a[^>]*>(.*?)</a>", in: tagLinks).map { stripTags($0[1]) }.joined(separator: "  ")
            if !title.isEmpty && !content.isEmpty {
                out.append(Poem(id: pid, title: title, author: author, dynasty: dynasty, content: content, tags: tags, avatarUrl: avatarUrl))
            }
        }
        return out
    }

    func fetchPoemDetail(id: String) async -> Poem? {
        let html = await fetchHTML("https://www.guwendao.net/shiwenv_\(id).aspx")
        guard !html.isEmpty else { return nil }
        let mainBlock = firstMatch("<div id=\"zhengwen[^\"]*\">(.*?)<div class=\"tool\">", in: html)
        let title = stripTags(firstMatch("<h1[^>]*>(.*?)</h1>", in: mainBlock.isEmpty ? html : mainBlock))
        guard !title.isEmpty else { return nil }

        let srcHtml = firstMatch("<p class=\"source\">(.*?)</p>", in: mainBlock.isEmpty ? html : mainBlock)
        let srcLinks = allMatches("<a[^>]*>(.*?)</a>", in: srcHtml).map { stripTags($0[1]) }
        let author = srcLinks.first ?? ""
        let dynasty = (srcLinks.count > 1 ? srcLinks[1] : "").trimmingCharacters(in: CharacterSet(charactersIn: "〔〕[] "))
        let content = stripTags(firstMatch("<div class=\"contson\"[^>]*>(.*?)</div>", in: mainBlock.isEmpty ? html : mainBlock))

        let fyBlock = firstMatch("<div id=\"fanyiquan\\d+\"[^>]*>(.*?)</div>\\s*</div>", in: html)
        let translation = stripTags(firstMatch("<strong>译文</strong>(.*?)(?:<strong>注释</strong>|$)", in: fyBlock))
        let annotation = stripTags(firstMatch("<strong>注释</strong>(.*?)(?:参考资料|收起|$)", in: fyBlock))
        let background = stripTags(firstMatch("<h2><span[^>]*>创作背景</span></h2>.*?</div>(.*?)</div>\\s*</div>", in: html))
        let appreciation = stripTags(firstMatch("<div id=\"shangxiquan\\d+\"[^>]*>(.*?)<div style=\"text-align:center", in: html))

        let mp3s = allMatches("(https://[^\"']+\\.mp3)", in: html).map { $0[1] }
        let audioUrl = mp3s.first(where: { $0.contains("/song/shiwen/") }) ?? ""
        let appAudioUrl = mp3s.first(where: { $0.contains("/song/shangxi/") || $0.contains("/song/fanyi/") }) ?? ""

        let pinyinJson = content.count <= 450 ? await fetchPinyinJson(id: id) : ""
        return Poem(
            id: id, title: title, author: author, dynasty: dynasty, content: content,
            pinyinJson: pinyinJson, translation: translation, annotation: annotation,
            appreciation: appreciation, background: background,
            audioUrl: audioUrl, appreciationAudioUrl: appAudioUrl, isFullFetched: true
        )
    }

    private func fetchPinyinJson(id: String) async -> String {
        let raw = await fetchHTML("https://www.guwendao.net/nocdn/ajaxshiwenDetailCont.aspx?id=\(id)&value=yin")
        let body = firstMatch("<div class=\"pinyinContson\">(.*?)</div>", in: raw)
        guard !body.isEmpty else { return "" }
        let segs = body.components(separatedBy: "<br")
        var lines: [[[String: String]]] = []
        for seg in segs {
            let pairs = allMatches("<span class=\"pinyin\">(.*?)</span><span class=\"hanzi\"[^>]*>(.*?)</span>", in: seg)
            if !pairs.isEmpty {
                lines.append(pairs.map { ["p": stripTags($0[1]), "h": stripTags($0[2])] })
            }
        }
        guard !lines.isEmpty,
              let data = try? JSONSerialization.data(withJSONObject: lines),
              let str = String(data: data, encoding: .utf8) else { return "" }
        return str
    }

    func fetchBookToc(bookId: String) async -> (String, [BookChapter]) {
        let html = await fetchHTML("https://www.guwendao.net/guwen/book_\(bookId).aspx")
        let intro = stripTags(firstMatch("<div class=\"cont\">.*?<p[^>]*>(.*?)</p>", in: html))
        let links = allMatches("href=\"/guwen/bookv_([a-zA-Z0-9]+)\\.aspx\"[^>]*>(.*?)</a>", in: html)
        let chapters = links.enumerated().map { idx, m in
            BookChapter(id: m[1], bookId: bookId, title: stripTags(m[2]), sortOrder: idx + 1)
        }
        return (intro, chapters)
    }

    func fetchBookChapter(bookId: String, chapter: BookChapter) async -> BookChapter {
        let html = await fetchHTML("https://www.guwendao.net/guwen/bookv_\(chapter.id).aspx")
        let content = stripTags(firstMatch("<div class=\"contson\"[^>]*>(.*?)</div>", in: html))
        let trans = stripTags(firstMatch("<div class=\"shisoncont\"[^>]*>(.*?)</div>", in: html))
        let audio = firstMatch("(https://[^\"']+\\.mp3)", in: html)
        var copy = chapter
        copy.content = content
        copy.translation = trans
        copy.audioUrl = audio
        copy.isFullFetched = !content.isEmpty
        return copy
    }

    func fetchAuthorDetail(id: String) async -> (String, String)? {
        let html = await fetchHTML("https://www.guwendao.net/authorv_\(id).aspx")
        guard !html.isEmpty else { return nil }
        let bio = stripTags(firstMatch("<div class=\"cont\">.*?<p[^>]*>(.*?)</p>", in: html))
        let avatar = firstMatch("(https://defaultziyuan\\.gushiwen\\.cn/authorImg300/[^\"']+)", in: html)
        return (bio, avatar)
    }

    func fetchZici(_ term: String) async -> Zici? {
        guard let encoded = term.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) else { return nil }
        let html = await fetchHTML("https://www.guwendao.net/zici/search.aspx?value=\(encoded)")
        guard !html.isEmpty else { return nil }
        let pinyin = stripTags(firstMatch("class=\"[^\"]*pinyin[^\"]*\"[^>]*>(.*?)</", in: html))
        let blocks = allMatches("<div class=\"block-content\"[^>]*>(.*?)</div>", in: html).prefix(3).map { stripTags($0[1]) }
        let def = blocks.filter { !$0.isEmpty }.joined(separator: "\n\n")
        return def.isEmpty ? nil : Zici(term: term, pinyin: pinyin, definition: String(def.prefix(1500)))
    }

    // MARK: - WebDAV 同步（兼容威联通 QNAP NAS / 坚果云）

    private func normalizedDavURL(_ base: String) -> URL? {
        let trimmed = base.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        let full = trimmed.hasSuffix(".json") ? trimmed : "\(trimmed)/manjuan_sync.json"
        return URL(string: full)
    }

    func uploadWebDav(baseUrl: String, user: String, pass: String, json: String) async -> String {
        guard let url = normalizedDavURL(baseUrl) else { return "WebDAV 地址格式无效" }
        var req = URLRequest(url: url, timeoutInterval: 15)
        req.httpMethod = "PUT"
        req.httpBody = json.data(using: .utf8)
        req.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
        if !user.isEmpty, let auth = "\(user):\(pass)".data(using: .utf8)?.base64EncodedString() {
            req.setValue("Basic \(auth)", forHTTPHeaderField: "Authorization")
        }
        guard let (_, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse else { return "WebDAV 连接失败" }
        return (200...204).contains(http.statusCode) ? "已上传同步至 WebDAV" : "WebDAV 上传失败 (HTTP \(http.statusCode))"
    }

    func downloadWebDav(baseUrl: String, user: String, pass: String) async -> Result<String, Error> {
        guard let url = normalizedDavURL(baseUrl) else {
            return .failure(NSError(domain: "ManJuan", code: -1, userInfo: [NSLocalizedDescriptionKey: "WebDAV 地址无效"]))
        }
        var req = URLRequest(url: url, timeoutInterval: 15)
        req.httpMethod = "GET"
        if !user.isEmpty, let auth = "\(user):\(pass)".data(using: .utf8)?.base64EncodedString() {
            req.setValue("Basic \(auth)", forHTTPHeaderField: "Authorization")
        }
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            guard code == 200, let str = String(data: data, encoding: .utf8) else {
                return .failure(NSError(domain: "ManJuan", code: code, userInfo: [NSLocalizedDescriptionKey: "拉取失败 (HTTP \(code))"]))
            }
            return .success(str)
        } catch {
            return .failure(error)
        }
    }

    func checkLatestVersion(repoSlug: String) async -> String {
        guard let url = URL(string: "https://github.com/\(repoSlug)/releases/latest") else { return "检查失败" }
        var req = URLRequest(url: url, timeoutInterval: 10)
        req.httpMethod = "HEAD"
        guard let (_, resp) = try? await URLSession.shared.data(for: req),
              let finalURL = resp.url?.absoluteString else { return "网络请求失败" }
        if let range = finalURL.range(of: "/tag/") {
            return String(finalURL[range.upperBound...])
        }
        return "已是最新版本"
    }
}
