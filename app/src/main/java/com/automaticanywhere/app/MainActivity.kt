package com.automaticanywhere.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private val BrandPurple = Color(0xFF7C4DFF)
private val BrandPink   = Color(0xFFFF4D9D)
private val BrandBlue   = Color(0xFF00D4FF)
private val BrandAmber  = Color(0xFFFFB300)
private val BrandGreen  = Color(0xFF00E5A0)
private val BrandOrange = Color(0xFFFF8A3D)
private val BgTop       = Color(0xFF1A0B3D)
private val BgMid       = Color(0xFF12072B)
private val BgBottom    = Color(0xFF08061A)
private val CardBg      = Color(0xFF1E1B3A)

private const val SELF_REPO = "Automatic-Anywhere"
private const val AVATAR_URL = "https://github.com/Automatic-Anywhere.png"

enum class UpdateStatus { IDLE, CHECKING, UP_TO_DATE, HAS_UPDATE, ERROR }

data class UpdateInfo(
    val status: UpdateStatus = UpdateStatus.IDLE,
    val latestVersion: String? = null,
    val downloadUrl: String? = null,
    val fileName: String? = null,
    val error: String? = null
)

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

private fun isRecentlyUpdated(updatedAt: String?): Boolean {
    if (updatedAt.isNullOrBlank()) return false
    return try {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        val date = fmt.parse(updatedAt) ?: return false
        val weekAgo = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, -7)
        }.time
        date.after(weekAgo)
    } catch (e: Exception) {
        false
    }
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
    var updateInfo by remember { mutableStateOf(UpdateInfo()) }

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

    fun checkForUpdate() {
        if (updateInfo.status == UpdateStatus.CHECKING) return
        scope.launch {
            updateInfo = UpdateInfo(status = UpdateStatus.CHECKING)
            try {
                val latest = ApkInstaller.findLatestReleaseForUpdate(SELF_REPO)
                if (latest == null) {
                    updateInfo = UpdateInfo(
                        status = UpdateStatus.ERROR,
                        error = "Chưa có bản phát hành"
                    )
                    return@launch
                }
                val (url, fileName, tag) = latest
                val ver = tag.removePrefix("v").removePrefix("V").trim()
                if (ver == currentVersion) {
                    updateInfo = UpdateInfo(
                        status = UpdateStatus.UP_TO_DATE,
                        latestVersion = ver
                    )
                } else {
                    updateInfo = UpdateInfo(
                        status = UpdateStatus.HAS_UPDATE,
                        latestVersion = ver,
                        downloadUrl = url,
                        fileName = fileName
                    )
                }
            } catch (e: Exception) {
                updateInfo = UpdateInfo(
                    status = UpdateStatus.ERROR,
                    error = e.message ?: "Lỗi kiểm tra"
                )
            }
        }
    }

    fun installUpdate() {
        val info = updateInfo
        if (info.status != UpdateStatus.HAS_UPDATE ||
            info.downloadUrl == null || info.fileName == null) return
        if (download != null) return
        scope.launch {
            if (!ApkInstaller.hasInstallPermission(context)) {
                download = DownloadState(
                    SELF_REPO, 0,
                    "Vui lòng bật \"Cài đặt ứng dụng không rõ nguồn gốc\", rồi quay lại bấm lại."
                )
                ApkInstaller.openInstallPermissionSettings(context)
                return@launch
            }
            try {
                download = DownloadState(
                    SELF_REPO, 0,
                    "Đang tải ${info.fileName}…"
                )
                val apkFile = ApkInstaller.downloadApk(
                    context, info.downloadUrl, info.fileName
                ) { pct ->
                    scope.launch { download = download?.copy(progress = pct) }
                }
                download = DownloadState(SELF_REPO, 100, "Đang mở trình cài đặt…")
                ApkInstaller.installApk(context, apkFile)
                download = null
                updateInfo = UpdateInfo()
            } catch (e: Exception) {
                download = DownloadState(
                    SELF_REPO, 0,
                    "Lỗi: ${e.message ?: "không xác định"}"
                )
            }
        }
    }

    fun startInstall(repoName: String) {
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
                val (url, fileName, _) = latest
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
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            BrandPurple.copy(alpha = 0.35f),
                            Color.Transparent
                        )
                    )
                )
        )

        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(RoundedCornerShape(9.dp))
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
                                PulsingDot()
                                Spacer(Modifier.width(5.dp))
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
                LogoHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 6.dp)
                )

                SearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )

                AnimatedVisibility(
                    visible = !loading && filteredRepos.isNotEmpty(),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "📦 ${filteredRepos.size} ứng dụng",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Nhấn để cài đặt",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    }
                }

                Box(Modifier.fillMaxSize()) {
                    when {
                        loading -> ShimmerGrid()

                        error != null -> EmptyState(
                            emoji = "😵",
                            title = "Không tải được danh sách",
                            subtitle = error.orEmpty(),
                            buttonText = "Thử lại",
                            onButton = { reload() }
                        )

                        filteredRepos.isEmpty() && searchQuery.isNotBlank() -> EmptyState(
                            emoji = "🔍",
                            title = "Không tìm thấy",
                            subtitle = "Không có kết quả cho \"$searchQuery\"",
                            buttonText = "Xoá tìm kiếm",
                            onButton = { searchQuery = "" }
                        )

                        filteredRepos.isEmpty() -> EmptyState(
                            emoji = "📭",
                            title = "Chưa có repo APK nào",
                            subtitle = "Các repo có tên kết thúc bằng \"apk\" sẽ hiện ở đây"
                        )

                        else -> LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(
                                start = 10.dp,
                                end = 10.dp,
                                top = 10.dp,
                                bottom = 90.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(
                                items = filteredRepos,
                                key = { it.name }
                            ) { repo ->
                                AnimatedRepoCard(repo = repo) { selected = repo }
                            }
                        }
                    }
                }
            }
        }

        UpdatePillButton(
            updateInfo = updateInfo,
            currentVersion = currentVersion,
            onClick = {
                when (updateInfo.status) {
                    UpdateStatus.HAS_UPDATE -> installUpdate()
                    UpdateStatus.CHECKING -> { }
                    else -> checkForUpdate()
                }
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 20.dp)
        )
    }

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
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(colors)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            repo.name.firstOrNull()?.uppercase() ?: "?",
                            fontSize = 18.sp,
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallStatBadge("★", "${repo.stargazersCount}", BrandAmber)
                        if (isRecentlyUpdated(repo.updatedAt)) {
                            SmallStatBadge("🆕", "Mới cập nhật", BrandGreen)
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
                GradientButton("⬇  Tải & Cài") { startInstall(repo.name) }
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
                    // Nếu thông báo là hướng dẫn "chưa cài đặt" → hiện thêm mẹo
                    if (state.message?.contains("CHƯA ĐƯỢC CÀI ĐẶT", true) == true) {
                        Spacer(Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(BrandOrange.copy(alpha = 0.15f))
                                .padding(10.dp)
                        ) {
                            Text(
                                "① Mở Cài đặt → Ứng dụng → Automatic-Anywhere → Gỡ cài đặt\n" +
                                        "② Quay lại app này và bấm cập nhật lần nữa",
                                fontSize = 12.sp,
                                color = BrandAmber,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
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
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Đang tải…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                "${state.progress}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = BrandBlue,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            },
            confirmButton = {
                val canDismiss = state.message?.startsWith("Lỗi") == true ||
                        state.message?.contains("Vui lòng") == true ||
                        state.message?.contains("chưa có bản release") == true ||
                        state.message?.contains("mới nhất") == true ||
                        state.message?.contains("CHƯA ĐƯỢC CÀI ĐẶT", true) == true
                if (canDismiss) {
                    GradientButton("Đóng") { download = null }
                }
            }
        )
    }
}

@Composable
fun LogoHeader(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "logoGlow")
    val glow by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow"
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .shadow(
                    elevation = 12.dp,
                    shape = CircleShape,
                    ambientColor = BrandPurple.copy(alpha = glow),
                    spotColor = BrandPink.copy(alpha = glow)
                )
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(BrandPurple, BrandPink, BrandBlue)
                    )
                )
                .padding(3.dp)
                .clip(CircleShape)
                .background(CardBg),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = AVATAR_URL,
                contentDescription = "Logo Automatic-Anywhere",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        }

        Spacer(Modifier.height(10.dp))

        Text(
            text = "HỆ SINH THÁI",
            color = BrandBlue,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 3.sp
        )

        Spacer(Modifier.height(2.dp))

        Text(
            text = "Automatic-Anywhere",
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White
        )

        Spacer(Modifier.height(4.dp))

        Box(
            modifier = Modifier
                .width(60.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(BrandPurple, BrandPink, BrandBlue)
                    )
                )
        )
    }
}

