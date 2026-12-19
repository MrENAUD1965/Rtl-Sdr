package com.example.sdr.driver

import com.example.sdr.model.DirectSamplingMode
import com.example.sdr.model.SdrSourceType
import com.example.sdr.model.TunerType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Real rtl_tcp binary protocol client.
 * Connects to an rtl_tcp server (Windows, Linux, macOS, or Android USB bridge) over TCP,
 * parses the 12-byte RTL0 header, sends 5-byte big-endian tuning commands, and streams 8-bit I/Q.
 */
class RtlTcpClient(
    rawHost: String,
    rawPort: Int
) : SdrSource {

    val host: String
    val port: Int

    init {
        val (parsedHost, parsedPort) = parseHostAndPort(rawHost, rawPort)
        host = parsedHost
        port = parsedPort
    }

    override val sourceType: SdrSourceType = SdrSourceType.RTL_TCP
    override var tunerType: TunerType = TunerType.UNKNOWN
        private set

    override val isConnected: Boolean
        get() = connectionAlive && socket?.let { it.isConnected && !it.isClosed } == true

    @Volatile
    private var connectionAlive: Boolean = false
    private var socket: Socket? = null
    private var input: DataInputStream? = null
    private var output: DataOutputStream? = null
    private val cmdMutex = Mutex()
    private val flushScratch = ByteArray(8192)

    var reportedGainCount: Int = 0
        private set

    override suspend fun open(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (host.isBlank()) {
                throw IllegalArgumentException("Host IP cannot be blank")
            }
            val sock = Socket()
            sock.receiveBufferSize = 262_144
            sock.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            sock.soTimeout = STREAM_TIMEOUT_MS
            sock.tcpNoDelay = true

            val dis = DataInputStream(sock.getInputStream())
            val dos = DataOutputStream(sock.getOutputStream())

            // Read 12-byte RTL0 header: "RTL0" + 4-byte tuner + 4-byte gain count
            val header = ByteArray(12)
            dis.readFully(header)
            val magic = String(header, 0, 4, Charsets.US_ASCII)
            if (magic != "RTL0") {
                sock.close()
                throw IllegalStateException("Unexpected rtl_tcp header '$magic' (expected RTL0)")
            }

            val tunerCode = ((header[4].toInt() and 0xFF) shl 24) or
                ((header[5].toInt() and 0xFF) shl 16) or
                ((header[6].toInt() and 0xFF) shl 8) or
                (header[7].toInt() and 0xFF)

            reportedGainCount = ((header[8].toInt() and 0xFF) shl 24) or
                ((header[9].toInt() and 0xFF) shl 16) or
                ((header[10].toInt() and 0xFF) shl 8) or
                (header[11].toInt() and 0xFF)

            tunerType = RtlSdrDeviceRegistry.tunerFromRtlTcpCode(tunerCode)
            socket = sock
            input = dis
            output = dos
            connectionAlive = true
        }.recoverCatching { err ->
            closeInternal()
            throw IllegalStateException(formatTcpError(err, host, port), err)
        }
    }

    override suspend fun close() = withContext(Dispatchers.IO) {
        closeInternal()
    }

    private fun closeInternal() {
        connectionAlive = false
        runCatching { input?.close() }
        runCatching { output?.close() }
        runCatching { socket?.close() }
        input = null
        output = null
        socket = null
    }

    override suspend fun setCenterFrequency(freqHz: Long) {
        sendCommand(CMD_SET_FREQ, freqHz.toInt())
    }

    override suspend fun setSampleRate(sampleRateHz: Int) {
        sendCommand(CMD_SET_SAMPLE_RATE, sampleRateHz)
    }

    override suspend fun setGainMode(manual: Boolean) {
        sendCommand(CMD_SET_GAIN_MODE, if (manual) 1 else 0)
    }

    override suspend fun setGain(tenthsDb: Int) {
        sendCommand(CMD_SET_GAIN, tenthsDb)
    }

    override suspend fun setRtlAgc(enabled: Boolean) {
        sendCommand(CMD_SET_AGC_MODE, if (enabled) 1 else 0)
    }

    override suspend fun setBiasTee(enabled: Boolean) {
        sendCommand(CMD_SET_BIAS_TEE, if (enabled) 1 else 0)
    }

    override suspend fun setDirectSampling(mode: DirectSamplingMode) {
        sendCommand(CMD_SET_DIRECT_SAMPLING, mode.code)
    }

    override suspend fun setPpmCorrection(ppm: Int) {
        sendCommand(CMD_SET_FREQ_CORRECTION, ppm)
    }

    override suspend fun readIqSamples(buffer: ByteArray, byteCount: Int): Int =
        withContext(Dispatchers.IO) {
            val dis = input ?: return@withContext -1
            val target = (byteCount.coerceAtMost(buffer.size)) and 1.inv()
            if (target <= 0) return@withContext 0

            var offset = 0
            try {
                while (offset < target) {
                    val n = dis.read(buffer, offset, target - offset)
                    if (n < 0) {
                        connectionAlive = false
                        return@withContext if (offset > 0) (offset and 1.inv()) else -1
                    }
                    offset += n
                }
                offset
            } catch (t: Throwable) {
                connectionAlive = false
                throw t
            }
        }

    override suspend fun flushBuffer() {
        withContext(Dispatchers.IO) {
            val dis = input ?: return@withContext
            val avail = dis.available()
            // Keep flushed byte count strictly even so I/Q sample pairing never shifts
            var remaining = avail.coerceAtMost(65_536) and 1.inv()
            while (remaining > 0) {
                val toRead = remaining.coerceAtMost(flushScratch.size) and 1.inv()
                if (toRead <= 0) break
                val n = dis.read(flushScratch, 0, toRead)
                if (n <= 0) break
                remaining -= n
                // If socket read returned an odd count, consume 1 more byte to stay I/Q aligned
                if ((n and 1) != 0) {
                    val pad = dis.read()
                    if (pad < 0) {
                        connectionAlive = false
                        break
                    }
                    remaining = (remaining - 1).coerceAtLeast(0)
                }
            }
        }
    }

    private suspend fun sendCommand(cmd: Byte, param: Int) = withContext(Dispatchers.IO) {
        cmdMutex.withLock {
            val dos = output ?: return@withLock
            val packet = byteArrayOf(
                cmd,
                ((param ushr 24) and 0xFF).toByte(),
                ((param ushr 16) and 0xFF).toByte(),
                ((param ushr 8) and 0xFF).toByte(),
                (param and 0xFF).toByte()
            )
            try {
                dos.write(packet)
                dos.flush()
            } catch (t: Throwable) {
                connectionAlive = false
                throw t
            }
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 5000
        private const val STREAM_TIMEOUT_MS = 5000

        private const val CMD_SET_FREQ: Byte = 0x01
        private const val CMD_SET_SAMPLE_RATE: Byte = 0x02
        private const val CMD_SET_GAIN_MODE: Byte = 0x03
        private const val CMD_SET_GAIN: Byte = 0x04
        private const val CMD_SET_FREQ_CORRECTION: Byte = 0x05
        private const val CMD_SET_AGC_MODE: Byte = 0x08
        private const val CMD_SET_DIRECT_SAMPLING: Byte = 0x09
        private const val CMD_SET_BIAS_TEE: Byte = 0x0E

        fun parseHostAndPort(rawHost: String, fallbackPort: Int): Pair<String, Int> {
            val cleaned = rawHost.trim()
                .removePrefix("tcp://")
                .removePrefix("rtl_tcp://")
                .trimEnd('/')
            val lastColon = cleaned.lastIndexOf(':')
            if (lastColon > 0 && cleaned.indexOf(':') == lastColon) {
                val hostPart = cleaned.substring(0, lastColon).trim()
                val portPart = cleaned.substring(lastColon + 1).trim().toIntOrNull()
                if (hostPart.isNotEmpty() && portPart != null && portPart in 1..65535) {
                    return hostPart to portPart
                }
            }
            return cleaned to fallbackPort.coerceIn(1, 65535)
        }

        private fun formatTcpError(err: Throwable, host: String, port: Int): String {
            return when (err) {
                is UnknownHostException -> "Cannot resolve host '$host'"
                is ConnectException -> "Connection refused at $host:$port — start rtl_tcp (-a 0.0.0.0 -p $port) and check Wi-Fi/LAN"
                is SocketTimeoutException -> "Timed out reaching $host:$port — verify IP, firewall, and rtl_tcp server"
                is EOFException -> "rtl_tcp server at $host:$port closed before sending RTL0 header (dongle may be missing or busy)"
                else -> err.message ?: "RTL-TCP connection failed ($host:$port)"
            }
        }
    }
}
