import Foundation
import SQLite3

/// 漫卷 iOS 原生 SQLite3 数据层（零第三方依赖，支持 App Group 共享给 WidgetKit 桌面小组件）
final class ManJuanDatabase {
    static let shared = ManJuanDatabase()
    private var db: OpaquePointer?
    private let queue = DispatchQueue(label: "com.manjuan.db.queue")
    private var dbURL: URL

    private init() {
        let fm = FileManager.default
        let container = fm.containerURL(forSecurityApplicationGroupIdentifier: AppSettingsStore.appGroup)
            ?? fm.urls(for: .documentDirectory, in: .userDomainMask).first!
        self.dbURL = container.appendingPathComponent("manjuan_main.db")
        prepareDatabaseIfNeeded()
        open()
    }

    private func prepareDatabaseIfNeeded() {
        let fm = FileManager.default
        if !fm.fileExists(atPath: dbURL.path) {
            if let seed = Bundle.main.url(forResource: "manjuan_seed", withExtension: "db") {
                try? fm.copyItem(at: seed, to: dbURL)
            }
        }
    }

    private func open() {
        if sqlite3_open(dbURL.path, &db) == SQLITE_OK {
            exec("CREATE TABLE IF NOT EXISTS user_folders (id TEXT PRIMARY KEY, name TEXT NOT NULL, created_at INTEGER NOT NULL DEFAULT 0);")
            exec("CREATE TABLE IF NOT EXISTS user_favorites (folder_id TEXT NOT NULL, item_type TEXT NOT NULL, item_id TEXT NOT NULL, title TEXT NOT NULL DEFAULT '', subtitle TEXT NOT NULL DEFAULT '', created_at INTEGER NOT NULL DEFAULT 0, PRIMARY KEY (folder_id, item_type, item_id));")
            exec("CREATE TABLE IF NOT EXISTS user_history (item_type TEXT NOT NULL, item_id TEXT NOT NULL, title TEXT NOT NULL DEFAULT '', subtitle TEXT NOT NULL DEFAULT '', visited_at INTEGER NOT NULL DEFAULT 0, PRIMARY KEY (item_type, item_id));")
            exec("CREATE TABLE IF NOT EXISTS user_book_progress (book_id TEXT PRIMARY KEY, chapter_id TEXT NOT NULL DEFAULT '', chapter_title TEXT NOT NULL DEFAULT '', scroll_ratio REAL NOT NULL DEFAULT 0.0, updated_at INTEGER NOT NULL DEFAULT 0);")
            exec("INSERT OR IGNORE INTO user_folders (id, name, created_at) VALUES ('default', '默认收藏', 0);")
        }
    }

    private func exec(_ sql: String) {
        sqlite3_exec(db, sql, nil, nil, nil)
    }

    private func colText(_ stmt: OpaquePointer?, _ idx: Int32) -> String {
        guard let cStr = sqlite3_column_text(stmt, idx) else { return "" }
        return String(cString: cStr)
    }

    private func bindText(_ stmt: OpaquePointer?, _ idx: Int32, _ val: String) {
        sqlite3_bind_text(stmt, idx, (val as NSString).utf8String, -1, unsafeBitCast(-1, to: sqlite3_destructor_type.self))
    }

    // MARK: - 诗文

    func getPoems(collection: String? = nil, query: String? = nil, limit: Int = 80) -> [Poem] {
        queue.sync {
            var sql = "SELECT id,title,author,author_id,dynasty,content,pinyin_json,translation,annotation,appreciation,background,tags,collections,audio_url,appreciation_audio_url,is_full_fetched FROM poems"
            var conditions: [String] = []
            var binds: [String] = []
            if let q = query, !q.isEmpty {
                conditions.append("(title LIKE ? OR author LIKE ? OR content LIKE ? OR tags LIKE ?)")
                let like = "%\(q)%"
                binds.append(contentsOf: [like, like, like, like])
            } else if let c = collection, !c.isEmpty, c != "全部" {
                conditions.append("collections LIKE ?")
                binds.append("%\(c)%")
            }
            if !conditions.isEmpty {
                sql += " WHERE " + conditions.joined(separator: " AND ")
            }
            sql += " ORDER BY updated_at DESC, id ASC LIMIT \(limit)"
            return queryPoems(sql: sql, binds: binds)
        }
    }

