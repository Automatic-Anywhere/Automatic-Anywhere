package com.automaticanywhere.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    RepoGridScreen()
                }
            }
        }
    }
}

data class DownloadState(
    val repoName: String? = null,
    val progress: Int = 0,
    val message: String? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepoGridScreen() {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var repos by remember { mutableStateOf<List<GitHubRepo>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var download by remember { mutableStateOf<DownloadState?>(null) }

    fun load() {
        scope.launch {
            loading = true
            error = null
            try {
                repos = fetchApkRepos()
            } catch (e: Exception) {
                error = e.message ?: "Lỗi không xác định"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    fun onRepoClick(repo: GitHubRepo) {
        // Tránh bấm khi đang tải
        if (download != null) return

        scope.launch {
            // Bước 1: xin quyền cài đặt nếu chưa có
            if (!ApkInstaller.hasInstallPermission(context)) {
                download = DownloadState(
                    repoName = repo.name,
                    progress = 0,
                    message = "Vui lòng bật \"Cài đặt ứng dụng không rõ nguồn gốc\" cho Automatic-Anywhere, rồi quay lại bấm lại."
                )
                ApkInstaller.openInstallPermissionSettings(context)
                return@launch
            }

            try {
                download = DownloadState(repo.name, 0, "Đang tìm bản phát hành…")

                val latest = ApkInstaller.findLatestApk(repo.name)
                if (latest == null) {
                    download = DownloadState(
                        repo.name, 0,
                        "Repo \"${repo.name}\" chưa có bản release nào chứa file .apk."
                    )
                    return@launch
                }

                val (url, fileName) = latest
                download = DownloadState(repo.name, 0, "Đang tải $fileName…")

                val apkFile = ApkInstaller.downloadApk(context, url, fileName) { pct ->
                    scope.launch { download = download?.copy(progress = pct) }
                }

                download = DownloadState(repo.name, 100, "Đang mở trình cài đặt…")
                ApkInstaller.installApk(context, apkFile)

                download = null
            } catch (e: Exception) {
                download = DownloadState(
                    repo.name, 0,
                    "Lỗi: ${e.message ?: "không xác định"}"
                )
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "Automatic-Anywhere",
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Trình cài đặt APK",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { load() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Tải lại")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))

                error != null -> Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "Không tải được danh sách",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        error.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { load() }) { Text("Thử lại") }
                }

                repos.isEmpty() -> Text(
                    text = "Không có repo APK nào",
                    modifier = Modifier.align(Alignment.Center),
                    style = MaterialTheme.typography.bodyMedium
                )

                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(repos, key = { it.name }) { repo ->
                        RepoCard(
                            repo = repo,
                            onClick = { onRepoClick(repo) }
                        )
                    }
                }
            }
        }
    }

    // Dialog hiển thị trạng thái tải
    download?.let { state ->
        AlertDialog(
            onDismissRequest = { /* không cho đóng khi đang tải */ },
            title = { Text(state.repoName ?: "") },
            text = {
                Column(Modifier.fillMaxWidth()) {
                    Text(state.message ?: "Đang xử lý…")
                    if (state.progress in 1..99) {
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = state.progress / 100f,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "${state.progress}%",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            },
            confirmButton = {
                // Chỉ hiện khi không phải đang tải (progress < 100 hoặc có message lỗi)
                val canDismiss = state.message?.startsWith("Lỗi") == true ||
                        state.message?.contains("Vui lòng") == true ||
                        state.message?.contains("chưa có bản release") == true
                if (canDismiss) {
                    TextButton(onClick = { download = null }) { Text("Đóng") }
                }
            }
        )
    }
}

@Composable
fun RepoCard(repo: GitHubRepo, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.95f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Icon placeholder
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = repo.name.firstOrNull()?.uppercase() ?: "?",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }

            Column(Modifier.fillMaxWidth()) {
                Text(
                    text = repo.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = repo.description ?: "Không có mô tả",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!repo.language.isNullOrBlank()) {
                    Text(
                        text = repo.language,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Spacer(Modifier.width(1.dp))
                }
                Text(
                    text = "★ ${repo.stargazersCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

suspend fun fetchApkRepos(): List<GitHubRepo> = withContext(Dispatchers.IO) {
    val client = OkHttpClient()
    val url = "https://api.github.com/users/Automatic-Anywhere/repos?per_page=100"

    val request = Request.Builder()
        .url(url)
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "Automatic-Anywhere-App")
        .build()

    client.newCall(request).execute().use { resp ->
        if (!resp.isSuccessful) {
            throw RuntimeException("HTTP ${resp.code}: ${resp.message}")
        }

        val body = resp.body?.string() ?: "[]"
        val arr = JSONArray(body)
        val result = mutableListOf<GitHubRepo>()

        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val name = o.optString("name")
            if (name.lowercase().endsWith("apk")) {
                result.add(
                    GitHubRepo(
                        name = name,
                        htmlUrl = o.optString("html_url"),
                        description = o.optString("description")
                            .takeIf { it != "null" && it.isNotBlank() },
                        updatedAt = o.optString("updated_at"),
                        language = o.optString("language").takeIf { it != "null" && it.isNotBlank() },
                        stargazersCount = o.optInt("stargazers_count", 0)
                    )
                )
            }
        }
        result
    }
}
