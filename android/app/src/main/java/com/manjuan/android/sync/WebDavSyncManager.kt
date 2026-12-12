package com.manjuan.android.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * WebDAV 跨端同步器（适配威联通 QNAP NAS / 坚果云等标准 WebDAV）
 * 与 GitHub Releases 检查更新工具
 */
class WebDavSyncManager {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun normalizeUrl(baseUrl: String): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        return if (trimmed.endsWith(".json")) trimmed else "$trimmed/manjuan_sync.json"
    }

    suspend fun uploadJson(baseUrl: String, user: String, pass: String, json: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val target = normalizeUrl(baseUrl)
                val reqBuilder = Request.Builder()
                    .url(target)
                    .put(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
                if (user.isNotBlank()) {
                    reqBuilder.header("Authorization", Credentials.basic(user, pass))
                }
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 201 && resp.code != 204) {
                        error("WebDAV 上传失败 (HTTP ${resp.code})")
                    }
                    "已上传同步至 WebDAV"
                }
            }
        }

    suspend fun downloadJson(baseUrl: String, user: String, pass: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val target = normalizeUrl(baseUrl)
                val reqBuilder = Request.Builder().url(target).get()
                if (user.isNotBlank()) {
                    reqBuilder.header("Authorization", Credentials.basic(user, pass))
                }
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("WebDAV 拉取失败 (HTTP ${resp.code})")
                    }
                    resp.body?.string().orEmpty()
                }
            }
        }

    /** 检查 GitHub Releases 最新版本（不消耗 API 额度，利用 /releases/latest 302 重定向） */
    suspend fun checkLatestVersion(repoSlug: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val noRedirect = client.newBuilder().followRedirects(false).build()
            val req = Request.Builder().url("https://github.com/$repoSlug/releases/latest").build()
            noRedirect.newCall(req).execute().use { resp ->
                val loc = resp.header("Location").orEmpty()
                val tag = loc.substringAfterLast("/tag/", "")
                if (tag.isBlank()) "已是最新版本" else tag
            }
        }
    }
}