    func getPoemById(_ id: String) -> Poem? {
        queue.sync {
            let sql = "SELECT id,title,author,author_id,dynasty,content,pinyin_json,translation,annotation,appreciation,background,tags,collections,audio_url,appreciation_audio_url,is_full_fetched FROM poems WHERE id = ? LIMIT 1"
            return queryPoems(sql: sql, binds: [id]).first
        }
    }

    func getPoemsWithAudio(limit: Int = 60) -> [Poem] {
        queue.sync {
            let sql = "SELECT id,title,author,author_id,dynasty,content,pinyin_json,translation,annotation,appreciation,background,tags,collections,audio_url,appreciation_audio_url,is_full_fetched FROM poems WHERE audio_url != '' OR appreciation_audio_url != '' ORDER BY updated_at DESC LIMIT \(limit)"
            return queryPoems(sql: sql, binds: [])
        }
    }

    func getPoemsByAuthor(_ author: String) -> [Poem] {
        queue.sync {
            let sql = "SELECT id,title,author,author_id,dynasty,content,pinyin_json,translation,annotation,appreciation,background,tags,collections,audio_url,appreciation_audio_url,is_full_fetched FROM poems WHERE author = ? LIMIT 100"
            return queryPoems(sql: sql, binds: [author])
        }
    }

    func upsertPoem(_ p: Poem) {
        queue.sync {
            let sql = """
            INSERT OR REPLACE INTO poems
            (id,title,author,author_id,dynasty,content,pinyin_json,translation,annotation,appreciation,background,tags,collections,audio_url,appreciation_audio_url,is_full_fetched,updated_at)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """
            var stmt: OpaquePointer?
            if sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK {
                bindText(stmt, 1, p.id)
                bindText(stmt, 2, p.title)
                bindText(stmt, 3, p.author)
                bindText(stmt, 4, p.authorId)
                bindText(stmt, 5, p.dynasty)
                bindText(stmt, 6, p.content)
                bindText(stmt, 7, p.pinyinJson)
                bindText(stmt, 8, p.translation)
                bindText(stmt, 9, p.annotation)
                bindText(stmt, 10, p.appreciation)
                bindText(stmt, 11, p.background)
                bindText(stmt, 12, p.tags)
                bindText(stmt, 13, p.collections)
                bindText(stmt, 14, p.audioUrl)
                bindText(stmt, 15, p.appreciationAudioUrl)
                sqlite3_bind_int(stmt, 16, p.isFullFetched ? 1 : 0)
                sqlite3_bind_int64(stmt, 17, Int64(Date().timeIntervalSince1970))
                sqlite3_step(stmt)
            }
            sqlite3_finalize(stmt)
        }
    }

    private func queryPoems(sql: String, binds: [String]) -> [Poem] {
        var result: [Poem] = []
        var stmt: OpaquePointer?
        if sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK {
            for (i, b) in binds.enumerated() { bindText(stmt, Int32(i + 1), b) }
            while sqlite3_step(stmt) == SQLITE_ROW {
                result.append(Poem(
                    id: colText(stmt, 0),
                    title: colText(stmt, 1),
                    author: colText(stmt, 2),
                    authorId: colText(stmt, 3),
                    dynasty: colText(stmt, 4),
                    content: colText(stmt, 5),
                    pinyinJson: colText(stmt, 6),
                    translation: colText(stmt, 7),
                    annotation: colText(stmt, 8),
                    appreciation: colText(stmt, 9),
                    background: colText(stmt, 10),
                    tags: colText(stmt, 11),
                    collections: colText(stmt, 12),
                    audioUrl: colText(stmt, 13),
                    appreciationAudioUrl: colText(stmt, 14),
                    isFullFetched: sqlite3_column_int(stmt, 15) == 1
                ))
            }
        }
        sqlite3_finalize(stmt)
        return result
    }

    // MARK: - 名句

