package com.example.core.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val latestVersion: String,
    val releaseTitle: String,
    val changelog: String,
    val apkDownloadUrl: String,
    val hasUpdate: Boolean
)

object AppUpdateManager {
    private const val TAG = "AppUpdateManager"
    private const val PAGES_VERSION_URL = "https://ritikkumarai.github.io/swarix/version.json"
    private const val RAW_VERSION_URL = "https://raw.githubusercontent.com/RitikkumarAI/swarix/main/docs/version.json"
    private const val RELEASES_API_URL = "https://api.github.com/repos/RitikkumarAI/swarix/releases/latest"
    private const val FALLBACK_APK_URL = "https://github.com/RitikkumarAI/swarix/releases/download/v3.14/swarix.apk"

    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .build()

    suspend fun checkForUpdate(currentVersionName: String): AppUpdateInfo? = withContext(Dispatchers.IO) {
        // Priority 1: Check Raw GitHub & GitHub Pages static version endpoints with cache-busting
        val cacheBuster = System.currentTimeMillis()
        val staticEndpoints = listOf(RAW_VERSION_URL, PAGES_VERSION_URL)
        var bestUpdateInfo: AppUpdateInfo? = null
        for (url in staticEndpoints) {
            try {
                val req = Request.Builder()
                    .url("$url?cb=$cacheBuster")
                    .cacheControl(okhttp3.CacheControl.FORCE_NETWORK)
                    .addHeader("Cache-Control", "no-cache, no-store, must-revalidate")
                    .addHeader("User-Agent", "Swarix-Android-App")
                    .build()
                val resp = client.newCall(req).execute()
                if (resp.isSuccessful) {
                    val rawBody = resp.body?.string()
                    if (!rawBody.isNullOrBlank()) {
                        val json = JSONObject(rawBody)
                        val vName = json.optString("versionName", "").removePrefix("v").trim()
                        if (vName.isNotBlank()) {
                            val releaseTitle = json.optString("releaseTitle", "Swarix v$vName")
                            val changelog = json.optString("changelog", "Bug fixes & new features.")
                            val downloadUrl = json.optString("apkUrl", FALLBACK_APK_URL)
                            val hasUpdate = isVersionNewer(vName, currentVersionName)
                            val info = AppUpdateInfo(
                                latestVersion = vName,
                                releaseTitle = releaseTitle,
                                changelog = changelog,
                                apkDownloadUrl = downloadUrl,
                                hasUpdate = hasUpdate
                            )
                            if (bestUpdateInfo == null || isVersionNewer(info.latestVersion, bestUpdateInfo.latestVersion)) {
                                bestUpdateInfo = info
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Static version check failed for $url: ${e.message}")
            }
        }
        if (bestUpdateInfo != null) {
            return@withContext bestUpdateInfo
        }

        // Priority 2: Fallback to GitHub Releases REST API
        try {
            val request = Request.Builder()
                .url(RELEASES_API_URL)
                .addHeader("Accept", "application/vnd.github.v3+json")
                .addHeader("User-Agent", "Swarix-Android-App")
                .build()

            val response = client.newCall(request).execute()
            if (!response.isSuccessful) {
                return@withContext null
            }

            val body = response.body?.string() ?: return@withContext null
            val json = JSONObject(body)
            val tagName = json.optString("tag_name", "latest").removePrefix("v").trim()
            val releaseTitle = json.optString("name", "New Update")
            val changelog = json.optString("body", "Bug fixes & new features.")

            var downloadUrl = FALLBACK_APK_URL
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true) && !name.contains("debug", ignoreCase = true)) {
                        downloadUrl = asset.optString("browser_download_url", FALLBACK_APK_URL)
                        break
                    }
                }
            }

            val hasUpdate = isVersionNewer(tagName, currentVersionName)
            AppUpdateInfo(
                latestVersion = tagName,
                releaseTitle = releaseTitle,
                changelog = changelog,
                apkDownloadUrl = downloadUrl,
                hasUpdate = hasUpdate
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to check for updates from GitHub API", e)
            null
        }
    }

    private fun isVersionNewer(remote: String, local: String): Boolean {
        if (remote.equals("latest", ignoreCase = true)) return false
        val rParts = remote.split(".").mapNotNull { it.toIntOrNull() }
        val lParts = local.split(".").mapNotNull { it.toIntOrNull() }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val l = lParts.getOrElse(i) { 0 }
            if (r > l) return true
            if (r < l) return false
        }
        return false
    }

    suspend fun downloadApk(
        context: Context,
        downloadUrl: String,
        onProgress: (Float) -> Unit
    ): File? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(downloadUrl)
                .addHeader("User-Agent", "Swarix-Android-App")
                .build()

            val response = client.newCall(request).execute()
            val body = response.body ?: return@withContext null
            val contentLength = body.contentLength()

            val targetFile = File(context.cacheDir, "swarix_update.apk")
            if (targetFile.exists()) {
                targetFile.delete()
            }

            body.byteStream().use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var bytesRead: Int
                    var totalRead = 0L
                    var lastUpdateMs = 0L
                    var lastProgress = 0f

                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                        totalRead += bytesRead
                        if (contentLength > 0) {
                            val progress = (totalRead.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f)
                            val now = System.currentTimeMillis()
                            if (progress - lastProgress >= 0.01f || now - lastUpdateMs >= 200L || progress >= 1f) {
                                lastProgress = progress
                                lastUpdateMs = now
                                withContext(Dispatchers.Main.immediate) {
                                    onProgress(progress)
                                }
                            }
                        }
                    }
                    output.flush()
                }
            }
            targetFile
        } catch (e: Exception) {
            Log.e(TAG, "Error downloading update APK", e)
            null
        }
    }

    fun installApk(context: Context, apkFile: File) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (!context.packageManager.canRequestPackageInstalls()) {
                    val settingsIntent = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(settingsIntent)
                    return
                }
            }

            val authority = "${context.packageName}.fileprovider"
            val uri: Uri = FileProvider.getUriForFile(context, authority, apkFile)

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch package installer", e)
        }
    }
}

