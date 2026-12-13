package dev.trueproof.feature.compass

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.unit.dp
import dev.trueproof.core.designsystem.theme.eyebrow
import dev.trueproof.core.designsystem.theme.readoutSmall
import dev.trueproof.core.model.OfflineStorageStats
import dev.trueproof.core.model.SyncProgress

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
                Text("Offline packs", style = MaterialTheme.typography.headlineMedium)
            }
            item {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val used = Formatter.formatShortFileSize(context, stats.estimatedBytes)
                        val budget = Formatter.formatShortFileSize(context, stats.budgetBytes)
                        Text("$used of $budget", style = MaterialTheme.typography.titleLarge)
                        LinearProgressIndicator(
                            progress = { (stats.estimatedBytes.toFloat() / stats.budgetBytes.coerceAtLeast(1)).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text("${stats.totalPois} spots · ${stats.totalCells} tiles", style = MaterialTheme.typography.readoutSmall)
                    }
                }
            }
            item {
                Text(
                    if (located) "Save the area around you" else "Choose a demo city or turn on location to save an area.",
                    style = MaterialTheme.typography.titleMedium,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (radius in listOf(5, 15, 30)) {
                        FilledTonalButton(
                            onClick = { onDownload(radius) },
                            enabled = located && !busy,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp),
                        ) { Text("$radius km") }
                    }
                }
                SyncStatus(progress, refreshing || downloading)
                SettingSwitch("Update nearby spots on Wi-Fi", autoPrefetch, onPrefetch)
            }
            if (stats.packs.isNotEmpty()) item {
                Text("SAVED AREAS", style = MaterialTheme.typography.eyebrow)
            }
            items(stats.packs, key = { it.id }) { pack ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(pack.name, style = MaterialTheme.typography.titleMedium)
                        val bytes = Formatter.formatShortFileSize(context, pack.estimatedBytes)
                        Text("${pack.radiusKm} km · ${pack.poiCount} spots · $bytes", style = MaterialTheme.typography.readoutSmall)
                    }
                    IconButton(onClick = { onDelete(pack.id) }, enabled = !busy) {
                        Icon(Icons.Rounded.DeleteOutline, "Delete ${pack.name}, ${pack.radiusKm} km")
                    }
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onRefresh, enabled = located && !busy) { Text("Refresh nearby") }
                    TextButton(onClick = { onSoftTap(); confirmClear = true }, enabled = !busy) {
                        Text("Clear cache", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = cancelClear,
            title = { Text("Clear offline data?") },
            text = { Text("This removes cached spots and saved areas. You'll need a connection to download them again.") },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; onClear() }) { Text("Clear cache") }
            },
            dismissButton = { TextButton(onClick = cancelClear) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SyncStatus(progress: SyncProgress, busy: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when {
            progress is SyncProgress.Downloading -> {
                Text("${progress.regionName} · ${progress.statusMessage}")
                LinearProgressIndicator(
                    progress = { progress.progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            busy -> {
                Text("Updating spots…")
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            progress is SyncProgress.Completed -> {
                Text(if (progress.fromCache) "${progress.poiCount} spots from cache" else "Saved ${progress.poiCount} spots.")
            }
            progress is SyncProgress.Failed -> {
                Text(progress.reason, color = MaterialTheme.colorScheme.error)
                if (progress.hasCachedFallback) Text("Your saved spots still work.")
            }
        }
    }
}
