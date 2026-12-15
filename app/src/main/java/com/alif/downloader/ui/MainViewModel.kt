package com.alif.downloader.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alif.downloader.AlifDownloaderApp
import com.alif.downloader.data.DownloadItem
import com.alif.downloader.data.DownloadStatus
import com.alif.downloader.data.MediaType
import com.alif.downloader.data.QualityOption
import com.alif.downloader.data.VideoPreview
import com.alif.downloader.engine.DownloaderEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
        _uiState.update { it.copy(statusBanner = null) }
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

    fun startDownload(targetUrl: String = _uiState.value.sheetUrl.ifBlank { _uiState.value.urlInput }, quality: QualityOption = _uiState.value.selectedQuality) {
        val url = targetUrl.trim()
        if (url.isBlank()) {
            _uiState.update { it.copy(statusBanner = "Please paste a valid URL first.") }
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
            statusText = "Starting...",
            status = DownloadStatus.DOWNLOADING
        )

        _uiState.update {
            it.copy(
                showFormatSheet = false,
                downloads = listOf(newItem) + it.downloads,
                statusBanner = "Downloading ${quality.label}..."
            )
        }

        viewModelScope.launch {
            if (!waitForEngine()) {
                updateItem(jobId) {
                    it.copy(
                        status = DownloadStatus.FAILED,
                        statusText = "Engine failed to initialize",
                        errorMessage = getApplication<AlifDownloaderApp>().initError
                    )
                }
                return@launch
            }

            try {
                val result = DownloaderEngine.download(
                    context = getApplication(),
                    url = url,
                    quality = quality,
                    processId = jobId
                ) { progress, statusText ->
                    updateItem(jobId) {
                        it.copy(
                            progress = progress,
                            statusText = statusText
                        )
                    }
                }

                updateItem(jobId) {
                    it.copy(
                        title = result.title,
                        progress = 1f,
                        statusText = "Saved to Gallery / Music",
                        status = DownloadStatus.COMPLETED,
                        contentUri = result.contentUri,
                        filePath = result.filePath,
                        fileSizeBytes = result.fileSizeBytes
                    )
                }
                _uiState.update { it.copy(statusBanner = "Saved: ${result.title}") }
            } catch (e: Exception) {
                updateItem(jobId) {
                    it.copy(
                        status = DownloadStatus.FAILED,
                        statusText = "Failed",
                        errorMessage = e.message ?: "Download error"
                    )
                }
                _uiState.update { it.copy(statusBanner = "Failed: ${e.message}") }
            }
        }
    }

    private fun updateItem(id: String, transform: (DownloadItem) -> DownloadItem) {
        _uiState.update { state ->
            state.copy(downloads = state.downloads.map { if (it.id == id) transform(it) else it })
        }
    }

    fun removeDownloadItem(id: String) {
        _uiState.update { state ->
            state.copy(downloads = state.downloads.filterNot { it.id == id })
        }
    }

    fun updateEngine() {
        viewModelScope.launch {
            _uiState.update { it.copy(isUpdatingEngine = true, statusBanner = "Updating yt-dlp engine...") }
            if (!waitForEngine()) {
                _uiState.update { it.copy(isUpdatingEngine = false, statusBanner = "Engine not ready yet.") }
                return@launch
            }
            try {
                val msg = DownloaderEngine.updateEngine(getApplication())
                _uiState.update { it.copy(isUpdatingEngine = false, statusBanner = msg) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isUpdatingEngine = false, statusBanner = "Update failed: ${e.message}") }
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
            _uiState.update { it.copy(statusBanner = "Saved at: ${item.filePath ?: "Movies/AlifsDownloader"}") }
        }
    }
}
