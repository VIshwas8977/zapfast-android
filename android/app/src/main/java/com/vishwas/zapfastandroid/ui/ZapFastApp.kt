package com.vishwas.zapfastandroid.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    onToggleTheme: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSelectChat: (String?) -> Unit,
    onLoadOlder: () -> Unit,
    onSendText: (String) -> Unit,
    onTypingChange: (Boolean) -> Unit,
    onPickImage: () -> Unit,
    onPickDocument: () -> Unit,
    onReplyTo: (MessageItem?) -> Unit,
    onEditMessage: (MessageItem?) -> Unit,
    onReact: (String, String) -> Unit,
    onDeleteMessage: (String) -> Unit,
    onDownloadMedia: (String) -> Unit,
    onRequestAvatar: (String) -> Unit,
    onRequestPairCode: (String) -> Unit,
    onRelink: () -> Unit,
    onUnlink: () -> Unit,
    onDismissNotice: () -> Unit,
) {
    val palette = if (state.darkTheme) ZapDarkPalette else ZapLightPalette
    CompositionLocalProvider(LocalZapPalette provides palette) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.window)
                .systemBarsPadding()
                .imePadding(),
        ) {
            val isLinked = state.linkState is LinkState.Connected ||
                state.chats.isNotEmpty()

            if (!isLinked) {
                LinkingScreen(
                    linkState = state.linkState,
                    statusDetail = state.notice,
                    onRequestPairCode = onRequestPairCode,
                    onRelink = onRelink,
                    onToggleTheme = onToggleTheme,
                )
            } else {
                // Main tablet-adaptive workspace
                BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    val isTabletSplit = maxWidth >= 600.dp
                    val selectedChat = state.chats.firstOrNull { it.id == state.selectedChatId }

                    if (isTabletSplit) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            ChatListPane(
                                state = state,
                                onToggleTheme = onToggleTheme,
                                onSearchChange = onSearchChange,
                                onSelectChat = { onSelectChat(it) },
                                onRequestAvatar = onRequestAvatar,
                                onUnlink = onUnlink,
                                modifier = Modifier.width(320.dp).fillMaxHeight(),
                            )
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .background(palette.outline),
                            )
                            if (selectedChat != null) {
                                ConversationPane(
                                    chat = selectedChat,
                                    state = state,
                                    showBack = false,
                                    onBack = { onSelectChat(null) },
                                    onLoadOlder = onLoadOlder,
                                    onSendText = onSendText,
                                    onTypingChange = onTypingChange,
                                    onPickImage = onPickImage,
                                    onPickDocument = onPickDocument,
                                    onReplyTo = onReplyTo,
                                    onEditMessage = onEditMessage,
                                    onReact = onReact,
                                    onDeleteMessage = onDeleteMessage,
                                    onDownloadMedia = onDownloadMedia,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                            } else {
                                EmptyConversationPane(modifier = Modifier.weight(1f).fillMaxHeight())
                            }
                        }
                    } else if (selectedChat != null) {
                        ConversationPane(
                            chat = selectedChat,
                            state = state,
                            showBack = true,
                            onBack = { onSelectChat(null) },
                            onLoadOlder = onLoadOlder,
                            onSendText = onSendText,
                            onTypingChange = onTypingChange,
                            onPickImage = onPickImage,
                            onPickDocument = onPickDocument,
                            onReplyTo = onReplyTo,
                            onEditMessage = onEditMessage,
                            onReact = onReact,
                            onDeleteMessage = onDeleteMessage,
                            onDownloadMedia = onDownloadMedia,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        ChatListPane(
                            state = state,
                            onToggleTheme = onToggleTheme,
                            onSearchChange = onSearchChange,
                            onSelectChat = { onSelectChat(it) },
                            onRequestAvatar = onRequestAvatar,
                            onUnlink = onUnlink,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            // Lightweight inline notice bar
            val notice = state.notice
            if (notice != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.surface)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(notice, color = palette.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismissNotice) {
                        Text("OK", color = palette.accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatListPane(
    state: UiState,
    onToggleTheme: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSelectChat: (String) -> Unit,
    onRequestAvatar: (String) -> Unit,
    onUnlink: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalZapPalette.current
    var menuOpen by remember { mutableStateOf(false) }

    Column(modifier = modifier.background(palette.panel)) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = "ZapFast",
                    color = palette.text,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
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
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )

        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            items(items = state.chats, key = { it.id }, contentType = { "chat" }) { chat ->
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
                val prefix = if (chat.lastFromMe) statusGlyph(chat.lastStatus) + " " else ""
                Text(
                    text = prefix + chat.lastPreview,
                    color = palette.secondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (chat.unread > 0) {
                    Box(
                        modifier = Modifier
                            .padding(start = 8.dp)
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

@Composable
private fun EmptyConversationPane(modifier: Modifier = Modifier) {
    val palette = LocalZapPalette.current
    Box(
        modifier = modifier.background(palette.chat),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
            Text(
                text = "ZapFast Android",
                color = palette.text,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Select a chat to start messaging",
                color = palette.secondary,
                fontSize = 14.sp,
            )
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
    onLoadOlder: () -> Unit,
    onSendText: (String) -> Unit,
    onTypingChange: (Boolean) -> Unit,
    onPickImage: () -> Unit,
    onPickDocument: () -> Unit,
    onReplyTo: (MessageItem?) -> Unit,
    onEditMessage: (MessageItem?) -> Unit,
    onReact: (String, String) -> Unit,
    onDeleteMessage: (String) -> Unit,
    onDownloadMedia: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalZapPalette.current
    var draft by remember(chat.id) { mutableStateOf("") }
    val listState = rememberLazyListState()

    // Populate composer when editing a message
    LaunchedEffect(state.editingMessage?.id) {
        state.editingMessage?.let { draft = it.body }
    }

    // Auto-scroll to newest message on send or arrival
    LaunchedEffect(state.messages.lastOrNull()?.id) {
        if (state.messages.isNotEmpty()) {
            listState.scrollToItem(state.messages.lastIndex + if (state.hasMoreMessages) 1 else 0)
        }
    }

    Column(modifier = modifier.background(palette.chat)) {
        // Conversation header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.panel)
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
                val subtitle = state.typingLabel ?: if (chat.isGroup) "Group chat" else null
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        color = if (state.typingLabel != null) palette.accent else palette.secondary,
                        fontSize = 12.sp,
                    )
                }
            }
        }
        HorizontalDivider(color = palette.outline, thickness = 0.5.dp)

        // Messages list
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            if (state.hasMoreMessages) {
                item(key = "__load_more__", contentType = "loader") {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(onClick = onLoadOlder) {
                            Text("Load older messages", color = palette.accent, fontSize = 13.sp)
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
                    onReply = { onReplyTo(msg) },
                    onEdit = { onEditMessage(msg) },
                    onReact = { emoji -> onReact(msg.id, emoji) },
                    onDelete = { onDeleteMessage(msg.id) },
                    onDownload = { onDownloadMedia(msg.id) },
                )
            }
        }

        // Reply / Edit preview banner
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

        // Composer bar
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
                modifier = Modifier.weight(1f),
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: MessageItem,
    isGroup: Boolean,
    onReply: () -> Unit,
    onEdit: () -> Unit,
    onReact: (String) -> Unit,
    onDelete: () -> Unit,
    onDownload: () -> Unit,
) {
    val palette = LocalZapPalette.current
    var menuOpen by remember { mutableStateOf(false) }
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
                        onLongClick = { if (message.kind != MessageKind.REVOKED) menuOpen = true },
                    ),
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
                    val senderName = message.senderName
                    if (isGroup && !message.fromMe && !senderName.isNullOrBlank()) {
                        Text(
                            text = senderName,
                            color = palette.accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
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
                                Text(
                                    text = quotedSummary,
                                    color = palette.secondary,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    when (message.kind) {
                        MessageKind.REVOKED -> {
                            Text(
                                text = "Message deleted",
                                color = palette.secondary,
                                fontSize = 14.sp,
                                fontStyle = FontStyle.Italic,
                            )
                        }
                        MessageKind.IMAGE, MessageKind.STICKER -> {
                            val fullBmp = remember(message.mediaPath) {
                                LocalImageCache.load(message.mediaPath, 420)
                            }
                            val thumbBmp = remember(message.thumbPath, fullBmp) {
                                if (fullBmp == null) LocalImageCache.load(message.thumbPath, 240) else null
                            }
                            if (fullBmp != null) {
                                Image(
                                    bitmap = fullBmp,
                                    contentDescription = message.body.ifEmpty { "Image" },
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .widthIn(min = 160.dp, max = 280.dp)
                                        .height(190.dp)
                                        .clip(RoundedCornerShape(10.dp)),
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
                                    Image(
                                        bitmap = thumbBmp,
                                        contentDescription = "Photo preview",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.35f)),
                                    )
                                    if (message.hasDownloadableMedia) {
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.65f),
                                            shape = RoundedCornerShape(20.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(
                                                    Icons.Filled.Download,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                val sizeLabel = formatFileSize(message.fileSize)
                                                Text(
                                                    text = if (sizeLabel != null) "Download ($sizeLabel)" else "Download photo",
                                                    color = Color.White,
                                                    fontSize = 12.sp,
                                                )
                                            }
                                        }
                                    }
                                }
                            } else if (message.hasDownloadableMedia) {
                                TextButton(onClick = onDownload) {
                                    Icon(Icons.Filled.Download, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    val sizeLabel = formatFileSize(message.fileSize)
                                    Text(
                                        text = if (sizeLabel != null) "Download photo ($sizeLabel)" else "Download photo",
                                        color = palette.accent,
                                        fontSize = 13.sp,
                                    )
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
                                Text(
                                    text = message.fileName ?: "Document",
                                    color = palette.text,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (message.mediaPath == null && message.hasDownloadableMedia) {
                                TextButton(onClick = onDownload) {
                                    Text("Download file", color = palette.accent, fontSize = 12.sp)
                                }
                            }
                        }
                        MessageKind.VIDEO, MessageKind.AUDIO -> {
                            val label = if (message.kind == MessageKind.VIDEO) "Video" else "Voice / audio"
                            val thumbBmp = remember(message.thumbPath, message.kind) {
                                if (message.kind == MessageKind.VIDEO) LocalImageCache.load(message.thumbPath, 240) else null
                            }
                            if (thumbBmp != null) {
                                Box(
                                    modifier = Modifier
                                        .widthIn(min = 180.dp, max = 280.dp)
                                        .height(160.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = message.hasDownloadableMedia && message.mediaPath == null, onClick = onDownload),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Image(
                                        bitmap = thumbBmp,
                                        contentDescription = "Video preview",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.35f)),
                                    )
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.65f),
                                        shape = RoundedCornerShape(20.dp),
                                    ) {
                                        val sizeLabel = formatFileSize(message.fileSize)
                                        Text(
                                            text = if (message.mediaPath != null) "Video saved"
                                            else if (sizeLabel != null) "Download video ($sizeLabel)"
                                            else "Download video",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            } else {
                                Text(label, color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                if (message.mediaPath == null && message.hasDownloadableMedia) {
                                    TextButton(onClick = onDownload) {
                                        val sizeLabel = formatFileSize(message.fileSize)
                                        Text(
                                            text = if (sizeLabel != null) "Download ($sizeLabel)" else "Download",
                                            color = palette.accent,
                                            fontSize = 12.sp,
                                        )
                                    }
                                }
                            }
                        }
                        MessageKind.LOCATION -> {
                            Text("Location: ${message.body}", color = palette.text, fontSize = 14.sp)
                        }
                        MessageKind.TEXT, MessageKind.UNSUPPORTED -> {
                            Text(
                                text = message.body.ifEmpty { "Unsupported message" },
                                color = palette.text,
                                fontSize = 15.sp,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.padding(top = 2.dp).align(Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (message.edited) {
                            Text("edited", color = palette.secondary, fontSize = 10.sp)
                        }
                        Text(formatTime(message.timestamp), color = palette.secondary, fontSize = 10.sp)
                        if (message.fromMe) {
                            val tickColor = if (message.status == DeliveryStatus.READ || message.status == DeliveryStatus.PLAYED) {
                                palette.read
                            } else {
                                palette.secondary
                            }
                            Text(statusGlyph(message.status), color = tickColor, fontSize = 11.sp)
                        }
                    }
                }
            }

            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(text = { Text("Reply") }, onClick = { menuOpen = false; onReply() })
                if (message.fromMe && message.kind == MessageKind.TEXT) {
                    DropdownMenuItem(text = { Text("Edit") }, onClick = { menuOpen = false; onEdit() })
                }
                DropdownMenuItem(text = { Text("👍  ❤️  😂  🙏") }, onClick = { menuOpen = false; onReact("👍") })
                if (message.fromMe) {
                    DropdownMenuItem(text = { Text("Delete for everyone") }, onClick = { menuOpen = false; onDelete() })
                }
            }
        }

        if (message.reactionsSummary.isNotEmpty()) {
            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.padding(top = 1.dp),
            ) {
                Text(
                    text = message.reactionsSummary,
                    color = palette.text,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
    }
}

@Composable
private fun AvatarCircle(name: String, path: String?, size: androidx.compose.ui.unit.Dp) {
    val palette = LocalZapPalette.current
    val bmp = remember(path) { LocalImageCache.load(path, 128) }
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(CircleShape),
        )
    } else {
        val initials = remember(name) {
            val letters = name.trim()
                .split(Regex("\\s+"))
                .mapNotNull { word -> word.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar() }
                .take(2)
                .joinToString("")
            letters.ifEmpty { "?" }
        }
        Box(
            modifier = Modifier
                .size(size)
                .background(palette.surface, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(initials, color = palette.accent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
}

private fun statusGlyph(status: DeliveryStatus): String = when (status) {
    DeliveryStatus.PENDING -> "…"
    DeliveryStatus.SENT -> "✓"
    DeliveryStatus.DELIVERED -> "✓✓"
    DeliveryStatus.READ, DeliveryStatus.PLAYED -> "✓✓"
    DeliveryStatus.FAILED -> "!"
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
