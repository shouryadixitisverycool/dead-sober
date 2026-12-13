package dev.trueproof.feature.compass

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
import androidx.compose.material.icons.rounded.Replay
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.trueproof.core.designsystem.theme.eyebrow
import dev.trueproof.core.model.DemoCity
import dev.trueproof.core.model.ThemeMode
import dev.trueproof.core.model.UserPreferences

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
    onHaptics: (Boolean) -> Unit,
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
            Text("THEME", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.eyebrow)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = mode == preferences.themeMode,
                        onClick = { onTheme(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                        contentPadding = PaddingValues(horizontal = 3.dp),
                        icon = {},
                    ) {
                        BasicText(
                            text = when (mode) {
                                ThemeMode.SYSTEM -> "System"
                                ThemeMode.LIGHT -> "Light"
                                ThemeMode.DARK -> "Dark"
                                ThemeMode.AMOLED -> "AMOLED"
                            },
                            maxLines = 1,
                            style = MaterialTheme.typography.labelLarge.copy(color = LocalContentColor.current),
                            autoSize = TextAutoSize.StepBased(9.sp, 14.sp),
                        )
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SettingSwitch("Dynamic color", preferences.dynamicColorEnabled, onDynamic, "Match your wallpaper.")
            }
            HorizontalDivider()
            SettingSwitch("Mystery mode", preferences.mysteryModeDefault, onMystery, "Hide each new spot until you tap.")
            SettingSwitch("True north", preferences.trueNorthEnabled, onTrueNorth, "Use geographic north instead of magnetic north.")
            SettingSwitch("Haptic guidance", preferences.hapticGuidanceEnabled, onHaptics, "Feel a tap when you line up or arrive.")
            HorizontalDivider()
            SettingSwitch("Demo mode", preferences.demoModeEnabled, onDemo, "Pick a city and turn the dial by hand.")
            if (preferences.demoModeEnabled) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    cities.forEach { city ->
                        FilterChip(
                            selected = selectedCity?.id == city.id,
                            onClick = { onCity(city.id) },
                            label = { Text(city.name) },
                        )
                    }
                }
                selectedCity?.let { Text(it.subtitle, style = MaterialTheme.typography.bodyMedium) }
                    ?: Text("No demo cities available.")
            }
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onReplay).padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Replay, null)
                Text("Replay onboarding", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
internal fun SettingSwitch(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    hint: String? = null,
) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            hint?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
