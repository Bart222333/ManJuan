package com.manjuan.android.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * 漫卷本地 SQLite 数据仓库
 * 首次启动将 assets/db/manjuan_seed.db 复制到应用可写目录，之后所有在线抓取与整书缓存统一落库。
 */
class ManJuanDatabase(private val context: Context) {

    private val dbFile: File = context.getDatabasePath("manjuan_main.db")
    private var db: SQLiteDatabase? = null

    @Synchronized
    fun writable(): SQLiteDatabase {
        if (db == null || db?.isOpen == false) {
            ensureDatabaseReady()
            db = SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY
            )
            ensureUserTables(db!!)
        }
        return db!!
    }

    private fun ensureDatabaseReady() {
        dbFile.parentFile?.mkdirs()
        if (!dbFile.exists() || dbFile.length() < 4096) {
            try {
                context.assets.open("db/manjuan_seed.db").use { input ->
                    FileOutputStream(dbFile).use { output ->
                        input.copyTo(output)
                    }
                }
            } catch (_: Exception) {
                // 若未打包种子库则建空库并初始化表结构
                val created = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
                initFallbackTables(created)
                created.close()
            }
        }
    }

    private fun initFallbackTables(d: SQLiteDatabase) {
        d.execSQL(
            """CREATE TABLE IF NOT EXISTS poems (
                id TEXT PRIMARY KEY, title TEXT NOT NULL, author TEXT NOT NULL DEFAULT '',
                author_id TEXT NOT NULL DEFAULT '', dynasty TEXT NOT NULL DEFAULT '',
                content TEXT NOT NULL DEFAULT '', pinyin_json TEXT NOT NULL DEFAULT '',
                translation TEXT NOT NULL DEFAULT '', annotation TEXT NOT NULL DEFAULT '',
                appreciation TEXT NOT NULL DEFAULT '', background TEXT NOT NULL DEFAULT '',
                tags TEXT NOT NULL DEFAULT '', collections TEXT NOT NULL DEFAULT '',
                audio_url TEXT NOT NULL DEFAULT '', appreciation_audio_url TEXT NOT NULL DEFAULT '',
                is_full_fetched INTEGER NOT NULL DEFAULT 0, updated_at INTEGER NOT NULL DEFAULT 0
            )"""
        )
        d.execSQL(
            """CREATE TABLE IF NOT EXISTS mingju (
                id TEXT PRIMARY KEY, content TEXT NOT NULL, poem_id TEXT NOT NULL DEFAULT '',
                poem_title TEXT NOT NULL DEFAULT '', author TEXT NOT NULL DEFAULT '',
                theme TEXT NOT NULL DEFAULT '精选', sort_order INTEGER NOT NULL DEFAULT 0
            )"""
        )
        d.execSQL(
            """CREATE TABLE IF NOT EXISTS authors (
                id TEXT PRIMARY KEY, name TEXT NOT NULL, dynasty TEXT NOT NULL DEFAULT '',
                bio TEXT NOT NULL DEFAULT '', avatar_url TEXT NOT NULL DEFAULT '',
                poem_count INTEGER NOT NULL DEFAULT 0, sort_order INTEGER NOT NULL DEFAULT 0,
                is_full_fetched INTEGER NOT NULL DEFAULT 0
            )"""
        )
        d.execSQL(
            """CREATE TABLE IF NOT EXISTS books (
                id TEXT PRIMARY KEY, title TEXT NOT NULL, category TEXT NOT NULL DEFAULT '',
                author TEXT NOT NULL DEFAULT '', intro TEXT NOT NULL DEFAULT '',
                cover_url TEXT NOT NULL DEFAULT '', chapter_count INTEGER NOT NULL DEFAULT 0,
                is_cached INTEGER NOT NULL DEFAULT 0, sort_order INTEGER NOT NULL DEFAULT 0
            )"""
        )
        d.execSQL(
            """CREATE TABLE IF NOT EXISTS book_chapters (
                id TEXT PRIMARY KEY, book_id TEXT NOT NULL, section_name TEXT NOT NULL DEFAULT '',
                title TEXT NOT NULL, sort_order INTEGER NOT NULL DEFAULT 0,
                content TEXT NOT NULL DEFAULT '', translation TEXT NOT NULL DEFAULT '',
                audio_url TEXT NOT NULL DEFAULT '', is_full_fetched INTEGER NOT NULL DEFAULT 0
            )"""
        )
        d.execSQL(
            """CREATE TABLE IF NOT EXISTS zici (
                term TEXT PRIMARY KEY, pinyin TEXT NOT NULL DEFAULT '',
                definition TEXT NOT NULL DEFAULT '', examples TEXT NOT NULL DEFAULT '',
                is_full_fetched INTEGER NOT NULL DEFAULT 0
            )"""
        )
        ensureUserTables(d)
    }

    private fun ensureUserTables(d: SQLiteDatabase) {
        d.execSQL(
            """CREATE TABLE IF NOT EXISTS user_folders (
                id TEXT PRIMARY KEY, name TEXT NOT NULL, created_at INTEGER NOT NULL DEFAULT 0
            )"""
        )
        d.execSQL(
            """CREATE TABLE IF NOT EXISTS user_favorites (
                folder_id TEXT NOT NULL, item_type TEXT NOT NULL, item_id TEXT NOT NULL,
                title TEXT NOT NULL DEFAULT '', subtitle TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (folder_id, item_type, item_id)
            )"""
        )
        d.execSQL(
            """CREATE TABLE IF NOT EXISTS user_history (
                item_type TEXT NOT NULL, item_id TEXT NOT NULL,
                title TEXT NOT NULL DEFAULT '', subtitle TEXT NOT NULL DEFAULT '',
                visited_at INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (item_type, item_id)
            )"""
        )
        d.execSQL(
            """CREATE TABLE IF NOT EXISTS user_book_progress (
                book_id TEXT PRIMARY KEY, chapter_id TEXT NOT NULL DEFAULT '',
                chapter_title TEXT NOT NULL DEFAULT '', scroll_ratio REAL NOT NULL DEFAULT 0.0,
                updated_at INTEGER NOT NULL DEFAULT 0
            )"""
        )
        d.execSQL("INSERT OR IGNORE INTO user_folders (id, name, created_at) VALUES ('default', '默认收藏', 0)")
    }

    // ==================== 诗文 ====================

    fun getPoems(collection: String? = null, dynasty: String? = null, limit: Int = 80, offset: Int = 0): List<Poem> {
        val whereParts = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (!collection.isNullOrBlank() && collection != "全部") {
            whereParts += "collections LIKE ?"
            args += "%$collection%"
        }
        if (!dynasty.isNullOrBlank() && dynasty != "全部") {
            whereParts += "dynasty = ?"
            args += dynasty
        }
        val where = if (whereParts.isEmpty()) "" else "WHERE " + whereParts.joinToString(" AND ")
        val sql = "SELECT * FROM poems $where ORDER BY updated_at DESC, id ASC LIMIT ? OFFSET ?"
        args += limit.toString()
        args += offset.toString()
        return queryPoems(sql, args.toTypedArray())
    }

    fun getPoemById(id: String): Poem? {
        return queryPoems("SELECT * FROM poems WHERE id = ? LIMIT 1", arrayOf(id)).firstOrNull()
    }

    fun searchPoems(query: String, limit: Int = 60): List<Poem> {
        val like = "%$query%"
        return queryPoems(
            "SELECT * FROM poems WHERE title LIKE ? OR author LIKE ? OR content LIKE ? OR tags LIKE ? LIMIT ?",
            arrayOf(like, like, like, like, limit.toString())
        )
    }

    fun getPoemsByAuthor(authorName: String, limit: Int = 100): List<Poem> {
        return queryPoems(
            "SELECT * FROM poems WHERE author = ? ORDER BY title ASC LIMIT ?",
            arrayOf(authorName, limit.toString())
        )
    }

    fun getPoemsWithAudio(limit: Int = 80): List<Poem> {
        return queryPoems(
            "SELECT * FROM poems WHERE audio_url != '' OR appreciation_audio_url != '' ORDER BY updated_at DESC LIMIT ?",
            arrayOf(limit.toString())
        )
    }

    fun upsertPoem(poem: Poem) {
        val cv = ContentValues().apply {
            put("id", poem.id)
            put("title", poem.title)
            put("author", poem.author)
            put("author_id", poem.authorId)
            put("dynasty", poem.dynasty)
            put("content", poem.content)
            put("pinyin_json", poem.pinyinJson)
            put("translation", poem.translation)
            put("annotation", poem.annotation)
            put("appreciation", poem.appreciation)
            put("background", poem.background)
            put("tags", poem.tags)
            put("collections", poem.collections)
            put("audio_url", poem.audioUrl)
            put("appreciation_audio_url", poem.appreciationAudioUrl)
            put("is_full_fetched", if (poem.isFullFetched) 1 else 0)
            put("updated_at", System.currentTimeMillis() / 1000)
        }
        writable().insertWithOnConflict("poems", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun queryPoems(sql: String, args: Array<String>): List<Poem> {
        val list = mutableListOf<Poem>()
        writable().rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                list += Poem(
                    id = c.getString(c.getColumnIndexOrThrow("id")),
                    title = c.getString(c.getColumnIndexOrThrow("title")),
                    author = c.getString(c.getColumnIndexOrThrow("author")),
                    authorId = c.getString(c.getColumnIndexOrThrow("author_id")),
                    dynasty = c.getString(c.getColumnIndexOrThrow("dynasty")),
                    content = c.getString(c.getColumnIndexOrThrow("content")),
                    pinyinJson = c.getString(c.getColumnIndexOrThrow("pinyin_json")),
                    translation = c.getString(c.getColumnIndexOrThrow("translation")),
                    annotation = c.getString(c.getColumnIndexOrThrow("annotation")),
                    appreciation = c.getString(c.getColumnIndexOrThrow("appreciation")),
                    background = c.getString(c.getColumnIndexOrThrow("background")),
                    tags = c.getString(c.getColumnIndexOrThrow("tags")),
                    collections = c.getString(c.getColumnIndexOrThrow("collections")),
                    audioUrl = c.getString(c.getColumnIndexOrThrow("audio_url")),
                    appreciationAudioUrl = c.getString(c.getColumnIndexOrThrow("appreciation_audio_url")),
                    isFullFetched = c.getInt(c.getColumnIndexOrThrow("is_full_fetched")) == 1
                )
            }
        }
        return list
    }

    // ==================== 名句 ====================

    fun getMingju(theme: String? = null, limit: Int = 100): List<Mingju> {
        val list = mutableListOf<Mingju>()
        val sql = if (theme.isNullOrBlank() || theme == "全部") {
            "SELECT * FROM mingju ORDER BY sort_order ASC LIMIT ?"
        } else {
            "SELECT * FROM mingju WHERE theme = ? ORDER BY sort_order ASC LIMIT ?"
        }
        val args = if (theme.isNullOrBlank() || theme == "全部") arrayOf(limit.toString()) else arrayOf(theme, limit.toString())
        writable().rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                list += Mingju(
                    id = c.getString(c.getColumnIndexOrThrow("id")),
                    content = c.getString(c.getColumnIndexOrThrow("content")),
                    poemId = c.getString(c.getColumnIndexOrThrow("poem_id")),
                    poemTitle = c.getString(c.getColumnIndexOrThrow("poem_title")),
                    author = c.getString(c.getColumnIndexOrThrow("author")),
                    theme = c.getString(c.getColumnIndexOrThrow("theme"))
                )
            }
        }
        return list
    }

    fun getRandomMingju(): Mingju? {
        writable().rawQuery("SELECT * FROM mingju ORDER BY RANDOM() LIMIT 1", null).use { c ->
            if (c.moveToFirst()) {
                return Mingju(
                    id = c.getString(c.getColumnIndexOrThrow("id")),
                    content = c.getString(c.getColumnIndexOrThrow("content")),
                    poemId = c.getString(c.getColumnIndexOrThrow("poem_id")),
                    poemTitle = c.getString(c.getColumnIndexOrThrow("poem_title")),
                    author = c.getString(c.getColumnIndexOrThrow("author")),
                    theme = c.getString(c.getColumnIndexOrThrow("theme"))
                )
            }
        }
        return null
    }

    fun searchMingju(query: String, limit: Int = 50): List<Mingju> {
        val like = "%$query%"
        val list = mutableListOf<Mingju>()
        writable().rawQuery(
            "SELECT * FROM mingju WHERE content LIKE ? OR author LIKE ? OR poem_title LIKE ? LIMIT ?",
            arrayOf(like, like, like, limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list += Mingju(
                    id = c.getString(c.getColumnIndexOrThrow("id")),
                    content = c.getString(c.getColumnIndexOrThrow("content")),
                    poemId = c.getString(c.getColumnIndexOrThrow("poem_id")),
                    poemTitle = c.getString(c.getColumnIndexOrThrow("poem_title")),
                    author = c.getString(c.getColumnIndexOrThrow("author")),
                    theme = c.getString(c.getColumnIndexOrThrow("theme"))
                )
            }
        }
        return list
    }

    // ==================== 作者 ====================

    fun getAuthorDynasties(): List<String> {
        val list = mutableListOf<String>()
        writable().rawQuery("SELECT dynasty FROM authors WHERE dynasty != '' GROUP BY dynasty ORDER BY MIN(sort_order)", null).use { c ->
            while (c.moveToNext()) list += c.getString(0)
        }
        return list
    }

    fun getAuthors(dynasty: String? = null, query: String? = null, limit: Int = 120): List<Author> {
        val list = mutableListOf<Author>()
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (!dynasty.isNullOrBlank() && dynasty != "全部") {
            where += "dynasty = ?"
            args += dynasty
        }
        if (!query.isNullOrBlank()) {
            where += "(name LIKE ? OR bio LIKE ?)"
            args += "%$query%"
            args += "%$query%"
        }
        val whereClause = if (where.isEmpty()) "" else "WHERE " + where.joinToString(" AND ")
        args += limit.toString()
        writable().rawQuery("SELECT * FROM authors $whereClause ORDER BY sort_order ASC LIMIT ?", args.toTypedArray()).use { c ->
            while (c.moveToNext()) {
                list += Author(
                    id = c.getString(c.getColumnIndexOrThrow("id")),
                    name = c.getString(c.getColumnIndexOrThrow("name")),
                    dynasty = c.getString(c.getColumnIndexOrThrow("dynasty")),
                    bio = c.getString(c.getColumnIndexOrThrow("bio")),
                    avatarUrl = c.getString(c.getColumnIndexOrThrow("avatar_url")),
                    poemCount = c.getInt(c.getColumnIndexOrThrow("poem_count")),
                    isFullFetched = c.getInt(c.getColumnIndexOrThrow("is_full_fetched")) == 1
                )
            }
        }
        return list
    }

    fun getAuthorAvatarMap(): Map<String, String> {
        val map = mutableMapOf<String, String>()
        writable().rawQuery("SELECT name, avatar_url FROM authors WHERE avatar_url != ''", null).use { c ->
            while (c.moveToNext()) {
                map[c.getString(0)] = c.getString(1)
            }
        }
        return map
    }

    fun updateAuthorDetail(id: String, bio: String, avatarUrl: String) {
        val cv = ContentValues().apply {
            put("bio", bio)
            put("avatar_url", avatarUrl)
            put("is_full_fetched", 1)
        }
        writable().update("authors", cv, "id = ?", arrayOf(id))
    }

    // ==================== 古籍 ====================

    fun getBooks(category: String? = null, query: String? = null): List<Book> {
        val list = mutableListOf<Book>()
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (!category.isNullOrBlank() && category != "全部") {
            where += "category = ?"
            args += category
        }
        if (!query.isNullOrBlank()) {
            where += "(title LIKE ? OR intro LIKE ?)"
            args += "%$query%"
            args += "%$query%"
        }
        val whereClause = if (where.isEmpty()) "" else "WHERE " + where.joinToString(" AND ")
        writable().rawQuery("SELECT * FROM books $whereClause ORDER BY is_cached DESC, sort_order ASC", args.toTypedArray()).use { c ->
            while (c.moveToNext()) {
                list += Book(
                    id = c.getString(c.getColumnIndexOrThrow("id")),
                    title = c.getString(c.getColumnIndexOrThrow("title")),
                    category = c.getString(c.getColumnIndexOrThrow("category")),
                    author = c.getString(c.getColumnIndexOrThrow("author")),
                    intro = c.getString(c.getColumnIndexOrThrow("intro")),
                    coverUrl = c.getString(c.getColumnIndexOrThrow("cover_url")),
                    chapterCount = c.getInt(c.getColumnIndexOrThrow("chapter_count")),
                    isCached = c.getInt(c.getColumnIndexOrThrow("is_cached")) == 1
                )
            }
        }
        return list
    }

    fun getBookChapters(bookId: String): List<BookChapter> {
        val list = mutableListOf<BookChapter>()
        writable().rawQuery(
            "SELECT * FROM book_chapters WHERE book_id = ? ORDER BY sort_order ASC",
            arrayOf(bookId)
        ).use { c ->
            while (c.moveToNext()) {
                list += BookChapter(
                    id = c.getString(c.getColumnIndexOrThrow("id")),
                    bookId = c.getString(c.getColumnIndexOrThrow("book_id")),
                    sectionName = c.getString(c.getColumnIndexOrThrow("section_name")),
                    title = c.getString(c.getColumnIndexOrThrow("title")),
                    sortOrder = c.getInt(c.getColumnIndexOrThrow("sort_order")),
                    content = c.getString(c.getColumnIndexOrThrow("content")),
                    translation = c.getString(c.getColumnIndexOrThrow("translation")),
                    audioUrl = c.getString(c.getColumnIndexOrThrow("audio_url")),
                    isFullFetched = c.getInt(c.getColumnIndexOrThrow("is_full_fetched")) == 1
                )
            }
        }
        return list
    }

    fun upsertBookMeta(bookId: String, intro: String, chapterCount: Int, isCached: Boolean) {
        val cv = ContentValues().apply {
            put("intro", intro)
            put("chapter_count", chapterCount)
            put("is_cached", if (isCached) 1 else 0)
        }
        writable().update("books", cv, "id = ?", arrayOf(bookId))
    }

    fun upsertBookChapter(ch: BookChapter) {
        val cv = ContentValues().apply {
            put("id", ch.id)
            put("book_id", ch.bookId)
            put("section_name", ch.sectionName)
            put("title", ch.title)
            put("sort_order", ch.sortOrder)
            put("content", ch.content)
            put("translation", ch.translation)
            put("audio_url", ch.audioUrl)
            put("is_full_fetched", if (ch.isFullFetched) 1 else 0)
        }
        writable().insertWithOnConflict("book_chapters", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // ==================== 字词 ====================

    fun getZiciList(query: String? = null, limit: Int = 80): List<Zici> {
        val list = mutableListOf<Zici>()
        val sql = if (query.isNullOrBlank()) {
            "SELECT * FROM zici ORDER BY rowid ASC LIMIT ?"
        } else {
            "SELECT * FROM zici WHERE term LIKE ? OR definition LIKE ? LIMIT ?"
        }
        val args = if (query.isNullOrBlank()) arrayOf(limit.toString()) else arrayOf("%$query%", "%$query%", limit.toString())
        writable().rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                list += Zici(
                    term = c.getString(c.getColumnIndexOrThrow("term")),
                    pinyin = c.getString(c.getColumnIndexOrThrow("pinyin")),
                    definition = c.getString(c.getColumnIndexOrThrow("definition")),
                    examples = c.getString(c.getColumnIndexOrThrow("examples"))
                )
            }
        }
        return list
    }

    fun getZiciExact(term: String): Zici? {
        writable().rawQuery("SELECT * FROM zici WHERE term = ? LIMIT 1", arrayOf(term)).use { c ->
            if (c.moveToFirst()) {
                return Zici(
                    term = c.getString(c.getColumnIndexOrThrow("term")),
                    pinyin = c.getString(c.getColumnIndexOrThrow("pinyin")),
                    definition = c.getString(c.getColumnIndexOrThrow("definition")),
                    examples = c.getString(c.getColumnIndexOrThrow("examples"))
                )
            }
        }
        return null
    }

    fun upsertZici(z: Zici) {
        val cv = ContentValues().apply {
            put("term", z.term)
            put("pinyin", z.pinyin)
            put("definition", z.definition)
            put("examples", z.examples)
            put("is_full_fetched", 1)
        }
        writable().insertWithOnConflict("zici", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // ==================== 收藏、历史与古籍进度 ====================

    fun getFolders(): List<UserFolder> {
        val list = mutableListOf<UserFolder>()
        writable().rawQuery(
            """SELECT f.id, f.name, f.created_at, COUNT(u.item_id) as cnt
               FROM user_folders f LEFT JOIN user_favorites u ON f.id = u.folder_id
               GROUP BY f.id ORDER BY f.created_at ASC""",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list += UserFolder(c.getString(0), c.getString(1), c.getLong(2), c.getInt(3))
            }
        }
        return list
    }

    fun createFolder(name: String): String {
        val id = "folder_${System.currentTimeMillis()}"
        val cv = ContentValues().apply {
            put("id", id)
            put("name", name.trim())
            put("created_at", System.currentTimeMillis() / 1000)
        }
        writable().insertWithOnConflict("user_folders", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        return id
    }

    fun isFavorite(itemType: String, itemId: String): Boolean {
        writable().rawQuery(
            "SELECT 1 FROM user_favorites WHERE item_type = ? AND item_id = ? LIMIT 1",
            arrayOf(itemType, itemId)
        ).use { return it.moveToFirst() }
    }

    fun toggleFavorite(folderId: String = "default", itemType: String, itemId: String, title: String, subtitle: String): Boolean {
        return if (isFavorite(itemType, itemId)) {
            writable().delete("user_favorites", "item_type = ? AND item_id = ?", arrayOf(itemType, itemId))
            false
        } else {
            val cv = ContentValues().apply {
                put("folder_id", folderId)
                put("item_type", itemType)
                put("item_id", itemId)
                put("title", title)
                put("subtitle", subtitle)
                put("created_at", System.currentTimeMillis() / 1000)
            }
            writable().insertWithOnConflict("user_favorites", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            true
        }
    }

    fun getFavorites(folderId: String? = null): List<UserFavorite> {
        val list = mutableListOf<UserFavorite>()
        val sql = if (folderId.isNullOrBlank()) {
            "SELECT * FROM user_favorites ORDER BY created_at DESC"
        } else {
            "SELECT * FROM user_favorites WHERE folder_id = ? ORDER BY created_at DESC"
        }
        val args = if (folderId.isNullOrBlank()) null else arrayOf(folderId)
        writable().rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                list += UserFavorite(
                    folderId = c.getString(c.getColumnIndexOrThrow("folder_id")),
                    itemType = c.getString(c.getColumnIndexOrThrow("item_type")),
                    itemId = c.getString(c.getColumnIndexOrThrow("item_id")),
                    title = c.getString(c.getColumnIndexOrThrow("title")),
                    subtitle = c.getString(c.getColumnIndexOrThrow("subtitle")),
                    createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"))
                )
            }
        }
        return list
    }

    fun recordHistory(itemType: String, itemId: String, title: String, subtitle: String) {
        val cv = ContentValues().apply {
            put("item_type", itemType)
            put("item_id", itemId)
            put("title", title)
            put("subtitle", subtitle)
            put("visited_at", System.currentTimeMillis() / 1000)
        }
        writable().insertWithOnConflict("user_history", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getHistory(limit: Int = 50): List<UserHistory> {
        val list = mutableListOf<UserHistory>()
        writable().rawQuery("SELECT * FROM user_history ORDER BY visited_at DESC LIMIT ?", arrayOf(limit.toString())).use { c ->
            while (c.moveToNext()) {
                list += UserHistory(
                    itemType = c.getString(c.getColumnIndexOrThrow("item_type")),
                    itemId = c.getString(c.getColumnIndexOrThrow("item_id")),
                    title = c.getString(c.getColumnIndexOrThrow("title")),
                    subtitle = c.getString(c.getColumnIndexOrThrow("subtitle")),
                    visitedAt = c.getLong(c.getColumnIndexOrThrow("visited_at"))
                )
            }
        }
        return list
    }

    fun saveBookProgress(bookId: String, chapterId: String, chapterTitle: String, scrollRatio: Float = 0f) {
        val cv = ContentValues().apply {
            put("book_id", bookId)
            put("chapter_id", chapterId)
            put("chapter_title", chapterTitle)
            put("scroll_ratio", scrollRatio)
            put("updated_at", System.currentTimeMillis() / 1000)
        }
        writable().insertWithOnConflict("user_book_progress", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getBookProgressList(): List<BookProgress> {
        val list = mutableListOf<BookProgress>()
        writable().rawQuery(
            """SELECT p.book_id, COALESCE(b.title, p.book_id), p.chapter_id, p.chapter_title, p.scroll_ratio, p.updated_at
               FROM user_book_progress p LEFT JOIN books b ON p.book_id = b.id
               ORDER BY p.updated_at DESC""",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list += BookProgress(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getFloat(4), c.getLong(5))
            }
        }
        return list
    }

    // ==================== WebDAV & JSON 跨端同步导出/导入 ====================

    fun exportUserDataJson(): String {
        val root = JSONObject()
        root.put("schema", "manjuan-sync-v1")
        root.put("exportedAt", System.currentTimeMillis() / 1000)

        val foldersArr = JSONArray()
        getFolders().forEach { f ->
            foldersArr.put(JSONObject().apply {
                put("id", f.id)
                put("name", f.name)
                put("createdAt", f.createdAt)
            })
        }
        root.put("folders", foldersArr)

        val favsArr = JSONArray()
        getFavorites().forEach { fav ->
            favsArr.put(JSONObject().apply {
                put("folderId", fav.folderId)
                put("itemType", fav.itemType)
                put("itemId", fav.itemId)
                put("title", fav.title)
                put("subtitle", fav.subtitle)
                put("createdAt", fav.createdAt)
            })
        }
        root.put("favorites", favsArr)

        val progArr = JSONArray()
        getBookProgressList().forEach { p ->
            progArr.put(JSONObject().apply {
                put("bookId", p.bookId)
                put("chapterId", p.chapterId)
                put("chapterTitle", p.chapterTitle)
                put("scrollRatio", p.scrollRatio.toDouble())
                put("updatedAt", p.updatedAt)
            })
        }
        root.put("bookProgress", progArr)
        return root.toString(2)
    }

    fun importUserDataJson(jsonStr: String): Pair<Int, Int> {
        val root = JSONObject(jsonStr)
        var favCount = 0
        var progCount = 0
        val d = writable()
        d.beginTransaction()
        try {
            root.optJSONArray("folders")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val cv = ContentValues().apply {
                        put("id", o.getString("id"))
                        put("name", o.getString("name"))
                        put("created_at", o.optLong("createdAt", 0))
                    }
                    d.insertWithOnConflict("user_folders", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
            root.optJSONArray("favorites")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val cv = ContentValues().apply {
                        put("folder_id", o.optString("folderId", "default"))
                        put("item_type", o.getString("itemType"))
                        put("item_id", o.getString("itemId"))
                        put("title", o.optString("title", ""))
                        put("subtitle", o.optString("subtitle", ""))
                        put("created_at", o.optLong("createdAt", 0))
                    }
                    d.insertWithOnConflict("user_favorites", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                    favCount++
                }
            }
            root.optJSONArray("bookProgress")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val cv = ContentValues().apply {
                        put("book_id", o.getString("bookId"))
                        put("chapter_id", o.optString("chapterId", ""))
                        put("chapter_title", o.optString("chapterTitle", ""))
                        put("scroll_ratio", o.optDouble("scrollRatio", 0.0).toFloat())
                        put("updated_at", o.optLong("updatedAt", 0))
                    }
                    d.insertWithOnConflict("user_book_progress", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                    progCount++
                }
            }
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
        return favCount to progCount
    }

    fun getDatabaseStats(): Triple<Int, Int, Long> {
        var poems = 0
        var chapters = 0
        writable().rawQuery("SELECT COUNT(*) FROM poems", null).use { if (it.moveToFirst()) poems = it.getInt(0) }
        writable().rawQuery("SELECT COUNT(*) FROM book_chapters WHERE is_full_fetched = 1", null).use { if (it.moveToFirst()) chapters = it.getInt(0) }
        return Triple(poems, chapters, dbFile.length())
    }
}
