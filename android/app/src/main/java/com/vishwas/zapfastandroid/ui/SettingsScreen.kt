package com.vishwas.zapfastandroid.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vishwas.zapfastandroid.AppSettings
import uniffi.zapfast_android_bindings.StorageInfo
import java.util.Locale

@Composable
fun SettingsScreen(
    settings: AppSettings,
    storageInfo: StorageInfo?,
    blockedIds: List<String>,
    channels: List<uniffi.zapfast_android_bindings.ChannelItem>,
    onBack: () -> Unit,
    onUpdateSettings: (AppSettings) -> Unit,
    onPickWallpaper: () -> Unit,
    onClearWallpaper: () -> Unit,
    onLoadStorage: () -> Unit,
    onClearCache: () -> Unit,
    onLoadBlocklist: () -> Unit,
    onUnblock: (String) -> Unit,
    onDeleteChannel: (String) -> Unit,
    onUnlink: () -> Unit,
) {
    val palette = LocalZapPalette.current
    var query by remember { mutableStateOf("") }
    var showBlockedDialog by remember { mutableStateOf(false) }
    var showChannelsDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onLoadStorage()
    }

    val q = query.trim().lowercase()
    fun matches(vararg labels: String): Boolean {
        if (q.isEmpty()) return true
        return labels.any { it.lowercase().contains(q) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.window),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = palette.text)
                }
                Spacer(Modifier.width(4.dp))
                Text("Settings", color = palette.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search settings", color = palette.secondary) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = palette.secondary) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = palette.surface,
                    unfocusedContainerColor = palette.surface,
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = palette.text,
                    unfocusedTextColor = palette.text,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            // Appearance
            if (matches("appearance", "theme", "font", "wallpaper", "zoom", "language")) {
                SectionTitle("Appearance")
                SettingsCard {
                    if (matches("appearance", "theme")) {
                        DropdownSettingRow(
                            title = "Theme",
                            current = when (settings.themeMode) {
                                "light" -> "Light"
                                "dark" -> "Dark"
                                else -> "Follow system"
                            },
                            options = listOf("system" to "Follow system", "dark" to "Dark", "light" to "Light"),
                            onSelect = { onUpdateSettings(settings.copy(themeMode = it)) },
                        )
                        CardDivider()
                    }
                    if (matches("appearance", "font")) {
                        DropdownSettingRow(
                            title = "Font",
                            subtitle = "System uses your tablet's interface typeface.",
                            current = settings.fontChoice.replaceFirstChar { it.uppercase() },
                            options = listOf("system" to "System", "sans" to "Sans", "serif" to "Serif", "mono" to "Mono"),
                            onSelect = { onUpdateSettings(settings.copy(fontChoice = it)) },
                        )
                        CardDivider()
                    }
                    if (matches("appearance", "wallpaper")) {
                        ActionSettingRow(
                            title = "Wallpaper",
                            subtitle = if (settings.wallpaperPath != null) "Custom image active" else "Default chat background",
                            buttonLabel = if (settings.wallpaperPath != null) "Change" else "Image",
                            onClick = onPickWallpaper,
                            extraLabel = if (settings.wallpaperPath != null) "Reset" else null,
                            onExtra = onClearWallpaper,
                        )
                        CardDivider()
                    }
                    if (matches("appearance", "zoom")) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Zoom", color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Text("Adjust text & UI scale for comfortable reading.", color = palette.secondary, fontSize = 12.sp)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        val next = (settings.zoomPercent - 10).coerceAtLeast(80)
                                        onUpdateSettings(settings.copy(zoomPercent = next))
                                    },
                                ) {
                                    Icon(Icons.Filled.Remove, contentDescription = "Zoom out", tint = palette.text)
                                }
                                Text("${settings.zoomPercent}%", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                IconButton(
                                    onClick = {
                                        val next = (settings.zoomPercent + 10).coerceAtMost(140)
                                        onUpdateSettings(settings.copy(zoomPercent = next))
                                    },
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "Zoom in", tint = palette.text)
                                }
                            }
                        }
                        CardDivider()
                    }
                    if (matches("appearance", "language")) {
                        DropdownSettingRow(
                            title = "Language",
                            current = "Auto",
                            options = listOf("auto" to "Auto", "en" to "English"),
                            onSelect = {},
                        )
                    }
                }
            }

            // Chats
            if (matches("chats", "enter", "download", "archive", "preview", "photo")) {
                SectionTitle("Chats")
                SettingsCard {
                    SwitchSettingRow(
                        title = "Enter sends",
                        subtitle = "Send messages when pressing Enter on a hardware keyboard.",
                        checked = settings.enterSends,
                        onCheckedChange = { onUpdateSettings(settings.copy(enterSends = it)) },
                    )
                    CardDivider()
                    SwitchSettingRow(
                        title = "Auto-download small photos",
                        subtitle = "Automatically fetch photos up to 512 KB when opening a chat for instant preview.",
                        checked = settings.autoDownloadPhotos,
                        onCheckedChange = { onUpdateSettings(settings.copy(autoDownloadPhotos = it)) },
                    )
                    CardDivider()
                    SwitchSettingRow(
                        title = "Keep chats archived",
                        subtitle = "When off, a new message brings an archived chat back to the list.",
                        checked = settings.keepChatsArchived,
                        onCheckedChange = { onUpdateSettings(settings.copy(keepChatsArchived = it)) },
                    )
                }
            }

            // Notifications
            if (matches("notifications", "sound", "group", "repeat", "content")) {
                SectionTitle("Notifications")
                SettingsCard {
                    SwitchSettingRow(
                        title = "Notifications",
                        subtitle = "For chats you are not looking at. Muted chats stay quiet.",
                        checked = settings.notificationsEnabled,
                        onCheckedChange = { onUpdateSettings(settings.copy(notificationsEnabled = it)) },
                    )
                    CardDivider()
                    SwitchSettingRow(
                        title = "Show message content in notifications",
                        subtitle = "When off, they say only \"New message\".",
                        checked = settings.showNotificationContent,
                        onCheckedChange = { onUpdateSettings(settings.copy(showNotificationContent = it)) },
                    )
                    CardDivider()
                    DropdownSettingRow(
                        title = "Limit repeat notifications",
                        subtitle = "After one notification, a chat stays quiet for 10 minutes.",
                        current = if (settings.limitRepeatNotifications) "10 minutes" else "Off",
                        options = listOf("off" to "Off", "10m" to "10 minutes"),
                        onSelect = { onUpdateSettings(settings.copy(limitRepeatNotifications = it == "10m")) },
                    )
                    CardDivider()
                    SwitchSettingRow(
                        title = "Play sounds for group messages",
                        subtitle = "When off, only mentions and replies make a sound.",
                        checked = settings.groupNotificationSounds,
                        onCheckedChange = { onUpdateSettings(settings.copy(groupNotificationSounds = it)) },
                    )
                }
            }

            // Privacy
            if (matches("privacy", "read", "receipts", "typing", "blocked", "last seen", "online")) {
                SectionTitle("Privacy")
                SettingsCard {
                    SwitchSettingRow(
                        title = "Send read receipts",
                        subtitle = "Let people see when you read their messages.",
                        checked = settings.sendReadReceipts,
                        onCheckedChange = { onUpdateSettings(settings.copy(sendReadReceipts = it)) },
                    )
                    CardDivider()
                    SwitchSettingRow(
                        title = "Show when you are typing",
                        checked = settings.showTyping,
                        onCheckedChange = { onUpdateSettings(settings.copy(showTyping = it)) },
                    )
                    CardDivider()
                    ActionSettingRow(
                        title = "Blocked contacts",
                        subtitle = if (blockedIds.isEmpty()) "Manage contacts you have blocked." else "${blockedIds.size} blocked",
                        buttonLabel = "Manage",
                        onClick = {
                            onLoadBlocklist()
                            showBlockedDialog = true
                        },
                    )
                }
            }

            // Files & Storage
            if (matches("files", "storage", "cache", "archive", "images", "videos", "clear")) {
                SectionTitle("Files")
                SettingsCard {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Message archive", color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            text = storageInfo?.archivePath ?: "app private storage / archive.db",
                            color = palette.secondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    CardDivider()
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Storage used", color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    text = "Clearing cache keeps all your messages and chats.",
                                    color = palette.secondary,
                                    fontSize = 12.sp,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = formatBytes(storageInfo?.totalBytes ?: 0uL),
                                    color = palette.text,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.width(8.dp))
                                OutlinedButton(onClick = onClearCache) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = palette.text, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Clear", color = palette.text, fontSize = 13.sp)
                                }
                            }
                        }

                        val total = (storageInfo?.totalBytes?.toDouble() ?: 0.0).coerceAtLeast(1.0)
                        Spacer(Modifier.height(14.dp))
                        StorageBarRow("Images", storageInfo?.imagesCount ?: 0uL, storageInfo?.imagesBytes ?: 0uL, total)
                        Spacer(Modifier.height(10.dp))
                        StorageBarRow("Videos and GIFs", storageInfo?.videosCount ?: 0uL, storageInfo?.videosBytes ?: 0uL, total)
                        Spacer(Modifier.height(10.dp))
                        StorageBarRow("Avatars & Previews", 0uL, (storageInfo?.avatarsBytes ?: 0uL) + (storageInfo?.thumbsBytes ?: 0uL), total)
                        Spacer(Modifier.height(10.dp))
                        StorageBarRow("Other", storageInfo?.docsCount ?: 0uL, storageInfo?.docsBytes ?: 0uL, total)
                    }
                }
            }

            // Account
            if (matches("account", "unlink", "logout", "channel", "delete")) {
                SectionTitle("Account")
                SettingsCard {
                    ActionSettingRow(
                        title = "Channels",
                        subtitle = if (channels.isEmpty()) "Manage followed channels." else "${channels.size} followed channels",
                        buttonLabel = "Manage",
                        onClick = { showChannelsDialog = true },
                    )
                    CardDivider()
                    ActionSettingRow(
                        title = "Linked tablet",
                        subtitle = "Unlink this tablet and erase its local archive.",
                        buttonLabel = "Unlink",
                        danger = true,
                        onClick = onUnlink,
                    )
                }
            }

            // About
            if (matches("about", "zapfast", "version", "credit")) {
                SectionTitle("About")
                SettingsCard {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("ZapFast Android 0.2.0", color = palette.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "A native WhatsApp companion for Android tablets built with Rust, Jetpack Compose, and whatsapp-rust.",
                            color = palette.secondary,
                            fontSize = 13.sp,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Inspired by crmne/zapfast on desktop (built by Carmine Paolino).",
                            color = palette.accent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }

    if (showChannelsDialog) {
        AlertDialog(
            onDismissRequest = { showChannelsDialog = false },
            containerColor = palette.panel,
            title = { Text("Manage channels", color = palette.text) },
            text = {
                if (channels.isEmpty()) {
                    Text("No followed channels.", color = palette.secondary)
                } else {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        channels.forEach { ch ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(ch.name, color = palette.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                TextButton(onClick = { onDeleteChannel(ch.id) }) {
                                    Text("Delete", color = palette.danger)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showChannelsDialog = false }) {
                    Text("Done", color = palette.accent)
                }
            },
        )
    }

    if (showBlockedDialog) {
        AlertDialog(
            onDismissRequest = { showBlockedDialog = false },
            containerColor = palette.panel,
            title = { Text("Blocked contacts", color = palette.text) },
            text = {
                if (blockedIds.isEmpty()) {
                    Text("No blocked contacts.", color = palette.secondary)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        blockedIds.forEach { id ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(id.substringBefore('@'), color = palette.text, fontSize = 14.sp)
                                TextButton(onClick = { onUnblock(id) }) {
                                    Text("Unblock", color = palette.accent)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBlockedDialog = false }) {
                    Text("Done", color = palette.accent)
                }
            },
        )
    }
}

@Composable
private fun SectionTitle(title: String) {
    val palette = LocalZapPalette.current
    Text(
        text = title,
        color = palette.text,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp, start = 4.dp),
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    val palette = LocalZapPalette.current
    Surface(
        color = palette.panel,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column { content() }
    }
}

@Composable
private fun CardDivider() {
    val palette = LocalZapPalette.current
    HorizontalDivider(color = palette.outline, thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 16.dp))
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = LocalZapPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(subtitle, color = palette.secondary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccent,
                checkedTrackColor = palette.accent,
                uncheckedThumbColor = palette.secondary,
                uncheckedTrackColor = palette.surface,
            ),
        )
    }
}

@Composable
private fun DropdownSettingRow(
    title: String,
    subtitle: String? = null,
    current: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
) {
    val palette = LocalZapPalette.current
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = true }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(subtitle, color = palette.secondary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Box {
            Surface(color = palette.surface, shape = RoundedCornerShape(8.dp)) {
                Text(current, color = palette.text, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (key, label) ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        onClick = {
                            expanded = false
                            onSelect(key)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionSettingRow(
    title: String,
    subtitle: String? = null,
    buttonLabel: String,
    danger: Boolean = false,
    onClick: () -> Unit,
    extraLabel: String? = null,
    onExtra: (() -> Unit)? = null,
) {
    val palette = LocalZapPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(subtitle, color = palette.secondary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (extraLabel != null && onExtra != null) {
                TextButton(onClick = onExtra) {
                    Text(extraLabel, color = palette.secondary)
                }
            }
            if (danger) {
                Button(
                    onClick = onClick,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.danger, contentColor = Color.White),
                ) {
                    Text(buttonLabel, fontSize = 13.sp)
                }
            } else {
                OutlinedButton(onClick = onClick) {
                    Text(buttonLabel, color = palette.text, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun StorageBarRow(label: String, count: ULong, bytes: ULong, totalBytes: Double) {
    val palette = LocalZapPalette.current
    val fraction = (bytes.toDouble() / totalBytes).toFloat().coerceIn(0f, 1f)
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, color = palette.text, fontSize = 13.sp)
            val meta = if (count > 0uL) "$count · ${formatBytes(bytes)}" else formatBytes(bytes)
            Text(meta, color = palette.secondary, fontSize = 12.sp)
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { fraction },
            color = palette.accent,
            trackColor = palette.surface,
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
        )
    }
}

private fun formatBytes(bytes: ULong): String {
    val b = bytes.toDouble()
    return when {
        b < 1024.0 -> "${bytes} B"
        b < 1024.0 * 1024.0 -> String.format(Locale.US, "%.1f KB", b / 1024.0)
        else -> String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024.0))
    }
}
