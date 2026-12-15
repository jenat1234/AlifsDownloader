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
import com.alif.downloader.data.HomeCategory
import com.alif.downloader.data.LocalMediaItem
import com.alif.downloader.data.MediaType
import com.alif.downloader.data.QualityOption
import com.alif.downloader.data.UserPlaylist
import com.alif.downloader.data.VideoPreview
import com.alif.downloader.data.YouTubeCommentItem
import com.alif.downloader.data.YouTubeFeedVideo
import com.alif.downloader.data.YouTubeWatchDetails
import com.alif.downloader.engine.DownloaderEngine
import com.alif.downloader.engine.MediaLibraryScanner
import com.alif.downloader.engine.YouTubeFeedClient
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
    val showSplash: Boolean = true,
    val isDarkTheme: Boolean = false,
    val quickSearchEnabled: Boolean = true,
    val newVideoAlertsEnabled: Boolean = true,
    val adBlockerEnabled: Boolean = true,
    val blockedAdsCount: Int = 0,
    val urlInput: String = "",
    val musicSearchInput: String = "",
    val browserUrl: String = "https://m.youtube.com",
    val activeTab: Int = 0, // 0=Home, 1=Music, 2=Shorts, 3=My Files, 4=Me
    val showBrowserModal: Boolean = false,
    val showSignInModal: Boolean = false,
    val isYouTubeSignedIn: Boolean = false,
    val youtubeHistory: List<YouTubeFeedVideo> = emptyList(),
    val showFormatSheet: Boolean = false,
    val sheetUrl: String = "",
    val sheetSeedVideo: YouTubeFeedVideo? = null,
    val mediaType: MediaType = MediaType.VIDEO,
    val selectedQuality: QualityOption = QualityOption.VIDEO_720,
    val isFetchingPreview: Boolean = false,
    val preview: VideoPreview? = null,
    val previewError: String? = null,

    // Native YouTube Feeds
    val selectedHomeCategory: HomeCategory = HomeCategory.ALL,
    val isLoadingHome: Boolean = false,
    val homeVideos: List<YouTubeFeedVideo> = emptyList(),
    val homeShorts: List<YouTubeFeedVideo> = emptyList(),
    val isLoadingMusic: Boolean = false,
    val musicVideos: List<YouTubeFeedVideo> = emptyList(),
    val musicMixes: List<YouTubeFeedVideo> = emptyList(),
    val isLoadingShorts: Boolean = false,
    val shortsFeed: List<YouTubeFeedVideo> = emptyList(),

    // Native In-App Player & Watch Page
    val playingFeedVideo: YouTubeFeedVideo? = null,
    val playingStreamUrl: String? = null,
    val isResolvingStream: Boolean = false,
    val isPlayerMinimized: Boolean = false,
    val watchDetails: YouTubeWatchDetails? = null,
    val isLoadingWatchDetails: Boolean = false,
    val watchComments: List<YouTubeCommentItem> = emptyList(),
    val isLoadingComments: Boolean = false,
    val commentsContinuation: String? = null,
    val createCommentParams: String? = null,
    val topSortContinuation: String? = null,
    val newestSortContinuation: String? = null,
    val isPostingComment: Boolean = false,

    // Clipboard banner
    val clipboardUrl: String? = null,

    // My Files & Account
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
            delay(1350)
            _uiState.update { it.copy(showSplash = false) }
        }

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

        val prefs = getApplication<Application>().getSharedPreferences(
            com.alif.downloader.worker.SubscriptionNotifierWorker.PREFS_NAME,
            android.content.Context.MODE_PRIVATE
        )
        _uiState.update {
            it.copy(
                isYouTubeSignedIn = YouTubeFeedClient.isSignedIn(),
                newVideoAlertsEnabled = prefs.getBoolean(
                    com.alif.downloader.worker.SubscriptionNotifierWorker.KEY_ALERTS_ENABLED,
                    true
                ),
                adBlockerEnabled = prefs.getBoolean("ad_blocker_enabled", true)
            )
        }
        loadHomeFeed(HomeCategory.ALL)
        if (YouTubeFeedClient.isSignedIn()) loadYouTubeHistory()
        loadMusicFeed()
        loadShortsFeed()
        refreshLocalMedia()
    }

    fun toggleTheme() {
        _uiState.update { it.copy(isDarkTheme = !it.isDarkTheme) }
    }

    
    fun toggleNewVideoAlerts() {
        val next = !_uiState.value.newVideoAlertsEnabled
        _uiState.update { it.copy(newVideoAlertsEnabled = next) }
        val prefs = getApplication<Application>().getSharedPreferences(
            com.alif.downloader.worker.SubscriptionNotifierWorker.PREFS_NAME,
            android.content.Context.MODE_PRIVATE
        )
        prefs.edit().putBoolean(
            com.alif.downloader.worker.SubscriptionNotifierWorker.KEY_ALERTS_ENABLED,
            next
        ).apply()
    }

    fun toggleAdBlocker() {
        val next = !_uiState.value.adBlockerEnabled
        _uiState.update { it.copy(adBlockerEnabled = next) }
        val prefs = getApplication<Application>().getSharedPreferences(
            com.alif.downloader.worker.SubscriptionNotifierWorker.PREFS_NAME,
            android.content.Context.MODE_PRIVATE
        )
        prefs.edit().putBoolean("ad_blocker_enabled", next).apply()
    }

    fun incrementBlockedAds() {
        _uiState.update { it.copy(blockedAdsCount = it.blockedAdsCount + 1) }
    }

    fun toggleQuickSearch() {
        _uiState.update { it.copy(quickSearchEnabled = !it.quickSearchEnabled) }
    }

    fun setClipboardBanner(url: String?) {
        _uiState.update { it.copy(clipboardUrl = url) }
    }

    fun setActiveTab(tab: Int) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == 3 || tab == 4) {
            refreshLocalMedia()
        }
    }

    
    fun openSignInModal() {
        _uiState.update { it.copy(showSignInModal = true) }
    }

    fun closeSignInModal() {
        _uiState.update { it.copy(showSignInModal = false) }
    }

    fun onSignInCompleted() {
        val signedIn = YouTubeFeedClient.isSignedIn()
        _uiState.update { it.copy(showSignInModal = false, isYouTubeSignedIn = signedIn) }
        if (signedIn) {
            loadHomeFeed(HomeCategory.ALL)
            loadYouTubeHistory()
            DownloadRepository.setBanner("YouTube account connected to Home!")
        }
    }

    fun signOutYouTube() {
        YouTubeFeedClient.signOut()
        _uiState.update { it.copy(isYouTubeSignedIn = false, youtubeHistory = emptyList()) }
        loadHomeFeed(HomeCategory.ALL)
        DownloadRepository.setBanner("Signed out of YouTube")
    }

    fun loadYouTubeHistory() {
        viewModelScope.launch {
            val hist = YouTubeFeedClient.fetchYouTubeHistory()
            _uiState.update { it.copy(youtubeHistory = hist) }
        }
    }

    fun openBrowserModal(url: String) {
        _uiState.update { it.copy(browserUrl = url, showBrowserModal = true) }
    }

    fun closeBrowserModal() {
        _uiState.update { it.copy(showBrowserModal = false) }
    }

    fun updateBrowserUrl(url: String) {
        _uiState.update { it.copy(browserUrl = url) }
    }

    private var homeRefreshIndex = 0
    private var musicRefreshIndex = 0
    private var shortsRefreshIndex = 0

    private fun pickFreshQuery(category: HomeCategory): String {
        val pool = when (category) {
            HomeCategory.ALL -> listOf(
                "trending bangla music video 2026",
                "bangla new natok 2026",
                "bangladesh trending videos today",
                "bangla viral song 2026",
                "football highlights goals",
                "bangla tech review vlog"
            )
            HomeCategory.MUSIC -> listOf(
                "bangla song mix tahsan warfaze artcell",
                "bangla new song 2026 official",
                "arijit singh bangla hindi hits",
                "bangla band rock songs live"
            )
            HomeCategory.MIXES -> listOf(
                "best acoustic rock music mix",
                "lofi chill bangla mix",
                "nonstop bangla party mix",
                "coke studio bangla all songs"
            )
            HomeCategory.TRENDING -> listOf(
                "trending bangladesh youtube",
                "most popular bangla video today",
                "viral video bangladesh 2026"
            )
            HomeCategory.PODCASTS -> listOf(
                "bangla podcast interview",
                "bangla motivational talk show",
                "bangla storytelling podcast"
            )
            HomeCategory.SUBSCRIPTIONS -> listOf(category.query)
        }
        val q = pool[homeRefreshIndex % pool.size]
        homeRefreshIndex++
        return q
    }

    fun loadHomeFeed(category: HomeCategory) {
        viewModelScope.launch {
            val isRefresh = _uiState.value.homeVideos.isNotEmpty() && _uiState.value.selectedHomeCategory == category
            _uiState.update { it.copy(selectedHomeCategory = category, isLoadingHome = true) }
            val query = if (isRefresh) pickFreshQuery(category) else category.query
            val prevIds = _uiState.value.homeVideos.map { it.videoId }.toSet()

            val rawVideos = if (category == HomeCategory.SUBSCRIPTIONS) {
                YouTubeFeedClient.fetchSubscriptions()
            } else {
                // On refresh, alternate personalized home with fresh trending/query results so new videos appear immediately
                val usePersonal = (category == HomeCategory.ALL) && (!isRefresh || homeRefreshIndex % 2 == 0)
                YouTubeFeedClient.fetchHomeFeed(query, usePersonalizedHome = usePersonal)
            }.filterNot { it.isShort }

            val orderedVideos = if (isRefresh) {
                val fresh = rawVideos.filter { it.videoId !in prevIds }
                val existing = rawVideos.filter { it.videoId in prevIds }.shuffled()
                (fresh + existing).ifEmpty { rawVideos.shuffled() }
            } else {
                rawVideos
            }

            val shortsQueries = listOf(
                "#shorts bangla viral",
                "#shorts trending music",
                "#shorts cricket football",
                "#shorts funny comedy"
            )
            val shorts = YouTubeFeedClient.fetchShorts(shortsQueries[homeRefreshIndex % shortsQueries.size])
                .let { if (isRefresh) it.shuffled() else it }

            _uiState.update {
                it.copy(
                    isLoadingHome = false,
                    homeVideos = orderedVideos,
                    homeShorts = if (shorts.isNotEmpty()) shorts else it.homeShorts
                )
            }
        }
    }

    fun searchHome(query: String) {
        val q = query.trim()
        if (q.isBlank()) return
        if (q.startsWith("http://", true) || q.startsWith("https://", true)) {
            openFormatSheet(q)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingHome = true) }
            val results = YouTubeFeedClient.searchVideos(q)
            _uiState.update {
                it.copy(
                    isLoadingHome = false,
                    homeVideos = results
                )
            }
        }
    }

    fun loadMusicFeed(customQuery: String? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMusic = true) }
            val videoPool = listOf(
                "bangla official music video 2026",
                "new bangla romantic song 2026",
                "coke studio bangla season",
                "hindi bangla hit music video"
            )
            val mixPool = listOf(
                "warfaze tahsan artcell mix song",
                "shironamhin nemesis aurthohin mix",
                "bangla acoustic unplugged mix",
                "chill lofi bangla hits"
            )
            val videoQuery = customQuery?.takeIf { it.isNotBlank() } ?: videoPool[musicRefreshIndex % videoPool.size]
            val mixQuery = customQuery?.takeIf { it.isNotBlank() } ?: mixPool[musicRefreshIndex % mixPool.size]
            musicRefreshIndex++
            val vids = YouTubeFeedClient.searchVideos(videoQuery)
            val mixes = YouTubeFeedClient.searchVideos(mixQuery)
            _uiState.update {
                it.copy(
                    isLoadingMusic = false,
                    musicVideos = vids.shuffled().take(10),
                    musicMixes = mixes.shuffled().take(15)
                )
            }
        }
    }

    fun loadShortsFeed() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingShorts = true) }
            val pool = listOf(
                "#shorts bangla funny music",
                "#shorts viral bangladesh",
                "#shorts football cricket highlights",
                "#shorts new song status"
            )
            val q = pool[shortsRefreshIndex % pool.size]
            shortsRefreshIndex++
            val shorts = YouTubeFeedClient.fetchShorts(q).shuffled()
            _uiState.update { it.copy(isLoadingShorts = false, shortsFeed = shorts) }
        }
    }

    fun playFeedVideo(video: YouTubeFeedVideo) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    playingFeedVideo = video,
                    playingStreamUrl = null,
                    isResolvingStream = true,
                    isPlayerMinimized = false,
                    watchDetails = null,
                    isLoadingWatchDetails = true,
                    watchComments = emptyList(),
                    commentsContinuation = null,
                    createCommentParams = null,
                    topSortContinuation = null,
                    newestSortContinuation = null
                )
            }
            launch {
                val details = YouTubeFeedClient.fetchWatchDetails(video.videoId)
                _uiState.update {
                    it.copy(
                        watchDetails = details,
                        isLoadingWatchDetails = false,
                        commentsContinuation = details?.commentsContinuation
                    )
                }
                val cont = details?.commentsContinuation
                if (!cont.isNullOrBlank()) {
                    loadWatchComments(cont, reset = true)
                }
            }
            val stream = YouTubeFeedClient.resolvePlayableStreamUrl(video.watchUrl)
            _uiState.update {
                it.copy(
                    playingStreamUrl = stream,
                    isResolvingStream = false
                )
            }
        }
    }

    fun minimizePlayer() {
        _uiState.update { it.copy(isPlayerMinimized = true) }
    }

    fun expandPlayer() {
        _uiState.update { it.copy(isPlayerMinimized = false) }
    }

    fun closePlayerModal() {
        _uiState.update {
            it.copy(
                playingFeedVideo = null,
                playingStreamUrl = null,
                isResolvingStream = false,
                isPlayerMinimized = false,
                watchDetails = null,
                watchComments = emptyList()
            )
        }
    }

    fun toggleLike() {
        if (!YouTubeFeedClient.isSignedIn()) {
            openSignInModal()
            return
        }
        val details = _uiState.value.watchDetails ?: return
        val nextLiked = !details.isLiked
        _uiState.update {
            it.copy(
                watchDetails = details.copy(
                    isLiked = nextLiked,
                    isDisliked = if (nextLiked) false else details.isDisliked
                )
            )
        }
        viewModelScope.launch {
            YouTubeFeedClient.setLikeState(details.videoId, if (nextLiked) "like" else "removelike")
        }
    }

    fun toggleDislike() {
        if (!YouTubeFeedClient.isSignedIn()) {
            openSignInModal()
            return
        }
        val details = _uiState.value.watchDetails ?: return
        val nextDisliked = !details.isDisliked
        _uiState.update {
            it.copy(
                watchDetails = details.copy(
                    isDisliked = nextDisliked,
                    isLiked = if (nextDisliked) false else details.isLiked
                )
            )
        }
        viewModelScope.launch {
            YouTubeFeedClient.setLikeState(details.videoId, if (nextDisliked) "dislike" else "removelike")
        }
    }

    fun toggleSubscribe() {
        if (!YouTubeFeedClient.isSignedIn()) {
            openSignInModal()
            return
        }
        val details = _uiState.value.watchDetails ?: return
        if (details.channelId.isBlank()) {
            openBrowserModal("https://m.youtube.com/watch?v=${details.videoId}")
            return
        }
        val nextSub = !details.isSubscribed
        _uiState.update { it.copy(watchDetails = details.copy(isSubscribed = nextSub)) }
        viewModelScope.launch {
            YouTubeFeedClient.setSubscribeState(details.channelId, nextSub)
        }
    }

    fun loadWatchComments(continuation: String? = _uiState.value.commentsContinuation, reset: Boolean = false) {
        if (continuation.isNullOrBlank() || _uiState.value.isLoadingComments) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingComments = true) }
            val page = YouTubeFeedClient.fetchComments(continuation)
            _uiState.update { state ->
                val merged = if (reset) page.comments else state.watchComments + page.comments
                state.copy(
                    watchComments = merged,
                    isLoadingComments = false,
                    commentsContinuation = page.nextContinuation,
                    createCommentParams = page.createCommentParams ?: state.createCommentParams,
                    topSortContinuation = page.topSortContinuation ?: state.topSortContinuation,
                    newestSortContinuation = page.newestSortContinuation ?: state.newestSortContinuation
                )
            }
        }
    }

    fun postWatchComment(commentText: String, onDone: (Boolean) -> Unit = {}) {
        val trimmed = commentText.trim()
        if (trimmed.isBlank()) return
        if (!YouTubeFeedClient.isSignedIn()) {
            openSignInModal()
            onDone(false)
            return
        }
        val params = _uiState.value.createCommentParams
        if (params.isNullOrBlank()) {
            val vid = _uiState.value.playingFeedVideo?.videoId
            if (!vid.isNullOrBlank()) openBrowserModal("https://m.youtube.com/watch?v=$vid")
            onDone(false)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isPostingComment = true) }
            val ok = YouTubeFeedClient.postComment(params, trimmed)
            if (ok) {
                val newItem = YouTubeCommentItem(
                    id = "local_${System.currentTimeMillis()}",
                    author = "You",
                    avatarUrl = "",
                    publishedTime = "Just now",
                    text = trimmed,
                    likesCount = "0",
                    replyCount = ""
                )
                _uiState.update {
                    it.copy(
                        watchComments = listOf(newItem) + it.watchComments,
                        isPostingComment = false
                    )
                }
            } else {
                _uiState.update { it.copy(isPostingComment = false) }
            }
            onDone(ok)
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

    fun setMusicSearchInput(query: String) {
        _uiState.update { it.copy(musicSearchInput = query) }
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

    fun openFormatSheet(url: String, seedVideo: YouTubeFeedVideo? = null) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        val seedPreview = seedVideo?.let {
            VideoPreview(
                url = cleanUrl,
                title = it.title,
                uploader = it.channel,
                durationSec = 0,
                thumbnailUrl = it.thumbnailUrl,
                platform = "YouTube"
            )
        }
        _uiState.update {
            it.copy(
                showFormatSheet = true,
                sheetUrl = cleanUrl,
                sheetSeedVideo = seedVideo,
                urlInput = cleanUrl,
                preview = seedPreview,
                previewError = null
            )
        }
        if (seedPreview == null) {
            fetchPreview(cleanUrl)
        }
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
        val initialTitle = _uiState.value.preview?.title
            ?: _uiState.value.sheetSeedVideo?.title
            ?: "$platform Media"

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
        _uiState.update { it.copy(showFormatSheet = false, clipboardUrl = null) }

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

    fun shareText(text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Share").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { getApplication<Application>().startActivity(chooser) }
    }

    fun shareApp() {
        shareText("Download Alif's Downloader (Ad-free YouTube & Video Downloader) by Md. Jenadin Jenat Alif:\nhttps://github.com/Jenat1234/AlifsDownloader/releases\n\nGitHub Repo: https://github.com/Jenat1234/AlifsDownloader")
    }
}
