package com.example.sdr.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.sdr.driver.RtlSdrDeviceRegistry
import com.example.sdr.dsp.WaterfallColormaps
import com.example.sdr.model.DemodMode
import com.example.sdr.model.DirectSamplingMode
import com.example.sdr.model.WaterfallColormap
import com.example.sdr.model.WindowType
import com.example.sdr.ui.SdrUiState
import com.example.ui.theme.AmberPeak
import com.example.ui.theme.CyanElectric
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

@Composable
fun SweepAndRfScreen(
    uiState: SdrUiState,
    onStartScan: (minHz: Long, maxHz: Long, minSnrDb: Float, autoSave: Boolean, onlyStrongest: Boolean, continuous: Boolean) -> Unit,
    onStopScan: () -> Unit,
    onUpdateScanConfig: (minHz: Long, maxHz: Long, minSnrDb: Float, autoSave: Boolean, onlyStrongest: Boolean, continuous: Boolean) -> Unit,
    onApplySweep: (startHz: Long, stopHz: Long, overlap: Float, dwell: Int, bins: Int) -> Unit,
    onSetSampleRate: (Int) -> Unit,
    onSetFftSize: (Int) -> Unit,
    onSetWindowType: (WindowType) -> Unit,
    onSetColormap: (WaterfallColormap) -> Unit,
    onSetManualGainMode: (Boolean) -> Unit,
    onSetGainTenthsDb: (Int) -> Unit,
    onSetRtlAgc: (Boolean) -> Unit,
    onSetBiasTee: (Boolean) -> Unit,
    onSetDirectSampling: (DirectSamplingMode) -> Unit,
    onSetPpm: (Int) -> Unit,
    onSetSmoothing: (Float) -> Unit,
    onSetShowPeakHold: (Boolean) -> Unit,
    onSetShowAverage: (Boolean) -> Unit,
    onSetDbRange: (Float, Float) -> Unit,
    onSetAudioEnabled: (Boolean) -> Unit,
    onSetDemodMode: (DemodMode) -> Unit,
    onSetAudioVolume: (Float) -> Unit,
    onSetAudioSquelch: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val s = uiState.settings
    val scroll = rememberScrollState()

    var scanMinMhzText by remember(s.scanConfig.minFreqHz) {
        mutableStateOf(formatMhzInput(s.scanConfig.minFreqHz))
    }
    var scanMaxMhzText by remember(s.scanConfig.maxFreqHz) {
        mutableStateOf(formatMhzInput(s.scanConfig.maxFreqHz))
    }
    var scanMinSnr by remember(s.scanConfig.minSnrDb) {
        mutableFloatStateOf(s.scanConfig.minSnrDb)
    }
    var scanAutoSave by remember(s.scanConfig.autoSaveFairSignals) {
        mutableStateOf(s.scanConfig.autoSaveFairSignals)
    }
    var scanOnlyStrongest by remember(s.scanConfig.onlySaveStrongest) {
        mutableStateOf(s.scanConfig.onlySaveStrongest)
    }
    var scanContinuous by remember(s.scanConfig.continuousLoop) {
        mutableStateOf(s.scanConfig.continuousLoop)
    }

    var startMhzText by remember(s.sweepConfig.startFreqHz) {
        mutableStateOf(formatMhzInput(s.sweepConfig.startFreqHz))
    }
    var stopMhzText by remember(s.sweepConfig.stopFreqHz) {
        mutableStateOf(formatMhzInput(s.sweepConfig.stopFreqHz))
    }
    var overlapRatio by remember(s.sweepConfig.overlapRatio) {
        mutableFloatStateOf(s.sweepConfig.overlapRatio)
    }
    var dwellBuffers by remember(s.sweepConfig.dwellBuffers) {
        mutableIntStateOf(s.sweepConfig.dwellBuffers)
    }
    var displayBins by remember(s.sweepConfig.displayBins) {
        mutableIntStateOf(s.sweepConfig.displayBins)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Full-Band Min -> Max Signal Scanner
        SectionCard(
            title = "Full-Band Signal Scanner (Min → Max)",
            icon = Icons.Default.Search
        ) {
            val minMhz = scanMinMhzText.replace(',', '.').trim().toDoubleOrNull()
            val maxMhz = scanMaxMhzText.replace(',', '.').trim().toDoubleOrNull()
            val validScan = minMhz != null && maxMhz != null &&
                minMhz >= 0.1 && maxMhz <= 1766.0 && (maxMhz - minMhz) >= 0.5

            Text("Quick Span Presets", style = MaterialTheme.typography.bodySmall)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    Triple("NESDR SMArt v5 (0.1–1750)", "0.100", "1750.00"),
                    Triple("VHF/UHF (25–1750)", "25.00", "1750.00"),
                    Triple("HF Q-Branch (0.1–25)", "0.100", "25.00"),
                    Triple("AM (535–1705 kHz)", "0.535", "1.705"),
                    Triple("FM (88–108 MHz)", "88.00", "108.00"),
                    Triple("RTL Min→Max (24–1766)", "24.00", "1766.00"),
                    Triple("VHF (30–300)", "30.00", "300.00"),
                    Triple("UHF (300–1000)", "300.00", "1000.00")
                ).forEach { (label, lo, hi) ->
                    FilterChip(
                        selected = scanMinMhzText == lo && scanMaxMhzText == hi,
                        onClick = {
                            scanMinMhzText = lo
                            scanMaxMhzText = hi
                            onUpdateScanConfig(
                                (lo.toDouble() * 1_000_000.0).toLong(),
                                (hi.toDouble() * 1_000_000.0).toLong(),
                                scanMinSnr,
                                scanAutoSave,
                                scanOnlyStrongest,
                                scanContinuous
                            )
                        },
                        label = { Text(label) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = scanMinMhzText,
                    onValueChange = { scanMinMhzText = it },
                    label = { Text("Min Freq (MHz)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("scan_min_input")
                )
                OutlinedTextField(
                    value = scanMaxMhzText,
                    onValueChange = { scanMaxMhzText = it },
                    label = { Text("Max Freq (MHz)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("scan_max_input")
                )
            }
            if (!validScan) {
                Text(
                    text = "Enter 0.1 – 1766.0 MHz with at least a 0.5 MHz scan span.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-Save Fair Signals to Library", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "Automatically saves detected peaks ≥ ${scanMinSnr.roundToInt()} dB SNR into Saved Library",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = scanAutoSave,
                    onCheckedChange = {
                        scanAutoSave = it
                        if (!it) scanOnlyStrongest = false
                        val effMinHz = if (validScan && minMhz != null) (minMhz * 1_000_000.0).toLong() else s.scanConfig.minFreqHz
                        val effMaxHz = if (validScan && maxMhz != null) (maxMhz * 1_000_000.0).toLong() else s.scanConfig.maxFreqHz
                        onUpdateScanConfig(
                            effMinHz,
                            effMaxHz,
                            scanMinSnr,
                            it,
                            if (!it) false else scanOnlyStrongest,
                            scanContinuous
                        )
                    },
                    modifier = Modifier.testTag("auto_save_signals_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Only Save Strongest Signal", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "Saves only the single strongest peak (highest SNR) from each scan pass",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = scanOnlyStrongest,
                    onCheckedChange = { enabled ->
                        scanOnlyStrongest = enabled
                        if (enabled) scanAutoSave = true
                        val effMinHz = if (validScan && minMhz != null) (minMhz * 1_000_000.0).toLong() else s.scanConfig.minFreqHz
                        val effMaxHz = if (validScan && maxMhz != null) (maxMhz * 1_000_000.0).toLong() else s.scanConfig.maxFreqHz
                        onUpdateScanConfig(
                            effMinHz,
                            effMaxHz,
                            scanMinSnr,
                            if (enabled) true else scanAutoSave,
                            enabled,
                            scanContinuous
                        )
                    },
                    modifier = Modifier.testTag("only_save_strongest_switch")
                )
            }

            Text(
                text = "Fair Signal Detection Threshold: +${scanMinSnr.roundToInt()} dB SNR above noise floor",
                style = MaterialTheme.typography.bodyMedium
            )
            Slider(
                value = scanMinSnr,
                onValueChange = { scanMinSnr = it },
                onValueChangeFinished = {
                    val effMinHz = if (validScan && minMhz != null) (minMhz * 1_000_000.0).toLong() else s.scanConfig.minFreqHz
                    val effMaxHz = if (validScan && maxMhz != null) (maxMhz * 1_000_000.0).toLong() else s.scanConfig.maxFreqHz
                    onUpdateScanConfig(
                        effMinHz,
                        effMaxHz,
                        scanMinSnr,
                        scanAutoSave,
                        scanOnlyStrongest,
                        scanContinuous
                    )
                },
                valueRange = 6f..30f,
                modifier = Modifier.testTag("scan_snr_slider")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Continuous Scan Loop", style = MaterialTheme.typography.bodyLarge)
                Switch(
                    checked = scanContinuous,
                    onCheckedChange = {
                        scanContinuous = it
                        val effMinHz = if (validScan && minMhz != null) (minMhz * 1_000_000.0).toLong() else s.scanConfig.minFreqHz
                        val effMaxHz = if (validScan && maxMhz != null) (maxMhz * 1_000_000.0).toLong() else s.scanConfig.maxFreqHz
                        onUpdateScanConfig(
                            effMinHz,
                            effMaxHz,
                            scanMinSnr,
                            scanAutoSave,
                            scanOnlyStrongest,
                            it
                        )
                    }
                )
            }

            if (uiState.scanProgress.isScanning) {
                LinearProgressIndicator(
                    progress = { uiState.scanProgress.progressFraction },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = String.format(
                        Locale.US,
                        "Scanning %.2f MHz • %d found / %d saved",
                        uiState.scanProgress.currentFreqHz / 1_000_000.0,
                        uiState.scanProgress.signalsFoundInPass,
                        uiState.scanProgress.autoSavedInPass
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanElectric
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (validScan && minMhz != null && maxMhz != null) {
                            onStartScan(
                                (minMhz * 1_000_000.0).toLong(),
                                (maxMhz * 1_000_000.0).toLong(),
                                scanMinSnr,
                                scanAutoSave,
                                scanOnlyStrongest,
                                scanContinuous
                            )
                        }
                    },
                    enabled = validScan,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("start_min_max_scan_button")
                ) {
                    Text("Start Min → Max Scan")
                }
                if (uiState.scanProgress.isScanning) {
                    OutlinedButton(onClick = onStopScan) {
                        Text("Stop")
                    }
                }
            }
        }

        // Wideband Frequency Sweep Configuration
        SectionCard(
            title = "Wideband Frequency Sweep",
            icon = Icons.Default.Radar
        ) {
            val startMhz = startMhzText.replace(',', '.').trim().toDoubleOrNull()
            val stopMhz = stopMhzText.replace(',', '.').trim().toDoubleOrNull()
            val validRange = startMhz != null && stopMhz != null &&
                startMhz >= 0.1 && stopMhz <= 1766.0 && (stopMhz - startMhz) >= 0.5

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = startMhzText,
                    onValueChange = { startMhzText = it },
                    label = { Text("Start (MHz)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sweep_start_input")
                )
                OutlinedTextField(
                    value = stopMhzText,
                    onValueChange = { stopMhzText = it },
                    label = { Text("Stop (MHz)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sweep_stop_input")
                )
            }

            if (validRange && startMhz != null && stopMhz != null) {
                val spanHz = (stopMhz - startMhz) * 1_000_000.0
                val stepHz = s.sampleRateHz * (1.0 - overlapRatio)
                val hops = ceil(spanHz / stepHz).toInt().coerceAtLeast(1)
                Text(
                    text = String.format(
                        Locale.US,
                        "Span %.2f MHz • %d tuning hops @ %.2f MSPS • Step %.2f MHz",
                        stopMhz - startMhz,
                        hops,
                        s.sampleRateHz / 1_000_000.0,
                        stepHz / 1_000_000.0
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanElectric
                )
            } else {
                Text(
                    text = "Enter 0.1 – 1766.0 MHz with at least a 0.5 MHz sweep span.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Text(
                text = "Edge Crop Overlap: ${(overlapRatio * 100).roundToInt()}%",
                style = MaterialTheme.typography.bodyMedium
            )
            Slider(
                value = overlapRatio,
                onValueChange = { overlapRatio = it },
                valueRange = 0.05f..0.40f
            )

            Text(
                text = "Dwell Averaging: $dwellBuffers FFT frames/hop",
                style = MaterialTheme.typography.bodyMedium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 2, 3, 4).forEach { d ->
                    FilterChip(
                        selected = dwellBuffers == d,
                        onClick = { dwellBuffers = d },
                        label = { Text("${d}x") }
                    )
                }
            }

            Text(
                text = "Composite Resolution Bins",
                style = MaterialTheme.typography.bodyMedium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(512, 1024, 2048).forEach { bins ->
                    FilterChip(
                        selected = displayBins == bins,
                        onClick = { displayBins = bins },
                        label = { Text("$bins") }
                    )
                }
            }

            Button(
                onClick = {
                    if (validRange && startMhz != null && stopMhz != null) {
                        onApplySweep(
                            (startMhz * 1_000_000.0).toLong(),
                            (stopMhz * 1_000_000.0).toLong(),
                            overlapRatio,
                            dwellBuffers,
                            displayBins
                        )
                    }
                },
                enabled = validRange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("apply_sweep_button")
            ) {
                Text("Apply & Activate Sweep Mode")
            }
        }

        // Audio Demodulator Output Settings
        SectionCard(
            title = "Audio Demodulator Output",
            icon = Icons.AutoMirrored.Filled.VolumeUp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Live Audio Playback (48 kHz)", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "Demodulates signal at marker M1 (or center) during Live Span mode",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = s.audioConfig.enabled,
                    onCheckedChange = onSetAudioEnabled,
                    modifier = Modifier.testTag("settings_audio_switch")
                )
            }

            Text("Demodulation Mode", style = MaterialTheme.typography.bodyMedium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DemodMode.entries.forEach { mode ->
                    FilterChip(
                        selected = s.audioConfig.demodMode == mode,
                        onClick = { onSetDemodMode(mode) },
                        label = {
                            val bwKhz = mode.rfBandwidthHz / 1000f
                            val bwLabel = if (bwKhz >= 10f) "${bwKhz.roundToInt()} kHz" else String.format(Locale.US, "%.1f kHz", bwKhz)
                            Text("${mode.label} ($bwLabel)")
                        },
                        modifier = Modifier.testTag("settings_demod_${mode.name.lowercase()}")
                    )
                }
            }

            Text(
                text = "Audio Gain / Volume: ${(s.audioConfig.volume * 100f).roundToInt()}%",
                style = MaterialTheme.typography.bodyMedium
            )
            Slider(
                value = s.audioConfig.volume,
                onValueChange = onSetAudioVolume,
                valueRange = 0f..1.5f,
                modifier = Modifier.testTag("settings_audio_volume_slider")
            )

            Text(
                text = "Squelch Threshold: ${s.audioConfig.squelchDbFs.roundToInt()} dBFS",
                style = MaterialTheme.typography.bodyMedium
            )
            Slider(
                value = s.audioConfig.squelchDbFs,
                onValueChange = onSetAudioSquelch,
                valueRange = -120f..-20f,
                modifier = Modifier.testTag("settings_audio_squelch_slider")
            )
        }

        // RF Frontend & Hardware Controls
        SectionCard(
            title = "RTL-SDR Frontend & Gain",
            icon = Icons.Default.Tune
        ) {
            Text("Sample Rate (Bandwidth)", style = MaterialTheme.typography.bodyMedium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RtlSdrDeviceRegistry.supportedSampleRates.forEach { rate ->
                    FilterChip(
                        selected = s.sampleRateHz == rate,
                        onClick = { onSetSampleRate(rate) },
                        label = { Text(String.format(Locale.US, "%.2f MSPS", rate / 1_000_000.0)) },
                        modifier = Modifier.testTag("rate_$rate")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Manual Tuner Gain", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = if (s.manualGainMode) {
                            String.format(Locale.US, "R820T/R828D Step: %.1f dB", s.gainTenthsDb / 10f)
                        } else {
                            "Hardware Auto-Gain active"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = s.manualGainMode,
                    onCheckedChange = onSetManualGainMode,
                    modifier = Modifier.testTag("manual_gain_switch")
                )
            }

            if (s.manualGainMode) {
                Slider(
                    value = s.gainTenthsDb.toFloat(),
                    onValueChange = { onSetGainTenthsDb(it.roundToInt()) },
                    valueRange = 0f..496f,
                    modifier = Modifier.testTag("gain_slider")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("RTL2832U Digital AGC", style = MaterialTheme.typography.bodyLarge)
                Switch(checked = s.rtlAgcEnabled, onCheckedChange = onSetRtlAgc)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Bias-T 4.5V LNA Power (GPIO0)", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "Enable only when powering an active LNA/antenna (RTL-SDR V3/V4/V5)",
                        style = MaterialTheme.typography.bodySmall,
                        color = AmberPeak
                    )
                }
                Switch(
                    checked = s.biasTeeEnabled,
                    onCheckedChange = onSetBiasTee,
                    modifier = Modifier.testTag("bias_tee_switch")
                )
            }

            Text("Direct Sampling (HF 0.1–24/25 MHz)", style = MaterialTheme.typography.bodyMedium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DirectSamplingMode.entries.forEach { mode ->
                    FilterChip(
                        selected = s.directSampling == mode,
                        onClick = { onSetDirectSampling(mode) },
                        label = { Text(mode.label) }
                    )
                }
            }

            Text(
                text = "Crystal Calibration: ${s.ppmCorrection} ppm (0 ppm for 0.5 PPM TCXO)",
                style = MaterialTheme.typography.bodyMedium
            )
            Slider(
                value = s.ppmCorrection.toFloat(),
                onValueChange = { onSetPpm(it.roundToInt()) },
                valueRange = -100f..100f
            )
        }

        // DSP & Waterfall Visualization
        SectionCard(
            title = "FFT DSP & Waterfall Palette",
            icon = Icons.Default.Bolt
        ) {
            Text("FFT Size", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(512, 1024, 2048, 4096).forEach { size ->
                    FilterChip(
                        selected = s.fftSize == size,
                        onClick = { onSetFftSize(size) },
                        label = { Text("$size") },
                        modifier = Modifier.testTag("fft_$size")
                    )
                }
            }

            Text("Window Function", style = MaterialTheme.typography.bodyMedium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WindowType.entries.forEach { w ->
                    FilterChip(
                        selected = s.windowType == w,
                        onClick = { onSetWindowType(w) },
                        label = { Text(w.label) }
                    )
                }
            }

            Text("Waterfall Colormap", style = MaterialTheme.typography.bodyMedium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WaterfallColormap.entries.forEach { cmap ->
                    FilterChip(
                        selected = s.colormap == cmap,
                        onClick = { onSetColormap(cmap) },
                        label = { Text(cmap.label) },
                        modifier = Modifier.testTag("cmap_${cmap.name.lowercase()}")
                    )
                }
            }
            val lut = remember(s.colormap) { WaterfallColormaps.lutFor(s.colormap) }
            val stops = remember(lut) {
                (0..15).map { idx -> Color(lut[(idx * 17).coerceIn(0, 255)]) }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Brush.horizontalGradient(stops))
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Peak Hold Trace", style = MaterialTheme.typography.bodyLarge)
                Switch(checked = s.showPeakHold, onCheckedChange = onSetShowPeakHold)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Long-Term Average Trace", style = MaterialTheme.typography.bodyLarge)
                Switch(checked = s.showAverageTrace, onCheckedChange = onSetShowAverage)
            }

            Text(
                text = "Trace Smoothing Alpha: ${String.format(Locale.US, "%.2f", s.smoothingAlpha)}",
                style = MaterialTheme.typography.bodyMedium
            )
            Slider(
                value = s.smoothingAlpha,
                onValueChange = onSetSmoothing,
                valueRange = 0.1f..1.0f
            )

            Text(
                text = "Dynamic Range: ${s.dbMin.roundToInt()} to ${s.dbMax.roundToInt()} dBFS",
                style = MaterialTheme.typography.bodyMedium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Floor (dBFS)", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = s.dbMin,
                        onValueChange = { onSetDbRange(it, s.dbMax) },
                        valueRange = -125f..-40f
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Ceiling (dBFS)", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = s.dbMax,
                        onValueChange = { onSetDbRange(s.dbMin, it) },
                        valueRange = -35f..0f
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun SectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, contentDescription = null, tint = CyanElectric)
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

private fun formatMhzInput(freqHz: Long): String {
    val mhz = freqHz / 1_000_000.0
    return if (freqHz < 10_000_000L) {
        String.format(Locale.US, "%.3f", mhz)
    } else {
        String.format(Locale.US, "%.2f", mhz)
    }
}
