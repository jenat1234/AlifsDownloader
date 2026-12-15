package com.alif.downloader.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alif.downloader.AlifDownloaderApp
import com.alif.downloader.data.DownloadItem
import com.alif.downloader.data.DownloadRepository
import com.alif.downloader.data.DownloadStatus
import com.alif.downloader.data.FileFilter
import com.alif.downloader.data.LocalMediaItem
import com.alif.downloader.data.MediaType
import com.alif.downloader.data.QualityOption
import com.alif.downloader.data.UserPlaylist
import com.alif.downloader.data.VideoPreview
import com.alif.downloader.engine.DownloaderEngine
import com.alif.downloader.engine.MediaLibraryScanner
import com.alif.downloader.service.DownloadService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class MainUiState(
    val isDarkTheme: Boolean = false,
    val urlInput: String = "",
    val browserUrl: String = "https://m.youtube.com",
    val activeTab: Int = 0,
    val showFormatSheet: Boolean = false,
    val sheetUrl: String = "",
    val mediaType: MediaType = MediaType.VIDEO,
    val selectedQuality: QualityOption = QualityOption.VIDEO_720,
    val isFetchingPreview: Boolean = false,
    val preview: VideoPreview? = null,
    val previewError: String? = null,
    val downloads: List<DownloadItem> = emptyList(),
    val localMedia: List<LocalMediaItem> = emptyList(),
    val fileFilter: FileFilter = FileFilter.ALL,
    val fileSearchQuery: String = "",
    val playlists: List<UserPlaylist> = emptyList(),
    val history: List<LocalMediaItem> = emptyList(),
    val statusBanner: String? = null,
    val isUpdatingEngine: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(DownloadRepository.downloads, DownloadRepository.statusBanner) { list, banner ->
                Pair(list, banner)
            }.collect { (list, banner) ->
                val prevCompleted = _uiState.value.downloads.count { it.status == DownloadStatus.COMPLETED }
                val newCompleted = list.count { it.status == DownloadStatus.COMPLETED }
                _uiState.update { it.copy(downloads = list, statusBanner = banner) }
                if (newCompleted > prevCompleted) {
                    refreshLocalMedia()
                }
            }
        }
        refreshLocalMedia()
    }

    fun toggleTheme() {
        _uiState.update { it.copy(isDarkTheme = !it.isDarkTheme) }
    }

    fun setActiveTab(tab: Int) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == 2 || tab == 3) {
            refreshLocalMedia()
        }
    }

    fun refreshLocalMedia() {
        viewModelScope.launch {
            val scanned = MediaLibraryScanner.scanDeviceMedia(getApplication())
            _uiState.update { state ->
                val updatedHistory = if (state.history.isEmpty()) scanned.take(8) else state.history
                state.copy(localMedia = scanned, history = updatedHistory)
            }
        }
    }

    fun setFileFilter(filter: FileFilter) {
        _uiState.update { it.copy(fileFilter = filter) }
    }

    fun setFileSearchQuery(query: String) {
        _uiState.update { it.copy(fileSearchQuery = query) }
    }

    fun createPlaylist(name: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        val newPl = UserPlaylist(id = UUID.randomUUID().toString().take(8), name = trimmed)
        _uiState.update { it.copy(playlists = listOf(newPl) + it.playlists) }
        DownloadRepository.setBanner("Playlist '$trimmed' created")
    }

    fun addItemToPlaylist(playlistId: String, item: LocalMediaItem) {
        val uriStr = item.uri.toString()
        _uiState.update { state ->
            state.copy(
                playlists = state.playlists.map { pl ->
                    if (pl.id == playlistId && uriStr !in pl.itemUris) {
                        pl.copy(itemUris = pl.itemUris + uriStr)
                    } else pl
                }
            )
        }
        DownloadRepository.setBanner("Added to playlist")
    }

    fun openInBrowser(url: String) {
        _uiState.update { it.copy(browserUrl = url, activeTab = 1) }
    }

    fun updateBrowserUrl(url: String) {
        _uiState.update { it.copy(browserUrl = url) }
    }

    fun openFormatSheet(url: String) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        _uiState.update {
            it.copy(
                showFormatSheet = true,
                sheetUrl = cleanUrl,
                urlInput = cleanUrl,
                preview = null,
                previewError = null
            )
        }
        fetchPreview(cleanUrl)
    }

    fun closeFormatSheet() {
        _uiState.update { it.copy(showFormatSheet = false) }
    }

    fun setUrl(url: String, autoOpenSheet: Boolean = false) {
        _uiState.update { it.copy(urlInput = url, previewError = null) }
        if (autoOpenSheet && url.startsWith("http", ignoreCase = true)) {
            openFormatSheet(url)
        }
    }

    fun selectMediaType(type: MediaType) {
        val defaultQuality = if (type == MediaType.VIDEO) QualityOption.VIDEO_720 else QualityOption.AUDIO_MP3
        _uiState.update { it.copy(mediaType = type, selectedQuality = defaultQuality) }
    }

    fun selectQuality(option: QualityOption) {
        _uiState.update { it.copy(selectedQuality = option) }
    }

    private suspend fun waitForEngine(): Boolean {
        val app = getApplication<AlifDownloaderApp>()
        repeat(40) {
            if (app.isEngineReady) return true
            if (app.initError != null) return false
            delay(250)
        }
        return app.isEngineReady
    }

    fun fetchPreview(targetUrl: String = _uiState.value.sheetUrl.ifBlank { _uiState.value.urlInput }) {
        val url = targetUrl.trim()
        if (url.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isFetchingPreview = true, previewError = null, preview = null) }
            if (!waitForEngine()) {
                _uiState.update {
                    it.copy(isFetchingPreview = false, previewError = "Engine is initializing...")
                }
                return@launch
            }
            try {
                val info = DownloaderEngine.fetchPreview(url)
                _uiState.update { it.copy(isFetchingPreview = false, preview = info) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isFetchingPreview = false, previewError = e.message ?: "Could not fetch video info")
                }
            }
        }
    }

    fun startDownload(
        targetUrl: String = _uiState.value.sheetUrl.ifBlank { _uiState.value.urlInput },
        quality: QualityOption = _uiState.value.selectedQuality
    ) {
        val url = targetUrl.trim()
        if (url.isBlank()) {
            DownloadRepository.setBanner("Please paste a valid URL first.")
            return
        }

        val jobId = UUID.randomUUID().toString().take(8)
        val platform = DownloaderEngine.detectPlatform(url)
        val initialTitle = _uiState.value.preview?.title ?: "$platform Media"

        val newItem = DownloadItem(
            id = jobId,
            title = initialTitle,
            platform = platform,
            formatLabel = quality.label,
            isAudio = quality.mediaType == MediaType.AUDIO,
            progress = 0f,
            statusText = "Starting in background...",
            status = DownloadStatus.DOWNLOADING
        )

        DownloadRepository.addItem(newItem)
        DownloadRepository.setBanner("Downloading ${quality.label} in background...")
        _uiState.update { it.copy(showFormatSheet = false) }

        val serviceIntent = Intent(getApplication(), DownloadService::class.java).apply {
            putExtra(DownloadService.EXTRA_JOB_ID, jobId)
            putExtra(DownloadService.EXTRA_URL, url)
            putExtra(DownloadService.EXTRA_QUALITY_ID, quality.id)
            putExtra(DownloadService.EXTRA_TITLE, initialTitle)
        }
        ContextCompat.startForegroundService(getApplication(), serviceIntent)
    }

    fun removeDownloadItem(id: String) {
        DownloadRepository.removeItem(id)
    }

    fun updateEngine() {
        viewModelScope.launch {
            _uiState.update { it.copy(isUpdatingEngine = true) }
            DownloadRepository.setBanner("Updating yt-dlp engine...")
            if (!waitForEngine()) {
                _uiState.update { it.copy(isUpdatingEngine = false) }
                DownloadRepository.setBanner("Engine not ready yet.")
                return@launch
            }
            try {
                val msg = DownloaderEngine.updateEngine(getApplication())
                _uiState.update { it.copy(isUpdatingEngine = false) }
                DownloadRepository.setBanner(msg)
            } catch (e: Exception) {
                _uiState.update { it.copy(isUpdatingEngine = false) }
                DownloadRepository.setBanner("Update failed: ${e.message}")
            }
        }
    }

    fun openUri(uri: Uri, isAudio: Boolean, historyItem: LocalMediaItem? = null) {
        if (historyItem != null) {
            _uiState.update { state ->
                val filtered = state.history.filterNot { it.id == historyItem.id }
                state.copy(history = listOf(historyItem) + filtered)
            }
        }
        val mime = if (isAudio) "audio/*" else "video/*"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            getApplication<Application>().startActivity(intent)
        } catch (_: Exception) {
            DownloadRepository.setBanner("No player app found for this file.")
        }
    }

    fun shareMedia(item: LocalMediaItem) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = if (item.isAudio) "audio/*" else "video/*"
            putExtra(Intent.EXTRA_STREAM, item.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Share ${item.title}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { getApplication<Application>().startActivity(chooser) }
    }

    fun shareApp() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                "Check out Alif's Downloader — developed by Md. Jenadin Jenat Alif!"
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Share Alif's Downloader").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { getApplication<Application>().startActivity(chooser) }
    }
}
