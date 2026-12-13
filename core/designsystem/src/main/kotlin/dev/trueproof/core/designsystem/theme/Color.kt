package dev.trueproof.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

/**
 * Raw palette tokens. Screens should read colors from [androidx.compose.material3.MaterialTheme]
 * or [LocalTrueProofColors], never from this object directly.
 */
object AmberProofPalette {
    // Amber Proof Dark
    val Obsidian = Color(0xFF110F0D)
    val ObsidianLowest = Color(0xFF0B0908)
    val ObsidianLow = Color(0xFF191613)
    val ObsidianContainer = Color(0xFF1E1A17)
    val ObsidianHigh = Color(0xFF292420)
    val ObsidianHighest = Color(0xFF342E29)
    val ObsidianBright = Color(0xFF3A332D)

    val Vermilion = Color(0xFFFF6B35)
    val BurntAmber = Color(0xFFFF8A4C)
    val Ember = Color(0xFF3B1300)
    val EmberContainer = Color(0xFF5E2408)
    val EmberGlow = Color(0xFFFFDBCB)

    val Brass = Color(0xFFE5C07B)
    val BrassInk = Color(0xFF3E2E00)
    val BrassContainer = Color(0xFF4B3B16)
    val BrassGlow = Color(0xFFFFE3AE)

    val Sage = Color(0xFF7DD89B)
    val SageInk = Color(0xFF00391C)
    val SageContainer = Color(0xFF105131)
    val SageGlow = Color(0xFF9AF5B6)

    val Bone = Color(0xFFEFE0D6)
    val BoneMuted = Color(0xFFD7C2B7)
    val Smoke = Color(0xFFA08D83)
    val SmokeDeep = Color(0xFF52443C)
    val Umber = Color(0xFF3A302A)

    // Amber Proof Light
    val Parchment = Color(0xFFFDF8F3)
    val ParchmentLow = Color(0xFFF8F0E8)
    val ParchmentContainer = Color(0xFFF3E9E0)
    val ParchmentHigh = Color(0xFFEDE2D8)
    val ParchmentHighest = Color(0xFFE7DBD1)
    val ParchmentDim = Color(0xFFE0D4CA)

    val Copper = Color(0xFFB9461A)
    val ToastedAmber = Color(0xFFFFDCC6)
    val CopperInk = Color(0xFF3A1300)
    val Espresso = Color(0xFF221A15)
    val EspressoMuted = Color(0xFF53433B)
    val Walnut = Color(0xFF7A5A12)
    val Honey = Color(0xFFFFDFA0)
    val HoneyInk = Color(0xFF261A00)
    val Pine = Color(0xFF1E6C42)
    val Mint = Color(0xFFA6F2BF)
    val PineInk = Color(0xFF00210F)
    val Clay = Color(0xFFF4DED3)
    val Taupe = Color(0xFF85736A)
    val TaupeLight = Color(0xFFD8C2B7)

    // AMOLED Night
    val TrueBlack = Color(0xFF000000)
    val NightLow = Color(0xFF080706)
    val NightCard = Color(0xFF0F0D0B)
    val NightRaised = Color(0xFF181411)
    val NightHighest = Color(0xFF221D19)
    val NightBright = Color(0xFF2A2420)

    // Status hues shared by every theme
    val OpenGreenDark = Color(0xFF7DD89B)
    val OpenGreenLight = Color(0xFF1E7A47)
    val ClosingAmberDark = Color(0xFFFFC266)
    val ClosingAmberLight = Color(0xFF9A5B00)
    val ClosedRedDark = Color(0xFFFF8A80)
    val ClosedRedLight = Color(0xFFB3261E)
    val OfflineSlateDark = Color(0xFFA9B4C2)
    val OfflineSlateLight = Color(0xFF4F5B69)
}

internal val AmberProofDarkScheme: ColorScheme = darkColorScheme(
    primary = AmberProofPalette.BurntAmber,
    onPrimary = AmberProofPalette.Ember,
    primaryContainer = AmberProofPalette.EmberContainer,
    onPrimaryContainer = AmberProofPalette.EmberGlow,
    inversePrimary = AmberProofPalette.Copper,
    secondary = AmberProofPalette.Brass,
    onSecondary = AmberProofPalette.BrassInk,
    secondaryContainer = AmberProofPalette.BrassContainer,
    onSecondaryContainer = AmberProofPalette.BrassGlow,
    tertiary = AmberProofPalette.Sage,
    onTertiary = AmberProofPalette.SageInk,
    tertiaryContainer = AmberProofPalette.SageContainer,
    onTertiaryContainer = AmberProofPalette.SageGlow,
    background = AmberProofPalette.Obsidian,
    onBackground = AmberProofPalette.Bone,
    surface = AmberProofPalette.Obsidian,
    onSurface = AmberProofPalette.Bone,
    surfaceVariant = AmberProofPalette.Umber,
    onSurfaceVariant = AmberProofPalette.BoneMuted,
    surfaceTint = AmberProofPalette.BurntAmber,
    inverseSurface = AmberProofPalette.Bone,
    inverseOnSurface = Color(0xFF362F2A),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = AmberProofPalette.Smoke,
    outlineVariant = AmberProofPalette.SmokeDeep,
    scrim = Color.Black,
    surfaceBright = AmberProofPalette.ObsidianBright,
    surfaceDim = AmberProofPalette.Obsidian,
    surfaceContainerLowest = AmberProofPalette.ObsidianLowest,
    surfaceContainerLow = AmberProofPalette.ObsidianLow,
    surfaceContainer = AmberProofPalette.ObsidianContainer,
    surfaceContainerHigh = AmberProofPalette.ObsidianHigh,
    surfaceContainerHighest = AmberProofPalette.ObsidianHighest,
)

