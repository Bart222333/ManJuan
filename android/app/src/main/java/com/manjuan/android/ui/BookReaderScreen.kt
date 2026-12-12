package com.manjuan.android.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manjuan.android.audio.AudioTrack
import com.manjuan.android.data.*
import com.manjuan.android.network.GuwendaoClient
import kotlinx.coroutines.launch

/**
 * 古籍分卷阅读器：
 * - 支持目录加载与「一键整书离线下载」
 * - 自动记忆阅读断点进度
 * - 支持译文开关与章节名家朗读
 */
@Composable
fun BookReaderScreen(
    book: Book,
    initialChapterId: String? = null,
    db: ManJuanDatabase,
    client: GuwendaoClient,
    settings: AppSettings,
    fontFamily: FontFamily,
    onBack: () -> Unit,
    onPlayAudio: (AudioTrack) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pal = paletteFor(settings.darkMode)

    var chapters by remember(book.id) { mutableStateOf(db.getBookChapters(book.id)) }
    var intro by remember(book.id) { mutableStateOf(book.intro) }
    var activeChapter by remember(book.id) { mutableStateOf<BookChapter?>(null) }
    var loadingToc by remember(book.id) { mutableStateOf(false) }
    var loadingChapter by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var showTranslation by remember { mutableStateOf(true) }

    fun openChapter(ch: BookChapter) {
        activeChapter = ch
        db.saveBookProgress(book.id, ch.id, ch.title, 0f)
        if (!ch.isFullFetched || ch.content.isBlank()) {
            loadingChapter = true
            scope.launch {
                val fetched = client.fetchBookChapter(book.id, ch)
                db.upsertBookChapter(fetched)
                chapters = db.getBookChapters(book.id)
                activeChapter = fetched
                loadingChapter = false
            }
        }
    }

    LaunchedEffect(book.id) {
        val local = db.getBookChapters(book.id)
        if (local.isEmpty()) {
            loadingToc = true
            val (fetchedIntro, fetchedChapters) = client.fetchBookToc(book.id)
            if (fetchedChapters.isNotEmpty()) {
                fetchedChapters.forEach { db.upsertBookChapter(it) }
                db.upsertBookMeta(book.id, fetchedIntro, fetchedChapters.size, false)
                intro = fetchedIntro
                chapters = fetchedChapters
            }
            loadingToc = false
        } else {
            chapters = local
        }
        if (!initialChapterId.isNullOrBlank()) {
            chapters.firstOrNull { it.id == initialChapterId }?.let { openChapter(it) }
        }
    }

    PaperScaffoldBackground(paper = settings.paper, darkMode = settings.darkMode) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // 顶栏
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    if (activeChapter != null) activeChapter = null else onBack()
                }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = pal.ink)
                }
                Text(
                    text = activeChapter?.title ?: book.title,
                    fontFamily = fontFamily,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = pal.ink,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                if (activeChapter == null) {
                    // 一键整书离线下载按钮
                    IconButton(
                        enabled = downloadProgress == null && chapters.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                val total = chapters.size
                                var done = 0
                                downloadProgress = 0 to total
                                for (ch in chapters) {
                                    if (!ch.isFullFetched) {
                                        val fetched = client.fetchBookChapter(book.id, ch)
                                        db.upsertBookChapter(fetched)
                                    }
                                    done++
                                    downloadProgress = done to total
                                }
                                db.upsertBookMeta(book.id, intro, total, true)
                                chapters = db.getBookChapters(book.id)
                                downloadProgress = null
                                Toast.makeText(context, "《${book.title}》整书离线缓存完成", Toast.LENGTH_SHORT).show()
                            }
                        }
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = "整书离线缓存", tint = pal.accent)
                    }
                } else {
                    IconButton(onClick = {
                        val ch = activeChapter!!
                        onPlayAudio(
                            AudioTrack(
                                id = ch.id,
                                title = "${book.title} · ${ch.title}",
                                author = book.category,
                                audioUrl = ch.audioUrl,
                                fallbackText = ch.content
                            )
                        )
                    }) {
                        Icon(Icons.Default.Headphones, contentDescription = "听章节", tint = pal.accent)
                    }
                }
            }

            if (downloadProgress != null) {
                val (cur, tot) = downloadProgress!!
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    LinearProgressIndicator(
                        progress = { if (tot == 0) 0f else cur.toFloat() / tot },
                        modifier = Modifier.fillMaxWidth(),
                        color = pal.accent
                    )
                    Text("正在整书离线缓存：$cur / $tot 章...", fontSize = 11.sp, color = pal.inkMuted)
                }
            }

            if (activeChapter != null) {
                // 章节阅读视图
                val ch = activeChapter!!
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("《${book.title}》", fontSize = 12.sp, color = pal.inkMuted)
                    TextButton(onClick = { showTranslation = !showTranslation }) {
                        Text(if (showTranslation) "隐藏译文" else "显示译文", color = pal.accent, fontSize = 12.sp)
                    }
                }
                if (loadingChapter) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = pal.accent)
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(pal.card)
                                .border(1.dp, pal.cardBorder, RoundedCornerShape(14.dp))
                                .padding(16.dp)
                        ) {
                            Text(
                                text = ch.content.ifBlank { "暂无正文内容" },
                                fontFamily = fontFamily,
                                fontSize = settings.fontSizeSp.sp,
                                lineHeight = (settings.fontSizeSp * 1.75f).sp,
                                color = pal.ink
                            )
                        }
                        if (showTranslation && ch.translation.isNotBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(pal.card)
                                    .border(1.dp, pal.cardBorder, RoundedCornerShape(14.dp))
                                    .padding(16.dp)
                            ) {
                                Text("译文与注释", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = pal.accent)
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = ch.translation,
                                    fontFamily = fontFamily,
                                    fontSize = (settings.fontSizeSp - 2).sp,
                                    lineHeight = ((settings.fontSizeSp - 2) * 1.65f).sp,
                                    color = pal.translateGreen
                                )
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            } else {
                // 目录视图
                if (loadingToc) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = pal.accent)
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (intro.isNotBlank()) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(pal.card)
                                        .border(1.dp, pal.cardBorder, RoundedCornerShape(14.dp))
                                        .padding(14.dp)
                                ) {
                                    Text("典籍简介 · ${book.category}", fontSize = 12.sp, color = pal.accent, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(6.dp))
                                    Text(intro, fontSize = 13.sp, lineHeight = 20.sp, color = pal.ink)
                                }
                            }
                        }
                        items(chapters) { ch ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(pal.card)
                                    .border(1.dp, pal.cardBorder, RoundedCornerShape(12.dp))
                                    .clickable { openChapter(ch) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(ch.title, fontFamily = fontFamily, fontSize = 15.sp, color = pal.ink, modifier = Modifier.weight(1f))
                                Text(
                                    text = if (ch.isFullFetched) "已离线" else "在线",
                                    fontSize = 11.sp,
                                    color = if (ch.isFullFetched) pal.translateGreen else pal.inkMuted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