    func getMingju(theme: String? = nil, query: String? = nil, limit: Int = 100) -> [Mingju] {
        queue.sync {
            var sql = "SELECT id,content,poem_id,poem_title,author,theme FROM mingju"
            var binds: [String] = []
            if let q = query, !q.isEmpty {
                sql += " WHERE content LIKE ? OR author LIKE ? OR poem_title LIKE ?"
                let like = "%\(q)%"
                binds = [like, like, like]
            } else if let t = theme, !t.isEmpty, t != "全部" {
                sql += " WHERE theme = ?"
                binds = [t]
            }
            sql += " ORDER BY sort_order ASC LIMIT \(limit)"
            var list: [Mingju] = []
            var stmt: OpaquePointer?
            if sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK {
                for (i, b) in binds.enumerated() { bindText(stmt, Int32(i + 1), b) }
                while sqlite3_step(stmt) == SQLITE_ROW {
                    list.append(Mingju(
                        id: colText(stmt, 0), content: colText(stmt, 1), poemId: colText(stmt, 2),
                        poemTitle: colText(stmt, 3), author: colText(stmt, 4), theme: colText(stmt, 5)
                    ))
                }
            }
            sqlite3_finalize(stmt)
            return list
        }
    }

    func getRandomMingju() -> Mingju? {
        queue.sync {
            var stmt: OpaquePointer?
            var out: Mingju?
            if sqlite3_prepare_v2(db, "SELECT id,content,poem_id,poem_title,author,theme FROM mingju ORDER BY RANDOM() LIMIT 1", -1, &stmt, nil) == SQLITE_OK {
                if sqlite3_step(stmt) == SQLITE_ROW {
                    out = Mingju(
                        id: colText(stmt, 0), content: colText(stmt, 1), poemId: colText(stmt, 2),
                        poemTitle: colText(stmt, 3), author: colText(stmt, 4), theme: colText(stmt, 5)
                    )
                }
            }
            sqlite3_finalize(stmt)
            return out
        }
    }

    // MARK: - 作者

    func getAuthorDynasties() -> [String] {
        queue.sync {
            var list: [String] = []
            var stmt: OpaquePointer?
            if sqlite3_prepare_v2(db, "SELECT dynasty FROM authors WHERE dynasty != '' GROUP BY dynasty ORDER BY MIN(sort_order)", -1, &stmt, nil) == SQLITE_OK {
                while sqlite3_step(stmt) == SQLITE_ROW { list.append(colText(stmt, 0)) }
            }
            sqlite3_finalize(stmt)
            return list
        }
    }

    func getAuthors(dynasty: String? = nil, query: String? = nil, limit: Int = 120) -> [Author] {
        queue.sync {
            var sql = "SELECT id,name,dynasty,bio,avatar_url,poem_count,is_full_fetched FROM authors"
            var conds: [String] = []
            var binds: [String] = []
            if let q = query, !q.isEmpty {
                conds.append("(name LIKE ? OR bio LIKE ?)")
                binds.append(contentsOf: ["%\(q)%", "%\(q)%"])
            } else if let d = dynasty, !d.isEmpty, d != "全部" {
                conds.append("dynasty = ?")
                binds.append(d)
            }
            if !conds.isEmpty { sql += " WHERE " + conds.joined(separator: " AND ") }
            sql += " ORDER BY sort_order ASC LIMIT \(limit)"
            var list: [Author] = []
            var stmt: OpaquePointer?
            if sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK {
                for (i, b) in binds.enumerated() { bindText(stmt, Int32(i + 1), b) }
                while sqlite3_step(stmt) == SQLITE_ROW {
                    list.append(Author(
                        id: colText(stmt, 0), name: colText(stmt, 1), dynasty: colText(stmt, 2),
                        bio: colText(stmt, 3), avatarUrl: colText(stmt, 4),
                        poemCount: Int(sqlite3_column_int(stmt, 5)),
                        isFullFetched: sqlite3_column_int(stmt, 6) == 1
                    ))
                }
            }
            sqlite3_finalize(stmt)
            return list
        }
    }

    func updateAuthorDetail(id: String, bio: String, avatarUrl: String) {
        queue.sync {
            var stmt: OpaquePointer?
            if sqlite3_prepare_v2(db, "UPDATE authors SET bio=?, avatar_url=?, is_full_fetched=1 WHERE id=?", -1, &stmt, nil) == SQLITE_OK {
                bindText(stmt, 1, bio)
                bindText(stmt, 2, avatarUrl)
                bindText(stmt, 3, id)
                sqlite3_step(stmt)
            }
            sqlite3_finalize(stmt)
        }
    }

    // MARK: - 古籍

