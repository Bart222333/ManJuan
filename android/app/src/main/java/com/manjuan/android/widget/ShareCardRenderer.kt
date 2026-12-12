package com.manjuan.android.widget

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.manjuan.android.data.CalligraphyFont
import com.manjuan.android.data.PaperTheme

/**
 * 古风书刻卡片渲染引擎：
 * 1) 供「无水印诗词分享签」导出高清长图至系统相册
 * 2) 供 Android 桌面「每日名句」小组件渲染真书法字体与山水信纸
 */
object ShareCardRenderer {

    fun loadTypeface(context: Context, font: CalligraphyFont): Typeface {
        return try {
            val path = font.assetPath ?: return Typeface.SANS_SERIF
            Typeface.createFromAsset(context.assets, path)
        } catch (_: Exception) {
            Typeface.SANS_SERIF
        }
    }

    fun loadPaperBitmap(context: Context, paper: PaperTheme, darkMode: Boolean): Bitmap? {
        return try {
            val asset = if (darkMode) paper.darkBg else paper.lightBg
            context.assets.open(asset).use { BitmapFactory.decodeStream(it) }
        } catch (_: Exception) {
            null
        }
    }

    /** 渲染高清无水印诗词分享签 (1080 x 1440) */
    fun renderShareCard(
        context: Context,
        title: String,
        subtitle: String,
        body: String,
        paper: PaperTheme,
        font: CalligraphyFont,
        darkMode: Boolean
    ): Bitmap {
        val width = 1080
        val height = 1440
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // 背景宣纸 / 山水信纸
        val bg = loadPaperBitmap(context, paper, darkMode)
        if (bg != null) {
            val src = Rect(0, 0, bg.width, bg.height)
            val dst = Rect(0, 0, width, height)
            canvas.drawBitmap(bg, src, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            bg.recycle()
        } else {
            canvas.drawColor(if (darkMode) Color.parseColor("#1D1F1C") else Color.parseColor("#F4F1E6"))
        }

        // 柔和阅读蒙层确保文字清晰
        val overlay = Paint().apply {
            color = if (darkMode) Color.argb(120, 20, 22, 19) else Color.argb(115, 250, 248, 240)
        }
        canvas.drawRect(72f, 96f, width - 72f, height - 96f, overlay)

        // 雅致双线边框
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = if (darkMode) Color.argb(110, 180, 190, 165) else Color.argb(110, 93, 97, 70)
        }
        canvas.drawRect(88f, 112f, width - 88f, height - 112f, borderPaint)

        val tf = loadTypeface(context, font)
        val inkColor = if (darkMode) Color.parseColor("#ECE9DF") else Color.parseColor("#2B2A25")
        val subColor = if (darkMode) Color.parseColor("#A7B89A") else Color.parseColor("#5D6146")

        // 标题
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            textSize = 64f
            color = inkColor
        }
        val titleLayout = StaticLayout.Builder.obtain(title, 0, title.length, titlePaint, width - 240)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(12f, 1.15f)
            .build()
        canvas.save()
        canvas.translate(120f, 200f)
        titleLayout.draw(canvas)
        canvas.restore()

