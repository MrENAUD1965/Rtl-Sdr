package com.example.sdr.model

import java.util.Locale

enum class SdrSourceType(val label: String) {
    USB_OTG("USB OTG (RTL2832U)"),
    RTL_TCP("RTL-TCP (Network)")
}

enum class AnalyzerMode(val label: String) {
    LIVE_SPAN("Live Span"),
    WIDEBAND_SWEEP("Wideband Sweep"),
    BAND_SCAN("Min→Max Scan")
}

enum class WindowType(val label: String, val coherentGainDb: Float) {
    BLACKMAN_HARRIS("Blackman-Harris", -7.36f),
    HANN("Hann", -6.02f),
    HAMMING("Hamming", -5.35f),
    RECTANGULAR("Rectangular", 0f)
}

enum class WaterfallColormap(val label: String) {
    TURBO("Turbo"),
    VIRIDIS("Viridis"),
    INFERNO("Inferno"),
    CLASSIC_RF("Classic RF")
}

enum class TunerType(val displayName: String) {
    UNKNOWN("Unknown Tuner"),
    E4000("Elonics E4000"),
    FC0012("Fitipower FC0012"),
    FC0013("Fitipower FC0013"),
    FC2580("FCI FC2580"),
    R820T("Rafael Micro R820T / R820T2"),
    R828D("Rafael Micro R828D (RTL-SDR V4/V5)")
}

enum class DirectSamplingMode(val code: Int, val label: String) {
    DISABLED(0, "Quadrature (Standard)"),
    I_BRANCH(1, "Direct I-Branch (HF)"),
    Q_BRANCH(2, "Direct Q-Branch (HF V3/V5)")
}

enum class DisplaySplitMode(val label: String) {
    SPLIT("Split"),
    SPECTRUM_ONLY("Spectrum"),
    WATERFALL_ONLY("Waterfall")
}

enum class DemodMode(val label: String, val bandwidthHz: Float, val rfBandwidthHz: Float) {
    WFM("WFM", 100_000f, 200_000f),
    NFM("NFM", 8_000f, 16_000f),
    AM("AM", 5_000f, 10_000f),
    USB("USB", 2_800f, 2_800f),
    LSB("LSB", 2_800f, 2_800f),
    CW("CW", 800f, 800f)
}

data class AudioConfig(
    val enabled: Boolean = false,
    val demodMode: DemodMode = DemodMode.WFM,
    val volume: Float = 0.75f,
    val squelchDbFs: Float = -88f,
    val audioSampleRateHz: Int = 48_000
)

enum class SignalQuality(val label: String, val minSnrDb: Float) {
    FAIR("Fair", 10f),
    GOOD("Good", 18f),
    STRONG("Strong", 26f);

    companion object {
        fun fromSnr(snrDb: Float): SignalQuality = when {
            snrDb >= STRONG.minSnrDb -> STRONG
            snrDb >= GOOD.minSnrDb -> GOOD
            else -> FAIR
        }
    }
}

sealed interface SdrConnectionState {
    data object Disconnected : SdrConnectionState
    data class Connecting(val detail: String) : SdrConnectionState
    data class Connected(
        val sourceType: SdrSourceType,
        val deviceLabel: String,
        val tunerType: TunerType
    ) : SdrConnectionState

    data class Error(val message: String) : SdrConnectionState
}

data class UsbDeviceDescriptorInfo(
    val deviceName: String,
    val vendorId: Int,
    val productId: Int,
    val productLabel: String,
    val manufacturerLabel: String,
    val isKnownRtlSdr: Boolean,
    val hasPermission: Boolean
) {
    val vidPidHex: String
        get() = String.format(Locale.US, "0x%04X:0x%04X", vendorId, productId)
}

data class SweepConfig(
    val startFreqHz: Long = 88_000_000L,
    val stopFreqHz: Long = 108_000_000L,
    val overlapRatio: Float = 0.25f,
    val hopsPerFrame: Int = 1,
    val dwellBuffers: Int = 2,
    val displayBins: Int = 1024
) {
    val spanHz: Long
        get() = (stopFreqHz - startFreqHz).coerceAtLeast(100_000L)
}

