package com.vishwas.zapfastandroid

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import uniffi.zapfast_android_bindings.ChatItem
import uniffi.zapfast_android_bindings.LinkState
import uniffi.zapfast_android_bindings.MessageItem
import uniffi.zapfast_android_bindings.ZapEvent
import uniffi.zapfast_android_bindings.ZapEventListener
import uniffi.zapfast_android_bindings.ZapFastBridge
import java.io.File

data class UiState(
    val linkState: LinkState = LinkState.Starting,
    val syncing: Boolean = false,
    val syncPercent: Int = 0,
    val darkTheme: Boolean = true,
    val chats: List<ChatItem> = emptyList(),
    val chatQuery: String = "",
    val selectedChatId: String? = null,
    val messages: List<MessageItem> = emptyList(),
    val hasMoreMessages: Boolean = false,
    val typingLabel: String? = null,
    val replyingTo: MessageItem? = null,
    val editingMessage: MessageItem? = null,
    val notice: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var bridge: ZapFastBridge? = null
    private val avatarsRequested = HashSet<String>()

    init {
        startEngine()
    }

    private fun startEngine() {
        val ctx = getApplication<Application>()
        val dataDir = File(ctx.filesDir, "zapfast").apply { mkdirs() }
        val cacheDir = File(ctx.cacheDir, "zapfast").apply { mkdirs() }

        val listener = object : ZapEventListener {
            override fun onEvent(event: ZapEvent) {
                handleEvent(event)
            }
        }

        try {
            bridge = ZapFastBridge(
                dataDir = dataDir.absolutePath,
                cacheDir = cacheDir.absolutePath,
                listener = listener,
            )
        } catch (t: Throwable) {
            _state.update {
                it.copy(linkState = LinkState.Failed(reason = t.message ?: "Failed to start Rust core"))
            }
        }
    }

    private fun handleEvent(event: ZapEvent) {
        when (event) {
            is ZapEvent.LinkChanged -> {
                if (event.state is LinkState.Connected) {
                    avatarsRequested.clear()
                }
                _state.update { cur ->
                    val clearNotice = event.state is LinkState.Connected || event.state is LinkState.Unlinked
                    cur.copy(
                        linkState = event.state,
                        notice = if (clearNotice) null else cur.notice,
                    )
                }
            }
            is ZapEvent.SyncProgress -> {
                _state.update { it.copy(syncing = event.syncing, syncPercent = event.percent.toInt()) }
            }
            is ZapEvent.ChatsUpdated -> {
                _state.update { cur ->
                    val clearDialNotice = event.chats.isNotEmpty() &&
                        cur.notice?.let {
                            it.startsWith("Resolving ") ||
                                it.startsWith("TLS handshake ") ||
                                it.startsWith("Opening WhatsApp") ||
                                it.startsWith("Connected to server")
                        } == true
                    cur.copy(
                        chats = event.chats,
                        notice = if (clearDialNotice) null else cur.notice,
                    )
                }
                event.chats.take(30).forEach { chat ->
                    if (chat.avatarPath == null && avatarsRequested.add(chat.id)) {
                        runCatching { bridge?.fetchAvatar(chat.id) }
                    }
                }
            }
            is ZapEvent.ChatUpdated -> {
                _state.update { cur ->
                    val list = cur.chats.toMutableList()
                    val idx = list.indexOfFirst { it.id == event.chat.id }
                    if (idx >= 0) {
                        list[idx] = event.chat
                    } else {
                        list.add(event.chat)
                    }
                    list.sortWith(compareByDescending<ChatItem> { it.pinned }.thenByDescending { it.lastActivity })
                    cur.copy(chats = list)
                }
                if (event.chat.avatarPath == null && avatarsRequested.add(event.chat.id)) {
                    runCatching { bridge?.fetchAvatar(event.chat.id) }
                }
            }
            is ZapEvent.MessagesLoaded -> {
                _state.update { cur ->
                    if (event.chatId != cur.selectedChatId) {
                        cur
                    } else if (event.prepend) {
                        val existingIds = cur.messages.mapTo(HashSet()) { it.id }
                        val older = event.messages.filter { it.id !in existingIds }
                        cur.copy(
                            messages = older + cur.messages,
                            hasMoreMessages = event.hasMore,
                        )
                    } else {
                        cur.copy(
                            messages = event.messages,
                            hasMoreMessages = event.hasMore,
                        )
                    }
                }
            }
            is ZapEvent.MessageChanged -> {
                _state.update { cur ->
                    if (event.item.chatId != cur.selectedChatId) {
                        cur
                    } else {
                        val list = cur.messages.toMutableList()
                        val idx = list.indexOfFirst { it.id == event.item.id }
                        if (idx >= 0) {
                            list[idx] = event.item
                        } else {
                            list.add(event.item)
                            list.sortBy { it.timestamp }
                        }
                        cur.copy(messages = list)
                    }
                }
            }
            is ZapEvent.TypingChanged -> {
                _state.update { cur ->
                    if (event.chatId != cur.selectedChatId) {
                        cur
                    } else {
                        val label = if (event.typing) {
                            event.senderName?.let { "$it is typing…" } ?: "typing…"
                        } else {
                            null
                        }
                        cur.copy(typingLabel = label)
                    }
                }
            }
            is ZapEvent.AvatarUpdated -> {
                _state.update { cur ->
                    val list = cur.chats.map { chat ->
                        if (chat.id == event.chatId) chat.copy(avatarPath = event.path) else chat
                    }
                    cur.copy(chats = list)
                }
            }
            is ZapEvent.MediaUpdated -> {
                _state.update { cur ->
                    if (event.chatId != cur.selectedChatId) {
                        cur
                    } else {
                        cur.copy(
                            messages = cur.messages.map { m ->
                                if (m.id == event.messageId) m.copy(mediaPath = event.path) else m
                            }
                        )
                    }
                }
            }
            is ZapEvent.Notice -> {
                _state.update { it.copy(notice = event.text) }
            }
        }
    }

    fun toggleTheme() {
        _state.update { it.copy(darkTheme = !it.darkTheme) }
    }

    fun dismissNotice() {
        _state.update { it.copy(notice = null) }
    }

    fun updateSearch(query: String) {
        _state.update { it.copy(chatQuery = query) }
        runCatching { bridge?.loadChats(query) }
    }

    fun selectChat(chatId: String?) {
        _state.update {
            it.copy(
                selectedChatId = chatId,
                messages = emptyList(),
                hasMoreMessages = false,
                typingLabel = null,
                replyingTo = null,
                editingMessage = null,
            )
        }
        if (chatId != null) {
            runCatching {
                bridge?.loadMessages(chatId, null)
                bridge?.markRead(chatId)
            }
        }
    }

    fun loadOlderMessages() {
        val cur = _state.value
        val chatId = cur.selectedChatId ?: return
        val oldestTs = cur.messages.firstOrNull()?.timestamp ?: return
        runCatching { bridge?.loadMessages(chatId, oldestTs) }
    }

    fun setReplyingTo(item: MessageItem?) {
        _state.update { it.copy(replyingTo = item, editingMessage = null) }
    }

    fun setEditing(item: MessageItem?) {
        _state.update { it.copy(editingMessage = item, replyingTo = null) }
    }

    fun sendComposer(text: String) {
        val cur = _state.value
        val chatId = cur.selectedChatId ?: return
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return

        val editing = cur.editingMessage
        if (editing != null) {
            runCatching { bridge?.editText(chatId, editing.id, trimmed) }
            _state.update { it.copy(editingMessage = null) }
            return
        }

        val replyId = cur.replyingTo?.id
        runCatching { bridge?.sendText(chatId, trimmed, replyId) }
        _state.update { it.copy(replyingTo = null) }
    }

    fun setTyping(typing: Boolean) {
        val chatId = _state.value.selectedChatId ?: return
        runCatching { bridge?.setTyping(chatId, typing) }
    }

    fun react(messageId: String, emoji: String) {
        val chatId = _state.value.selectedChatId ?: return
        runCatching { bridge?.sendReaction(chatId, messageId, emoji) }
    }

    fun deleteMessage(messageId: String) {
        val chatId = _state.value.selectedChatId ?: return
        runCatching { bridge?.deleteForEveryone(chatId, messageId) }
    }

    fun downloadMedia(messageId: String) {
        val chatId = _state.value.selectedChatId ?: return
        runCatching { bridge?.downloadMedia(chatId, messageId) }
    }

    fun requestAvatar(chatId: String) {
        if (avatarsRequested.add(chatId)) {
            runCatching { bridge?.fetchAvatar(chatId) }
        }
    }

    fun sendPickedUri(uri: Uri, asImage: Boolean) {
        val chatId = _state.value.selectedChatId ?: return
        val replyId = _state.value.replyingTo?.id
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val copied = copyUriToCache(ctx, uri)
            if (copied == null) {
                _state.update { it.copy(notice = "Could not read selected file") }
                return@launch
            }
            val (file, displayName) = copied
            runCatching {
                if (asImage) {
                    bridge?.sendImageFile(chatId, file.absolutePath, null, replyId)
                } else {
                    bridge?.sendDocumentFile(chatId, file.absolutePath, displayName, null, replyId)
                }
            }.onFailure { err ->
                _state.update { it.copy(notice = err.message ?: "Failed to send attachment") }
            }
            _state.update { it.copy(replyingTo = null) }
        }
    }

    fun requestPairCode(phone: String) {
        runCatching { bridge?.requestPairCode(phone) }
            .onFailure { err ->
                _state.update { it.copy(notice = err.message ?: "Invalid phone number") }
            }
    }

    fun relink() {
        runCatching { bridge?.relink() }
    }

    fun unlink() {
        avatarsRequested.clear()
        _state.update {
            it.copy(
                chats = emptyList(),
                selectedChatId = null,
                messages = emptyList(),
            )
        }
        runCatching { bridge?.unlink() }
    }

    override fun onCleared() {
        super.onCleared()
        runCatching { bridge?.shutdown() }
        bridge = null
    }

    private fun copyUriToCache(context: Context, uri: Uri): Pair<File, String>? {
        val name = queryFileName(context, uri) ?: "attachment_${System.currentTimeMillis()}"
        val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val outDir = File(context.cacheDir, "outgoing").apply { mkdirs() }
        val outFile = File(outDir, "${System.currentTimeMillis()}_$safeName")
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
            outFile to name
        } catch (_: Throwable) {
            null
        }
    }

    private fun queryFileName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Throwable) {
            null
        }
    }
}
