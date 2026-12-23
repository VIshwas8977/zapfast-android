package com.vishwas.zapfastandroid.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class ZapPalette(
    val dark: Boolean,
    val window: Color,
    val panel: Color,
    val surface: Color,
    val outline: Color,
    val text: Color,
    val secondary: Color,
    val accent: Color,
    val onAccent: Color,
    val danger: Color,
    val chat: Color,
    val bubbleIn: Color,
    val bubbleOut: Color,
    val read: Color,
)

// Exact colors from crmne/zapfast src/theme.rs
val ZapDarkPalette = ZapPalette(
    dark = true,
    window = Color(0xFF0B141A),
    panel = Color(0xFF111B21),
    surface = Color(0xFF202C33),
    outline = Color(0xFF222D34),
    text = Color(0xFFE9EDEF),
    secondary = Color(0xFF97A5AE),
    accent = Color(0xFF00A884),
    onAccent = Color(0xFF0B141A),
    danger = Color(0xFFF15C6D),
    chat = Color(0xFF0B141A),
    bubbleIn = Color(0xFF202C33),
    bubbleOut = Color(0xFF005C4B),
    read = Color(0xFF53BDEB),
)

val ZapLightPalette = ZapPalette(
    dark = false,
    window = Color(0xFFF0F2F5),
    panel = Color(0xFFFFFFFF),
    surface = Color(0xFFF0F2F5),
    outline = Color(0xFFE9EDEF),
    text = Color(0xFF111B21),
    secondary = Color(0xFF515F67),
    accent = Color(0xFF008069),
    onAccent = Color(0xFFFFFFFF),
    danger = Color(0xFFEA0038),
    chat = Color(0xFFEFEAE2),
    bubbleIn = Color(0xFFFFFFFF),
    bubbleOut = Color(0xFFD9FDD3),
    read = Color(0xFF027EB5),
)

val LocalZapPalette = staticCompositionLocalOf { ZapDarkPalette }
