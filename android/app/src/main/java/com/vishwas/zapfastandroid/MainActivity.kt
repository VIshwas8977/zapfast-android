package com.vishwas.zapfastandroid

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.vishwas.zapfastandroid.ui.LocalImageCache
import com.vishwas.zapfastandroid.ui.ZapFastApp

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.sendPickedUri(uri, asImage = true)
        }
    }

    private val pickDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.sendPickedUri(uri, asImage = false)
        }
    }

    private val pickWallpaperLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.setWallpaperUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by viewModel.state.collectAsState()
            ZapFastApp(
                state = state,
                viewModel = viewModel,
                onPickImage = { pickImageLauncher.launch(arrayOf("image/*")) },
                onPickDocument = { pickDocumentLauncher.launch(arrayOf("*/*")) },
                onPickWallpaper = { pickWallpaperLauncher.launch(arrayOf("image/*")) },
            )
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            LocalImageCache.clear()
        }
    }
}
