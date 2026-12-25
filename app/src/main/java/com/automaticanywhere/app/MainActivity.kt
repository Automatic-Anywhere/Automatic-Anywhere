package com.automaticanywhere.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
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
    var selected by remember { mutableStateOf<GitHubRepo?>(null) }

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

    fun startInstall(repo: GitHubRepo) {
        selected = null
        if (download != null) return

        scope.launch {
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
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text(
                            "Trình cài đặt APK",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { load() },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Tải lại",
                            modifier = Modifier.size(20.dp)
                        )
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
                loading -> CircularProgressIndicator(
                    Modifier
                        .align(Alignment.Center)
                        .size(36.dp),
                    strokeWidth = 3.dp
                )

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
                    SmallButton(text = "Thử lại", onClick = { load() })
                }

                repos.isEmpty() -> Text(
                    text = "Không có repo APK nào",
                    modifier = Modifier.align(Alignment.Center),
                    style = MaterialTheme.typography.bodyMedium
                )

                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(repos, key = { it.name }) { repo ->
                        RepoCard(
                            repo = repo,
                            onClick = { selected = repo }
                        )
                    }
                }
            }
        }
    }

    // Dialog xác nhận trước khi tải + cài
    selected?.let { repo ->
        AlertDialog(
            onDismissRequest = { selected = null },
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    repo.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column {
                    if (!repo.description.isNullOrBlank()) {
                        Text(
                            repo.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    Text(
                        "Tải bản APK mới nhất từ release và mở trình cài đặt?",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                SmallButton(
                    text = "Tải & Cài",
                    onClick = { startInstall(repo) }
                )
            },
            dismissButton = {
                SmallTextButton(
                    text = "Huỷ",
                    onClick = { selected = null }
                )
            }
        )
    }

    // Dialog tiến trình / thông báo
    download?.let { state ->
        AlertDialog(
            onDismissRequest = { /* không cho đóng khi đang tải */ },
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    state.repoName ?: "",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        state.message ?: "Đang xử lý…",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (state.progress in 1..99) {
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { state.progress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "${state.progress}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                val canDismiss = state.message?.startsWith("Lỗi") == true ||
                        state.message?.contains("Vui lòng") == true ||
                        state.message?.contains("chưa có bản release") == true
                if (canDismiss) {
                    SmallButton(
                        text = "Đóng",
                        onClick = { download = null }
                    )
                }
            }
        )
    }
}

@Composable
fun RepoCard(repo: GitHubRepo, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            // Hàng đầu: avatar tròn nhỏ + tên
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = repo.name.firstOrNull()?.uppercase() ?: "?",
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = repo.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = repo.description ?: "Không có mô tả",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                minLines = 2
            )

            Spacer(Modifier.height(10.dp))

            // Hàng cuối: ngôn ngữ + sao + nút nhỏ
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!repo.language.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = repo.language,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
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

// ===== Nút nhỏ gọn =====

@Composable
fun SmallButton(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        modifier = Modifier.height(34.dp)
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun SmallTextButton(text: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        modifier = Modifier.height(34.dp)
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

// ===== Gọi API GitHub =====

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
