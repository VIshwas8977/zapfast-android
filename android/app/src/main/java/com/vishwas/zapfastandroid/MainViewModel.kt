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
import uniffi.zapfast_android_bindings.ChannelItem
import uniffi.zapfast_android_bindings.ChatItem
import uniffi.zapfast_android_bindings.CommunityItem
import uniffi.zapfast_android_bindings.LinkState
import uniffi.zapfast_android_bindings.MessageItem
import uniffi.zapfast_android_bindings.SharedMediaItem
import uniffi.zapfast_android_bindings.StatusItem
import uniffi.zapfast_android_bindings.StorageInfo
import uniffi.zapfast_android_bindings.ZapEvent
import uniffi.zapfast_android_bindings.ZapEventListener
import uniffi.zapfast_android_bindings.ZapFastBridge
import java.io.File

enum class RailTab {
    CHATS,
    UPDATES,
    COMMUNITIES,
    STARRED,
    ARCHIVED,
    SETTINGS,
}

enum class ChatFilterChip {
    ALL,
    UNREAD,
    GROUPS,
    PINNED,
}

data class AppSettings(
    val themeMode: String = "dark", // "system" | "dark" | "light"
    val fontChoice: String = "system", // "system" | "sans" | "serif" | "mono"
    val wallpaperPath: String? = null,
    val zoomPercent: Int = 100,
    val enterSends: Boolean = true,
    val autoDownloadPhotos: Boolean = true,
    val keepChatsArchived: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val showNotificationContent: Boolean = true,
    val limitRepeatNotifications: Boolean = false,
    val groupNotificationSounds: Boolean = true,
    val sendReadReceipts: Boolean = true,
    val showTyping: Boolean = true,
)

