package com.alif.downloader.data

import android.net.Uri

enum class MediaType(val label: String) {
    VIDEO("Video"),
    AUDIO("Audio")
}

enum class QualityOption(
    val id: String,
    val label: String,
    val badge: String,
    val mediaType: MediaType
) {
    VIDEO_360("360p", "360p", "Fast", MediaType.VIDEO),
    VIDEO_480("480p", "480p", "SD", MediaType.VIDEO),
    VIDEO_720("720p", "720p", "HD", MediaType.VIDEO),
    VIDEO_1080("1080p", "1080p", "Full HD", MediaType.VIDEO),
    VIDEO_BEST("best", "Best", "Max", MediaType.VIDEO),
    AUDIO_MP3("audio_mp3", "MP3", "192k", MediaType.AUDIO),
    AUDIO_M4A("audio_m4a", "M4A", "Fast", MediaType.AUDIO);

    companion object {
        fun forType(type: MediaType): List<QualityOption> =
            entries.filter { it.mediaType == type }
    }
}

enum class FileFilter(val label: String) {
    ALL("All"),
    VIDEO("Video"),
    MUSIC("Music")
}

enum class HomeCategory(val label: String, val query: String) {
    ALL("All", "trending bangla music video 2026"),
    SUBSCRIPTIONS("Subscriptions", "subscribed channels"),
    MUSIC("Music", "bangla song mix tahsan warfaze artcell"),
    MIXES("Mixes", "best acoustic rock music mix"),
    TRENDING("Trending", "trending bangladesh youtube"),
    PODCASTS("Podcasts", "bangla podcast interview")
}

data class YouTubeFeedVideo(
    val videoId: String,
    val title: String,
    val channel: String,
    val duration: String,
    val views: String,
    val thumbnailUrl: String,
    val isShort: Boolean = false
) {
    val watchUrl: String
        get() = if (isShort) "https://www.youtube.com/shorts/$videoId"
        else "https://www.youtube.com/watch?v=$videoId"
}

data class VideoPreview(
    val url: String,
    val title: String,
    val uploader: String,
    val durationSec: Int,
    val thumbnailUrl: String?,
    val platform: String
)

enum class DownloadStatus {
    DOWNLOADING,
    COMPLETED,
    FAILED
}

data class DownloadItem(
    val id: String,
    val title: String,
    val platform: String,
    val formatLabel: String,
    val isAudio: Boolean,
    val progress: Float = 0f,
    val statusText: String = "Starting...",
    val status: DownloadStatus = DownloadStatus.DOWNLOADING,
    val contentUri: Uri? = null,
    val filePath: String? = null,
    val fileSizeBytes: Long = 0L,
    val errorMessage: String? = null
)

data class LocalMediaItem(
    val id: Long,
    val title: String,
    val uri: Uri,
    val isAudio: Boolean,
    val sizeBytes: Long,
    val format: String,
    val dateLabel: String,
    val dateAddedSec: Long,
    val albumArtUri: Uri? = null
)

data class UserPlaylist(
    val id: String,
    val name: String,
    val itemUris: List<String> = emptyList()
)

data class YouTubeCommentItem(
    val id: String,
    val author: String,
    val avatarUrl: String,
    val publishedTime: String,
    val text: String,
    val likesCount: String = "",
    val replyCount: String = ""
)

data class YouTubeWatchDetails(
    val videoId: String,
    val title: String,
    val channelName: String,
    val channelHandle: String = "",
    val channelId: String = "",
    val channelAvatarUrl: String = "",
    val subscriberCountText: String = "",
    val isSubscribed: Boolean = false,
    val viewsText: String = "",
    val publishedTimeText: String = "",
    val likesText: String = "",
    val isLiked: Boolean = false,
    val isDisliked: Boolean = false,
    val description: String = "",
    val commentCountText: String = "",
    val commentsContinuation: String? = null,
    val createCommentParams: String? = null,
    val relatedVideos: List<YouTubeFeedVideo> = emptyList()
)
