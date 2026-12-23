package com.vishwas.zapfastandroid.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uniffi.zapfast_android_bindings.LinkState

@Composable
fun LinkingScreen(
    linkState: LinkState,
    statusDetail: String?,
    onRequestPairCode: (String) -> Unit,
    onRelink: () -> Unit,
    onToggleTheme: () -> Unit,
) {
    val palette = LocalZapPalette.current
    var usePhoneCode by remember { mutableStateOf(false) }
    var phoneInput by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.window)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = palette.panel,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "ZapFast Android",
                        color = palette.text,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    TextButton(onClick = onToggleTheme) {
                        Text(if (palette.dark) "Light" else "Dark", color = palette.accent)
                    }
                }
                Text(
                    text = "Native Rust WhatsApp companion for tablets. Inspired by crmne/zapfast on desktop.",
                    color = palette.secondary,
                    fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 20.dp),
                )

                when (linkState) {
                    is LinkState.Starting, is LinkState.Connecting -> {
                        CircularProgressIndicator(color = palette.accent, modifier = Modifier.padding(24.dp))
                        Text(
                            text = if (linkState is LinkState.Starting) "Starting Rust engine…" else "Connecting to WhatsApp…",
                            color = palette.text,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        if (!statusDetail.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = statusDetail,
                                color = palette.secondary,
                                textAlign = TextAlign.Center,
                                fontSize = 12.sp,
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        OutlinedButton(onClick = onRelink) {
                            Text("Retry connection", color = palette.accent)
                        }
                    }
                    is LinkState.Failed -> {
                        Text(
                            text = linkState.reason,
                            color = palette.danger,
                            textAlign = TextAlign.Center,
                            fontSize = 14.sp,
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = onRelink,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = palette.onAccent,
                            ),
                        ) {
                            Text("Retry")
                        }
                    }
                    is LinkState.LoggedOut -> {
                        Text(
                            text = "This tablet was unlinked from WhatsApp.",
                            color = palette.text,
                            fontSize = 15.sp,
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = onRelink,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = palette.onAccent,
                            ),
                        ) {
                            Text("Link again")
                        }
                    }
                    is LinkState.Unlinked -> {
                        if (!usePhoneCode) {
                            val qrBitmap = remember(linkState.qrPayload) {
                                linkState.qrPayload?.let { renderQrBitmap(it, 480) }
                            }
                            if (qrBitmap != null) {
                                Box(
                                    modifier = Modifier
                                        .size(260.dp)
                                        .background(Color.White, RoundedCornerShape(16.dp))
                                        .padding(12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Image(
                                        bitmap = qrBitmap,
                                        contentDescription = "WhatsApp QR code",
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    text = "On your phone: WhatsApp → Settings → Linked devices → Link a device",
                                    color = palette.secondary,
                                    textAlign = TextAlign.Center,
                                    fontSize = 13.sp,
                                )
                            } else {
                                CircularProgressIndicator(color = palette.accent, modifier = Modifier.padding(24.dp))
                                Text("Waiting for QR code from WhatsApp…", color = palette.secondary, fontSize = 13.sp)
                            }
                            Spacer(Modifier.height(16.dp))
                            OutlinedButton(onClick = { usePhoneCode = true }) {
                                Text("Link with phone number instead", color = palette.accent)
                            }
                        } else {
                            if (linkState.pairCode != null) {
                                Text("Enter this code on your phone:", color = palette.secondary, fontSize = 14.sp)
                                Spacer(Modifier.height(12.dp))
                                Surface(
                                    color = palette.surface,
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text(
                                        text = linkState.pairCode,
                                        color = palette.accent,
                                        fontSize = 30.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        letterSpacing = 4.sp,
                                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                                    )
                                }
                            } else {
                                OutlinedTextField(
                                    value = phoneInput,
                                    onValueChange = { phoneInput = it },
                                    label = { Text("Phone number with country code") },
                                    placeholder = { Text("e.g. 919876543210") },
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = palette.accent,
                                        unfocusedBorderColor = palette.outline,
                                        focusedTextColor = palette.text,
                                        unfocusedTextColor = palette.text,
                                        focusedLabelColor = palette.accent,
                                        unfocusedLabelColor = palette.secondary,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(12.dp))
                                Button(
                                    onClick = { onRequestPairCode(phoneInput) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.accent,
                                        contentColor = palette.onAccent,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Get 8-character code")
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            TextButton(onClick = { usePhoneCode = false }) {
                                Text("Back to QR code", color = palette.accent)
                            }
                        }
                    }
                    is LinkState.Disconnected -> {
                        Text(
                            text = "Disconnected: ${linkState.reason}",
                            color = palette.danger,
                            textAlign = TextAlign.Center,
                            fontSize = 14.sp,
                        )
                        if (!statusDetail.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = statusDetail,
                                color = palette.secondary,
                                textAlign = TextAlign.Center,
                                fontSize = 12.sp,
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = onRelink,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = palette.onAccent,
                            ),
                        ) {
                            Text("Retry connection")
                        }
                    }
                    is LinkState.Connected -> Unit
                }
            }
        }
    }
}
