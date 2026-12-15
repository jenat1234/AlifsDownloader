package com.alif.downloader.ui

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.alif.downloader.data.DownloadItem
import com.alif.downloader.data.DownloadStatus
import com.alif.downloader.data.FileFilter
import com.alif.downloader.data.HomeCategory
import com.alif.downloader.data.LocalMediaItem
import com.alif.downloader.data.MediaType
import com.alif.downloader.data.QualityOption
import com.alif.downloader.data.UserPlaylist
import com.alif.downloader.data.YouTubeFeedVideo
import com.alif.downloader.engine.AdBlocker
import com.alif.downloader.engine.DownloaderEngine
import com.alif.downloader.engine.YouTubeFeedClient
import com.alif.downloader.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsState()

    if (state.showSplash) {
        SplashScreen()
        return
    }

    if (state.showSignInModal) {
        YouTubeSignInScreen(
            onBack = { viewModel.closeSignInModal() },
            onSignedIn = { viewModel.onSignInCompleted() }
        )
        return
    }

    if (state.showBrowserModal) {
        BrowserOverlayScreen(state = state, viewModel = viewModel)
        if (state.showFormatSheet) {
            ModalBottomSheet(
                onDismissRequest = { viewModel.closeFormatSheet() },
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                SnaptubeFormatSheetContent(state = state, viewModel = viewModel)
            }
        }
        return
    }

    val watchContext = LocalContext.current
    val sharedWatchPlayer = remember {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 14; en_US; Quest 3; Build/SQ3A.220605.009.A1) gzip")
            .setAllowCrossProtocolRedirects(true)
        ExoPlayer.Builder(watchContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .build().apply {
                playWhenReady = true
            }
    }
    var isWatchPlaying by remember { mutableStateOf(false) }
    var watchPlayerError by remember { mutableStateOf(false) }

    DisposableEffect(sharedWatchPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isWatchPlaying = isPlaying
                if (isPlaying) watchPlayerError = false
            }

            override fun onPlayerError(error: PlaybackException) {
                watchPlayerError = true
                state.playingFeedVideo?.watchUrl?.let { YouTubeFeedClient.invalidateStreamCache(it) }
            }
        }
        sharedWatchPlayer.addListener(listener)
        onDispose {
            sharedWatchPlayer.removeListener(listener)
            sharedWatchPlayer.release()
        }
    }

    LaunchedEffect(state.playingStreamUrl) {
        val url = state.playingStreamUrl
        if (!url.isNullOrBlank()) {
            watchPlayerError = false
            sharedWatchPlayer.setMediaItem(MediaItem.fromUri(url))
            sharedWatchPlayer.prepare()
            sharedWatchPlayer.playWhenReady = true
        }
    }

    LaunchedEffect(state.playingFeedVideo?.videoId) {
        if (state.playingFeedVideo == null) {
            sharedWatchPlayer.stop()
            sharedWatchPlayer.clearMediaItems()
        }
    }

    if (state.playingFeedVideo != null && !state.isPlayerMinimized) {
        NativeVideoPlayerScreen(
            video = state.playingFeedVideo!!,
            exoPlayer = sharedWatchPlayer,
            streamUrl = state.playingStreamUrl,
            isResolving = state.isResolvingStream,
            playbackFailed = watchPlayerError || (!state.isResolvingStream && state.playingStreamUrl.isNullOrBlank()),
            state = state,
            viewModel = viewModel,
            onMinimize = { viewModel.minimizePlayer() },
            onDownload = { viewModel.openFormatSheet(state.playingFeedVideo!!.watchUrl, state.playingFeedVideo) },
            onShare = { viewModel.shareText(state.playingFeedVideo!!.watchUrl) },
            onOpenInteractive = {
                val url = state.playingFeedVideo!!.watchUrl
                viewModel.minimizePlayer()
                viewModel.openBrowserModal(url)
            }
        )
        if (state.showFormatSheet) {
            ModalBottomSheet(
                onDismissRequest = { viewModel.closeFormatSheet() },
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                SnaptubeFormatSheetContent(state = state, viewModel = viewModel)
            }
        }
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Column {
                val miniVideo = state.playingFeedVideo
                if (miniVideo != null && state.isPlayerMinimized) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 6.dp,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.expandPlayer() }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AsyncImage(
                                model = miniVideo.thumbnailUrl,
                                contentDescription = miniVideo.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .width(64.dp)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(6.dp))
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = state.watchDetails?.title?.ifBlank { miniVideo.title } ?: miniVideo.title,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = state.watchDetails?.channelName?.ifBlank { miniVideo.channel } ?: miniVideo.channel,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (sharedWatchPlayer.isPlaying) sharedWatchPlayer.pause()
                                    else sharedWatchPlayer.play()
                                }
                            ) {
                                Icon(
                                    imageVector = if (isWatchPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = if (isWatchPlaying) "Pause" else "Play"
                                )
                            }
                            IconButton(onClick = { viewModel.closePlayerModal() }) {
                                Icon(Icons.Filled.Close, contentDescription = "Close mini player")
                            }
                        }
                    }
                }
            NavigationBar(
                containerColor = if (state.activeTab == 2) Color(0xFF0B0B0F) else MaterialTheme.colorScheme.background
            ) {
                val navColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = SnaptubeRed,
                    selectedTextColor = SnaptubeRed,
                    unselectedIconColor = if (state.activeTab == 2) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = if (state.activeTab == 2) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant,
                    indicatorColor = SnaptubeRed.copy(alpha = 0.12f)
                )
                NavigationBarItem(
                    selected = state.activeTab == 0,
                    onClick = { viewModel.setActiveTab(0) },
                    icon = { Icon(Icons.Filled.Home, contentDescription = "Home") },
                    label = { Text("Home", fontSize = 11.sp) },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = state.activeTab == 1,
                    onClick = { viewModel.setActiveTab(1) },
                    icon = { Icon(Icons.Filled.MusicNote, contentDescription = "Music") },
                    label = { Text("Music", fontSize = 11.sp) },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = state.activeTab == 2,
                    onClick = { viewModel.setActiveTab(2) },
                    icon = { Icon(Icons.Filled.PlayCircle, contentDescription = "Shorts") },
                    label = { Text("Shorts", fontSize = 11.sp) },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = state.activeTab == 3,
                    onClick = { viewModel.setActiveTab(3) },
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
                    label = { Text("My Files", fontSize = 11.sp) },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = state.activeTab == 4,
                    onClick = { viewModel.setActiveTab(4) },
                    icon = { Icon(Icons.Filled.Person, contentDescription = "Me") },
                    label = { Text("Me", fontSize = 11.sp) },
                    colors = navColors
                )
            }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (state.activeTab) {
                0 -> NativeHomeTab(state = state, viewModel = viewModel)
                1 -> NativeMusicTab(state = state, viewModel = viewModel)
                2 -> NativeShortsTab(state = state, viewModel = viewModel)
                3 -> MyFilesTab(state = state, viewModel = viewModel)
                4 -> AccountMeTab(state = state, viewModel = viewModel)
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
private fun SplashScreen() {
    var progressTarget by remember { mutableFloatStateOf(0.25f) }
    val progress by animateFloatAsState(
        targetValue = progressTarget,
        animationSpec = tween(durationMillis = 1100),
        label = "splash"
    )
    LaunchedEffect(Unit) { progressTarget = 1f }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.padding(horizontal = 40.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(86.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(SnaptubeRed, Color(0xFFFF6B35)))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(48.dp))
            }
            Text("Alif's Downloader", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827))
            Text("Developed by Md. Jenadin Jenat Alif", fontSize = 13.sp, color = SnaptubeRed, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = SnaptubeRed,
                trackColor = Color(0xFFE5E7EB)
            )
            Text("Starting up...", fontSize = 12.sp, color = Color(0xFF6B7280))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NativeHomeTab(state: MainUiState, viewModel: MainViewModel) {
    val context = LocalContext.current

    Column(modifier = Modifier.fillMaxSize()) {
        // Muka / Snaptube Top Search & Paste Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(SnaptubeRed),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            }

            OutlinedTextField(
                value = state.urlInput,
                onValueChange = { viewModel.setUrl(it) },
                placeholder = { Text("Search or paste link here", fontSize = 13.sp, maxLines = 1) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(50),
                textStyle = LocalTextStyle.current.copy(fontSize = 13.sp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { viewModel.searchHome(state.urlInput) }),
                leadingIcon = {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable { viewModel.searchHome(state.urlInput) }
                    )
                },
                trailingIcon = {
                    if (state.urlInput.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setUrl("") }) {
                            Icon(Icons.Filled.Clear, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                        }
                    } else {
                        IconButton(onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = cb.primaryClip?.getItemAt(0)?.text?.toString().orEmpty().trim()
                            if (clip.isNotBlank()) viewModel.setUrl(clip, autoOpenSheet = true)
                        }) {
                            Icon(Icons.Filled.ContentPaste, contentDescription = "Paste", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            )

            IconButton(onClick = { viewModel.loadHomeFeed(state.selectedHomeCategory) }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh Feed", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { viewModel.openBrowserModal("https://m.youtube.com") }) {
                Icon(Icons.Filled.Public, contentDescription = "Browser", tint = SnaptubeRed)
            }
        }

        // Clipboard Auto-Detect Pill (like Muka's "pasted from your clipboard")
        if (state.clipboardUrl != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = SnaptubeRed.copy(alpha = 0.1f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.ContentPaste, contentDescription = null, tint = SnaptubeRed, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Link detected from clipboard",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { viewModel.openFormatSheet(state.clipboardUrl) }) {
                        Text("Download", color = SnaptubeRed, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    IconButton(onClick = { viewModel.setClipboardBanner(null) }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Category Filter Chips (All, Music, Mixes, Trending, Podcasts)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(HomeCategory.entries) { cat ->
                val selected = state.selectedHomeCategory == cat
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (selected) MaterialTheme.colorScheme.onBackground
                            else MaterialTheme.colorScheme.surface
                        )
                        .clickable { viewModel.loadHomeFeed(cat) }
                        .padding(horizontal = 16.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = cat.label,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) MaterialTheme.colorScheme.background
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (state.isLoadingHome && state.homeVideos.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = SnaptubeRed)
            }
        } else {
            PullToRefreshBox(
                isRefreshing = state.isLoadingHome,
                onRefresh = { viewModel.loadHomeFeed(state.selectedHomeCategory) },
                modifier = Modifier.fillMaxSize()
            ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(bottom = 18.dp)
            ) {
                // First video card
                val firstBatch = state.homeVideos.take(2)
                items(firstBatch, key = { "h1_${it.videoId}" }) { video ->
                    NativeYouTubeVideoCard(
                        video = video,
                        onPlay = { viewModel.playFeedVideo(video) },
                        onDownload = { viewModel.openFormatSheet(video.watchUrl, video) }
                    )
                }

                // Native Shorts Carousel on Home (matching 00:06-00:08 in video)
                if (state.homeShorts.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Shorts",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(state.homeShorts, key = { "hs_${it.videoId}" }) { short ->
                                    NativeHomeShortCard(
                                        video = short,
                                        onPlay = { viewModel.setActiveTab(2) },
                                        onDownload = { viewModel.openFormatSheet(short.watchUrl, short) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Remaining Feed Videos
                val restBatch = state.homeVideos.drop(2)
                items(restBatch, key = { "h2_${it.videoId}" }) { video ->
                    NativeYouTubeVideoCard(
                        video = video,
                        onPlay = { viewModel.playFeedVideo(video) },
                        onDownload = { viewModel.openFormatSheet(video.watchUrl, video) }
                    )
                }
            }
            }
        }
    }
}

@Composable
private fun NativeYouTubeVideoCard(
    video: YouTubeFeedVideo,
    onPlay: () -> Unit,
    onDownload: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onPlay() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = video.thumbnailUrl,
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(video.duration, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = listOf(video.channel, video.views).filter { it.isNotBlank() }.joinToString(" • "),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onDownload) {
                Icon(Icons.Filled.Download, contentDescription = "Download", tint = MaterialTheme.colorScheme.onBackground)
            }
        }
    }
}

@Composable
private fun NativeHomeShortCard(
    video: YouTubeFeedVideo,
    onPlay: () -> Unit,
    onDownload: () -> Unit
) {
    Box(
        modifier = Modifier
            .width(136.dp)
            .height(216.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF18181B))
            .clickable { onPlay() }
    ) {
        AsyncImage(
            model = video.thumbnailUrl,
            contentDescription = video.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))
                    )
                )
        )
        IconButton(
            onClick = onDownload,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp)
        ) {
            Icon(Icons.Filled.Download, contentDescription = "Download Short", tint = Color.White)
        }
        Text(
            text = video.title,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 8.dp, end = 36.dp, bottom = 10.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NativeMusicTab(state: MainUiState, viewModel: MainViewModel) {
    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.musicSearchInput,
            onValueChange = { viewModel.setMusicSearchInput(it) },
            placeholder = { Text("Search Music Here", fontSize = 14.sp) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            shape = RoundedCornerShape(50),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { viewModel.loadMusicFeed(state.musicSearchInput) }),
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (state.musicSearchInput.isNotEmpty()) {
                    IconButton(onClick = {
                        viewModel.setMusicSearchInput("")
                        viewModel.loadMusicFeed(null)
                    }) {
                        Icon(Icons.Filled.Clear, contentDescription = "Clear")
                    }
                }
            }
        )

        if (state.isLoadingMusic && state.musicVideos.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = SnaptubeRed)
            }
        } else {
            PullToRefreshBox(
                isRefreshing = state.isLoadingMusic,
                onRefresh = { viewModel.loadMusicFeed(state.musicSearchInput.ifBlank { null }) },
                modifier = Modifier.fillMaxSize()
            ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(bottom = 18.dp)
            ) {
                item {
                    Text(
                        text = "Music videos for you",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(state.musicVideos, key = { "mv_${it.videoId}" }) { video ->
                            Column(
                                modifier = Modifier
                                    .width(196.dp)
                                    .clickable { viewModel.playFeedVideo(video) }
                            ) {
                                AsyncImage(
                                    model = video.thumbnailUrl,
                                    contentDescription = video.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(112.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(video.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(video.channel, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                    IconButton(onClick = { viewModel.openFormatSheet(video.watchUrl, video) }) {
                                        Icon(Icons.Filled.Download, contentDescription = "Download", modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "Song mixes",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                }

                items(state.musicMixes, key = { "mix_${it.videoId}" }) { song ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.playFeedVideo(song) }
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AsyncImage(
                            model = song.thumbnailUrl,
                            contentDescription = song.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(song.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${song.channel} • ${song.views.ifBlank { song.duration }}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { viewModel.openFormatSheet(song.watchUrl, song) }) {
                            Icon(Icons.Filled.Download, contentDescription = "Download Music")
                        }
                    }
                }
            }
            }
        }
    }
}

@AndroidOptIn(UnstableApi::class)
@Composable
private fun NativeShortsTab(state: MainUiState, viewModel: MainViewModel) {
    val context = LocalContext.current
    if (state.isLoadingShorts && state.shortsFeed.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = SnaptubeRed)
        }
        return
    }
    if (state.shortsFeed.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Could not load Shorts", color = Color.White)
                Button(onClick = { viewModel.loadShortsFeed() }, colors = ButtonDefaults.buttonColors(containerColor = SnaptubeRed)) {
                    Text("Retry")
                }
            }
        }
        return
    }

    val pagerState = rememberPagerState(pageCount = { state.shortsFeed.size })
    var isShortBuffering by remember { mutableStateOf(true) }
    val exoPlayer = remember {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 14; en_US; Quest 3; Build/SQ3A.220605.009.A1) gzip")
            .setAllowCrossProtocolRedirects(true)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .build().apply {
                repeatMode = Player.REPEAT_MODE_ONE
                playWhenReady = true
            }
    }

    DisposableEffect(Unit) {
        onDispose { exoPlayer.release() }
    }

    LaunchedEffect(pagerState.currentPage, state.shortsFeed) {
        val currentShort = state.shortsFeed.getOrNull(pagerState.currentPage) ?: return@LaunchedEffect
        isShortBuffering = true
        exoPlayer.stop()
        val streamUrl = YouTubeFeedClient.resolvePlayableStreamUrl(currentShort.watchUrl)
        if (streamUrl != null) {
            exoPlayer.setMediaItem(MediaItem.fromUri(streamUrl))
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        }
        isShortBuffering = false
        // Pre-fetch next Short for smooth swiping
        state.shortsFeed.getOrNull(pagerState.currentPage + 1)?.let { nextShort ->
            YouTubeFeedClient.resolvePlayableStreamUrl(nextShort.watchUrl)
        }
    }

    VerticalPager(
        state = pagerState,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) { page ->
        val short = state.shortsFeed[page]
        val isCurrent = pagerState.currentPage == page
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = short.thumbnailUrl,
                contentDescription = short.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (isCurrent) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            player = exoPlayer
                        }
                    },
                    update = { it.player = exoPlayer },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Bottom gradient + metadata + right action bar (matching 00:16)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.78f))
                        )
                    )
            )

            if (isCurrent && isShortBuffering) {
                CircularProgressIndicator(
                    color = SnaptubeRed,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            IconButton(
                onClick = { viewModel.loadShortsFeed() },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 12.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh Shorts", tint = Color.White)
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 14.dp, bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = { viewModel.openBrowserModal(short.watchUrl) }) {
                        Icon(Icons.Filled.Comment, contentDescription = "Subscribe & Comment", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    Text("Comment", color = Color.White, fontSize = 11.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = { viewModel.shareText(short.watchUrl) }) {
                        Icon(Icons.Filled.Share, contentDescription = "Share", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    Text("Share", color = Color.White, fontSize = 11.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = { viewModel.openFormatSheet(short.watchUrl, short) }) {
                        Icon(Icons.Filled.Download, contentDescription = "Download", tint = SnaptubeYellow, modifier = Modifier.size(30.dp))
                    }
                    Text("Download", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp, end = 80.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("@${short.channel}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(short.title, color = Color.White, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@AndroidOptIn(UnstableApi::class)
@Composable
private fun NativeVideoPlayerScreen(
    video: YouTubeFeedVideo,
    exoPlayer: ExoPlayer,
    streamUrl: String?,
    isResolving: Boolean,
    playbackFailed: Boolean,
    state: MainUiState,
    viewModel: MainViewModel,
    onMinimize: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onOpenInteractive: () -> Unit
) {
    BackHandler { onMinimize() }

    var showDescriptionSheet by remember { mutableStateOf(false) }
    var showCommentsSheet by remember { mutableStateOf(false) }
    var commentDraft by remember { mutableStateOf("") }
    var commentFeedback by remember { mutableStateOf<String?>(null) }
    var sortByNewest by remember { mutableStateOf(false) }

    val details = state.watchDetails
    val displayTitle = details?.title?.ifBlank { video.title } ?: video.title
    val displayChannel = details?.channelName?.ifBlank { video.channel } ?: video.channel
    val displayViews = details?.viewsText?.ifBlank { video.views } ?: video.views
    val displayDate = details?.publishedTimeText.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // 16:9 Ad-free ExoPlayer Header (with automatic AdGuard Web Player fallback if stream fails)
        var useWebFallback by remember(video.videoId) { mutableStateOf(false) }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color.Black)
        ) {
            if (useWebFallback || (playbackFailed && streamUrl == null)) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    if (state.adBlockerEnabled && AdBlocker.isAdUrl(request?.url?.toString())) {
                                        viewModel.incrementBlockedAds()
                                        return AdBlocker.emptyResponse()
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (state.adBlockerEnabled) {
                                        view?.evaluateJavascript(AdBlocker.youtubeAdSkipJs, null)
                                    }
                                }
                            }
                            loadUrl("https://www.youtube.com/embed/${video.videoId}?autoplay=1&playsinline=1&rel=0")
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else if (streamUrl != null && !playbackFailed) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                        }
                    },
                    update = { it.player = exoPlayer },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                AsyncImage(
                    model = video.thumbnailUrl,
                    contentDescription = displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (isResolving) {
                    CircularProgressIndicator(color = SnaptubeRed, modifier = Modifier.align(Alignment.Center))
                } else if (playbackFailed) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Switching to Ad-Free Player...", color = Color.White, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { viewModel.playFeedVideo(video) },
                                colors = ButtonDefaults.buttonColors(containerColor = SnaptubeRed)
                            ) {
                                Text("Retry", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = { useWebFallback = true }
                            ) {
                                Text("Web Player", color = Color.White, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            IconButton(
                onClick = onMinimize,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
            ) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Minimize", tint = Color.White)
            }

            if (state.adBlockerEnabled) {
                Surface(
                    color = Color.Black.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Filled.Shield, contentDescription = null, tint = Color(0xFF4ADE80), modifier = Modifier.size(13.dp))
                        Text("Ad-Free", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Title & ...more (opens Description Sheet)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showDescriptionSheet = true },
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = displayTitle,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val metaParts = listOfNotNull(
                            details?.channelHandle?.takeIf { it.isNotBlank() },
                            displayViews.takeIf { it.isNotBlank() },
                            displayDate.takeIf { it.isNotBlank() }
                        ).joinToString(" • ")
                        Text(
                            text = if (metaParts.isNotBlank()) "$metaParts  ...more" else "...more",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Channel Avatar + Name + Subscribe Button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!details?.channelAvatarUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = details!!.channelAvatarUrl,
                                contentDescription = displayChannel,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(SnaptubeRed.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = displayChannel.take(1).uppercase(),
                                    color = SnaptubeRed,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayChannel,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!details?.subscriberCountText.isNullOrBlank()) {
                                Text(
                                    text = details!!.subscriberCountText,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        val isSub = details?.isSubscribed == true
                        Button(
                            onClick = { viewModel.toggleSubscribe() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSub) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.onBackground,
                                contentColor = if (isSub) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.background
                            ),
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            if (isSub) {
                                Icon(Icons.Filled.Notifications, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Subscribed", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            } else {
                                Text("Subscribe", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    // Muka-style Action Pills Row: Red Download | Like/Dislike | Share | Browser
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            Button(
                                onClick = onDownload,
                                colors = ButtonDefaults.buttonColors(containerColor = SnaptubeRed, contentColor = Color.White),
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Download", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(50)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.clickable { viewModel.toggleLike() }
                                    ) {
                                        Icon(
                                            Icons.Filled.ThumbUp,
                                            contentDescription = "Like",
                                            tint = if (details?.isLiked == true) SnaptubeRed else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Text(
                                            text = details?.likesText?.ifBlank { "Like" } ?: "Like",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Text("|", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
                                    Icon(
                                        Icons.Filled.ThumbDown,
                                        contentDescription = "Dislike",
                                        tint = if (details?.isDisliked == true) SnaptubeRed else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .size(17.dp)
                                            .clickable { viewModel.toggleDislike() }
                                    )
                                }
                            }
                        }
                        item {
                            FilledTonalButton(
                                onClick = onShare,
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share", fontSize = 12.sp)
                            }
                        }
                        item {
                            FilledTonalButton(
                                onClick = onOpenInteractive,
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("YouTube Web", fontSize = 12.sp)
                            }
                        }
                    }

                    // Comments Preview Card (opens full Comments Bottom Sheet)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showCommentsSheet = true }
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Comments ${details?.commentCountText.orEmpty()}".trim(),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Icon(
                                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Open comments",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            val firstComment = state.watchComments.firstOrNull()
                            if (firstComment != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (firstComment.avatarUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = firstComment.avatarUrl,
                                            contentDescription = firstComment.author,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clip(CircleShape)
                                        )
                                    }
                                    Text(
                                        text = firstComment.text,
                                        fontSize = 12.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            } else {
                                Text(
                                    text = if (state.isLoadingComments) "Loading comments..." else "Tap to view or add a comment...",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Up Next / Related Videos
            val related = details?.relatedVideos.orEmpty()
            if (related.isNotEmpty()) {
                item {
                    Text(
                        text = "Up next",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
                items(related, key = { "rel_${it.videoId}" }) { relVideo ->
                    Box(modifier = Modifier.padding(bottom = 12.dp)) {
                        NativeYouTubeVideoCard(
                            video = relVideo,
                            onPlay = { viewModel.playFeedVideo(relVideo) },
                            onDownload = { viewModel.openFormatSheet(relVideo.watchUrl, relVideo) }
                        )
                    }
                }
            }
        }
    }

    // Description Bottom Sheet (matching Muka 00:20)
    if (showDescriptionSheet) {
        ModalBottomSheet(
            onDismissRequest = { showDescriptionSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Description", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    IconButton(onClick = { showDescriptionSheet = false }) {
                        Icon(Icons.Filled.Close, contentDescription = "Close")
                    }
                }
                Text(displayTitle, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(details?.likesText?.ifBlank { "-" } ?: "-", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("Likes", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(displayViews.ifBlank { "-" }, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
                            Text("Views", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(displayDate.ifBlank { "-" }, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                            Text("Uploaded", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = details?.description?.ifBlank { "No description available." } ?: "Loading description...",
                        fontSize = 13.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }

    // Comments Bottom Sheet (matching Muka 00:25 - 00:31)
    if (showCommentsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showCommentsSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.82f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Comments", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    IconButton(onClick = { showCommentsSheet = false }) {
                        Icon(Icons.Filled.Close, contentDescription = "Close")
                    }
                }

                // Top / Newest Chips
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !sortByNewest,
                        onClick = {
                            sortByNewest = false
                            state.topSortContinuation?.let { viewModel.loadWatchComments(it, reset = true) }
                        },
                        label = { Text("Top") }
                    )
                    FilterChip(
                        selected = sortByNewest,
                        onClick = {
                            sortByNewest = true
                            state.newestSortContinuation?.let { viewModel.loadWatchComments(it, reset = true) }
                        },
                        label = { Text("Newest") }
                    )
                }

                HorizontalDivider()

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(state.watchComments, key = { it.id }) { comment ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (comment.avatarUrl.isNotBlank()) {
                                AsyncImage(
                                    model = comment.avatarUrl,
                                    contentDescription = comment.author,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(SnaptubeRed.copy(alpha = 0.15f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(comment.author.take(1).uppercase(), color = SnaptubeRed, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "${comment.author} • ${comment.publishedTime}",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(comment.text, fontSize = 13.sp)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (comment.likesCount.isNotBlank()) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Icon(Icons.Filled.ThumbUp, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(comment.likesCount, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    if (comment.replyCount.isNotBlank() && comment.replyCount != "0") {
                                        Text("${comment.replyCount} replies", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }

                    if (state.isLoadingComments) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = SnaptubeRed, modifier = Modifier.size(26.dp))
                            }
                        }
                    } else if (!state.commentsContinuation.isNullOrBlank()) {
                        item {
                            TextButton(
                                onClick = { viewModel.loadWatchComments() },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Load more comments", color = SnaptubeRed)
                            }
                        }
                    }
                }

                commentFeedback?.let { msg ->
                    Text(
                        text = msg,
                        color = Color(0xFF16A34A),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = commentDraft,
                        onValueChange = { commentDraft = it },
                        placeholder = { Text("Add a comment...", fontSize = 13.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(24.dp)
                    )
                    IconButton(
                        enabled = commentDraft.isNotBlank() && !state.isPostingComment,
                        onClick = {
                            val textToSend = commentDraft
                            viewModel.postWatchComment(textToSend) { ok ->
                                if (ok) {
                                    commentDraft = ""
                                    commentFeedback = "Comment added"
                                }
                            }
                        }
                    ) {
                        if (state.isPostingComment) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = SnaptubeRed)
                        } else {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send comment",
                                tint = if (commentDraft.isNotBlank()) SnaptubeRed else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BrowserOverlayScreen(state: MainUiState, viewModel: MainViewModel) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var addressText by remember(state.browserUrl) { mutableStateOf(state.browserUrl) }

    BackHandler {
        if (canGoBack) webViewRef?.goBack() else viewModel.closeBrowserModal()
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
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
                        else viewModel.closeBrowserModal()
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

                if (state.adBlockerEnabled) {
                    Surface(
                        color = Color(0xFF16A34A).copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Filled.Shield,
                                contentDescription = "AdGuard Active",
                                tint = Color(0xFF16A34A),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                "AdGuard",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF16A34A)
                            )
                        }
                    }
                }

                IconButton(onClick = { viewModel.closeBrowserModal() }) {
                    Icon(Icons.Filled.Close, contentDescription = "Close")
                }
            }

            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp), color = SnaptubeRed)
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
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val reqUrl = request?.url?.toString()
                                if (state.adBlockerEnabled && AdBlocker.isAdUrl(reqUrl)) {
                                    viewModel.incrementBlockedAds()
                                    return AdBlocker.emptyResponse()
                                }
                                return super.shouldInterceptRequest(view, request)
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
                                    if (state.adBlockerEnabled && url.contains("youtube.com", ignoreCase = true)) {
                                        view?.evaluateJavascript(AdBlocker.youtubeAdSkipJs, null)
                                    }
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
            onClick = { viewModel.openFormatSheet(webViewRef?.url ?: state.browserUrl) },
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

            if (state.downloads.isNotEmpty()) {
                items(state.downloads, key = { it.id }) { item ->
                    DownloadItemCard(
                        item = item,
                        onOpen = { item.contentUri?.let { viewModel.openUri(it, item.isAudio) } },
                        onRemove = { viewModel.removeDownloadItem(item.id) }
                    )
                }
            }

            if (filteredMedia.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("No media files found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        Box(
            modifier = Modifier.size(width = 72.dp, height = 56.dp),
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
            Text(media.title, fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
                DropdownMenuItem(text = { Text("Play") }, onClick = { menuExpanded = false; onPlay() })
                DropdownMenuItem(text = { Text("Add to Playlist") }, onClick = { menuExpanded = false; onAddToPlaylist() })
                DropdownMenuItem(text = { Text("Share") }, onClick = { menuExpanded = false; onShare() })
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

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(if (state.isYouTubeSignedIn) SnaptubeRed else MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AccountCircle,
                            contentDescription = null,
                            tint = if (state.isYouTubeSignedIn) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (state.isYouTubeSignedIn) "YouTube Connected" else "Sign in to YouTube",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (state.isYouTubeSignedIn) "Home feed & history synced" else "Sync your YouTube Home feed & history",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (state.isYouTubeSignedIn) {
                        TextButton(onClick = { viewModel.signOutYouTube() }) {
                            Text("Sign Out", color = SnaptubeRed, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = { viewModel.openSignInModal() },
                            colors = ButtonDefaults.buttonColors(containerColor = SnaptubeRed),
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text("Sign In", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("History", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = { viewModel.setActiveTab(3) }) {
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
                            Text(media.title, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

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
                            viewModel.openSignInModal()
                        }
                    )
                    AccountActionRow(
                        icon = Icons.Filled.History,
                        title = "YouTube History",
                        onClick = { viewModel.openBrowserModal("https://m.youtube.com/feed/history") }
                    )
                    AccountActionRow(
                        icon = Icons.Filled.PlaylistPlay,
                        title = "YouTube Playlists",
                        onClick = { viewModel.openBrowserModal("https://m.youtube.com/feed/library") }
                    )
                    AccountActionRow(
                        icon = Icons.Filled.ThumbUp,
                        title = "Liked Videos",
                        onClick = { viewModel.openBrowserModal("https://m.youtube.com/playlist?list=LL") }
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AccountActionRow(
                    icon = Icons.Filled.PlaylistAdd,
                    title = "Import playlist",
                    onClick = { showImportDialog = true }
                )
                AccountActionRow(
                    icon = Icons.Filled.Refresh,
                    title = if (state.isUpdatingEngine) "Updating yt-dlp..." else "Update yt-dlp Engine",
                    onClick = { viewModel.updateEngine() }
                )
                AccountActionRow(
                    icon = Icons.Filled.Share,
                    title = "Share",
                    onClick = { viewModel.shareApp() }
                )
            }
        }

        // Developer Information at bottom
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("Alif's Downloader", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        "Developed by Md. Jenadin Jenat Alif",
                        fontSize = 12.sp,
                        color = SnaptubeRed,
                        fontWeight = FontWeight.SemiBold
                    )
                }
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
                        if (importUrl.isNotBlank()) viewModel.openBrowserModal(importUrl.trim())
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
            title = { Text("Setting") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Dark Theme")
                        Switch(checked = state.isDarkTheme, onCheckedChange = { viewModel.toggleTheme() })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Quick Search")
                        Switch(checked = state.quickSearchEnabled, onCheckedChange = { viewModel.toggleQuickSearch() })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("New Video Alerts")
                        Switch(checked = state.newVideoAlertsEnabled, onCheckedChange = { viewModel.toggleNewVideoAlerts() })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("AdGuard / YouTube Ad Blocker")
                            Text(
                                "Ad-free playback (${state.blockedAdsCount} web ads blocked)",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = state.adBlockerEnabled, onCheckedChange = { viewModel.toggleAdBlocker() })
                    }
                    HorizontalDivider()
                    Text("Alif's Downloader v1.0", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Developer: Md. Jenadin Jenat Alif", fontSize = 12.sp, color = SnaptubeRed, fontWeight = FontWeight.SemiBold)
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
                    Text("${state.preview.platform} • ${state.preview.uploader}", fontSize = 12.sp, color = SnaptubeRed)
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


@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubeSignInScreen(
    onBack: () -> Unit,
    onSignedIn: () -> Unit
) {
    var isLoading by remember { mutableStateOf(true) }
    var triggered by remember { mutableStateOf(false) }

    BackHandler { onBack() }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text("Sign in to YouTube", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            TextButton(onClick = onSignedIn) {
                Text("Done", color = SnaptubeRed, fontWeight = FontWeight.Bold)
            }
        }

        if (isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp), color = SnaptubeRed)
        }

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.javaScriptCanOpenWindowsAutomatically = true
                    settings.userAgentString = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            isLoading = true
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            isLoading = false
                            CookieManager.getInstance().flush()
                            if (!triggered && url != null && url.contains("youtube.com") && YouTubeFeedClient.isSignedIn()) {
                                triggered = true
                                onSignedIn()
                            }
                        }
                    }
                    loadUrl("https://accounts.google.com/ServiceLogin?service=youtube&continue=https://m.youtube.com")
                }
            }
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return if (mb >= 1.0) "%.1f MB".format(mb) else "%.0f KB".format(kb)
}
