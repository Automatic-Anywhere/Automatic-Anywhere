package com.automaticanywhere.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

object ApkInstaller {

    /**
     * Trả về (downloadUrl, fileName) của asset .apk trong release mới nhất.
     */
    suspend fun findLatestApk(repoName: String): Pair<String, String>? =
        withContext(Dispatchers.IO) {
            val client = OkHttpClient()
            val url =
                "https://api.github.com/repos/Automatic-Anywhere/$repoName/releases/latest"

            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Automatic-Anywhere-App")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string() ?: return@withContext null
                val assets: JSONArray = JSONObject(body).optJSONArray("assets")
                    ?: return@withContext null

                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    val name = a.optString("name")
                    val downloadUrl = a.optString("browser_download_url")
                    if (name.lowercase().endsWith(".apk") && downloadUrl.isNotBlank()) {
                        return@withContext downloadUrl to name
                    }
                }
                null
            }
        }

    /**
     * Dùng cho tính năng "Cập nhật app":
     * trả về (downloadUrl, fileName, version) của release mới nhất của repo chỉ định.
     * So sánh version với app hiện tại ở MainActivity.
     */
    suspend fun findLatestReleaseForUpdate(
        repoName: String
    ): Triple<String, String, String>? = withContext(Dispatchers.IO) {
        val client = OkHttpClient()
        val url = "https://api.github.com/repos/Automatic-Anywhere/$repoName/releases/latest"

        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Automatic-Anywhere-App")
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext null
            val body = resp.body?.string() ?: return@withContext null
            val json = JSONObject(body)
            val tag = json.optString("tag_name").trim()
            val assets = json.optJSONArray("assets") ?: return@withContext null

            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                val name = a.optString("name")
                val downloadUrl = a.optString("browser_download_url")
                if (name.lowercase().endsWith(".apk") && downloadUrl.isNotBlank()) {
                    return@withContext Triple(downloadUrl, name, tag)
                }
            }
            null
        }
    }

    suspend fun downloadApk(
        context: Context,
        url: String,
        fileName: String,
        onProgress: (Int) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.getExternalFilesDir(null), "apk").apply { mkdirs() }
        val outFile = File(dir, fileName)

        val client = OkHttpClient()
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Automatic-Anywhere-App")
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw RuntimeException("Tải thất bại: HTTP ${resp.code}")
            }
            val body = resp.body ?: throw RuntimeException("Không có dữ liệu")
            val total = body.contentLength()
            var downloaded = 0L
            var lastPercent = -1

            body.byteStream().use { input ->
                FileOutputStream(outFile).use { output ->
                    val buf = ByteArray(8 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        if (total > 0) {
                            val pct = ((downloaded * 100) / total).toInt()
                            if (pct != lastPercent) {
                                lastPercent = pct
                                onProgress(pct)
                            }
                        }
                    }
                }
            }
        }
        outFile
    }

    fun hasInstallPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
    }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun installApk(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    /**
     * Đọc versionName hiện tại của app.
     */
    @Suppress("DEPRECATION")
    fun getInstalledVersionName(context: Context): String {
        return try {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                ).versionName ?: "?"
            } else {
                pm.getPackageInfo(context.packageName, 0).versionName ?: "?"
            }
        } catch (e: Exception) {
            "?"
        }
    }
}
