package com.example.sdr.driver

import com.example.sdr.model.DirectSamplingMode
import com.example.sdr.model.SdrSourceType
import com.example.sdr.model.TunerType

interface SdrSource {
    val sourceType: SdrSourceType
    val tunerType: TunerType
    val isConnected: Boolean

    suspend fun open(): Result<Unit>
    suspend fun close()

    suspend fun setCenterFrequency(freqHz: Long)
    suspend fun setSampleRate(sampleRateHz: Int)
    suspend fun setGainMode(manual: Boolean)
    suspend fun setGain(tenthsDb: Int)
    suspend fun setRtlAgc(enabled: Boolean)
    suspend fun setBiasTee(enabled: Boolean)
    suspend fun setDirectSampling(mode: DirectSamplingMode)
    suspend fun setPpmCorrection(ppm: Int)

    /**
     * Reads [byteCount] unsigned 8-bit interleaved I/Q bytes into [buffer].
     * Returns number of bytes read, or <= 0 on stream end / error.
     */
    suspend fun readIqSamples(buffer: ByteArray, byteCount: Int): Int

    /**
     * Discards buffered post-retune samples so frequency sweep hops stay phase-clean.
     */
    suspend fun flushBuffer()
}
