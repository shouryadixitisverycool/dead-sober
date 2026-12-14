package dev.deadsober.feature.compass

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.deadsober.core.designsystem.theme.eyebrow
import dev.deadsober.core.model.DemoCity
import dev.deadsober.core.model.HapticIntensity
import dev.deadsober.core.model.ThemeMode
import dev.deadsober.core.model.UserPreferences
import kotlin.math.abs

private val CacheLimits = listOf(5, 15, 25)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSheet(
    preferences: UserPreferences,
    cities: List<DemoCity>,
    selectedCity: DemoCity?,
    onTheme: (ThemeMode) -> Unit,
    onDynamic: (Boolean) -> Unit,
    onMystery: (Boolean) -> Unit,
    onTrueNorth: (Boolean) -> Unit,
    onHaptics: (HapticIntensity) -> Unit,
    onCacheLimit: (Int) -> Unit,
    onDemo: (Boolean) -> Unit,
    onCity: (String) -> Unit,
    onReplay: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Settings", style = MaterialTheme.typography.headlineMedium)
            Text("THEME", Modifier.padding(top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.eyebrow)
            SettingSegments(ThemeMode.entries, preferences.themeMode, onTheme) { mode ->
                when (mode) {
                    ThemeMode.SYSTEM -> "System"
                    ThemeMode.LIGHT -> "Light"
                    ThemeMode.DARK -> "Dark"
                    ThemeMode.AMOLED -> "AMOLED"
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SettingSwitch(Icons.Rounded.Palette, "Dynamic color", preferences.dynamicColorEnabled, onDynamic, "Match your wallpaper")
            }
            Text(
                "HAPTICS",
                Modifier.padding(top = 8.dp).semantics {
                    heading()
                    contentDescription = "Haptics. Select a level to preview it"
                },
                style = MaterialTheme.typography.eyebrow,
            )
            SettingSegments(HapticIntensity.entries, preferences.hapticIntensity, onHaptics) { it.label }
            Text("CACHE LIMIT", Modifier.padding(top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.eyebrow)
            val selectedLimit = CacheLimits.minBy { abs(it - preferences.offlineStorageBudgetMb) }
            SettingSegments(CacheLimits, selectedLimit, onCacheLimit) { "$it MB" }
            HorizontalDivider()
            SettingSwitch(
                Icons.Rounded.VisibilityOff, "Mystery mode", preferences.mysteryModeDefault, onMystery,
                "Hide each new spot until you tap",
            )
            SettingSwitch(
                Icons.Rounded.Explore, "True north", preferences.trueNorthEnabled, onTrueNorth,
                "Use geographic north instead of magnetic north",
            )
            SettingSwitch(
                Icons.Rounded.LocationCity, "Demo mode", preferences.demoModeEnabled, onDemo,
                "Pick a city and turn the dial by hand",
            )
            if (preferences.demoModeEnabled) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    cities.forEach { city ->
                        FilterChip(
                            selected = selectedCity?.id == city.id,
                            onClick = { onCity(city.id) },
                            label = { Text(city.name) },
                            modifier = Modifier.semantics { contentDescription = "${city.name}. ${city.subtitle}" },
                        )
                    }
                }
            }
            HorizontalDivider()
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onReplay).padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Replay, null)
                Text("Replay onboarding", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun <T> SettingSegments(options: List<T>, selected: T, onSelect: (T) -> Unit, label: (T) -> String) {
    val columns = when {
        LocalDensity.current.fontScale < 1.35f -> options.size
        options.size == 3 -> 1
        else -> 2
    }
    options.chunked(columns).forEach { row ->
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            row.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    shape = SegmentedButtonDefaults.itemShape(index, row.size),
                    contentPadding = PaddingValues(horizontal = 3.dp),
                    icon = {},
                ) {
                    BasicText(
                        text = label(option),
                        maxLines = 1,
                        style = MaterialTheme.typography.labelLarge.copy(color = LocalContentColor.current),
                        autoSize = TextAutoSize.StepBased(9.sp, 14.sp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun SettingSwitch(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    hint: String,
) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .semantics { contentDescription = "$label. $hint" }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(checked = checked, onCheckedChange = null)
    }
}
