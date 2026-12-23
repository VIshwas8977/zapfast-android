package com.vishwas.zapfastandroid.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.window.Dialog

val DEFAULT_REACTIONS = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")

private val EMOJI_CATEGORIES: List<Pair<String, List<String>>> = listOf(
    "Smileys & People" to listOf(
        "😀", "😃", "😄", "😁", "😆", "😅", "🤣", "😂", "🙂", "🙃", "🫠", "😉",
        "😊", "😇", "🥰", "😍", "🤩", "😘", "😗", "😚", "😋", "😛", "😜", "🤪",
        "😝", "🤑", "🤗", "🤭", "🫢", "🫣", "🤫", "🤔", "🫡", "🤐", "🤨", "😐",
        "😑", "😶", "😏", "😒", "🙄", "😬", "😌", "😔", "😪", "🤤", "😴", "😷",
        "🤒", "🤕", "🤢", "🤮", "🤧", "🥵", "🥶", "🥴", "😵", "🤯", "🤠", "🥳",
        "🥸", "😎", "🤓", "🧐", "😕", "🫤", "😟", "🙁", "😮", "😯", "😲", "😳",
        "🥺", "🥹", "😦", "😧", "😨", "😰", "😥", "😢", "😭", "😱", "😖", "😣",
        "😞", "😓", "😩", "😫", "🥱", "😤", "😡", "😠", "🤬", "😈", "👿", "💀",
    ),
    "Gestures" to listOf(
        "👍", "👎", "👌", "🤌", "🤏", "✌️", "🤞", "🫰", "🤟", "🤘", "🤙", "👈",
        "👉", "👆", "👇", "☝️", "✋", "🤚", "🖐️", "🖖", "👋", "🤝", "🙏", "👏",
        "🙌", "🫶", "🤲", "💪", "🫡", "✍️", "👀", "🫵", "🫂", "💯", "🔥", "⭐",
    ),
    "Hearts & Symbols" to listOf(
        "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "🤎", "💔", "❤️‍🔥", "💖",
        "💗", "💓", "💞", "💕", "💘", "💝", "❣️", "✨", "🎉", "🎊", "🏆", "🥇",
        "❓", "❗", "✅", "❌", "⚠️", "🚀", "🎯", "💡", "🎶", "🎵", "📸", "👑",
    ),
    "Fun & Nature" to listOf(
        "🌹", "🌸", "🌺", "🌻", "🥀", "🍀", "🌈", "☀️", "🌙", "⚡", "☕", "🍕",
        "🍔", "🍟", "🎂", "🍰", "🍿", "🍫", "🎮", "⚽", "🏏", "🏀", "🚗", "✈️",
    ),
)

/**
 * Floating quick-reaction pill bar matching WhatsApp mobile/desktop:
 * 👍 ❤️ 😂 😮 😢 🙏 + (extra picker)
 */
@Composable
fun QuickReactionBar(
    recentEmojis: List<String>,
    onPick: (String) -> Unit,
    onOpenFullPicker: () -> Unit,
) {
    val palette = LocalZapPalette.current
    val extra = recentEmojis.firstOrNull { it !in DEFAULT_REACTIONS }
    val rowEmojis = if (extra != null) DEFAULT_REACTIONS + extra else DEFAULT_REACTIONS

    Surface(
        color = palette.panel,
        shape = RoundedCornerShape(28.dp),
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            rowEmojis.forEach { emoji ->
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable { onPick(emoji) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(emoji, fontSize = 24.sp)
                }
            }
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(palette.surface)
                    .clickable(onClick = onOpenFullPicker),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Add, contentDescription = "More reactions", tint = palette.text, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/**
 * Full reaction picker sheet with Default reactions, Frequently used,
 * categorized emoji grid, and custom emoji input.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FullReactionPickerDialog(
    recentEmojis: List<String>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val palette = LocalZapPalette.current
    var customInput by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = palette.panel,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("React with emoji", color = palette.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = palette.secondary)
                    }
                }

                // Custom emoji input
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = customInput,
                        onValueChange = { customInput = it },
                        placeholder = { Text("Type any emoji…", color = palette.secondary, fontSize = 13.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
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
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            val trimmed = customInput.trim()
                            if (trimmed.isNotEmpty()) {
                                onPick(trimmed)
                                onDismiss()
                            }
                        },
                    ) {
                        Text("Send", color = palette.accent, fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(Modifier.height(10.dp))
                Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    EmojiSectionTitle("Default reactions")
                    EmojiFlowGrid(DEFAULT_REACTIONS) {
                        onPick(it)
                        onDismiss()
                    }

                    if (recentEmojis.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = palette.outline, thickness = 0.5.dp)
                        EmojiSectionTitle("Frequently used")
                        EmojiFlowGrid(recentEmojis.distinct().take(16)) {
                            onPick(it)
                            onDismiss()
                        }
                    }

                    EMOJI_CATEGORIES.forEach { (category, emojis) ->
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = palette.outline, thickness = 0.5.dp)
                        EmojiSectionTitle(category)
                        EmojiFlowGrid(emojis) {
                            onPick(it)
                            onDismiss()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmojiSectionTitle(text: String) {
    val palette = LocalZapPalette.current
    Text(
        text = text,
        color = palette.secondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp, bottom = 6.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmojiFlowGrid(emojis: List<String>, onPick: (String) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        emojis.forEach { emoji ->
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onPick(emoji) },
                contentAlignment = Alignment.Center,
            ) {
                Text(emoji, fontSize = 24.sp)
            }
        }
    }
}
