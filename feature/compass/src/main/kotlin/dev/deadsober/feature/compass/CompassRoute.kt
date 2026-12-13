package dev.deadsober.feature.compass

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.deadsober.core.model.Poi

private enum class Panel { Packs, Calibration, Settings, Categories }

@Composable
fun CompassRoute(
    viewModel: CompassViewModel,
    onReplayOnboarding: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var panel by rememberSaveable { mutableStateOf<Panel?>(null) }
    fun showPanel(next: Panel?) {
        viewModel.onSoftTap()
        panel = next
    }
    val dismiss = { showPanel(null) }
    LifecycleResumeEffect(viewModel) {
        viewModel.setActive(true)
        onPauseOrDispose { viewModel.setActive(false) }
    }
    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            viewModel.dismissError()
        }
    }
    CompassScreen(
        state = state,
        onOpenPacks = { showPanel(Panel.Packs) },
        onCalibrate = { showPanel(Panel.Calibration) },
        onSettings = { showPanel(Panel.Settings) },
        onChangeCategory = { showPanel(Panel.Categories) },
        onShowAll = { viewModel.setOpenNowOnly(false) },
        onRequestLocationPermission = {
            viewModel.onSoftTap()
            onRequestLocationPermission()
        },
        onSimulateHeadingDrag = viewModel::onSimulateHeadingDrag,
        onNextTarget = viewModel::selectNextTarget,
        onPreviousTarget = viewModel::selectPreviousTarget,
        onToggleReveal = viewModel::toggleReveal,
        onToggleUnit = viewModel::toggleDistanceUnit,
        onDirections = {
            viewModel.onSoftTap()
            context.openDirections(it)
        },
        onShare = {
            viewModel.onSoftTap()
            context.share(it)
        },
        modifier = modifier,
    )
    when (panel) {
        Panel.Categories -> CategorySheet(
            state.preferences, state.nearby, state.target?.poi?.id,
            isTargetRevealed = state.isTargetRevealed,
            onSelectCategory = viewModel::selectCategory,
            onToggleOpen = viewModel::toggleOpenNowOnly,
            onSelectSpot = {
                viewModel.selectTarget(it)
                panel = null
            },
            onDismiss = dismiss,
        )
        Panel.Packs -> OfflinePacksSheet(
            stats = state.storageStats,
            progress = state.syncProgress,
            located = state.location != null,
            refreshing = state.isRefreshing,
            downloading = state.isDownloading,
            autoPrefetch = state.preferences.autoPrefetchOnWifi,
            onPrefetch = viewModel::setAutoPrefetchOnWifi,
            onDownload = viewModel::downloadPack,
            onDelete = viewModel::deletePack,
            onClear = viewModel::clearCache,
            onRefresh = viewModel::refreshNearby,
            onSoftTap = viewModel::onSoftTap,
            onDismiss = dismiss,
        )
        Panel.Settings -> SettingsSheet(
            preferences = state.preferences,
            cities = state.demoCities,
            selectedCity = state.demoCity,
            onTheme = viewModel::setThemeMode,
            onDynamic = viewModel::setDynamicColorEnabled,
            onMystery = viewModel::setMysteryModeDefault,
            onTrueNorth = viewModel::setTrueNorthEnabled,
            onHaptics = viewModel::setHapticIntensity,
            onDemo = viewModel::setDemoModeEnabled,
            onCity = viewModel::setDemoCity,
            onReplay = {
                dismiss()
                onReplayOnboarding()
            },
            onDismiss = dismiss,
        )
        Panel.Calibration -> {
            DisposableEffect(viewModel) {
                viewModel.onCalibrationSheetOpenChanged(true)
                onDispose { viewModel.onCalibrationSheetOpenChanged(false) }
            }
            CalibrationDialog(state.compassReading?.accuracy, state.canSimulateHeading, dismiss)
        }
        null -> Unit
    }
}

internal fun directionsUri(coordinates: String, name: String): Uri {
    // Uri.encode leaves parentheses intact, but geo: reserves them for the label.
    val label = Uri.encode(name).replace("(", "%28").replace(")", "%29")
    return "geo:$coordinates?q=$coordinates($label)".toUri()
}

private fun Context.openDirections(poi: Poi) {
    val coordinates = "${poi.location.latitude},${poi.location.longitude}"
    val geo = Intent(Intent.ACTION_VIEW, directionsUri(coordinates, poi.name))
    if (!launchExternal(geo)) {
        val web = "https://www.google.com/maps/dir/?api=1&destination=$coordinates&travelmode=walking".toUri()
        if (!launchExternal(Intent(Intent.ACTION_VIEW, web))) {
            Toast.makeText(this, "No maps app or browser found.", Toast.LENGTH_SHORT).show()
        }
    }
}

private fun Context.share(poi: Poi) {
    val text = buildString {
        appendLine(poi.name)
        poi.address?.let { appendLine(it) }
        append("https://www.google.com/maps/search/?api=1&query=${poi.location.latitude},${poi.location.longitude}")
    }
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    if (!launchExternal(Intent.createChooser(send, "Share spot"))) {
        Toast.makeText(this, "No app found to share this spot.", Toast.LENGTH_SHORT).show()
    }
}

private fun Context.launchExternal(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}
