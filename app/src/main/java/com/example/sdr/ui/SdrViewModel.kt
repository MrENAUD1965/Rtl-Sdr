package com.example.sdr.ui

import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.sdr.data.SdrPreferencesRepository
import com.example.sdr.driver.RtlSdrDeviceRegistry
import com.example.sdr.driver.RtlSdrUsbDriver
import com.example.sdr.driver.RtlTcpClient
import com.example.sdr.driver.SdrSource
import com.example.sdr.dsp.SdrAudioPlayer
import com.example.sdr.dsp.SpectrumSweepController
import com.example.sdr.dsp.WaterfallBuffer
import com.example.sdr.model.AnalyzerMode
import com.example.sdr.model.BandPreset
import com.example.sdr.model.DemodMode
import com.example.sdr.model.DetectedSignal
import com.example.sdr.model.DirectSamplingMode
import com.example.sdr.model.DisplaySplitMode
import com.example.sdr.model.FrequencyBookmark
import com.example.sdr.model.SavedSignalEntry
import com.example.sdr.model.ScanConfig
import com.example.sdr.model.ScanProgress
import com.example.sdr.model.SdrConnectionState
import com.example.sdr.model.SdrSettings
import com.example.sdr.model.SdrSourceType
import com.example.sdr.model.SignalQuality
import com.example.sdr.model.SpectrumFrame
import com.example.sdr.model.SweepConfig
import com.example.sdr.model.UsbDeviceDescriptorInfo
import com.example.sdr.model.WaterfallColormap
import com.example.sdr.model.WindowType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

data class SdrUiState(
    val settings: SdrSettings = SdrSettings(),
    val connectionState: SdrConnectionState = SdrConnectionState.Disconnected,
    val isStreaming: Boolean = false,
    val latestFrame: SpectrumFrame? = null,
    val waterfallBitmap: ImageBitmap? = null,
    val usbDevices: List<UsbDeviceDescriptorInfo> = emptyList(),
    val bookmarks: List<FrequencyBookmark> = emptyList(),
    val savedSignals: List<SavedSignalEntry> = emptyList(),
    val recentScanSignals: List<DetectedSignal> = emptyList(),
    val scanProgress: ScanProgress = ScanProgress(),
    val presets: List<BandPreset> = SdrPreferencesRepository.builtInPresets,
    val markerFreqHz: Long? = null,
    val zoomFactor: Float = 1f,
    val panFraction: Float = 0f,
    val splitMode: DisplaySplitMode = DisplaySplitMode.SPLIT,
    val fps: Float = 0f,
    val channelPowerDbFs: Float = -110f,
    val statusMessage: String? = null
)

class SdrViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = SdrPreferencesRepository(application)
    private val usbManager = application.getSystemService(Context.USB_SERVICE) as UsbManager
    private val sweepController = SpectrumSweepController()
    private val waterfallBuffer = WaterfallBuffer(width = 512, height = 160)
    private val audioPlayer = SdrAudioPlayer(48_000)

    private val _uiState = MutableStateFlow(SdrUiState())
    val uiState: StateFlow<SdrUiState> = _uiState.asStateFlow()

    private var activeSource: SdrSource? = null
    private var connectJob: Job? = null
    private var streamJob: Job? = null
    private var lastFrameTimestampMs = 0L
    private var strongestSavedThisPass = false
    private var signalIdSeq = 0L

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_USB_PERMISSION -> {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    val device = extractUsbDevice(intent)
                    refreshUsbDevices()
                    if (granted && device != null) {
                        connectUsbDevice(device)
                    } else {
                        _uiState.update {
                            it.copy(statusMessage = "USB permission denied for RTL-SDR dongle")
                        }
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    val device = extractUsbDevice(intent)
                    refreshUsbDevices()
                    if (device != null && activeSource == null && connectJob?.isActive != true) {
                        val isKnown = RtlSdrDeviceRegistry.findLabel(device.vendorId, device.productId) != null
                        if (isKnown) {
                            requestUsbConnection(device.deviceName)
                        } else {
                            _uiState.update { it.copy(statusMessage = "USB device attached") }
                        }
                    } else {
                        _uiState.update { it.copy(statusMessage = "USB device attached") }
                    }
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    refreshUsbDevices()
                    if (activeSource?.sourceType == SdrSourceType.USB_OTG) {
                        disconnectSource("USB RTL-SDR device detached")
                    }
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(
            application,
            usbReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        viewModelScope.launch {
            val savedSettings = repo.settingsFlow.first()
            _uiState.update { it.copy(settings = savedSettings) }
        }
        viewModelScope.launch {
            repo.bookmarksFlow.collect { list ->
                _uiState.update { it.copy(bookmarks = list) }
            }
        }
        viewModelScope.launch {
            repo.savedSignalsFlow.collect { list ->
                _uiState.update { it.copy(savedSignals = list) }
            }
        }
        refreshUsbDevices()
    }

    override fun onCleared() {
        super.onCleared()
        runCatching { getApplication<Application>().unregisterReceiver(usbReceiver) }
        streamJob?.cancel()
        audioPlayer.release()
        viewModelScope.launch(Dispatchers.IO) {
            activeSource?.close()
        }
    }

    fun handleUsbIntent(intent: Intent?) {
        if (intent?.action != UsbManager.ACTION_USB_DEVICE_ATTACHED) return
        val device = extractUsbDevice(intent) ?: return
        refreshUsbDevices()
        if (activeSource == null && connectJob?.isActive != true) {
            requestUsbConnection(device.deviceName)
        }
    }

    private fun extractUsbDevice(intent: Intent): UsbDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
    }

    fun refreshUsbDevices() {
        val list = usbManager.deviceList.values.map { dev ->
            val knownLabel = RtlSdrDeviceRegistry.findLabel(dev.vendorId, dev.productId)
            UsbDeviceDescriptorInfo(
                deviceName = dev.deviceName,
                vendorId = dev.vendorId,
                productId = dev.productId,
                productLabel = dev.productName ?: knownLabel ?: "USB Device",
                manufacturerLabel = dev.manufacturerName ?: "Unknown Vendor",
                isKnownRtlSdr = knownLabel != null,
                hasPermission = usbManager.hasPermission(dev)
            )
        }
        _uiState.update { it.copy(usbDevices = list) }
    }

    fun requestUsbConnection(deviceName: String) {
        val dev = usbManager.deviceList.values.firstOrNull { it.deviceName == deviceName }
        if (dev == null) {
            _uiState.update { it.copy(statusMessage = "USB device no longer connected") }
            refreshUsbDevices()
            return
        }
        if (usbManager.hasPermission(dev)) {
            connectUsbDevice(dev)
        } else {
            val intent = Intent(ACTION_USB_PERMISSION).setPackage(getApplication<Application>().packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val pi = PendingIntent.getBroadcast(getApplication(), 0, intent, flags)
            usbManager.requestPermission(dev, pi)
        }
    }

    private fun connectUsbDevice(device: UsbDevice) {
        val driver = RtlSdrUsbDriver(getApplication(), device)
        val label = RtlSdrDeviceRegistry.findLabel(device.vendorId, device.productId)
            ?: device.productName
            ?: device.deviceName
        openAndStream(driver, label)
    }

    fun connectRtlTcp(host: String, port: Int) {
        val (cleanHost, validPort) = RtlTcpClient.parseHostAndPort(host, port)
        updateSettings { it.copy(tcpHost = cleanHost, tcpPort = validPort) }
        val client = RtlTcpClient(cleanHost, validPort)
        openAndStream(client, "$cleanHost:$validPort")
    }

    fun retryRtlTcpConnection() {
        val s = _uiState.value.settings
        connectRtlTcp(s.tcpHost, s.tcpPort)
    }

    fun disconnectSource(reason: String? = null) {
        connectJob?.cancel()
        connectJob = null
        streamJob?.cancel()
        streamJob = null
        audioPlayer.pauseAndFlush()
        val old = activeSource
        activeSource = null
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { old?.close() }
        }
        _uiState.update {
            it.copy(
                isStreaming = false,
                connectionState = SdrConnectionState.Disconnected,
                statusMessage = reason
            )
        }
    }

    fun toggleStreaming() {
        val current = _uiState.value
        val source = activeSource
        if (source == null || !source.isConnected) {
            _uiState.update { it.copy(statusMessage = "Connect a USB OTG RTL-SDR dongle or rtl_tcp host first") }
            return
        }
        if (current.isStreaming) {
            streamJob?.cancel()
            streamJob = null
            audioPlayer.pauseAndFlush()
            _uiState.update { it.copy(isStreaming = false, statusMessage = "Stream paused") }
        } else if (current.settings.analyzerMode == AnalyzerMode.BAND_SCAN) {
            startMinToMaxScan()
        } else {
            startStreamLoop(source)
        }
    }

    private fun openAndStream(source: SdrSource, deviceLabel: String) {
        connectJob?.cancel()
        val prevStreamJob = streamJob
        val prevSource = activeSource
        streamJob = null
        activeSource = null

        connectJob = viewModelScope.launch {
            prevStreamJob?.cancel()
            runCatching { prevSource?.close() }
            prevStreamJob?.join()
            waterfallBuffer.clear()
            sweepController.resetTraces()

            _uiState.update {
                it.copy(
                    connectionState = SdrConnectionState.Connecting("Connecting to $deviceLabel..."),
                    isStreaming = false,
                    latestFrame = null,
                    waterfallBitmap = null,
                    statusMessage = null
                )
            }

            val result = source.open()
            if (result.isFailure) {
                val msg = result.exceptionOrNull()?.message ?: "Connection failed"
                _uiState.update {
                    it.copy(
                        connectionState = SdrConnectionState.Error(msg),
                        isStreaming = false,
                        statusMessage = msg
                    )
                }
                return@launch
            }

            activeSource = source
            _uiState.update {
                it.copy(
                    settings = it.settings.copy(sourceType = source.sourceType),
                    connectionState = SdrConnectionState.Connected(
                        sourceType = source.sourceType,
                        deviceLabel = deviceLabel,
                        tunerType = source.tunerType
                    ),
                    statusMessage = "Connected to $deviceLabel (${source.tunerType.displayName})"
                )
            }
            if (_uiState.value.settings.analyzerMode == AnalyzerMode.BAND_SCAN) {
                startMinToMaxScan()
            } else {
                startStreamLoop(source)
            }
        }
    }

    private fun startStreamLoop(source: SdrSource) {
        val prevJob = streamJob
        prevJob?.cancel()
        _uiState.update { it.copy(isStreaming = true) }
        streamJob = viewModelScope.launch(Dispatchers.Default) {
            prevJob?.join()
            sweepController.resetTraces()
            sweepController.runStream(
                source = source,
                settingsProvider = { _uiState.value.settings },
                onFrame = { frame ->
                    val s = _uiState.value.settings
                    waterfallBuffer.pushRow(frame.binsDbFs)
                    val bmp = waterfallBuffer.renderBitmap(s.dbMin, s.dbMax, s.colormap).asImageBitmap()

                    val now = frame.timestampMs
                    val instFps = if (lastFrameTimestampMs > 0L && now > lastFrameTimestampMs) {
                        1000f / (now - lastFrameTimestampMs).toFloat()
                    } else 0f
                    lastFrameTimestampMs = now

                    _uiState.update { state ->
                        val smoothedFps = if (state.fps <= 0f) instFps else state.fps * 0.8f + instFps * 0.2f
                        state.copy(
                            latestFrame = frame,
                            waterfallBitmap = bmp,
                            fps = smoothedFps
                        )
                    }
                },
                onScanProgress = { progress ->
                    _uiState.update { it.copy(scanProgress = progress) }
                },
                onSignalsDetected = { peaks, allowAutoSave ->
                    handleDetectedScanSignals(peaks, allowAutoSave)
                },
                onScanPassComplete = { done ->
                    val currentLib = _uiState.value.savedSignals
                    viewModelScope.launch {
                        repo.saveSignalLibrary(currentLib)
                    }
                    _uiState.update {
                        it.copy(
                            isStreaming = false,
                            scanProgress = done,
                            statusMessage = done.completedMessage
                        )
                    }
                },
                audioTargetFreqProvider = {
                    val st = _uiState.value
                    st.markerFreqHz ?: st.settings.centerFreqHz
                },
                onAudioSamples = { pcm, chPowerDb ->
                    if (pcm.isNotEmpty()) {
                        audioPlayer.writeSamples(pcm)
                    }
                    _uiState.update { it.copy(channelPowerDbFs = chPowerDb) }
                },
                onAudioActiveChanged = { active ->
                    if (active) audioPlayer.start() else audioPlayer.pauseAndFlush()
                },
                onError = { err ->
                    audioPlayer.pauseAndFlush()
                    if (activeSource === source) {
                        activeSource = null
                    }
                    viewModelScope.launch(Dispatchers.IO) {
                        runCatching { source.close() }
                    }
                    _uiState.update {
                        it.copy(
                            isStreaming = false,
                            scanProgress = it.scanProgress.copy(isScanning = false),
                            connectionState = SdrConnectionState.Error(err.message ?: "Stream error"),
                            statusMessage = err.message ?: "Stream interrupted"
                        )
                    }
                }
            )
        }
    }

    fun applyPreset(preset: BandPreset) {
        waterfallBuffer.clear()
        sweepController.resetTraces()
        val direct = if (preset.startFreqHz < 24_000_000L) {
            DirectSamplingMode.Q_BRANCH
        } else {
            DirectSamplingMode.DISABLED
        }
        val suggestedDemod = suggestDemodForFreq(preset.centerFreqHz)
        updateSettings { s ->
            s.copy(
                analyzerMode = preset.mode,
                centerFreqHz = preset.centerFreqHz,
                sampleRateHz = preset.sampleRateHz,
                directSampling = direct,
                sweepConfig = s.sweepConfig.copy(
                    startFreqHz = preset.startFreqHz,
                    stopFreqHz = preset.stopFreqHz
                ),
                audioConfig = s.audioConfig.copy(demodMode = suggestedDemod)
            )
        }
        _uiState.update {
            it.copy(
                scanProgress = if (preset.mode != AnalyzerMode.BAND_SCAN) {
                    it.scanProgress.copy(isScanning = false)
                } else {
                    it.scanProgress
                },
                markerFreqHz = preset.centerFreqHz,
                zoomFactor = 1f,
                panFraction = 0f,
                statusMessage = "Tuned ${preset.name}: ${preset.description}"
            )
        }
        val src = activeSource
        if (src != null && src.isConnected) {
            if (preset.mode == AnalyzerMode.BAND_SCAN) {
                startMinToMaxScan()
            } else if (!_uiState.value.isStreaming) {
                startStreamLoop(src)
            }
        }
    }

    fun toggleAudioEnabled() {
        val nextEnabled = !_uiState.value.settings.audioConfig.enabled
        updateSettings { s ->
            s.copy(audioConfig = s.audioConfig.copy(enabled = nextEnabled))
        }
        if (!nextEnabled) {
            audioPlayer.pauseAndFlush()
        } else if (_uiState.value.settings.analyzerMode != AnalyzerMode.LIVE_SPAN) {
            _uiState.update {
                it.copy(statusMessage = "Audio output ready — switch to Live Span mode to listen")
            }
        }
    }

    fun setAudioEnabled(enabled: Boolean) {
        updateSettings { s ->
            s.copy(audioConfig = s.audioConfig.copy(enabled = enabled))
        }
        if (!enabled) {
            audioPlayer.pauseAndFlush()
        }
    }

    fun setAudioDemodMode(mode: DemodMode) {
        updateSettings { s ->
            s.copy(audioConfig = s.audioConfig.copy(demodMode = mode))
        }
    }

    fun setAudioVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1.5f)
        updateSettings { s ->
            s.copy(audioConfig = s.audioConfig.copy(volume = clamped))
        }
    }

    fun setAudioSquelch(squelchDbFs: Float) {
        val clamped = squelchDbFs.coerceIn(-120f, -20f)
        updateSettings { s ->
            s.copy(audioConfig = s.audioConfig.copy(squelchDbFs = clamped))
        }
    }

    private fun suggestDemodForFreq(freqHz: Long): DemodMode = when {
        freqHz in 535_000L..1_705_000L -> DemodMode.AM
        freqHz in 88_000_000L..108_000_000L -> DemodMode.WFM
        freqHz in 118_000_000L..137_000_000L -> DemodMode.AM
        freqHz < 30_000_000L -> DemodMode.USB
        else -> DemodMode.NFM
    }

    fun setAnalyzerMode(mode: AnalyzerMode) {
        waterfallBuffer.clear()
        sweepController.resetTraces()
        updateSettings { it.copy(analyzerMode = mode) }
        _uiState.update {
            it.copy(
                scanProgress = if (mode != AnalyzerMode.BAND_SCAN) {
                    it.scanProgress.copy(isScanning = false)
                } else {
                    it.scanProgress
                },
                zoomFactor = 1f,
                panFraction = 0f
            )
        }
        val src = activeSource
        if (mode != AnalyzerMode.BAND_SCAN && src != null && src.isConnected && !_uiState.value.isStreaming) {
            startStreamLoop(src)
        }
    }

    fun setCenterFrequency(freqHz: Long) {
        val clamped = freqHz.coerceIn(100_000L, 1_766_000_000L)
        waterfallBuffer.clear()
        sweepController.resetTraces()
        val direct = if (clamped < 24_000_000L) {
            DirectSamplingMode.Q_BRANCH
        } else {
            DirectSamplingMode.DISABLED
        }
        val suggestedDemod = suggestDemodForFreq(clamped)
        updateSettings {
            it.copy(
                analyzerMode = AnalyzerMode.LIVE_SPAN,
                centerFreqHz = clamped,
                directSampling = direct,
                audioConfig = it.audioConfig.copy(demodMode = suggestedDemod)
            )
        }
        _uiState.update {
            it.copy(
                scanProgress = it.scanProgress.copy(isScanning = false),
                markerFreqHz = clamped,
                zoomFactor = 1f,
                panFraction = 0f
            )
        }
        val src = activeSource
        if (src != null && src.isConnected && !_uiState.value.isStreaming) {
            startStreamLoop(src)
        }
    }

    fun updateSweepConfig(
        startFreqHz: Long,
        stopFreqHz: Long,
        overlapRatio: Float,
        dwellBuffers: Int,
        displayBins: Int
    ) {
        val safeStart = startFreqHz.coerceIn(100_000L, 1_760_000_000L)
        val safeStop = stopFreqHz.coerceIn(safeStart + 500_000L, 1_766_000_000L)
        waterfallBuffer.clear()
        sweepController.resetTraces()
        updateSettings { s ->
            s.copy(
                analyzerMode = AnalyzerMode.WIDEBAND_SWEEP,
                sweepConfig = SweepConfig(
                    startFreqHz = safeStart,
                    stopFreqHz = safeStop,
                    overlapRatio = overlapRatio.coerceIn(0.05f, 0.45f),
                    dwellBuffers = dwellBuffers.coerceIn(1, 6),
                    displayBins = displayBins.coerceIn(256, 2048)
                )
            )
        }
        _uiState.update {
            it.copy(
                scanProgress = it.scanProgress.copy(isScanning = false),
                zoomFactor = 1f,
                panFraction = 0f
            )
        }
        val src = activeSource
        if (src != null && src.isConnected && !_uiState.value.isStreaming) {
            startStreamLoop(src)
        }
    }

    fun setSampleRate(rateHz: Int) {
        waterfallBuffer.clear()
        sweepController.resetTraces()
        updateSettings { it.copy(sampleRateHz = rateHz) }
    }

    fun setFftSize(fftSize: Int) {
        waterfallBuffer.clear()
        sweepController.resetTraces()
        updateSettings { it.copy(fftSize = fftSize) }
    }

    fun setWindowType(windowType: WindowType) {
        updateSettings { it.copy(windowType = windowType) }
    }

    fun setColormap(colormap: WaterfallColormap) {
        updateSettings { it.copy(colormap = colormap) }
    }

    fun setManualGainMode(manual: Boolean) {
        updateSettings { it.copy(manualGainMode = manual) }
    }

    fun setGainTenthsDb(tenthsDb: Int) {
        val snapped = RtlSdrDeviceRegistry.nearestR820tGain(tenthsDb)
        updateSettings { it.copy(gainTenthsDb = snapped) }
    }

    fun setRtlAgc(enabled: Boolean) {
        updateSettings { it.copy(rtlAgcEnabled = enabled) }
    }

    fun setBiasTee(enabled: Boolean) {
        updateSettings { it.copy(biasTeeEnabled = enabled) }
    }

    fun setDirectSampling(mode: DirectSamplingMode) {
        updateSettings { it.copy(directSampling = mode) }
    }

    fun setPpmCorrection(ppm: Int) {
        updateSettings { it.copy(ppmCorrection = ppm.coerceIn(-150, 150)) }
    }

    fun setSmoothingAlpha(alpha: Float) {
        updateSettings { it.copy(smoothingAlpha = alpha.coerceIn(0.1f, 1.0f)) }
    }

    fun setShowPeakHold(show: Boolean) {
        updateSettings { it.copy(showPeakHold = show) }
    }

    fun setShowAverageTrace(show: Boolean) {
        updateSettings { it.copy(showAverageTrace = show) }
    }

    fun resetPeakHold() {
        sweepController.resetTraces()
    }

    fun setDbRange(dbMin: Float, dbMax: Float) {
        val safeMin = dbMin.coerceIn(-125f, -30f)
        val safeMax = dbMax.coerceIn(safeMin + 20f, 0f)
        updateSettings { it.copy(dbMin = safeMin, dbMax = safeMax) }
    }

    fun setSplitMode(mode: DisplaySplitMode) {
        _uiState.update { it.copy(splitMode = mode) }
    }

    fun setMarkerFreq(freqHz: Long?) {
        _uiState.update { it.copy(markerFreqHz = freqHz) }
    }

    fun snapMarkerToPeak() {
        val frame = _uiState.value.latestFrame ?: return
        _uiState.update { it.copy(markerFreqHz = frame.peakFreqHz) }
    }

    fun adjustZoom(multiplier: Float) {
        _uiState.update { state ->
            val nextZoom = (state.zoomFactor * multiplier).coerceIn(1f, 16f)
            val maxPan = (1f - 1f / nextZoom).coerceAtLeast(0f)
            state.copy(
                zoomFactor = nextZoom,
                panFraction = state.panFraction.coerceIn(0f, maxPan)
            )
        }
    }

    fun resetZoom() {
        _uiState.update { it.copy(zoomFactor = 1f, panFraction = 0f) }
    }

    fun panByFraction(deltaNormalized: Float) {
        _uiState.update { state ->
            val maxPan = (1f - 1f / state.zoomFactor).coerceAtLeast(0f)
            if (maxPan <= 0f) return@update state
            val nextPan = (state.panFraction + deltaNormalized / state.zoomFactor).coerceIn(0f, maxPan)
            state.copy(panFraction = nextPan)
        }
    }

    fun bookmarkMarkerOrPeak(customLabel: String = "") {
        val state = _uiState.value
        val frame = state.latestFrame
        val freq = state.markerFreqHz ?: frame?.peakFreqHz ?: state.settings.centerFreqHz
        val power = if (frame != null) {
            samplePowerAtFreq(frame, freq)
        } else -50f
        val label = customLabel.ifBlank {
            String.format(Locale.US, "%.3f MHz Signal", freq / 1_000_000.0)
        }
        val item = FrequencyBookmark(
            id = "bm_${System.currentTimeMillis()}",
            label = label,
            freqHz = freq,
            peakDbFs = power,
            notes = state.settings.analyzerMode.label
        )
        val updated = listOf(item) + state.bookmarks
        _uiState.update {
            it.copy(
                bookmarks = updated,
                statusMessage = "Bookmarked $label"
            )
        }
        viewModelScope.launch {
            repo.saveBookmarks(updated)
        }
    }

    fun deleteBookmark(id: String) {
        val updated = _uiState.value.bookmarks.filterNot { it.id == id }
        _uiState.update { it.copy(bookmarks = updated) }
        viewModelScope.launch {
            repo.saveBookmarks(updated)
        }
    }

    fun tuneToBookmark(bookmark: FrequencyBookmark) {
        val direct = if (bookmark.freqHz < 24_000_000L) {
            DirectSamplingMode.Q_BRANCH
        } else {
            DirectSamplingMode.DISABLED
        }
        val suggestedDemod = suggestDemodForFreq(bookmark.freqHz)
        updateSettings {
            it.copy(
                analyzerMode = AnalyzerMode.LIVE_SPAN,
                centerFreqHz = bookmark.freqHz,
                directSampling = direct,
                audioConfig = it.audioConfig.copy(demodMode = suggestedDemod)
            )
        }
        waterfallBuffer.clear()
        sweepController.resetTraces()
        _uiState.update {
            it.copy(
                scanProgress = it.scanProgress.copy(isScanning = false),
                markerFreqHz = bookmark.freqHz,
                zoomFactor = 1f,
                panFraction = 0f,
                statusMessage = "Tuned to ${bookmark.label}"
            )
        }
        val src = activeSource
        if (src != null && src.isConnected && !_uiState.value.isStreaming) {
            startStreamLoop(src)
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun setOnlySaveStrongest(enabled: Boolean) {
        updateSettings { s ->
            s.copy(
                scanConfig = s.scanConfig.copy(
                    onlySaveStrongest = enabled,
                    autoSaveFairSignals = if (enabled) true else s.scanConfig.autoSaveFairSignals
                )
            )
        }
    }

    fun updateScanConfig(
        minFreqHz: Long,
        maxFreqHz: Long,
        minSnrDb: Float,
        autoSaveFairSignals: Boolean,
        onlySaveStrongest: Boolean = _uiState.value.settings.scanConfig.onlySaveStrongest,
        continuousLoop: Boolean
    ) {
        val safeMin = minFreqHz.coerceIn(100_000L, 1_760_000_000L)
        val safeMax = maxFreqHz.coerceIn(safeMin + 500_000L, 1_766_000_000L)
        updateSettings { s ->
            s.copy(
                scanConfig = ScanConfig(
                    minFreqHz = safeMin,
                    maxFreqHz = safeMax,
                    minSnrDb = minSnrDb.coerceIn(6f, 35f),
                    autoSaveFairSignals = autoSaveFairSignals,
                    onlySaveStrongest = onlySaveStrongest,
                    continuousLoop = continuousLoop
                )
            )
        }
    }

    fun startMinToMaxScan(
        minFreqHz: Long = _uiState.value.settings.scanConfig.minFreqHz,
        maxFreqHz: Long = _uiState.value.settings.scanConfig.maxFreqHz
    ): Boolean {
        val safeMin = minFreqHz.coerceIn(100_000L, 1_760_000_000L)
        val safeMax = maxFreqHz.coerceIn(safeMin + 500_000L, 1_766_000_000L)

        val src = activeSource
        if (src == null || !src.isConnected) {
            updateSettings { s ->
                s.copy(
                    scanConfig = s.scanConfig.copy(
                        minFreqHz = safeMin,
                        maxFreqHz = safeMax
                    )
                )
            }
            _uiState.update {
                it.copy(statusMessage = "Connect a USB OTG RTL-SDR dongle or rtl_tcp server to start scanning")
            }
            return false
        }

        strongestSavedThisPass = false
        waterfallBuffer.clear()
        sweepController.resetTraces()

        updateSettings { s ->
            s.copy(
                analyzerMode = AnalyzerMode.BAND_SCAN,
                scanConfig = s.scanConfig.copy(
                    minFreqHz = safeMin,
                    maxFreqHz = safeMax
                )
            )
        }

        _uiState.update {
            it.copy(
                recentScanSignals = emptyList(),
                scanProgress = ScanProgress(
                    isScanning = true,
                    currentFreqHz = safeMin,
                    minFreqHz = safeMin,
                    maxFreqHz = safeMax,
                    completedHops = 0,
                    totalHops = 1
                ),
                zoomFactor = 1f,
                panFraction = 0f,
                statusMessage = String.format(
                    Locale.US,
                    "Starting Min→Max scan (%.1f – %.1f MHz)...",
                    safeMin / 1_000_000.0,
                    safeMax / 1_000_000.0
                )
            )
        }

        startStreamLoop(src)
        return true
    }

    fun stopScan() {
        val st = _uiState.value
        if (st.scanProgress.isScanning &&
            st.settings.scanConfig.onlySaveStrongest &&
            st.settings.scanConfig.autoSaveFairSignals &&
            !strongestSavedThisPass
        ) {
            val best = st.recentScanSignals.maxWithOrNull(
                compareBy<DetectedSignal> { it.snrDb }.thenBy { it.peakDbFs }
            )
            if (best != null) {
                mergeSignalsIntoLibrary(listOf(best))
                strongestSavedThisPass = true
            }
        }
        val currentLib = _uiState.value.savedSignals
        viewModelScope.launch {
            repo.saveSignalLibrary(currentLib)
        }
        streamJob?.cancel()
        streamJob = null
        audioPlayer.pauseAndFlush()
        _uiState.update {
            it.copy(
                isStreaming = false,
                scanProgress = it.scanProgress.copy(isScanning = false),
                statusMessage = "Scan stopped"
            )
        }
    }

    fun tuneToSavedSignal(entry: SavedSignalEntry) {
        val direct = if (entry.freqHz < 24_000_000L) {
            DirectSamplingMode.Q_BRANCH
        } else {
            DirectSamplingMode.DISABLED
        }
        waterfallBuffer.clear()
        sweepController.resetTraces()
        val suggestedDemod = suggestDemodForFreq(entry.freqHz)
        updateSettings {
            it.copy(
                analyzerMode = AnalyzerMode.LIVE_SPAN,
                centerFreqHz = entry.freqHz,
                directSampling = direct,
                audioConfig = it.audioConfig.copy(demodMode = suggestedDemod)
            )
        }
        _uiState.update {
            it.copy(
                markerFreqHz = entry.freqHz,
                zoomFactor = 1f,
                panFraction = 0f,
                statusMessage = String.format(
                    Locale.US,
                    "Tuned to %.4f MHz (%s)",
                    entry.freqHz / 1_000_000.0,
                    entry.bandLabel
                )
            )
        }
        val src = activeSource
        if (src != null && src.isConnected && !_uiState.value.isStreaming) {
            startStreamLoop(src)
        }
    }

    fun toggleSavedSignalPin(id: String) {
        val updated = _uiState.value.savedSignals.map { entry ->
            if (entry.id == id) entry.copy(isPinned = !entry.isPinned) else entry
        }
        _uiState.update { it.copy(savedSignals = updated) }
        viewModelScope.launch {
            repo.saveSignalLibrary(updated)
        }
    }

    fun deleteSavedSignal(id: String) {
        val updated = _uiState.value.savedSignals.filterNot { it.id == id }
        _uiState.update {
            it.copy(
                savedSignals = updated,
                statusMessage = "Removed signal from library"
            )
        }
        viewModelScope.launch {
            repo.saveSignalLibrary(updated)
        }
    }

    fun deleteSavedSignals(ids: Set<String>) {
        if (ids.isEmpty()) return
        val before = _uiState.value.savedSignals.size
        val updated = _uiState.value.savedSignals.filterNot { it.id in ids }
        val removed = before - updated.size
        _uiState.update {
            it.copy(
                savedSignals = updated,
                statusMessage = "Deleted $removed signal(s) from library"
            )
        }
        viewModelScope.launch {
            repo.saveSignalLibrary(updated)
        }
    }

    fun clearUnpinnedSavedSignals() {
        val updated = _uiState.value.savedSignals.filter { it.isPinned }
        _uiState.update {
            it.copy(
                savedSignals = updated,
                statusMessage = "Cleared unpinned scan signals"
            )
        }
        viewModelScope.launch {
            repo.saveSignalLibrary(updated)
        }
    }

    fun clearAllSavedSignals() {
        _uiState.update {
            it.copy(
                savedSignals = emptyList(),
                recentScanSignals = emptyList(),
                statusMessage = "Cleared all items from saved library"
            )
        }
        viewModelScope.launch {
            repo.saveSignalLibrary(emptyList())
        }
    }

    fun keepOnlyStrongestSavedSignal() {
        val current = _uiState.value.savedSignals
        val strongest = current.maxWithOrNull(
            compareBy<SavedSignalEntry> { it.snrDb }.thenBy { it.peakDbFs }
        ) ?: return
        val updated = listOf(strongest)
        _uiState.update {
            it.copy(
                savedSignals = updated,
                statusMessage = String.format(
                    Locale.US,
                    "Kept strongest signal: %.4f MHz (+%.1f dB SNR)",
                    strongest.freqHz / 1_000_000.0,
                    strongest.snrDb
                )
            )
        }
        viewModelScope.launch {
            repo.saveSignalLibrary(updated)
        }
    }

    fun saveDetectedSignalManually(signal: DetectedSignal) {
        val added = mergeSignalsIntoLibrary(listOf(signal))
        val updated = _uiState.value.savedSignals
        viewModelScope.launch {
            repo.saveSignalLibrary(updated)
        }
        _uiState.update {
            it.copy(
                statusMessage = if (added > 0) {
                    String.format(Locale.US, "Saved %.3f MHz to library", signal.freqHz / 1_000_000.0)
                } else {
                    String.format(Locale.US, "Updated %.3f MHz in library", signal.freqHz / 1_000_000.0)
                }
            )
        }
    }

    private fun handleDetectedScanSignals(
        peaks: List<DetectedSignal>,
        allowAutoSave: Boolean
    ): Int {
        val autoSave = _uiState.value.settings.scanConfig.autoSaveFairSignals
        val recentUpdated = (_uiState.value.recentScanSignals + peaks)
            .distinctBy { it.freqHz / 50_000L }
            .sortedBy { it.freqHz }
        _uiState.update { it.copy(recentScanSignals = recentUpdated) }
        if (!allowAutoSave || !autoSave) return 0
        strongestSavedThisPass = true
        return mergeSignalsIntoLibrary(peaks)
    }

    private fun mergeSignalsIntoLibrary(peaks: List<DetectedSignal>): Int {
        val now = System.currentTimeMillis()
        val conn = _uiState.value.connectionState
        val sourceLabel = when (conn) {
            is SdrConnectionState.Connected -> conn.sourceType.label
            else -> "SDR"
        }

        val currentList = _uiState.value.savedSignals.toMutableList()
        var newlyAdded = 0

        for (peak in peaks) {
            val existingIdx = currentList.indexOfFirst { existing ->
                abs(existing.freqHz - peak.freqHz) <= 90_000L
            }
            if (existingIdx >= 0) {
                val existing = currentList[existingIdx]
                val bestPeak = maxOf(existing.peakDbFs, peak.peakDbFs)
                val bestSnr = maxOf(existing.snrDb, peak.snrDb)
                currentList[existingIdx] = existing.copy(
                    freqHz = if (peak.snrDb > existing.snrDb) peak.freqHz else existing.freqHz,
                    peakDbFs = bestPeak,
                    noiseFloorDbFs = peak.noiseFloorDbFs,
                    snrDb = bestSnr,
                    quality = SignalQuality.fromSnr(bestSnr),
                    hitCount = existing.hitCount + 1,
                    lastSeenMs = now
                )
            } else {
                newlyAdded++
                currentList.add(
                    SavedSignalEntry(
                        id = "sig_${peak.freqHz}_${now}_${++signalIdSeq}",
                        freqHz = peak.freqHz,
                        peakDbFs = peak.peakDbFs,
                        noiseFloorDbFs = peak.noiseFloorDbFs,
                        snrDb = peak.snrDb,
                        quality = peak.quality,
                        bandLabel = peak.bandLabel,
                        sourceLabel = sourceLabel,
                        hitCount = 1,
                        firstSeenMs = now,
                        lastSeenMs = now
                    )
                )
            }
        }

        val sorted = currentList.sortedBy { it.freqHz }
        _uiState.update { it.copy(savedSignals = sorted) }
        return newlyAdded
    }

    private fun samplePowerAtFreq(frame: SpectrumFrame, freqHz: Long): Float {
        val span = (frame.stopFreqHz - frame.startFreqHz).coerceAtLeast(1L)
        val frac = ((freqHz - frame.startFreqHz).toDouble() / span.toDouble()).coerceIn(0.0, 1.0)
        val idx = (frac * (frame.binsDbFs.size - 1)).toInt().coerceIn(0, frame.binsDbFs.lastIndex)
        return frame.binsDbFs[idx]
    }

    private fun updateSettings(transform: (SdrSettings) -> SdrSettings) {
        val next = transform(_uiState.value.settings)
        _uiState.update { it.copy(settings = next) }
        viewModelScope.launch {
            repo.saveSettings(next)
        }
    }

    companion object {
        private const val ACTION_USB_PERMISSION = "com.aistudio.spectrasdr.USB_PERMISSION"
    }
}
