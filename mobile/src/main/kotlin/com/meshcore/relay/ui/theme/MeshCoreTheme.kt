package com.meshcore.relay.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object MeshColors {
    val Bg = Color(0xFF090D12)
    val Surface = Color(0xFF111822)
    val SurfaceElevated = Color(0xFF182230)
    val Outline = Color(0xFF263447)
    val Emerald = Color(0xFF00E5A3)
    val Cyan = Color(0xFF38BDF8)
    val Amber = Color(0xFFF59E0B)
    val Rose = Color(0xFFF43F5E)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
}

private val DarkPalette = darkColorScheme(
    primary = MeshColors.Emerald,
    onPrimary = Color(0xFF042219),
    secondary = MeshColors.Cyan,
    onSecondary = Color(0xFF061E2B),
    tertiary = MeshColors.Amber,
    background = MeshColors.Bg,
    onBackground = MeshColors.TextPrimary,
    surface = MeshColors.Surface,
    onSurface = MeshColors.TextPrimary,
    surfaceVariant = MeshColors.SurfaceElevated,
    onSurfaceVariant = MeshColors.TextSecondary,
    outline = MeshColors.Outline,
    error = MeshColors.Rose
)

@Composable
fun MeshCoreRelayTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkPalette,
        content = content
    )
}
