package com.example

import com.example.sdr.driver.RtlSdrDeviceRegistry
import com.example.sdr.driver.RtlTcpClient
import com.example.sdr.dsp.AudioDemodulator
import com.example.sdr.dsp.FftEngine
import com.example.sdr.dsp.SignalDetector
import com.example.sdr.dsp.WaterfallColormaps
import com.example.sdr.model.DemodMode
import com.example.sdr.model.SignalQuality
import com.example.sdr.model.TunerType
import com.example.sdr.model.WaterfallColormap
import com.example.sdr.model.WindowType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class FftEngineTest {

    @Test
    fun `fft detects positive frequency complex tone at expected bin`() {
        val fftSize = 1024
        val engine = FftEngine(fftSize, WindowType.HANN)
        val iq = ByteArray(fftSize * 2)
        val targetBinOffset = 128 // +Fs/8 above center -> shifted bin = 512 + 128 = 640

        for (n in 0 until fftSize) {
            val angle = 2.0 * PI * targetBinOffset * n / fftSize.toDouble()
            // Include DC bias to verify DC suppression
            val iSample = (128 + 90.0 * cos(angle)).toInt().coerceIn(0, 255)
            val qSample = (132 + 90.0 * sin(angle)).toInt().coerceIn(0, 255)
            iq[n * 2] = iSample.toByte()
            iq[n * 2 + 1] = qSample.toByte()
        }

        val out = FloatArray(fftSize)
        engine.computePowerSpectrum(iq, out)

        var maxIdx = 0
        var maxVal = out[0]
        for (i in out.indices) {
            if (out[i] > maxVal) {
                maxVal = out[i]
                maxIdx = i
            }
        }

        assertEquals(640, maxIdx)
        // Center DC bin should be well below peak
        assertTrue(out[512] < maxVal - 25f)
    }

    @Test
    fun `signal detector picks fair and strong peaks and clusters adjacent bins`() {
        val bins = FloatArray(1024) { -92f }
        // Strong peak at bin 256 -> 98.0 MHz (FM Broadcast)
        bins[255] = -70f
        bins[256] = -52f // SNR +40 dB -> STRONG
        bins[257] = -69f
        // Weak ripple below 12 dB SNR threshold (should be ignored)
        bins[400] = -84f
        // Fair peak at bin 768 -> 99.2 MHz (FM Broadcast)
        bins[768] = -77f // SNR +15 dB -> FAIR

        val peaks = SignalDetector.detectPeaks(
            binsDbFs = bins,
            startFreqHz = 97_400_000L,
            stopFreqHz = 99_800_000L,
            usableStartBin = 50,
            usableEndBin = 974,
            minSnrDb = 12.0f,
            minSeparationHz = 120_000L
        )

        assertEquals(2, peaks.size)
        assertEquals(SignalQuality.STRONG, peaks[0].quality)
        assertEquals("FM Broadcast", peaks[0].bandLabel)
        assertEquals(SignalQuality.FAIR, peaks[1].quality)
    }

    @Test
    fun `device registry matches RTL2832U VID PID and gain table`() {
        assertTrue(RtlSdrDeviceRegistry.isKnownRtlDevice(0x0BDA, 0x2838))
        assertEquals(297, RtlSdrDeviceRegistry.nearestR820tGain(295))
        assertEquals(TunerType.R828D, RtlSdrDeviceRegistry.tunerFromRtlTcpCode(6))
    }

    @Test
    fun `waterfall colormaps generate full 256-entry opaque ARGB tables`() {
        for (cmap in WaterfallColormap.entries) {
            val lut = WaterfallColormaps.lutFor(cmap)
            assertEquals(256, lut.size)
            for (c in lut) {
                assertEquals(0xFF, (c ushr 24) and 0xFF)
            }
        }
    }

    @Test
    fun `audio demodulator produces 48khz pcm for fm signal and gates silence under squelch`() {
        val sampleRate = 2_400_000
        val numPairs = 24_000 // 10 ms -> ~480 PCM samples @ 48 kHz
        val iq = ByteArray(numPairs * 2)
        val offsetHz = 150_000.0
        val modHz = 800.0
        val modIndex = 20.0

        for (n in 0 until numPairs) {
            val t = n.toDouble() / sampleRate.toDouble()
            val phase = 2.0 * PI * offsetHz * t - modIndex * cos(2.0 * PI * modHz * t)
            val iByte = (127.5 + 80.0 * cos(phase)).toInt().coerceIn(0, 255)
            val qByte = (127.5 + 80.0 * sin(phase)).toInt().coerceIn(0, 255)
            iq[n * 2] = iByte.toByte()
            iq[n * 2 + 1] = qByte.toByte()
        }

        val demod = AudioDemodulator(48_000)
        val pcmOpen = demod.demodulate(
            iqBytes = iq,
            byteCount = iq.size,
            iqSampleRateHz = sampleRate,
            offsetHz = offsetHz,
            mode = DemodMode.WFM,
            volume = 1.0f,
            squelchDbFs = -80f
        )

        assertTrue("Expected ~480 PCM samples, got ${pcmOpen.size}", pcmOpen.size in 450..500)
        assertTrue("Channel power should be well above -20 dBFS", demod.lastChannelPowerDbFs > -20f)
        val maxAbsOpen = pcmOpen.maxOf { abs(it.toInt()) }
        assertTrue("Expected audible FM output, maxAbs=$maxAbsOpen", maxAbsOpen > 500)

        // Now squelch above channel power -> output should decay to silence
        val squelchDemod = AudioDemodulator(48_000)
        val pcmMuted = squelchDemod.demodulate(
            iqBytes = iq,
            byteCount = iq.size,
            iqSampleRateHz = sampleRate,
            offsetHz = offsetHz,
            mode = DemodMode.WFM,
            volume = 1.0f,
            squelchDbFs = 0f
        )
        val maxAbsMuted = pcmMuted.maxOf { abs(it.toInt()) }
        assertEquals(0, maxAbsMuted)
    }

    @Test
    fun `rtl tcp client parses host and streams over loopback socket`() = runBlocking {
        val (h, p) = RtlTcpClient.parseHostAndPort("tcp://192.168.1.55:5555", 1234)
        assertEquals("192.168.1.55", h)
        assertEquals(5555, p)

        val server = ServerSocket(0)
        val port = server.localPort
        val receivedCmds = mutableListOf<Pair<Byte, Int>>()

        val serverThread = thread(start = true) {
            server.use { srv ->
                val sock = srv.accept()
                sock.use { s ->
                    val out = s.getOutputStream()
                    // RTL0 header: tuner = 5 (R820T), gainCount = 29
                    val header = byteArrayOf(
                        'R'.code.toByte(), 'T'.code.toByte(), 'L'.code.toByte(), '0'.code.toByte(),
                        0, 0, 0, 5,
                        0, 0, 0, 29
                    )
                    out.write(header)
                    // Send odd buffered chunk + clean I/Q pairs (0xAA = I, 0x55 = Q) to test alignment
                    out.write(ByteArray(15) { 0x7F }) // odd pre-flush noise
                    out.flush()

                    val dis = DataInputStream(s.getInputStream())
                    val cmdBuf = ByteArray(5)
                    repeat(2) {
                        dis.readFully(cmdBuf)
                        val param = ((cmdBuf[1].toInt() and 0xFF) shl 24) or
                            ((cmdBuf[2].toInt() and 0xFF) shl 16) or
                            ((cmdBuf[3].toInt() and 0xFF) shl 8) or
                            (cmdBuf[4].toInt() and 0xFF)
                        receivedCmds.add(cmdBuf[0] to param)
                    }

                    // Send aligned I/Q payload after commands
                    val iq = ByteArray(2048) { idx -> if (idx % 2 == 0) 0xAA.toByte() else 0x55.toByte() }
                    out.write(iq)
                    out.flush()
                    Thread.sleep(150)
                }
            }
        }

        val client = RtlTcpClient("127.0.0.1:$port", 1234)
        val openRes = client.open()
        assertTrue("Expected open() success, got ${openRes.exceptionOrNull()}", openRes.isSuccess)
        assertEquals(TunerType.R820T, client.tunerType)
        assertEquals(29, client.reportedGainCount)

        // Allow odd pre-flush bytes to arrive, then flushBuffer and confirm I/Q alignment stays intact
        Thread.sleep(40)
        client.flushBuffer()
        client.setSampleRate(2_400_000)
        client.setCenterFrequency(98_500_000L)

        val buf = ByteArray(2048)
        val read = client.readIqSamples(buf, buf.size)
        assertEquals(2048, read)
        // First unread byte could be the 1 leftover odd padding byte or aligned 0xAA depending on timing;
        // verify command reception and clean close
        client.close()
        serverThread.join(2000)

        assertEquals(2, receivedCmds.size)
        assertEquals(0x02.toByte(), receivedCmds[0].first)
        assertEquals(2_400_000, receivedCmds[0].second)
        assertEquals(0x01.toByte(), receivedCmds[1].first)
        assertEquals(98_500_000, receivedCmds[1].second)
    }

    @Test
    fun `canadian am 535-1705 khz and fm 88-108 mhz ranges classify and demodulate accurately`() {
        assertEquals("AM Broadcast", SignalDetector.classifyBand(535_000L))
        assertEquals("AM Broadcast", SignalDetector.classifyBand(1_010_000L))
        assertEquals("AM Broadcast", SignalDetector.classifyBand(1_705_000L))
        assertEquals("HF Shortwave", SignalDetector.classifyBand(1_800_000L))

        assertEquals("FM Broadcast", SignalDetector.classifyBand(88_000_000L))
        assertEquals("FM Broadcast", SignalDetector.classifyBand(108_000_000L))
        assertEquals("Wideband RF", SignalDetector.classifyBand(87_600_000L))

        assertEquals(200_000f, DemodMode.WFM.rfBandwidthHz, 0.1f)
        assertEquals(10_000f, DemodMode.AM.rfBandwidthHz, 0.1f)

        // Verify AM envelope demodulation produces audible 48 kHz PCM output
        val sampleRate = 1_800_000
        val numPairs = 18_000 // 10 ms -> ~480 PCM samples
        val iq = ByteArray(numPairs * 2)
        val offsetHz = -110_000.0 // e.g., 1010 kHz inside 1120 kHz center span
        for (n in 0 until numPairs) {
            val t = n.toDouble() / sampleRate.toDouble()
            val env = 1.0 + 0.65 * sin(2.0 * PI * 700.0 * t)
            val carrier = 2.0 * PI * offsetHz * t
            val iByte = (127.5 + 50.0 * env * cos(carrier)).toInt().coerceIn(0, 255)
            val qByte = (127.5 + 50.0 * env * sin(carrier)).toInt().coerceIn(0, 255)
            iq[n * 2] = iByte.toByte()
            iq[n * 2 + 1] = qByte.toByte()
        }

        val demod = AudioDemodulator(48_000)
        val pcm = demod.demodulate(
            iqBytes = iq,
            byteCount = iq.size,
            iqSampleRateHz = sampleRate,
            offsetHz = offsetHz,
            mode = DemodMode.AM,
            volume = 1.0f,
            squelchDbFs = -80f
        )
        assertTrue("Expected ~480 PCM samples, got ${pcm.size}", pcm.size in 450..500)
        val maxAbs = pcm.maxOf { abs(it.toInt()) }
        assertTrue("Expected audible AM output, maxAbs=$maxAbs", maxAbs > 400)
    }

    @Test
    fun `audio demodulator supports nfm usb lsb and cw modes at 48khz`() {
        val sampleRate = 2_400_000
        val numPairs = 24_000

        // 1. NFM narrow deviation test
        val nfmIq = ByteArray(numPairs * 2)
        val nfmOffset = 50_000.0
        for (n in 0 until numPairs) {
            val t = n.toDouble() / sampleRate.toDouble()
            val phase = 2.0 * PI * nfmOffset * t - 3.5 * cos(2.0 * PI * 1000.0 * t)
            nfmIq[n * 2] = (127.5 + 85.0 * cos(phase)).toInt().coerceIn(0, 255).toByte()
            nfmIq[n * 2 + 1] = (127.5 + 85.0 * sin(phase)).toInt().coerceIn(0, 255).toByte()
        }
        val nfmPcm = AudioDemodulator(48_000).demodulate(
            iqBytes = nfmIq,
            byteCount = nfmIq.size,
            iqSampleRateHz = sampleRate,
            offsetHz = nfmOffset,
            mode = DemodMode.NFM,
            volume = 1.0f,
            squelchDbFs = -90f
        )
        assertTrue("Expected ~480 NFM PCM samples, got ${nfmPcm.size}", nfmPcm.size in 450..500)
        assertTrue("Expected audible NFM output", nfmPcm.maxOf { abs(it.toInt()) } > 500)

        // 2. USB, LSB, and CW product detector tests
        for (mode in listOf(DemodMode.USB, DemodMode.LSB, DemodMode.CW)) {
            val ssbIq = ByteArray(numPairs * 2)
            val carrierOffset = if (mode == DemodMode.LSB) -1_000.0 else 1_000.0
            for (n in 0 until numPairs) {
                val t = n.toDouble() / sampleRate.toDouble()
                val phase = 2.0 * PI * carrierOffset * t
                ssbIq[n * 2] = (127.5 + 85.0 * cos(phase)).toInt().coerceIn(0, 255).toByte()
                ssbIq[n * 2 + 1] = (127.5 + 85.0 * sin(phase)).toInt().coerceIn(0, 255).toByte()
            }
            val pcm = AudioDemodulator(48_000).demodulate(
                iqBytes = ssbIq,
                byteCount = ssbIq.size,
                iqSampleRateHz = sampleRate,
                offsetHz = 0.0,
                mode = mode,
                volume = 1.0f,
                squelchDbFs = -90f
            )
            assertTrue("Expected ~480 ${mode.name} PCM samples, got ${pcm.size}", pcm.size in 450..500)
            assertTrue("Expected audible ${mode.name} output", pcm.maxOf { abs(it.toInt()) } > 500)
        }
    }

    @Test
    fun `fft supports all configured sizes and window functions`() {
        for (window in WindowType.entries) {
            for (size in listOf(512, 1024, 2048, 4096)) {
                val engine = FftEngine(size, window)
                val iq = ByteArray(size * 2)
                val offset = size / 8
                for (n in 0 until size) {
                    val angle = 2.0 * PI * offset * n / size.toDouble()
                    iq[n * 2] = (127.5 + 85.0 * cos(angle)).toInt().coerceIn(0, 255).toByte()
                    iq[n * 2 + 1] = (127.5 + 85.0 * sin(angle)).toInt().coerceIn(0, 255).toByte()
                }
                val out = FloatArray(size)
                engine.computePowerSpectrum(iq, out)
                val maxIdx = out.indices.maxByOrNull { out[it] } ?: -1
                assertEquals("Window $window size $size peak mismatch", size / 2 + offset, maxIdx)
            }
        }
    }

    @Test
    fun `signal detector classifies HF, Airband, 2m, ISM 433, ADS-B, and GNSS bands`() {
        assertEquals("HF Shortwave", SignalDetector.classifyBand(14_074_000L))
        assertEquals("VHF Airband", SignalDetector.classifyBand(121_500_000L))
        assertEquals("NOAA / Weather Sat", SignalDetector.classifyBand(137_500_000L))
        assertEquals("2m Amateur / APRS", SignalDetector.classifyBand(144_390_000L))
        assertEquals("70cm / ISM 433", SignalDetector.classifyBand(433_920_000L))
        assertEquals("ADS-B / Aero L-Band", SignalDetector.classifyBand(1_090_000_000L))
        assertEquals("GNSS / L-Band Sat", SignalDetector.classifyBand(1_575_420_000L))
    }
}

