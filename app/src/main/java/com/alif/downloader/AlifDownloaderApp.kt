package com.alif.downloader

import android.app.Application
import com.alif.downloader.worker.SubscriptionNotifierWorker

class AlifDownloaderApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SubscriptionNotifierWorker.schedule(this)
    }
}