    func getBooks(category: String? = nil, query: String? = nil) -> [Book] {
        queue.sync {
            var sql = "SELECT id,title,category,author,intro,cover_url,chapter_count,is_cached FROM books"
            var conds: [String] = []
            var binds: [String] = []
            if let q = query, !q.isEmpty {
                conds.append("(title LIKE ? OR intro LIKE ?)")
                binds.append(contentsOf: ["%\(q)%", "%\(q)%"])
            }
            if let c = category, !c.isEmpty, c != "全部" {
                conds.append("category = ?")
                binds.append(c)
            }
            if !conds.isEmpty { sql += " WHERE " + conds.joined(separator: " AND ") }
            sql += " ORDER BY is_cached DESC, sort_order ASC"
            var list: [Book] = []
            var stmt: OpaquePointer?
            if sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK {
                for (i, b) in binds.enumerated() { bindText(stmt, Int32(i + 1), b) }
                while sqlite3_step(stmt) == SQLITE_ROW {
                    list.append(Book(
                        id: colText(stmt, 0), title: colText(stmt, 1), category: colText(stmt, 2),
                        author: colText(stmt, 3), intro: colText(stmt, 4), coverUrl: colText(stmt, 5),
                        chapterCount: Int(sqlite3_column_int(stmt, 6)),
                        isCached: sqlite3_column_int(stmt, 7) == 1
                    ))
                }
            }
            sqlite3_finalize(stmt)
            return list
        }
    }

    func getBookChapters(bookId: String) -> [BookChapter] {
        queue.sync {
            var list: [BookChapter] = []
            var stmt: OpaquePointer?
            if sqlite3_prepare_v2(db, "SELECT id,book_id,section_name,title,sort_order,content,translation,audio_url,is_full_fetched FROM book_chapters WHERE book_id=? ORDER BY sort_order ASC", -1, &stmt, nil) == SQLITE_OK {
                bindText(stmt, 1, bookId)
                while sqlite3_step(stmt) == SQLITE_ROW {
                    list.append(BookChapter(
                        id: colText(stmt, 0), bookId: colText(stmt, 1), sectionName: colText(stmt, 2),
                        title: colText(stmt, 3), sortOrder: Int(sqlite3_column_int(stmt, 4)),
                        content: colText(stmt, 5), translation: colText(stmt, 6), audioUrl: colText(stmt, 7),
                        isFullFetched: sqlite3_column_int(stmt, 8) == 1
                    ))
                }
            }
            sqlite3_finalize(stmt)
            return list
        }
    }

    func upsertBookMeta(bookId: String, intro: String, chapterCount: Int, isCached: Bool) {
        queue.sync {
            var stmt: OpaquePointer?
            if sqlite3_prepare_v2(db, "UPDATE books SET intro=?, chapter_count=?, is_cached=? WHERE id=?", -1, &stmt, nil) == SQLITE_OK {
                bindText(stmt, 1, intro)
                sqlite3_bind_int(stmt, 2, Int32(chapterCount))
                sqlite3_bind_int(stmt, 3, isCached ? 1 : 0)
                bindText(stmt, 4, bookId)
                sqlite3_step(stmt)
            }
            sqlite3_finalize(stmt)
        }
    }

    func upsertBookChapter(_ ch: BookChapter) {
        queue.sync {
            var stmt: OpaquePointer?
            let sql = "INSERT OR REPLACE INTO book_chapters (id,book_id,section_name,title,sort_order,content,translation,audio_url,is_full_fetched) VALUES (?,?,?,?,?,?,?,?,?)"
            if sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK {
                bindText(stmt, 1, ch.id)
                bindText(stmt, 2, ch.bookId)
                bindText(stmt, 3, ch.sectionName)
                bindText(stmt, 4, ch.title)
                sqlite3_bind_int(stmt, 5, Int32(ch.sortOrder))
                bindText(stmt, 6, ch.content)
                bindText(stmt, 7, ch.translation)
                bindText(stmt, 8, ch.audioUrl)
                sqlite3_bind_int(stmt, 9, ch.isFullFetched ? 1 : 0)
                sqlite3_step(stmt)
            }
            sqlite3_finalize(stmt)
        }
    }

    // MARK: - 字词

    func getZiciList(query: String? = nil) -> [Zici] {
        queue.sync {
            var sql = "SELECT term,pinyin,definition,examples FROM zici"
            var binds: [String] = []
            if let q = query, !q.isEmpty {
                sql += " WHERE term LIKE ? OR definition LIKE ?"
                binds = ["%\(q)%", "%\(q)%"]
            }
            sql += " LIMIT 80"
            var list: [Zici] = []
            var stmt: OpaquePointer?
            if sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK {
                for (i, b) in binds.enumerated() { bindText(stmt, Int32(i + 1), b) }
                while sqlite3_step(stmt) == SQLITE_ROW {
                    list.append(Zici(term: colText(stmt, 0), pinyin: colText(stmt, 1), definition: colText(stmt, 2), examples: colText(stmt, 3)))
                }
            }
            sqlite3_finalize(stmt)
            return list
        }
    }