internal val AmberProofLightScheme: ColorScheme = lightColorScheme(
    primary = AmberProofPalette.Copper,
    onPrimary = Color.White,
    primaryContainer = AmberProofPalette.ToastedAmber,
    onPrimaryContainer = AmberProofPalette.CopperInk,
    inversePrimary = Color(0xFFFFB693),
    secondary = AmberProofPalette.Walnut,
    onSecondary = Color.White,
    secondaryContainer = AmberProofPalette.Honey,
    onSecondaryContainer = AmberProofPalette.HoneyInk,
    tertiary = AmberProofPalette.Pine,
    onTertiary = Color.White,
    tertiaryContainer = AmberProofPalette.Mint,
    onTertiaryContainer = AmberProofPalette.PineInk,
    background = AmberProofPalette.Parchment,
    onBackground = AmberProofPalette.Espresso,
    surface = AmberProofPalette.Parchment,
    onSurface = AmberProofPalette.Espresso,
    surfaceVariant = AmberProofPalette.Clay,
    onSurfaceVariant = AmberProofPalette.EspressoMuted,
    surfaceTint = AmberProofPalette.Copper,
    inverseSurface = Color(0xFF382E29),
    inverseOnSurface = Color(0xFFFFEDE4),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = AmberProofPalette.Taupe,
    outlineVariant = AmberProofPalette.TaupeLight,
    scrim = Color.Black,
    surfaceBright = AmberProofPalette.Parchment,
    surfaceDim = AmberProofPalette.ParchmentDim,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = AmberProofPalette.ParchmentLow,
    surfaceContainer = AmberProofPalette.ParchmentContainer,
    surfaceContainerHigh = AmberProofPalette.ParchmentHigh,
    surfaceContainerHighest = AmberProofPalette.ParchmentHighest,
)

internal val AmoledNightScheme: ColorScheme = AmberProofDarkScheme.toAmoled()

/**
 * Pushes any dark scheme to true black while keeping tonal steps between containers, so cards
 * still read as raised surfaces on an OLED panel. Works on dynamic schemes too.
 */
internal fun ColorScheme.toAmoled(): ColorScheme {
    // Keep a sliver of the scheme's hue in the raised containers so dynamic palettes stay recognizable.
    fun night(base: Color, tint: Float) = surfaceTint.copy(alpha = tint).compositeOver(base)
    return copy(
        background = AmberProofPalette.TrueBlack,
        surface = AmberProofPalette.TrueBlack,
        surfaceDim = AmberProofPalette.TrueBlack,
        surfaceBright = night(AmberProofPalette.NightBright, 0.04f),
        surfaceContainerLowest = AmberProofPalette.TrueBlack,
        surfaceContainerLow = night(AmberProofPalette.NightLow, 0.02f),
        surfaceContainer = night(AmberProofPalette.NightCard, 0.03f),
        surfaceContainerHigh = night(AmberProofPalette.NightRaised, 0.04f),
        surfaceContainerHighest = night(AmberProofPalette.NightHighest, 0.05f),
        inverseOnSurface = AmberProofPalette.NightRaised,
    )
}

/**
 * Semantic tokens for compass and venue UI. Material roles cover most of the app; these cover the
 * parts a [ColorScheme] has no name for.
 */
@Immutable
data class TrueProofColors(
    val needlePrimary: Color,
    val needleTail: Color,
    val alignedGlow: Color,
    val openBadge: Color,
    val closingSoonBadge: Color,
    val closedBadge: Color,
    val offlineBadge: Color,
    val isDark: Boolean,
)

internal fun trueProofColorsFor(scheme: ColorScheme, isDark: Boolean, usesBrandPalette: Boolean): TrueProofColors =
    TrueProofColors(
        // Brand palette keeps the vermilion needle. Dynamic color hands the needle to the wallpaper.
        needlePrimary = if (usesBrandPalette) {
            if (isDark) AmberProofPalette.Vermilion else AmberProofPalette.Copper
        } else {
            scheme.primary
        },
        needleTail = scheme.outlineVariant,
        alignedGlow = scheme.tertiary,
        openBadge = if (isDark) AmberProofPalette.OpenGreenDark else AmberProofPalette.OpenGreenLight,
        closingSoonBadge = if (isDark) AmberProofPalette.ClosingAmberDark else AmberProofPalette.ClosingAmberLight,
        closedBadge = if (isDark) AmberProofPalette.ClosedRedDark else AmberProofPalette.ClosedRedLight,
        offlineBadge = if (isDark) AmberProofPalette.OfflineSlateDark else AmberProofPalette.OfflineSlateLight,
        isDark = isDark,
    )

val LocalTrueProofColors = staticCompositionLocalOf {
    trueProofColorsFor(AmberProofDarkScheme, isDark = true, usesBrandPalette = true)
}

/** WCAG 2.x contrast ratio between two opaque colors, from 1 to 21. */
fun contrastRatio(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
}

/**
 * Returns this color, or the closest version of it (blended toward black on light backgrounds,
 * toward white on dark ones) that reaches [minRatio] against [background]. Keeps accent text
 * readable on any palette, including wallpaper-derived dynamic ones.
 */
fun Color.ensureContrast(background: Color, minRatio: Float = 4.5f): Color {
    if (contrastRatio(this, background) >= minRatio) return this
    val toward = if (background.luminance() > 0.18f) Color.Black else Color.White
    var lo = 0f
    var hi = 1f
    repeat(14) {
        val mid = (lo + hi) / 2f
        if (contrastRatio(lerp(this, toward, mid), background) >= minRatio) hi = mid else lo = mid
    }
    return lerp(this, toward, hi)
}
