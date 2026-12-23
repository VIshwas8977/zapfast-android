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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by viewModel.state.collectAsState()
            ZapFastApp(
                state = state,
                onToggleTheme = viewModel::toggleTheme,
                onSearchChange = viewModel::updateSearch,
                onSelectChat = viewModel::selectChat,
                onLoadOlder = viewModel::loadOlderMessages,
                onSendText = viewModel::sendComposer,
                onTypingChange = viewModel::setTyping,
                onPickImage = { pickImageLauncher.launch(arrayOf("image/*")) },
                onPickDocument = { pickDocumentLauncher.launch(arrayOf("*/*")) },
                onReplyTo = viewModel::setReplyingTo,
                onEditMessage = viewModel::setEditing,
                onReact = viewModel::react,
                onDeleteMessage = viewModel::deleteMessage,
                onDownloadMedia = viewModel::downloadMedia,
                onRequestAvatar = viewModel::requestAvatar,
                onRequestPairCode = viewModel::requestPairCode,
                onRelink = viewModel::relink,
                onUnlink = viewModel::unlink,
                onDismissNotice = viewModel::dismissNotice,
            )
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Free decoded bitmaps aggressively on 3 GB RAM tablets under memory pressure.
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            LocalImageCache.clear()
        }
    }
}
