package com.example.sdr.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.sdr.model.AnalyzerMode
import com.example.sdr.model.AudioConfig
import com.example.sdr.model.BandPreset
import com.example.sdr.model.DemodMode
import com.example.sdr.model.DirectSamplingMode
import com.example.sdr.model.FrequencyBookmark
import com.example.sdr.model.SavedSignalEntry
import com.example.sdr.model.ScanConfig
import com.example.sdr.model.SdrSettings
import com.example.sdr.model.SignalQuality
import com.example.sdr.model.SweepConfig
import com.example.sdr.model.WaterfallColormap
import com.example.sdr.model.WindowType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.sdrDataStore: DataStore<Preferences> by preferencesDataStore(name = "spectra_sdr_prefs")

class SdrPreferencesRepository(private val context: Context) {

    val settingsFlow: Flow<SdrSettings> = context.sdrDataStore.data.map { prefs ->
        val mode = prefs[KEY_ANALYZER_MODE]?.let { name ->
            AnalyzerMode.entries.firstOrNull { it.name == name }
        } ?: AnalyzerMode.LIVE_SPAN

        val window = prefs[KEY_WINDOW_TYPE]?.let { name ->
            WindowType.entries.firstOrNull { it.name == name }
        } ?: WindowType.BLACKMAN_HARRIS

        val colormap = prefs[KEY_COLORMAP]?.let { name ->
            WaterfallColormap.entries.firstOrNull { it.name == name }
        } ?: WaterfallColormap.TURBO

        val direct = prefs[KEY_DIRECT_SAMPLING]?.let { code ->
            DirectSamplingMode.entries.firstOrNull { it.code == code }
        } ?: DirectSamplingMode.DISABLED

        SdrSettings(
            analyzerMode = mode,
            centerFreqHz = prefs[KEY_CENTER_FREQ_HZ] ?: 98_500_000L,
            sampleRateHz = prefs[KEY_SAMPLE_RATE_HZ] ?: 2_400_000,
            fftSize = prefs[KEY_FFT_SIZE] ?: 1024,
            windowType = window,
            colormap = colormap,
            manualGainMode = prefs[KEY_MANUAL_GAIN] ?: true,
            gainTenthsDb = prefs[KEY_GAIN_TENTHS_DB] ?: 297,
            rtlAgcEnabled = prefs[KEY_RTL_AGC] ?: false,
            biasTeeEnabled = prefs[KEY_BIAS_TEE] ?: false,
            directSampling = direct,
            ppmCorrection = prefs[KEY_PPM_CORRECTION] ?: 0,
            smoothingAlpha = prefs[KEY_SMOOTHING] ?: 0.35f,
            showPeakHold = prefs[KEY_SHOW_PEAK_HOLD] ?: true,
            showAverageTrace = prefs[KEY_SHOW_AVG] ?: false,
            dbMin = prefs[KEY_DB_MIN] ?: -105f,
            dbMax = prefs[KEY_DB_MAX] ?: -5f,
            tcpHost = prefs[KEY_TCP_HOST] ?: "192.168.1.100",
            tcpPort = prefs[KEY_TCP_PORT] ?: 1234,
            sweepConfig = SweepConfig(
                startFreqHz = prefs[KEY_SWEEP_START_HZ] ?: 88_000_000L,
                stopFreqHz = prefs[KEY_SWEEP_STOP_HZ] ?: 108_000_000L,
                overlapRatio = prefs[KEY_SWEEP_OVERLAP] ?: 0.25f,
                dwellBuffers = prefs[KEY_SWEEP_DWELL] ?: 2,
                displayBins = prefs[KEY_SWEEP_BINS] ?: 1024
            ),
            scanConfig = ScanConfig(
                minFreqHz = prefs[KEY_SCAN_MIN_HZ] ?: 24_000_000L,
                maxFreqHz = prefs[KEY_SCAN_MAX_HZ] ?: 1_766_000_000L,
                minSnrDb = prefs[KEY_SCAN_MIN_SNR] ?: 12.0f,
                autoSaveFairSignals = prefs[KEY_SCAN_AUTO_SAVE] ?: true,
                onlySaveStrongest = prefs[KEY_SCAN_ONLY_STRONGEST] ?: false,
                continuousLoop = prefs[KEY_SCAN_CONTINUOUS] ?: false
            ),
            audioConfig = AudioConfig(
                enabled = prefs[KEY_AUDIO_ENABLED] ?: false,
                demodMode = prefs[KEY_AUDIO_DEMOD]?.let { name ->
                    DemodMode.entries.firstOrNull { it.name == name }
                } ?: DemodMode.WFM,
                volume = prefs[KEY_AUDIO_VOLUME] ?: 0.75f,
                squelchDbFs = prefs[KEY_AUDIO_SQUELCH] ?: -88f
            )
        )
    }

