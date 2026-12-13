package dev.trueproof.core.designsystem.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fastfood
import androidx.compose.material.icons.rounded.Liquor
import androidx.compose.material.icons.rounded.LocalBar
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.SportsBar
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.WineBar
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import dev.trueproof.core.model.PoiCategory

/** Which Material tonal role a category borrows its colors from. */
enum class CategoryTone {
    Primary,
    Secondary,
    Tertiary,
    Neutral,
    ;

    fun container(scheme: ColorScheme): Color = when (this) {
        Primary -> scheme.primaryContainer
        Secondary -> scheme.secondaryContainer
        Tertiary -> scheme.tertiaryContainer
        Neutral -> scheme.surfaceContainerHighest
    }

    fun onContainer(scheme: ColorScheme): Color = when (this) {
        Primary -> scheme.onPrimaryContainer
        Secondary -> scheme.onSecondaryContainer
        Tertiary -> scheme.onTertiaryContainer
        Neutral -> scheme.onSurface
    }

    fun accent(scheme: ColorScheme): Color = when (this) {
        Primary -> scheme.primary
        Secondary -> scheme.secondary
        Tertiary -> scheme.tertiary
        Neutral -> scheme.onSurfaceVariant
    }
}

@Immutable
data class CategoryVisual(
    val icon: ImageVector,
    val tone: CategoryTone,
    /** Two or three words of mood. Short enough for a chip. */
    val vibe: String,
)

val PoiCategory.visual: CategoryVisual
    get() = when (this) {
        PoiCategory.LIQUOR_STORE -> CategoryVisual(Icons.Rounded.Liquor, CategoryTone.Primary, "Bottle run")
        PoiCategory.BAR_PUB -> CategoryVisual(Icons.Rounded.LocalBar, CategoryTone.Secondary, "Last call")
        PoiCategory.BREWERY -> CategoryVisual(Icons.Rounded.SportsBar, CategoryTone.Secondary, "Straight from the tank")
        PoiCategory.WINE_SHOP -> CategoryVisual(Icons.Rounded.WineBar, CategoryTone.Primary, "Cellar picks")
        PoiCategory.LATE_NIGHT_FOOD -> CategoryVisual(Icons.Rounded.Fastfood, CategoryTone.Tertiary, "Soak it up")
        PoiCategory.COFFEE -> CategoryVisual(Icons.Rounded.LocalCafe, CategoryTone.Tertiary, "Morning after")
        PoiCategory.CONVENIENCE -> CategoryVisual(Icons.Rounded.Storefront, CategoryTone.Neutral, "Ice and mixers")
    }
