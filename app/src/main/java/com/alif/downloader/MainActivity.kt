package com.alif.downloader

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.alif.downloader.ui.MainScreen
import com.alif.downloader.ui.MainViewModel
import com.alif.downloader.ui.theme.AlifsDownloaderTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleShareIntent(intent)
        setContent {
            AlifsDownloaderTheme {
                MainScreen(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            val urlRegex = Regex("""https?://\S+""")
            val extractedUrl = urlRegex.find(sharedText)?.value ?: sharedText.trim()
            if (extractedUrl.isNotBlank()) {
                viewModel.setUrl(extractedUrl, autoOpenSheet = true)
            }
        }
    }
}
