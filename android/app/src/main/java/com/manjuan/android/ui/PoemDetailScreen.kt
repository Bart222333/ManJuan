package com.manjuan.android.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manjuan.android.audio.AudioTrack
import com.manjuan.android.data.*
import com.manjuan.android.network.GuwendaoClient
import com.manjuan.android.widget.ShareCardRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

/**
 * 诗文详情页：
 * - 译 / 注 / 赏 / 逐字拼音 独立与组合开关
 * - 名家朗读音频 / 赏析音频（无音频自动 TTS）
 * - 正文划词即查古汉语字典（点击单字或双字弹出字词释义）
 * - 无水印诗词分享签一键存相册
 * - 自定义诗单收藏
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PoemDetailScreen(
    poemId: String,
    db: ManJuanDatabase,
    client: GuwendaoClient,
    settings: AppSettings,
    fontFamily: FontFamily,
    onBack: () -> Unit,
    onPlayAudio: (AudioTrack) -> Unit,
    onOpenAuthor: (String, String) -> Unit,
    onRequestSaveGallery: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pal = paletteFor(settings.darkMode)

    var poem by remember(poemId) { mutableStateOf(db.getPoemById(poemId)) }
    var loading by remember(poemId) { mutableStateOf(false) }
    var showPinyin by remember { mutableStateOf(false) }
    var showYi by remember { mutableStateOf(true) }
    var showZhu by remember { mutableStateOf(true) }
    var showShang by remember { mutableStateOf(false) }
    var lookupMode by remember { mutableStateOf(false) }
    var isFav by remember(poemId) { mutableStateOf(db.isFavorite("poem", poemId)) }

    // 划词查字词弹窗状态
    var lookupTerm by remember { mutableStateOf<String?>(null) }
    var lookupResult by remember { mutableStateOf<Zici?>(null) }
    var lookupLoading by remember { mutableStateOf(false) }

    // 收藏选择诗单弹窗
    var showFolderDialog by remember { mutableStateOf(false) }

    LaunchedEffect(poemId) {
        val local = db.getPoemById(poemId)
        poem = local
        if (local != null) {
            db.recordHistory("poem", local.id, local.title, "${local.dynasty}·${local.author}")
        }
        if (local == null || !local.isFullFetched || local.pinyinJson.isBlank()) {
            loading = true
            val fetched = client.fetchPoemDetail(poemId)
            if (fetched != null) {
                val merged = if (local != null && local.collections.isNotBlank()) {
                    fetched.copy(collections = local.collections)
                } else fetched
                db.upsertPoem(merged)
                poem = merged
                db.recordHistory("poem", merged.id, merged.title, "${merged.dynasty}·${merged.author}")
            }
            loading = false
        }
    }

    fun triggerZiciLookup(term: String) {
        val clean = term.trim().filter { it.code in 0x4E00..0x9FFF }
        if (clean.isEmpty()) return
        lookupTerm = clean
        lookupResult = db.getZiciExact(clean)
        if (lookupResult == null) {
            lookupLoading = true
            scope.launch {
                val remote = client.fetchZici(clean)
                if (remote != null) {
                    db.upsertZici(remote)
                    lookupResult = remote
                }
                lookupLoading = false
            }
        }
    }

    PaperScaffoldBackground(paper = settings.paper, darkMode = settings.darkMode) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // 顶栏
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = pal.ink)
                }
                Text(
                    text = poem?.title ?: "诗文详情",
                    fontFamily = fontFamily,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = pal.ink,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    val p = poem ?: return@IconButton
                    onPlayAudio(
                        AudioTrack(
                            id = p.id,
                            title = p.title,
                            author = "${p.dynasty}·${p.author}",
                            audioUrl = p.audioUrl,
                            fallbackText = p.content
                        )
                    )
                }) {
                    Icon(Icons.Default.Headphones, contentDescription = "朗读", tint = pal.accent)
                }
                IconButton(onClick = {
                    val p = poem ?: return@IconButton
                    onRequestSaveGallery()
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) {
                            val bmp = ShareCardRenderer.renderShareCard(
                                context = context,
                                title = p.title,
                                subtitle = "〔${p.dynasty}〕${p.author}",
                                body = p.content,
                                paper = settings.paper,
                                font = settings.font,
                                darkMode = settings.darkMode
                            )
                            val ok = ShareCardRenderer.saveBitmapToGallery(context, bmp, "漫卷_${p.title}_${System.currentTimeMillis()}")
                            bmp.recycle()
                            ok
                        }
                        Toast.makeText(
                            context,
                            if (saved) "已保存无水印诗词分享签至相册" else "保存失败，请检查相册权限",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }) {
                    Icon(Icons.Default.Share, contentDescription = "分享签", tint = pal.accent)
                }
                IconButton(onClick = { showFolderDialog = true }) {
                    Icon(
                        if (isFav) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        contentDescription = "收藏",
                        tint = if (isFav) pal.sealRed else pal.accent
                    )
                }
            }

            // 译 / 注 / 赏 / 音 / 划词 工具条
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TogglePill("音", showPinyin, pal) { showPinyin = !showPinyin }
                TogglePill("译", showYi, pal) { showYi = !showYi }
                TogglePill("注", showZhu, pal) { showZhu = !showZhu }
                TogglePill("赏", showShang, pal) { showShang = !showShang }
                Spacer(Modifier.weight(1f))
                TogglePill(if (lookupMode) "划词中" else "划词查字", lookupMode, pal) { lookupMode = !lookupMode }
            }

            if (loading && poem == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = pal.accent)
                }
            } else if (poem != null) {
                val p = poem!!
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // 正文卡片
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(pal.card)
                            .border(1.dp, pal.cardBorder, RoundedCornerShape(16.dp))
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = p.title,
                            fontFamily = fontFamily,
                            fontSize = (settings.fontSizeSp + 4).sp,
                            fontWeight = FontWeight.Bold,
                            color = pal.ink,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(2.dp))
                        // 朝代胶囊 + 可点击诗人（参照原作诗题下的作者行）
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.clickable {
                                if (p.author.isNotBlank()) onOpenAuthor(p.authorId, p.author)
                            }
                        ) {
                            if (p.dynasty.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(pal.inkMuted.copy(alpha = 0.15f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(p.dynasty, fontSize = 11.sp, color = pal.inkMuted)
                                }
                            }
                            Text(
                                text = p.author.ifBlank { "佚名" },
                                fontFamily = fontFamily,
                                fontSize = 14.sp,
                                color = pal.accent
                            )
                        }
                        Spacer(Modifier.height(16.dp))

                        if (lookupMode) {
                            Text(
                                text = "点击下方任意单字或相邻词组即可查阅古汉语字典",
                                fontSize = 11.sp,
                                color = pal.sealRed,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                            val chars = p.content.toList()
                            FlowRow(
                                horizontalArrangement = Arrangement.Center,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                chars.forEachIndexed { idx, ch ->
                                    if (ch == '\n') {
                                        Spacer(Modifier.fillMaxWidth().height(4.dp))
                                    } else {
                                        val isHanzi = ch.code in 0x4E00..0x9FFF
                                        Text(
                                            text = ch.toString(),
                                            fontFamily = fontFamily,
                                            fontSize = settings.fontSizeSp.sp,
                                            color = pal.ink,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .then(
                                                    if (isHanzi) Modifier.clickable {
                                                        // 优先查当前字+后一字组成双字词，否则单字
                                                        val next = chars.getOrNull(idx + 1)
                                                        val query = if (next != null && next.code in 0x4E00..0x9FFF) {
                                                            "$ch$next"
                                                        } else ch.toString()
                                                        triggerZiciLookup(query)
                                                    }.background(pal.accent.copy(alpha = 0.08f)) else Modifier
                                                )
                                                .padding(horizontal = 3.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        } else if (showPinyin && p.pinyinJson.isNotBlank()) {
                            PinyinContentBlock(p.pinyinJson, settings.fontSizeSp, fontFamily, pal)
                        } else {
                            // 默认视图也支持点字查词，同时自动按联分行
                            SelectablePoemText(
                                content = formatClassicalVerse(p.content),
                                fontSizeSp = settings.fontSizeSp,
                                fontFamily = fontFamily,
                                pal = pal,
                                onLookup = { triggerZiciLookup(it) }
                            )
                        }

                        if (p.appreciationAudioUrl.isNotBlank()) {
                            Spacer(Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = {
                                    onPlayAudio(
                                        AudioTrack(
                                            id = "${p.id}_app",
                                            title = "${p.title} · 赏析精讲",
                                            author = p.author,
                                            audioUrl = p.appreciationAudioUrl,
                                            fallbackText = p.appreciation
                                        )
                                    )
                                },
                                border = BorderStroke(1.dp, pal.accent.copy(alpha = 0.5f))
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = pal.accent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("听赏析精讲", color = pal.accent, fontSize = 12.sp)
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = showYi && p.translation.isNotBlank(),
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        SectionCard("白话译文", p.translation, pal.translateGreen, fontFamily, settings.fontSizeSp - 2, pal)
                    }
                    AnimatedVisibility(
                        visible = showZhu && p.annotation.isNotBlank(),
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        SectionCard("词语注释", p.annotation, pal.noteAmber, fontFamily, settings.fontSizeSp - 3, pal)
                    }
                    AnimatedVisibility(
                        visible = showShang && p.background.isNotBlank(),
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        SectionCard("创作背景", p.background, pal.ink, fontFamily, settings.fontSizeSp - 3, pal)
                    }
                    AnimatedVisibility(
                        visible = showShang && p.appreciation.isNotBlank(),
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        SectionCard("名家赏析", p.appreciation, pal.ink, fontFamily, settings.fontSizeSp - 3, pal)
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }

        // 划词查字词底部弹窗
        if (lookupTerm != null) {
            ModalBottomSheet(
                onDismissRequest = { lookupTerm = null },
                containerColor = pal.bgFallback
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = lookupTerm.orEmpty(),
                            fontFamily = fontFamily,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = pal.accent
                        )
                        Spacer(Modifier.width(10.dp))
                        if (!lookupResult?.pinyin.isNullOrBlank()) {
                            Text(lookupResult!!.pinyin, fontSize = 14.sp, color = pal.inkMuted)
                        }
                        Spacer(Modifier.weight(1f))
                        if ((lookupTerm?.length ?: 0) > 1) {
                            TextButton(onClick = { triggerZiciLookup(lookupTerm!!.take(1)) }) {
                                Text("查单字「${lookupTerm!!.take(1)}」", color = pal.accent, fontSize = 12.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (lookupLoading) {
                        CircularProgressIndicator(color = pal.accent, modifier = Modifier.size(24.dp))
                    } else {
                        Text(
                            text = lookupResult?.definition ?: "暂未收录该词条释义，可尝试点击右上角查单字。",
                            fontSize = 14.sp,
                            lineHeight = 22.sp,
                            color = pal.ink
                        )
                    }
                    Spacer(Modifier.height(28.dp))
                }
            }
        }

        // 收藏到自定义诗单弹窗
        if (showFolderDialog && poem != null) {
            val folders = remember(showFolderDialog) { db.getFolders() }
            AlertDialog(
                onDismissRequest = { showFolderDialog = false },
                title = { Text("收藏到诗单", fontFamily = fontFamily) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        folders.forEach { folder ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        val p = poem!!
                                        isFav = db.toggleFavorite(
                                            folderId = folder.id,
                                            itemType = "poem",
                                            itemId = p.id,
                                            title = p.title,
                                            subtitle = "${p.dynasty}·${p.author}"
                                        )
                                        showFolderDialog = false
                                        Toast.makeText(
                                            context,
                                            if (isFav) "已收藏至「${folder.name}」" else "已取消收藏",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(folder.name, fontFamily = fontFamily)
                                Text("${folder.count} 篇", fontSize = 12.sp, color = pal.inkMuted)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showFolderDialog = false }) { Text("关闭") }
                }
            )
        }
    }
}

/** 在正文中长按/点击单个汉字即弹出字词释义（参照原作划词查词交互） */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectablePoemText(
    content: String,
    fontSizeSp: Float,
    fontFamily: FontFamily,
    pal: ManJuanPalette,
    onLookup: (String) -> Unit
) {
    val lines = remember(content) { content.split("\n") }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        lines.forEach { line ->
            FlowRow(horizontalArrangement = Arrangement.Center) {
                line.forEach { ch ->
                    val isHanzi = ch.code in 0x4E00..0x9FFF
                    Text(
                        text = ch.toString(),
                        fontFamily = fontFamily,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * 1.75f).sp,
                        color = pal.ink,
                        modifier = Modifier
                            .then(
                                if (isHanzi) Modifier.pointerInput(Unit) {
                                    detectTapGestures(onLongPress = { onLookup(ch.toString()) }, onTap = { onLookup(ch.toString()) })
                                } else Modifier
                            )
                            .padding(horizontal = 1.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TogglePill(label: String, active: Boolean, pal: ManJuanPalette, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) pal.accent else pal.card)
            .border(1.dp, if (active) pal.accent else pal.cardBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            color = if (active) Color.White else pal.ink
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PinyinContentBlock(pinyinJson: String, fontSizeSp: Float, fontFamily: FontFamily, pal: ManJuanPalette) {
    val lines = remember(pinyinJson) {
        val out = mutableListOf<List<PinyinChar>>()
        try {
            val arr = JSONArray(pinyinJson)
            for (i in 0 until arr.length()) {
                val lineArr = arr.getJSONArray(i)
                val line = mutableListOf<PinyinChar>()
                for (j in 0 until lineArr.length()) {
                    val o = lineArr.getJSONObject(j)
                    line += PinyinChar(o.optString("p", ""), o.optString("h", ""))
                }
                out += line
            }
        } catch (_: Exception) {}
        out
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        lines.forEach { line ->
            FlowRow(
                horizontalArrangement = Arrangement.Center,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                line.forEach { item ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 3.dp)
                    ) {
                        Text(
                            text = item.pinyin.ifBlank { " " },
                            fontSize = 11.sp,
                            color = pal.accent
                        )
                        Text(
                            text = item.hanzi,
                            fontFamily = fontFamily,
                            fontSize = fontSizeSp.sp,
                            color = pal.ink
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    body: String,
    bodyColor: Color,
    fontFamily: FontFamily,
    fontSizeSp: Float,
    pal: ManJuanPalette
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(pal.card)
            .border(1.dp, pal.cardBorder, RoundedCornerShape(14.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, fontFamily = fontFamily, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = pal.accent)
        Text(
            text = body,
            fontFamily = fontFamily,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.65f).sp,
            color = bodyColor
        )
    }
}
