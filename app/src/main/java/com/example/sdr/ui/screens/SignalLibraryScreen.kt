package com.example.sdr.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.sdr.model.DetectedSignal
import com.example.sdr.model.SavedSignalEntry
import com.example.sdr.model.SignalQuality
import com.example.sdr.ui.SdrUiState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPeak
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldLive
import java.util.Locale

private enum class LibraryFilter(val label: String) {
    ALL("All"),
    STRONG("Strong"),
    GOOD("Good"),
    FAIR("Fair"),
    PINNED("Pinned")
}

private enum class LibrarySort(val label: String) {
    FREQUENCY("Freq"),
    STRONGEST("SNR"),
    RECENT("Recent")
}

@Composable
fun SignalLibraryScreen(
    uiState: SdrUiState,
    onStartFullScan: () -> Unit,
    onTuneSignal: (SavedSignalEntry) -> Unit,
    onTogglePin: (String) -> Unit,
    onDeleteSignal: (String) -> Unit,
    onDeleteSignals: (Set<String>) -> Unit,
    onClearUnpinned: () -> Unit,
    onClearAllSignals: () -> Unit,
    onKeepOnlyStrongest: () -> Unit,
    onToggleOnlyStrongest: () -> Unit,
    onSaveDetectedManually: (DetectedSignal) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(LibraryFilter.ALL) }
    var activeSort by remember { mutableStateOf(LibrarySort.FREQUENCY) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var showManageDialog by remember { mutableStateOf(false) }
    var showClearAllDialog by remember { mutableStateOf(false) }

    val existingIds = remember(uiState.savedSignals) {
        uiState.savedSignals.map { it.id }.toSet()
    }
    val activeSelectedIds = remember(selectedIds, existingIds) {
        selectedIds.intersect(existingIds)
    }

    LaunchedEffect(uiState.savedSignals.isEmpty()) {
        if (uiState.savedSignals.isEmpty()) {
            selectionMode = false
            selectedIds = emptySet()
        }
    }

    val filtered = remember(uiState.savedSignals, searchQuery, activeFilter, activeSort) {
        val q = searchQuery.trim().lowercase()
        uiState.savedSignals
            .filter { entry ->
                val matchesFilter = when (activeFilter) {
                    LibraryFilter.ALL -> true
                    LibraryFilter.STRONG -> entry.quality == SignalQuality.STRONG
                    LibraryFilter.GOOD -> entry.quality == SignalQuality.GOOD
                    LibraryFilter.FAIR -> entry.quality == SignalQuality.FAIR
                    LibraryFilter.PINNED -> entry.isPinned
                }
                val freqStr = String.format(Locale.US, "%.4f", entry.freqHz / 1_000_000.0)
                val matchesSearch = q.isEmpty() ||
                    freqStr.contains(q) ||
                    entry.bandLabel.lowercase().contains(q) ||
                    entry.notes.lowercase().contains(q)
                matchesFilter && matchesSearch
            }
            .let { list ->
                when (activeSort) {
                    LibrarySort.FREQUENCY -> list.sortedBy { it.freqHz }
                    LibrarySort.STRONGEST -> list.sortedByDescending { it.snrDb }
                    LibrarySort.RECENT -> list.sortedByDescending { it.lastSeenMs }
                }
            }
    }

    val unsavedDiscoveries = remember(uiState.recentScanSignals, uiState.savedSignals) {
        uiState.recentScanSignals.filter { det ->
            uiState.savedSignals.none { saved ->
                kotlin.math.abs(saved.freqHz - det.freqHz) <= 90_000L
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("signal_library_list"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Library Summary Header
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Bookmarks, contentDescription = null, tint = CyanElectric)
                            Column {
                                Text("Saved Signal Library", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = buildString {
                                        append("${uiState.savedSignals.size} saved • ")
                                        if (uiState.settings.scanConfig.onlySaveStrongest) {
                                            append("Strongest-only mode")
                                        } else {
                                            append("Auto-save ${if (uiState.settings.scanConfig.autoSaveFairSignals) "ON" else "OFF"}")
                                        }
                                        append(" (≥${uiState.settings.scanConfig.minSnrDb.toInt()} dB SNR)")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (uiState.savedSignals.isNotEmpty()) {
                            IconButton(
                                onClick = { showManageDialog = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("library_clear_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteSweep,
                                    contentDescription = "Manage or clear library"
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onStartFullScan,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("library_start_scan_button")
                        ) {
                            Icon(Icons.Default.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Run Min→Max Scan")
                        }

                        FilterChip(
                            selected = uiState.settings.scanConfig.onlySaveStrongest,
                            onClick = onToggleOnlyStrongest,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("Strongest Only") },
                            modifier = Modifier.testTag("library_only_strongest_chip")
                        )
                    }

                    if (uiState.savedSignals.isNotEmpty() || unsavedDiscoveries.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (uiState.savedSignals.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = {
                                        if (selectionMode) {
                                            selectionMode = false
                                            selectedIds = emptySet()
                                        } else {
                                            selectionMode = true
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("library_select_items_button")
                                ) {
                                    Icon(Icons.Default.CheckBox, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (selectionMode) "Done Selecting" else "Select Items")
                                }
                            }

                            OutlinedButton(
                                onClick = { showClearAllDialog = true },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("library_clear_all_button")
                            ) {
                                Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Clear All")
                            }
                        }
                    }

                    if (selectionMode && uiState.savedSignals.isNotEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("library_selection_bar")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val allVisibleSelected = filtered.isNotEmpty() &&
                                    filtered.all { it.id in activeSelectedIds }
                                TextButton(
                                    onClick = {
                                        selectedIds = if (allVisibleSelected) {
                                            activeSelectedIds - filtered.map { it.id }.toSet()
                                        } else {
                                            activeSelectedIds + filtered.map { it.id }.toSet()
                                        }
                                    },
                                    modifier = Modifier.testTag("library_select_all_button")
                                ) {
                                    Text(if (allVisibleSelected) "Deselect All" else "Select All (${filtered.size})")
                                }

                                Button(
                                    onClick = {
                                        onDeleteSignals(activeSelectedIds)
                                        selectedIds = emptySet()
                                        selectionMode = false
                                    },
                                    enabled = activeSelectedIds.isNotEmpty(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    ),
                                    modifier = Modifier.testTag("library_delete_selected_button")
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Delete (${activeSelectedIds.size})")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Unsaved Discoveries from manual scan (when auto-save is off or strongest-only skipped weaker peaks)
        if (unsavedDiscoveries.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, AmberPeak.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Scan Discoveries (${unsavedDiscoveries.size} unsaved)",
                            style = MaterialTheme.typography.titleSmall,
                            color = AmberPeak
                        )
                        unsavedDiscoveries.take(10).forEach { det ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = String.format(Locale.US, "%.4f MHz • %s", det.freqHz / 1_000_000.0, det.bandLabel),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    Text(
                                        text = String.format(Locale.US, "SNR +%.1f dB (%s)", det.snrDb, det.quality.label),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(
                                    onClick = { onSaveDetectedManually(det) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Save")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Search, Filter & Sort Controls
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search MHz or band (e.g. 433, FM, Airband)") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("library_search_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LibraryFilter.entries.forEach { f ->
                        FilterChip(
                            selected = activeFilter == f,
                            onClick = { activeFilter = f },
                            label = { Text(f.label) }
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    LibrarySort.entries.forEach { sort ->
                        FilterChip(
                            selected = activeSort == sort,
                            onClick = { activeSort = sort },
                            label = { Text("Sort: ${sort.label}") }
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Radar,
                            contentDescription = null,
                            tint = CyanElectric,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = if (uiState.savedSignals.isEmpty()) "No Saved Signals Yet" else "No Matching Signals",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (uiState.savedSignals.isEmpty()) {
                                "Run a Min→Max Scan to sweep from lowest to highest frequency and auto-save signals here."
                            } else {
                                "Try clearing your search filter."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { entry ->
                val isSelected = entry.id in activeSelectedIds
                SavedSignalCard(
                    entry = entry,
                    selectionMode = selectionMode,
                    isSelected = isSelected,
                    onToggleSelect = {
                        selectedIds = if (isSelected) {
                            activeSelectedIds - entry.id
                        } else {
                            activeSelectedIds + entry.id
                        }
                    },
                    onTune = { onTuneSignal(entry) },
                    onTogglePin = { onTogglePin(entry.id) },
                    onDelete = { onDeleteSignal(entry.id) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    if (showManageDialog) {
        AlertDialog(
            onDismissRequest = { showManageDialog = false },
            title = { Text("Manage Saved Signals") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Choose how to clean up your ${uiState.savedSignals.size} saved signal(s):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (uiState.savedSignals.size > 1) {
                        FilledTonalButton(
                            onClick = {
                                onKeepOnlyStrongest()
                                showManageDialog = false
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dialog_keep_strongest_button")
                        ) {
                            Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Keep Only Strongest Signal")
                        }
                    }
                    if (uiState.savedSignals.any { !it.isPinned }) {
                        OutlinedButton(
                            onClick = {
                                onClearUnpinned()
                                showManageDialog = false
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dialog_clear_unpinned_button")
                        ) {
                            Text("Clear Unpinned Signals")
                        }
                    }
                    Button(
                        onClick = {
                            onClearAllSignals()
                            selectionMode = false
                            selectedIds = emptySet()
                            showManageDialog = false
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dialog_delete_all_button")
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Delete All (${uiState.savedSignals.size})")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showManageDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showClearAllDialog) {
        val pinnedCount = uiState.savedSignals.count { it.isPinned }
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            title = { Text("Clear All Library Items?") },
            text = {
                Text(
                    text = buildString {
                        append("Remove all ${uiState.savedSignals.size} saved signal(s)")
                        if (unsavedDiscoveries.isNotEmpty()) {
                            append(" and ${unsavedDiscoveries.size} scan discovery item(s)")
                        }
                        append(" from the library?")
                        if (pinnedCount > 0) {
                            append(" This includes $pinnedCount pinned signal(s).")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onClearAllSignals()
                        selectionMode = false
                        selectedIds = emptySet()
                        showClearAllDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_clear_all_button")
                ) {
                    Text("Clear All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SavedSignalCard(
    entry: SavedSignalEntry,
    selectionMode: Boolean,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onTune: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit
) {
    val qualityColors = when (entry.quality) {
        SignalQuality.STRONG -> EmeraldContainer to EmeraldLive
        SignalQuality.GOOD -> CyanContainer to CyanElectric
        SignalQuality.FAIR -> AmberContainer to AmberPeak
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            when {
                selectionMode && isSelected -> CyanElectric
                entry.isPinned -> AmberPeak.copy(alpha = 0.55f)
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selectionMode) {
                    Modifier.clickable(onClick = onToggleSelect)
                } else {
                    Modifier
                }
            )
            .testTag("saved_signal_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (selectionMode) {
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { onToggleSelect() },
                            modifier = Modifier.testTag("select_signal_${entry.id}")
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (entry.freqHz < 2_000_000L) {
                                String.format(Locale.US, "%.1f kHz", entry.freqHz / 1_000.0)
                            } else {
                                String.format(Locale.US, "%.4f MHz", entry.freqHz / 1_000_000.0)
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            color = CyanElectric
                        )
                        Text(
                            text = entry.bandLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    color = qualityColors.first,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "${entry.quality.label.uppercase()} • +${String.format(Locale.US, "%.1f", entry.snrDb)} dB",
                        style = MaterialTheme.typography.labelSmall,
                        color = qualityColors.second,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = String.format(
                        Locale.US,
                        "Peak %.1f dBFS • Hits %d • %s",
                        entry.peakDbFs,
                        entry.hitCount,
                        entry.sourceLabel
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )

                if (!selectionMode) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalButton(
                            onClick = onTune,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text("Tune")
                        }
                        IconButton(
                            onClick = onTogglePin,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = if (entry.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                contentDescription = if (entry.isPinned) "Unpin signal" else "Pin signal",
                                tint = if (entry.isPinned) AmberPeak else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("delete_signal_${entry.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete saved signal",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}
