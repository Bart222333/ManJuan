#!/usr/bin/env python3
"""
漫卷 (ManJuan) 离线核心 SQLite 种子库构建脚本
- 100% 载入官方 IPA 提取的 1,816 位作者与 333 部古籍索引
- 温和并发抓取古文岛经典选集（唐诗三百首、宋词三百首、古文观止/必背选篇等）、
  精选名句、核心入门古籍全文（论语、老子/道德经、大学、中庸、孙子兵法）与高频古汉语字词
- 支持断点续跑，可随时再次运行扩充离线库
"""

import argparse
import concurrent.futures
import html as html_lib
import json
import os
import re
import sqlite3
import sys
import time
import urllib.parse
import urllib.request

BASE_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SCHEMA_PATH = os.path.join(BASE_DIR, "shared", "db", "schema.sql")
DATA_DIR = os.path.join(BASE_DIR, "shared", "assets", "data")
DB_PATH = os.path.join(BASE_DIR, "shared", "db", "manjuan_seed.db")

HEADERS = {
    "User-Agent": "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36",
    "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
    "Accept-Language": "zh-CN,zh;q=0.9",
}


def fetch_text(url: str, retries: int = 2, timeout: int = 12) -> str:
    for attempt in range(retries + 1):
        try:
            req = urllib.request.Request(url, headers=HEADERS)
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                return resp.read().decode("utf-8", errors="ignore")
        except Exception:
            if attempt < retries:
                time.sleep(0.6 * (attempt + 1))
    return ""


def strip_tags(s: str) -> str:
    if not s:
        return ""
    s = re.sub(r"<br\s*/?>", "\n", s, flags=re.I)
    s = re.sub(r"</p\s*>", "\n", s, flags=re.I)
    s = re.sub(r"<[^>]+>", "", s)
    s = html_lib.unescape(s)
    lines = [line.strip() for line in s.splitlines()]
    return "\n".join([l for l in lines if l]).strip()


def init_db(conn: sqlite3.Connection):
    with open(SCHEMA_PATH, "r", encoding="utf-8") as f:
        conn.executescript(f.read())
    conn.commit()


def import_ipa_indexes(conn: sqlite3.Connection):
    """导入 1,816 位作者与 333 部古籍官方索引"""
    authors_file = os.path.join(DATA_DIR, "authors.json")
    books_file = os.path.join(DATA_DIR, "books.json")

    with open(authors_file, "r", encoding="utf-8") as f:
        authors_data = json.load(f)
    order = 0
    for group in authors_data:
        dynasty = group.get("key", "")
        for item in group.get("value", "").split(","):
            if "|" not in item:
                continue
            name, aid = item.split("|", 1)
            order += 1
            conn.execute(
                """INSERT OR IGNORE INTO authors (id, name, dynasty, sort_order)
                   VALUES (?, ?, ?, ?)""",
                (aid.strip(), name.strip(), dynasty.strip(), order),
            )

    with open(books_file, "r", encoding="utf-8") as f:
        books_data = json.load(f)
    b_order = 0
    for group in books_data:
        category = group.get("key", "")
        for item in group.get("value", "").split(","):
            if "|" not in item:
                continue
            title, bid = item.split("|", 1)
            b_order += 1
            conn.execute(
                """INSERT OR IGNORE INTO books (id, title, category, sort_order)
                   VALUES (?, ?, ?, ?)""",
                (bid.strip(), title.strip(), category.strip(), b_order),
            )
    conn.commit()
    print(f"[索引] 已载入 {order} 位作者、{b_order} 部古籍目录。")


def parse_pinyin_html(raw: str) -> str:
    """将 /nocdn/ajaxshiwenDetailCont.aspx?value=yin 解析为紧凑 JSON"""
    if not raw or "pinyinContson" not in raw:
        return ""
    m = re.search(r'<div class="pinyinContson">(.*?)</div>', raw, re.S)
    if not m:
        return ""
    body = m.group(1)
    lines_out = []
    for seg in re.split(r"<br\s*/?>", body, flags=re.I):
        pairs = re.findall(
            r'<span class="pinyin">(.*?)</span><span class="hanzi"[^>]*>(.*?)</span>',
            seg,
            re.S,
        )
        if pairs:
            lines_out.append(
                [{"p": html_lib.unescape(p).strip(), "h": html_lib.unescape(h).strip()} for p, h in pairs]
            )
    return json.dumps(lines_out, ensure_ascii=False, separators=(",", ":")) if lines_out else ""


