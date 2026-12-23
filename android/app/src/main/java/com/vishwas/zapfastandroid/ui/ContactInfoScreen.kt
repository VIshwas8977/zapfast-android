package com.vishwas.zapfastandroid.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uniffi.zapfast_android_bindings.ChatItem
import uniffi.zapfast_android_bindings.MessageKind
import uniffi.zapfast_android_bindings.SharedMediaItem

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContactInfoScreen(
    chat: ChatItem,
    sharedMedia: List<SharedMediaItem>,
    isBlocked: Boolean,
    onClose: () -> Unit,
    onLoadDetails: () -> Unit,
    onRename: (String) -> Unit,
    onToggleMute: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleArchive: () -> Unit,
    onToggleBlock: () -> Unit,
    onLeaveGroup: () -> Unit,
    onDeleteChat: () -> Unit,
    onExitAndDeleteGroup: () -> Unit,
    onUnfollowChannel: () -> Unit,
    onDeleteChannel: () -> Unit,
    onOpenImage: (String) -> Unit,
    onDownloadMedia: (String) -> Unit,
    onCopiedNotice: () -> Unit,
) {
    val palette = LocalZapPalette.current
    val clipboard = LocalClipboardManager.current
    var showRename by remember { mutableStateOf(false) }
    var renameInput by remember(chat.id) { mutableStateOf(chat.name) }
    var confirmAction by remember { mutableStateOf<String?>(null) }
    val isChannel = chat.id.endsWith("@newsletter")

    LaunchedEffect(chat.id) {
        onLoadDetails()
    }

    val displayNumber = remember(chat.id) {
        val user = chat.id.substringBefore('@')
        if (chat.id.endsWith("@s.whatsapp.net") && user.all { it.isDigit() }) {
            "+$user"
        } else {
            chat.id
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.panel),
    ) {
        // Header matching desktop ZapFast Contact Info
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "Close", tint = palette.text)
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = when {
                    isChannel -> "Channel info"
                    chat.isGroup -> "Group info"
                    else -> "Contact info"
                },
                color = palette.text,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        HorizontalDivider(color = palette.outline, thickness = 0.5.dp)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Large circular profile photo
            val avatarBmp = remember(chat.avatarPath) { LocalImageCache.load(chat.avatarPath, 512) }
            if (avatarBmp != null) {
                Image(
                    bitmap = avatarBmp,
                    contentDescription = chat.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(168.dp)
                        .clip(CircleShape)
                        .clickable { chat.avatarPath?.let(onOpenImage) },
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(168.dp)
                        .background(palette.surface, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    val initials = chat.name.trim().split(Regex("\\s+"))
                        .mapNotNull { w -> w.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar() }
                        .take(2).joinToString("").ifEmpty { "?" }
                    Text(initials, color = palette.accent, fontSize = 52.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                text = chat.name,
                color = palette.text,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            )
            if (!chat.isGroup && !isChannel) {
                Spacer(Modifier.height(4.dp))
                Text(displayNumber, color = palette.secondary, fontSize = 14.sp)
            } else if (isChannel) {
                Spacer(Modifier.height(4.dp))
                Text("WhatsApp Channel", color = palette.secondary, fontSize = 14.sp)
            }

            Spacer(Modifier.height(20.dp))

            // Pill action buttons matching desktop ZapFast Contact Info
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                ActionPill(Icons.AutoMirrored.Filled.Chat, "Message", onClick = onClose)
                if (!isChannel) {
                    ActionPill(Icons.Filled.Edit, "Rename", onClick = {
                        renameInput = chat.name
                        showRename = true
                    })
                }
                if (!chat.isGroup && !isChannel) {
                    ActionPill(Icons.Filled.ContentCopy, "Copy number", onClick = {
                        clipboard.setText(AnnotatedString(displayNumber))
                        onCopiedNotice()
                    })
                }
                ActionPill(
                    icon = if (chat.muted) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsOff,
                    label = if (chat.muted) "Unmute" else "Mute",
                    onClick = onToggleMute,
                )
                if (!isChannel) {
                    ActionPill(
                        icon = Icons.Filled.PushPin,
                        label = if (chat.pinned) "Unpin" else "Pin",
                        active = chat.pinned,
                        onClick = onTogglePin,
                    )
                    ActionPill(
                        icon = if (chat.archived) Icons.Filled.Unarchive else Icons.Filled.Archive,
                        label = if (chat.archived) "Unarchive" else "Archive",
                        onClick = onToggleArchive,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Destructive actions tailored to Channel / Group / Direct chat
            if (isChannel) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { confirmAction = "unfollow_channel" }) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, tint = palette.danger, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Unfollow channel", color = palette.danger, fontSize = 13.sp)
                    }
                    Button(
                        onClick = { confirmAction = "delete_channel" },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.danger, contentColor = androidx.compose.ui.graphics.Color.White),
                    ) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Delete channel", fontSize = 13.sp)
                    }
                }
            } else if (chat.isGroup) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(onClick = { confirmAction = "leave_group" }) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, tint = palette.danger, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Exit group", color = palette.danger, fontSize = 13.sp)
                    }
                    OutlinedButton(onClick = { confirmAction = "delete_chat" }) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = palette.danger, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Delete chat", color = palette.danger, fontSize = 13.sp)
                    }
                    Button(
                        onClick = { confirmAction = "exit_and_delete" },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.danger, contentColor = androidx.compose.ui.graphics.Color.White),
                    ) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Exit & delete group", fontSize = 13.sp)
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onToggleBlock) {
                        Icon(Icons.Filled.Block, contentDescription = null, tint = if (isBlocked) palette.accent else palette.danger, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isBlocked) "Unblock contact" else "Block contact",
                            color = if (isBlocked) palette.accent else palette.danger,
                            fontSize = 13.sp,
                        )
                    }
                    OutlinedButton(onClick = { confirmAction = "delete_chat" }) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = palette.danger, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Delete chat", color = palette.danger, fontSize = 13.sp)
                    }
                }
            }

            Spacer(Modifier.height(28.dp))
            HorizontalDivider(color = palette.outline, thickness = 0.5.dp)
            Spacer(Modifier.height(14.dp))

            // Media, links and docs grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Media, links and docs", color = palette.secondary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text("${sharedMedia.size}", color = palette.secondary, fontSize = 14.sp)
            }
            Spacer(Modifier.height(12.dp))

            if (sharedMedia.isEmpty()) {
                Text("No shared media yet", color = palette.secondary, fontSize = 13.sp)
            } else {
                val rows = sharedMedia.take(30).chunked(3)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    rows.forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            rowItems.forEach { item ->
                                val previewPath = item.mediaPath ?: item.thumbPath
                                val bmp = remember(previewPath) { LocalImageCache.load(previewPath, 240) }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.surface)
                                        .clickable {
                                            if (item.mediaPath != null && item.kind == MessageKind.IMAGE) {
                                                onOpenImage(item.mediaPath!!)
                                            } else {
                                                onDownloadMedia(item.messageId)
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp,
                                            contentDescription = item.fileName ?: "Media",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.padding(6.dp),
                                        ) {
                                            Icon(Icons.Filled.AttachFile, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = item.fileName ?: item.kind.name.lowercase(),
                                                color = palette.secondary,
                                                fontSize = 10.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                            repeat(3 - rowItems.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmAction != null) {
        val action = confirmAction!!
        val (titleText, bodyText, confirmLabel) = when (action) {
            "unfollow_channel" -> Triple("Unfollow channel?", "Remove \"${chat.name}\" from your followed channels?", "Unfollow")
            "delete_channel" -> Triple("Delete channel?", "Delete \"${chat.name}\" permanently (or unfollow if you are not the owner)?", "Delete")
            "leave_group" -> Triple("Exit group?", "You will leave \"${chat.name}\" on WhatsApp.", "Exit")
            "exit_and_delete" -> Triple("Exit & delete group?", "Leave \"${chat.name}\" and delete its messages locally and on your phone.", "Exit & Delete")
            else -> Triple("Delete chat?", "Delete \"${chat.name}\" and its messages?", "Delete")
        }
        AlertDialog(
            onDismissRequest = { confirmAction = null },
            containerColor = palette.panel,
            title = { Text(titleText, color = palette.text) },
            text = { Text(bodyText, color = palette.secondary) },
            confirmButton = {
                TextButton(onClick = {
                    when (action) {
                        "unfollow_channel" -> onUnfollowChannel()
                        "delete_channel" -> onDeleteChannel()
                        "leave_group" -> onLeaveGroup()
                        "exit_and_delete" -> onExitAndDeleteGroup()
                        "delete_chat" -> onDeleteChat()
                    }
                    confirmAction = null
                }) {
                    Text(confirmLabel, color = palette.danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmAction = null }) {
                    Text("Cancel", color = palette.secondary)
                }
            },
        )
    }

    if (showRename) {
        AlertDialog(
            onDismissRequest = { showRename = false },
            containerColor = palette.panel,
            title = { Text("Rename", color = palette.text) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    label = { Text("Name") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (renameInput.isNotBlank()) onRename(renameInput)
                    showRename = false
                }) {
                    Text("Save", color = palette.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRename = false }) {
                    Text("Cancel", color = palette.secondary)
                }
            },
        )
    }
}

@Composable
private fun ActionPill(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalZapPalette.current
    Surface(
        color = if (active) palette.accent.copy(alpha = 0.22f) else palette.surface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (active) palette.accent else palette.text,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = if (active) palette.accent else palette.text,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
