package dev.deadsober.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dev.deadsober.core.model.HapticGuidanceController
import dev.deadsober.core.model.ThemeMode

/**
 * App theme.
 *
 * With [dynamicColor] on Android 12+ the scheme comes from the wallpaper. Everywhere else it falls
 * back to Warm Amber Dark, Warm Amber Light, or AMOLED Night. [ThemeMode.AMOLED] also works on
 * top of dynamic color: the wallpaper hues stay, the background goes to true black.
 */
@Composable
fun DeadSoberTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }
    val useDynamic = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val context = LocalContext.current

    val colorScheme: ColorScheme = remember(themeMode, isDark, useDynamic, context) {
        val base = when {
            useDynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            themeMode == ThemeMode.AMOLED -> AmoledNightScheme
            isDark -> WarmAmberDarkScheme
            else -> WarmAmberLightScheme
        }
        if (themeMode == ThemeMode.AMOLED && useDynamic) base.toAmoled() else base
    }
    val semantic = remember(colorScheme, isDark, useDynamic) {
        deadSoberColorsFor(colorScheme, isDark, usesBrandPalette = !useDynamic)
    }

    CompositionLocalProvider(LocalDeadSoberColors provides semantic) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = DeadSoberShapes,
            typography = DeadSoberTypography,
            content = content,
        )
    }
}

/** Shorthand for the semantic compass tokens and haptic engine of the current theme. */
object DeadSoberTheme {
    val colors: DeadSoberColors
        @Composable
        @ReadOnlyComposable
        get() = LocalDeadSoberColors.current

    /** The haptic engine provided through [LocalDeadSoberHaptics]. */
    val haptics: HapticGuidanceController
        @Composable
        @ReadOnlyComposable
        get() = LocalDeadSoberHaptics.current
}