def parse_poem_detail(poem_id: str, collection_name: str = "") -> dict | None:
    url = f"https://www.guwendao.net/shiwenv_{poem_id}.aspx"
    h = fetch_text(url)
    if not h or "zhengwen" not in h:
        return None

    title_m = re.search(r'<div id="zhengwen[^"]*">.*?<h1[^>]*>(.*?)</h1>', h, re.S)
    title = strip_tags(title_m.group(1)) if title_m else ""
    if not title:
        return None

    source_m = re.search(r'<div id="zhengwen[^"]*">.*?<p class="source">(.*?)</p>', h, re.S)
    author, dynasty, author_id = "", "", ""
    if source_m:
        s_html = source_m.group(1)
        a_links = re.findall(r"<a[^>]*>(.*?)</a>", s_html, re.S)
        if len(a_links) >= 1:
            author = strip_tags(a_links[0])
        if len(a_links) >= 2:
            dynasty = strip_tags(a_links[1]).strip("〔〕[] ")
        aid_m = re.search(r'/authorv_([a-zA-Z0-9]+)\.aspx', s_html)
        if aid_m:
            author_id = aid_m.group(1)

    cont_m = re.search(r'<div class="contson"[^>]*>(.*?)</div>', h, re.S)
    content = strip_tags(cont_m.group(1)) if cont_m else ""

    # 译文与注释（优先取 fanyiquan 完整版）
    translation, annotation = "", ""
    fy_m = re.search(r'<div id="fanyiquan\d+"[^>]*>(.*?)</div>\s*</div>', h, re.S)
    if not fy_m:
        fy_m = re.search(r'<div class="contyishang">.*?译文及注释.*?(<p>.*?)</div>\s*</div>', h, re.S)
    if fy_m:
        fy_block = fy_m.group(1)
        yi_m = re.search(r"<strong>译文</strong>(.*?)(?:<p><strong>注释</strong>|</p>\s*<p><strong>注释|$)", fy_block, re.S)
        zhu_m = re.search(r"<strong>注释</strong>(.*?)(?:<div style=\"text-align:center|参考资料|$)", fy_block, re.S)
        if yi_m:
            translation = strip_tags(yi_m.group(1))
        if zhu_m:
            annotation = strip_tags(zhu_m.group(1))
        if not translation and not annotation:
            translation = strip_tags(fy_block)

    # 创作背景
    bg_m = re.search(r'<h2><span[^>]*>创作背景</span></h2>.*?</div>(.*?)</div>\s*</div>', h, re.S)
    background = strip_tags(bg_m.group(1)) if bg_m else ""

    # 赏析（优先取 shangxiquan 完整版，否则取简析）
    appreciation = ""
    sx_blocks = re.findall(r'<div id="shangxiquan\d+"[^>]*>(.*?)<div style="text-align:center', h, re.S)
    if sx_blocks:
        appreciation = "\n\n".join(strip_tags(b) for b in sx_blocks[:2])
    else:
        jx_m = re.search(r'<h2><span[^>]*>(?:简析|赏析)</span></h2>.*?</div>(.*?)</div>\s*</div>', h, re.S)
        if jx_m:
            appreciation = strip_tags(jx_m.group(1))

    # 标签
    tags_m = re.search(r'<div class="tag">(.*?)</div>', h, re.S)
    tags = ",".join(strip_tags(t) for t in re.findall(r"<a[^>]*>(.*?)</a>", tags_m.group(1), re.S)) if tags_m else ""

    # 音频 MP3 直链
    audio_url = ""
    app_audio_url = ""
    mp3s = re.findall(r"https://[^\"']+\.mp3", h)
    for mp3 in mp3s:
        if "/song/shiwen/" in mp3 or "/song/author/" in mp3:
            if not audio_url:
                audio_url = mp3
        elif "/song/shangxi/" in mp3 or "/song/fanyi/" in mp3:
            if not app_audio_url:
                app_audio_url = mp3
    if not audio_url:
        # 检查原文朗读播放按钮
        pm = re.search(r"PlayShiwen\([^)]*'(https://[^']+\.mp3)'", h)
        if pm:
            audio_url = pm.group(1)

    # 逐字拼音（仅对较短诗词抓，避免长篇古文耗时）
    pinyin_json = ""
    if len(content) <= 450:
        py_raw = fetch_text(f"https://www.guwendao.net/nocdn/ajaxshiwenDetailCont.aspx?id={poem_id}&value=yin", retries=1)
        pinyin_json = parse_pinyin_html(py_raw)

    return {
        "id": poem_id,
        "title": title,
        "author": author,
        "author_id": author_id,
        "dynasty": dynasty,
        "content": content,
        "pinyin_json": pinyin_json,
        "translation": translation,
        "annotation": annotation,
        "appreciation": appreciation,
        "background": background,
        "tags": tags,
        "collections": collection_name,
        "audio_url": audio_url,
        "appreciation_audio_url": app_audio_url,
    }


