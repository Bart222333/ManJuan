package com.manjuan.android.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.manjuan.android.MainActivity
import com.manjuan.android.R
import com.manjuan.android.data.ManJuanDatabase
import com.manjuan.android.data.PrefsStore

/**
 * 漫卷桌面「每日名句」小组件（支持 4x2 / 2x2 / 4x4 三种桌面规格）
 * 点击卡片直达原诗，点击右上角 ↻ 切换下一句。
 */
open class DailyQuoteWidgetProvider(
    private val cardWidth: Int = 640,
    private val cardHeight: Int = 320,
    private val isLargePoemMode: Boolean = false
) : AppWidgetProvider() {

    companion object {
        const val ACTION_NEXT = "com.manjuan.android.ACTION_WIDGET_NEXT"

        fun refreshAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            listOf(
                Triple(DailyQuoteWidgetProvider::class.java, 640 to 320, false),
                Triple(DailyQuoteSmallWidgetProvider::class.java, 340 to 340, false),
                Triple(DailyQuoteLargeWidgetProvider::class.java, 480 to 480, true)
            ).forEach { (cls, size, largeMode) ->
                val ids = mgr.getAppWidgetIds(ComponentName(context, cls))
                ids.forEach { updateWidget(context, mgr, it, cls, size.first, size.second, largeMode) }
            }
        }

        fun updateWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int,
            providerClass: Class<*> = DailyQuoteWidgetProvider::class.java,
            w: Int = 640,
            h: Int = 320,
            largePoemMode: Boolean = false
        ) {
            val db = ManJuanDatabase(context)
            val settings = PrefsStore(context).load()
            var text = "醉后不知天在水，满船清梦压星河。"
            var src = "唐温如《题龙阳县青草湖》"
            var poemId = ""

            if (largePoemMode) {
                val poem = db.getPoems(limit = 60).randomOrNull()
                if (poem != null && poem.content.length <= 96) {
                    text = "${poem.title}\n\n${poem.content}"
                    src = "${poem.dynasty}·${poem.author}"
                    poemId = poem.id
                } else {
                    val quote = db.getRandomMingju()
                    if (quote != null) {
                        text = quote.content
                        src = "${quote.author}${quote.poemTitle}"
                        poemId = quote.poemId
                    }
                }
            } else {
                val quote = db.getRandomMingju()
                if (quote != null) {
                    text = quote.content
                    src = "${quote.author}${quote.poemTitle}"
                    poemId = quote.poemId
                }
            }

            val layoutId = if (largePoemMode) R.layout.widget_daily_quote_large else R.layout.widget_daily_quote
            val views = RemoteViews(context.packageName, layoutId)
            views.setInt(
                R.id.widget_root,
                "setBackgroundResource",
                if (settings.darkMode) R.drawable.gsw_widget_bg_dark else R.drawable.gsw_widget_bg_light
            )
            views.setImageViewResource(
                R.id.widget_refresh_btn,
                if (settings.darkMode) R.drawable.gsw_widget_refresh_dark else R.drawable.gsw_widget_refresh
            )
            if (largePoemMode) {
                ShareCardRenderer.renderRandomIllustration(context)?.let { artBmp ->
                    views.setImageViewBitmap(R.id.widget_art_image, artBmp)
                }
            }
            views.setTextViewText(R.id.widget_quote_text, text)
            views.setTextViewText(R.id.widget_source_text, src)
            views.setTextViewTextSize(
                R.id.widget_quote_text,
                android.util.TypedValue.COMPLEX_UNIT_SP,
                if (w == h && w < 400) 15f else 17f
            )
            views.setTextColor(
                R.id.widget_quote_text,
                android.graphics.Color.parseColor(if (settings.darkMode) "#ECEAE0" else "#333333")
            )
            views.setTextColor(
                R.id.widget_source_text,
                android.graphics.Color.parseColor(if (settings.darkMode) "#999999" else "#666666")
            )
            if (!largePoemMode) {
                views.setInt(
                    R.id.widget_source_bar,
                    "setBackgroundColor",
                    android.graphics.Color.parseColor(if (settings.darkMode) "#7A7A70" else "#8C8C7E")
                )
            }

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("open_poem_id", poemId)
            }
            val openPi = PendingIntent.getActivity(
                context,
                widgetId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_content_box, openPi)
            if (largePoemMode) {
                views.setOnClickPendingIntent(R.id.widget_art_image, openPi)
            }

            val nextIntent = Intent(context, providerClass).apply {
                action = ACTION_NEXT
            }
            val nextPi = PendingIntent.getBroadcast(
                context,
                1000 + widgetId,
                nextIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, nextPi)

            manager.updateAppWidget(widgetId, views)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach {
            updateWidget(context, appWidgetManager, it, this::class.java, cardWidth, cardHeight, isLargePoemMode)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_NEXT) {
            refreshAll(context)
        }
    }
}

class DailyQuoteSmallWidgetProvider : DailyQuoteWidgetProvider(340, 340, false)
class DailyQuoteLargeWidgetProvider : DailyQuoteWidgetProvider(480, 480, true)
