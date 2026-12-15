package com.alif.downloader.ui

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.alif.downloader.data.DownloadItem
import com.alif.downloader.data.DownloadStatus
import com.alif.downloader.data.MediaType
import com.alif.downloader.data.QualityOption
import com.alif.downloader.engine.DownloaderEngine
import com.alif.downloader.ui.theme.*

data class PlatformShortcut(
    val name: String,
    val url: String,
    val color: Color,
    val shortLabel: String
)

private val SNAP_PLATFORMS = listOf(
    PlatformShortcut("YouTube", "https://m.youtube.com", Color(0xFFFF0000), "YT"),
    PlatformShortcut("Facebook", "https://m.facebook.com", Color(0xFF1877F2), "FB"),
    PlatformShortcut("Instagram", "https://www.instagram.com", Color(0xFFE1306C), "IG"),
    PlatformShortcut("TikTok", "https://www.tiktok.com", Color(0xFF25F4EE), "TT"),
    PlatformShortcut("Twitter / X", "https://x.com", Color(0xFF1DA1F2), "X"),
    PlatformShortcut("Reddit", "https://www.reddit.com", Color(0xFFFF4500), "RD"),
    PlatformShortcut("Dailymotion", "https://www.dailymotion.com", Color(0xFF0066DC), "DM"),
    PlatformShortcut("Vimeo", "https://vimeo.com", Color(0xFF1AB7EA), "VM")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsState()

    Scaffold(
        containerColor = DarkBg,
        bottomBar = {
            NavigationBar(containerColor = DarkSurface) {
                NavigationBarItem(
                    selected = state.activeTab == 0,
                    onClick = { viewModel.setActiveTab(0) },
                    icon = { Icon(Icons.Filled.Home, contentDescription = "Home") },
                    label = { Text("Home") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = SnaptubeYellow,
                        selectedTextColor = SnaptubeYellow,
                        indicatorColor = SnaptubeYellow.copy(alpha = 0.16f)
                    )
                )
                NavigationBarItem(
                    selected = state.activeTab == 1,
                    onClick = { viewModel.setActiveTab(1) },
                    icon = { Icon(Icons.Filled.Public, contentDescription = "Browser") },
                    label = { Text("Browser") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = SnaptubeYellow,
                        selectedTextColor = SnaptubeYellow,
                        indicatorColor = SnaptubeYellow.copy(alpha = 0.16f)
                    )
                )
                NavigationBarItem(
                    selected = state.activeTab == 2,
                    onClick = { viewModel.setActiveTab(2) },
                    icon = {
                        BadgedBox(
                            badge = {
                                val activeCount = state.downloads.count { it.status == DownloadStatus.DOWNLOADING }
                                if (activeCount > 0) {
                                    Badge(containerColor = SnaptubeRed) { Text("$activeCount") }
                                }
                            }
                        ) {
                            Icon(Icons.Filled.Folder, contentDescription = "My Files")
                        }
                    },
                    label = { Text("My Files") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = SnaptubeYellow,
                        selectedTextColor = SnaptubeYellow,
                        indicatorColor = SnaptubeYellow.copy(alpha = 0.16f)
                    )
                )
                NavigationBarItem(
                    selected = state.activeTab == 3,
                    onClick = { viewModel.setActiveTab(3) },
                    icon = { Icon(Icons.Filled.Person, contentDescription = "Me") },
                    label = { Text("Me") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = SnaptubeYellow,
                        selectedTextColor = SnaptubeYellow,
                        indicatorColor = SnaptubeYellow.copy(alpha = 0.16f)
                    )
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (state.activeTab) {
                0 -> SnaptubeHomeTab(state = state, viewModel = viewModel)
                1 -> SnaptubeBrowserTab(state = state, viewModel = viewModel)
                2 -> DownloadsTab(state = state, viewModel = viewModel)
                3 -> AboutTab(state = state, viewModel = viewModel)
            }
        }
    }

    // Snaptube-style Download Format Bottom Sheet
    if (state.showFormatSheet) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.closeFormatSheet() },
            containerColor = DarkSurface,
            contentColor = TextPrimary
        ) {
            SnaptubeFormatSheetContent(state = state, viewModel = viewModel)
        }
    }
}