def crawl_collections(conn: sqlite3.Connection, max_per_col: int):
    collections = [
        ("唐诗三百首", "/gushi/tangshi.aspx"),
        ("宋词三百首", "/gushi/songsan.aspx"),
        ("小学必背", "/gushi/xiaoxue.aspx"),
        ("初中必背", "/gushi/chuzhong.aspx"),
        ("高中必背", "/gushi/gaozhong.aspx"),
        ("诗经", "/gushi/shijing.aspx"),
        ("楚辞", "/gushi/chuci.aspx"),
        ("乐府", "/gushi/yuefu.aspx"),
    ]
    id_to_cols: dict[str, list[str]] = {}
    for col_name, path in collections:
        h = fetch_text("https://www.guwendao.net" + path)
        ids = []
        seen = set()
        for pid in re.findall(r'/shiwenv_([a-zA-Z0-9]+)\.aspx', h):
            if pid not in seen:
                seen.add(pid)
                ids.append(pid)
        selected = ids[:max_per_col]
        print(f"[选集] {col_name}: 发现 {len(ids)} 篇，纳入 {len(selected)} 篇")
        for pid in selected:
            id_to_cols.setdefault(pid, []).append(col_name)

    existing = {
        row[0] for row in conn.execute("SELECT id FROM poems WHERE is_full_fetched = 1").fetchall()
    }
    to_fetch = [(pid, ",".join(cols)) for pid, cols in id_to_cols.items() if pid not in existing]
    print(f"[诗文] 需抓取 {len(to_fetch)} 篇（已存在 {len(existing)} 篇）...")

    done = 0
    now = int(time.time())
    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as ex:
        fut_map = {ex.submit(parse_poem_detail, pid, cols): (pid, cols) for pid, cols in to_fetch}
        for fut in concurrent.futures.as_completed(fut_map):
            res = fut.result()
            if res:
                conn.execute(
                    """INSERT OR REPLACE INTO poems
                       (id, title, author, author_id, dynasty, content, pinyin_json,
                        translation, annotation, appreciation, background, tags,
                        collections, audio_url, appreciation_audio_url, is_full_fetched, updated_at)
                       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?)""",
                    (
                        res["id"], res["title"], res["author"], res["author_id"], res["dynasty"],
                        res["content"], res["pinyin_json"], res["translation"], res["annotation"],
                        res["appreciation"], res["background"], res["tags"], res["collections"],
                        res["audio_url"], res["appreciation_audio_url"], now,
                    ),
                )
                done += 1
                if done % 30 == 0:
                    conn.commit()
                    print(f"  -> 已入库诗文 {done}/{len(to_fetch)}")
    conn.commit()
    print(f"[诗文] 完成入库 {done} 篇。")


