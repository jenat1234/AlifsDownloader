package com.alif.downloader.ui

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.CookieManager
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import com.alif.downloader.data.FileFilter
import com.alif.downloader.data.LocalMediaItem
import com.alif.downloader.data.MediaType
import com.alif.downloader.data.QualityOption
import com.alif.downloader.data.UserPlaylist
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
    PlatformShortcut("TikTok", "https://www.tiktok.com", Color(0xFF000000), "TT"),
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
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.background) {
                NavigationBarItem(
                    selected = state.activeTab == 0,
                    onClick = { viewModel.setActiveTab(0) },
                    icon = { Icon(Icons.Filled.Home, contentDescription = "Home") },
                    label = { Text("Home") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = SnaptubeRed,
                        selectedTextColor = SnaptubeRed,
                        indicatorColor = SnaptubeRed.copy(alpha = 0.12f)
                    )
                )
                NavigationBarItem(
                    selected = state.activeTab == 1,
                    onClick = { viewModel.setActiveTab(1) },
                    icon = { Icon(Icons.Filled.Public, contentDescription = "Browser") },
                    label = { Text("Browser") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = SnaptubeRed,
                        selectedTextColor = SnaptubeRed,
                        indicatorColor = SnaptubeRed.copy(alpha = 0.12f)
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
                            Icon(Icons.Filled.Download, contentDescription = "My Files")
                        }
                    },
                    label = { Text("My Files") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = SnaptubeRed,
                        selectedTextColor = SnaptubeRed,
                        indicatorColor = SnaptubeRed.copy(alpha = 0.12f)
                    )
                )
                NavigationBarItem(
                    selected = state.activeTab == 3,
                    onClick = { viewModel.setActiveTab(3) },
                    icon = { Icon(Icons.Filled.Person, contentDescription = "Me") },
                    label = { Text("Me") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = SnaptubeRed,
                        selectedTextColor = SnaptubeRed,
                        indicatorColor = SnaptubeRed.copy(alpha = 0.12f)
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
                2 -> MyFilesTab(state = state, viewModel = viewModel)
                3 -> AccountMeTab(state = state, viewModel = viewModel)
            }
        }
    }

    if (state.showFormatSheet) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.closeFormatSheet() },
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface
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
                        Text("Alif's Downloader", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("Developed by Alif", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = SnaptubeRed)
                    }
                }
                IconButton(onClick = { viewModel.updateEngine() }) {
                    if (state.isUpdatingEngine) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = SnaptubeRed)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = "Update Engine", tint = SnaptubeRed)
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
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
                            Icon(Icons.Filled.Search, contentDescription = null, tint = SnaptubeRed)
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

        item {
            Text(
                "Supported Sites (Tap to Browse & Download)",
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
                                    .background(site.color),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = site.shortLabel,
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.sp
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(site.name, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        if (state.statusBanner != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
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
                        Text(state.statusBanner, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { viewModel.setActiveTab(2) }) {
                            Text("My Files", color = SnaptubeRed, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (state.downloads.isNotEmpty()) {
            item {
                Text("Active / Recent Downloads", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
            items(state.downloads.take(3), key = { it.id }) { item ->
                DownloadItemCard(
                    item = item,
                    onOpen = { item.contentUri?.let { viewModel.openUri(it, item.isAudio) } },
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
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
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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
                    Icon(Icons.Filled.Refresh, contentDescription = "Reload", tint = SnaptubeRed)
                }
            }

            if (isLoading) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = SnaptubeRed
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
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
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
                }
            )
        }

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
private fun MyFilesTab(state: MainUiState, viewModel: MainViewModel) {
    var showSearch by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var playlistNameInput by remember { mutableStateOf("") }
    var selectedPlaylistForView by remember { mutableStateOf<UserPlaylist?>(null) }
    var addToPlaylistTarget by remember { mutableStateOf<LocalMediaItem?>(null) }

    val filteredMedia = remember(state.localMedia, state.fileFilter, state.fileSearchQuery) {
        state.localMedia.filter { item ->
            val matchesType = when (state.fileFilter) {
                FileFilter.ALL -> true
                FileFilter.VIDEO -> !item.isAudio
                FileFilter.MUSIC -> item.isAudio
            }
            val matchesQuery = state.fileSearchQuery.isBlank() ||
                item.title.contains(state.fileSearchQuery, ignoreCase = true)
            matchesType && matchesQuery
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        // Snaptube My Files Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("My Files", fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { showSearch = !showSearch }) {
                    Icon(Icons.Filled.Search, contentDescription = "Search")
                }
                IconButton(onClick = { viewModel.refreshLocalMedia() }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                }
            }
        }

        if (showSearch) {
            OutlinedTextField(
                value = state.fileSearchQuery,
                onValueChange = { viewModel.setFileSearchQuery(it) },
                placeholder = { Text("Search songs & videos...") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                shape = RoundedCornerShape(12.dp),
                trailingIcon = {
                    if (state.fileSearchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setFileSearchQuery("") }) {
                            Icon(Icons.Filled.Clear, contentDescription = "Clear")
                        }
                    }
                }
            )
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 20.dp)
        ) {
            // Playlists Card (matching screenshot 1)
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showCreatePlaylistDialog = true }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Filled.PlaylistAdd, contentDescription = null, modifier = Modifier.size(28.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Playlists", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text(
                                if (state.playlists.isEmpty()) "Create your first playlist."
                                else "${state.playlists.size} playlist(s) • Tap to create",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }

            // Filter Pills: All | Video | Music (matching screenshot 1)
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FileFilter.entries.forEach { filter ->
                        val selected = state.fileFilter == filter
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.onBackground
                                    else MaterialTheme.colorScheme.surface
                                )
                                .clickable { viewModel.setFileFilter(filter) }
                                .padding(horizontal = 18.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = filter.label,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = if (selected) MaterialTheme.colorScheme.background
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Active / recent in-app downloads
            if (state.downloads.isNotEmpty()) {
                items(state.downloads, key = { it.id }) { item ->
                    DownloadItemCard(
                        item = item,
                        onOpen = { item.contentUri?.let { viewModel.openUri(it, item.isAudio) } },
                        onRemove = { viewModel.removeDownloadItem(item.id) }
                    )
                }
            }

            // Scanned Device Media (matching screenshot 1!)
            if (filteredMedia.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "No media files found.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(filteredMedia, key = { "${it.isAudio}_${it.id}" }) { media ->
                    LocalMediaRow(
                        media = media,
                        onPlay = { viewModel.openUri(media.uri, media.isAudio, historyItem = media) },
                        onAddToPlaylist = { addToPlaylistTarget = media },
                        onShare = { viewModel.shareMedia(media) }
                    )
                }
            }
        }
    }

    if (showCreatePlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            title = { Text("Create Playlist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = playlistNameInput,
                        onValueChange = { playlistNameInput = it },
                        placeholder = { Text("My Favorite Songs") },
                        singleLine = true
                    )
                    if (state.playlists.isNotEmpty()) {
                        Text("Existing Playlists:", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        state.playlists.forEach { pl ->
                            Text("• ${pl.name} (${pl.itemUris.size} items)", fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createPlaylist(playlistNameInput)
                        playlistNameInput = ""
                        showCreatePlaylistDialog = false
                    }
                ) {
                    Text("Create", color = SnaptubeRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) { Text("Cancel") }
            }
        )
    }

    addToPlaylistTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { addToPlaylistTarget = null },
            title = { Text("Add to Playlist") },
            text = {
                if (state.playlists.isEmpty()) {
                    Text("No playlists yet. Tap Playlists at the top of My Files to create one.")
                } else {
                    Column {
                        state.playlists.forEach { pl ->
                            ListItem(
                                headlineContent = { Text(pl.name) },
                                supportingContent = { Text("${pl.itemUris.size} item(s)") },
                                modifier = Modifier.clickable {
                                    viewModel.addItemToPlaylist(pl.id, target)
                                    addToPlaylistTarget = null
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { addToPlaylistTarget = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun LocalMediaRow(
    media: LocalMediaItem,
    onPlay: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onShare: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onPlay() }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Album art / Vinyl disc thumbnail matching screenshot 1
        Box(
            modifier = Modifier
                .size(width = 72.dp, height = 56.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (media.isAudio) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1E1E1E)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(SnaptubeRed)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (media.isAudio) Icons.Filled.MusicNote else Icons.Filled.VideoLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AsyncImage(
                    model = media.albumArtUri,
                    contentDescription = media.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = media.title,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = "${if (media.isAudio) "🎵" else "🎬"} ${formatBytes(media.sizeBytes)} | ${media.format} | ${media.dateLabel}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Options")
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text("Play") },
                    onClick = { menuExpanded = false; onPlay() }
                )
                DropdownMenuItem(
                    text = { Text("Add to Playlist") },
                    onClick = { menuExpanded = false; onAddToPlaylist() }
                )
                DropdownMenuItem(
                    text = { Text("Share") },
                    onClick = { menuExpanded = false; onShare() }
                )
            }
        }
    }
}

@Composable
private fun AccountMeTab(state: MainUiState, viewModel: MainViewModel) {
    var showImportDialog by remember { mutableStateOf(false) }
    var importUrl by remember { mutableStateOf("") }
    var showSettingsDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(vertical = 14.dp)
    ) {
        // Account Top Header (matching screenshot 2)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Account", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = { showSettingsDialog = true }) {
                    Icon(Icons.Filled.Settings, contentDescription = "Settings")
                }
            }
        }

        // Profile Row: Md. Jenadin Jenat Alif
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(SnaptubeRed, SnaptubeYellow))),
                    contentAlignment = Alignment.Center
                ) {
                    Text("A", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                }
                Column {
                    Text("Md. Jenadin Jenat Alif", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Developer • Alif's Downloader", fontSize = 13.sp, color = SnaptubeRed, fontWeight = FontWeight.Medium)
                }
            }
        }

        // History Section (matching screenshot 2)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("History", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = { viewModel.setActiveTab(2) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                }
            }
            if (state.history.isEmpty()) {
                Text(
                    "Your played & downloaded media will appear here.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.history, key = { "hist_${it.isAudio}_${it.id}" }) { media ->
                        Column(
                            modifier = Modifier
                                .width(136.dp)
                                .clickable { viewModel.openUri(media.uri, media.isAudio, historyItem = media) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(82.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (media.isAudio) Icons.Filled.MusicNote else Icons.Filled.PlayArrow,
                                    contentDescription = null
                                )
                                AsyncImage(
                                    model = media.albumArtUri,
                                    contentDescription = media.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = media.title,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Playlists Section
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Playlists", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = { viewModel.setActiveTab(2) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                }
            }
            if (state.playlists.isEmpty()) {
                Text(
                    "Create playlists in My Files to see them here.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.playlists, key = { it.id }) { pl ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.width(150.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Icon(Icons.Filled.QueueMusic, contentDescription = null, tint = SnaptubeRed)
                                Spacer(Modifier.height(6.dp))
                                Text(pl.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${pl.itemUris.size} track(s)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        // YouTube Account Shortcuts
        item {
            Text("YouTube Account", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    AccountActionRow(
                        icon = Icons.Filled.AccountCircle,
                        title = "Sign in to YouTube",
                        onClick = {
                            viewModel.openInBrowser("https://accounts.google.com/ServiceLogin?service=youtube&continue=https://m.youtube.com")
                        }
                    )
                    AccountActionRow(
                        icon = Icons.Filled.History,
                        title = "YouTube History",
                        onClick = { viewModel.openInBrowser("https://m.youtube.com/feed/history") }
                    )
                    AccountActionRow(
                        icon = Icons.Filled.PlaylistPlay,
                        title = "YouTube Playlists",
                        onClick = { viewModel.openInBrowser("https://m.youtube.com/feed/library") }
                    )
                    AccountActionRow(
                        icon = Icons.Filled.ThumbUp,
                        title = "Liked Videos",
                        onClick = { viewModel.openInBrowser("https://m.youtube.com/playlist?list=LL") }
                    )
                }
            }
        }

        // Account Action Rows (matching screenshot 2)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AccountActionRow(
                    icon = Icons.Filled.PlaylistPlay,
                    title = "Import playlist",
                    onClick = { showImportDialog = true }
                )
                AccountActionRow(
                    icon = Icons.Filled.Refresh,
                    title = if (state.isUpdatingEngine) "Updating yt-dlp..." else "Update yt-dlp Engine",
                    onClick = { viewModel.updateEngine() }
                )
                AccountActionRow(
                    icon = Icons.Filled.DarkMode,
                    title = if (state.isDarkTheme) "Switch to Light Mode" else "Switch to Dark Mode",
                    onClick = { viewModel.toggleTheme() }
                )
                AccountActionRow(
                    icon = Icons.Filled.Share,
                    title = "Share",
                    onClick = { viewModel.shareApp() }
                )
            }
        }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import Playlist / Link") },
            text = {
                OutlinedTextField(
                    value = importUrl,
                    onValueChange = { importUrl = it },
                    placeholder = { Text("Paste YouTube playlist or video URL") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (importUrl.isNotBlank()) {
                            viewModel.openInBrowser(importUrl.trim())
                        }
                        importUrl = ""
                        showImportDialog = false
                    }
                ) {
                    Text("Open", color = SnaptubeRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            title = { Text("Settings") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Dark Theme")
                        Switch(checked = state.isDarkTheme, onCheckedChange = { viewModel.toggleTheme() })
                    }
                    Text("App: Alif's Downloader v1.0", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Developer: Md. Jenadin Jenat Alif", fontSize = 12.sp, color = SnaptubeRed)
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettingsDialog = false }) { Text("Done") }
            }
        )
    }
}

@Composable
private fun AccountActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = null)
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
        if (state.isFetchingPreview) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = SnaptubeRed)
                Text("Fetching video info...", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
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
                    Text("${state.preview.platform} • ${formatDuration(state.preview.durationSec)}", fontSize = 12.sp, color = SnaptubeRed)
                }
            }
        } else {
            Text(
                text = "Download from ${DownloaderEngine.detectPlatform(state.sheetUrl)}",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
            Text(state.sheetUrl, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

        Text("🎵 Music", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SnaptubeRed)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QualityOption.forType(MediaType.AUDIO).forEach { opt ->
                FormatChoiceChip(
                    option = opt,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.startDownload(state.sheetUrl, opt) }
                )
            }
        }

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
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick() }
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(option.label, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(option.badge, fontSize = 11.sp, color = SnaptubeRed)
    }
}

@Composable
private fun DownloadItemCard(
    item: DownloadItem,
    onOpen: () -> Unit,
    onRemove: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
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
                    Text("${item.platform} • ${item.formatLabel} • ${item.statusText}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                if (item.status != DownloadStatus.DOWNLOADING) {
                    IconButton(onClick = onRemove) {
                        Icon(Icons.Filled.Delete, contentDescription = "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            } else if (item.status == DownloadStatus.COMPLETED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(formatBytes(item.fileSizeBytes), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
