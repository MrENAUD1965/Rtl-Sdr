package com.example.sdr.dsp

import com.example.sdr.driver.SdrSource
import com.example.sdr.model.AnalyzerMode
import com.example.sdr.model.DetectedSignal
import com.example.sdr.model.DirectSamplingMode
import com.example.sdr.model.ScanProgress
import com.example.sdr.model.SdrSettings
import com.example.sdr.model.SpectrumFrame
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Executes continuous single-span FFT streaming, multi-hop wideband frequency sweeping,
 * OR full Min->Max band scanning with automatic fair-signal peak detection.
 */
class SpectrumSweepController {

    private var peakHoldArray = FloatArray(0)
    private var averageArray = FloatArray(0)
    private var averageCount = 0L

    fun resetTraces() {
        peakHoldArray = FloatArray(0)
        averageArray = FloatArray(0)
        averageCount = 0L
    }

    suspend fun runStream(
        source: SdrSource,
        settingsProvider: () -> SdrSettings,
        onFrame: (SpectrumFrame) -> Unit,
        onScanProgress: (ScanProgress) -> Unit = {},
        onSignalsDetected: (List<DetectedSignal>, Boolean) -> Int = { _, _ -> 0 },
        onScanPassComplete: (ScanProgress) -> Unit = {},
        audioTargetFreqProvider: () -> Long = { settingsProvider().centerFreqHz },
        onAudioSamples: (ShortArray, Float) -> Unit = { _, _ -> },
        onAudioActiveChanged: (Boolean) -> Unit = {},
        onError: (Throwable) -> Unit
    ) {
        val activeSettings = settingsProvider()
        var fftEngine = FftEngine(activeSettings.fftSize, activeSettings.windowType)
        var iqBuffer = ByteArray(activeSettings.fftSize * 2)
        var audioIqBuffer = ByteArray(maxOf(activeSettings.fftSize * 2, AUDIO_IQ_BYTES))
        var fftOut = FloatArray(activeSettings.fftSize)
        var smoothed = FloatArray(activeSettings.fftSize) { -110f }

        val audioDemodulator = AudioDemodulator(activeSettings.audioConfig.audioSampleRateHz)
        var audioWasActive = false
        var lastAudioDemodMode = activeSettings.audioConfig.demodMode

        var lastAppliedCenter = -1L
        var lastAppliedRate = -1
        var lastAppliedGain = -1
        var lastAppliedManualGain: Boolean? = null
        var lastAppliedAgc: Boolean? = null
        var lastAppliedBiasT: Boolean? = null
        var lastAppliedDirect = activeSettings.directSampling
        var lastAppliedPpm = Int.MIN_VALUE

        try {
            lastAppliedDirect = applyHardwareSettings(source, activeSettings, forceAll = true)
            lastAppliedCenter = activeSettings.centerFreqHz
            lastAppliedRate = activeSettings.sampleRateHz
            lastAppliedGain = activeSettings.gainTenthsDb
            lastAppliedManualGain = activeSettings.manualGainMode
            lastAppliedAgc = activeSettings.rtlAgcEnabled
            lastAppliedBiasT = activeSettings.biasTeeEnabled
            lastAppliedPpm = activeSettings.ppmCorrection

            while (currentCoroutineContext().isActive && source.isConnected) {
                val s = settingsProvider()

                if (s.fftSize != fftEngine.fftSize || s.windowType != fftEngine.windowType) {
                    fftEngine = FftEngine(s.fftSize, s.windowType)
                    iqBuffer = ByteArray(s.fftSize * 2)
                    if (audioIqBuffer.size < s.fftSize * 2) {
                        audioIqBuffer = ByteArray(s.fftSize * 2)
                    }
                    fftOut = FloatArray(s.fftSize)
                    smoothed = FloatArray(s.fftSize) { -110f }
                    resetTraces()
                }

                if (s.sampleRateHz != lastAppliedRate) {
                    source.setSampleRate(s.sampleRateHz)
                    lastAppliedRate = s.sampleRateHz
                    audioDemodulator.reset()
                }
                if (s.manualGainMode != lastAppliedManualGain) {
                    source.setGainMode(s.manualGainMode)
                    lastAppliedManualGain = s.manualGainMode
                }
                if (s.manualGainMode && s.gainTenthsDb != lastAppliedGain) {
                    source.setGain(s.gainTenthsDb)
                    lastAppliedGain = s.gainTenthsDb
                }
                if (s.rtlAgcEnabled != lastAppliedAgc) {
                    source.setRtlAgc(s.rtlAgcEnabled)
                    lastAppliedAgc = s.rtlAgcEnabled
                }
                if (s.biasTeeEnabled != lastAppliedBiasT) {
                    source.setBiasTee(s.biasTeeEnabled)
                    lastAppliedBiasT = s.biasTeeEnabled
                }
                if (s.directSampling != lastAppliedDirect && s.analyzerMode != AnalyzerMode.BAND_SCAN) {
                    source.setDirectSampling(s.directSampling)
                    lastAppliedDirect = s.directSampling
                    lastAppliedCenter = -1L
                }
                if (s.ppmCorrection != lastAppliedPpm) {
                    source.setPpmCorrection(s.ppmCorrection)
                    lastAppliedPpm = s.ppmCorrection
                }

                val shouldPlayAudio = s.analyzerMode == AnalyzerMode.LIVE_SPAN && s.audioConfig.enabled
                if (shouldPlayAudio != audioWasActive) {
                    audioWasActive = shouldPlayAudio
                    if (shouldPlayAudio) {
                        audioDemodulator.reset()
                    }
                    onAudioActiveChanged(shouldPlayAudio)
                }
                if (s.audioConfig.demodMode != lastAudioDemodMode) {
                    lastAudioDemodMode = s.audioConfig.demodMode
                    audioDemodulator.reset()
                }

                when (s.analyzerMode) {
                    AnalyzerMode.LIVE_SPAN -> {
                        if (s.centerFreqHz != lastAppliedCenter) {
                            source.setCenterFrequency(s.centerFreqHz)
                            source.flushBuffer()
                            lastAppliedCenter = s.centerFreqHz
                            resetTraces()
                            audioDemodulator.reset()
                        }

                        if (shouldPlayAudio) {
                            val chunkSize = maxOf(iqBuffer.size, AUDIO_IQ_BYTES)
                            if (audioIqBuffer.size != chunkSize) {
                                audioIqBuffer = ByteArray(chunkSize)
                            }
                            val read = readExactIq(source, audioIqBuffer, chunkSize)
                            if (read < iqBuffer.size) {
                                throw IllegalStateException("I/Q stream interrupted ($read bytes)")
                            }
                            // Copy the most recent FFT window for crisp spectrum display
                            System.arraycopy(
                                audioIqBuffer,
                                read - iqBuffer.size,
                                iqBuffer,
                                0,
                                iqBuffer.size
                            )

                            val targetHz = audioTargetFreqProvider()
                            val offsetHz = (targetHz - s.centerFreqHz).toDouble()
                            if (kotlin.math.abs(offsetHz) <= s.sampleRateHz * 0.48) {
                                val pcm = audioDemodulator.demodulate(
                                    iqBytes = audioIqBuffer,
                                    byteCount = read,
                                    iqSampleRateHz = s.sampleRateHz,
                                    offsetHz = offsetHz,
                                    mode = s.audioConfig.demodMode,
                                    volume = s.audioConfig.volume,
                                    squelchDbFs = s.audioConfig.squelchDbFs
                                )
                                onAudioSamples(pcm, audioDemodulator.lastChannelPowerDbFs)
                            } else {
                                onAudioSamples(ShortArray(0), -110f)
                            }
                        } else {
                            val read = readExactIq(source, iqBuffer, iqBuffer.size)
                            if (read < iqBuffer.size) {
                                throw IllegalStateException("I/Q stream interrupted ($read bytes)")
                            }
                        }

                        fftEngine.computePowerSpectrum(iqBuffer, fftOut)
                        val alpha = s.smoothingAlpha.coerceIn(0.08f, 1.0f)
                        for (i in fftOut.indices) {
                            smoothed[i] = smoothed[i] + alpha * (fftOut[i] - smoothed[i])
                        }

                        val startHz = s.centerFreqHz - (s.sampleRateHz / 2L)
                        val stopHz = s.centerFreqHz + (s.sampleRateHz / 2L)
                        val rbw = s.sampleRateHz.toFloat() / s.fftSize.toFloat()

                        val frame = buildFrame(
                            startFreqHz = startHz,
                            stopFreqHz = stopHz,
                            bins = smoothed.copyOf(),
                            rbwHz = rbw,
                            sweepPass = 0L,
                            sweepSpeedMhzPerSec = 0f
                        )
                        onFrame(frame)
                    }

                    AnalyzerMode.WIDEBAND_SWEEP -> {
                        lastAppliedCenter = -1L
                        val endedDirect = runWidebandSweepPass(
                            source = source,
                            settingsProvider = settingsProvider,
                            initialDirectMode = lastAppliedDirect,
                            fftEngine = fftEngine,
                            iqBuffer = iqBuffer,
                            fftOut = fftOut,
                            onFrame = onFrame
                        )
                        val desiredDirect = settingsProvider().directSampling
                        if (endedDirect != desiredDirect && source.isConnected) {
                            source.setDirectSampling(desiredDirect)
                        }
                        lastAppliedDirect = desiredDirect
                    }

                    AnalyzerMode.BAND_SCAN -> {
                        lastAppliedCenter = -1L
                        val endedDirect = runMinMaxBandScan(
                            source = source,
                            settingsProvider = settingsProvider,
                            initialDirectMode = lastAppliedDirect,
                            fftEngine = fftEngine,
                            iqBuffer = iqBuffer,
                            fftOut = fftOut,
                            onFrame = onFrame,
                            onScanProgress = onScanProgress,
                            onSignalsDetected = onSignalsDetected,
                            onScanPassComplete = onScanPassComplete
                        )
                        // Restore direct sampling preference accurately after scan finishes or stops
                        val desiredDirect = settingsProvider().directSampling
                        if (endedDirect != desiredDirect && source.isConnected) {
                            source.setDirectSampling(desiredDirect)
                        }
                        lastAppliedDirect = desiredDirect
                        if (!settingsProvider().scanConfig.continuousLoop) {
                            return
                        }
                    }
                }
            }
            if (currentCoroutineContext().isActive && !source.isConnected) {
                throw IllegalStateException("SDR stream disconnected")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (currentCoroutineContext().isActive) {
                onError(t)
            }
        } finally {
            if (audioWasActive) {
                onAudioActiveChanged(false)
            }
        }
    }

    companion object {
        private const val AUDIO_IQ_BYTES = 32_768
    }

    private suspend fun runWidebandSweepPass(
        source: SdrSource,
        settingsProvider: () -> SdrSettings,
        initialDirectMode: DirectSamplingMode,
        fftEngine: FftEngine,
        iqBuffer: ByteArray,
        fftOut: FloatArray,
        onFrame: (SpectrumFrame) -> Unit
    ): DirectSamplingMode {
        val initial = settingsProvider()
        val sweep = initial.sweepConfig
        val startHz = sweep.startFreqHz.coerceIn(100_000L, 1_760_000_000L)
        val stopHz = sweep.stopFreqHz.coerceIn(startHz + 250_000L, 1_766_000_000L)
        val totalSpanHz = (stopHz - startHz).toDouble()
        val displayBins = sweep.displayBins.coerceIn(256, 2048)

        val overlap = sweep.overlapRatio.coerceIn(0.05f, 0.45f)
        val usableFraction = 1.0 - overlap
        val usableSpanHz = (initial.sampleRateHz * usableFraction).coerceAtLeast(100_000.0)
        val stepHz = usableSpanHz.roundToLong()

        val composite = FloatArray(displayBins) { -115f }
        val binHits = IntArray(displayBins)
        var passNumber = 1L
        var activeDirectMode = initialDirectMode

        val cropEachSide = ((fftEngine.fftSize * overlap) / 2.0).toInt().coerceIn(0, fftEngine.fftSize / 4)
        val usableStartBin = cropEachSide
        val usableEndBin = fftEngine.fftSize - cropEachSide
        val hopAccum = FloatArray(fftEngine.fftSize)

        while (currentCoroutineContext().isActive &&
            source.isConnected &&
            settingsProvider().analyzerMode == AnalyzerMode.WIDEBAND_SWEEP
        ) {
            val s = settingsProvider()
            val curStart = s.sweepConfig.startFreqHz.coerceIn(100_000L, 1_760_000_000L)
            val curStop = s.sweepConfig.stopFreqHz.coerceIn(curStart + 250_000L, 1_766_000_000L)
            if (curStart != startHz ||
                curStop != stopHz ||
                s.sampleRateHz != initial.sampleRateHz ||
                s.fftSize != fftEngine.fftSize
            ) {
                resetTraces()
                return activeDirectMode
            }

            val passStartMs = System.currentTimeMillis()
            composite.fill(-115f)
            binHits.fill(0)

            var hopCenter = startHz + (stepHz / 2L)
            while (hopCenter - (stepHz / 2L) < stopHz &&
                currentCoroutineContext().isActive &&
                settingsProvider().analyzerMode == AnalyzerMode.WIDEBAND_SWEEP
            ) {
                val tunedCenter = hopCenter.coerceIn(startHz, stopHz.coerceAtMost(1_766_000_000L))
                val neededDirect = if (tunedCenter < 24_000_000L) {
                    DirectSamplingMode.Q_BRANCH
                } else {
                    DirectSamplingMode.DISABLED
                }
                if (neededDirect != activeDirectMode) {
                    source.setDirectSampling(neededDirect)
                    activeDirectMode = neededDirect
                }
                source.setCenterFrequency(tunedCenter)
                source.flushBuffer()

                hopAccum.fill(0f)
                val dwell = s.sweepConfig.dwellBuffers.coerceIn(1, 6)
                for (d in 0 until dwell) {
                    val read = readExactIq(source, iqBuffer, iqBuffer.size)
                    if (read < iqBuffer.size) {
                        throw IllegalStateException("Sweep I/Q read error ($read bytes)")
                    }
                    fftEngine.computePowerSpectrum(iqBuffer, fftOut)
                    for (k in 0 until fftEngine.fftSize) {
                        hopAccum[k] += fftOut[k]
                    }
                }
                val invDwell = 1f / dwell.toFloat()
                for (k in 0 until fftEngine.fftSize) {
                    hopAccum[k] *= invDwell
                }

                val binHz = s.sampleRateHz.toDouble() / fftEngine.fftSize.toDouble()
                val hopLeftHz = tunedCenter - (s.sampleRateHz / 2.0)

                for (k in usableStartBin until usableEndBin) {
                    val binFreqHz = hopLeftHz + (k + 0.5) * binHz
                    if (binFreqHz < startHz || binFreqHz > stopHz) continue
                    val outIdx = (((binFreqHz - startHz) / totalSpanHz) * (displayBins - 1))
                        .toInt()
                        .coerceIn(0, displayBins - 1)
                    val pwr = hopAccum[k]
                    if (binHits[outIdx] == 0 || pwr > composite[outIdx]) {
                        composite[outIdx] = pwr
                    }
                    binHits[outIdx]++
                }

                hopCenter += stepHz
            }

            var lastValid = -105f
            for (i in composite.indices) {
                if (binHits[i] > 0) {
                    lastValid = composite[i]
                } else {
                    composite[i] = lastValid
                }
            }

            val elapsedSec = ((System.currentTimeMillis() - passStartMs).coerceAtLeast(1L)) / 1000f
            val speedMhzSec = (totalSpanHz.toFloat() / 1_000_000f) / elapsedSec
            val effectiveRbw = (totalSpanHz.toFloat() / displayBins.toFloat())
                .coerceAtLeast(s.sampleRateHz.toFloat() / fftEngine.fftSize.toFloat())

            val frame = buildFrame(
                startFreqHz = startHz,
                stopFreqHz = stopHz,
                bins = composite.copyOf(),
                rbwHz = effectiveRbw,
                sweepPass = passNumber,
                sweepSpeedMhzPerSec = speedMhzSec
            )
            onFrame(frame)
            passNumber++
        }
        return activeDirectMode
    }

    private suspend fun runMinMaxBandScan(
        source: SdrSource,
        settingsProvider: () -> SdrSettings,
        initialDirectMode: DirectSamplingMode,
        fftEngine: FftEngine,
        iqBuffer: ByteArray,
        fftOut: FloatArray,
        onFrame: (SpectrumFrame) -> Unit,
        onScanProgress: (ScanProgress) -> Unit,
        onSignalsDetected: (List<DetectedSignal>, Boolean) -> Int,
        onScanPassComplete: (ScanProgress) -> Unit
    ): DirectSamplingMode {
        val initial = settingsProvider()
        val scanCfg = initial.scanConfig
        val minHz = scanCfg.minFreqHz.coerceIn(100_000L, 1_760_000_000L)
        val maxHz = scanCfg.maxFreqHz.coerceIn(minHz + 500_000L, 1_766_000_000L)
        val totalSpanHz = (maxHz - minHz).toDouble()
        val displayBins = 1024

        val overlap = 0.20f
        val usableSpanHz = (initial.sampleRateHz * (1.0 - overlap)).coerceAtLeast(150_000.0)
        val stepHz = usableSpanHz.roundToLong()
        val totalHops = ceil(totalSpanHz / stepHz.toDouble()).toInt().coerceAtLeast(1)

        val cropEachSide = ((fftEngine.fftSize * overlap) / 2.0).toInt().coerceIn(0, fftEngine.fftSize / 4)
        val usableStartBin = cropEachSide
        val usableEndBin = fftEngine.fftSize - cropEachSide

        val composite = FloatArray(displayBins) { -115f }
        val binHits = IntArray(displayBins)
        var passNumber = 1L
        var activeDirectMode: DirectSamplingMode = initialDirectMode

        while (currentCoroutineContext().isActive &&
            source.isConnected &&
            settingsProvider().analyzerMode == AnalyzerMode.BAND_SCAN
        ) {
            val s = settingsProvider()
            val curMinHz = s.scanConfig.minFreqHz.coerceIn(100_000L, 1_760_000_000L)
            val curMaxHz = s.scanConfig.maxFreqHz.coerceIn(curMinHz + 500_000L, 1_766_000_000L)
            if (curMinHz != minHz ||
                curMaxHz != maxHz ||
                s.sampleRateHz != initial.sampleRateHz ||
                s.fftSize != fftEngine.fftSize
            ) {
                resetTraces()
                return activeDirectMode
            }

            val passStartMs = System.currentTimeMillis()
            composite.fill(-115f)
            binHits.fill(0)
            var hopIdx = 0
            var totalSignalsInPass = 0
            var totalSavedInPass = 0
            var strongestPeakInPass: DetectedSignal? = null

            var hopCenter = minHz + (stepHz / 2L)
            while (hopCenter - (stepHz / 2L) < maxHz &&
                currentCoroutineContext().isActive &&
                settingsProvider().analyzerMode == AnalyzerMode.BAND_SCAN
            ) {
                val tunedCenter = hopCenter.coerceIn(minHz, maxHz.coerceAtMost(1_766_000_000L))
                val neededDirect = if (tunedCenter < 24_000_000L) {
                    DirectSamplingMode.Q_BRANCH
                } else {
                    DirectSamplingMode.DISABLED
                }
                if (neededDirect != activeDirectMode) {
                    source.setDirectSampling(neededDirect)
                    activeDirectMode = neededDirect
                }

                source.setCenterFrequency(tunedCenter)
                source.flushBuffer()

                val read = readExactIq(source, iqBuffer, iqBuffer.size)
                if (read < iqBuffer.size) {
                    throw IllegalStateException("Scan I/Q read error ($read bytes)")
                }
                fftEngine.computePowerSpectrum(iqBuffer, fftOut)

                val hopLeftHz = tunedCenter - (s.sampleRateHz / 2.0)
                val hopRightHz = tunedCenter + (s.sampleRateHz / 2.0)
                val binHz = s.sampleRateHz.toDouble() / fftEngine.fftSize.toDouble()

                // Map usable center bins into composite spectrum
                for (k in usableStartBin until usableEndBin) {
                    val binFreqHz = hopLeftHz + (k + 0.5) * binHz
                    if (binFreqHz < minHz || binFreqHz > maxHz) continue
                    val outIdx = (((binFreqHz - minHz) / totalSpanHz) * (displayBins - 1))
                        .toInt()
                        .coerceIn(0, displayBins - 1)
                    val pwr = fftOut[k]
                    if (binHits[outIdx] == 0 || pwr > composite[outIdx]) {
                        composite[outIdx] = pwr
                    }
                    binHits[outIdx]++
                }

                // Detect fair+ signals in this hop's usable window
                val liveScanCfg = settingsProvider().scanConfig
                val hopSeparationHz = if (tunedCenter <= 2_500_000L) {
                    minOf(liveScanCfg.minSeparationHz, 9_000L)
                } else {
                    liveScanCfg.minSeparationHz
                }
                val peaks = SignalDetector.detectPeaks(
                    binsDbFs = fftOut,
                    startFreqHz = hopLeftHz.roundToLong(),
                    stopFreqHz = hopRightHz.roundToLong(),
                    usableStartBin = usableStartBin,
                    usableEndBin = usableEndBin,
                    minSnrDb = liveScanCfg.minSnrDb,
                    minSeparationHz = hopSeparationHz
                ).filter { it.freqHz in minHz..maxHz }

                if (peaks.isNotEmpty()) {
                    totalSignalsInPass += peaks.size
                    val hopBest = peaks.maxWithOrNull(
                        compareBy<DetectedSignal> { it.snrDb }.thenBy { it.peakDbFs }
                    )
                    if (hopBest != null) {
                        val currentBest = strongestPeakInPass
                        if (currentBest == null ||
                            hopBest.snrDb > currentBest.snrDb ||
                            (hopBest.snrDb == currentBest.snrDb && hopBest.peakDbFs > currentBest.peakDbFs)
                        ) {
                            strongestPeakInPass = hopBest
                        }
                    }
                    if (liveScanCfg.onlySaveStrongest) {
                        onSignalsDetected(peaks, false)
                    } else {
                        totalSavedInPass += onSignalsDetected(peaks, true)
                    }
                }

                hopIdx++
                val elapsedMs = System.currentTimeMillis() - passStartMs
                if (hopIdx % 4 == 0 || hopCenter + stepHz - (stepHz / 2L) >= maxHz) {
                    onScanProgress(
                        ScanProgress(
                            isScanning = true,
                            currentFreqHz = tunedCenter,
                            minFreqHz = minHz,
                            maxFreqHz = maxHz,
                            completedHops = hopIdx.coerceAtMost(totalHops),
                            totalHops = totalHops,
                            signalsFoundInPass = totalSignalsInPass,
                            autoSavedInPass = totalSavedInPass,
                            elapsedMs = elapsedMs
                        )
                    )
                }

                // Emit incremental spectrum frames every 16 hops so user sees the full-band scan paint live
                if (hopIdx % 16 == 0) {
                    val elapsedSec = (elapsedMs.coerceAtLeast(1L)) / 1000f
                    val scannedMhz = ((tunedCenter - minHz).coerceAtLeast(1L)) / 1_000_000f
                    val frame = buildFrame(
                        startFreqHz = minHz,
                        stopFreqHz = maxHz,
                        bins = composite.copyOf(),
                        rbwHz = (totalSpanHz / displayBins).toFloat(),
                        sweepPass = passNumber,
                        sweepSpeedMhzPerSec = scannedMhz / elapsedSec
                    )
                    onFrame(frame)
                }

                hopCenter += stepHz
            }

            if (!currentCoroutineContext().isActive ||
                settingsProvider().analyzerMode != AnalyzerMode.BAND_SCAN
            ) {
                return activeDirectMode
            }

            // Final pass interpolation & frame emission
            var lastValid = -105f
            for (i in composite.indices) {
                if (binHits[i] > 0) {
                    lastValid = composite[i]
                } else {
                    composite[i] = lastValid
                }
            }

            val totalElapsedMs = (System.currentTimeMillis() - passStartMs).coerceAtLeast(1L)
            val speedMhzSec = (totalSpanHz.toFloat() / 1_000_000f) / (totalElapsedMs / 1000f)
            val finalFrame = buildFrame(
                startFreqHz = minHz,
                stopFreqHz = maxHz,
                bins = composite.copyOf(),
                rbwHz = (totalSpanHz / displayBins).toFloat(),
                sweepPass = passNumber,
                sweepSpeedMhzPerSec = speedMhzSec
            )
            onFrame(finalFrame)

            val endScanCfg = settingsProvider().scanConfig
            if (endScanCfg.onlySaveStrongest && endScanCfg.autoSaveFairSignals) {
                val best = strongestPeakInPass
                if (best != null) {
                    totalSavedInPass += onSignalsDetected(listOf(best), true)
                }
            }

            val doneProgress = ScanProgress(
                isScanning = endScanCfg.continuousLoop,
                currentFreqHz = maxHz,
                minFreqHz = minHz,
                maxFreqHz = maxHz,
                completedHops = totalHops,
                totalHops = totalHops,
                signalsFoundInPass = totalSignalsInPass,
                autoSavedInPass = totalSavedInPass,
                elapsedMs = totalElapsedMs,
                completedMessage = String.format(
                    Locale.US,
                    "Scan complete (%.1f–%.1f MHz): %d signals found, %d saved to library",
                    minHz / 1_000_000.0,
                    maxHz / 1_000_000.0,
                    totalSignalsInPass,
                    totalSavedInPass
                )
            )
            onScanProgress(doneProgress)

            if (!endScanCfg.continuousLoop) {
                onScanPassComplete(doneProgress)
                return activeDirectMode
            }
            passNumber++
        }
        return activeDirectMode
    }

    private fun buildFrame(
        startFreqHz: Long,
        stopFreqHz: Long,
        bins: FloatArray,
        rbwHz: Float,
        sweepPass: Long,
        sweepSpeedMhzPerSec: Float
    ): SpectrumFrame {
        if (peakHoldArray.size != bins.size) {
            peakHoldArray = bins.copyOf()
        } else {
            for (i in bins.indices) {
                peakHoldArray[i] = max(peakHoldArray[i], bins[i])
            }
        }

        if (averageArray.size != bins.size) {
            averageArray = bins.copyOf()
            averageCount = 1L
        } else {
            averageCount++
            val w = 1f / averageCount.coerceAtMost(20L).toFloat()
            for (i in bins.indices) {
                averageArray[i] = averageArray[i] + w * (bins[i] - averageArray[i])
            }
        }

        var peakIdx = 0
        var peakVal = bins[0]
        for (i in bins.indices) {
            val v = bins[i]
            if (v > peakVal) {
                peakVal = v
                peakIdx = i
            }
        }

        val sorted = bins.copyOf().also { it.sort() }
        val noiseFloor = sorted[(sorted.size * 0.25).toInt().coerceIn(0, sorted.lastIndex)]

        val span = (stopFreqHz - startFreqHz).coerceAtLeast(1L)
        val peakFreq = startFreqHz + ((peakIdx.toDouble() / (bins.size - 1).coerceAtLeast(1)) * span).roundToLong()

        return SpectrumFrame(
            startFreqHz = startFreqHz,
            stopFreqHz = stopFreqHz,
            binsDbFs = bins,
            peakHoldDbFs = peakHoldArray.copyOf(),
            averageDbFs = averageArray.copyOf(),
            peakFreqHz = peakFreq,
            peakPowerDbFs = peakVal,
            noiseFloorDbFs = noiseFloor,
            rbwHz = rbwHz,
            sweepPass = sweepPass,
            sweepSpeedMhzPerSec = sweepSpeedMhzPerSec,
            timestampMs = System.currentTimeMillis()
        )
    }

    private suspend fun readExactIq(source: SdrSource, buffer: ByteArray, size: Int): Int {
        val target = (size.coerceAtMost(buffer.size)) and 1.inv()
        if (target <= 0) return 0

        val first = source.readIqSamples(buffer, target)
        if (first <= 0 || first >= target) return first

        // Accumulate partial chunked reads cleanly if a source returns short USB/socket buffers
        var offset = first and 1.inv()
        val scratch = ByteArray(target)
        var attempts = 0
        while (offset < target && attempts < 6) {
            val needed = target - offset
            val chunk = source.readIqSamples(scratch, needed)
            if (chunk < 0) {
                return if (offset > 0) offset else chunk
            }
            if (chunk > 0) {
                val copyLen = chunk.coerceAtMost(needed)
                System.arraycopy(scratch, 0, buffer, offset, copyLen)
                offset += copyLen
            }
            attempts++
        }
        return offset and 1.inv()
    }

    private suspend fun applyHardwareSettings(
        source: SdrSource,
        s: SdrSettings,
        forceAll: Boolean
    ): DirectSamplingMode {
        var appliedDirect = DirectSamplingMode.DISABLED
        if (forceAll) {
            source.setSampleRate(s.sampleRateHz)
            appliedDirect = when (s.analyzerMode) {
                AnalyzerMode.LIVE_SPAN -> s.directSampling
                AnalyzerMode.WIDEBAND_SWEEP -> if (s.sweepConfig.startFreqHz < 24_000_000L) {
                    DirectSamplingMode.Q_BRANCH
                } else {
                    DirectSamplingMode.DISABLED
                }
                AnalyzerMode.BAND_SCAN -> if (s.scanConfig.minFreqHz < 24_000_000L) {
                    DirectSamplingMode.Q_BRANCH
                } else {
                    DirectSamplingMode.DISABLED
                }
            }
            if (appliedDirect != DirectSamplingMode.DISABLED) {
                source.setDirectSampling(appliedDirect)
            }
            if (s.ppmCorrection != 0) {
                source.setPpmCorrection(s.ppmCorrection)
            }
            source.setGainMode(s.manualGainMode)
            if (s.manualGainMode) {
                source.setGain(s.gainTenthsDb)
            }
            if (s.rtlAgcEnabled) {
                source.setRtlAgc(true)
            }
            if (s.biasTeeEnabled) {
                source.setBiasTee(true)
            }
            if (s.analyzerMode == AnalyzerMode.LIVE_SPAN) {
                source.setCenterFrequency(s.centerFreqHz)
                source.flushBuffer()
            }
        }
        return appliedDirect
    }
}