data class ScanConfig(
    val minFreqHz: Long = 24_000_000L,
    val maxFreqHz: Long = 1_766_000_000L,
    val minSnrDb: Float = 12.0f,
    val minSeparationHz: Long = 120_000L,
    val autoSaveFairSignals: Boolean = true,
    val onlySaveStrongest: Boolean = false,
    val continuousLoop: Boolean = false
) {
    val spanHz: Long
        get() = (maxFreqHz - minFreqHz).coerceAtLeast(500_000L)
}

data class ScanProgress(
    val isScanning: Boolean = false,
    val currentFreqHz: Long = 24_000_000L,
    val minFreqHz: Long = 24_000_000L,
    val maxFreqHz: Long = 1_766_000_000L,
    val completedHops: Int = 0,
    val totalHops: Int = 1,
    val signalsFoundInPass: Int = 0,
    val autoSavedInPass: Int = 0,
    val elapsedMs: Long = 0L,
    val completedMessage: String? = null
) {
    val progressFraction: Float
        get() = if (totalHops <= 0) 0f else (completedHops.toFloat() / totalHops.toFloat()).coerceIn(0f, 1f)
}

data class DetectedSignal(
    val freqHz: Long,
    val peakDbFs: Float,
    val noiseFloorDbFs: Float,
    val snrDb: Float,
    val quality: SignalQuality,
    val bandLabel: String
)

data class SavedSignalEntry(
    val id: String,
    val freqHz: Long,
    val peakDbFs: Float,
    val noiseFloorDbFs: Float,
    val snrDb: Float,
    val quality: SignalQuality,
    val bandLabel: String,
    val sourceLabel: String,
    val hitCount: Int = 1,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val isPinned: Boolean = false,
    val notes: String = ""
)

data class SdrSettings(
    val sourceType: SdrSourceType = SdrSourceType.USB_OTG,
    val analyzerMode: AnalyzerMode = AnalyzerMode.LIVE_SPAN,
    val centerFreqHz: Long = 98_500_000L,
    val sampleRateHz: Int = 2_400_000,
    val fftSize: Int = 1024,
    val windowType: WindowType = WindowType.BLACKMAN_HARRIS,
    val colormap: WaterfallColormap = WaterfallColormap.TURBO,
    val manualGainMode: Boolean = true,
    val gainTenthsDb: Int = 297, // 29.7 dB
    val rtlAgcEnabled: Boolean = false,
    val biasTeeEnabled: Boolean = false,
    val directSampling: DirectSamplingMode = DirectSamplingMode.DISABLED,
    val ppmCorrection: Int = 0,
    val smoothingAlpha: Float = 0.35f,
    val showPeakHold: Boolean = true,
    val showAverageTrace: Boolean = false,
    val dbMin: Float = -105f,
    val dbMax: Float = -5f,
    val tcpHost: String = "192.168.1.100",
    val tcpPort: Int = 1234,
    val sweepConfig: SweepConfig = SweepConfig(),
    val scanConfig: ScanConfig = ScanConfig(),
    val audioConfig: AudioConfig = AudioConfig()
)

data class BandPreset(
    val id: String,
    val name: String,
    val mode: AnalyzerMode,
    val centerFreqHz: Long,
    val startFreqHz: Long,
    val stopFreqHz: Long,
    val sampleRateHz: Int,
    val description: String
)

data class FrequencyBookmark(
    val id: String,
    val label: String,
    val freqHz: Long,
    val peakDbFs: Float,
    val notes: String = ""
)

data class SpectrumFrame(
    val startFreqHz: Long,
    val stopFreqHz: Long,
    val binsDbFs: FloatArray,
    val peakHoldDbFs: FloatArray,
    val averageDbFs: FloatArray,
    val peakFreqHz: Long,
    val peakPowerDbFs: Float,
    val noiseFloorDbFs: Float,
    val rbwHz: Float,
    val sweepPass: Long,
    val sweepSpeedMhzPerSec: Float,
    val timestampMs: Long
)
