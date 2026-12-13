package dev.deadsober.feature.compass

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.deadsober.core.designsystem.theme.readoutSmall
import dev.deadsober.core.model.OfflineStorageStats
import dev.deadsober.core.model.SyncProgress
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OfflinePacksSheet(
    stats: OfflineStorageStats,
    progress: SyncProgress,
    located: Boolean,
    refreshing: Boolean,
    downloading: Boolean,
    autoPrefetch: Boolean,
    onPrefetch: (Boolean) -> Unit,
    onDownload: (Int) -> Unit,
    onDelete: (String) -> Unit,
    onClear: () -> Unit,
    onRefresh: () -> Unit,
    onSoftTap: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val cancelClear = {
        onSoftTap()
        confirmClear = false
    }
    val busy = downloading || refreshing || progress is SyncProgress.Downloading
    val context = LocalContext.current
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text("Offline", style = MaterialTheme.typography.headlineMedium)
            }
            item {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val format = NumberFormat.getNumberInstance(Locale.US).apply { maximumFractionDigits = 1 }
                        val used = format.format(stats.estimatedBytes / 1_000_000.0)
                        val budget = format.format(stats.budgetBytes / 1_000_000.0)
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Storage, null, Modifier.size(20.dp))
                                Text(
                                    "$used / $budget MB",
                                    Modifier.padding(start = 6.dp).semantics { contentDescription = "$used of $budget MB used" },
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.LocationOn, null, Modifier.size(18.dp))
                                Text(
                                    NumberFormat.getIntegerInstance(Locale.US).format(stats.totalPois),
                                    Modifier.padding(start = 6.dp).semantics {
                                        contentDescription = "${stats.totalPois} cached spots, ${stats.totalCells} tiles"
                                    },
                                    style = MaterialTheme.typography.readoutSmall,
                                )
                            }
                        }
                        LinearProgressIndicator(
                            progress = { (stats.estimatedBytes.toFloat() / stats.budgetBytes.coerceAtLeast(1)).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (radius in listOf(5, 15, 30)) {
                        FilledTonalButton(
                            onClick = { onDownload(radius) },
                            enabled = located && !busy,
                            modifier = Modifier.weight(1f).semantics {
                                contentDescription = "Download $radius km around you" +
                                    if (located) "" else ". Choose a demo city or turn on location"
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 5.dp),
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                                Text("$radius km")
                            }
                        }
                    }
                }
                SyncStatus(progress, refreshing || downloading)
                SettingSwitch(Icons.Rounded.Wifi, "Wi-Fi updates", autoPrefetch, onPrefetch, "Update nearby spots on Wi-Fi")
            }
            items(stats.packs, key = { it.id }) { pack ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val bytes = Formatter.formatShortFileSize(context, pack.estimatedBytes)
                    Column(
                        Modifier.weight(1f).semantics(mergeDescendants = true) {
                            contentDescription = "${pack.name}, ${pack.radiusKm} km, ${pack.poiCount} spots, $bytes"
                        },
                    ) {
                        Text(pack.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${pack.radiusKm} km · ${pack.poiCount}",
                            style = MaterialTheme.typography.readoutSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onDelete(pack.id) }, enabled = !busy) {
                        Icon(Icons.Rounded.DeleteOutline, "Delete ${pack.name}, ${pack.radiusKm} km")
                    }
                }
            }
            item {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    ActionPill(Icons.Rounded.Refresh, "Refresh", "Refresh nearby spots", located && !busy, onRefresh)
                    TextButton(
                        onClick = { onSoftTap(); confirmClear = true }, enabled = !busy,
                        modifier = Modifier.semantics { contentDescription = "Clear offline data" },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(18.dp))
                        Text("Clear", Modifier.padding(start = 5.dp))
                    }
                }
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = cancelClear,
            title = { Text("Clear cache and packs?") },
            text = { Text("Re-downloading needs a connection.") },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; onClear() }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = cancelClear) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SyncStatus(progress: SyncProgress, busy: Boolean) {
    Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
        when {
            progress is SyncProgress.Downloading -> {
                LinearProgressIndicator(
                    progress = { progress.progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().semantics {
                        contentDescription = "${progress.regionName}. ${progress.statusMessage}"
                    },
                )
            }
            busy -> {
                LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = "Updating spots" })
            }
            progress is SyncProgress.Completed -> {
                val result = if (progress.fromCache) "Cached" else "Saved"
                Text(
                    "$result · ${progress.poiCount}",
                    Modifier.semantics { contentDescription = "$result ${progress.poiCount} spots" },
                )
            }
            progress is SyncProgress.Failed -> {
                Text(
                    if (progress.hasCachedFallback) "${progress.reason} · Using cache" else progress.reason,
                    color = if (progress.hasCachedFallback) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
            }
        }
    }
}