        // 朝代与作者
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            textSize = 36f
            color = subColor
            textAlign = Paint.Align.CENTER
        }
        val subY = 200f + titleLayout.height + 54f
        canvas.drawText(subtitle, width / 2f, subY, subPaint)

        // 正文
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            textSize = 46f
            color = inkColor
        }
        val trimmedBody = if (body.length > 260) body.take(260) + "……" else body
        val bodyLayout = StaticLayout.Builder.obtain(trimmedBody, 0, trimmedBody.length, bodyPaint, width - 260)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(26f, 1.25f)
            .build()
        canvas.save()
        canvas.translate(130f, subY + 76f)
        bodyLayout.draw(canvas)
        canvas.restore()

        // 右下角朱砂小印「漫卷」
        val sealPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#A63A2B")
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        val sealRect = RectF(width - 210f, height - 230f, width - 134f, height - 154f)
        canvas.drawRoundRect(sealRect, 8f, 8f, sealPaint)
        val sealText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            color = Color.parseColor("#A63A2B")
            textSize = 28f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("漫卷", sealRect.centerX(), sealRect.centerY() + 10f, sealText)

        return bmp
    }

    /** 渲染桌面「每日名句」小组件卡片（支持 2x2 / 4x2 / 4x4 三种规格，单帧控制在 900KB 内确保 Binder 稳定传输） */
    fun renderWidgetCard(
        context: Context,
        quote: String,
        source: String,
        paper: PaperTheme,
        font: CalligraphyFont,
        darkMode: Boolean,
        w: Int = 640,
        h: Int = 320
    ): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val clipPath = Path().apply {
            addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 32f, 32f, Path.Direction.CW)
        }
        canvas.clipPath(clipPath)

        val bg = loadPaperBitmap(context, paper, darkMode)
        if (bg != null) {
            val scale = maxOf(w.toFloat() / bg.width, h.toFloat() / bg.height)
            val dw = bg.width * scale
            val dh = bg.height * scale
            val left = (w - dw) / 2f
            val top = (h - dh) / 2f
            canvas.drawBitmap(bg, null, RectF(left, top, left + dw, top + dh), Paint(Paint.FILTER_BITMAP_FLAG))
            bg.recycle()
        } else {
            canvas.drawColor(if (darkMode) Color.parseColor("#1D1F1C") else Color.parseColor("#F4F1E6"))
        }

        // 轻柔渐变遮罩（保留山水意境，同时保证文字清晰）
        val overlay = Paint().apply {
            color = if (darkMode) Color.argb(95, 18, 20, 17) else Color.argb(85, 252, 249, 240)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), overlay)

        // 极细内框线
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = if (darkMode) Color.argb(55, 200, 210, 185) else Color.argb(55, 93, 97, 70)
        }
        canvas.drawRoundRect(RectF(14f, 14f, w - 14f, h - 14f), 24f, 24f, framePaint)

        val tf = loadTypeface(context, font)
        val isSquare = w == h
        val baseSize = when {
            isSquare && w >= 450 -> if (quote.length > 40) 26f else 32f
            isSquare -> if (quote.length > 20) 22f else 26f
            else -> if (quote.length > 26) 30f else 35f
        }
        val quotePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            textSize = baseSize
            color = if (darkMode) Color.parseColor("#EFECE2") else Color.parseColor("#24231E")
        }
        val hPad = if (isSquare) 38f else 52f
        val layout = StaticLayout.Builder.obtain(quote, 0, quote.length, quotePaint, (w - hPad * 2).toInt())
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(14f, 1.25f)
            .build()
        val topY = ((h - layout.height) / 2f - 18f).coerceAtLeast(36f)
        canvas.save()
        canvas.translate(hPad, topY)
        layout.draw(canvas)
        canvas.restore()

        // 左下角：出处
        val srcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            textSize = if (isSquare && w < 400) 15f else 19f
            color = if (darkMode) Color.parseColor("#B5C4A8") else Color.parseColor("#5D6146")
            textAlign = Paint.Align.LEFT
        }
        val maxSrcChars = if (isSquare && w < 400) 11 else 20
        val shortSource = if (source.length > maxSrcChars) source.take(maxSrcChars) + "…" else source
        canvas.drawText("—— $shortSource", 34f, h - 34f, srcPaint)

        // 右下角：朱砂小印「漫卷」
        val sealColor = Color.parseColor("#A63A2B")
        val sealPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = sealColor
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val sealRect = RectF(w - 74f, h - 64f, w - 34f, h - 26f)
        canvas.drawRoundRect(sealRect, 5f, 5f, sealPaint)
        val sealTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            color = sealColor
            textSize = 14f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("漫卷", sealRect.centerX(), sealRect.centerY() + 5f, sealTxt)

        return bmp
    }

    /** 保存高清分享签至系统相册 */
    fun saveBitmapToGallery(context: Context, bitmap: Bitmap, filename: String): Boolean {
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$filename.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/ManJuan")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}