    func getZiciExact(_ term: String) -> Zici? {
        queue.sync {
            var stmt: OpaquePointer?
            var out: Zici?
            if sqlite3_prepare_v2(db, "SELECT term,pinyin,definition,examples FROM zici WHERE term=? LIMIT 1", -1, &stmt, nil) == SQLITE_OK {
                bindText(stmt, 1, term)
                if sqlite3_step(stmt) == SQLITE_ROW {
                    out = Zici(term: colText(stmt, 0), pinyin: colText(stmt, 1), definition: colText(stmt, 2), examples: colText(stmt, 3))
                }
            }
            sqlite3_finalize(stmt)
            return out
        }
    }

    func upsertZici(_ z: Zici) {
        queue.sync {
            var stmt: OpaquePointer?
            if sqlite3_prepare_v2(db, "INSERT OR REPLACE INTO zici (term,pinyin,definition,examples,is_full_fetched) VALUES (?,?,?,?,1)", -1, &stmt, nil) == SQLITE_OK {
                bindText(stmt, 1, z.term)
                bindText(stmt, 2, z.pinyin)
                bindText(stmt, 3, z.definition)
                bindText(stmt, 4, z.examples)
                sqlite3_step(stmt)
            }
            sqlite3_finalize(stmt)
        }
    }

    // MARK: - 收藏、历史与古籍进度

    func getFolders() -> [UserFolder] {
        queue.sync {
            var list: [UserFolder] = []
            var stmt: OpaquePointer?
            let sql = "SELECT f.id, f.name, f.created_at, COUNT(u.item_id) FROM user_folders f LEFT JOIN user_favorites u ON f.id = u.folder_id GROUP BY f.id ORDER BY f.created_at ASC"
            if sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK {
                while sqlite3_step(stmt) == SQLITE_ROW {
                    list.append(UserFolder(id: colText(stmt, 0), name: colText(stmt, 1), createdAt: sqlite3_column_int64(stmt, 2), count: Int(sqlite3_column_int(stmt, 3))))
                }
            }
            sqlite3_finalize(stmt)
            return list
        }
    }

    func createFolder(name: String) -> String {
        let id = "folder_\(Int(Date().timeIntervalSince1970))"
        queue.sync {
            var stmt: OpaquePointer?
            if sqlite3_prepare_v2(db, "INSERT OR REPLACE INTO user_folders (id,name,created_at) VALUES (?,?,?)", -1, &stmt, nil) == SQLITE_OK {
                bindText(stmt, 1, id)
                bindText(stmt, 2, name.trimmingCharacters(in: .whitespacesAndNewlines))
                sqlite3_bind_int64(stmt, 3, Int64(Date().timeIntervalSince1970))
                sqlite3_step(stmt)
            }
            sqlite3_finalize(stmt)
        }
        return id
    }

    func isFavorite(itemType: String, itemId: String) -> Bool {
        queue.sync {
            var stmt: OpaquePointer?
            var found = false
            if sqlite3_prepare_v2(db, "SELECT 1 FROM user_favorites WHERE item_type=? AND item_id=? LIMIT 1", -1, &stmt, nil) == SQLITE_OK {
                bindText(stmt, 1, itemType)
                bindText(stmt, 2, itemId)
                found = sqlite3_step(stmt) == SQLITE_ROW
            }
            sqlite3_finalize(stmt)
            return found
        }
    }