def crawl_mingju(conn: sqlite3.Connection, pages: int = 8):
    themes = [
        ("精选", ""),
        ("抒情", "抒情"),
        ("四季", "四季"),
        ("山水", "山水"),
        ("励志", "励志"),
        ("哲理", "哲理"),
    ]
    order = 0
    for theme_name, c_param in themes:
        page_count = pages if not c_param else 2
        for p in range(1, page_count + 1):
            qs = f"p={p}" + (f"&c={urllib.parse.quote(c_param)}" if c_param else "")
            h = fetch_text(f"https://www.guwendao.net/mingjus/default.aspx?{qs}")
            pairs = re.findall(
                r'<a[^>]*href="/mingju/juv_([a-zA-Z0-9]+)\.aspx"[^>]*>(.*?)</a>.*?<a[^>]*href="/shiwenv_([a-zA-Z0-9]+)\.aspx"[^>]*>(.*?)</a>',
                h,
                re.S,
            )
            for jid, qtext, pid, src in pairs:
                order += 1
                src_clean = strip_tags(src)
                author, ptitle = "", src_clean
                if "《" in src_clean:
                    parts = src_clean.split("《", 1)
                    author = parts[0].strip()
                    ptitle = "《" + parts[1].strip()
                conn.execute(
                    """INSERT OR REPLACE INTO mingju (id, content, poem_id, poem_title, author, theme, sort_order)
                       VALUES (?, ?, ?, ?, ?, ?, ?)""",
                    (jid, strip_tags(qtext), pid, ptitle, author, theme_name, order),
                )
    conn.commit()
    print(f"[名句] 已入库 {order} 条名句。")


def crawl_core_books(conn: sqlite3.Connection):
    """预抓 5 部经典入门古籍全文（论语、老子、大学、中庸、孙子兵法）"""
    core_book_ids = [
        "1bd76a1c3d01",  # 论语 (20篇)
        "db8fe8b5a11f",  # 老子/道德经
        "758ff5e03b31",  # 大学
        "5d65674dd97e",  # 中庸
        "c412f1d0ea81",  # 孙子兵法 (13篇)
    ]
    for bid in core_book_ids:
        bh = fetch_text(f"https://www.guwendao.net/guwen/book_{bid}.aspx")
        if not bh:
            continue
        intro_m = re.search(r'<div class="cont">.*?<p[^>]*>(.*?)</p>', bh, re.S)
        intro = strip_tags(intro_m.group(1)) if intro_m else ""
        chapters = re.findall(r'href="/guwen/bookv_([a-zA-Z0-9]+)\.aspx"[^>]*>(.*?)</a>', bh, re.S)
        if not chapters:
            continue
        conn.execute(
            "UPDATE books SET intro=?, chapter_count=?, is_cached=1 WHERE id=?",
            (intro, len(chapters), bid),
        )
        # 抓取各章正文
        def fetch_chapter(idx_cid_title):
            idx, cid, ctitle = idx_cid_title
            ch_html = fetch_text(f"https://www.guwendao.net/guwen/bookv_{cid}.aspx")
            cont_m = re.search(r'<div class="contson"[^>]*>(.*?)</div>', ch_html, re.S)
            content = strip_tags(cont_m.group(1)) if cont_m else ""
            fy_m = re.search(r'<div class="shisoncont"[^>]*>(.*?)</div>', ch_html, re.S)
            trans = strip_tags(fy_m.group(1)) if fy_m else ""
            mp3_m = re.search(r"(https://[^\"']+\.mp3)", ch_html)
            audio = mp3_m.group(1) if mp3_m else ""
            return (cid, bid, "", strip_tags(ctitle), idx + 1, content, trans, audio)

        with concurrent.futures.ThreadPoolExecutor(max_workers=6) as ex:
            results = list(ex.map(fetch_chapter, [(i, c[0], c[1]) for i, c in enumerate(chapters)]))
        for row in results:
            conn.execute(
                """INSERT OR REPLACE INTO book_chapters
                   (id, book_id, section_name, title, sort_order, content, translation, audio_url, is_full_fetched)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1)""",
                row,
            )
        conn.commit()
        print(f"[古籍] 已整书离线入库 book={bid} ({len(results)} 章)")


