package com.example.sdr.dsp

import com.example.sdr.model.DemodMode
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Real-time SDR audio demodulator converting 8-bit unsigned interleaved I/Q streams
 * into 48 kHz 16-bit mono PCM audio. Supports frequency translation (DDC) to any marker
 * offset inside the live span, channel filtering, squelch gating, and WFM/NFM/AM/USB/LSB/CW.
 */
class AudioDemodulator(
    private val audioSampleRateHz: Int = 48_000
) {
    private var ncoPhase = 0.0
    private var bfoPhase = 0.0

    private var lpfI = 0f
    private var lpfQ = 0f
    private var prevFmI = 0f
    private var prevFmQ = 0f
    private var deemphState = 0f
    private var amDcState = 0f
    private var squelchGain = 0f

    private var outAccum = 0f
    private var outAccumCount = 0
    private var interSampleCounter = 0.0

    var lastChannelPowerDbFs: Float = -110f
        private set

    fun reset() {
        ncoPhase = 0.0
        bfoPhase = 0.0
        lpfI = 0f
        lpfQ = 0f
        prevFmI = 0f
        prevFmQ = 0f
        deemphState = 0f
        amDcState = 0f
        squelchGain = 0f
        outAccum = 0f
        outAccumCount = 0
        interSampleCounter = 0.0
    }

    /**
     * Demodulates [byteCount] bytes from [iqBytes] (2 bytes per I/Q sample) at [iqSampleRateHz],
     * shifted by [offsetHz] from center, returning PCM 16-bit mono samples at [audioSampleRateHz].
     */
    fun demodulate(
        iqBytes: ByteArray,
        byteCount: Int,
        iqSampleRateHz: Int,
        offsetHz: Double,
        mode: DemodMode,
        volume: Float,
        squelchDbFs: Float
    ): ShortArray {
        val numIqSamples = (byteCount / 2).coerceAtMost(iqBytes.size / 2)
        if (numIqSamples <= 0 || iqSampleRateHz <= 0) return ShortArray(0)

        // Stage 1 decimation down to ~240 kHz intermediate rate for wideband FM & clean channel filtering
        val targetInterRate = if (iqSampleRateHz >= 300_000) 240_000.0 else iqSampleRateHz.toDouble()
        val decim1 = (iqSampleRateHz / targetInterRate).roundToInt().coerceAtLeast(1)
        val actualInterRate = iqSampleRateHz.toDouble() / decim1.toDouble()

        val dNco = -2.0 * PI * offsetHz / iqSampleRateHz.toDouble()
        val lpfAlpha = (1.0 - exp(-2.0 * PI * mode.bandwidthHz / actualInterRate)).toFloat().coerceIn(0.02f, 0.98f)
        val deemphAlpha = (1.0 - exp(-1.0 / (actualInterRate * 75e-6))).toFloat().coerceIn(0.01f, 0.95f)
        val bfoFreqHz = if (mode == DemodMode.CW) 700.0 else 1200.0
        val dBfo = 2.0 * PI * bfoFreqHz / actualInterRate
        val audioStepRatio = actualInterRate / audioSampleRateHz.toDouble()

        val estimatedOut = ((numIqSamples / decim1) / audioStepRatio).toInt() + 8
        val pcmBuffer = ShortArray(estimatedOut.coerceAtLeast(1))
        var pcmLen = 0

        var sumI = 0f
        var sumQ = 0f
        var decimCount = 0
        var powerSumSq = 0f
        var interCount = 0

        val inv127 = 1f / 127.5f
        val invDecim = 1f / decim1.toFloat()

        for (n in 0 until numIqSamples) {
            val rawI = ((iqBytes[n * 2].toInt() and 0xFF) - 127.5f) * inv127
            val rawQ = ((iqBytes[n * 2 + 1].toInt() and 0xFF) - 127.5f) * inv127

            // DDC rotation
            val c = cos(ncoPhase).toFloat()
            val s = sin(ncoPhase).toFloat()
            val rotI = rawI * c - rawQ * s
            val rotQ = rawI * s + rawQ * c
            ncoPhase += dNco
            if (ncoPhase > PI) ncoPhase -= 2.0 * PI
            else if (ncoPhase < -PI) ncoPhase += 2.0 * PI

            sumI += rotI
            sumQ += rotQ
            decimCount++

            if (decimCount >= decim1) {
                val iDown = sumI * invDecim
                val qDown = sumQ * invDecim
                sumI = 0f
                sumQ = 0f
                decimCount = 0

                // Channel LPF
                lpfI += lpfAlpha * (iDown - lpfI)
                lpfQ += lpfAlpha * (qDown - lpfQ)

                val pwr = lpfI * lpfI + lpfQ * lpfQ
                powerSumSq += pwr
                interCount++

                val demodSample = when (mode) {
                    DemodMode.WFM -> {
                        val dot = lpfI * prevFmI + lpfQ * prevFmQ
                        val cross = lpfQ * prevFmI - lpfI * prevFmQ
                        prevFmI = lpfI
                        prevFmQ = lpfQ
                        val instFreq = atan2(cross, dot)
                        deemphState += deemphAlpha * (instFreq * 0.42f - deemphState)
                        deemphState
                    }
                    DemodMode.NFM -> {
                        val dot = lpfI * prevFmI + lpfQ * prevFmQ
                        val cross = lpfQ * prevFmI - lpfI * prevFmQ
                        prevFmI = lpfI
                        prevFmQ = lpfQ
                        atan2(cross, dot) * 1.6f
                    }
                    DemodMode.AM -> {
                        val env = sqrt(pwr)
                        amDcState = amDcState * 0.996f + env * 0.004f
                        (env - amDcState) * 5.0f
                    }
                    DemodMode.USB -> {
                        val bC = cos(bfoPhase).toFloat()
                        val bS = sin(bfoPhase).toFloat()
                        bfoPhase += dBfo
                        if (bfoPhase > 2.0 * PI) bfoPhase -= 2.0 * PI
                        (lpfI * bC - lpfQ * bS) * 6.0f
                    }
                    DemodMode.LSB -> {
                        val bC = cos(bfoPhase).toFloat()
                        val bS = sin(bfoPhase).toFloat()
                        bfoPhase += dBfo
                        if (bfoPhase > 2.0 * PI) bfoPhase -= 2.0 * PI
                        (lpfI * bC + lpfQ * bS) * 6.0f
                    }
                    DemodMode.CW -> {
                        val bC = cos(bfoPhase).toFloat()
                        val bS = sin(bfoPhase).toFloat()
                        bfoPhase += dBfo
                        if (bfoPhase > 2.0 * PI) bfoPhase -= 2.0 * PI
                        (lpfI * bC - lpfQ * bS) * 7.5f
                    }
                }

                outAccum += demodSample
                outAccumCount++
                interSampleCounter += 1.0

                if (interSampleCounter >= audioStepRatio) {
                    interSampleCounter -= audioStepRatio
                    val avgAudio = if (outAccumCount > 0) outAccum / outAccumCount.toFloat() else 0f
                    outAccum = 0f
                    outAccumCount = 0

                    // Smooth squelch gate based on latest channel power
                    val blockDb = if (interCount > 0) {
                        10f * log10((powerSumSq / interCount.toFloat()) + 1e-12f)
                    } else -110f
                    val targetGate = if (blockDb >= squelchDbFs) 1f else 0f
                    squelchGain += 0.04f * (targetGate - squelchGain)

                    val scaled = tanh((avgAudio * volume * squelchGain).toDouble()).toFloat()
                    if (pcmLen < pcmBuffer.size) {
                        pcmBuffer[pcmLen++] = (scaled * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                    }
                }
            }
        }

        if (interCount > 0) {
            lastChannelPowerDbFs = (10f * log10((powerSumSq / interCount.toFloat()) + 1e-12f))
                .coerceIn(-125f, 0f)
        }

        return if (pcmLen == pcmBuffer.size) pcmBuffer else pcmBuffer.copyOf(pcmLen)
    }
}
