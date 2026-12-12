-- 漫卷 (ManJuan) 跨端统一 SQLite Schema
-- Android (SQLiteDatabase) 与 iOS (SQLite3) 共用同一数据文件 manjuan_seed.db

PRAGMA journal_mode = WAL;
PRAGMA synchronous = NORMAL;

-- 1. 诗文表
CREATE TABLE IF NOT EXISTS poems (
    id TEXT PRIMARY KEY,
    title TEXT NOT NULL,
    author TEXT NOT NULL DEFAULT '',
    author_id TEXT NOT NULL DEFAULT '',
    dynasty TEXT NOT NULL DEFAULT '',
    content TEXT NOT NULL DEFAULT '',
    pinyin_json TEXT NOT NULL DEFAULT '',      -- JSON: [[{"p":"xíng","h":"行"}, ...], ...]
    translation TEXT NOT NULL DEFAULT '',
    annotation TEXT NOT NULL DEFAULT '',
    appreciation TEXT NOT NULL DEFAULT '',
    background TEXT NOT NULL DEFAULT '',
    tags TEXT NOT NULL DEFAULT '',             -- 逗号分隔题材标签
    collections TEXT NOT NULL DEFAULT '',      -- 逗号分隔选集名，如 "唐诗三百首,高中必背"
    audio_url TEXT NOT NULL DEFAULT '',
    appreciation_audio_url TEXT NOT NULL DEFAULT '',
    is_full_fetched INTEGER NOT NULL DEFAULT 0,
    updated_at INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_poems_dynasty ON poems(dynasty);
CREATE INDEX IF NOT EXISTS idx_poems_author ON poems(author);
CREATE INDEX IF NOT EXISTS idx_poems_collections ON poems(collections);

-- 2. 名句表
CREATE TABLE IF NOT EXISTS mingju (
    id TEXT PRIMARY KEY,
    content TEXT NOT NULL,
    poem_id TEXT NOT NULL DEFAULT '',
    poem_title TEXT NOT NULL DEFAULT '',
    author TEXT NOT NULL DEFAULT '',
    theme TEXT NOT NULL DEFAULT '精选',
    sort_order INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_mingju_theme ON mingju(theme);

-- 3. 作者表（预置 12 朝代 1816 位作者）
CREATE TABLE IF NOT EXISTS authors (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    dynasty TEXT NOT NULL DEFAULT '',
    bio TEXT NOT NULL DEFAULT '',
    avatar_url TEXT NOT NULL DEFAULT '',
    poem_count INTEGER NOT NULL DEFAULT 0,
    sort_order INTEGER NOT NULL DEFAULT 0,
    is_full_fetched INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_authors_dynasty ON authors(dynasty);
CREATE INDEX IF NOT EXISTS idx_authors_name ON authors(name);

-- 4. 古籍书目表（预置经史子集 333 部古籍）
CREATE TABLE IF NOT EXISTS books (
    id TEXT PRIMARY KEY,
    title TEXT NOT NULL,
    category TEXT NOT NULL DEFAULT '',         -- 经部/史部/子部/集部
    author TEXT NOT NULL DEFAULT '',
    intro TEXT NOT NULL DEFAULT '',
    cover_url TEXT NOT NULL DEFAULT '',
    chapter_count INTEGER NOT NULL DEFAULT 0,
    is_cached INTEGER NOT NULL DEFAULT 0,
    sort_order INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_books_category ON books(category);

-- 5. 古籍章节表
CREATE TABLE IF NOT EXISTS book_chapters (
    id TEXT PRIMARY KEY,
    book_id TEXT NOT NULL,
    section_name TEXT NOT NULL DEFAULT '',
    title TEXT NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    content TEXT NOT NULL DEFAULT '',
    translation TEXT NOT NULL DEFAULT '',
    audio_url TEXT NOT NULL DEFAULT '',
    is_full_fetched INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_book_chapters_book ON book_chapters(book_id, sort_order);

-- 6. 古汉语字词表
CREATE TABLE IF NOT EXISTS zici (
    term TEXT PRIMARY KEY,
    pinyin TEXT NOT NULL DEFAULT '',
    definition TEXT NOT NULL DEFAULT '',
    examples TEXT NOT NULL DEFAULT '',
    is_full_fetched INTEGER NOT NULL DEFAULT 0
);

-- 7. 用户个人数据表（用于收藏诗单、阅读历史、古籍断点与 WebDAV/JSON 同步）
CREATE TABLE IF NOT EXISTS user_folders (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    created_at INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS user_favorites (
    folder_id TEXT NOT NULL,
    item_type TEXT NOT NULL,                   -- poem | mingju | book
    item_id TEXT NOT NULL,
    title TEXT NOT NULL DEFAULT '',
    subtitle TEXT NOT NULL DEFAULT '',
    created_at INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (folder_id, item_type, item_id)
);

CREATE TABLE IF NOT EXISTS user_history (
    item_type TEXT NOT NULL,
    item_id TEXT NOT NULL,
    title TEXT NOT NULL DEFAULT '',
    subtitle TEXT NOT NULL DEFAULT '',
    visited_at INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (item_type, item_id)
);

CREATE TABLE IF NOT EXISTS user_book_progress (
    book_id TEXT PRIMARY KEY,
    chapter_id TEXT NOT NULL DEFAULT '',
    chapter_title TEXT NOT NULL DEFAULT '',
    scroll_ratio REAL NOT NULL DEFAULT 0.0,
    updated_at INTEGER NOT NULL DEFAULT 0
);

INSERT OR IGNORE INTO user_folders (id, name, created_at) VALUES ('default', '默认收藏', 0);
