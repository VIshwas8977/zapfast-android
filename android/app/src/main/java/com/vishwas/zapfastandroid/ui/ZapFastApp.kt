package com.vishwas.zapfastandroid.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.vishwas.zapfastandroid.ChatFilterChip
import com.vishwas.zapfastandroid.MainViewModel
import com.vishwas.zapfastandroid.RailTab
import com.vishwas.zapfastandroid.UiState
import uniffi.zapfast_android_bindings.ChatItem
import uniffi.zapfast_android_bindings.DeliveryStatus
import uniffi.zapfast_android_bindings.LinkState
import uniffi.zapfast_android_bindings.MessageItem
import uniffi.zapfast_android_bindings.MessageKind
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ZapFastApp(
    state: UiState,
    viewModel: MainViewModel,
    onPickImage: () -> Unit,
    onPickDocument: () -> Unit,
    onPickWallpaper: () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (state.settings.themeMode) {
        "light" -> false
        "dark" -> true
        else -> systemDark
    }
    val palette = if (useDark) ZapDarkPalette else ZapLightPalette
    val baseDensity = LocalDensity.current
    val zoomScale = (state.settings.zoomPercent.coerceIn(80, 140)) / 100f
    val scaledDensity = remember(baseDensity, zoomScale) {
        Density(density = baseDensity.density, fontScale = baseDensity.fontScale * zoomScale)
    }

    CompositionLocalProvider(
        LocalZapPalette provides palette,
        LocalDensity provides scaledDensity,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.window)
                .systemBarsPadding()
                .imePadding(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                val isLinked = state.linkState is LinkState.Connected ||
                    state.chats.isNotEmpty() ||
                    state.archivedChats.isNotEmpty()

                if (!isLinked) {
                    LinkingScreen(
                        linkState = state.linkState,
                        statusDetail = state.notice,
                        onRequestPairCode = viewModel::requestPairCode,
                        onRelink = viewModel::relink,
                        onToggleTheme = viewModel::toggleTheme,
                    )
                } else if (state.activeTab == RailTab.SETTINGS) {
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        NavigationRailPane(
                            activeTab = state.activeTab,
                            archivedCount = state.archivedChats.size,
                            onSelectTab = viewModel::selectTab,
                        )
                        SettingsScreen(
                            settings = state.settings,
                            storageInfo = state.storageInfo,
                            blockedIds = state.blockedIds,
                            channels = state.channels,
                            onBack = { viewModel.selectTab(RailTab.CHATS) },
                            onUpdateSettings = viewModel::updateSettings,
                            onPickWallpaper = onPickWallpaper,
                            onClearWallpaper = viewModel::clearWallpaper,
                            onLoadStorage = viewModel::loadStorageInfo,
                            onClearCache = viewModel::clearCache,
                            onLoadBlocklist = viewModel::loadBlocklist,
                            onUnblock = { viewModel.setBlocked(it, false) },
                            onDeleteChannel = viewModel::deleteChannel,
                            onUnlink = viewModel::unlink,
                        )
                    }
                } else {
                    BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        val isTabletSplit = maxWidth >= 600.dp
                        val selectedChat = state.chats.firstOrNull { it.id == state.selectedChatId }
                            ?: state.archivedChats.firstOrNull { it.id == state.selectedChatId }
                            ?: state.channels.firstOrNull { it.id == state.selectedChatId }?.let { ch ->
                                ChatItem(
                                    id = ch.id,
                                    name = ch.name,
                                    isGroup = false,
                                    lastActivity = 0L,
                                    unread = 0L,
                                    archived = false,
                                    pinned = false,
                                    pinnedAt = 0L,
                                    muted = ch.muted,
                                    lastPreview = ch.description.orEmpty(),
                                    lastFromMe = false,
                                    lastStatus = DeliveryStatus.SENT,
                                    avatarPath = ch.avatarPath,
                                )
                            }

                        if (isTabletSplit) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                NavigationRailPane(
                                    activeTab = state.activeTab,
                                    archivedCount = state.archivedChats.size,
                                    onSelectTab = viewModel::selectTab,
                                )
                                SidebarPane(
                                    state = state,
                                    viewModel = viewModel,
                                    modifier = Modifier.width(310.dp).fillMaxHeight(),
                                )
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .fillMaxHeight()
                                        .background(palette.outline),
                                )
                                if (selectedChat != null && state.showContactInfo) {
                                    ContactInfoScreen(
                                        chat = selectedChat,
                                        sharedMedia = state.sharedMedia,
                                        isBlocked = state.blockedIds.contains(selectedChat.id),
                                        onClose = { viewModel.setShowContactInfo(false) },
                                        onLoadDetails = viewModel::loadContactDetails,
                                        onRename = { viewModel.renameChat(selectedChat.id, it) },
                                        onToggleMute = { viewModel.toggleMute(selectedChat) },
                                        onTogglePin = { viewModel.togglePin(selectedChat) },
                                        onToggleArchive = { viewModel.toggleArchive(selectedChat) },
                                        onToggleBlock = {
                                            val blocked = state.blockedIds.contains(selectedChat.id)
                                            viewModel.setBlocked(selectedChat.id, !blocked)
                                        },
                                        onLeaveGroup = { viewModel.leaveGroup(selectedChat.id) },
                                        onDeleteChat = { viewModel.deleteChat(selectedChat.id) },
                                        onExitAndDeleteGroup = { viewModel.exitAndDeleteGroup(selectedChat.id) },
                                        onUnfollowChannel = { viewModel.unfollowChannel(selectedChat.id) },
                                        onDeleteChannel = { viewModel.deleteChannel(selectedChat.id) },
                                        onOpenImage = viewModel::setFullscreenImage,
                                        onDownloadMedia = viewModel::downloadMedia,
                                        onCopiedNotice = { viewModel.showNotice("Number copied") },
                                    )
                                } else if (selectedChat != null) {
                                    ConversationPane(
                                        chat = selectedChat,
                                        state = state,
                                        showBack = false,
                                        onBack = { viewModel.selectChat(null) },
                                        onOpenInfo = { viewModel.setShowContactInfo(true) },
                                        onLoadOlder = viewModel::loadOlderMessages,
                                        onSendText = viewModel::sendComposer,
                                        onTypingChange = viewModel::setTyping,
                                        onPickImage = onPickImage,
                                        onPickDocument = onPickDocument,
                                        onReplyTo = viewModel::setReplyingTo,
                                        onEditMessage = viewModel::setEditing,
                                        onReact = viewModel::react,
                                        onToggleStar = viewModel::toggleStar,
                                        onDeleteMessage = viewModel::deleteMessage,
                                        onDownloadMedia = viewModel::downloadMedia,
                                        onOpenImage = viewModel::setFullscreenImage,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                    )
                                } else {
                                    EmptyConversationPane(modifier = Modifier.weight(1f).fillMaxHeight())
                                }
                            }
                        } else if (selectedChat != null && state.showContactInfo) {
                            ContactInfoScreen(
                                chat = selectedChat,
                                sharedMedia = state.sharedMedia,
                                isBlocked = state.blockedIds.contains(selectedChat.id),
                                onClose = { viewModel.setShowContactInfo(false) },
                                onLoadDetails = viewModel::loadContactDetails,
                                onRename = { viewModel.renameChat(selectedChat.id, it) },
                                onToggleMute = { viewModel.toggleMute(selectedChat) },
                                onTogglePin = { viewModel.togglePin(selectedChat) },
                                onToggleArchive = { viewModel.toggleArchive(selectedChat) },
                                onToggleBlock = {
                                    val blocked = state.blockedIds.contains(selectedChat.id)
                                    viewModel.setBlocked(selectedChat.id, !blocked)
                                },
                                onLeaveGroup = { viewModel.leaveGroup(selectedChat.id) },
                                onDeleteChat = { viewModel.deleteChat(selectedChat.id) },
                                onExitAndDeleteGroup = { viewModel.exitAndDeleteGroup(selectedChat.id) },
                                onUnfollowChannel = { viewModel.unfollowChannel(selectedChat.id) },
                                onDeleteChannel = { viewModel.deleteChannel(selectedChat.id) },
                                onOpenImage = viewModel::setFullscreenImage,
                                onDownloadMedia = viewModel::downloadMedia,
                                onCopiedNotice = { viewModel.showNotice("Number copied") },
                            )
                        } else if (selectedChat != null) {
                            ConversationPane(
                                chat = selectedChat,
                                state = state,
                                showBack = true,
                                onBack = { viewModel.selectChat(null) },
                                onOpenInfo = { viewModel.setShowContactInfo(true) },
                                onLoadOlder = viewModel::loadOlderMessages,
                                onSendText = viewModel::sendComposer,
                                onTypingChange = viewModel::setTyping,
                                onPickImage = onPickImage,
                                onPickDocument = onPickDocument,
                                onReplyTo = viewModel::setReplyingTo,
                                onEditMessage = viewModel::setEditing,
                                onReact = viewModel::react,
                                onToggleStar = viewModel::toggleStar,
                                onDeleteMessage = viewModel::deleteMessage,
                                onDownloadMedia = viewModel::downloadMedia,
                                onOpenImage = viewModel::setFullscreenImage,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Row(modifier = Modifier.fillMaxSize()) {
                                NavigationRailPane(
                                    activeTab = state.activeTab,
                                    archivedCount = state.archivedChats.size,
                                    onSelectTab = viewModel::selectTab,
                                )
                                SidebarPane(
                                    state = state,
                                    viewModel = viewModel,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                            }
                        }
                    }
                }

                val notice = state.notice
                if (notice != null && isLinked) {
                    LaunchedEffect(notice) {
                        kotlinx.coroutines.delay(3500L)
                        viewModel.dismissNotice()
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.surface)
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(notice, color = palette.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = viewModel::dismissNotice) {
                            Text("OK", color = palette.accent)
                        }
                    }
                }
            }

            // Fullscreen photo viewer overlay
            val fullPath = state.fullscreenImagePath
            if (fullPath != null) {
                Dialog(
                    onDismissRequest = { viewModel.setFullscreenImage(null) },
                    properties = DialogProperties(usePlatformDefaultWidth = false),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                            .clickable { viewModel.setFullscreenImage(null) },
                        contentAlignment = Alignment.Center,
                    ) {
                        val bmp = remember(fullPath) { LocalImageCache.load(fullPath, 1280) }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp,
                                contentDescription = "Fullscreen photo",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        IconButton(
                            onClick = { viewModel.setFullscreenImage(null) },
                            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NavigationRailPane(
    activeTab: RailTab,
    archivedCount: Int,
    onSelectTab: (RailTab) -> Unit,
) {
    val palette = LocalZapPalette.current
    val railColor = if (palette.dark) Color(0xFF0D161B) else Color(0xFFECEEF0)

    Column(
        modifier = Modifier
            .width(86.dp)
            .fillMaxHeight()
            .background(railColor)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            RailButton(Icons.AutoMirrored.Filled.Chat, "Chats", activeTab == RailTab.CHATS) {
                onSelectTab(RailTab.CHATS)
            }
            RailButton(Icons.Filled.DataUsage, "Updates", activeTab == RailTab.UPDATES) {
                onSelectTab(RailTab.UPDATES)
            }
            RailButton(Icons.Filled.Groups, "Groups", activeTab == RailTab.COMMUNITIES) {
                onSelectTab(RailTab.COMMUNITIES)
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            RailButton(Icons.Filled.Star, "Starred", activeTab == RailTab.STARRED) {
                onSelectTab(RailTab.STARRED)
            }
            RailButton(
                icon = Icons.Filled.Archive,
                label = if (archivedCount > 0) "Arch ($archivedCount)" else "Archive",
                selected = activeTab == RailTab.ARCHIVED,
            ) {
                onSelectTab(RailTab.ARCHIVED)
            }
            RailButton(Icons.Filled.Settings, "Settings", activeTab == RailTab.SETTINGS) {
                onSelectTab(RailTab.SETTINGS)
            }
        }
    }
}

@Composable
private fun RailButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalZapPalette.current
    Column(
        modifier = Modifier
            .width(72.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) palette.accent.copy(alpha = 0.22f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) palette.accent else palette.secondary,
            modifier = Modifier.size(30.dp),
        )
        Text(
            text = label,
            color = if (selected) palette.accent else palette.secondary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
private fun SidebarPane(
    state: UiState,
    viewModel: MainViewModel,
    modifier: Modifier = Modifier,
) {
    when (state.activeTab) {
        RailTab.CHATS -> ChatListPane(
            state = state,
            chats = filteredChats(state.chats, state.filterChip),
            title = "ZapFast",
            showFilters = true,
            onToggleTheme = viewModel::toggleTheme,
            onOpenSettings = { viewModel.selectTab(RailTab.SETTINGS) },
            onSearchChange = viewModel::updateSearch,
            onFilterChange = viewModel::setFilterChip,
            onSelectChat = { viewModel.selectChat(it) },
            onRequestAvatar = viewModel::requestAvatar,
            onUnlink = viewModel::unlink,
            modifier = modifier,
        )
        RailTab.ARCHIVED -> ChatListPane(
            state = state,
            chats = state.archivedChats,
            title = "Archived",
            showFilters = false,
            onToggleTheme = viewModel::toggleTheme,
            onOpenSettings = { viewModel.selectTab(RailTab.SETTINGS) },
            onSearchChange = viewModel::updateSearch,
            onFilterChange = viewModel::setFilterChip,
            onSelectChat = { viewModel.selectChat(it) },
            onRequestAvatar = viewModel::requestAvatar,
            onUnlink = viewModel::unlink,
            modifier = modifier,
        )
        RailTab.COMMUNITIES -> CommunitiesPane(
            state = state,
            onOpenSubgroup = { viewModel.selectChat(it) },
            onRequestAvatar = viewModel::requestAvatar,
            modifier = modifier,
        )
        RailTab.UPDATES -> UpdatesPane(
            state = state,
            onOpenChannel = viewModel::openChannel,
            modifier = modifier,
        )
        RailTab.STARRED -> StarredPane(
            state = state,
            onOpenChat = { viewModel.selectChat(it) },
            modifier = modifier,
        )
        RailTab.SETTINGS -> Unit
    }
}

private fun filteredChats(chats: List<ChatItem>, chip: ChatFilterChip): List<ChatItem> = when (chip) {
    ChatFilterChip.ALL -> chats
    ChatFilterChip.UNREAD -> chats.filter { it.unread > 0 }
    ChatFilterChip.GROUPS -> chats.filter { it.isGroup }
    ChatFilterChip.PINNED -> chats.filter { it.pinned }
}

@Composable
private fun ChatListPane(
    state: UiState,
    chats: List<ChatItem>,
    title: String,
    showFilters: Boolean,
    onToggleTheme: () -> Unit,
    onOpenSettings: () -> Unit,
    onSearchChange: (String) -> Unit,
    onFilterChange: (ChatFilterChip) -> Unit,
    onSelectChat: (String) -> Unit,
    onRequestAvatar: (String) -> Unit,
    onUnlink: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalZapPalette.current
    var menuOpen by remember { mutableStateOf(false) }

    Column(modifier = modifier.background(palette.panel)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(title, color = palette.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                val statusLabel = when (val s = state.linkState) {
                    is LinkState.Connected -> "Connected"
                    is LinkState.Disconnected -> "Reconnecting (${s.reason})"
                    is LinkState.Connecting -> "Connecting…"
                    else -> "Offline cache"
                }
                Text(statusLabel, color = palette.secondary, fontSize = 11.sp)
            }
            Row {
                IconButton(onClick = onToggleTheme) {
                    Icon(
                        imageVector = if (palette.dark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                        contentDescription = "Toggle theme",
                        tint = palette.secondary,
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Menu", tint = palette.secondary)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Settings") },
                            onClick = {
                                menuOpen = false
                                onOpenSettings()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Unlink device") },
                            onClick = {
                                menuOpen = false
                                onUnlink()
                            },
                        )
                    }
                }
            }
        }

        if (state.syncing) {
            LinearProgressIndicator(
                progress = { (state.syncPercent.coerceIn(0, 100)) / 100f },
                color = palette.accent,
                trackColor = palette.surface,
                modifier = Modifier.fillMaxWidth().height(3.dp),
            )
        }

        OutlinedTextField(
            value = state.chatQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Search chats", color = palette.secondary, fontSize = 14.sp) },
            leadingIcon = {
                Icon(Icons.Filled.Search, contentDescription = null, tint = palette.secondary, modifier = Modifier.size(18.dp))
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = palette.surface,
                unfocusedContainerColor = palette.surface,
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
                focusedTextColor = palette.text,
                unfocusedTextColor = palette.text,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
        )

        if (showFilters) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val chips = listOf(
                    ChatFilterChip.ALL to "All",
                    ChatFilterChip.UNREAD to "Unread",
                    ChatFilterChip.PINNED to "Pinned",
                    ChatFilterChip.GROUPS to "Groups",
                )
                items(chips) { (chip, label) ->
                    val selected = state.filterChip == chip
                    Surface(
                        color = if (selected) palette.accent.copy(alpha = 0.22f) else palette.surface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.clickable { onFilterChange(chip) },
                    ) {
                        Text(
                            text = label,
                            color = if (selected) palette.accent else palette.secondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }

        if (chats.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("No chats here", color = palette.secondary, fontSize = 13.sp)
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                items(items = chats, key = { it.id }, contentType = { "chat" }) { chat ->
                    LaunchedEffect(chat.id, chat.avatarPath) {
                        if (chat.avatarPath == null) onRequestAvatar(chat.id)
                    }
                    ChatRow(
                        chat = chat,
                        selected = chat.id == state.selectedChatId,
                        onClick = { onSelectChat(chat.id) },
                    )
                    HorizontalDivider(color = palette.outline, thickness = 0.5.dp, modifier = Modifier.padding(start = 72.dp))
                }
            }
        }
    }
}

@Composable
private fun CommunitiesPane(
    state: UiState,
    onOpenSubgroup: (String) -> Unit,
    onRequestAvatar: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalZapPalette.current
    Column(modifier = modifier.background(palette.panel)) {
        Text(
            text = "Communities",
            color = palette.text,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        )
        HorizontalDivider(color = palette.outline, thickness = 0.5.dp)
        if (state.communities.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("No communities synced yet", color = palette.secondary, fontSize = 13.sp)
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                items(state.communities, key = { it.id }) { community ->
                    LaunchedEffect(community.id, community.avatarPath) {
                        if (community.avatarPath == null) onRequestAvatar(community.id)
                    }
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AvatarCircle(name = community.name, path = community.avatarPath, size = 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(community.name, color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.height(6.dp))
                        community.subgroups.forEach { sg ->
                            LaunchedEffect(sg.id, sg.avatarPath) {
                                if (sg.avatarPath == null) onRequestAvatar(sg.id)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenSubgroup(sg.id) }
                                    .padding(vertical = 7.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AvatarCircle(name = sg.name, path = sg.avatarPath, size = 36.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(sg.name, color = palette.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    HorizontalDivider(color = palette.outline, thickness = 0.5.dp)
                }
            }
        }
    }
}

@Composable
private fun UpdatesPane(
    state: UiState,
    onOpenChannel: (uniffi.zapfast_android_bindings.ChannelItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalZapPalette.current
    Column(modifier = modifier.background(palette.panel)) {
        Text(
            text = "Updates",
            color = palette.text,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        )
        HorizontalDivider(color = palette.outline, thickness = 0.5.dp)
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // Status section
            item(key = "__hdr_status__") {
                Text(
                    text = "Status",
                    color = palette.secondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
            if (state.statuses.isEmpty()) {
                item(key = "__no_status__") {
                    Text(
                        text = "No recent status updates (24h)",
                        color = palette.secondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            } else {
                items(state.statuses, key = { "st:${it.id}" }) { status ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val senderAvatar = state.chats.firstOrNull { it.id == status.senderId }?.avatarPath
                        AvatarCircle(name = status.senderName, path = senderAvatar, size = 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(status.senderName, color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = status.body.ifEmpty { status.kind.name.lowercase() },
                                color = palette.secondary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(formatTime(status.timestamp), color = palette.secondary, fontSize = 11.sp)
                        }
                    }
                }
            }

            // Channels section matching WhatsApp Updates tab
            item(key = "__hdr_channels__") {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = palette.outline, thickness = 0.5.dp)
                Text(
                    text = "Channels",
                    color = palette.text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                )
            }
            if (state.channels.isEmpty()) {
                item(key = "__no_channels__") {
                    Text(
                        text = "No followed channels synced yet",
                        color = palette.secondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            } else {
                items(state.channels, key = { "ch:${it.id}" }) { channel ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (state.selectedChatId == channel.id) palette.surface else Color.Transparent)
                            .clickable { onOpenChannel(channel) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AvatarCircle(name = channel.name, path = channel.avatarPath, size = 46.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = channel.name,
                                color = palette.text,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subText = if (channel.subscriberCount > 0uL) {
                                "${channel.subscriberCount} followers"
                            } else {
                                channel.description ?: "Channel"
                            }
                            Text(subText, color = palette.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    HorizontalDivider(color = palette.outline, thickness = 0.5.dp, modifier = Modifier.padding(start = 72.dp))
                }
            }
        }
    }
}

@Composable
private fun StarredPane(
    state: UiState,
    onOpenChat: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalZapPalette.current
    Column(modifier = modifier.background(palette.panel)) {
        Text(
            text = "Starred",
            color = palette.text,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        )
        HorizontalDivider(color = palette.outline, thickness = 0.5.dp)
        if (state.starredMessages.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Long-press a message to star it", color = palette.secondary, fontSize = 13.sp)
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                items(state.starredMessages, key = { "${it.chatId}:${it.id}" }) { msg ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenChat(msg.chatId) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Text(msg.senderName ?: "You", color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = msg.body.ifEmpty { msg.kind.name.lowercase() },
                            color = palette.text,
                            fontSize = 14.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(formatTime(msg.timestamp), color = palette.secondary, fontSize = 11.sp)
                    }
                    HorizontalDivider(color = palette.outline, thickness = 0.5.dp)
                }
            }
        }
    }
}

@Composable
private fun ChatRow(
    chat: ChatItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalZapPalette.current
    val bg = if (selected) palette.surface else Color.Transparent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AvatarCircle(name = chat.name, path = chat.avatarPath, size = 48.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = chat.name,
                    color = palette.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (chat.lastActivity > 0) {
                    Text(
                        text = formatTime(chat.lastActivity),
                        color = if (chat.unread > 0) palette.accent else palette.secondary,
                        fontSize = 11.sp,
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (chat.lastFromMe) {
                        DeliveryTicks(
                            status = chat.lastStatus,
                            size = 11.dp,
                        )
                    }
                    Text(
                        text = chat.lastPreview,
                        color = palette.secondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (chat.muted) {
                        Icon(Icons.Filled.NotificationsOff, contentDescription = "Muted", tint = palette.secondary, modifier = Modifier.size(14.dp))
                    }
                    if (chat.pinned) {
                        Icon(Icons.Filled.PushPin, contentDescription = "Pinned", tint = palette.accent, modifier = Modifier.size(14.dp))
                    }
                    if (chat.unread > 0) {
                        Box(
                            modifier = Modifier
                                .background(palette.accent, CircleShape)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = chat.unread.toString(),
                                color = palette.onAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyConversationPane(modifier: Modifier = Modifier) {
    val palette = LocalZapPalette.current
    Box(
        modifier = modifier.background(palette.chat),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
            Text("ZapFast Android", color = palette.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text("Select a chat to start messaging", color = palette.secondary, fontSize = 14.sp)
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Native Rust core · Inspired by crmne/zapfast",
                color = palette.secondary.copy(alpha = 0.7f),
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun ConversationPane(
    chat: ChatItem,
    state: UiState,
    showBack: Boolean,
    onBack: () -> Unit,
    onOpenInfo: () -> Unit,
    onLoadOlder: () -> Unit,
    onSendText: (String) -> Unit,
    onTypingChange: (Boolean) -> Unit,
    onPickImage: () -> Unit,
    onPickDocument: () -> Unit,
    onReplyTo: (MessageItem?) -> Unit,
    onEditMessage: (MessageItem?) -> Unit,
    onReact: (String, String) -> Unit,
    onToggleStar: (MessageItem) -> Unit,
    onDeleteMessage: (String) -> Unit,
    onDownloadMedia: (String) -> Unit,
    onOpenImage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalZapPalette.current
    var draft by remember(chat.id) { mutableStateOf("") }
    val listState = rememberLazyListState()
    val wallpaperBmp = remember(state.settings.wallpaperPath) {
        LocalImageCache.load(state.settings.wallpaperPath, 960)
    }

    LaunchedEffect(state.editingMessage?.id) {
        state.editingMessage?.let { draft = it.body }
    }

    LaunchedEffect(state.messages.lastOrNull()?.id) {
        if (state.messages.isNotEmpty()) {
            listState.scrollToItem(state.messages.lastIndex + if (!chat.id.endsWith("@newsletter")) 1 else 0)
        }
    }

    Column(modifier = modifier.background(palette.chat)) {
        // Clickable header opens Contact / Group Info!
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.panel)
                .clickable(onClick = onOpenInfo)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBack) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = palette.text)
                }
            } else {
                Spacer(Modifier.width(8.dp))
            }
            AvatarCircle(name = chat.name, path = chat.avatarPath, size = 38.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = chat.name,
                    color = palette.text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = state.typingLabel ?: if (chat.isGroup) "Tap for group info" else "Tap for contact info"
                Text(
                    text = subtitle,
                    color = if (state.typingLabel != null) palette.accent else palette.secondary,
                    fontSize = 11.sp,
                )
            }
        }
        HorizontalDivider(color = palette.outline, thickness = 0.5.dp)

        // Messages list with optional wallpaper
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (wallpaperBmp != null) {
                Image(
                    bitmap = wallpaperBmp,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (palette.dark) 0.45f else 0.15f)))
            }
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (!chat.id.endsWith("@newsletter")) {
                    item(key = "__load_more__", contentType = "loader") {
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                            Surface(
                                color = palette.surface,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.clickable(onClick = onLoadOlder),
                            ) {
                                Text(
                                    text = "Load older messages",
                                    color = palette.accent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }
                items(
                    items = state.messages,
                    key = { it.id },
                    contentType = { it.kind },
                ) { msg ->
                    MessageBubble(
                        message = msg,
                        isGroup = chat.isGroup,
                        recentEmojis = state.recentReactions,
                        onReply = { onReplyTo(msg) },
                        onEdit = { onEditMessage(msg) },
                        onReact = { emoji -> onReact(msg.id, emoji) },
                        onToggleStar = { onToggleStar(msg) },
                        onDelete = { onDeleteMessage(msg.id) },
                        onDownload = { onDownloadMedia(msg.id) },
                        onOpenImage = onOpenImage,
                    )
                }
            }
        }

        val activeQuote = state.replyingTo
        val activeEdit = state.editingMessage
        if (activeQuote != null || activeEdit != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.panel)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (activeEdit != null) "Editing message" else "Replying to ${activeQuote?.senderName ?: "message"}",
                        color = palette.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = (activeEdit?.body ?: activeQuote?.body).orEmpty(),
                        color = palette.secondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = {
                    onReplyTo(null)
                    onEditMessage(null)
                    if (activeEdit != null) draft = ""
                }) {
                    Icon(Icons.Filled.Close, contentDescription = "Cancel", tint = palette.secondary, modifier = Modifier.size(18.dp))
                }
            }
        }

        val isChannel = chat.id.endsWith("@newsletter")
        if (isChannel) {
            Surface(color = palette.panel, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Read-only channel updates",
                    color = palette.secondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 14.dp, horizontal = 16.dp),
                )
            }
        } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.panel)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onPickImage) {
                Icon(Icons.Filled.Image, contentDescription = "Send photo", tint = palette.secondary)
            }
            IconButton(onClick = onPickDocument) {
                Icon(Icons.Filled.AttachFile, contentDescription = "Send document", tint = palette.secondary)
            }
            OutlinedTextField(
                value = draft,
                onValueChange = {
                    val wasEmpty = draft.isEmpty()
                    draft = it
                    if (wasEmpty && it.isNotEmpty()) onTypingChange(true)
                    else if (!wasEmpty && it.isEmpty()) onTypingChange(false)
                },
                placeholder = { Text("Message", color = palette.secondary, fontSize = 15.sp) },
                maxLines = 4,
                shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = palette.surface,
                    unfocusedContainerColor = palette.surface,
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = palette.text,
                    unfocusedTextColor = palette.text,
                ),
                modifier = Modifier
                    .weight(1f)
                    .onPreviewKeyEvent { keyEvent ->
                        if (state.settings.enterSends &&
                            keyEvent.type == KeyEventType.KeyDown &&
                            keyEvent.key == Key.Enter &&
                            !keyEvent.isShiftPressed
                        ) {
                            if (draft.isNotBlank()) {
                                onSendText(draft)
                                draft = ""
                                onTypingChange(false)
                            }
                            true
                        } else {
                            false
                        }
                    },
            )
            Spacer(Modifier.width(4.dp))
            IconButton(
                onClick = {
                    if (draft.isNotBlank()) {
                        onSendText(draft)
                        draft = ""
                        onTypingChange(false)
                    }
                },
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = palette.accent)
            }
        }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: MessageItem,
    isGroup: Boolean,
    recentEmojis: List<String>,
    onReply: () -> Unit,
    onEdit: () -> Unit,
    onReact: (String) -> Unit,
    onToggleStar: () -> Unit,
    onDelete: () -> Unit,
    onDownload: () -> Unit,
    onOpenImage: (String) -> Unit,
) {
    val palette = LocalZapPalette.current
    val clipboard = LocalClipboardManager.current
    var showActionSheet by remember { mutableStateOf(false) }
    var showFullPicker by remember { mutableStateOf(false) }
    val alignment = if (message.fromMe) Alignment.End else Alignment.Start
    val bubbleColor = if (message.fromMe) palette.bubbleOut else palette.bubbleIn

    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = alignment) {
        Box {
            Surface(
                color = bubbleColor,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .combinedClickable(
                        onClick = {},
                        onLongClick = { if (message.kind != MessageKind.REVOKED) showActionSheet = true },
                    ),
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
                    val senderName = message.senderName
                    if (isGroup && !message.fromMe && !senderName.isNullOrBlank()) {
                        Text(senderName, color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    val quotedSummary = message.quotedSummary
                    val quotedSender = message.quotedSender
                    if (!quotedSummary.isNullOrBlank()) {
                        Surface(
                            color = Color.Black.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.padding(bottom = 4.dp),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                                if (!quotedSender.isNullOrBlank()) {
                                    Text(quotedSender, color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Text(quotedSummary, color = palette.secondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    when (message.kind) {
                        MessageKind.REVOKED -> {
                            Text("Message deleted", color = palette.secondary, fontSize = 14.sp, fontStyle = FontStyle.Italic)
                        }
                        MessageKind.IMAGE, MessageKind.STICKER -> {
                            val fullPath = message.mediaPath
                            val fullBmp = remember(fullPath) { LocalImageCache.load(fullPath, 480) }
                            val thumbBmp = remember(message.thumbPath, fullBmp) {
                                if (fullBmp == null) LocalImageCache.load(message.thumbPath, 240) else null
                            }
                            if (fullBmp != null && fullPath != null) {
                                Image(
                                    bitmap = fullBmp,
                                    contentDescription = message.body.ifEmpty { "Image" },
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .widthIn(min = 160.dp, max = 280.dp)
                                        .height(190.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onOpenImage(fullPath) },
                                )
                            } else if (thumbBmp != null) {
                                Box(
                                    modifier = Modifier
                                        .widthIn(min = 180.dp, max = 280.dp)
                                        .height(190.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = message.hasDownloadableMedia, onClick = onDownload),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Image(bitmap = thumbBmp, contentDescription = "Photo preview", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
                                    if (message.hasDownloadableMedia) {
                                        Surface(color = Color.Black.copy(alpha = 0.65f), shape = RoundedCornerShape(20.dp)) {
                                            Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Filled.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                val sizeLabel = formatFileSize(message.fileSize)
                                                Text(if (sizeLabel != null) "Download ($sizeLabel)" else "Download photo", color = Color.White, fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }
                            } else if (message.hasDownloadableMedia) {
                                TextButton(onClick = onDownload) {
                                    Icon(Icons.Filled.Download, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    val sizeLabel = formatFileSize(message.fileSize)
                                    Text(if (sizeLabel != null) "Download photo ($sizeLabel)" else "Download photo", color = palette.accent, fontSize = 13.sp)
                                }
                            }
                            if (message.body.isNotEmpty()) {
                                Text(message.body, color = palette.text, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                        MessageKind.DOCUMENT -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.AttachFile, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(message.fileName ?: "Document", color = palette.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (message.mediaPath == null && message.hasDownloadableMedia) {
                                TextButton(onClick = onDownload) {
                                    val sizeLabel = formatFileSize(message.fileSize)
                                    Text(if (sizeLabel != null) "Download ($sizeLabel)" else "Download file", color = palette.accent, fontSize = 12.sp)
                                }
                            }
                        }
                        MessageKind.VIDEO, MessageKind.AUDIO -> {
                            val label = if (message.kind == MessageKind.VIDEO) "Video" else "Voice / audio"
                            Text(label, color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            if (message.mediaPath == null && message.hasDownloadableMedia) {
                                TextButton(onClick = onDownload) {
                                    val sizeLabel = formatFileSize(message.fileSize)
                                    Text(if (sizeLabel != null) "Download ($sizeLabel)" else "Download", color = palette.accent, fontSize = 12.sp)
                                }
                            }
                        }
                        MessageKind.LOCATION -> Text("Location: ${message.body}", color = palette.text, fontSize = 14.sp)
                        MessageKind.TEXT, MessageKind.UNSUPPORTED -> {
                            Text(message.body.ifEmpty { "Unsupported message" }, color = palette.text, fontSize = 15.sp)
                        }
                    }

                    Row(
                        modifier = Modifier.padding(top = 2.dp).align(Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (message.starred) {
                            Icon(Icons.Filled.Star, contentDescription = "Starred", tint = palette.secondary, modifier = Modifier.size(11.dp))
                        }
                        if (message.edited) {
                            Text("edited", color = palette.secondary, fontSize = 10.sp)
                        }
                        Text(formatTime(message.timestamp), color = palette.secondary, fontSize = 10.sp)
                        if (message.fromMe) {
                            DeliveryTicks(
                                status = message.status,
                                size = 12.dp,
                            )
                        }
                    }
                }
            }

        }

        if (showActionSheet) {
            Dialog(onDismissRequest = { showActionSheet = false }) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    QuickReactionBar(
                        recentEmojis = recentEmojis,
                        onPick = { emoji ->
                            showActionSheet = false
                            onReact(emoji)
                        },
                        onOpenFullPicker = {
                            showActionSheet = false
                            showFullPicker = true
                        },
                    )
                    Surface(
                        color = palette.panel,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.width(240.dp),
                    ) {
                        Column(modifier = Modifier.padding(vertical = 6.dp)) {
                            ActionSheetRow(Icons.AutoMirrored.Filled.Reply, "Reply") {
                                showActionSheet = false
                                onReply()
                            }
                            ActionSheetRow(Icons.Filled.Star, if (message.starred) "Unstar" else "Star") {
                                showActionSheet = false
                                onToggleStar()
                            }
                            if (message.body.isNotEmpty()) {
                                ActionSheetRow(Icons.Filled.ContentCopy, "Copy") {
                                    clipboard.setText(AnnotatedString(message.body))
                                    showActionSheet = false
                                }
                            }
                            if (message.fromMe && message.kind == MessageKind.TEXT) {
                                ActionSheetRow(Icons.Filled.Edit, "Edit") {
                                    showActionSheet = false
                                    onEdit()
                                }
                            }
                            if (message.fromMe) {
                                ActionSheetRow(Icons.Filled.DeleteOutline, "Delete for everyone", danger = true) {
                                    showActionSheet = false
                                    onDelete()
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showFullPicker) {
            FullReactionPickerDialog(
                recentEmojis = recentEmojis,
                onDismiss = { showFullPicker = false },
                onPick = { emoji -> onReact(emoji) },
            )
        }

        if (message.reactionsSummary.isNotEmpty()) {
            Surface(color = palette.surface, shape = RoundedCornerShape(10.dp), modifier = Modifier.padding(top = 1.dp)) {
                Text(message.reactionsSummary, color = palette.text, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
            }
        }
    }
}

@Composable
private fun ActionSheetRow(
    icon: ImageVector,
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalZapPalette.current
    val tint = if (danger) palette.danger else palette.text
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, color = tint, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun AvatarCircle(name: String, path: String?, size: Dp) {
    val palette = LocalZapPalette.current
    val bmp = remember(path) { LocalImageCache.load(path, 128) }
    if (bmp != null) {
        Image(bitmap = bmp, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(CircleShape))
    } else {
        val initials = remember(name) {
            name.trim().split(Regex("\\s+"))
                .mapNotNull { w -> w.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar() }
                .take(2).joinToString("").ifEmpty { "?" }
        }
        Box(modifier = Modifier.size(size).background(palette.surface, CircleShape), contentAlignment = Alignment.Center) {
            Text(initials, color = palette.accent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
}

@Composable
private fun DeliveryTicks(
    status: DeliveryStatus,
    size: androidx.compose.ui.unit.Dp = 12.dp,
    modifier: Modifier = Modifier,
) {
    val palette = LocalZapPalette.current
    when (status) {
        DeliveryStatus.PENDING -> {
            val color = palette.secondary
            Canvas(modifier = modifier.size(size)) {
                val r = this.size.minDimension / 2f
                val stroke = (r * 0.24f).coerceAtLeast(1.2f)
                val c = Offset(this.size.width / 2f, this.size.height / 2f)
                drawCircle(color = color, radius = r - stroke / 2f, center = c, style = Stroke(width = stroke))
                drawLine(color = color, start = c, end = Offset(c.x, c.y - r * 0.48f), strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(color = color, start = c, end = Offset(c.x + r * 0.36f, c.y + r * 0.20f), strokeWidth = stroke, cap = StrokeCap.Round)
            }
        }
        DeliveryStatus.FAILED -> {
            val color = palette.danger
            Canvas(modifier = modifier.size(size)) {
                val r = this.size.minDimension / 2f
                val stroke = (r * 0.24f).coerceAtLeast(1.3f)
                val c = Offset(this.size.width / 2f, this.size.height / 2f)
                drawCircle(color = color, radius = r - stroke / 2f, center = c, style = Stroke(width = stroke))
                drawLine(
                    color = color,
                    start = Offset(c.x, c.y - r * 0.44f),
                    end = Offset(c.x, c.y + r * 0.08f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawCircle(color = color, radius = stroke * 0.58f, center = Offset(c.x, c.y + r * 0.42f))
            }
        }
        DeliveryStatus.SENT -> {
            val color = palette.secondary
            Canvas(modifier = modifier.size(width = size * 1.05f, height = size)) {
                val h = this.size.height
                val stroke = (h * 0.125f).coerceAtLeast(1.5f)
                val path = Path().apply {
                    moveTo(0.10f * h, 0.54f * h)
                    lineTo(0.38f * h, 0.82f * h)
                    lineTo(0.95f * h, 0.20f * h)
                }
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
        DeliveryStatus.DELIVERED, DeliveryStatus.READ, DeliveryStatus.PLAYED -> {
            val color = if (status == DeliveryStatus.READ || status == DeliveryStatus.PLAYED) {
                palette.read
            } else {
                palette.secondary
            }
            Canvas(modifier = modifier.size(width = size * 1.45f, height = size)) {
                val h = this.size.height
                val stroke = (h * 0.125f).coerceAtLeast(1.5f)
                val first = Path().apply {
                    moveTo(0.06f * h, 0.54f * h)
                    lineTo(0.34f * h, 0.82f * h)
                    lineTo(0.90f * h, 0.20f * h)
                }
                val second = Path().apply {
                    moveTo(0.61f * h, 0.68f * h)
                    lineTo(0.75f * h, 0.82f * h)
                    lineTo(1.32f * h, 0.20f * h)
                }
                val style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawPath(path = first, color = color, style = style)
                drawPath(path = second, color = color, style = style)
            }
        }
    }
}

private val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())

private fun formatTime(epochSecs: Long): String {
    if (epochSecs <= 0L) return ""
    return timeFmt.format(Date(epochSecs * 1000L))
}

private fun formatFileSize(bytes: Long): String? {
    if (bytes <= 0L) return null
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
        else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }
}
