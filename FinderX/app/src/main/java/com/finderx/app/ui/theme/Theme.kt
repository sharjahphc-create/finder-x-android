package com.finderx.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.finderx.app.data.model.ThemeMode
import com.finderx.app.ui.tv.LocalIsTv

@Immutable
data class FinderExtendedColors(
    val sidebarSurface: Color, val chromeSurface: Color, val hairline: Color,
    val selectionTint: Color, val secondaryText: Color, val isDark: Boolean
)

val LocalFinderColors = staticCompositionLocalOf {
    FinderExtendedColors(LightSidebarSurface, LightChromeSurface, LightHairline, Color(0x1F007AFF), LightSecondaryText, false)
}

private val FinderShapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp))

@Composable
fun FinderXTheme(themeMode: ThemeMode, accentColorHex: Long, isTv: Boolean = false, content: @Composable () -> Unit) {
    val isDark = when (themeMode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    val accent = Color(accentColorHex)
    val colorScheme = if (isDark) darkColorScheme(
        primary = accent, onPrimary = Color.White, primaryContainer = accent.copy(alpha = 0.24f), onPrimaryContainer = Color.White,
        secondary = accent.copy(alpha = 0.85f), background = DarkWindowBackground, onBackground = DarkPrimaryText,
        surface = DarkCardSurface, onSurface = DarkPrimaryText, surfaceVariant = DarkChromeSurface, onSurfaceVariant = DarkSecondaryText,
        outline = DarkHairline, outlineVariant = DarkHairline
    ) else lightColorScheme(
        primary = accent, onPrimary = Color.White, primaryContainer = accent.copy(alpha = 0.14f), onPrimaryContainer = accent,
        secondary = accent.copy(alpha = 0.85f), background = LightWindowBackground, onBackground = LightPrimaryText,
        surface = LightCardSurface, onSurface = LightPrimaryText, surfaceVariant = LightChromeSurface, onSurfaceVariant = LightSecondaryText,
        outline = LightHairline, outlineVariant = LightHairline
    )
    val extended = FinderExtendedColors(
        if (isDark) DarkSidebarSurface else LightSidebarSurface,
        if (isDark) DarkChromeSurface else LightChromeSurface,
        if (isDark) DarkHairline else LightHairline,
        accent.copy(alpha = if (isDark) 0.28f else 0.14f),
        if (isDark) DarkSecondaryText else LightSecondaryText,
        isDark
    )
    CompositionLocalProvider(
        LocalFinderColors provides extended,
        LocalIsTv provides isTv
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = if (isTv) FinderTvTypography else FinderTypography,
            shapes = FinderShapes,
            content = content
        )
    }
}