    val bookmarksFlow: Flow<List<FrequencyBookmark>> = context.sdrDataStore.data.map { prefs ->
        decodeBookmarks(prefs[KEY_BOOKMARKS] ?: "")
    }

    val savedSignalsFlow: Flow<List<SavedSignalEntry>> = context.sdrDataStore.data.map { prefs ->
        decodeSavedSignals(prefs[KEY_SAVED_SIGNALS] ?: "")
    }

    suspend fun saveSettings(s: SdrSettings) {
        context.sdrDataStore.edit { prefs ->
            prefs[KEY_ANALYZER_MODE] = s.analyzerMode.name
            prefs[KEY_CENTER_FREQ_HZ] = s.centerFreqHz
            prefs[KEY_SAMPLE_RATE_HZ] = s.sampleRateHz
            prefs[KEY_FFT_SIZE] = s.fftSize
            prefs[KEY_WINDOW_TYPE] = s.windowType.name
            prefs[KEY_COLORMAP] = s.colormap.name
            prefs[KEY_MANUAL_GAIN] = s.manualGainMode
            prefs[KEY_GAIN_TENTHS_DB] = s.gainTenthsDb
            prefs[KEY_RTL_AGC] = s.rtlAgcEnabled
            prefs[KEY_BIAS_TEE] = s.biasTeeEnabled
            prefs[KEY_DIRECT_SAMPLING] = s.directSampling.code
            prefs[KEY_PPM_CORRECTION] = s.ppmCorrection
            prefs[KEY_SMOOTHING] = s.smoothingAlpha
            prefs[KEY_SHOW_PEAK_HOLD] = s.showPeakHold
            prefs[KEY_SHOW_AVG] = s.showAverageTrace
            prefs[KEY_DB_MIN] = s.dbMin
            prefs[KEY_DB_MAX] = s.dbMax
            prefs[KEY_TCP_HOST] = s.tcpHost
            prefs[KEY_TCP_PORT] = s.tcpPort
            prefs[KEY_SWEEP_START_HZ] = s.sweepConfig.startFreqHz
            prefs[KEY_SWEEP_STOP_HZ] = s.sweepConfig.stopFreqHz
            prefs[KEY_SWEEP_OVERLAP] = s.sweepConfig.overlapRatio
            prefs[KEY_SWEEP_DWELL] = s.sweepConfig.dwellBuffers
            prefs[KEY_SWEEP_BINS] = s.sweepConfig.displayBins
            prefs[KEY_SCAN_MIN_HZ] = s.scanConfig.minFreqHz
            prefs[KEY_SCAN_MAX_HZ] = s.scanConfig.maxFreqHz
            prefs[KEY_SCAN_MIN_SNR] = s.scanConfig.minSnrDb
            prefs[KEY_SCAN_AUTO_SAVE] = s.scanConfig.autoSaveFairSignals
            prefs[KEY_SCAN_ONLY_STRONGEST] = s.scanConfig.onlySaveStrongest
            prefs[KEY_SCAN_CONTINUOUS] = s.scanConfig.continuousLoop
            prefs[KEY_AUDIO_ENABLED] = s.audioConfig.enabled
            prefs[KEY_AUDIO_DEMOD] = s.audioConfig.demodMode.name
            prefs[KEY_AUDIO_VOLUME] = s.audioConfig.volume
            prefs[KEY_AUDIO_SQUELCH] = s.audioConfig.squelchDbFs
        }
    }

