package com.manjuan.android.data

import android.content.Context

class PrefsStore(context: Context) {
    private val sp = context.getSharedPreferences("manjuan_prefs", Context.MODE_PRIVATE)

    fun load(): AppSettings = AppSettings(
        font = CalligraphyFont.fromKey(sp.getString("font", CalligraphyFont.MINGCHAOTI.key)),
        paper = PaperTheme.fromKey(sp.getString("paper", PaperTheme.RUNHUANG.key)),
        darkMode = sp.getBoolean("dark_mode", false),
        fontSizeSp = sp.getFloat("font_size", 19f),
        webDavUrl = sp.getString("webdav_url", "").orEmpty(),
        webDavUser = sp.getString("webdav_user", "").orEmpty(),
        webDavPassword = sp.getString("webdav_pwd", "").orEmpty()
    )

    fun save(s: AppSettings) {
        sp.edit()
            .putString("font", s.font.key)
            .putString("paper", s.paper.key)
            .putBoolean("dark_mode", s.darkMode)
            .putFloat("font_size", s.fontSizeSp)
            .putString("webdav_url", s.webDavUrl)
            .putString("webdav_user", s.webDavUser)
            .putString("webdav_pwd", s.webDavPassword)
            .apply()
    }
}
