package com.alif.downloader.ui

import android.app.Application
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alif.downloader.AlifDownloaderApp
import com.alif.downloader.data.DownloadItem
import com.alif.downloader.data.DownloadRepository
import com.alif.downloader.data.DownloadStatus
import com.alif.downloader.data.MediaType
import com.alif.downloader.data.QualityOption
import com.alif.downloader.data.VideoPreview
import com.alif.downloader.engine.DownloaderEngine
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
                _uiState.update { it.copy(downloads = list, statusBanner = banner) }
            }
        }
    }

    fun setActiveTab(tab: Int) {
        _uiState.update { it.copy(activeTab = tab) }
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

    fun clearBanner() {
        DownloadRepository.setBanner(null)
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

    fun openDownloadedItem(item: DownloadItem) {
        val uri = item.contentUri ?: return
        val mime = if (item.isAudio) "audio/*" else "video/*"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            getApplication<Application>().startActivity(intent)
        } catch (_: Exception) {
            DownloadRepository.setBanner("Saved at: ${item.filePath ?: "Movies/AlifsDownloader"}")
        }
    }
}
