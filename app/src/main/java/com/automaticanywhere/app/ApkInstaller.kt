package com.automaticanywhere.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream

object ApkInstaller {

    /**
     * Gọi GitHub API lấy release mới nhất của repo, tìm asset .apk.
     * Trả về URL download + tên file. Nếu không có release → trả null.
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
                val assets: JSONArray = org.json.JSONObject(body).optJSONArray("assets")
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
     * Tải APK từ URL về thư mục riêng của app (getExternalFilesDir/apk),
     * báo tiến trình 0..100 qua callback.
     */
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

    /**
     * Kiểm tra quyền "Cài đặt ứng dụng không rõ nguồn gốc".
     * Nếu chưa có → mở màn hình Settings để user cấp.
     */
    fun hasInstallPermission(context: Context): Boolean {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
    }

    fun openInstallPermissionSettings(context: Context) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    /**
     * Mở installer hệ thống để cài file APK.
     */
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
}
