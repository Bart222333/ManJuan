package com.manjuan.android.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manjuan.android.audio.AudioTrack
import com.manjuan.android.audio.PlayerState
import com.manjuan.android.audio.PoetryAudioPlayer
import com.manjuan.android.data.*
import com.manjuan.android.network.GuwendaoClient
import com.manjuan.android.sync.WebDavSyncManager
import com.manjuan.android.widget.DailyQuoteWidgetProvider
import com.manjuan.android.widget.ShareCardRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 方案 A 主界面四大底栏模块：
 * 1) 文库（顶部六大频道：推荐 / 诗文 / 名句 / 古籍 / 作者 / 字词 + 全局离线/在线搜索）
 * 2) 听诗（名家朗读播放器与诗单队列）
 * 3) 书架（在读古籍续读、自定义诗单、阅读历史）
 * 4) 我的（3 套书刻字体、9 套昼夜山水信纸、WebDAV 同步、剪贴板导入导出、更新检测）
 */
/** 全局共享的分享签生成动作（列表卡片与名句卡复用） */
private fun sharePoemCard(
    context: Context,
    scope: kotlinx.coroutines.CoroutineScope,
    poem: Poem,
    paper: PaperTheme,
    font: CalligraphyFont,
    darkMode: Boolean
) {
    scope.launch {
        val ok = withContext(Dispatchers.IO) {
            val bmp = ShareCardRenderer.renderShareCard(
                context, poem.title, "〔${poem.dynasty}〕${poem.author}", poem.content,
                paper, font, darkMode
            )
            val saved = ShareCardRenderer.saveBitmapToGallery(context, bmp, "漫卷_${poem.title}_${System.currentTimeMillis()}")
            bmp.recycle()
            saved
        }
        Toast.makeText(context, if (ok) "分享签已存相册" else "保存失败", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun WenkuTab(
    db: ManJuanDatabase,
    client: GuwendaoClient,
    settings: AppSettings,
    fontFamily: FontFamily,
    onOpenPoem: (String) -> Unit,
    onOpenBook: (Book) -> Unit,
    onOpenAuthor: (Author) -> Unit,
    onOpenAuthorId: (String, String) -> Unit,
    onPlayAudio: (AudioTrack) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pal = paletteFor(settings.darkMode)

    val channels = listOf("推荐", "诗文", "名句", "古籍", "作者", "字词")
    var selectedChannel by remember { mutableStateOf("推荐") }
    var searchQuery by remember { mutableStateOf("") }
    var onlineSearchResults by remember { mutableStateOf<List<Poem>>(emptyList()) }
    var searchingOnline by remember { mutableStateOf(false) }

    // 推荐流（首屏自动拉取带插画与头像的在线推荐流，失败则无缝展示本地精选）
    val avatarMap = remember { db.getAuthorAvatarMap() }
    var recPoems by remember { mutableStateOf(db.getPoems(limit = 40)) }
    var recIllustrations by remember {
        mutableStateOf(
            listOf(
                FeedIllustration(
                    imageUrl = "https://defaultziyuan.gushiwen.cn/mingjuImg/B38A17D34E9DADE17BBA96A2399E7D19.jpg",
                    info = "唐棣 溪山烟艇图",
                    caption = "溪边照影行，天在清溪底。",
                    source = "辛弃疾《生查子·独游雨岩》",
                    poemId = "fa704e3993c6"
                ),
                FeedIllustration(
                    imageUrl = "https://defaultziyuan.gushiwen.cn/mingjuImg/B38A17D34E9DADE1208AE76C241F9F28.jpg",
                    info = "古风诗意画",
                    caption = "醉后不知天在水，满船清梦压星河。",
                    source = "唐温如《题龙阳县青草湖》"
                )
            )
        )
    }
    var refreshingRec by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val (live, arts) = client.fetchRecommendationsWithArt(1)
        if (live.isNotEmpty()) {
            live.forEach { if (db.getPoemById(it.id) == null) db.upsertPoem(it) }
            recPoems = live
        }
        if (arts.isNotEmpty()) recIllustrations = arts
    }

    // 诗文选集筛选
    val collections = listOf("全部", "唐诗三百首", "宋词三百首", "小学必背", "初中必背", "高中必背", "诗经", "楚辞", "乐府")
    var selectedCollection by remember { mutableStateOf("唐诗三百首") }
    val filteredPoems = remember(selectedCollection, searchQuery) {
        if (searchQuery.isNotBlank()) db.searchPoems(searchQuery)
        else db.getPoems(collection = selectedCollection, limit = 120)
    }

    // 名句主题
    val mingjuThemes = listOf("精选", "抒情", "四季", "山水", "励志", "哲理")
    var selectedMjTheme by remember { mutableStateOf("精选") }
    val mingjuList = remember(selectedMjTheme, searchQuery) {
        if (searchQuery.isNotBlank()) {
            db.searchMingju(searchQuery)
        } else if (selectedMjTheme == "精选") {
            db.getMingju(theme = null, limit = 120)
        } else {
            val themed = db.getMingju(theme = selectedMjTheme, limit = 120)
            themed.ifEmpty { db.getMingju(theme = null, limit = 120) }
        }
    }

    // 古籍四部
    val bookCats = listOf("全部", "经部", "史部", "子部", "集部")
    var selectedBookCat by remember { mutableStateOf("全部") }
    val booksList = remember(selectedBookCat, searchQuery) {
        db.getBooks(category = selectedBookCat, query = searchQuery)
    }

    // 作者朝代
    val dynasties = remember { listOf("全部") + db.getAuthorDynasties() }
    var selectedDynasty by remember { mutableStateOf("唐代") }
    val authorsList = remember(selectedDynasty, searchQuery) {
        db.getAuthors(dynasty = if (searchQuery.isNotBlank()) null else selectedDynasty, query = searchQuery)
    }

    // 推荐流里穿插的常识/古汉语字词米字格卡片数据（支持首屏随机与每次刷新洗牌）
    var feedZiciCards by remember {
        val defaults = listOf(
            Zici("鞠旅", "jū lǚ", "1. 向军队宣示出征命令，即进行誓师活动。《诗·小雅·采芑》：“陈师鞠旅。”"),
            Zici("寥落", "liáo luò", "1. 稀少；冷落寂寞。元稹《行宫》：“寥落古行宫，宫花寂寞红。”"),
            Zici("须臾", "xū yú", "1. 片刻，极短的时间。《荀子·劝学》：“吾尝终日而思矣，不如须臾之所学也。”"),
            Zici("逡巡", "qūn xún", "1. 有所顾虑而徘徊不前，或后退、迟疑之状。"),
            Zici("青衫", "qīng shān", "1. 古代低品级文官的官服，亦指书生穿的青色衣衫。白居易《琵琶行》：“江州司马青衫湿。”"),
            Zici("金柝", "jīn tuò", "1. 古代军队中夜间报更巡逻所敲击的铜制器具。《木兰诗》：“朔气传金柝，寒光照铁衣。”"),
            Zici("踟蹰", "chí chú", "1. 心里迟疑，要走不走的样子。汉乐府《陌上桑》：“使君从南来，五马立踟蹰。”"),
            Zici("氤氲", "yīn yūn", "1. 形容烟气、云雾或香气浓郁弥漫、回旋交织之状。"),
            Zici("白蘋", "bái pín", "1. 一种水生蕨类植物，夏秋开小白花，古诗中常寄托秋思离愁。"),
            Zici("婵娟", "chán juān", "1. 形容姿态曼妙美好；古诗词中也常借指明月。苏轼《水调歌头》：“但愿人长久，千里共婵娟。”"),
            Zici("桂棹", "guì zhào", "1. 桂木制成的船桨。苏轼《赤壁赋》：“桂棹兮兰桨，击空明兮溯流光。”"),
            Zici("青鸟", "qīng niǎo", "1. 神话中为西王母传递消息的神鸟，后世诗词常喻指传信使者。李商隐：“蓬山此去无多路，青鸟殷勤为探看。”"),
            Zici("折柳", "zhé liǔ", "1. 古代送别风俗，“柳”与“留”谐音，折柳相赠以表挽留与惜别之情。"),
            Zici("鸿雁", "hóng yàn", "1. 大雁，古代常借指书信与思乡之情。王湾：“乡书何处达？归雁洛阳边。”"),
            Zici("玉壶", "yù hú", "1. 玉制的酒壶，常喻指高洁清白的情操。王昌龄：“一片冰心在玉壶。”"),
            Zici("游冶", "yóu yě", "1. 古代指外出游玩、踏青寻乐。"),
            Zici("顷者", "qǐng zhě", "1. 近日、近来、不久以前。常见于古代书信与史传文言。"),
            Zici("沧桑", "cāng sāng", "1. 沧海桑田的简称，比喻世事变迁巨大，人世无常。")
        )
        val dbZici = db.getZiciList(limit = 30).filter { it.pinyin.isNotBlank() && it.term.length in 1..4 }
        mutableStateOf((defaults + dbZici).distinctBy { it.term }.shuffled())
    }
    // 字词
    var ziciList by remember { mutableStateOf(db.getZiciList()) }
    var ziciSearching by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        // 顶部全局搜索框
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(pal.card)
                .border(1.dp, pal.cardBorder, RoundedCornerShape(22.dp))
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Search, contentDescription = null, tint = pal.inkMuted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            androidx.compose.foundation.text.BasicTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(color = pal.ink, fontSize = 14.sp),
                modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                decorationBox = { inner ->
                    if (searchQuery.isEmpty()) {
                        Text("搜诗文、名句、古籍、作者、字词...", fontSize = 13.sp, color = pal.inkMuted)
                    }
                    inner()
                }
            )
            if (searchQuery.isNotBlank()) {
                Text(
                    text = if (selectedChannel == "字词") "在线查词" else "在线搜",
                    fontSize = 12.sp,
                    color = pal.accent,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            val q = searchQuery.trim()
                            if (selectedChannel == "字词") {
                                ziciSearching = true
                                scope.launch {
                                    val res = client.fetchZici(q)
                                    if (res != null) {
                                        db.upsertZici(res)
                                        ziciList = db.getZiciList(q)
                                    } else {
                                        Toast.makeText(context, "未查到「$q」释义", Toast.LENGTH_SHORT).show()
                                    }
                                    ziciSearching = false
                                }
                            } else {
                                searchingOnline = true
                                scope.launch {
                                    val list = client.searchOnlinePoems(q)
                                    list.forEach { if (db.getPoemById(it.id) == null) db.upsertPoem(it) }
                                    onlineSearchResults = list
                                    searchingOnline = false
                                }
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
                Icon(
                    Icons.Default.Close,
                    contentDescription = "清除",
                    tint = pal.inkMuted,
                    modifier = Modifier.size(18.dp).clickable {
                        searchQuery = ""
                        onlineSearchResults = emptyList()
                        ziciList = db.getZiciList()
                    }
                )
            }
        }

        // 顶部六大频道栏（1:1 复刻古文岛）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            channels.forEach { ch ->
                val selected = selectedChannel == ch
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clickable { selectedChannel = ch }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = ch,
                        fontFamily = fontFamily,
                        fontSize = if (selected) 16.sp else 15.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) pal.accent else pal.inkMuted
                    )
                    Spacer(Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .width(20.dp)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (selected) pal.accent else Color.Transparent)
                    )
                }
            }
        }

        HorizontalDivider(color = pal.cardBorder.copy(alpha = 0.6f))

        // 在线搜索结果优先展示条
        if (searchingOnline) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = pal.accent)
        }
        if (onlineSearchResults.isNotEmpty() && searchQuery.isNotBlank()) {
            LazyColumn(
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Text("古文岛在线检索结果 (${onlineSearchResults.size})", fontSize = 12.sp, color = pal.accent, fontWeight = FontWeight.Bold)
                }
                        items(onlineSearchResults) { poem ->
                            PoemListCard(
                                poem, pal, fontFamily, db = db, client = client,
                                onOpenAuthor = onOpenAuthorId,
                                onClick = { onOpenPoem(poem.id) },
                                onPlay = {
                                    onPlayAudio(AudioTrack(poem.id, poem.title, "${poem.dynasty}·${poem.author}", poem.audioUrl, poem.content))
                                }
                            )
                        }
            }
            return
        }

        // 各频道内容
        when (selectedChannel) {
            "推荐" -> {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("每日一读", fontSize = 12.sp, color = pal.inkMuted)
                            Text(
                                text = if (refreshingRec) "刷新中..." else "↻ 换一批",
                                fontSize = 12.sp,
                                color = pal.accent,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.clickable(enabled = !refreshingRec) {
                                    refreshingRec = true
                                    scope.launch {
                                        val (live, arts) = client.fetchRecommendationsWithArt((1..5).random())
                                        if (live.isNotEmpty()) {
                                            live.forEach { if (db.getPoemById(it.id) == null) db.upsertPoem(it) }
                                            recPoems = live
                                        } else {
                                            recPoems = db.getPoems(limit = 40).shuffled()
                                        }
                                        if (arts.isNotEmpty()) recIllustrations = arts.shuffled()
                                        feedZiciCards = feedZiciCards.shuffled()
                                        refreshingRec = false
                                    }
                                }
                            )
                        }
                    }
                    recPoems.forEachIndexed { idx, poem ->
                        item(key = "rec_${poem.id}") {
                            val avatar = poem.avatarUrl.ifBlank { avatarMap[poem.author].orEmpty() }
                            PoemListCard(
                                poem = poem.copy(avatarUrl = avatar),
                                pal = pal,
                                fontFamily = fontFamily,
                                db = db,
                                client = client,
                                onOpenAuthor = onOpenAuthorId,
                                onClick = { onOpenPoem(poem.id) },
                                onPlay = {
                                    onPlayAudio(AudioTrack(poem.id, poem.title, "${poem.dynasty}·${poem.author}", poem.audioUrl, poem.content))
                                },
                                onShare = {
                                    sharePoemCard(context, scope, poem, settings.paper, settings.font, settings.darkMode)
                                }
                            )
                        }
                        // 节奏复刻原作：每 2 首诗文穿插 1 张带图名句卡片，随后穿插 1 张米字格常识注解卡片
                        if ((idx + 1) % 2 == 0 && recIllustrations.isNotEmpty()) {
                            val artIdx = (idx + 1) / 2 - 1
                            val art = recIllustrations[artIdx % recIllustrations.size]
                            item(key = "art_${idx}") {
                                IllustrationFeedCard(
                                    art = art,
                                    pal = pal,
                                    fontFamily = fontFamily,
                                    db = db,
                                    onClick = { if (art.poemId.isNotBlank()) onOpenPoem(art.poemId) },
                                    onShare = {
                                        scope.launch {
                                            val ok = withContext(Dispatchers.IO) {
                                                val bmp = ShareCardRenderer.renderShareCard(
                                                    context,
                                                    art.info.ifBlank { "名句赏析" },
                                                    art.source,
                                                    art.caption,
                                                    settings.paper,
                                                    settings.font,
                                                    settings.darkMode
                                                )
                                                val saved = ShareCardRenderer.saveBitmapToGallery(context, bmp, "漫卷名句_${System.currentTimeMillis()}")
                                                bmp.recycle()
                                                saved
                                            }
                                            Toast.makeText(context, if (ok) "分享签已存相册" else "保存失败", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }
                            if (feedZiciCards.isNotEmpty()) {
                                val zc = feedZiciCards[artIdx % feedZiciCards.size]
                                item(key = "zici_card_${idx}") {
                                    ZiciMiZiGeFeedCard(zc, pal, fontFamily) {
                                        selectedChannel = "字词"
                                        searchQuery = zc.term
                                        ziciList = listOf(zc) + db.getZiciList(zc.term).filter { it.term != zc.term }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "诗文" -> {
                Column(Modifier.fillMaxSize()) {
                    ChipRow(collections, selectedCollection, pal) { selectedCollection = it }
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(filteredPoems) { poem ->
                            val avatar = poem.avatarUrl.ifBlank { avatarMap[poem.author].orEmpty() }
                            PoemListCard(
                                poem = poem.copy(avatarUrl = avatar),
                                pal = pal,
                                fontFamily = fontFamily,
                                db = db,
                                client = client,
                                onOpenAuthor = onOpenAuthorId,
                                onClick = { onOpenPoem(poem.id) },
                                onPlay = {
                                    onPlayAudio(AudioTrack(poem.id, poem.title, "${poem.dynasty}·${poem.author}", poem.audioUrl, poem.content))
                                },
                                onShare = {
                                    sharePoemCard(context, scope, poem, settings.paper, settings.font, settings.darkMode)
                                }
                            )
                        }
                    }
                }
            }

            "名句" -> {
                Column(Modifier.fillMaxSize()) {
                    ChipRow(mingjuThemes, selectedMjTheme, pal) { selectedMjTheme = it }
                    LazyColumn(
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(mingjuList) { mj ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(pal.card)
                                    .border(1.dp, pal.cardBorder, RoundedCornerShape(14.dp))
                                    .clickable { if (mj.poemId.isNotBlank()) onOpenPoem(mj.poemId) }
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(mj.content, fontFamily = fontFamily, fontSize = 17.sp, lineHeight = 26.sp, color = pal.ink)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("—— ${mj.author}${mj.poemTitle}", fontSize = 12.sp, color = pal.inkMuted, modifier = Modifier.weight(1f))
                                    Text(
                                        text = "制签",
                                        fontSize = 12.sp,
                                        color = pal.accent,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clickable {
                                            scope.launch {
                                                val ok = withContext(Dispatchers.IO) {
                                                    val bmp = ShareCardRenderer.renderShareCard(
                                                        context, "名句赏析", "${mj.author}${mj.poemTitle}", mj.content,
                                                        settings.paper, settings.font, settings.darkMode
                                                    )
                                                    val saved = ShareCardRenderer.saveBitmapToGallery(context, bmp, "漫卷名句_${System.currentTimeMillis()}")
                                                    bmp.recycle()
                                                    saved
                                                }
                                                Toast.makeText(context, if (ok) "名句分享签已存相册" else "保存失败", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            "古籍" -> {
                Column(Modifier.fillMaxSize()) {
                    ChipRow(bookCats, selectedBookCat, pal) { selectedBookCat = it }
                    LazyColumn(
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(booksList) { book ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(pal.card)
                                    .border(1.dp, pal.cardBorder, RoundedCornerShape(14.dp))
                                    .clickable { onOpenBook(book) }
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 44.dp, height = 56.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(pal.accent.copy(alpha = 0.16f))
                                        .border(1.dp, pal.accent.copy(alpha = 0.4f), RoundedCornerShape(6.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = book.title.take(4),
                                        fontFamily = fontFamily,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = pal.accent,
                                        maxLines = 2
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(book.title, fontFamily = fontFamily, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = pal.ink)
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = if (book.isCached) "已离线" else book.category,
                                            fontSize = 10.sp,
                                            color = if (book.isCached) pal.translateGreen else pal.inkMuted,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(pal.accent.copy(alpha = 0.12f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    if (book.intro.isNotBlank()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(book.intro, fontSize = 12.sp, color = pal.inkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "作者" -> {
                Column(Modifier.fillMaxSize()) {
                    ChipRow(dynasties, selectedDynasty, pal) { selectedDynasty = it }
                    LazyColumn(
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(authorsList) { author ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(pal.card)
                                    .border(1.dp, pal.cardBorder, RoundedCornerShape(14.dp))
                                    .clickable { onOpenAuthor(author) }
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(pal.accent.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(author.name.take(1), fontFamily = fontFamily, fontWeight = FontWeight.Bold, color = pal.accent)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("${author.name}  〔${author.dynasty}〕", fontFamily = fontFamily, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = pal.ink)
                                    if (author.bio.isNotBlank()) {
                                        Spacer(Modifier.height(3.dp))
                                        Text(author.bio, fontSize = 12.sp, color = pal.inkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "字词" -> {
                Column(Modifier.fillMaxSize()) {
                    if (ziciSearching) LinearProgressIndicator(Modifier.fillMaxWidth(), color = pal.accent)
                    LazyColumn(
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Text("输入任意古汉语字词点上方「在线查词」即可直连古文岛词典并离线缓存", fontSize = 12.sp, color = pal.inkMuted)
                        }
                        items(ziciList) { z ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(pal.card)
                                    .border(1.dp, pal.cardBorder, RoundedCornerShape(14.dp))
                                    .padding(14.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(z.term, fontFamily = fontFamily, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = pal.accent)
                                    if (z.pinyin.isNotBlank()) {
                                        Spacer(Modifier.width(8.dp))
                                        Text(z.pinyin, fontSize = 13.sp, color = pal.inkMuted)
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(z.definition, fontSize = 13.sp, lineHeight = 20.sp, color = pal.ink)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChipRow(items: List<String>, selected: String, pal: ManJuanPalette, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(6.dp))
        items.forEach { item ->
            val active = item == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (active) pal.accent else pal.card)
                    .border(1.dp, if (active) pal.accent else pal.cardBorder, RoundedCornerShape(16.dp))
                    .clickable { onSelect(item) }
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Text(item, fontSize = 12.sp, color = if (active) Color.White else pal.ink)
            }
        }
        Spacer(Modifier.width(6.dp))
    }
}

@Composable
private fun IllustrationFeedCard(
    art: FeedIllustration,
    pal: ManJuanPalette,
    fontFamily: FontFamily,
    db: ManJuanDatabase? = null,
    onClick: () -> Unit,
    onShare: (() -> Unit)? = null
) {
    var isFav by remember(art.imageUrl) { mutableStateOf(db?.isFavorite("mingju", art.caption) == true) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(pal.card)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        NetworkImageOrFallback(
            url = art.imageUrl,
            fallbackText = "诗",
            fallbackBg = pal.accent.copy(alpha = 0.12f),
            fallbackFg = pal.accent,
            modifier = Modifier.fillMaxWidth().height(215.dp),
            contentScale = ContentScale.Crop
        )
        if (art.info.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = art.info,
                fontSize = 11.sp,
                color = pal.inkMuted.copy(alpha = 0.56f)
            )
        }
        if (art.caption.isNotBlank()) {
            Spacer(Modifier.height(18.dp))
            Text(
                text = art.caption,
                fontFamily = fontFamily,
                fontSize = 17.sp,
                lineHeight = 27.sp,
                color = pal.ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 22.dp)
            )
        }
        if (art.source.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = art.source,
                fontSize = 12.5.sp,
                color = pal.inkMuted.copy(alpha = 0.85f)
            )
        }
        Spacer(Modifier.height(16.dp))
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = pal.cardBorder.copy(alpha = 0.6f),
            thickness = 0.5.dp
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AssetToolbarIcon(
                assetPath = if (isFav) "ui/browse_bottom_fav_selected_gsw.png" else "ui/browse_bottom_fav_gsw.png",
                sizeDp = 19,
                onClick = {
                    if (db != null && art.caption.isNotBlank()) {
                        isFav = db.toggleFavorite(
                            itemType = "mingju",
                            itemId = art.caption,
                            title = art.caption,
                            subtitle = art.source
                        )
                    }
                }
            )
            Spacer(Modifier.width(24.dp))
            AssetToolbarIcon(assetPath = "ui/tool_bar_shidan_gsw.png", sizeDp = 19, onClick = onClick)
            Spacer(Modifier.weight(1f))
            if (onShare != null) {
                AssetToolbarIcon(assetPath = "ui/tool_bar_share_gsw.png", sizeDp = 19, onClick = onShare)
            }
        }
    }
}

@Composable
private fun AssetToolbarIcon(assetPath: String, sizeDp: Int = 20, onClick: () -> Unit) {
    val bmp = rememberAssetImage(assetPath)
    if (bmp != null) {
        androidx.compose.foundation.Image(
            bitmap = bmp,
            contentDescription = null,
            modifier = Modifier.size(sizeDp.dp).clickable(onClick = onClick),
            contentScale = ContentScale.Fit
        )
    }
}

/** 穿插在推荐流里的「古汉语字词 / 常识注解」原版米字格卡片 */
@Composable
private fun ZiciMiZiGeFeedCard(
    zici: Zici,
    pal: ManJuanPalette,
    fontFamily: FontFamily,
    onClick: () -> Unit
) {
    val chars = remember(zici.term) { zici.term.toList() }
    val pinyins = remember(zici.pinyin) {
        zici.pinyin.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    }
    val miBg = rememberAssetImage("ui/mizige.png")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(pal.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 顶部居中：拼音 + 原版 4.1.9 米字格汉字
        Row(
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            chars.forEachIndexed { idx, ch ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = pinyins.getOrElse(idx) { "" },
                        fontSize = 12.sp,
                        color = pal.inkMuted
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier.size(46.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (miBg != null) {
                            androidx.compose.foundation.Image(
                                bitmap = miBg,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.FillBounds
                            )
                        }
                        Text(
                            text = ch.toString(),
                            fontFamily = fontFamily,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = pal.ink
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        Text(
            text = zici.definition,
            fontFamily = fontFamily,
            fontSize = 15.sp,
            lineHeight = 25.sp,
            color = pal.ink,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** 原版 4.1.9 真毛笔圆章按钮（译 / 注 / 赏） */
@Composable
private fun CardBadgeBtn(label: String, active: Boolean, pal: ManJuanPalette, onClick: () -> Unit) {
    val assetPath = when (label) {
        "译" -> if (active) "ui/btn_yi_selected_gsw.png" else "ui/btn_yi_gsw.png"
        "注" -> if (active) "ui/btn_zhu_selected_gsw.png" else "ui/btn_zhu_gsw.png"
        "赏" -> if (active) "ui/btn_shang_selected_gsw.png" else "ui/btn_shang_gsw.png"
        else -> if (active) "ui/btn_py_selected_gsw.png" else "ui/btn_py_gsw.png"
    }
    val bmp = rememberAssetImage(assetPath)
    if (bmp != null) {
        androidx.compose.foundation.Image(
            bitmap = bmp,
            contentDescription = label,
            modifier = Modifier.size(27.dp).clickable(onClick = onClick),
            contentScale = ContentScale.Fit
        )
    } else {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (active) pal.accent else Color.Transparent)
                .border(1.dp, if (active) pal.accent else pal.inkMuted.copy(alpha = 0.4f), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Text(text = label, fontSize = 11.sp, color = if (active) Color.White else pal.inkMuted)
        }
    }
}

@Composable
private fun PoemListCard(
    poem: Poem,
    pal: ManJuanPalette,
    fontFamily: FontFamily,
    db: ManJuanDatabase? = null,
    client: GuwendaoClient? = null,
    onOpenAuthor: ((String, String) -> Unit)? = null,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    onShare: (() -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    var detailPoem by remember(poem.id) { mutableStateOf(poem) }
    var expandMode by remember(poem.id) { mutableStateOf<String?>(null) } // "yi" | "zhu" | "shang"
    var isFav by remember(poem.id) { mutableStateOf(db?.isFavorite("poem", poem.id) == true) }

    fun toggleInline(mode: String) {
        if (expandMode == mode) {
            expandMode = null
            return
        }
        expandMode = mode
        if (!detailPoem.isFullFetched && client != null && db != null) {
            scope.launch {
                val fetched = client.fetchPoemDetail(poem.id)
                if (fetched != null) {
                    db.upsertPoem(fetched)
                    detailPoem = fetched.copy(avatarUrl = detailPoem.avatarUrl)
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(pal.card)
            .border(1.dp, pal.cardBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        // 顶部栏：诗人圆形头像 + 姓名 + 朝代胶囊 + 右侧「译/注/赏」圆形徽章
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NetworkImageOrFallback(
                url = poem.avatarUrl,
                fallbackText = poem.author.ifBlank { "诗" },
                fallbackBg = pal.accent.copy(alpha = 0.14f),
                fallbackFg = pal.accent,
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .then(if (onOpenAuthor != null) Modifier.clickable {
                        if (poem.authorId.isNotBlank()) onOpenAuthor(poem.authorId, poem.author)
                    } else Modifier)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = poem.author.ifBlank { "佚名" },
                fontFamily = fontFamily,
                fontSize = 14.sp,
                color = pal.ink
            )
            if (poem.dynasty.isNotBlank()) {
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(pal.inkMuted.copy(alpha = 0.15f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(poem.dynasty, fontSize = 11.sp, color = pal.inkMuted)
                }
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CardBadgeBtn("译", expandMode == "yi", pal) { toggleInline("yi") }
                CardBadgeBtn("注", expandMode == "zhu", pal) { toggleInline("zhu") }
                CardBadgeBtn("赏", expandMode == "shang", pal) { toggleInline("shang") }
            }
        }

        Spacer(Modifier.height(14.dp))

        // 诗题
        Text(
            text = poem.title,
            fontFamily = fontFamily,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = pal.ink
        )

        Spacer(Modifier.height(10.dp))

        // 正文（智能按联断行 + 舒展行距）
        Text(
            text = formatClassicalVerse(detailPoem.content),
            fontFamily = fontFamily,
            fontSize = 16.sp,
            lineHeight = 28.sp,
            color = pal.ink,
            maxLines = 6,
            overflow = TextOverflow.Ellipsis
        )

        // 原地展开 译 / 注 / 赏（带展开收起动画）
        AnimatedVisibility(
            visible = expandMode != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            val text = when (expandMode) {
                "yi" -> detailPoem.translation
                "zhu" -> detailPoem.annotation
                else -> detailPoem.appreciation
            }
            val color = when (expandMode) {
                "yi" -> pal.translateGreen
                "zhu" -> pal.noteAmber
                else -> pal.inkMuted
            }
            Column {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = text.ifBlank { "正在加载或暂无该项解析..." },
                    fontFamily = fontFamily,
                    fontSize = 14.sp,
                    lineHeight = 22.sp,
                    color = color,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 左下角分类标签已按需求隐藏

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = pal.cardBorder.copy(alpha = 0.7f), thickness = 0.6.dp)
        Spacer(Modifier.height(10.dp))

        // 底部轻盈操作栏（采用原版 4.1.9 线框图标）
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                FavHeart(active = isFav, activeTint = pal.sealRed, idleTint = pal.inkMuted, sizeDp = 20) {
                    if (db != null) {
                        isFav = db.toggleFavorite(
                            itemType = "poem",
                            itemId = poem.id,
                            title = poem.title,
                            subtitle = "${poem.dynasty}·${poem.author}"
                        )
                    }
                }
                AssetToolbarIcon(assetPath = "ui/tool_bar_shidan_gsw.png", sizeDp = 19, onClick = onClick)
                ActionIcon(Icons.AutoMirrored.Filled.VolumeUp, "朗读", pal.inkMuted, 20, onPlay)
                if (onShare != null) {
                    AssetToolbarIcon(assetPath = "ui/tool_bar_share_gsw.png", sizeDp = 19, onClick = onShare)
                }
            }
            Spacer(Modifier.weight(1f))
            AssetToolbarIcon(assetPath = "ui/tool_bar_more_gsw_home.png", sizeDp = 20, onClick = onClick)
        }
    }
}

/** 收藏红心：未收藏空心→收藏时弹性放大变朱红实心（参照原作帧动画手感） */
@Composable
private fun FavHeart(
    active: Boolean,
    activeTint: Color,
    idleTint: Color,
    sizeDp: Int,
    onClick: () -> Unit
) {
    val scale by animateFloatAsState(if (active) 1.18f else 1f, label = "favScale")
    val tint by animateColorAsState(if (active) activeTint else idleTint, label = "favTint")
    Icon(
        imageVector = if (active) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
        contentDescription = "收藏",
        tint = tint,
        modifier = Modifier
            .size(sizeDp.dp)
            .scale(scale)
            .clickable(onClick = onClick)
    )
}

/** 操作栏图标按钮（带按压缩放反馈） */
@Composable
private fun ActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    sizeDp: Int,
    onClick: () -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.85f else 1f, label = "iconScale")
    Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = tint,
        modifier = Modifier
            .size(sizeDp.dp)
            .scale(scale)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { pressed = true; tryAwaitRelease(); pressed = false },
                    onTap = { onClick() }
                )
            }
    )
}

/** 底部 Tab 2：听诗 */
@Composable
fun ListenTab(
    db: ManJuanDatabase,
    player: PoetryAudioPlayer,
    playerState: PlayerState,
    settings: AppSettings,
    fontFamily: FontFamily
) {
    val pal = paletteFor(settings.darkMode)
    val audioPoems = remember { db.getPoemsWithAudio(60).ifEmpty { db.getPoems(limit = 30) } }
    val tracks = remember(audioPoems) {
        audioPoems.map { p ->
            AudioTrack(
                id = p.id,
                title = p.title,
                author = "${p.dynasty}·${p.author}",
                audioUrl = p.audioUrl.ifBlank { p.appreciationAudioUrl },
                fallbackText = p.content
            )
        }
    }

    fun fmt(sec: Int): String = "%d:%02d".format(sec / 60, sec % 60)
    val totalSec = playerState.durationSec
    val curSec = playerState.positionSec.coerceAtMost(totalSec.coerceAtLeast(0))

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("名家听诗", fontFamily = fontFamily, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = pal.ink)

        // 播放器大卡片
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(pal.card)
                .border(1.dp, pal.cardBorder, RoundedCornerShape(18.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = playerState.current?.title ?: "点击下方诗目开始听诗",
                fontFamily = fontFamily,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = pal.ink
            )
            Text(
                text = playerState.current?.author ?: "优先播古文岛名家 MP3，无录音自动系统朗读",
                fontSize = 13.sp,
                color = pal.inkMuted
            )
            Text(playerState.statusText, fontSize = 12.sp, color = pal.accent)

            // 播放进度条与时间（TTS 模式无时长，隐藏进度条）
            if (!playerState.isTtsMode && totalSec > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(fmt(curSec), fontSize = 11.sp, color = pal.inkMuted)
                    Slider(
                        value = curSec.toFloat(),
                        onValueChange = { },
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        valueRange = 0f..totalSec.toFloat()
                    )
                    Text(fmt(totalSec), fontSize = 11.sp, color = pal.inkMuted)
                }
            } else if (playerState.isTtsMode) {
                Text("系统语音连播中（无进度条）", fontSize = 11.sp, color = pal.inkMuted)
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { player.playPrev() }) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "上一首", tint = pal.ink, modifier = Modifier.size(32.dp))
                }
                IconButton(
                    onClick = {
                        if (playerState.current == null && tracks.isNotEmpty()) {
                            player.playTrack(tracks.first(), tracks)
                        } else {
                            player.togglePlayPause()
                        }
                    },
                    modifier = Modifier.size(56.dp).clip(CircleShape).background(pal.accent)
                ) {
                    Icon(
                        if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "播放/暂停",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
                IconButton(onClick = { player.playNext() }) {
                    Icon(Icons.Default.SkipNext, contentDescription = "下一首", tint = pal.ink, modifier = Modifier.size(32.dp))
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { player.cycleSpeed() },
                    border = BorderStroke(1.dp, pal.cardBorder)
                ) {
                    Text("语速 ${playerState.speed}x", color = pal.accent, fontSize = 12.sp)
                }
            }
        }

        Text("精选朗读诗单 (${tracks.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = pal.accent)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(tracks) { tr ->
                val isCurrent = playerState.current?.id == tr.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isCurrent) pal.accent.copy(alpha = 0.14f) else pal.card)
                        .border(1.dp, pal.cardBorder, RoundedCornerShape(12.dp))
                        .clickable { player.playTrack(tr, tracks) }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tr.title, fontFamily = fontFamily, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = pal.ink)
                        Text(tr.author, fontSize = 12.sp, color = pal.inkMuted)
                    }
                    Text(
                        text = if (tr.audioUrl.isNotBlank()) "名家 MP3" else "TTS 朗读",
                        fontSize = 11.sp,
                        color = if (isCurrent) pal.sealRed else pal.accent
                    )
                }
            }
        }
    }
}

/** 底部 Tab 3：书架（在读古籍 + 自定义诗单 + 最近历史） */
@Composable
fun ShelfTab(
    db: ManJuanDatabase,
    settings: AppSettings,
    fontFamily: FontFamily,
    onOpenPoem: (String) -> Unit,
    onResumeBook: (String, String) -> Unit
) {
    val pal = paletteFor(settings.darkMode)
    var refreshKey by remember { mutableIntStateOf(0) }
    val folders = remember(refreshKey) { db.getFolders() }
    var activeFolderId by remember { mutableStateOf("default") }
    val favs = remember(refreshKey, activeFolderId) { db.getFavorites(activeFolderId) }
    val bookProgress = remember(refreshKey) { db.getBookProgressList() }
    val history = remember(refreshKey) { db.getHistory(20) }

    var showNewFolder by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("我的书架", fontFamily = fontFamily, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = pal.ink)
                TextButton(onClick = { showNewFolder = true }) {
                    Text("+ 新建诗单", color = pal.accent, fontSize = 13.sp)
                }
            }
        }

        if (bookProgress.isNotEmpty()) {
            item { Text("在读古籍", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = pal.accent) }
            items(bookProgress) { prog ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(pal.card)
                        .border(1.dp, pal.cardBorder, RoundedCornerShape(12.dp))
                        .clickable { onResumeBook(prog.bookId, prog.chapterId) }
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(prog.bookTitle, fontFamily = fontFamily, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = pal.ink)
                        Text("读至：${prog.chapterTitle}", fontSize = 12.sp, color = pal.inkMuted)
                    }
                    Text("续读 ›", color = pal.accent, fontSize = 13.sp)
                }
            }
        }

        item {
            Text("我的诗单", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = pal.accent)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                folders.forEach { f ->
                    val active = f.id == activeFolderId
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) pal.accent else pal.card)
                            .border(1.dp, pal.cardBorder, RoundedCornerShape(14.dp))
                            .clickable { activeFolderId = f.id }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("${f.name} (${f.count})", fontSize = 12.sp, color = if (active) Color.White else pal.ink)
                    }
                }
            }
        }

        if (favs.isEmpty()) {
            item {
                Text("当前诗单暂无收藏，在诗文详情页点右上角书签即可收入囊中。", fontSize = 13.sp, color = pal.inkMuted)
            }
        } else {
            items(favs) { fav ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(pal.card)
                        .border(1.dp, pal.cardBorder, RoundedCornerShape(12.dp))
                        .clickable { if (fav.itemType == "poem") onOpenPoem(fav.itemId) }
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(fav.title, fontFamily = fontFamily, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = pal.ink)
                        Text(fav.subtitle, fontSize = 12.sp, color = pal.inkMuted)
                    }
                    Text("赏读 ›", fontSize = 12.sp, color = pal.accent)
                }
            }
        }

        if (history.isNotEmpty()) {
            item { Text("最近阅读足迹", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = pal.accent) }
            items(history.take(10)) { h ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(pal.card.copy(alpha = 0.7f))
                        .clickable { if (h.itemType == "poem") onOpenPoem(h.itemId) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(h.title, fontFamily = fontFamily, fontSize = 14.sp, color = pal.ink)
                    Text(h.subtitle, fontSize = 12.sp, color = pal.inkMuted)
                }
            }
        }
    }

    if (showNewFolder) {
        AlertDialog(
            onDismissRequest = { showNewFolder = false },
            title = { Text("新建诗单") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    placeholder = { Text("例如：川西山水行 / 深夜闲读") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newFolderName.isNotBlank()) {
                        activeFolderId = db.createFolder(newFolderName)
                        newFolderName = ""
                        refreshKey++
                    }
                    showNewFolder = false
                }) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolder = false }) { Text("取消") }
            }
        )
    }
}

/** 底部 Tab 4：我的（3 套书刻字体 + 9 套信纸 + WebDAV 同步 + 剪贴板备份 + 更新检查） */
private enum class MineSubPage(val title: String) {
    FontSize("正文字号"),
    Font("书刻字体"),
    Theme("古风山水信纸"),
    Sync("跨端同步"),
    Offline("离线文库"),
    About("关于漫卷")
}

@Composable
private fun MineRowDivider(pal: ManJuanPalette) {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 0.5.dp,
        color = pal.cardBorder
    )
}

@Composable
private fun MineNavRow(
    title: String,
    subtitle: String? = null,
    trailing: String? = null,
    pal: ManJuanPalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = pal.ink)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, fontSize = 12.sp, color = pal.inkMuted)
            }
        }
        if (!trailing.isNullOrBlank()) {
            Text(trailing, fontSize = 13.sp, color = pal.inkMuted)
        }
        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = pal.inkMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun AboutUpdateCard(syncMgr: WebDavSyncManager, pal: ManJuanPalette) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentVersion = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.1.3"
        } catch (_: Exception) {
            "1.1.3"
        }
    }
    var updateStatus by remember { mutableStateOf("") }
    var checkingUpdate by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(pal.card)
            .border(1.dp, pal.cardBorder, RoundedCornerShape(16.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(pal.accent),
            contentAlignment = Alignment.Center
        ) {
            Text("卷", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Text("漫卷 ManJuan", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = pal.ink)
        Text("当前版本 v$currentVersion", fontSize = 12.sp, color = pal.inkMuted)
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                enabled = !checkingUpdate,
                onClick = {
                    checkingUpdate = true
                    updateStatus = "正在检查更新..."
                    scope.launch {
                        val res = syncMgr.checkLatestVersion("Bart222333/ManJuan")
                        updateStatus = res.fold(
                            onSuccess = { tag ->
                                val cleanTag = tag.removePrefix("v")
                                when {
                                    tag == "已是最新版本" -> "当前 v$currentVersion 已是最新版本（可点右侧打开发布页）"
                                    cleanTag == currentVersion -> "当前 v$currentVersion 已是最新版本"
                                    else -> "发现新版本：$tag，点击右侧前往下载"
                                }
                            },
                            onFailure = { "检查失败：${it.message ?: "请检查网络"}" }
                        )
                        checkingUpdate = false
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = pal.accent),
                modifier = Modifier.weight(1f).height(42.dp)
            ) { Text(if (checkingUpdate) "检查中..." else "检查更新", fontSize = 13.sp) }
            OutlinedButton(
                onClick = {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("https://github.com/Bart222333/ManJuan/releases")
                            )
                        )
                    }
                },
                modifier = Modifier.weight(1f).height(42.dp)
            ) { Text("打开发布页", color = pal.accent, fontSize = 13.sp) }
        }
        if (updateStatus.isNotBlank()) Text(updateStatus, fontSize = 12.sp, color = pal.translateGreen)
    }
}

@Composable
fun MineTab(
    db: ManJuanDatabase,
    settings: AppSettings,
    fontFamily: FontFamily,
    onUpdateSettings: (AppSettings) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pal = paletteFor(settings.darkMode)
    val configuration = LocalConfiguration.current
    val compactWidth = configuration.screenWidthDp < 360
    val pagePadding = if (compactWidth) 12.dp else 16.dp
    val syncMgr = remember { WebDavSyncManager() }
    val stats = remember { db.getDatabaseStats() }
    val sizeMb = remember(stats) { String.format("%.2f", stats.third / (1024.0 * 1024.0)) }
    val currentVersion = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.1.3"
        } catch (_: Exception) {
            "1.1.3"
        }
    }

    var subPage by remember { mutableStateOf<MineSubPage?>(null) }
    var webDavUrl by remember(settings.webDavUrl) { mutableStateOf(settings.webDavUrl) }
    var webDavUser by remember(settings.webDavUser) { mutableStateOf(settings.webDavUser) }
    var webDavPass by remember(settings.webDavPassword) { mutableStateOf(settings.webDavPassword) }
    var syncStatus by remember { mutableStateOf("") }

    androidx.activity.compose.BackHandler(enabled = subPage != null) {
        subPage = null
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        val activeSubPage = subPage
        if (activeSubPage != null) {
            // 二级页面视图
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxSize()
                    .align(Alignment.TopCenter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { subPage = null }) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = "返回",
                            tint = pal.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("返回", color = pal.accent, fontSize = 14.sp)
                    }
                    Text(
                        text = activeSubPage.title,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = pal.ink,
                        modifier = Modifier.weight(1f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Spacer(Modifier.width(68.dp))
                }
                HorizontalDivider(thickness = 0.5.dp, color = pal.cardBorder)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = pagePadding, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (activeSubPage) {
                        MineSubPage.FontSize -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(pal.card)
                                    .border(1.dp, pal.cardBorder, RoundedCornerShape(16.dp))
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("实时字号预览", fontSize = 12.sp, color = pal.inkMuted)
                                Text(
                                    "海内存知己，天涯若比邻。",
                                    fontFamily = fontFamily,
                                    fontSize = settings.fontSizeSp.sp,
                                    lineHeight = (settings.fontSizeSp * 1.6f).sp,
                                    color = pal.ink
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(pal.card)
                                    .border(1.dp, pal.cardBorder, RoundedCornerShape(16.dp))
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("正文字号", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = pal.ink)
                                    Text("${settings.fontSizeSp.toInt()} sp", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = pal.accent)
                                }
                                Slider(
                                    value = settings.fontSizeSp,
                                    onValueChange = { onUpdateSettings(settings.copy(fontSizeSp = it)) },
                                    valueRange = 15f..26f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = pal.accent,
                                        activeTrackColor = pal.accent,
                                        inactiveTrackColor = pal.accent.copy(alpha = 0.22f)
                                    )
                                )
                            }
                        }

                        MineSubPage.Font -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(pal.card)
                                    .border(1.dp, pal.cardBorder, RoundedCornerShape(16.dp))
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("实时排版预览", fontSize = 12.sp, color = pal.inkMuted)
                                Text("床前明月光，疑是地上霜。", fontFamily = fontFamily, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = pal.ink)
                                Text("举头望明月，低头思故乡。", fontFamily = fontFamily, fontSize = 14.sp, color = pal.inkMuted)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(pal.card)
                                    .border(1.dp, pal.cardBorder, RoundedCornerShape(16.dp))
                            ) {
                                CalligraphyFont.entries.forEachIndexed { index, f ->
                                    val active = settings.font == f
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(if (active) pal.accent.copy(alpha = 0.08f) else Color.Transparent)
                                            .clickable {
                                                onUpdateSettings(settings.copy(font = f))
                                                DailyQuoteWidgetProvider.refreshAll(context)
                                            }
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(f.displayName, fontSize = 15.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, color = pal.ink)
                                        if (active) {
                                            Text("✓", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = pal.accent)
                                        }
                                    }
                                    if (index < CalligraphyFont.entries.lastIndex) MineRowDivider(pal)
                                }
                            }
                        }

                        MineSubPage.Theme -> {
                            val rows = PaperTheme.entries.chunked(3)
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                rows.forEach { rowItems ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        rowItems.forEach { p ->
                                            val active = settings.paper == p
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(if (active) pal.accent else pal.card)
                                                    .border(
                                                        width = if (active) 1.5.dp else 1.dp,
                                                        color = if (active) pal.accent else pal.cardBorder,
                                                        shape = RoundedCornerShape(14.dp)
                                                    )
                                                    .clickable {
                                                        onUpdateSettings(settings.copy(paper = p))
                                                        DailyQuoteWidgetProvider.refreshAll(context)
                                                    }
                                                    .padding(vertical = 16.dp, horizontal = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text(p.displayName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (active) Color.White else pal.ink)
                                                    Text(if (active) "使用中" else "昼夜主题", fontSize = 11.sp, color = if (active) Color.White.copy(alpha = 0.85f) else pal.inkMuted)
                                                }
                                            }
                                        }
                                        repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }

                        MineSubPage.Sync -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(pal.card)
                                    .border(1.dp, pal.cardBorder, RoundedCornerShape(16.dp))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("WebDAV 云端同步（NAS / 坚果云）", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = pal.ink)
                                OutlinedTextField(
                                    value = webDavUrl,
                                    onValueChange = { webDavUrl = it },
                                    label = { Text("WebDAV 目录地址", fontSize = 12.sp) },
                                    textStyle = androidx.compose.material3.LocalTextStyle.current.copy(fontSize = 14.sp),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                val userField: @Composable () -> Unit = {
                                    OutlinedTextField(
                                        value = webDavUser,
                                        onValueChange = { webDavUser = it },
                                        label = { Text("账号", fontSize = 12.sp) },
                                        textStyle = androidx.compose.material3.LocalTextStyle.current.copy(fontSize = 14.sp),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                val passwordField: @Composable () -> Unit = {
                                    OutlinedTextField(
                                        value = webDavPass,
                                        onValueChange = { webDavPass = it },
                                        label = { Text("密码", fontSize = 12.sp) },
                                        textStyle = androidx.compose.material3.LocalTextStyle.current.copy(fontSize = 14.sp),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (compactWidth) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    userField()
                                    passwordField()
                                } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(Modifier.weight(1f)) { userField() }
                                    Box(Modifier.weight(1f)) { passwordField() }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            onUpdateSettings(settings.copy(webDavUrl = webDavUrl, webDavUser = webDavUser, webDavPassword = webDavPass))
                                            scope.launch {
                                                syncStatus = "正在上传至 WebDAV..."
                                                val res = syncMgr.uploadJson(webDavUrl, webDavUser, webDavPass, db.exportUserDataJson())
                                                syncStatus = res.getOrElse { it.message ?: "上传失败" }
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = pal.accent),
                                        modifier = Modifier.weight(1f)
                                    ) { Text("上传同步", fontSize = 12.sp) }
                                    OutlinedButton(
                                        onClick = {
                                            onUpdateSettings(settings.copy(webDavUrl = webDavUrl, webDavUser = webDavUser, webDavPassword = webDavPass))
                                            scope.launch {
                                                syncStatus = "正在从 WebDAV 拉取..."
                                                val res = syncMgr.downloadJson(webDavUrl, webDavUser, webDavPass)
                                                syncStatus = res.fold(
                                                    onSuccess = {
                                                        val (f, p) = db.importUserDataJson(it)
                                                        "已同步合并：$f 条收藏、$p 条古籍进度"
                                                    },
                                                    onFailure = { it.message ?: "拉取失败" }
                                                )
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("拉取合并", color = pal.accent, fontSize = 12.sp) }
                                }
                                if (syncStatus.isNotBlank()) {
                                    Text(syncStatus, fontSize = 12.sp, color = pal.translateGreen)
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(pal.card)
                                    .border(1.dp, pal.cardBorder, RoundedCornerShape(16.dp))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("剪贴板 JSON 速传", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = pal.ink)
                                Text("适合无 WebDAV 时在 iPhone / Android 间快速迁移书架与阅读进度。", fontSize = 12.sp, color = pal.inkMuted)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("ManJuanSync", db.exportUserDataJson()))
                                            Toast.makeText(context, "已导出同步 JSON 到剪贴板", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("导出到剪贴板", color = pal.ink, fontSize = 12.sp) }
                                    OutlinedButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            val text = cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                                            if (text.contains("manjuan-sync-v1")) {
                                                val (f, p) = db.importUserDataJson(text)
                                                Toast.makeText(context, "已导入 $f 条收藏、$p 条古籍进度", Toast.LENGTH_SHORT).show()
                                            } else {
                                                Toast.makeText(context, "剪贴板中无有效的漫卷同步 JSON", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("从剪贴板导入", color = pal.ink, fontSize = 12.sp) }
                                }
                            }
                        }

                        MineSubPage.Offline -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(pal.card)
                                    .border(1.dp, pal.cardBorder, RoundedCornerShape(16.dp))
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("已缓存诗文", fontSize = 14.sp, color = pal.inkMuted)
                                    Text("${stats.first} 篇", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = pal.ink)
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("古籍章节", fontSize = 14.sp, color = pal.inkMuted)
                                    Text("${stats.second} 章", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = pal.ink)
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("占用空间", fontSize = 14.sp, color = pal.inkMuted)
                                    Text("$sizeMb MB", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = pal.ink)
                                }
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(pal.card)
                                    .border(1.dp, pal.cardBorder, RoundedCornerShape(16.dp))
                                    .clickable {
                                        DailyQuoteWidgetProvider.refreshAll(context)
                                        Toast.makeText(context, "已刷新桌面「每日名句」小组件", Toast.LENGTH_SHORT).show()
                                    }
                                    .padding(16.dp)
                            ) {
                                Text("立即刷新桌面每日名句小组件", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = pal.accent)
                            }
                        }

                        MineSubPage.About -> {
                            AboutUpdateCard(syncMgr = syncMgr, pal = pal)
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        } else {
            // 一级「我的」主页面
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = pagePadding, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("我的", fontFamily = fontFamily, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = pal.ink)

                // 分组 1：阅读与外观
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("阅读与外观", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = pal.inkMuted, modifier = Modifier.padding(start = 4.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(pal.card)
                            .border(1.dp, pal.cardBorder, RoundedCornerShape(16.dp))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("墨韵夜间模式", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = pal.ink)
                                Text("低饱和暗色护眼底板", fontSize = 12.sp, color = pal.inkMuted)
                            }
                            Switch(
                                checked = settings.darkMode,
                                onCheckedChange = {
                                    onUpdateSettings(settings.copy(darkMode = it))
                                    DailyQuoteWidgetProvider.refreshAll(context)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = pal.accent
                                )
                            )
                        }
                        MineRowDivider(pal)
                        MineNavRow(
                            title = "正文字号",
                            trailing = "${settings.fontSizeSp.toInt()} sp",
                            pal = pal,
                            onClick = { subPage = MineSubPage.FontSize }
                        )
                        MineRowDivider(pal)
                        MineNavRow(
                            title = "书刻字体",
                            trailing = settings.font.displayName,
                            pal = pal,
                            onClick = { subPage = MineSubPage.Font }
                        )
                        MineRowDivider(pal)
                        MineNavRow(
                            title = "古风山水信纸",
                            trailing = settings.paper.displayName,
                            pal = pal,
                            onClick = { subPage = MineSubPage.Theme }
                        )
                    }
                }

                // 分组 2：数据与离线
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("数据与离线", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = pal.inkMuted, modifier = Modifier.padding(start = 4.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(pal.card)
                            .border(1.dp, pal.cardBorder, RoundedCornerShape(16.dp))
                    ) {
                        MineNavRow(
                            title = "跨端同步",
                            subtitle = "WebDAV / 剪贴板 JSON",
                            pal = pal,
                            onClick = { subPage = MineSubPage.Sync }
                        )
                        MineRowDivider(pal)
                        MineNavRow(
                            title = "离线文库",
                            subtitle = "${stats.first} 篇诗文 · ${stats.second} 章古籍 · $sizeMb MB",
                            pal = pal,
                            onClick = { subPage = MineSubPage.Offline }
                        )
                    }
                }

                // 分组 3：关于
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(pal.card)
                        .border(1.dp, pal.cardBorder, RoundedCornerShape(16.dp))
                ) {
                    MineNavRow(
                        title = "关于漫卷",
                        trailing = "v$currentVersion",
                        pal = pal,
                        onClick = { subPage = MineSubPage.About }
                    )
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