@Composable
fun UpdatePillButton(
    updateInfo: UpdateInfo,
    currentVersion: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = tween(100),
        label = "pillScale"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "spin")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow"
    )

    val isChecking = updateInfo.status == UpdateStatus.CHECKING
    val hasUpdate = updateInfo.status == UpdateStatus.HAS_UPDATE
    val upToDate = updateInfo.status == UpdateStatus.UP_TO_DATE
    val hasError = updateInfo.status == UpdateStatus.ERROR

    val gradient: List<Color> = when {
        hasUpdate -> listOf(BrandOrange, BrandPink)
        upToDate -> listOf(BrandGreen, BrandBlue)
        hasError -> listOf(Color(0xFF5C5C7A), Color(0xFF3A3560))
        isChecking -> listOf(BrandBlue, BrandPurple)
        else -> listOf(BrandBlue, BrandPurple)
    }

    val label: String = when {
        isChecking -> "Đang kiểm tra…"
        hasUpdate -> "Có bản mới · v${updateInfo.latestVersion}"
        upToDate -> "Đã là mới nhất"
        hasError -> updateInfo.error ?: "Kiểm tra lỗi"
        else -> "Kiểm tra cập nhật"
    }

    Box(
        modifier = modifier
            .scale(scale)
            .then(
                if (hasUpdate) {
                    Modifier.shadow(
                        elevation = 12.dp,
                        shape = RoundedCornerShape(28.dp),
                        ambientColor = BrandOrange.copy(alpha = glowAlpha),
                        spotColor = BrandPink.copy(alpha = glowAlpha)
                    )
                } else {
                    Modifier.shadow(
                        elevation = 6.dp,
                        shape = RoundedCornerShape(28.dp),
                        ambientColor = gradient.first().copy(alpha = 0.4f)
                    )
                }
            )
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.horizontalGradient(gradient))
            .then(
                if (hasUpdate) {
                    Modifier.border(
                        width = 2.dp,
                        brush = Brush.horizontalGradient(
                            listOf(
                                Color.White.copy(alpha = glowAlpha),
                                BrandAmber.copy(alpha = glowAlpha)
                            )
                        ),
                        shape = RoundedCornerShape(28.dp)
                    )
                } else Modifier
            )
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = !isChecking
            ) { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.height(24.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .rotate(if (isChecking) rotation else 0f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = when {
                        isChecking -> "⟳"
                        hasUpdate -> "⬆"
                        upToDate -> "✓"
                        hasError -> "⚠"
                        else -> "⟳"
                    },
                    fontSize = 16.sp,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun PulsingDot() {
    val transition = rememberInfiniteTransition(label = "pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )
    Box(
        Modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(BrandGreen.copy(alpha = alpha))
    )
}

@Composable
fun SmallStatBadge(icon: String, text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.15f),
        modifier = Modifier.border(
            1.dp,
            color.copy(alpha = 0.4f),
            RoundedCornerShape(8.dp)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(icon, fontSize = 11.sp)
            Spacer(Modifier.width(4.dp))
            Text(
                text,
                color = color,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun ShimmerGrid() {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(
        initialValue = -2f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shimmerX"
    )
    val shimmerBrush = Brush.linearGradient(
        colors = listOf(
            Color(0xFF262347),
            Color(0xFF3A3560),
            Color(0xFF262347)
        ),
        start = androidx.compose.ui.geometry.Offset(x * 100, 0f),
        end = androidx.compose.ui.geometry.Offset(x * 100 + 200f, 200f)
    )

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        userScrollEnabled = false,
        modifier = Modifier.fillMaxSize()
    ) {
        items(6) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(shimmerBrush)
            )
        }
    }
}

@Composable
fun EmptyState(
    emoji: String,
    title: String,
    subtitle: String,
    buttonText: String? = null,
    onButton: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(emoji, fontSize = 56.sp)
        Spacer(Modifier.height(12.dp))
        Text(
            title,
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            subtitle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            textAlign = TextAlign.Center
        )
        if (buttonText != null && onButton != null) {
            Spacer(Modifier.height(16.dp))
            GradientButton(buttonText, onButton)
        }
    }
}

@Composable
fun AnimatedRepoCard(repo: GitHubRepo, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = tween(120),
        label = "pressScale"
    )

    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(60)
        visible = true
    }
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(280),
        label = "fadeIn"
    )
    val offsetY by animateFloatAsState(
        targetValue = if (visible) 0f else 30f,
        animationSpec = tween(320),
        label = "slideIn"
    )

    RepoCardInner(
        repo = repo,
        modifier = Modifier
            .scale(scale)
            .graphicsLayer {
                translationY = offsetY
                this.alpha = alpha
            },
        interactionSource = interactionSource,
        onClick = onClick
    )
}

