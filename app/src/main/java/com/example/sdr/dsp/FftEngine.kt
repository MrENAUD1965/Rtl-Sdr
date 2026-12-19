package com.example.sdr.dsp

import com.example.sdr.model.WindowType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin

/**
 * High-performance Radix-2 Cooley-Tukey complex FFT engine for 8-bit unsigned interleaved I/Q
 * SDR streams. Performs DC-spike removal, configurable windowing, FFT-shift (DC at center),
 * and dBFS power calculation.
 */
class FftEngine(
    val fftSize: Int,
    val windowType: WindowType
) {
    init {
        require(fftSize >= 64 && (fftSize and (fftSize - 1)) == 0) {
            "FFT size must be a power of 2 >= 64, got $fftSize"
        }
    }

    private val levels = Integer.numberOfTrailingZeros(fftSize)
    private val bitReverse = IntArray(fftSize) { i ->
        Integer.reverse(i) ushr (32 - levels)
    }

    private val cosTable = FloatArray(fftSize / 2) { k ->
        cos(2.0 * PI * k / fftSize).toFloat()
    }
    private val sinTable = FloatArray(fftSize / 2) { k ->
        sin(2.0 * PI * k / fftSize).toFloat()
    }

    private val window = FloatArray(fftSize) { n ->
        val x = 2.0 * PI * n / (fftSize - 1)
        when (windowType) {
            WindowType.BLACKMAN_HARRIS -> (
                0.35875 -
                    0.48829 * cos(x) +
                    0.14128 * cos(2.0 * x) -
                    0.01168 * cos(3.0 * x)
                ).toFloat()
            WindowType.HANN -> (0.5 * (1.0 - cos(x))).toFloat()
            WindowType.HAMMING -> (0.54 - 0.46 * cos(x)).toFloat()
            WindowType.RECTANGULAR -> 1.0f
        }
    }

    private val real = FloatArray(fftSize)
    private val imag = FloatArray(fftSize)
    private val scaleNorm = 1.0f / (fftSize.toFloat() * 127.5f)

    /**
     * Computes shifted dBFS power spectrum into [outDbFs] (size must be >= [fftSize]).
     * [iqBytes] contains interleaved unsigned 8-bit [I0, Q0, I1, Q1, ...].
     */
    fun computePowerSpectrum(iqBytes: ByteArray, outDbFs: FloatArray) {
        val needed = fftSize * 2
        if (iqBytes.size < needed || outDbFs.size < fftSize) return

        // 1. Compute DC mean for I and Q to suppress center DC spike
        var sumI = 0L
        var sumQ = 0L
        var idx = 0
        for (n in 0 until fftSize) {
            sumI += (iqBytes[idx].toInt() and 0xFF)
            sumQ += (iqBytes[idx + 1].toInt() and 0xFF)
            idx += 2
        }
        val meanI = sumI.toFloat() / fftSize.toFloat()
        val meanQ = sumQ.toFloat() / fftSize.toFloat()

        // 2. Apply window + bit-reversed permutation into working buffers
        for (n in 0 until fftSize) {
            val rev = bitReverse[n]
            val bIdx = n * 2
            val w = window[n]
            real[rev] = ((iqBytes[bIdx].toInt() and 0xFF) - meanI) * w
            imag[rev] = ((iqBytes[bIdx + 1].toInt() and 0xFF) - meanQ) * w
        }

        // 3. In-place Cooley-Tukey Radix-2 DIT FFT
        var size = 2
        while (size <= fftSize) {
            val halfSize = size ushr 1
            val tableStep = fftSize / size
            var i = 0
            while (i < fftSize) {
                var k = 0
                for (j in i until i + halfSize) {
                    val l = j + halfSize
                    val tRe = cosTable[k]
                    val tIm = -sinTable[k]
                    val rL = real[l]
                    val iL = imag[l]
                    val tempRe = rL * tRe - iL * tIm
                    val tempIm = rL * tIm + iL * tRe
                    real[l] = real[j] - tempRe
                    imag[l] = imag[j] - tempIm
                    real[j] += tempRe
                    imag[j] += tempIm
                    k += tableStep
                }
                i += size
            }
            size = size shl 1
        }

        // 4. Magnitude squared -> dBFS with FFT-shift (negative freqs first, positive second)
        val half = fftSize ushr 1
        val gainComp = -windowType.coherentGainDb
        val normSq = scaleNorm * scaleNorm
        for (i in 0 until fftSize) {
            val shiftedIdx = (i + half) and (fftSize - 1)
            val re = real[shiftedIdx]
            val im = imag[shiftedIdx]
            val pwr = (re * re + im * im) * normSq + 1e-12f
            val db = (10.0f * log10(pwr)) + gainComp
            outDbFs[i] = db.coerceIn(-130f, 5f)
        }
    }
}