data class UiState(
    val linkState: LinkState = LinkState.Starting,
    val syncing: Boolean = false,
    val syncPercent: Int = 0,
    val settings: AppSettings = AppSettings(),
    val activeTab: RailTab = RailTab.CHATS,
    val filterChip: ChatFilterChip = ChatFilterChip.ALL,
    val showContactInfo: Boolean = false,
    val chats: List<ChatItem> = emptyList(),
    val archivedChats: List<ChatItem> = emptyList(),
    val starredMessages: List<MessageItem> = emptyList(),
    val communities: List<CommunityItem> = emptyList(),
    val channels: List<ChannelItem> = emptyList(),
    val statuses: List<StatusItem> = emptyList(),
    val recentReactions: List<String> = emptyList(),
    val sharedMedia: List<SharedMediaItem> = emptyList(),
    val blockedIds: List<String> = emptyList(),
    val storageInfo: StorageInfo? = null,
    val chatQuery: String = "",
    val selectedChatId: String? = null,
    val messages: List<MessageItem> = emptyList(),
    val hasMoreMessages: Boolean = false,
    val typingLabel: String? = null,
    val replyingTo: MessageItem? = null,
    val editingMessage: MessageItem? = null,
    val fullscreenImagePath: String? = null,
    val notice: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("zapfast_settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        UiState(
            settings = loadSettings(),
            recentReactions = loadRecentReactions(),
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var bridge: ZapFastBridge? = null
    private val avatarsRequested = HashSet<String>()

    init {
        startEngine()
    }

    private fun loadRecentReactions(): List<String> {
        val raw = prefs.getString("recent_reactions", "") ?: ""
        return raw.split(",").filter { it.isNotBlank() }
    }

    private fun saveRecentReaction(emoji: String) {
        val updated = (listOf(emoji) + _state.value.recentReactions.filter { it != emoji }).take(16)
        prefs.edit().putString("recent_reactions", updated.joinToString(",")).apply()
        _state.update { it.copy(recentReactions = updated) }
    }

    private fun loadSettings(): AppSettings = AppSettings(
        themeMode = prefs.getString("theme_mode", "dark") ?: "dark",
        fontChoice = prefs.getString("font_choice", "system") ?: "system",
        wallpaperPath = prefs.getString("wallpaper_path", null),
        zoomPercent = prefs.getInt("zoom_percent", 100),
        enterSends = prefs.getBoolean("enter_sends", true),
        autoDownloadPhotos = prefs.getBoolean("auto_download_photos", true),
        keepChatsArchived = prefs.getBoolean("keep_chats_archived", true),
        notificationsEnabled = prefs.getBoolean("notifications_enabled", true),
        showNotificationContent = prefs.getBoolean("show_notif_content", true),
        limitRepeatNotifications = prefs.getBoolean("limit_repeat_notif", false),
        groupNotificationSounds = prefs.getBoolean("group_notif_sounds", true),
        sendReadReceipts = prefs.getBoolean("send_read_receipts", true),
        showTyping = prefs.getBoolean("show_typing", true),
    )

    private fun persistSettings(s: AppSettings) {
        prefs.edit()
            .putString("theme_mode", s.themeMode)
            .putString("font_choice", s.fontChoice)
            .putString("wallpaper_path", s.wallpaperPath)
            .putInt("zoom_percent", s.zoomPercent)
            .putBoolean("enter_sends", s.enterSends)
            .putBoolean("auto_download_photos", s.autoDownloadPhotos)
            .putBoolean("keep_chats_archived", s.keepChatsArchived)
            .putBoolean("notifications_enabled", s.notificationsEnabled)
            .putBoolean("show_notif_content", s.showNotificationContent)
            .putBoolean("limit_repeat_notif", s.limitRepeatNotifications)
            .putBoolean("group_notif_sounds", s.groupNotificationSounds)
            .putBoolean("send_read_receipts", s.sendReadReceipts)
            .putBoolean("show_typing", s.showTyping)
            .apply()
    }

    private fun pushEngineSettings(s: AppSettings) {
        runCatching {
            bridge?.setAutoDownloadPhotos(s.autoDownloadPhotos)
            bridge?.setSendReadReceipts(s.sendReadReceipts)
            bridge?.setSendTyping(s.showTyping)
            bridge?.setKeepArchived(s.keepChatsArchived)
        }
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
            pushEngineSettings(_state.value.settings)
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
            }
            is ZapEvent.ArchivedChatsUpdated -> {
                _state.update { it.copy(archivedChats = event.chats) }
            }
            is ZapEvent.ChatUpdated -> {
                _state.update { cur ->
                    val list = cur.chats.toMutableList()
                    val idx = list.indexOfFirst { it.id == event.chat.id }
                    if (event.chat.archived) {
                        if (idx >= 0) list.removeAt(idx)
                    } else if (idx >= 0) {
                        list[idx] = event.chat
                    } else {
                        list.add(event.chat)
                    }
                    list.sortWith(
                        compareByDescending<ChatItem> { it.pinned }
                            .thenByDescending { it.pinnedAt }
                            .thenByDescending { it.lastActivity }
                    )
                    cur.copy(chats = list)
                }
            }
            is ZapEvent.MessagesLoaded -> {
                _state.update { cur ->
                    if (event.chatId != cur.selectedChatId) {
                        cur
                    } else if (event.prepend) {
                        val byId = LinkedHashMap<String, MessageItem>(cur.messages.size + event.messages.size)
                        event.messages.forEach { byId[it.id] = it }
                        cur.messages.forEach { byId[it.id] = it }
                        val merged = byId.values.sortedWith(compareBy<MessageItem> { it.timestamp }.thenBy { it.id })
                        cur.copy(
                            messages = merged,
                            hasMoreMessages = event.hasMore,
                            notice = if (cur.notice?.startsWith("Requesting older") == true) null else cur.notice,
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
            is ZapEvent.StarredUpdated -> {
                _state.update { it.copy(starredMessages = event.messages) }
            }
            is ZapEvent.CommunitiesUpdated -> {
                _state.update { it.copy(communities = event.communities) }
            }
            is ZapEvent.ChannelsUpdated -> {
                _state.update { it.copy(channels = event.channels) }
            }
            is ZapEvent.StatusesUpdated -> {
                _state.update { it.copy(statuses = event.statuses) }
            }
            is ZapEvent.ChatSharedUpdated -> {
                _state.update { cur ->
                    if (event.chatId == cur.selectedChatId) cur.copy(sharedMedia = event.items) else cur
                }
            }
            is ZapEvent.BlocklistUpdated -> {
                _state.update { it.copy(blockedIds = event.ids) }
            }
            is ZapEvent.StorageUpdated -> {
                _state.update { it.copy(storageInfo = event.info) }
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
                    cur.copy(
                        chats = cur.chats.map { if (it.id == event.chatId) it.copy(avatarPath = event.path) else it },
                        archivedChats = cur.archivedChats.map { if (it.id == event.chatId) it.copy(avatarPath = event.path) else it },
                        communities = cur.communities.map { c ->
                            val updatedParent = if (c.id == event.chatId) event.path else c.avatarPath
                            val updatedSubs = c.subgroups.map { sg ->
                                if (sg.id == event.chatId) sg.copy(avatarPath = event.path) else sg
                            }
                            c.copy(avatarPath = updatedParent, subgroups = updatedSubs)
                        },
                    )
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
                            },
                            sharedMedia = cur.sharedMedia.map { s ->
                                if (s.messageId == event.messageId) s.copy(mediaPath = event.path) else s
                            },
                        )
                    }
                }
            }
            is ZapEvent.Notice -> {
                _state.update { it.copy(notice = event.text) }
            }
        }
    }

    fun updateSettings(next: AppSettings) {
        persistSettings(next)
        _state.update { it.copy(settings = next) }
        pushEngineSettings(next)
    }

    fun toggleTheme() {
        val cur = _state.value.settings
        val nextMode = if (cur.themeMode == "light") "dark" else "light"
        updateSettings(cur.copy(themeMode = nextMode))
    }

    fun selectTab(tab: RailTab) {
        _state.update {
            it.copy(
                activeTab = tab,
                showContactInfo = false,
            )
        }
        when (tab) {
            RailTab.ARCHIVED -> runCatching { bridge?.loadArchivedChats() }
            RailTab.STARRED -> runCatching { bridge?.loadStarred() }
            RailTab.COMMUNITIES -> runCatching {
                bridge?.loadCommunities()
                bridge?.refreshCommunities()
            }
            RailTab.UPDATES -> runCatching {
                bridge?.loadStatuses()
                bridge?.loadChannels()
                bridge?.refreshChannels()
            }
            RailTab.SETTINGS -> runCatching { bridge?.loadStorageInfo() }
            RailTab.CHATS -> Unit
        }
    }

    fun setFilterChip(chip: ChatFilterChip) {
        _state.update { it.copy(filterChip = chip) }
    }

    fun setShowContactInfo(show: Boolean) {
        _state.update { it.copy(showContactInfo = show) }
    }

    fun loadContactDetails() {
        val chatId = _state.value.selectedChatId ?: return
        runCatching {
            bridge?.loadChatShared(chatId)
            bridge?.fetchFullAvatar(chatId)
            bridge?.fetchBlocklist()
        }
    }

    fun setFullscreenImage(path: String?) {
        _state.update { it.copy(fullscreenImagePath = path) }
    }

    fun dismissNotice() {
        _state.update { it.copy(notice = null) }
    }

    fun showNotice(text: String) {
        _state.update { it.copy(notice = text) }
    }

    fun updateSearch(query: String) {
        _state.update { it.copy(chatQuery = query) }
        runCatching { bridge?.loadChats(query) }
    }

    fun selectChat(chatId: String?) {
        _state.update {
            it.copy(
                selectedChatId = chatId,
                showContactInfo = false,
                sharedMedia = emptyList(),
                messages = emptyList(),
                hasMoreMessages = false,
                typingLabel = null,
                replyingTo = null,
                editingMessage = null,
                notice = if (it.notice?.startsWith("Requesting older") == true || it.notice?.startsWith("No older messages") == true) null else it.notice,
                activeTab = if (chatId != null && it.activeTab == RailTab.SETTINGS) RailTab.CHATS else it.activeTab,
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
        val oldestTs = cur.messages.firstOrNull()?.timestamp
        if (cur.hasMoreMessages && oldestTs != null) {
            runCatching { bridge?.loadMessages(chatId, oldestTs) }
        } else {
            runCatching { bridge?.fetchOlderFromPhone(chatId) }
        }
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

    fun openChannel(channel: ChannelItem) {
        _state.update {
            it.copy(
                selectedChatId = channel.id,
                showContactInfo = false,
                messages = emptyList(),
                hasMoreMessages = false,
                typingLabel = null,
                replyingTo = null,
                editingMessage = null,
            )
        }
        runCatching {
            bridge?.loadMessages(channel.id, null)
            bridge?.fetchChannelMessages(channel.id)
        }
    }

    fun react(messageId: String, emoji: String) {
        val chatId = _state.value.selectedChatId ?: return
        saveRecentReaction(emoji)
        runCatching { bridge?.sendReaction(chatId, messageId, emoji) }
    }

    fun toggleStar(item: MessageItem) {
        runCatching { bridge?.setStarred(item.chatId, item.id, !item.starred) }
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

    fun togglePin(chat: ChatItem) {
        runCatching { bridge?.setPinned(chat.id, !chat.pinned) }
    }

    fun toggleArchive(chat: ChatItem) {
        runCatching { bridge?.setArchived(chat.id, !chat.archived) }
    }

    fun toggleMute(chat: ChatItem) {
        runCatching { bridge?.setMuted(chat.id, !chat.muted) }
    }

    fun renameChat(chatId: String, newName: String) {
        runCatching { bridge?.renameChat(chatId, newName) }
    }

    fun loadBlocklist() {
        runCatching { bridge?.fetchBlocklist() }
    }

    fun setBlocked(chatId: String, blocked: Boolean) {
        runCatching { bridge?.setBlocked(chatId, blocked) }
    }

    fun leaveGroup(chatId: String) {
        runCatching { bridge?.leaveGroup(chatId) }
    }

    fun deleteChat(chatId: String) {
        _state.update {
            if (it.selectedChatId == chatId) {
                it.copy(selectedChatId = null, showContactInfo = false, messages = emptyList())
            } else {
                it
            }
        }
        runCatching { bridge?.deleteChat(chatId) }
    }

    fun exitAndDeleteGroup(chatId: String) {
        _state.update {
            if (it.selectedChatId == chatId) {
                it.copy(selectedChatId = null, showContactInfo = false, messages = emptyList())
            } else {
                it
            }
        }
        runCatching { bridge?.exitAndDeleteGroup(chatId) }
    }

    fun unfollowChannel(channelId: String) {
        _state.update {
            if (it.selectedChatId == channelId) {
                it.copy(selectedChatId = null, showContactInfo = false, messages = emptyList())
            } else {
                it
            }
        }
        runCatching { bridge?.unfollowChannel(channelId) }
    }

    fun deleteChannel(channelId: String) {
        _state.update {
            if (it.selectedChatId == channelId) {
                it.copy(selectedChatId = null, showContactInfo = false, messages = emptyList())
            } else {
                it
            }
        }
        runCatching { bridge?.deleteChannel(channelId) }
    }

    fun loadStorageInfo() {
        runCatching { bridge?.loadStorageInfo() }
    }

    fun clearCache() {
        runCatching { bridge?.clearCache() }
    }

    fun setWallpaperUri(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val outFile = File(ctx.filesDir, "wallpaper.jpg")
            try {
                ctx.contentResolver.openInputStream(uri)?.use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                }
                updateSettings(_state.value.settings.copy(wallpaperPath = outFile.absolutePath))
            } catch (_: Throwable) {
                _state.update { it.copy(notice = "Could not load wallpaper image") }
            }
        }
    }

    fun clearWallpaper() {
        val ctx = getApplication<Application>()
        runCatching { File(ctx.filesDir, "wallpaper.jpg").delete() }
        updateSettings(_state.value.settings.copy(wallpaperPath = null))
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
                archivedChats = emptyList(),
                selectedChatId = null,
                showContactInfo = false,
                activeTab = RailTab.CHATS,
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
