package com.manjuan.android.network

import com.manjuan.android.data.BookChapter
import com.manjuan.android.data.FeedIllustration
import com.manjuan.android.data.Mingju
import com.manjuan.android.data.Poem
import com.manjuan.android.data.Zici
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * 古文岛 (guwendao.net) 实时直连解析客户端
 * 负责：推荐流刷新、未收录诗文与逐字拼音/译注赏析补全、古籍目录与整书离线下载、作者生平、划词查古汉语字词。
 */
class GuwendaoClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private fun getHtml(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/128.0.0.0 Mobile Safari/537.36")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return ""
            return resp.body?.string().orEmpty()
        }
    }

    /** 拉取首页推荐流（同时提取诗人头像与诗意插画） */
    suspend fun fetchRecommendationsWithArt(page: Int = 1): Pair<List<Poem>, List<FeedIllustration>> = withContext(Dispatchers.IO) {
        val html = getHtml("https://www.guwendao.net/default_$page.aspx")
        if (html.isBlank()) return@withContext (emptyList<Poem>() to emptyList())
        val doc = Jsoup.parse(html)
        val result = mutableListOf<Poem>()
        val illustrations = mutableListOf<FeedIllustration>()

        doc.select("div.sons").forEach { card ->
            val contImg = card.selectFirst("div.contImg")
            if (contImg != null) {
                val imgUrl = contImg.selectFirst("img")?.attr("src").orEmpty()
                val info = contImg.selectFirst("div.info")?.text()?.trim().orEmpty()
                val cap = contImg.selectFirst("div.jucount")?.text()?.trim().orEmpty()
                val srcEl = contImg.selectFirst("div.sourceimg a")
                val source = srcEl?.text()?.trim().orEmpty()
                val pid = Regex("shiwenv_([a-zA-Z0-9]+)\\.aspx").find(srcEl?.attr("href").orEmpty())?.groupValues?.get(1).orEmpty()
                if (imgUrl.isNotBlank()) {
                    illustrations += FeedIllustration(
                        imageUrl = imgUrl,
                        info = info,
                        caption = cap,
                        source = source,
                        poemId = pid
                    )
                }
                return@forEach
            }
            val link = card.selectFirst("a[href^=/shiwenv_]") ?: return@forEach
            val id = Regex("shiwenv_([a-zA-Z0-9]+)\\.aspx").find(link.attr("href"))?.groupValues?.get(1) ?: return@forEach
            val title = link.text().trim()
            val sourceLinks = card.select("p.source a")
            val author = sourceLinks.getOrNull(0)?.text()?.trim().orEmpty()
            val dynasty = sourceLinks.getOrNull(1)?.text()?.trim()?.trim('〔', '〕', '[', ']').orEmpty()
            val avatarUrl = card.selectFirst("p.source img[src*=authorImg]")?.attr("src").orEmpty()
            val contentEl = card.selectFirst("div.contson")
            val content = contentEl?.html()?.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                ?.let { Jsoup.parse(it).text() }?.trim().orEmpty()
            val tags = card.select("div.tag a").joinToString("  ") { it.text().trim() }
            if (title.isNotBlank() && content.isNotBlank()) {
                result += Poem(
                    id = id,
                    title = title,
                    author = author,
                    dynasty = dynasty,
                    content = content,
                    tags = tags,
                    avatarUrl = avatarUrl
                )
            }
        }
        if (illustrations.isEmpty()) {
            Regex("https://defaultziyuan\\.gushiwen\\.cn/mingjuImg/[A-Za-z0-9]+\\.jpg")
                .findAll(html).map { it.value }.distinct().forEach { url ->
                    illustrations += FeedIllustration(imageUrl = url)
                }
        }
        result to illustrations
    }

    suspend fun fetchRecommendations(page: Int = 1): List<Poem> = fetchRecommendationsWithArt(page).first

    /** 拉取单篇诗文完整详情（原文 + 逐字拼音 + 译文注释 + 创作背景 + 赏析 + 音频 MP3） */
    suspend fun fetchPoemDetail(poemId: String): Poem? = withContext(Dispatchers.IO) {
        val html = getHtml("https://www.guwendao.net/shiwenv_$poemId.aspx")
        if (html.isBlank()) return@withContext null
        val doc = Jsoup.parse(html)
        val mainBlock = doc.selectFirst("div[id^=zhengwen]") ?: doc
        val title = mainBlock.selectFirst("h1")?.text()?.trim().orEmpty()
        if (title.isBlank()) return@withContext null

        val sourceLinks = mainBlock.select("p.source a")
        val author = sourceLinks.getOrNull(0)?.text()?.trim().orEmpty()
        val dynasty = sourceLinks.getOrNull(1)?.text()?.trim()?.trim('〔', '〕', '[', ']').orEmpty()
        val authorHref = sourceLinks.getOrNull(0)?.attr("href").orEmpty()
        val authorId = Regex("authorv_([a-zA-Z0-9]+)\\.aspx").find(authorHref)?.groupValues?.get(1).orEmpty()

        val contEl = mainBlock.selectFirst("div.contson")
        val content = cleanHtmlWithNewlines(contEl?.html().orEmpty())

        // 译文与注释（优先取隐藏的全文 fanyiquan）
        val fyBlock = doc.selectFirst("div[id^=fanyiquan]") ?: doc.selectFirst("div.contyishang")
        var translation = ""
        var annotation = ""
        if (fyBlock != null) {
            val rawFy = fyBlock.html()
            val yiMatch = Regex("<strong>译文</strong>(.*?)(?:<strong>注释</strong>|$)", RegexOption.DOT_MATCHES_ALL).find(rawFy)
            val zhuMatch = Regex("<strong>注释</strong>(.*?)(?:参考资料|收起|$)", RegexOption.DOT_MATCHES_ALL).find(rawFy)
            translation = cleanHtmlWithNewlines(yiMatch?.groupValues?.get(1).orEmpty())
            annotation = cleanHtmlWithNewlines(zhuMatch?.groupValues?.get(1).orEmpty())
            if (translation.isBlank() && annotation.isBlank()) {
                translation = cleanHtmlWithNewlines(rawFy)
            }
        }

        // 创作背景 & 赏析
        var background = ""
        val appreciations = mutableListOf<String>()
        doc.select("div.contyishang").forEach { sec ->
            val heading = sec.selectFirst("h2")?.text()?.trim().orEmpty()
            val body = cleanHtmlWithNewlines(sec.select("p").joinToString("\n") { it.html() })
            if (heading.contains("背景") && background.isBlank()) {
                background = body
            } else if ((heading.contains("赏析") || heading.contains("简析")) && body.length > 20) {
                appreciations += body
            }
        }
        val appreciation = appreciations.distinct().maxByOrNull { it.length }.orEmpty()

        // 音频 MP3
        val mp3Matches = Regex("https://[^\"']+\\.mp3").findAll(html).map { it.value }.distinct().toList()
        val audioUrl = mp3Matches.firstOrNull { it.contains("/song/shiwen/") }
            ?: Regex("PlayShiwen\\([^)]*'(https://[^']+\\.mp3)'").find(html)?.groupValues?.get(1).orEmpty()
        val appAudioUrl = mp3Matches.firstOrNull { it.contains("/song/shangxi/") || it.contains("/song/fanyi/") }.orEmpty()

        // 逐字拼音接口
        val pinyinJson = if (content.length <= 500) fetchPinyinJson(poemId) else ""
        val tags = doc.select("div.tag a").joinToString(",") { it.text().trim() }

        Poem(
            id = poemId,
            title = title,
            author = author,
            authorId = authorId,
            dynasty = dynasty,
            content = content,
            pinyinJson = pinyinJson,
            translation = translation,
            annotation = annotation,
            appreciation = appreciation,
            background = background,
            tags = tags,
            audioUrl = audioUrl,
            appreciationAudioUrl = appAudioUrl,
            isFullFetched = true
        )
    }

    private fun fetchPinyinJson(poemId: String): String {
        val raw = getHtml("https://www.guwendao.net/nocdn/ajaxshiwenDetailCont.aspx?id=$poemId&value=yin")
        if (raw.isBlank() || !raw.contains("pinyinContson")) return ""
        val doc = Jsoup.parse(raw)
        val div = doc.selectFirst("div.pinyinContson") ?: return ""
        val linesHtml = div.html().split(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE))
        val root = JSONArray()
        for (lineHtml in linesHtml) {
            val lineDoc = Jsoup.parseBodyFragment(lineHtml)
            val lineArr = JSONArray()
            lineDoc.select("span").forEach { outer ->
                val py = outer.selectFirst("> span.pinyin")?.text()?.trim()
                val hz = outer.selectFirst("> span.hanzi")?.text()?.trim()
                if (py != null && hz != null) {
                    lineArr.put(JSONObject().apply {
                        put("p", py)
                        put("h", hz)
                    })
                }
            }
            if (lineArr.length() > 0) root.put(lineArr)
        }
        return if (root.length() > 0) root.toString() else ""
    }

    /** 拉取古籍目录 */
    suspend fun fetchBookToc(bookId: String): Pair<String, List<BookChapter>> = withContext(Dispatchers.IO) {
        val html = getHtml("https://www.guwendao.net/guwen/book_$bookId.aspx")
        if (html.isBlank()) return@withContext ("" to emptyList())
        val doc = Jsoup.parse(html)
        val intro = doc.selectFirst("div.cont p")?.text()?.trim().orEmpty()
        val chapters = mutableListOf<BookChapter>()
        var idx = 0
        doc.select("a[href^=/guwen/bookv_]").forEach { a ->
            val cid = Regex("bookv_([a-zA-Z0-9]+)\\.aspx").find(a.attr("href"))?.groupValues?.get(1) ?: return@forEach
            val title = a.text().trim()
            if (title.isNotBlank()) {
                idx++
                chapters += BookChapter(id = cid, bookId = bookId, title = title, sortOrder = idx)
            }
        }
        intro to chapters
    }

    /** 拉取古籍单章正文与译文 */
    suspend fun fetchBookChapter(bookId: String, chapter: BookChapter): BookChapter = withContext(Dispatchers.IO) {
        val html = getHtml("https://www.guwendao.net/guwen/bookv_${chapter.id}.aspx")
        if (html.isBlank()) return@withContext chapter
        val doc = Jsoup.parse(html)
        val content = cleanHtmlWithNewlines(doc.selectFirst("div.contson")?.html().orEmpty())
        val translation = cleanHtmlWithNewlines(doc.selectFirst("div.shisoncont")?.html().orEmpty())
        val audio = Regex("https://[^\"']+\\.mp3").find(html)?.value.orEmpty()
        chapter.copy(
            content = content,
            translation = translation,
            audioUrl = audio,
            isFullFetched = content.isNotBlank()
        )
    }

    /** 拉取作者生平与头像 */
    suspend fun fetchAuthorDetail(authorId: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        val html = getHtml("https://www.guwendao.net/authorv_$authorId.aspx")
        if (html.isBlank()) return@withContext null
        val doc = Jsoup.parse(html)
        val bio = doc.selectFirst("div.cont p")?.text()?.trim().orEmpty()
        val avatar = Regex("https://defaultziyuan\\.gushiwen\\.cn/authorImg300/[^\"']+").find(html)?.value.orEmpty()
        bio to avatar
    }

    /** 古汉语字词查询（正文划词联动 & 字词频道共用） */
    suspend fun fetchZici(term: String): Zici? = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(term.trim(), "UTF-8")
        val html = getHtml("https://www.guwendao.net/zici/search.aspx?value=$encoded")
        if (html.isBlank()) return@withContext null
        val doc = Jsoup.parse(html)
        val pinyin = doc.selectFirst("[class*=pinyin]")?.text()?.trim().orEmpty()
        val blocks = doc.select("div.block-content, div.content")
            .map { cleanHtmlWithNewlines(it.html()) }
            .filter { it.length > 4 }
            .distinct()
            .take(3)
        val definition = blocks.joinToString("\n\n").take(1800)
        if (definition.isBlank()) null else Zici(term = term.trim(), pinyin = pinyin, definition = definition)
    }

    /** 在线全文搜索兜底 */
    suspend fun searchOnlinePoems(query: String): List<Poem> = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val html = getHtml("https://www.guwendao.net/search.aspx?value=$encoded")
        if (html.isBlank()) return@withContext emptyList()
        val doc = Jsoup.parse(html)
        val list = mutableListOf<Poem>()
        doc.select("div.sons").forEach { card ->
            val link = card.selectFirst("a[href^=/shiwenv_]") ?: return@forEach
            val id = Regex("shiwenv_([a-zA-Z0-9]+)\\.aspx").find(link.attr("href"))?.groupValues?.get(1) ?: return@forEach
            val title = link.text().trim()
            val sourceLinks = card.select("p.source a")
            val author = sourceLinks.getOrNull(0)?.text()?.trim().orEmpty()
            val dynasty = sourceLinks.getOrNull(1)?.text()?.trim()?.trim('〔', '〕', '[', ']').orEmpty()
            val content = cleanHtmlWithNewlines(card.selectFirst("div.contson")?.html().orEmpty())
            if (title.isNotBlank()) {
                list += Poem(id = id, title = title, author = author, dynasty = dynasty, content = content)
            }
        }
        list
    }

    private fun cleanHtmlWithNewlines(html: String): String {
        if (html.isBlank()) return ""
        val withBreaks = html
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("</p\\s*>", RegexOption.IGNORE_CASE), "\n")
        return Jsoup.parse(withBreaks).text()
            .replace("\u3000", " ")
            .split("\n")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .joinToString("\n")
    }
}
