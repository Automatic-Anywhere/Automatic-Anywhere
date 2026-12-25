package com.automaticanywhere.app

import android.os.Bundle
import androidx.compose.foundation.clickable
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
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

// ===== Bảng màu =====
private val BrandPurple = Color(0xFF7C4DFF)
private val BrandPink   = Color(0xFFFF4D9D)
private val BrandBlue   = Color(0xFF00D4FF)
private val BrandAmber  = Color(0xFFFFB300)
private val BgTop       = Color(0xFF1A0B3D)
private val BgBottom    = Color(0xFF0A0A1F)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = BrandPurple,
                    onPrimary = Color.White,
                    secondary = BrandPink,
                    tertiary = BrandBlue,
                    background = BgBottom,
                    surface = Color(0xFF1E1B3A),
                    surfaceVariant = Color(0xFF262347),
                    onSurface = Color(0xFFF0EEFF),
                    onSurfaceVariant = Color(0xFFB8B4D8)
                )
            ) {
                RepoGridScreen()
            }
        }
    }
}

data class DownloadState(
    val repoName: String? = null,
    val progress: Int = 0,
    val message: String? = null
)

// Màu gradient theo tên repo
private fun gradientFor(name: String): List<Color> {
    val palettes = listOf(
        listOf(Color(0xFF7C4DFF), Color(0xFFFF4D9D)),
        listOf(Color(0xFF00D4FF), Color(0xFF7C4DFF)),
        listOf(Color(0xFFFFB300), Color(0xFFFF4D9D)),
        listOf(Color(0xFF00E5A0), Color(0xFF00D4FF)),
        listOf(Color(0xFFFF6E40), Color(0xFFFFB300)),
        listOf(Color(0xFFE040FB), Color(0xFF7C4DFF))
    )
    return palettes[name.hashCode().and(0x7fffffff) % palettes.size]
}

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
            loading = true; error = null
            try { repos = fetchApkRepos() }
            catch (e: Exception) { error = e.message ?: "Lỗi không xác định" }
            finally { loading = false }
        }
    }

    LaunchedEffect(Unit) { load() }

    fun startInstall(repo: GitHubRepo) {
        selected = null
        if (download != null) return
        scope.launch {
            if (!ApkInstaller.hasInstallPermission(context)) {
                download = DownloadState(
                    repo.name, 0,
                    "Vui lòng bật \"Cài đặt ứng dụng không rõ nguồn gốc\" cho Automatic-Anywhere, rồi quay lại bấm lại."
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(BgTop, BgBottom))
            )
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                "Automatic-Anywhere",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 20.sp,
                                color = Color.White
                            )
                            Text(
                                "✦ Trình cài đặt APK",
                                fontSize = 11.sp,
                                color = BrandBlue,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    },
                    actions = {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(BrandPurple, BrandPink)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            IconButton(
                                onClick = { load() },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    Icons.Default.Refresh,
                                    contentDescription = "Tải lại",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent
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
                            .size(40.dp),
                        color = BrandPink,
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
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            error.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = BrandPink
                        )
                        Spacer(Modifier.height(12.dp))
                        GradientButton(text = "Thử lại", onClick = { load() })
                    }

                    repos.isEmpty() -> Text(
                        text = "Không có repo APK nào",
                        modifier = Modifier.align(Alignment.Center),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    else -> LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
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
    }

    // Dialog xác nhận
    selected?.let { repo ->
        val colors = gradientFor(repo.name)
        AlertDialog(
            onDismissRequest = { selected = null },
            shape = RoundedCornerShape(20.dp),
            containerColor = Color(0xFF1E1B3A),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(colors)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            repo.name.firstOrNull()?.uppercase() ?: "?",
                            fontSize = 16.sp,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        repo.name,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White
                    )
                }
            },
            confirmButton = {
                GradientButton(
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

    // Dialog trạng thái tải
    download?.let { state ->
        AlertDialog(
            onDismissRequest = { },
            shape = RoundedCornerShape(20.dp),
            containerColor = Color(0xFF1E1B3A),
            title = {
                Text(
                    state.repoName ?: "",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        state.message ?: "Đang xử lý…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (state.progress in 1..99) {
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { state.progress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = BrandPink,
                            trackColor = Color(0xFF3A3560)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "${state.progress}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = BrandBlue,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            },
            confirmButton = {
                val canDismiss = state.message?.startsWith("Lỗi") == true ||
                        state.message?.contains("Vui lòng") == true ||
                        state.message?.contains("chưa có bản release") == true
                if (canDismiss) {
                    GradientButton(
                        text = "Đóng",
                        onClick = { download = null }
                    )
                }
            }
        )
    }
}

// ===== Card =====
@Composable
fun RepoCard(repo: GitHubRepo, onClick: () -> Unit) {
    val colors = gradientFor(repo.name)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(8.dp, RoundedCornerShape(18.dp), ambientColor = colors.first())
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        colors.first().copy(alpha = 0.18f),
                        colors.last().copy(alpha = 0.10f)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        colors.first().copy(alpha = 0.6f),
                        colors.last().copy(alpha = 0.3f)
                    )
                ),
                shape = RoundedCornerShape(18.dp)
            )
            .clickable { onClick() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Avatar gradient
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(colors)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = repo.name.firstOrNull()?.uppercase() ?: "?",
                        fontSize = 16.sp,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = repo.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    // Badge "APK"
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Brush.linearGradient(colors))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(
                            "APK",
                            fontSize = 8.sp,
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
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
                                .background(colors.first())
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = repo.language,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.first(),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "★",
                        color = BrandAmber,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        text = "${repo.stargazersCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = BrandAmber,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

// ===== Nút =====
@Composable
fun GradientButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.linearGradient(listOf(BrandPurple, BrandPink))
            )
            .clickable { onClick() }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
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
            fontWeight = FontWeight.Medium,
            color = BrandBlue
        )
    }
}

// ===== API =====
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
