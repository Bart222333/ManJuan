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
 * 漫卷桌面「每日名句」小组件
 * 点击卡片直达原诗，点击右上角 ↻ 切换下一句。
 */
class DailyQuoteWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_NEXT = "com.manjuan.android.ACTION_WIDGET_NEXT"

        fun refreshAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, DailyQuoteWidgetProvider::class.java))
            ids.forEach { updateWidget(context, mgr, it) }
        }

        fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val db = ManJuanDatabase(context)
            val settings = PrefsStore(context).load()
            val quote = db.getRandomMingju()
            val text = quote?.content ?: "醉后不知天在水，满船清梦压星河。"
            val src = if (quote != null) "${quote.author}${quote.poemTitle}" else "唐温如《题龙阳县青草湖》"
            val poemId = quote?.poemId.orEmpty()

            val bmp = ShareCardRenderer.renderWidgetCard(
                context = context,
                quote = text,
                source = src,
                paper = settings.paper,
                font = settings.font,
                darkMode = settings.darkMode
            )

            val views = RemoteViews(context.packageName, R.layout.widget_daily_quote)
            views.setImageViewBitmap(R.id.widget_card_image, bmp)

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
            views.setOnClickPendingIntent(R.id.widget_card_image, openPi)

            val nextIntent = Intent(context, DailyQuoteWidgetProvider::class.java).apply {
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
        appWidgetIds.forEach { updateWidget(context, appWidgetManager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_NEXT) {
            refreshAll(context)
        }
    }
}
