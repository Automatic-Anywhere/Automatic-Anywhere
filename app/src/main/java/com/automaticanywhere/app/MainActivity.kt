package com.automaticanywhere.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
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
private val BrandGreen  = Color(0xFF00E5A0)
private val BgTop       = Color(0xFF1A0B3D)
private val BgMid       = Color(0xFF12072B)
private val BgBottom    = Color(0xFF08061A)
private val CardBg      = Color(0xFF1E1B3A)

// Repo chứa APK của chính app này (để check update)
private const val SELF_REPO = "Automatic-Anywhere-Apk"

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
                    surface = CardBg,
                    surfaceVariant = Color(0xFF262347),
                    onSurface = Color(0xFFF0EEFF),
                    onSurfaceVariant = Color(0xFFB8B4D8)
                )
            ) {
                AppRoot()
            }
        }
    }
}

data class DownloadState(
    val repoName: String? = null,
    val progress: Int = 0,
    val message: String? = null
)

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
fun AppRoot() {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var repos by remember { mutableStateOf<List<GitHubRepo>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var download by remember { mutableStateOf<DownloadState?>(null) }
    var selected by remember { mutableStateOf<GitHubRepo?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var currentVersion by remember { mutableStateOf("?") }

    LaunchedEffect(Unit) {
        currentVersion = ApkInstaller.getInstalledVersionName(context)
        loading = true
        try { repos = fetchApkRepos() }
        catch (e: Exception) { error = e.message ?: "Lỗi" }
        finally { loading = false }
    }

    fun reload() {
        scope.launch {
            loading = true; error = null
            try { repos = fetchApkRepos() }
            catch (e: Exception) { error = e.message ?: "Lỗi" }
            finally { loading = false }
        }
    }

    fun startInstall(repoName: String, allowAnyVersion: Boolean = false) {
        selected = null
        if (download != null) return
        scope.launch {
            if (!ApkInstaller.hasInstallPermission(context)) {
                download = DownloadState(
                    repoName, 0,
                    "Vui lòng bật \"Cài đặt ứng dụng không rõ nguồn gốc\", rồi quay lại bấm lại."
                )
                ApkInstaller.openInstallPermissionSettings(context)
                return@launch
            }
            try {
                download = DownloadState(repoName, 0, "Đang kiểm tra bản phát hành…")
                val latest = ApkInstaller.findLatestReleaseForUpdate(repoName)
                if (latest == null) {
                    download = DownloadState(
                        repoName, 0,
                        "Repo \"$repoName\" chưa có bản release nào chứa file .apk."
                    )
                    return@launch
                }
                val (url, fileName, tag) = latest

                if (!allowAnyVersion && repoName.equals(SELF_REPO, true)) {
                    // So sánh: nếu tag == currentVersion → đã mới nhất
                    val ver = tag.removePrefix("v").removePrefix("V").trim()
                    if (ver == currentVersion) {
                        download = DownloadState(
                            repoName, 0,
                            "Bạn đang dùng phiên bản mới nhất ($currentVersion)."
                        )
                        return@launch
                    }
                }

                download = DownloadState(repoName, 0, "Đang tải $fileName…")
                val apkFile = ApkInstaller.downloadApk(context, url, fileName) { pct ->
                    scope.launch { download = download?.copy(progress = pct) }
                }
                download = DownloadState(repoName, 100, "Đang mở trình cài đặt…")
                ApkInstaller.installApk(context, apkFile)
                download = null
            } catch (e: Exception) {
                download = DownloadState(
                    repoName, 0,
                    "Lỗi: ${e.message ?: "không xác định"}"
                )
            }
        }
    }

    val filteredRepos = remember(searchQuery, repos) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) repos
        else repos.filter {
            it.name.lowercase().contains(q) ||
                    (it.description?.lowercase()?.contains(q) == true)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(BgTop, BgMid, BgBottom))
            )
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            Brush.linearGradient(
                                                listOf(BrandPurple, BrandPink)
                                            )
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "AA",
                                        fontSize = 11.sp,
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Automatic-Anywhere",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 18.sp,
                                    color = Color.White
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(BrandGreen)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    "v$currentVersion · Trình cài đặt APK",
                                    fontSize = 10.sp,
                                    color = BrandGreen,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    },
                    actions = {
                        // Nút vuông refresh
                        SquareButton(
                            onClick = { reload() },
                            gradient = listOf(BrandPurple, BrandPink)
                        ) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "Tải lại",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        // Nút vuông cập nhật
                        SquareButton(
                            onClick = { startInstall(SELF_REPO, allowAnyVersion = false) },
                            gradient = listOf(BrandBlue, BrandPurple)
                        ) {
                            Icon(
                                Icons.Default.SystemUpdateAlt,
                                contentDescription = "Cập nhật app",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent
                    )
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
            ) {
                // ===== Thanh tìm kiếm =====
                SearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )

                // ===== Nội dung =====
                Box(Modifier.fillMaxSize()) {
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
                            GradientButton("Thử lại") { reload() }
                        }

                        filteredRepos.isEmpty() -> {
                            val msg = if (searchQuery.isBlank())
                                "Không có repo APK nào"
                            else
                                "Không tìm thấy \"$searchQuery\""
                            Text(
                                text = msg,
                                modifier = Modifier.align(Alignment.Center),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        else -> LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(10.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(filteredRepos, key = { it.name }) { repo ->
                                RepoCard(repo = repo) { selected = repo }
                            }
                        }
                    }
                }
            }
        }
    }

    // ===== Dialog xác nhận =====
    selected?.let { repo ->
        val colors = gradientFor(repo.name)
        AlertDialog(
            onDismissRequest = { selected = null },
            shape = RoundedCornerShape(22.dp),
            containerColor = CardBg,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(colors)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            repo.name.firstOrNull()?.uppercase() ?: "?",
                            fontSize = 17.sp,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            repo.name,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!repo.language.isNullOrBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(colors.first())
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    repo.language,
                                    fontSize = 11.sp,
                                    color = colors.first(),
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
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
                        Spacer(Modifier.height(10.dp))
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF2A2650)
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("★", color = BrandAmber, fontSize = 13.sp)
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "${repo.stargazersCount} sao",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Tải bản APK mới nhất và mở trình cài đặt?",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White
                    )
                }
            },
            confirmButton = {
                GradientButton("Tải & Cài") { startInstall(repo.name) }
            },
            dismissButton = {
                TextButton(
                    onClick = { selected = null },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text(
                        "Huỷ",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = BrandBlue
                    )
                }
            }
        )
    }

    // ===== Dialog trạng thái tải =====
    download?.let { state ->
        AlertDialog(
            onDismissRequest = { },
            shape = RoundedCornerShape(22.dp),
            containerColor = CardBg,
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
                        state.message?.contains("chưa có bản release") == true ||
                        state.message?.contains("mới nhất") == true
                if (canDismiss) {
                    GradientButton("Đóng") { download = null }
                }
            }
        )
    }
}