    func toggleFavorite(folderId: String = "default", itemType: String, itemId: String, title: String, subtitle: String) -> Bool {
        if isFavorite(itemType: itemType, itemId: itemId) {
            queue.sync {
                var stmt: OpaquePointer?
                if sqlite3_prepare_v2(db, "DELETE FROM user_favorites WHERE item_type=? AND item_id=?", -1, &stmt, nil) == SQLITE_OK {
                    bindText(stmt, 1, itemType)
                    bindText(stmt, 2, itemId)
                    sqlite3_step(stmt)
                }
                sqlite3_finalize(stmt)
            }
            return false
        } else {
            queue.sync {
                var stmt: OpaquePointer?
                if sqlite3_prepare_v2(db, "INSERT OR REPLACE INTO user_favorites (folder_id,item_type,item_id,title,subtitle,created_at) VALUES (?,?,?,?,?,?)", -1, &stmt, nil) == SQLITE_OK {
                    bindText(stmt, 1, folderId)
                    bindText(stmt, 2, itemType)
                    bindText(stmt, 3, itemId)
                    bindText(stmt, 4, title)
                    bindText(stmt, 5, subtitle)
                    sqlite3_bind_int64(stmt, 6, Int64(Date().timeIntervalSince1970))
                    sqlite3_step(stmt)
                }
                sqlite3_finalize(stmt)
            }
            return true
        }
    }

    func getFavorites(folderId: String? = nil) -> [UserFavorite] {
        queue.sync {
            var sql = "SELECT folder_id,item_type,item_id,title,subtitle,created_at FROM user_favorites"
            if folderId != nil { sql += " WHERE folder_id=?" }
            sql += " ORDER BY created_at DESC"
            var list: [UserFavorite] = []
            var stmt: OpaquePointer?
            if sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK {
                if let fid = folderId { bindText(stmt, 1, fid) }
                while sqlite3_step(stmt) == SQLITE_ROW {
                    list.append(UserFavorite(
                        folderId: colText(stmt, 0), itemType: colText(stmt, 1), itemId: colText(stmt, 2),
                        title: colText(stmt, 3), subtitle: colText(stmt, 4), createdAt: sqlite3_column_int64(stmt, 5)
                    ))
                }
            }
            sqlite3_finalize(stmt)
            return list
        }
    }

    func recordHistory(itemType: String, itemId: String, title: String, subtitle: String) {
        queue.sync {
            var stmt: OpaquePointer?
            if sqlite3_prepare_v2(db, "INSERT OR REPLACE INTO user_history (item_type,item_id,title,subtitle,visited_at) VALUES (?,?,?,?,?)", -1, &stmt, nil) == SQLITE_OK {
                bindText(stmt, 1, itemType)
                bindText(stmt, 2, itemId)
                bindText(stmt, 3, title)
                bindText(stmt, 4, subtitle)
                sqlite3_bind_int64(stmt, 5, Int64(Date().timeIntervalSince1970))
                sqlite3_step(stmt)
            }
            sqlite3_finalize(stmt)
        }
    }

    func getHistory(limit: Int = 20) -> [UserHistory] {
        queue.sync {
            var list: [UserHistory] = []
            var stmt: OpaquePointer?
            if sqlite3_prepare_v2(db, "SELECT item_type,item_id,title,subtitle,visited_at FROM user_history ORDER BY visited_at DESC LIMIT \(limit)", -1, &stmt, nil) == SQLITE_OK {
                while sqlite3_step(stmt) == SQLITE_ROW {
                    list.append(UserHistory(
                        itemType: colText(stmt, 0), itemId: colText(stmt, 1), title: colText(stmt, 2),
                        subtitle: colText(stmt, 3), visitedAt: sqlite3_column_int64(stmt, 4)
                    ))
                }
            }
            sqlite3_finalize(stmt)
            return list
        }
    }

    func saveBookProgress(bookId: String, chapterId: String, chapterTitle: String, scrollRatio: Double = 0) {
        queue.sync {
            var stmt: OpaquePointer?
            if sqlite3_prepare_v2(db, "INSERT OR REPLACE INTO user_book_progress (book_id,chapter_id,chapter_title,scroll_ratio,updated_at) VALUES (?,?,?,?,?)", -1, &stmt, nil) == SQLITE_OK {
                bindText(stmt, 1, bookId)
                bindText(stmt, 2, chapterId)
                bindText(stmt, 3, chapterTitle)
                sqlite3_bind_double(stmt, 4, scrollRatio)
                sqlite3_bind_int64(stmt, 5, Int64(Date().timeIntervalSince1970))
                sqlite3_step(stmt)
            }
            sqlite3_finalize(stmt)
        }
    }