@Composable
private fun SnaptubeHomeTab(state: MainUiState, viewModel: MainViewModel) {
    val context = LocalContext.current

    fun submitQueryOrUrl() {
        val raw = state.urlInput.trim()
        if (raw.isBlank()) return
        if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) {
            viewModel.openFormatSheet(raw)
        } else {
            val searchUrl = "https://m.youtube.com/results?search_query=${Uri.encode(raw)}"
            viewModel.openInBrowser(searchUrl)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(vertical = 14.dp)
    ) {
        // Snaptube Top Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Brush.linearGradient(listOf(SnaptubeRed, SnaptubeYellow))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                    Column {
                        Text("Alif's Downloader", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text("Developed by Alif", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = SnaptubeYellow)
                    }
                }
                FilledTonalIconButton(
                    onClick = { viewModel.updateEngine() },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = DarkCard)
                ) {
                    if (state.isUpdatingEngine) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = SnaptubeYellow)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = "Update Engine", tint = SnaptubeYellow)
                    }
                }
            }
        }

        // Snaptube Search / Paste Link Bar
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = state.urlInput,
                        onValueChange = { viewModel.setUrl(it) },
                        placeholder = { Text("Search YouTube or paste video link...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submitQueryOrUrl() }),
                        leadingIcon = {
                            Icon(Icons.Filled.Search, contentDescription = null, tint = SnaptubeYellow)
                        },
                        trailingIcon = {
                            if (state.urlInput.isNotEmpty()) {
                                IconButton(onClick = { viewModel.setUrl("") }) {
                                    Icon(Icons.Filled.Clear, contentDescription = "Clear")
                                }
                            }
                        }
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clipText = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty().trim()
                                if (clipText.isNotBlank()) {
                                    viewModel.setUrl(clipText, autoOpenSheet = true)
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Paste Link")
                        }

                        Button(
                            onClick = { submitQueryOrUrl() },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SnaptubeRed)
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (state.urlInput.trim().startsWith("http", true)) "Download" else "Search",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Snaptube Platform Shortcut Grid (2 rows x 4 columns)
        item {
            Text("Supported Sites (Tap to Browse & Download)", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = TextSecondary)
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    userScrollEnabled = false
                ) {
                    items(SNAP_PLATFORMS) { site ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { viewModel.openInBrowser(site.url) }
                                .padding(vertical = 6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(site.color.copy(alpha = 0.2f))
                                    .border(1.5.dp, site.color, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = site.shortLabel,
                                    color = if (site.color == Color(0xFF25F4EE)) Color(0xFF25F4EE) else Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.sp
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(site.name, fontSize = 11.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // Status Banner
        if (state.statusBanner != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkCard),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.setActiveTab(2) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(state.statusBanner, color = SnaptubeYellow, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { viewModel.setActiveTab(2) }) {
                            Text("My Files", color = SnaptubeRed, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Recent Downloads on Home
        if (state.downloads.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Recent Downloads", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    TextButton(onClick = { viewModel.setActiveTab(2) }) {
                        Text("See All", color = SnaptubeYellow)
                    }
                }
            }
            items(state.downloads.take(3), key = { it.id }) { item ->
                DownloadItemCard(
                    item = item,
                    onOpen = { viewModel.openDownloadedItem(item) },
                    onRemove = { viewModel.removeDownloadItem(item.id) }
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SnaptubeBrowserTab(state: MainUiState, viewModel: MainViewModel) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var addressText by remember(state.browserUrl) { mutableStateOf(state.browserUrl) }

    BackHandler(enabled = canGoBack) {
        webViewRef?.goBack()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Browser Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DarkSurface)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = {
                        if (webViewRef?.canGoBack() == true) webViewRef?.goBack()
                        else viewModel.setActiveTab(0)
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                }

                OutlinedTextField(
                    value = addressText,
                    onValueChange = { addressText = it },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    textStyle = LocalTextStyle.current.copy(fontSize = 13.sp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = {
                        val target = addressText.trim()
                        val url = if (target.startsWith("http", true)) target else "https://m.youtube.com/results?search_query=${Uri.encode(target)}"
                        webViewRef?.loadUrl(url)
                    })
                )

                IconButton(onClick = { webViewRef?.reload() }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Reload", tint = SnaptubeYellow)
                }
            }

            if (isLoading) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = SnaptubeRed,
                    trackColor = DarkBg
                )
            }

            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                return false
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                isLoading = true
                                if (url != null) {
                                    addressText = url
                                    viewModel.updateBrowserUrl(url)
                                }
                                canGoBack = view?.canGoBack() == true
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                isLoading = false
                                if (url != null) {
                                    addressText = url
                                    viewModel.updateBrowserUrl(url)
                                }
                                canGoBack = view?.canGoBack() == true
                            }
                        }
                        loadUrl(state.browserUrl)
                        webViewRef = this
                    }
                },
                update = { wv ->
                    if (wv.url != null && state.browserUrl.isNotBlank() && wv.url != state.browserUrl && !isLoading) {
                        // Load only if user tapped a new shortcut from Home
                    }
                }
            )
        }

        // Signature Snaptube Floating Download Button!
        ExtendedFloatingActionButton(
            onClick = {
                val activeUrl = webViewRef?.url ?: state.browserUrl
                viewModel.openFormatSheet(activeUrl)
            },
            containerColor = SnaptubeRed,
            contentColor = Color.White,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 20.dp)
        ) {
            Icon(Icons.Filled.Download, contentDescription = "Download")
            Spacer(Modifier.width(8.dp))
            Text("Download", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SnaptubeFormatSheetContent(state: MainUiState, viewModel: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Preview Header
        if (state.isFetchingPreview) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = SnaptubeYellow)
                Text("Fetching video info...", color = TextSecondary, fontSize = 13.sp)
            }
        } else if (state.preview != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!state.preview.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = state.preview.thumbnailUrl,
                        contentDescription = state.preview.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 96.dp, height = 60.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(state.preview.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${state.preview.platform} • ${formatDuration(state.preview.durationSec)}", fontSize = 12.sp, color = SnaptubeYellow)
                }
            }
        } else {
            Text(
                text = "Download from ${DownloaderEngine.detectPlatform(state.sheetUrl)}",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
            Text(state.sheetUrl, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

        // Music Section (just like Snaptube!)
        Text("🎵 Music", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SnaptubeYellow)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QualityOption.forType(MediaType.AUDIO).forEach { opt ->
                FormatChoiceChip(
                    option = opt,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.startDownload(state.sheetUrl, opt) }
                )
            }
        }

        // Video Section (just like Snaptube!)
        Text("🎬 Video", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SnaptubeRed)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            QualityOption.forType(MediaType.VIDEO).chunked(3).forEach { rowItems ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    rowItems.forEach { opt ->
                        FormatChoiceChip(
                            option = opt,
                            modifier = Modifier.weight(1f),
                            onClick = { viewModel.startDownload(state.sheetUrl, opt) }
                        )
                    }
                    repeat(3 - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatChoiceChip(
    option: QualityOption,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(DarkCard)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(option.label, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
        Text(option.badge, fontSize = 11.sp, color = SnaptubeYellow)
    }
}

@Composable
private fun DownloadsTab(state: MainUiState, viewModel: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text("My Files", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Saved directly to Gallery (Movies/AlifsDownloader) & Music", fontSize = 12.sp, color = TextSecondary)
        Spacer(Modifier.height(14.dp))

        if (state.downloads.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No downloads yet. Browse or paste a link!", color = TextSecondary)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(state.downloads, key = { it.id }) { item ->
                    DownloadItemCard(
                        item = item,
                        onOpen = { viewModel.openDownloadedItem(item) },
                        onRemove = { viewModel.removeDownloadItem(item.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadItemCard(
    item: DownloadItem,
    onOpen: () -> Unit,
    onRemove: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            when (item.status) {
                                DownloadStatus.COMPLETED -> SuccessGreen.copy(alpha = 0.2f)
                                DownloadStatus.FAILED -> SnaptubeRed.copy(alpha = 0.2f)
                                DownloadStatus.DOWNLOADING -> SnaptubeYellow.copy(alpha = 0.2f)
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when {
                            item.status == DownloadStatus.COMPLETED -> Icons.Filled.CheckCircle
                            item.status == DownloadStatus.FAILED -> Icons.Filled.Error
                            item.isAudio -> Icons.Filled.MusicNote
                            else -> Icons.Filled.VideoLibrary
                        },
                        contentDescription = null,
                        tint = when (item.status) {
                            DownloadStatus.COMPLETED -> SuccessGreen
                            DownloadStatus.FAILED -> SnaptubeRed
                            DownloadStatus.DOWNLOADING -> SnaptubeYellow
                        }
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(item.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${item.platform} • ${item.formatLabel} • ${item.statusText}", fontSize = 12.sp, color = TextSecondary)
                }

                if (item.status != DownloadStatus.DOWNLOADING) {
                    IconButton(onClick = onRemove) {
                        Icon(Icons.Filled.Delete, contentDescription = "Remove", tint = TextSecondary)
                    }
                }
            }

            if (item.status == DownloadStatus.DOWNLOADING) {
                LinearProgressIndicator(
                    progress = { item.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = SnaptubeRed,
                    trackColor = DarkCard
                )
            } else if (item.status == DownloadStatus.COMPLETED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(formatBytes(item.fileSizeBytes), fontSize = 12.sp, color = TextSecondary)
                    Button(
                        onClick = onOpen,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SnaptubeRed),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Play / Open", fontSize = 13.sp)
                    }
                }
            } else if (!item.errorMessage.isNullOrBlank()) {
                Text(
                    text = item.errorMessage,
                    fontSize = 12.sp,
                    color = SnaptubeRed,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun AboutTab(state: MainUiState, viewModel: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Brush.linearGradient(listOf(SnaptubeRed, SnaptubeYellow))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(44.dp))
        }

        Text("Alif's Downloader", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Developed by Alif", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = SnaptubeYellow)
        Text(
            text = "Snaptube-style standalone video & audio downloader with built-in browser.",
            fontSize = 13.sp,
            color = TextSecondary
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Features", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("• Built-in Browser with floating Download button", fontSize = 13.sp, color = TextSecondary)
                Text("• Share links directly from YouTube, TikTok, Instagram & Facebook", fontSize = 13.sp, color = TextSecondary)
                Text("• Video (360p–1080p, Best) & Music (MP3, M4A)", fontSize = 13.sp, color = TextSecondary)
                Text("• Saves directly to Gallery & Music", fontSize = 13.sp, color = TextSecondary)
            }
        }

        Button(
            onClick = { viewModel.updateEngine() },
            enabled = !state.isUpdatingEngine,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = DarkCard, contentColor = SnaptubeYellow),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Filled.Refresh, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (state.isUpdatingEngine) "Updating yt-dlp..." else "Update yt-dlp Engine")
        }
    }
}

private fun formatDuration(seconds: Int): String {
    if (seconds <= 0) return "Live / Short"
    val mins = seconds / 60
    val secs = seconds % 60
    return "%d:%02d".format(mins, secs)
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return if (mb >= 1.0) "%.1f MB".format(mb) else "%.0f KB".format(kb)
}