// ===== Search bar =====
@Composable
fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF262347))
            .border(
                1.dp,
                Brush.linearGradient(
                    listOf(BrandPurple.copy(alpha = 0.5f), BrandBlue.copy(alpha = 0.5f))
                ),
                RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Search,
                contentDescription = null,
                tint = BrandBlue,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        "Tìm repo…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        fontSize = 13.sp
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = Color.White,
                        fontSize = 14.sp
                    ),
                    cursorBrush = SolidColor(BrandPink),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            AnimatedVisibility(
                visible = query.isNotEmpty(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF3A3560))
                        .clickable { onQueryChange("") },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Xoá",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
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
                        colors.first().copy(alpha = 0.20f),
                        colors.last().copy(alpha = 0.10f)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        colors.first().copy(alpha = 0.65f),
                        colors.last().copy(alpha = 0.30f)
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
            Row(verticalAlignment = Alignment.CenterVertically) {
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
                if (!repo.language.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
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
                } else Spacer(Modifier.width(1.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("★", color = BrandAmber, fontSize = 12.sp)
                    Spacer(Modifier.width(2.dp))
                    Text(
                        "${repo.stargazersCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = BrandAmber,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

// ===== Nút vuông gradient (48x48, bo góc) =====
@Composable
fun SquareButton(
    onClick: () -> Unit,
    gradient: List<Color>,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .shadow(4.dp, RoundedCornerShape(10.dp), ambientColor = gradient.first())
            .clip(RoundedCornerShape(10.dp))
            .background(Brush.linearGradient(gradient))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

// ===== Nút chữ gradient =====
@Composable
fun GradientButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Brush.linearGradient(listOf(BrandPurple, BrandPink)))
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

// ===== API GitHub =====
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
            val o =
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