    func getBookProgressList() -> [BookProgress] {
        queue.sync {
            var list: [BookProgress] = []
            var stmt: OpaquePointer?
            let sql = "SELECT p.book_id, COALESCE(b.title, p.book_id), p.chapter_id, p.chapter_title, p.scroll_ratio, p.updated_at FROM user_book_progress p LEFT JOIN books b ON p.book_id = b.id ORDER BY p.updated_at DESC"
            if sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK {
                while sqlite3_step(stmt) == SQLITE_ROW {
                    list.append(BookProgress(
                        bookId: colText(stmt, 0), bookTitle: colText(stmt, 1), chapterId: colText(stmt, 2),
                        chapterTitle: colText(stmt, 3), scrollRatio: sqlite3_column_double(stmt, 4),
                        updatedAt: sqlite3_column_int64(stmt, 5)
                    ))
                }
            }
            sqlite3_finalize(stmt)
            return list
        }
    }

    // MARK: - 跨端同步 JSON（与 Android 100% 互通）

    func exportUserDataJson() -> String {
        let folders = getFolders().map { ["id": $0.id, "name": $0.name, "createdAt": $0.createdAt] as [String: Any] }
        let favs = getFavorites().map { [
            "folderId": $0.folderId, "itemType": $0.itemType, "itemId": $0.itemId,
            "title": $0.title, "subtitle": $0.subtitle, "createdAt": $0.createdAt
        ] as [String: Any] }
        let progs = getBookProgressList().map { [
            "bookId": $0.bookId, "chapterId": $0.chapterId, "chapterTitle": $0.chapterTitle,
            "scrollRatio": $0.scrollRatio, "updatedAt": $0.updatedAt
        ] as [String: Any] }
        let payload: [String: Any] = [
            "schema": "manjuan-sync-v1",
            "exportedAt": Int64(Date().timeIntervalSince1970),
            "folders": folders,
            "favorites": favs,
            "bookProgress": progs
        ]
        guard let data = try? JSONSerialization.data(withJSONObject: payload, options: [.prettyPrinted]),
              let str = String(data: data, encoding: .utf8) else { return "{}" }
        return str
    }

    func importUserDataJson(_ jsonStr: String) -> (Int, Int) {
        guard let data = jsonStr.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            return (0, 0)
        }
        var favCount = 0
        var progCount = 0
        if let folders = obj["folders"] as? [[String: Any]] {
            for f in folders {
                if let id = f["id"] as? String, let name = f["name"] as? String {
                    queue.sync {
                        var stmt: OpaquePointer?
                        if sqlite3_prepare_v2(db, "INSERT OR REPLACE INTO user_folders (id,name,created_at) VALUES (?,?,?)", -1, &stmt, nil) == SQLITE_OK {
                            bindText(stmt, 1, id)
                            bindText(stmt, 2, name)
                            sqlite3_bind_int64(stmt, 3, (f["createdAt"] as? Int64) ?? 0)
                            sqlite3_step(stmt)
                        }
                        sqlite3_finalize(stmt)
                    }
                }
            }
        }
        if let favs = obj["favorites"] as? [[String: Any]] {
            for fav in favs {
                if let t = fav["itemType"] as? String, let id = fav["itemId"] as? String {
                    let fid = (fav["folderId"] as? String) ?? "default"
                    let title = (fav["title"] as? String) ?? ""
                    let sub = (fav["subtitle"] as? String) ?? ""
                    queue.sync {
                        var stmt: OpaquePointer?
                        if sqlite3_prepare_v2(db, "INSERT OR REPLACE INTO user_favorites (folder_id,item_type,item_id,title,subtitle,created_at) VALUES (?,?,?,?,?,?)", -1, &stmt, nil) == SQLITE_OK {
                            bindText(stmt, 1, fid)
                            bindText(stmt, 2, t)
                            bindText(stmt, 3, id)
                            bindText(stmt, 4, title)
                            bindText(stmt, 5, sub)
                            sqlite3_bind_int64(stmt, 6, (fav["createdAt"] as? Int64) ?? 0)
                            sqlite3_step(stmt)
                        }
                        sqlite3_finalize(stmt)
                    }
                    favCount += 1
                }
            }
        }
        if let progs = obj["bookProgress"] as? [[String: Any]] {
            for p in progs {
                if let bid = p["bookId"] as? String {
                    saveBookProgress(
                        bookId: bid,
                        chapterId: (p["chapterId"] as? String) ?? "",
                        chapterTitle: (p["chapterTitle"] as? String) ?? "",
                        scrollRatio: (p["scrollRatio"] as? Double) ?? 0
                    )
                    progCount += 1
                }
            }
        }
        return (favCount, progCount)
    }
}
