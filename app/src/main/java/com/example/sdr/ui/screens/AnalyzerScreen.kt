package com.example.sdr.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.sdr.model.AnalyzerMode
import com.example.sdr.model.BandPreset
import com.example.sdr.model.DemodMode
import com.example.sdr.model.DisplaySplitMode
import com.example.sdr.model.SdrConnectionState
import com.example.sdr.model.SpectrumFrame
import com.example.sdr.ui.SdrUiState
import com.example.sdr.ui.components.SpectrumPlotCanvas
import com.example.sdr.ui.components.WaterfallPlotCanvas
import com.example.ui.theme.AmberPeak
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldLive
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun AnalyzerScreen(
    uiState: SdrUiState,
    onToggleStream: () -> Unit,
    onStartMinMaxScan: () -> Unit,
    onStopScan: () -> Unit,
    onNavigateToDrivers: () -> Unit,
    onNavigateToLibrary: () -> Unit,
    onSetMode: (AnalyzerMode) -> Unit,
    onSetCenterFreq: (Long) -> Unit,
    onSetSplitMode: (DisplaySplitMode) -> Unit,
    onApplyPreset: (BandPreset) -> Unit,
    onPlaceMarker: (Long) -> Unit,
    onSnapPeak: () -> Unit,
    onBookmark: () -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomReset: () -> Unit,
    onPanDelta: (Float) -> Unit,
    onResetPeakHold: () -> Unit,
    onToggleAudio: () -> Unit,
    onSetDemodMode: (DemodMode) -> Unit,
    onSetAudioVolume: (Float) -> Unit,
    onSetAudioSquelch: (Float) -> Unit,
    onRetryTcp: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showFreqDialog by remember { mutableStateOf(false) }

    val frame = uiState.latestFrame
    val s = uiState.settings
    val conn = uiState.connectionState

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Connection & Telemetry Header
        ConnectionTelemetryHeader(
            uiState = uiState,
            onOpenFreqDialog = { showFreqDialog = true },
            onToggleAudio = onToggleAudio,
            onToggleStream = onToggleStream,
            onSnapPeak = onSnapPeak,
            onBookmark = onBookmark
        )

        // Mode & View Split Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1.35f)) {
                AnalyzerMode.entries.forEachIndexed { idx, mode ->
                    SegmentedButton(
                        selected = s.analyzerMode == mode,
                        onClick = {
                            if (mode == AnalyzerMode.BAND_SCAN) {
                                if (!uiState.scanProgress.isScanning) {
                                    onStartMinMaxScan()
                                }
                            } else {
                                onSetMode(mode)
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(idx, AnalyzerMode.entries.size),
                        modifier = Modifier.testTag("mode_${mode.name.lowercase()}")
                    ) {
                        Text(
                            text = when (mode) {
                                AnalyzerMode.LIVE_SPAN -> "Live"
                                AnalyzerMode.WIDEBAND_SWEEP -> "Sweep"
                                AnalyzerMode.BAND_SCAN -> "Scan"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1.15f)) {
                DisplaySplitMode.entries.forEachIndexed { idx, split ->
                    SegmentedButton(
                        selected = uiState.splitMode == split,
                        onClick = { onSetSplitMode(split) },
                        shape = SegmentedButtonDefaults.itemShape(idx, DisplaySplitMode.entries.size),
                        modifier = Modifier.testTag("split_${split.name.lowercase()}")
                    ) {
                        Text(
                            text = when (split) {
                                DisplaySplitMode.SPLIT -> "Split"
                                DisplaySplitMode.SPECTRUM_ONLY -> "Spec"
                                DisplaySplitMode.WATERFALL_ONLY -> "Fall"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }

        if (s.analyzerMode == AnalyzerMode.BAND_SCAN || uiState.scanProgress.isScanning) {
            ScanProgressBanner(
                uiState = uiState,
                onStopScan = onStopScan,
                onOpenLibrary = onNavigateToLibrary
            )
        }

        // Marker + Zoom Telemetry Strip
        MarkerAndZoomStrip(
            frame = frame,
            markerFreqHz = uiState.markerFreqHz,
            zoomFactor = uiState.zoomFactor,
            fps = uiState.fps,
            onZoomIn = onZoomIn,
            onZoomOut = onZoomOut,
            onZoomReset = onZoomReset,
            onResetPeakHold = onResetPeakHold
        )

        if (s.audioConfig.enabled) {
            AudioDemodBar(
                uiState = uiState,
                onSetDemodMode = onSetDemodMode,
                onSetVolume = onSetAudioVolume,
                onSetSquelch = onSetAudioSquelch
            )
        }

        // Main Spectrum & Waterfall Area
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (frame == null) {
                when (conn) {
                    SdrConnectionState.Disconnected -> {
                        EmptyStandbyCard(
                            usbDeviceCount = uiState.usbDevices.size,
                            onConnectDrivers = onNavigateToDrivers
                        )
                    }
                    is SdrConnectionState.Connecting -> {
                        ConnectingStatusCard(
                            detail = conn.detail,
                            onOpenDrivers = onNavigateToDrivers
                        )
                    }
                    is SdrConnectionState.Error -> {
                        ConnectionErrorCard(
                            message = conn.message,
                            host = s.tcpHost,
                            port = s.tcpPort,
                            onRetryTcp = onRetryTcp,
                            onOpenDrivers = onNavigateToDrivers
                        )
                    }
                    is SdrConnectionState.Connected -> {
                        ConnectingStatusCard(
                            detail = "Starting ${conn.deviceLabel} I/Q stream...",
                            onOpenDrivers = onNavigateToDrivers
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (uiState.splitMode != DisplaySplitMode.WATERFALL_ONLY) {
                        SpectrumPlotCanvas(
                            frame = frame,
                            dbMin = s.dbMin,
                            dbMax = s.dbMax,
                            showPeakHold = s.showPeakHold,
                            showAverage = s.showAverageTrace,
                            markerFreqHz = uiState.markerFreqHz,
                            zoomFactor = uiState.zoomFactor,
                            panFraction = uiState.panFraction,
                            onPlaceMarker = onPlaceMarker,
                            onPanDelta = onPanDelta,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(if (uiState.splitMode == DisplaySplitMode.SPLIT) 0.52f else 1f)
                        )
                    }

                    if (uiState.splitMode != DisplaySplitMode.SPECTRUM_ONLY) {
                        WaterfallPlotCanvas(
                            bitmap = uiState.waterfallBitmap,
                            frame = frame,
                            colormap = s.colormap,
                            dbMin = s.dbMin,
                            dbMax = s.dbMax,
                            markerFreqHz = uiState.markerFreqHz,
                            zoomFactor = uiState.zoomFactor,
                            panFraction = uiState.panFraction,
                            onPlaceMarker = onPlaceMarker,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(if (uiState.splitMode == DisplaySplitMode.SPLIT) 0.48f else 1f)
                        )
                    }
                }
            }
        }

        // Quick Band Presets Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            uiState.presets.forEach { preset ->
                val isSelected = if (s.analyzerMode == AnalyzerMode.WIDEBAND_SWEEP &&
                    preset.mode == AnalyzerMode.WIDEBAND_SWEEP
                ) {
                    s.sweepConfig.startFreqHz == preset.startFreqHz &&
                        s.sweepConfig.stopFreqHz == preset.stopFreqHz
                } else {
                    s.analyzerMode == preset.mode && s.centerFreqHz == preset.centerFreqHz
                }
                FilterChip(
                    selected = isSelected,
                    onClick = { onApplyPreset(preset) },
                    label = {
                        Text(
                            text = preset.name,
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    modifier = Modifier.testTag("preset_${preset.id}")
                )
            }
        }
    }

    if (showFreqDialog) {
        FrequencyTuneDialog(
            currentFreqMhz = s.centerFreqHz / 1_000_000.0,
            onDismiss = { showFreqDialog = false },
            onConfirmMhz = { mhz ->
                onSetCenterFreq((mhz * 1_000_000.0).toLong())
                showFreqDialog = false
            }
        )
    }
}

@Composable
private fun ConnectionTelemetryHeader(
    uiState: SdrUiState,
    onOpenFreqDialog: () -> Unit,
    onToggleAudio: () -> Unit,
    onToggleStream: () -> Unit,
    onSnapPeak: () -> Unit,
    onBookmark: () -> Unit
) {
    val s = uiState.settings
    val conn = uiState.connectionState

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val badgeBg = if (conn is SdrConnectionState.Connected) {
                    EmeraldContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
                val badgeText = if (conn is SdrConnectionState.Connected) {
                    EmeraldLive
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                val badgeLabel = when (conn) {
                    is SdrConnectionState.Connected -> "${conn.sourceType.label} • ${conn.tunerType.displayName}"
                    is SdrConnectionState.Connecting -> conn.detail
                    is SdrConnectionState.Error -> "ERROR: ${conn.message}"
                    SdrConnectionState.Disconnected -> "STANDBY • NO HARDWARE CONNECTED"
                }

                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = onToggleAudio,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("audio_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (s.audioConfig.enabled) {
                                Icons.AutoMirrored.Filled.VolumeUp
                            } else {
                                Icons.AutoMirrored.Filled.VolumeOff
                            },
                            contentDescription = if (s.audioConfig.enabled) {
                                "Mute audio output"
                            } else {
                                "Enable audio output"
                            },
                            tint = if (s.audioConfig.enabled) {
                                EmeraldLive
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    IconButton(
                        onClick = onSnapPeak,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("snap_peak_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CenterFocusStrong,
                            contentDescription = "Snap marker to peak",
                            tint = AmberPeak
                        )
                    }
                    IconButton(
                        onClick = onBookmark,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("bookmark_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.BookmarkAdd,
                            contentDescription = "Bookmark current frequency",
                            tint = CyanElectric
                        )
                    }
                    FilledTonalIconButton(
                        onClick = onToggleStream,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (uiState.isStreaming) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (uiState.isStreaming) "Pause stream" else "Start stream"
                        )
                    }
                }
            }

            // Primary Frequency Readout Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenFreqDialog() }
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = when (s.analyzerMode) {
                            AnalyzerMode.LIVE_SPAN -> if (s.centerFreqHz < 2_000_000L) {
                                String.format(Locale.US, "%.1f kHz", s.centerFreqHz / 1_000.0)
                            } else {
                                String.format(Locale.US, "%.4f MHz", s.centerFreqHz / 1_000_000.0)
                            }
                            AnalyzerMode.WIDEBAND_SWEEP -> if (s.sweepConfig.stopFreqHz < 3_000_000L) {
                                String.format(
                                    Locale.US,
                                    "%.0f – %.0f kHz",
                                    s.sweepConfig.startFreqHz / 1_000.0,
                                    s.sweepConfig.stopFreqHz / 1_000.0
                                )
                            } else {
                                String.format(
                                    Locale.US,
                                    "%.2f – %.2f MHz",
                                    s.sweepConfig.startFreqHz / 1_000_000.0,
                                    s.sweepConfig.stopFreqHz / 1_000_000.0
                                )
                            }
                            AnalyzerMode.BAND_SCAN -> String.format(
                                Locale.US,
                                "%.1f – %.1f MHz",
                                s.scanConfig.minFreqHz / 1_000_000.0,
                                s.scanConfig.maxFreqHz / 1_000_000.0
                            )
                        },
                        style = MaterialTheme.typography.displaySmall,
                        color = CyanElectric,
                        modifier = Modifier.testTag("primary_freq_readout")
                    )
                    Text(
                        text = when (s.analyzerMode) {
                            AnalyzerMode.LIVE_SPAN -> String.format(
                                Locale.US,
                                "Span %.2f MSPS • FFT %d • Gain %s (Tap to tune)",
                                s.sampleRateHz / 1_000_000.0,
                                s.fftSize,
                                if (s.manualGainMode) String.format(Locale.US, "%.1f dB", s.gainTenthsDb / 10f) else "AGC"
                            )
                            AnalyzerMode.WIDEBAND_SWEEP -> {
                                val spanMhz = s.sweepConfig.spanHz / 1_000_000.0
                                String.format(
                                    Locale.US,
                                    "Sweep %.1f MHz • Pass #%d • %.1f MHz/s",
                                    spanMhz,
                                    uiState.latestFrame?.sweepPass ?: 0L,
                                    uiState.latestFrame?.sweepSpeedMhzPerSec ?: 0f
                                )
                            }
                            AnalyzerMode.BAND_SCAN -> String.format(
                                Locale.US,
                                "Min→Max Scan • ≥%.0f dB SNR • Auto-save %s%s",
                                s.scanConfig.minSnrDb,
                                if (s.scanConfig.autoSaveFairSignals) "ON" else "OFF",
                                if (s.scanConfig.onlySaveStrongest) " (Strongest only)" else ""
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ScanProgressBanner(
    uiState: SdrUiState,
    onStopScan: () -> Unit,
    onOpenLibrary: () -> Unit
) {
    val p = uiState.scanProgress
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, CyanElectric.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("scan_progress_banner")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (p.isScanning) {
                            String.format(
                                Locale.US,
                                "Scanning %.2f MHz (%d%%)",
                                p.currentFreqHz / 1_000_000.0,
                                (p.progressFraction * 100f).roundToInt()
                            )
                        } else {
                            p.completedMessage ?: "Scan idle"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanElectric,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${p.signalsFoundInPass} fair+ signals • ${p.autoSavedInPass} saved • Library: ${uiState.savedSignals.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = onOpenLibrary,
                        modifier = Modifier.testTag("scan_banner_library_button")
                    ) {
                        Text("Library")
                    }
                    if (p.isScanning) {
                        OutlinedButton(
                            onClick = onStopScan,
                            modifier = Modifier.testTag("stop_scan_button")
                        ) {
                            Text("Stop")
                        }
                    }
                }
            }
            LinearProgressIndicator(
                progress = { p.progressFraction },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun MarkerAndZoomStrip(
    frame: SpectrumFrame?,
    markerFreqHz: Long?,
    zoomFactor: Float,
    fps: Float,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomReset: () -> Unit,
    onResetPeakHold: () -> Unit
) {
    val activeFreq = markerFreqHz ?: frame?.peakFreqHz
    val markerPower = if (frame != null && activeFreq != null) {
        val span = (frame.stopFreqHz - frame.startFreqHz).coerceAtLeast(1L)
        val frac = ((activeFreq - frame.startFreqHz).toDouble() / span.toDouble()).coerceIn(0.0, 1.0)
        val idx = (frac * (frame.binsDbFs.size - 1)).toInt().coerceIn(0, frame.binsDbFs.lastIndex)
        frame.binsDbFs[idx]
    } else null

    val snr = if (markerPower != null && frame != null) {
        markerPower - frame.noiseFloorDbFs
    } else null

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (activeFreq != null && markerPower != null) {
                    val freqStr = if (activeFreq < 2_000_000L) {
                        String.format(Locale.US, "%.1f kHz", activeFreq / 1_000.0)
                    } else {
                        String.format(Locale.US, "%.3f MHz", activeFreq / 1_000_000.0)
                    }
                    String.format(
                        Locale.US,
                        "M1 %s • %.1f dBFS (SNR +%.1f dB)",
                        freqStr,
                        markerPower,
                        snr ?: 0f
                    )
                } else {
                    "Tap plot to place M1 marker"
                },
                style = MaterialTheme.typography.labelMedium,
                color = AmberPeak,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (frame != null) {
                    String.format(
                        Locale.US,
                        "RBW %.1f kHz • Floor %.1f dBFS • %.0f FPS",
                        frame.rbwHz / 1000f,
                        frame.noiseFloorDbFs,
                        fps
                    )
                } else {
                    "Ready for I/Q stream"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onZoomOut,
                modifier = Modifier.testTag("zoom_out_button")
            ) {
                Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out", modifier = Modifier.size(18.dp))
            }
            TextButton(
                onClick = onZoomReset,
                modifier = Modifier.testTag("zoom_reset_button")
            ) {
                Text(
                    text = "${zoomFactor.roundToInt()}x",
                    style = MaterialTheme.typography.labelMedium
                )
            }
            IconButton(
                onClick = onZoomIn,
                modifier = Modifier.testTag("zoom_in_button")
            ) {
                Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in", modifier = Modifier.size(18.dp))
            }
            IconButton(
                onClick = onResetPeakHold,
                modifier = Modifier.testTag("reset_peak_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Reset peak hold", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun AudioDemodBar(
    uiState: SdrUiState,
    onSetDemodMode: (DemodMode) -> Unit,
    onSetVolume: (Float) -> Unit,
    onSetSquelch: (Float) -> Unit
) {
    val s = uiState.settings
    val audio = s.audioConfig
    val targetHz = uiState.markerFreqHz ?: s.centerFreqHz
    val offsetHz = kotlin.math.abs(targetHz - s.centerFreqHz)
    val inLiveSpan = s.analyzerMode == AnalyzerMode.LIVE_SPAN
    val inSpanWindow = offsetHz <= (s.sampleRateHz * 0.48).toLong()
    val squelchOpen = inLiveSpan && inSpanWindow && uiState.channelPowerDbFs >= audio.squelchDbFs

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, EmeraldLive.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("audio_demod_bar")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        !inLiveSpan -> "Audio paused (Live Span only)"
                        !inSpanWindow -> "M1 outside live span — recenter to listen"
                        else -> {
                            val freqStr = if (targetHz < 2_000_000L) {
                                String.format(Locale.US, "%.1f kHz", targetHz / 1_000.0)
                            } else {
                                String.format(Locale.US, "%.3f MHz", targetHz / 1_000_000.0)
                            }
                            "Audio → $freqStr (${audio.demodMode.label})"
                        }
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (squelchOpen) EmeraldLive else AmberPeak,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = if (squelchOpen) EmeraldContainer else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "%.0f dBFS • %s",
                            uiState.channelPowerDbFs,
                            if (squelchOpen) "OPEN" else "SQL"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (squelchOpen) EmeraldLive else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DemodMode.entries.forEach { mode ->
                    FilterChip(
                        selected = audio.demodMode == mode,
                        onClick = { onSetDemodMode(mode) },
                        label = {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.testTag("audio_demod_${mode.name.lowercase()}")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Vol ${(audio.volume * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = audio.volume,
                        onValueChange = onSetVolume,
                        valueRange = 0f..1.5f,
                        modifier = Modifier.testTag("analyzer_audio_volume_slider")
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Squelch ${audio.squelchDbFs.roundToInt()} dBFS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = audio.squelchDbFs,
                        onValueChange = onSetSquelch,
                        valueRange = -120f..-20f,
                        modifier = Modifier.testTag("analyzer_audio_squelch_slider")
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyStandbyCard(
    usbDeviceCount: Int,
    onConnectDrivers: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.GraphicEq,
                contentDescription = null,
                tint = CyanElectric,
                modifier = Modifier.size(34.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "RTL-SDR Spectrum & Waterfall Ready",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Attach an RTL2832U dongle via USB OTG ($usbDeviceCount detected) or connect an rtl_tcp server to start live RF streaming.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onConnectDrivers,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("standby_connect_drivers_button")
            ) {
                Icon(Icons.Default.Usb, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Connect USB OTG / RTL-TCP", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ConnectingStatusCard(
    detail: String,
    onOpenDrivers: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, CyanElectric.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxSize()
            .testTag("connecting_status_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator(
                color = CyanElectric,
                modifier = Modifier.size(34.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenDrivers) {
                Text("Source Settings")
            }
        }
    }
}

@Composable
private fun ConnectionErrorCard(
    message: String,
    host: String,
    port: Int,
    onRetryTcp: () -> Unit,
    onOpenDrivers: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxSize()
            .testTag("connection_error_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.WarningAmber,
                contentDescription = "Connection error",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Stream Connection Failed",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.error
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "RTL-TCP tip: run 'rtl_tcp -a 0.0.0.0 -p $port' on your host, use 127.0.0.1 for on-device USB driver apps, or 10.0.2.2 from an emulator.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onRetryTcp,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("retry_tcp_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Retry $host")
                }
                FilledTonalButton(
                    onClick = onOpenDrivers,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Source Settings")
                }
            }
        }
    }
}

@Composable
private fun FrequencyTuneDialog(
    currentFreqMhz: Double,
    onDismiss: () -> Unit,
    onConfirmMhz: (Double) -> Unit
) {
    var text by remember { mutableStateOf(String.format(Locale.US, "%.4f", currentFreqMhz)) }
    val parsed = text.replace(',', '.').trim().toDoubleOrNull()
    val valid = parsed != null && parsed in 0.1..1766.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tune Center Frequency") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Enter center frequency in MHz (0.1 – 1766.0 MHz; <24 MHz uses Q-branch HF direct sampling).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Frequency (MHz)") },
                    singleLine = true,
                    isError = !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("freq_input_field")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (parsed != null) onConfirmMhz(parsed) },
                enabled = valid,
                modifier = Modifier.testTag("confirm_tune_button")
            ) {
                Text("Tune")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
