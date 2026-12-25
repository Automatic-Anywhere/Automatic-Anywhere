package com.automaticanywhere.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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
                    RepoListScreen()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepoListScreen() {
    val scope = rememberCoroutineScope()
    var repos by remember { mutableStateOf<List<GitHubRepo>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Automatic-Anywhere APK") },
                actions = {
                    TextButton(onClick = { load() }) { Text("Tải lại") }
                }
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
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Lỗi: $error")
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { load() }) { Text("Thử lại") }
                }

                repos.isEmpty() -> Text(
                    text = "Không có repo APK nào",
                    modifier = Modifier.align(Alignment.Center)
                )

                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(repos) { repo ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            onClick = {
                                val intent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse(repo.htmlUrl)
                                )
                                context.startActivity(intent)
                            }
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(
                                    text = repo.name,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                repo.description?.takeIf { it.isNotBlank() }?.let {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = it,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                }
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
            // Chỉ giữ repo có tên kết thúc bằng "apk" (không phân biệt hoa thường)
            if (name.lowercase().endsWith("apk")) {
                result.add(
                    GitHubRepo(
                        name = name,
                        htmlUrl = o.optString("html_url"),
                        description = o.optString("description")
                            .takeIf { it != "null" && it.isNotBlank() },
                        updatedAt = o.optString("updated_at")
                    )
                )
            }
        }
        result
    }
}
