package com.alif.downloader

import android.app.Application
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AlifDownloaderApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var isEngineReady: Boolean = false
        private set

    @Volatile
    var initError: String? = null
        private set

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            try {
                YoutubeDL.getInstance().init(this@AlifDownloaderApp)
                FFmpeg.getInstance().init(this@AlifDownloaderApp)
                isEngineReady = true
            } catch (e: Exception) {
                initError = e.message ?: "Failed to initialize download engine"
            }
        }
    }
}
