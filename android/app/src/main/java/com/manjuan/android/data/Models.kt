package com.manjuan.android.data

/** 逐字拼音项 */
data class PinyinChar(
    val pinyin: String,
    val hanzi: String
)

/** 诗文实体 */
data class Poem(
    val id: String,
    val title: String,
    val author: String = "",
    val authorId: String = "",
    val dynasty: String = "",
    val content: String = "",
    val pinyinJson: String = "",
    val translation: String = "",
    val annotation: String = "",
    val appreciation: String = "",
    val background: String = "",
    val tags: String = "",
    val collections: String = "",
    val audioUrl: String = "",
    val appreciationAudioUrl: String = "",
    val isFullFetched: Boolean = false,
    val avatarUrl: String = ""
)

/** 推荐流里的带图名句卡片（含图名、名句、出处与原诗ID） */
data class FeedIllustration(
    val imageUrl: String,
    val info: String = "",
    val caption: String = "",
    val source: String = "",
    val poemId: String = ""
)

/** 名句实体 */
data class Mingju(
    val id: String,
    val content: String,
    val poemId: String = "",
    val poemTitle: String = "",
    val author: String = "",
    val theme: String = "精选"
)

/** 作者实体 */
data class Author(
    val id: String,
    val name: String,
    val dynasty: String = "",
    val bio: String = "",
    val avatarUrl: String = "",
    val poemCount: Int = 0,
    val isFullFetched: Boolean = false
)

/** 古籍书目实体 */
data class Book(
    val id: String,
    val title: String,
    val category: String = "",
    val author: String = "",
    val intro: String = "",
    val coverUrl: String = "",
    val chapterCount: Int = 0,
    val isCached: Boolean = false
)

/** 古籍章节实体 */
data class BookChapter(
    val id: String,
    val bookId: String,
    val sectionName: String = "",
    val title: String,
    val sortOrder: Int = 0,
    val content: String = "",
    val translation: String = "",
    val audioUrl: String = "",
    val isFullFetched: Boolean = false
)

/** 古汉语字词实体 */
data class Zici(
    val term: String,
    val pinyin: String = "",
    val definition: String = "",
    val examples: String = ""
)

/** 收藏夹 / 诗单 */
data class UserFolder(
    val id: String,
    val name: String,
    val createdAt: Long = 0L,
    val count: Int = 0
)

/** 收藏条目 */
data class UserFavorite(
    val folderId: String,
    val itemType: String, // poem | mingju | book
    val itemId: String,
    val title: String,
    val subtitle: String,
    val createdAt: Long = 0L
)

/** 阅读历史 */
data class UserHistory(
    val itemType: String,
    val itemId: String,
    val title: String,
    val subtitle: String,
    val visitedAt: Long = 0L
)

/** 古籍阅读进度 */
data class BookProgress(
    val bookId: String,
    val bookTitle: String = "",
    val chapterId: String,
    val chapterTitle: String,
    val scrollRatio: Float = 0f,
    val updatedAt: Long = 0L
)

/** 内置书刻字体选项（全部提取自官方 IPA） */
enum class CalligraphyFont(val key: String, val displayName: String, val assetPath: String?) {
    SYSTEM("system", "系统默认（清晰）", null),
    MINGCHAOTI("mingchaoti", "明朝体", "fonts/2605_mingchaoti.ttf"),
    ZHENGKAITI("zhengkaiti", "正楷体", "fonts/2605_zhengkaiti.ttf"),
    QINGSONG("qingsong", "清松手书", "fonts/2605_qingsongshoushu.ttf");

    companion object {
        fun fromKey(k: String?): CalligraphyFont = entries.firstOrNull { it.key == k } ?: SYSTEM
    }
}

/** 9 套昼夜古风山水信纸（提取自官方 IPA） */
enum class PaperTheme(val key: String, val displayName: String, val lightBg: String, val darkBg: String) {
    CUIWEI("cuiwei", "翠微", "backgrounds/bg_cuiwei.png", "backgrounds/bg_cuiwei_dark.png"),
    RUNHUANG("runhuang", "润黄", "backgrounds/bg_runhuang.png", "backgrounds/bg_runhuang_dark.png"),
    JIANGWENG("jiangweng", "江翁", "backgrounds/bg_jiangweng.png", "backgrounds/bg_jiangweng_dark.png"),
    BILUO("biluo", "碧落", "backgrounds/bg_biluo.png", "backgrounds/bg_biluo_dark.png"),
    XIAGUANG("xiaguang", "霞光", "backgrounds/bg_xiaguang.png", "backgrounds/bg_xiaguang_dark.png"),
    JIAOYU("jiaoyu", "蕉雨", "backgrounds/bg_jiaoyu.png", "backgrounds/bg_jiaoyu_dark.png"),
    DINGXIANG("dingxiang", "丁香", "backgrounds/bg_dingxiang.png", "backgrounds/bg_dingxiang_dark.png"),
    YUDU("yudu", "鱼肚", "backgrounds/bg_yudu.png", "backgrounds/bg_yudu_dark.png"),
    JINBO("jinbo", "金箔", "backgrounds/bg_jinbo.png", "backgrounds/bg_jinbo_dark.png");

    companion object {
        fun fromKey(k: String?): PaperTheme = entries.firstOrNull { it.key == k } ?: RUNHUANG
    }
}

/** 全局应用偏好 */
data class AppSettings(
    val font: CalligraphyFont = CalligraphyFont.SYSTEM,
    val paper: PaperTheme = PaperTheme.RUNHUANG,
    val darkMode: Boolean = false,
    val fontSizeSp: Float = 17f,
    val webDavUrl: String = "",
    val webDavUser: String = "",
    val webDavPassword: String = ""
)
