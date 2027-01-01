package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Obsidian Precision IDE Palette
val ObsidianCanvas = Color(0xFF0B0F14)
val ObsidianSurface = Color(0xFF111822)
val ObsidianSurfaceElevated = Color(0xFF17212E)
val ObsidianSurfaceHighest = Color(0xFF1E2B3B)
val ObsidianOutline = Color(0xFF263547)
val ObsidianOutlineSubtle = Color(0xFF1A2533)

val TextPrimary = Color(0xFFEAF2F8)
val TextSecondary = Color(0xFF94A8BF)
val TextTertiary = Color(0xFF63768C)

// Semantic Accents
val ForgeEmerald = Color(0xFF22E3A0)
val ForgeEmeraldDim = Color(0xFF0E3A2D)
val ForgeCyan = Color(0xFF38BDF8)
val ForgeCyanDim = Color(0xFF103247)
val ForgeViolet = Color(0xFFA78BFA)
val ForgeVioletDim = Color(0xFF2B2247)
val ForgeAmber = Color(0xFFFBBF24)
val ForgeAmberDim = Color(0xFF3D2E0F)
val ForgeCoral = Color(0xFFF87171)
val ForgeCoralDim = Color(0xFF3F1A1D)
val ForgeRose = Color(0xFFFB7185)

// Diff syntax colors
val DiffAddedBg = Color(0xFF0D2D23)
val DiffAddedText = Color(0xFF6EE7B7)
val DiffRemovedBg = Color(0xFF36181B)
val DiffRemovedText = Color(0xFFFCA5A5)

// Light mode complement
val LightCanvas = Color(0xFFF4F7FA)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceElevated = Color(0xFFEBF0F5)
val LightOutline = Color(0xFFD0DBE6)
val LightTextPrimary = Color(0xFF0F172A)
val LightTextSecondary = Color(0xFF475569)
val LightEmerald = Color(0xFF059669)
val LightCyan = Color(0xFF0284C7)
val LightViolet = Color(0xFF7C3AED)

fun agentAccentColor(hexOrKey: String): Color = when (hexOrKey.lowercase()) {
    "emerald", "#22e3a0" -> ForgeEmerald
    "cyan", "#38bdf8" -> ForgeCyan
    "violet", "#a78bfa" -> ForgeViolet
    "amber", "#fbbf24" -> ForgeAmber
    "coral", "#f87171" -> ForgeCoral
    "rose", "#fb7185" -> ForgeRose
    else -> runCatching {
        Color(android.graphics.Color.parseColor(hexOrKey))
    }.getOrDefault(ForgeCyan)
}
