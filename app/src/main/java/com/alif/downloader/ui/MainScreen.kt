package com.alif.downloader.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.alif.downloader.data.DownloadItem
import com.alif.downloader.data.DownloadStatus
import com.alif.downloader.data.MediaType
import com.alif.downloader.data.QualityOption
import com.alif.downloader.engine.DownloaderEngine
import com.alif.downloader.ui.theme.*

@Composable
fun MainScreen(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }

    Scaffold(
        containerColor = DarkBg,
        bottomBar = {
            NavigationBar(containerColor = DarkSurface) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Filled.Download, contentDescription = "Download") },
                    label = { Text("Download") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = SnaptubeRed,
                        selectedTextColor = SnaptubeRed,
                        indicatorColor = SnaptubeRed.copy(alpha = 0.16f)
                    )
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = {
                        BadgedBox(
                            badge = {
                                val activeCount = state.downloads.count { it.status == DownloadStatus.DOWNLOADING }
                                if (activeCount > 0) {
                                    Badge(containerColor = SnaptubeRed) { Text("$activeCount") }
                                }
                            }
                        ) {
                            Icon(Icons.Filled.Folder, contentDescription = "Files")
                        }
                    },
                    label = { Text("Files (${state.downloads.size})") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = SnaptubeRed,
                        selectedTextColor = SnaptubeRed,
                        indicatorColor = SnaptubeRed.copy(alpha = 0.16f)
                    )
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Filled.Info, contentDescription = "About") },
                    label = { Text("About") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = SnaptubeRed,
                        selectedTextColor = SnaptubeRed,
                        indicatorColor = SnaptubeRed.copy(alpha = 0.16f)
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
            when (selectedTab) {
                0 -> HomeDownloadTab(
                    state = state,
                    viewModel = viewModel,
                    onGoToFiles = { selectedTab = 1 }
                )
                1 -> DownloadsTab(state = state, viewModel = viewModel)
                2 -> AboutTab(state = state, viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun HomeDownloadTab(
    state: MainUiState,
    viewModel: MainViewModel,
    onGoToFiles: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val platforms = listOf("YouTube", "Instagram", "TikTok", "Facebook", "Twitter / X", "Reddit")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Snaptube-style Brand Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Alif's Downloader",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = "Developed by Alif",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SnaptubeYellow
                )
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

        // Platform Chips
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(platforms) { p ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(DarkSurface)
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(text = p, fontSize = 12.sp, color = TextSecondary)
                }
            }
        }

        // URL Input Card
        Card(
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Paste Link or Share from App", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    if (state.urlInput.isNotBlank()) {
                        Text(
                            text = DownloaderEngine.detectPlatform(state.urlInput),
                            color = SnaptubeYellow,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                OutlinedTextField(
                    value = state.urlInput,
                    onValueChange = { viewModel.setUrl(it) },
                    placeholder = { Text("https://youtu.be/... or Instagram/TikTok link") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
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
                            val clipText = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                            if (clipText.isNotBlank()) {
                                viewModel.setUrl(clipText.trim(), autoFetch = true)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Paste")
                    }

                    Button(
                        onClick = { viewModel.fetchPreview() },
                        enabled = !state.isFetchingPreview && state.urlInput.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = DarkCard, contentColor = SnaptubeYellow)
                    ) {
                        if (state.isFetchingPreview) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = SnaptubeYellow)
                        } else {
                            Text("Preview Info")
                        }
                    }
                }
            }
        }

        // Video Preview Card
        AnimatedVisibility(visible = state.preview != null) {
            state.preview?.let { preview ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkCard),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!preview.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = preview.thumbnailUrl,
                                contentDescription = preview.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 112.dp, height = 72.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preview.title,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "${preview.uploader} • ${formatDuration(preview.durationSec)}",
                                fontSize = 12.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (state.previewError != null) {
            Text(text = state.previewError, color = SnaptubeRed, fontSize = 12.sp)
        }

        // Snaptube Format & Quality Selector
        Card(
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Format", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MediaType.entries.forEach { type ->
                        val selected = state.mediaType == type
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) SnaptubeRed.copy(alpha = 0.2f) else DarkCard)
                                .border(
                                    width = 1.5.dp,
                                    color = if (selected) SnaptubeRed else Color.Transparent,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { viewModel.selectMediaType(type) }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(
                                    imageVector = if (type == MediaType.VIDEO) Icons.Filled.VideoLibrary else Icons.Filled.MusicNote,
                                    contentDescription = null,
                                    tint = if (selected) SnaptubeRed else TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = type.label,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) Color.White else TextSecondary
                                )
                            }
                        }
                    }
                }

                Text("Quality", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                val options = QualityOption.forType(state.mediaType)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(options) { opt ->
                        val selected = state.selectedQuality == opt
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) SnaptubeYellow.copy(alpha = 0.18f) else DarkCard)
                                .border(
                                    width = 1.5.dp,
                                    color = if (selected) SnaptubeYellow else Color.Transparent,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { viewModel.selectQuality(opt) }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = opt.label,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = if (selected) SnaptubeYellow else TextPrimary
                            )
                            Text(
                                text = opt.badge,
                                fontSize = 11.sp,
                                color = if (selected) SnaptubeYellow else TextSecondary
                            )
                        }
                    }
                }

                Button(
                    onClick = { viewModel.startDownload() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SnaptubeRed)
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Download ${state.selectedQuality.label}",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Status Banner + Latest Active Download
        if (state.statusBanner != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkCard),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onGoToFiles() }
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.statusBanner,
                        color = SnaptubeYellow,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onGoToFiles) {
                        Text("View Files", color = SnaptubeRed, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        val activeItem = state.downloads.firstOrNull { it.status == DownloadStatus.DOWNLOADING }
        if (activeItem != null) {
            DownloadItemCard(item = activeItem, onOpen = {}, onRemove = {})
        }
    }
}

@Composable
private fun DownloadsTab(state: MainUiState, viewModel: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text("Downloads", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            text = "Saved directly to Gallery (Movies/AlifsDownloader) & Music",
            fontSize = 12.sp,
            color = TextSecondary
        )
        Spacer(Modifier.height(14.dp))

        if (state.downloads.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No downloads yet. Paste a link to start!", color = TextSecondary)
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
                    Text(
                        text = item.title,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${item.platform} • ${item.formatLabel} • ${item.statusText}",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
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
                    Text(
                        text = formatBytes(item.fileSizeBytes),
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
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
            text = "Standalone Android video & audio downloader powered by yt-dlp & FFmpeg. No Termux required.",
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
                Text("• Share links directly from YouTube, TikTok, Instagram & Facebook", fontSize = 13.sp, color = TextSecondary)
                Text("• Video qualities: 360p, 480p, 720p HD, 1080p Full HD, Best", fontSize = 13.sp, color = TextSecondary)
                Text("• Audio extraction: MP3 (192k) & M4A", fontSize = 13.sp, color = TextSecondary)
                Text("• Saves directly to phone Gallery & Music", fontSize = 13.sp, color = TextSecondary)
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