def crawl_top_authors(conn: sqlite3.Connection, limit: int = 60):
    """补充前 60 位热门诗人的详细生平简介与头像"""
    rows = conn.execute(
        "SELECT id, name FROM authors WHERE is_full_fetched = 0 ORDER BY sort_order ASC LIMIT ?",
        (limit,),
    ).fetchall()

    def fetch_author(aid_name):
        aid, name = aid_name
        h = fetch_text(f"https://www.guwendao.net/authorv_{aid}.aspx", retries=1)
        if not h:
            return None
        bio_m = re.search(r'<div class="cont">.*?<p[^>]*>(.*?)</p>', h, re.S)
        bio = strip_tags(bio_m.group(1)) if bio_m else ""
        img_m = re.search(r'(https://defaultziyuan\.gushiwen\.cn/authorImg300/[^"\']+)', h)
        avatar = img_m.group(1) if img_m else ""
        return (bio, avatar, aid)

    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as ex:
        for res in ex.map(fetch_author, rows):
            if res:
                conn.execute(
                    "UPDATE authors SET bio=?, avatar_url=?, is_full_fetched=1 WHERE id=?",
                    res,
                )
    conn.commit()
    print(f"[作者] 已补全前 {len(rows)} 位热门作者生平与头像。")


def crawl_common_zici(conn: sqlite3.Connection):
    """抓取古文岛字词首页推荐的高频古汉语字词"""
    h = fetch_text("https://www.guwendao.net/zici/")
    terms = re.findall(r'/zici/search\.aspx\?value=([^"&]+)', h)
    uniq = []
    seen = set()
    for t in terms:
        decoded = urllib.parse.unquote(t).strip()
        if decoded and decoded not in seen:
            seen.add(decoded)
            uniq.append(decoded)
    for extra in ["寥落", "行宫", "逡巡", "白蘋", "须臾", "踟蹰", "氤氲", "须眉", "青衫", "须知", "苍茫", "沧桑"]:
        if extra not in seen:
            uniq.append(extra)
            seen.add(extra)

    def fetch_zici(term):
        zh = fetch_text(f"https://www.guwendao.net/zici/search.aspx?value={urllib.parse.quote(term)}", retries=1)
        if not zh:
            return None
        py_m = re.search(r'class="[^"]*pinyin[^"]*"[^>]*>(.*?)</', zh, re.S)
        pinyin = strip_tags(py_m.group(1)) if py_m else ""
        blocks = re.findall(r'<div class="block-content"[^>]*>(.*?)</div>', zh, re.S)
        defn = "\n".join(strip_tags(b) for b in blocks[:3]).strip()
        if not defn:
            # fallback
            p_blocks = re.findall(r'<div class="content"[^>]*>(.*?)</div>', zh, re.S)
            defn = "\n".join(strip_tags(b) for b in p_blocks[:2]).strip()
        return (term, pinyin, defn[:1500])

    count = 0
    with concurrent.futures.ThreadPoolExecutor(max_workers=6) as ex:
        for res in ex.map(fetch_zici, uniq[:60]):
            if res and res[2]:
                conn.execute(
                    "INSERT OR REPLACE INTO zici (term, pinyin, definition, is_full_fetched) VALUES (?, ?, ?, 1)",
                    res,
                )
                count += 1
    conn.commit()
    print(f"[字词] 已入库 {count} 条高频古汉语字词。")


def main():
    parser = argparse.ArgumentParser(description="构建漫卷离线核心 SQLite 种子库")
    parser.add_argument("--max-per-col", type=int, default=60, help="每个经典选集抓取上限（默认60，--expand可设400全抓）")
    parser.add_argument("--expand", action="store_true", help="扩展模式：抓取各选集全部篇目（约1500+篇）")
    args = parser.parse_args()

    max_per_col = 400 if args.expand else args.max_per_col
    os.makedirs(os.path.dirname(DB_PATH), exist_ok=True)
    conn = sqlite3.connect(DB_PATH)
    init_db(conn)
    import_ipa_indexes(conn)
    crawl_collections(conn, max_per_col=max_per_col)
    crawl_mingju(conn, pages=5 if not args.expand else 15)
    crawl_core_books(conn)
    crawl_top_authors(conn, limit=60 if not args.expand else 200)
    crawl_common_zici(conn)

    conn.execute("VACUUM")
    conn.close()
    size_mb = os.path.getsize(DB_PATH) / (1024 * 1024)
    print(f"\n✅ 种子库构建完成: {DB_PATH} ({size_mb:.2f} MB)")


if __name__ == "__main__":
    main()