    suspend fun saveBookmarks(bookmarks: List<FrequencyBookmark>) {
        context.sdrDataStore.edit { prefs ->
            prefs[KEY_BOOKMARKS] = encodeBookmarks(bookmarks)
        }
    }

    suspend fun saveSignalLibrary(signals: List<SavedSignalEntry>) {
        context.sdrDataStore.edit { prefs ->
            prefs[KEY_SAVED_SIGNALS] = encodeSavedSignals(signals)
        }
    }

    private fun encodeBookmarks(list: List<FrequencyBookmark>): String {
        return list.joinToString("\n") { b ->
            val safeLabel = b.label.replace("|", " ").replace("\n", " ")
            val safeNotes = b.notes.replace("|", " ").replace("\n", " ")
            "${b.id}|$safeLabel|${b.freqHz}|${b.peakDbFs}|$safeNotes"
        }
    }

    private fun decodeBookmarks(raw: String): List<FrequencyBookmark> {
        if (raw.isBlank()) return defaultBookmarks()
        return raw.lines().mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size < 4) null
            else FrequencyBookmark(
                id = parts[0],
                label = parts[1],
                freqHz = parts[2].toLongOrNull() ?: return@mapNotNull null,
                peakDbFs = parts[3].toFloatOrNull() ?: -50f,
                notes = parts.getOrElse(4) { "" }
            )
        }
    }

    private fun encodeSavedSignals(list: List<SavedSignalEntry>): String {
        val arr = org.json.JSONArray()
        list.forEach { entry ->
            val obj = org.json.JSONObject().apply {
                put("id", entry.id)
                put("freqHz", entry.freqHz)
                put("peakDbFs", entry.peakDbFs.toDouble())
                put("noiseFloorDbFs", entry.noiseFloorDbFs.toDouble())
                put("snrDb", entry.snrDb.toDouble())
                put("quality", entry.quality.name)
                put("bandLabel", entry.bandLabel)
                put("sourceLabel", entry.sourceLabel)
                put("hitCount", entry.hitCount)
                put("firstSeenMs", entry.firstSeenMs)
                put("lastSeenMs", entry.lastSeenMs)
                put("isPinned", entry.isPinned)
                put("notes", entry.notes)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodeSavedSignals(raw: String): List<SavedSignalEntry> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val quality = SignalQuality.entries.firstOrNull {
                        it.name == obj.optString("quality")
                    } ?: SignalQuality.FAIR
                    add(
                        SavedSignalEntry(
                            id = obj.getString("id"),
                            freqHz = obj.getLong("freqHz"),
                            peakDbFs = obj.getDouble("peakDbFs").toFloat(),
                            noiseFloorDbFs = obj.getDouble("noiseFloorDbFs").toFloat(),
                            snrDb = obj.getDouble("snrDb").toFloat(),
                            quality = quality,
                            bandLabel = obj.optString("bandLabel", "Wideband RF"),
                            sourceLabel = obj.optString("sourceLabel", "SDR"),
                            hitCount = obj.optInt("hitCount", 1),
                            firstSeenMs = obj.optLong("firstSeenMs", 0L),
                            lastSeenMs = obj.optLong("lastSeenMs", 0L),
                            isPinned = obj.optBoolean("isPinned", false),
                            notes = obj.optString("notes", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private val KEY_ANALYZER_MODE = stringPreferencesKey("analyzer_mode")
        private val KEY_CENTER_FREQ_HZ = longPreferencesKey("center_freq_hz")
        private val KEY_SAMPLE_RATE_HZ = intPreferencesKey("sample_rate_hz")
        private val KEY_FFT_SIZE = intPreferencesKey("fft_size")
        private val KEY_WINDOW_TYPE = stringPreferencesKey("window_type")
        private val KEY_COLORMAP = stringPreferencesKey("colormap")
        private val KEY_MANUAL_GAIN = booleanPreferencesKey("manual_gain")
        private val KEY_GAIN_TENTHS_DB = intPreferencesKey("gain_tenths_db")
        private val KEY_RTL_AGC = booleanPreferencesKey("rtl_agc")
        private val KEY_BIAS_TEE = booleanPreferencesKey("bias_tee")
        private val KEY_DIRECT_SAMPLING = intPreferencesKey("direct_sampling")
        private val KEY_PPM_CORRECTION = intPreferencesKey("ppm_correction")
        private val KEY_SMOOTHING = floatPreferencesKey("smoothing")
        private val KEY_SHOW_PEAK_HOLD = booleanPreferencesKey("show_peak_hold")
        private val KEY_SHOW_AVG = booleanPreferencesKey("show_avg")
        private val KEY_DB_MIN = floatPreferencesKey("db_min")
        private val KEY_DB_MAX = floatPreferencesKey("db_max")
        private val KEY_TCP_HOST = stringPreferencesKey("tcp_host")
        private val KEY_TCP_PORT = intPreferencesKey("tcp_port")
        private val KEY_SWEEP_START_HZ = longPreferencesKey("sweep_start_hz")
        private val KEY_SWEEP_STOP_HZ = longPreferencesKey("sweep_stop_hz")
        private val KEY_SWEEP_OVERLAP = floatPreferencesKey("sweep_overlap")
        private val KEY_SWEEP_DWELL = intPreferencesKey("sweep_dwell")
        private val KEY_SWEEP_BINS = intPreferencesKey("sweep_bins")
        private val KEY_SCAN_MIN_HZ = longPreferencesKey("scan_min_hz")
        private val KEY_SCAN_MAX_HZ = longPreferencesKey("scan_max_hz")
        private val KEY_SCAN_MIN_SNR = floatPreferencesKey("scan_min_snr")
        private val KEY_SCAN_AUTO_SAVE = booleanPreferencesKey("scan_auto_save")
        private val KEY_SCAN_ONLY_STRONGEST = booleanPreferencesKey("scan_only_strongest")
        private val KEY_SCAN_CONTINUOUS = booleanPreferencesKey("scan_continuous")
        private val KEY_BOOKMARKS = stringPreferencesKey("bookmarks")
        private val KEY_SAVED_SIGNALS = stringPreferencesKey("saved_signals_json")
        private val KEY_AUDIO_ENABLED = booleanPreferencesKey("audio_enabled")
        private val KEY_AUDIO_DEMOD = stringPreferencesKey("audio_demod")
        private val KEY_AUDIO_VOLUME = floatPreferencesKey("audio_volume")
        private val KEY_AUDIO_SQUELCH = floatPreferencesKey("audio_squelch")

        val builtInPresets = listOf(
            BandPreset(
                id = "am_live",
                name = "AM 535–1705",
                mode = AnalyzerMode.LIVE_SPAN,
                centerFreqHz = 1_120_000L,
                startFreqHz = 535_000L,
                stopFreqHz = 1_705_000L,
                sampleRateHz = 1_800_000,
                description = "Canada AM Broadcast (540–1600 kHz, 10 kHz spacing)"
            ),
            BandPreset(
                id = "fm_sweep",
                name = "FM 88–108",
                mode = AnalyzerMode.WIDEBAND_SWEEP,
                centerFreqHz = 98_500_000L,
                startFreqHz = 88_000_000L,
                stopFreqHz = 108_000_000L,
                sampleRateHz = 2_400_000,
                description = "Canada Wideband FM Sweep (~200 kHz ch)"
            ),
            BandPreset(
                id = "fm_live",
                name = "FM 98.5 Live",
                mode = AnalyzerMode.LIVE_SPAN,
                centerFreqHz = 98_500_000L,
                startFreqHz = 97_300_000L,
                stopFreqHz = 99_700_000L,
                sampleRateHz = 2_400_000,
                description = "2.4 MHz Live WFM Span (~200 kHz ch)"
            ),
            BandPreset(
                id = "airband",
                name = "Air 118–137",
                mode = AnalyzerMode.WIDEBAND_SWEEP,
                centerFreqHz = 127_500_000L,
                startFreqHz = 118_000_000L,
                stopFreqHz = 137_000_000L,
                sampleRateHz = 2_400_000,
                description = "VHF Aviation AM Sweep"
            ),
            BandPreset(
                id = "noaa_apt",
                name = "NOAA 137",
                mode = AnalyzerMode.LIVE_SPAN,
                centerFreqHz = 137_500_000L,
                startFreqHz = 136_300_000L,
                stopFreqHz = 138_700_000L,
                sampleRateHz = 2_400_000,
                description = "Weather Satellite APT"
            ),
            BandPreset(
                id = "ham_2m",
                name = "2m 144–148",
                mode = AnalyzerMode.WIDEBAND_SWEEP,
                centerFreqHz = 146_000_000L,
                startFreqHz = 144_000_000L,
                stopFreqHz = 148_000_000L,
                sampleRateHz = 2_048_000,
                description = "2-Meter Amateur Band"
            ),
            BandPreset(
                id = "ism_433",
                name = "ISM 433",
                mode = AnalyzerMode.LIVE_SPAN,
                centerFreqHz = 433_920_000L,
                startFreqHz = 432_720_000L,
                stopFreqHz = 435_120_000L,
                sampleRateHz = 2_400_000,
                description = "433.92 MHz Telemetry"
            ),
            BandPreset(
                id = "adsb_1090",
                name = "ADS-B 1090",
                mode = AnalyzerMode.LIVE_SPAN,
                centerFreqHz = 1_090_000_000L,
                startFreqHz = 1_088_800_000L,
                stopFreqHz = 1_091_200_000L,
                sampleRateHz = 2_400_000,
                description = "Aircraft Mode-S 1090 MHz"
            ),
            BandPreset(
                id = "hf_nesdr_full",
                name = "HF 0.1–25 MHz",
                mode = AnalyzerMode.WIDEBAND_SWEEP,
                centerFreqHz = 7_100_000L,
                startFreqHz = 100_000L,
                stopFreqHz = 25_000_000L,
                sampleRateHz = 2_048_000,
                description = "NESDR SMArt v5 Q-Branch (100 kHz – 25 MHz)"
            ),
            BandPreset(
                id = "hf_sweep",
                name = "HF 7–15 MHz",
                mode = AnalyzerMode.WIDEBAND_SWEEP,
                centerFreqHz = 14_074_000L,
                startFreqHz = 6_500_000L,
                stopFreqHz = 15_500_000L,
                sampleRateHz = 2_048_000,
                description = "HF Direct Sampling Q-Branch"
            )
        )

        private fun defaultBookmarks(): List<FrequencyBookmark> = listOf(
            FrequencyBookmark("bm_am", "AM 1010 Broadcast", 1_010_000L, -24.0f, "Canada AM 535–1705 kHz (10 kHz)"),
            FrequencyBookmark("bm_fm", "FM Broadcast Center", 98_500_000L, -22.5f, "Canada FM 88–108 MHz (200 kHz WFM)"),
            FrequencyBookmark("bm_guard", "Aviation Guard", 121_500_000L, -34.0f, "Emergency AM"),
            FrequencyBookmark("bm_aprs", "APRS North America", 144_390_000L, -28.0f, "2m Packet"),
            FrequencyBookmark("bm_ism", "ISM 433.92 MHz", 433_920_000L, -19.8f, "Sensor Telemetry"),
            FrequencyBookmark("bm_adsb", "ADS-B 1090 ES", 1_090_000_000L, -18.2f, "Mode-S Transponder")
        )
    }
}
