package com.manjuan.android.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Typeface
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import com.manjuan.android.data.CalligraphyFont
import com.manjuan.android.data.PaperTheme

data class ManJuanPalette(
    val bgFallback: Color,
    val overlay: Color,
    val card: Color,
    val cardBorder: Color,
    val ink: Color,
    val inkMuted: Color,
    val accent: Color,
    val translateGreen: Color,
    val noteAmber: Color,
    val sealRed: Color,
    val tabBar: Color
)

fun paletteFor(darkMode: Boolean): ManJuanPalette = if (darkMode) {
    ManJuanPalette(
        bgFallback = Color(0xFF1B1D1A),
        overlay = Color(0xB8181A17),
        card = Color(0xCC262924),
        cardBorder = Color(0xFF393E35),
        ink = Color(0xFFE9E6DA),
        inkMuted = Color(0xFFA09E92),
        accent = Color(0xFF9FB88C),
        translateGreen = Color(0xFF7CB692),
        noteAmber = Color(0xFFD2B25C),
        sealRed = Color(0xFFC85A4B),
        tabBar = Color(0xF21A1C19)
    )
} else {
    ManJuanPalette(
        bgFallback = Color(0xFFE7E6D5),
        overlay = Color(0x9CEAE9D8),
        card = Color(0xEBF6F5EC),
        cardBorder = Color(0x55CBC8B4),
        ink = Color(0xFF262621),
        inkMuted = Color(0xFF8A887B),
        accent = Color(0xFF5D6146),
        translateGreen = Color(0xFF477A5B),
        noteAmber = Color(0xFF9F7E12),
        sealRed = Color(0xFFA63A2B),
        tabBar = Color(0xF5F4F3E8)
    )
}

@Composable
fun rememberCalligraphyFontFamily(font: CalligraphyFont): FontFamily {
    val context = LocalContext.current
    return remember(font) {
        loadComposeFontFamily(context, font)
    }
}

private val typefaceCache = mutableMapOf<String, FontFamily>()

fun loadComposeFontFamily(context: Context, font: CalligraphyFont): FontFamily {
    val path = font.assetPath ?: return FontFamily.SansSerif
    typefaceCache[path]?.let { return it }
    return try {
        val tf = Typeface.createFromAsset(context.assets, path)
        FontFamily(tf).also { typefaceCache[path] = it }
    } catch (_: Exception) {
        FontFamily.SansSerif
    }
}

@Composable
fun rememberPaperImage(paper: PaperTheme, darkMode: Boolean): ImageBitmap? {
    val context = LocalContext.current
    val asset = if (darkMode) paper.darkBg else paper.lightBg
    return remember(asset) {
        try {
            context.assets.open(asset).use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
        } catch (_: Exception) {
            null
        }
    }
}

/** 全局古风宣纸/山水信纸背景容器 */
@Composable
fun PaperScaffoldBackground(
    paper: PaperTheme,
    darkMode: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val pal = paletteFor(darkMode)
    val bgImg = rememberPaperImage(paper, darkMode)
    Box(modifier = modifier.fillMaxSize().background(pal.bgFallback)) {
        if (bgImg != null) {
            Image(
                bitmap = bgImg,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }
        Box(modifier = Modifier.fillMaxSize().background(pal.overlay))
        content()
    }
}
