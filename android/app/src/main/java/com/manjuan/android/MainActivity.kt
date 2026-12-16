package com.manjuan.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manjuan.android.audio.PoetryAudioPlayer
import com.manjuan.android.data.*
import com.manjuan.android.network.GuwendaoClient
import com.manjuan.android.ui.*

class MainActivity : ComponentActivity() {

    private lateinit var db: ManJuanDatabase
    private lateinit var prefs: PrefsStore
    private lateinit var client: GuwendaoClient
    private lateinit var audioPlayer: PoetryAudioPlayer
    private var launchPoemId = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        db = ManJuanDatabase(this)
        prefs = PrefsStore(this)
        client = GuwendaoClient()
        audioPlayer = PoetryAudioPlayer(this)

        intent?.getStringExtra("open_poem_id")?.takeIf { it.isNotBlank() }?.let {
            launchPoemId.value = it
        }
        com.manjuan.android.widget.DailyQuoteWidgetProvider.refreshAll(this)

        setContent {
            ManJuanRootApp()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("open_poem_id")?.takeIf { it.isNotBlank() }?.let {
            launchPoemId.value = it
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        audioPlayer.release()
    }

    @Composable
    private fun ManJuanRootApp() {
        var settings by remember { mutableStateOf(prefs.load()) }
        val fontFamily = rememberCalligraphyFontFamily(settings.font)
        val pal = paletteFor(settings.darkMode)
        val playerState by audioPlayer.state.collectAsState()

        var bottomTab by remember { mutableStateOf("wenku") }
        var activePoemId by remember { mutableStateOf<String?>(null) }
        var activeBook by remember { mutableStateOf<Pair<Book, String?>?>(null) }
        var activeAuthor by remember { mutableStateOf<Author?>(null) }

        LaunchedEffect(launchPoemId.value) {
            launchPoemId.value?.let {
                activePoemId = it
                launchPoemId.value = null
            }
        }

        // 详情页栈（诗文 / 古籍 / 作者）
        if (activePoemId != null) {
            PoemDetailScreen(
                poemId = activePoemId!!,
                db = db,
                client = client,
                settings = settings,
                fontFamily = fontFamily,
                onBack = { activePoemId = null },
                onPlayAudio = { track ->
                    if (playerState.isPlaying) {
                        audioPlayer.togglePlayPause()
                    } else {
                        audioPlayer.playTrack(track)
                    }
                },
                onOpenAuthor = { aid, name ->
                    val found = db.getAuthors(query = name, limit = 1).firstOrNull()
                        ?: Author(id = aid, name = name)
                    activePoemId = null
                    activeAuthor = found
                },
                onRequestSaveGallery = { /* 新版系统走 MediaStore 无需授权，保留接口兼容低版本 */ }
            )
            return
        }

        if (activeBook != null) {
            BookReaderScreen(
                book = activeBook!!.first,
                initialChapterId = activeBook!!.second,
                db = db,
                client = client,
                settings = settings,
                fontFamily = fontFamily,
                onBack = { activeBook = null },
                onPlayAudio = { track ->
                    audioPlayer.playTrack(track)
                }
            )
            return
        }

        if (activeAuthor != null) {
            val author = activeAuthor!!
            var detailAuthor by remember(author.id) { mutableStateOf(author) }
            var authorPoems by remember(author.name) { mutableStateOf(db.getPoemsByAuthor(author.name)) }
            LaunchedEffect(author.id) {
                if (author.id.isNotBlank() && !author.isFullFetched) {
                    client.fetchAuthorDetail(author.id)?.let { (bio, avatar) ->
                        db.updateAuthorDetail(author.id, bio, avatar)
                        detailAuthor = detailAuthor.copy(bio = bio, avatarUrl = avatar, isFullFetched = true)
                    }
                }
            }
            PaperScaffoldBackground(paper = settings.paper, darkMode = settings.darkMode) {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { activeAuthor = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = pal.ink)
                        }
                        Text(detailAuthor.name, fontFamily = fontFamily, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = pal.ink)
                        if (detailAuthor.dynasty.isNotBlank()) {
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(pal.inkMuted.copy(alpha = 0.15f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(detailAuthor.dynasty, fontSize = 11.sp, color = pal.inkMuted)
                            }
                        }
                    }
                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // 人物小传卡片：头像居左 + 小传（参照原作作者详情页）
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(pal.card)
                                    .border(1.dp, pal.cardBorder, RoundedCornerShape(14.dp))
                                    .padding(16.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                NetworkImageOrFallback(
                                    url = detailAuthor.avatarUrl,
                                    fallbackText = detailAuthor.name.take(1),
                                    fallbackBg = pal.accent.copy(alpha = 0.16f),
                                    fallbackFg = pal.accent,
                                    modifier = Modifier.size(52.dp).clip(CircleShape)
                                )
                                Spacer(Modifier.width(14.dp))
                                Column {
                                    Text("人物小传", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = pal.accent)
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        detailAuthor.bio.ifBlank { "暂无简介" },
                                        fontFamily = fontFamily,
                                        fontSize = 15.sp,
                                        lineHeight = 24.sp,
                                        color = pal.ink
                                    )
                                }
                            }
                        }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("本地收录名篇 (${authorPoems.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = pal.accent)
                            }
                        }
                        item {
                            if (authorPoems.isEmpty()) {
                                Text(
                                    "本地尚未收录该作者名篇，联网解析古文岛后可入库阅读。",
                                    fontSize = 12.sp,
                                    color = pal.inkMuted,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                        }
                        items(authorPoems) { p ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(pal.card)
                                    .border(1.dp, pal.cardBorder, RoundedCornerShape(12.dp))
                                    .clickable {
                                        activeAuthor = null
                                        activePoemId = p.id
                                    }
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(p.title, fontFamily = fontFamily, fontSize = 16.sp, color = pal.ink, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(8.dp))
                                Text("赏读 ›", fontSize = 12.sp, color = pal.accent)
                            }
                        }
                    }
                }
            }
            return
        }

        // 主框架（方案 A：底部 4 栏 文库 / 听诗 / 书架 / 我的）
        PaperScaffoldBackground(paper = settings.paper, darkMode = settings.darkMode) {
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Box(modifier = Modifier.weight(1f)) {
                    when (bottomTab) {
                        "wenku" -> WenkuTab(
                            db = db,
                            client = client,
                            settings = settings,
                            fontFamily = fontFamily,
                            onOpenPoem = { activePoemId = it },
                            onOpenBook = { activeBook = it to null },
                            onOpenAuthor = { activeAuthor = it },
                            onOpenAuthorId = { aid, name ->
                                activePoemId = null
                                activeAuthor = db.getAuthors(query = name, limit = 1).firstOrNull()
                                    ?: Author(id = aid, name = name)
                            },
                            onPlayAudio = { track ->
                                audioPlayer.playTrack(track)
                                bottomTab = "listen"
                            }
                        )
                        "listen" -> ListenTab(
                            db = db,
                            player = audioPlayer,
                            playerState = playerState,
                            settings = settings,
                            fontFamily = fontFamily
                        )
                        "shelf" -> ShelfTab(
                            db = db,
                            settings = settings,
                            fontFamily = fontFamily,
                            onOpenPoem = { activePoemId = it },
                            onResumeBook = { bookId, chId ->
                                val b = db.getBooks().firstOrNull { it.id == bookId } ?: Book(id = bookId, title = "古籍")
                                activeBook = b to chId
                            }
                        )
                        else -> MineTab(
                            db = db,
                            settings = settings,
                            fontFamily = fontFamily,
                            onUpdateSettings = { updated ->
                                settings = updated
                                prefs.save(updated)
                            }
                        )
                    }
                }

                // 底部四栏导航
                HorizontalDivider(color = pal.cardBorder)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(pal.tabBar)
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    BottomNavItem("文库", Icons.AutoMirrored.Filled.MenuBook, bottomTab == "wenku", pal) { bottomTab = "wenku" }
                    BottomNavItem("听诗", Icons.Default.Headphones, bottomTab == "listen", pal) { bottomTab = "listen" }
                    BottomNavItem("书架", Icons.Default.Bookmarks, bottomTab == "shelf", pal) { bottomTab = "shelf" }
                    BottomNavItem("我的", Icons.Default.Settings, bottomTab == "mine", pal) { bottomTab = "mine" }
                }
            }
        }
    }

    @Composable
    private fun BottomNavItem(
        label: String,
        icon: ImageVector,
        selected: Boolean,
        pal: ManJuanPalette,
        onClick: () -> Unit
    ) {
        val interaction = remember { mutableStateOf(false) }
        val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        LaunchedEffect(source) { source.interactions.collect { interaction.value = it is androidx.compose.foundation.interaction.PressInteraction.Press } }
        val scale by animateFloatAsState(if (interaction.value) 0.9f else 1f, label = "tabScale")
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .scale(scale)
                .clickable(
                    interactionSource = source,
                    indication = null,
                    onClick = onClick
                )
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Icon(icon, contentDescription = label, tint = if (selected) pal.accent else pal.inkMuted, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) pal.accent else pal.inkMuted
            )
        }
    }
}