@Composable
fun RepoCardInner(
    repo: GitHubRepo,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit
) {
    val colors = gradientFor(repo.name)
    val isNew = isRecentlyUpdated(repo.updatedAt)

    Box(
        modifier = modifier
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
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current
            ) { onClick() }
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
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
                        if (isNew) {
                            Spacer(Modifier.width(4.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(BrandGreen)
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    "MỚI",
                                    fontSize = 8.sp,
                                    color = Color(0xFF00241A),
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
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
            .background(Color(0xFF262347).copy(alpha = 0.85f))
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
                    textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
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

@Composable
fun SquareButton(
    onClick: () -> Unit,
    gradient: List<Color>,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = tween(100),
        label = "btnScale"
    )

    Box(
        modifier = Modifier
            .size(38.dp)
            .scale(scale)
            .shadow(4.dp, RoundedCornerShape(10.dp), ambientColor = gradient.first())
            .clip(RoundedCornerShape(10.dp))
            .background(Brush.linearGradient(gradient))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current
            ) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
fun GradientButton(text: String, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = tween(100),
        label = "gradBtnScale"
    )

    Box(
        modifier = Modifier
            .height(36.dp)
            .scale(scale)
            .clip(RoundedCornerShape(10.dp))
            .background(Brush.linearGradient(listOf(BrandPurple, BrandPink)))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current
            ) { onClick() }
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
