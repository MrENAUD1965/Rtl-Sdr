package com.example.sdr.dsp

import com.example.sdr.model.DetectedSignal
import com.example.sdr.model.SignalQuality
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Detects fair-or-better RF signal peaks from an FFT power array by estimating the
 * local noise floor, identifying local maxima above [minSnrDb], clustering adjacent
 * occupied bins within [minSeparationHz], and classifying the frequency band.
 */
object SignalDetector {

    fun detectPeaks(
        binsDbFs: FloatArray,
        startFreqHz: Long,
        stopFreqHz: Long,
        usableStartBin: Int = 0,
        usableEndBin: Int = binsDbFs.size,
        minSnrDb: Float = 12.0f,
        minSeparationHz: Long = 120_000L
    ): List<DetectedSignal> {
        if (binsDbFs.size < 8) return emptyList()
        val uStart = usableStartBin.coerceIn(1, binsDbFs.size - 2)
        val uEnd = usableEndBin.coerceIn(uStart + 2, binsDbFs.size - 1)
        val sliceSize = uEnd - uStart
        if (sliceSize < 4) return emptyList()

        // Estimate noise floor from 25th percentile of usable bins
        val sorted = FloatArray(sliceSize) { idx -> binsDbFs[uStart + idx] }.also { it.sort() }
        val noiseFloor = sorted[(sliceSize * 0.25).toInt().coerceIn(0, sorted.lastIndex)]
        val threshold = noiseFloor + minSnrDb

        val totalSpanHz = (stopFreqHz - startFreqHz).coerceAtLeast(1L)
        val binHz = totalSpanHz.toDouble() / binsDbFs.size.toDouble()

        val rawCandidates = mutableListOf<DetectedSignal>()
        for (i in uStart until uEnd) {
            val v = binsDbFs[i]
            if (v >= threshold && v >= binsDbFs[i - 1] && v >= binsDbFs[i + 1]) {
                val freqHz = startFreqHz + ((i + 0.5) * binHz).roundToLong()
                val snr = v - noiseFloor
                rawCandidates.add(
                    DetectedSignal(
                        freqHz = freqHz,
                        peakDbFs = v,
                        noiseFloorDbFs = noiseFloor,
                        snrDb = snr,
                        quality = SignalQuality.fromSnr(snr),
                        bandLabel = classifyBand(freqHz)
                    )
                )
            }
        }

        if (rawCandidates.isEmpty()) return emptyList()

        // Non-maximum suppression: sort strongest first and keep peaks >= minSeparationHz apart
        val sortedCandidates = rawCandidates.sortedByDescending { it.snrDb }
        val accepted = mutableListOf<DetectedSignal>()
        for (candidate in sortedCandidates) {
            val tooClose = accepted.any { existing ->
                abs(existing.freqHz - candidate.freqHz) < minSeparationHz
            }
            if (!tooClose) {
                accepted.add(candidate)
            }
        }
        return accepted.sortedBy { it.freqHz }
    }

    fun classifyBand(freqHz: Long): String {
        val mhz = freqHz / 1_000_000.0
        return when {
            freqHz in 535_000L..1_705_000L -> "AM Broadcast"
            mhz < 30.0 -> "HF Shortwave"
            mhz < 50.0 -> "VHF Low"
            mhz in 50.0..54.0 -> "6m Amateur"
            freqHz in 88_000_000L..108_000_000L -> "FM Broadcast"
            mhz in 108.0..118.0 -> "VOR / ILS Nav"
            mhz in 118.0..137.0 -> "VHF Airband"
            mhz in 137.0..138.2 -> "NOAA / Weather Sat"
            mhz in 144.0..148.0 -> "2m Amateur / APRS"
            mhz in 156.0..163.0 -> "Marine / WX Radio"
            mhz in 163.0..225.0 -> "VHF High / DAB"
            mhz in 225.0..400.0 -> "UHF Airband"
            mhz in 400.0..406.0 -> "Radiosonde / Sat"
            mhz in 420.0..450.0 -> "70cm / ISM 433"
            mhz in 450.0..470.0 -> "UHF Business / GMRS"
            mhz in 700.0..869.0 -> "UHF Public Safety / LTE"
            mhz in 869.0..928.0 -> "ISM 868/915 MHz"
            mhz in 960.0..1215.0 -> "ADS-B / Aero L-Band"
            mhz in 1240.0..1300.0 -> "23cm Amateur"
            mhz in 1525.0..1610.0 -> "GNSS / L-Band Sat"
            else -> "Wideband RF"
        }
    }
}
