package com.example.sdr.driver

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import com.example.sdr.model.DirectSamplingMode
import com.example.sdr.model.SdrSourceType
import com.example.sdr.model.TunerType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToLong

/**
 * Native Kotlin Android USB Host driver for Realtek RTL2832U + Rafael Micro R820T/R820T2/R828D
 * dongles (including RTL-SDR Blog V3/V4/V5). Uses UsbDeviceConnection control and bulk transfers
 * directly via android.hardware.usb without requiring root or external driver APKs.
 */
class RtlSdrUsbDriver(
    private val context: Context,
    private val device: UsbDevice
) : SdrSource {

    override val sourceType: SdrSourceType = SdrSourceType.USB_OTG
    override var tunerType: TunerType = TunerType.R820T
        private set

    override val isConnected: Boolean
        get() = connection != null && bulkEndpoint != null

    private val usbManager: UsbManager
        get() = context.getSystemService(Context.USB_SERVICE) as UsbManager

    private val controlMutex = Mutex()
    private var connection: UsbDeviceConnection? = null
    private var usbInterface: UsbInterface? = null
    private var bulkEndpoint: UsbEndpoint? = null

    private var currentSampleRateHz: Int = 2_400_000
    private var currentCenterFreqHz: Long = 100_000_000L
    private var currentPpm: Int = 0
    private var currentDirectSampling: DirectSamplingMode = DirectSamplingMode.DISABLED

    // R820T shadow registers (0x05..0x1F)
    private val r82xxRegs = IntArray(R82XX_NUM_REGS).apply {
        R82XX_INIT_REGS.copyInto(this)
    }

    override suspend fun open(): Result<Unit> = withContext(Dispatchers.IO) {
        controlMutex.withLock {
            runCatching {
                if (!usbManager.hasPermission(device)) {
                    throw IllegalStateException("USB permission not granted for ${device.deviceName}")
                }
                val conn = usbManager.openDevice(device)
                    ?: throw IllegalStateException("Unable to open USB device ${device.deviceName}")

                val iface = findInterface(device)
                    ?: throw IllegalStateException("No valid USB interface found")
                if (!conn.claimInterface(iface, true)) {
                    conn.close()
                    throw IllegalStateException("Failed to claim USB interface 0")
                }

                connection = conn
                usbInterface = iface

                val ep = findBulkInEndpoint(iface)
                    ?: throw IllegalStateException("Bulk IN endpoint not found")
                bulkEndpoint = ep

                initializeRtl2832u(conn)
                detectAndInitTuner(conn)
                resetBulkEndpointBuffer(conn)
            }.onFailure {
                closeInternal()
            }
        }
    }

    override suspend fun close() = withContext(Dispatchers.IO) {
        controlMutex.withLock {
            closeInternal()
        }
    }

    private fun closeInternal() {
        val conn = connection
        val iface = usbInterface
        if (conn != null) {
            runCatching {
                setI2cRepeater(conn, false)
                // Power down baseband
                writeReg(conn, BLOCK_SYSB, REG_DEMOD_CTL, 0x20, 1)
            }
            if (iface != null) {
                runCatching { conn.releaseInterface(iface) }
            }
            runCatching { conn.close() }
        }
        connection = null
        usbInterface = null
        bulkEndpoint = null
    }

    override suspend fun setCenterFrequency(freqHz: Long) {
        withContext(Dispatchers.IO) {
            controlMutex.withLock {
                val conn = connection ?: return@withLock
                currentCenterFreqHz = freqHz
                val correctedFreq = (freqHz * (1.0 + currentPpm / 1_000_000.0)).roundToLong()

                if (currentDirectSampling != DirectSamplingMode.DISABLED) {
                    setIfFrequency(conn, correctedFreq)
                } else {
                    setI2cRepeater(conn, true)
                    tuneR82xx(conn, correctedFreq)
                    setI2cRepeater(conn, false)
                }
            }
        }
    }

    override suspend fun setSampleRate(sampleRateHz: Int) {
        withContext(Dispatchers.IO) {
            controlMutex.withLock {
                val conn = connection ?: return@withLock
                val clamped = sampleRateHz.coerceIn(225_001, 3_200_000)
                currentSampleRateHz = clamped

                val rsampRatio = ((RTL_XTAL_HZ.toDouble() * (1 shl 22)) / clamped.toDouble()).roundToLong()
                val realRsampRatio = rsampRatio and 0x0FFFFFFCL
                val realRate = (RTL_XTAL_HZ.toDouble() * (1 shl 22)) / realRsampRatio.toDouble()

                // Configure R82xx IF bandwidth if needed
                setI2cRepeater(conn, true)
                setR82xxBandwidth(conn, clamped)
                setI2cRepeater(conn, false)

                val tmp1 = ((realRsampRatio ushr 16) and 0xFFFF).toInt()
                val tmp2 = (realRsampRatio and 0xFFFF).toInt()
                demodWriteReg(conn, 1, 0x9F, tmp1, 2)
                demodWriteReg(conn, 1, 0xA1, tmp2, 2)

                // Reset demodulator for new sample rate
                demodWriteReg(conn, 1, 0x01, 0x14, 1)
                demodWriteReg(conn, 1, 0x01, 0x10, 1)
                currentSampleRateHz = realRate.toInt()
            }
        }
    }

    override suspend fun setGainMode(manual: Boolean) {
        withContext(Dispatchers.IO) {
            controlMutex.withLock {
                val conn = connection ?: return@withLock
                setI2cRepeater(conn, true)
                setR82xxGainMode(conn, manual)
                setI2cRepeater(conn, false)
            }
        }
    }

    override suspend fun setGain(tenthsDb: Int) {
        withContext(Dispatchers.IO) {
            controlMutex.withLock {
                val conn = connection ?: return@withLock
                setI2cRepeater(conn, true)
                setR82xxGain(conn, tenthsDb)
                setI2cRepeater(conn, false)
            }
        }
    }

    override suspend fun setRtlAgc(enabled: Boolean) {
        withContext(Dispatchers.IO) {
            controlMutex.withLock {
                val conn = connection ?: return@withLock
                demodWriteReg(conn, 0, 0x19, if (enabled) 0x25 else 0x05, 1)
            }
        }
    }

    override suspend fun setBiasTee(enabled: Boolean) {
        withContext(Dispatchers.IO) {
            controlMutex.withLock {
                val conn = connection ?: return@withLock
                // GPIO 0 controls Bias-T on RTL-SDR Blog V3/V4/V5
                setGpioOutput(conn, 0)
                setGpioBit(conn, 0, enabled)
            }
        }
    }

    override suspend fun setDirectSampling(mode: DirectSamplingMode) {
        withContext(Dispatchers.IO) {
            controlMutex.withLock {
                val conn = connection ?: return@withLock
                if (mode == currentDirectSampling) return@withLock
                currentDirectSampling = mode
                when (mode) {
                    DirectSamplingMode.DISABLED -> {
                        demodWriteReg(conn, 1, 0xB1, 0x1B, 1)
                        demodWriteReg(conn, 0, 0x08, 0xCD, 1)
                        demodWriteReg(conn, 0, 0x06, 0x80, 1)
                        setIfFrequency(conn, R82XX_IF_FREQ_HZ)
                        // Re-enable spectral inversion for high-side LO on R820T/R820T2/R828D
                        demodWriteReg(conn, 1, 0x15, 0x01, 1)
                    }
                    DirectSamplingMode.I_BRANCH -> {
                        demodWriteReg(conn, 1, 0xB1, 0x1A, 1)
                        demodWriteReg(conn, 0, 0x08, 0x4D, 1)
                        demodWriteReg(conn, 0, 0x06, 0x80, 1)
                        // Direct sampling does not use high-side R820T2 LO mixing
                        demodWriteReg(conn, 1, 0x15, 0x00, 1)
                    }
                    DirectSamplingMode.Q_BRANCH -> {
                        demodWriteReg(conn, 1, 0xB1, 0x1A, 1)
                        demodWriteReg(conn, 0, 0x08, 0x4D, 1)
                        demodWriteReg(conn, 0, 0x06, 0x90, 1)
                        // Direct sampling on Q-branch (Nooelec NESDR SMArt v5 100 kHz - 25 MHz)
                        demodWriteReg(conn, 1, 0x15, 0x00, 1)
                    }
                }
            }
        }
    }

    override suspend fun setPpmCorrection(ppm: Int) {
        currentPpm = ppm.coerceIn(-200, 200)
        setCenterFrequency(currentCenterFreqHz)
    }

    override suspend fun readIqSamples(buffer: ByteArray, byteCount: Int): Int =
        withContext(Dispatchers.IO) {
            val conn = connection ?: return@withContext -1
            val ep = bulkEndpoint ?: return@withContext -1
            val target = (byteCount.coerceAtMost(buffer.size)) and 1.inv()
            if (target <= 0) return@withContext 0

            var offset = 0
            var zeroReads = 0
            while (offset < target) {
                val n = conn.bulkTransfer(ep, buffer, offset, target - offset, 1500)
                when {
                    n < 0 -> return@withContext if (offset > 0) (offset and 1.inv()) else -1
                    n == 0 -> {
                        zeroReads++
                        if (zeroReads >= 5) {
                            return@withContext offset and 1.inv()
                        }
                    }
                    else -> {
                        offset += n
                        zeroReads = 0
                    }
                }
            }
            offset
        }

    override suspend fun flushBuffer() {
        withContext(Dispatchers.IO) {
            val conn = connection ?: return@withContext
            val ep = bulkEndpoint ?: return@withContext
            val discard = ByteArray(16_384)
            conn.bulkTransfer(ep, discard, discard.size, 80)
            controlMutex.withLock {
                if (connection === conn) {
                    resetBulkEndpointBuffer(conn)
                }
            }
        }
    }

    private fun initializeRtl2832u(conn: UsbDeviceConnection) {
        // Initialize USB controller & demodulator
        writeReg(conn, BLOCK_USBB, REG_USB_SYSCTL, 0x09, 1)
        writeReg(conn, BLOCK_USBB, REG_USB_EPA_MAXPKT, 0x0002, 2)
        writeReg(conn, BLOCK_USBB, REG_USB_EPA_CTL, 0x1002, 2)

        // Power on demodulator
        writeReg(conn, BLOCK_SYSB, REG_DEMOD_CTL_1, 0x22, 1)
        writeReg(conn, BLOCK_SYSB, REG_DEMOD_CTL, 0xE8, 1)

        // Reset demodulator
        demodWriteReg(conn, 1, 0x01, 0x14, 1)
        demodWriteReg(conn, 1, 0x01, 0x10, 1)

        // Disable spectrum inversion and adjacent channel rejection
        demodWriteReg(conn, 1, 0x15, 0x00, 1)
        demodWriteReg(conn, 1, 0x16, 0x0000, 2)

        // Clear DDC shift registers
        for (i in 0..5) {
            demodWriteReg(conn, 1, 0x16 + i, 0x00, 1)
        }

        // Load FIR filter coefficients
        for (i in FIR_COEFFS.indices) {
            demodWriteReg(conn, 1, 0x1C + i, FIR_COEFFS[i], 1)
        }

        // Enable SDR mode, disable DAGC, enable zero-IF
        demodWriteReg(conn, 0, 0x19, 0x05, 1)
        demodWriteReg(conn, 1, 0x93, 0xF0, 1)
        demodWriteReg(conn, 1, 0x94, 0x0F, 1)
        demodWriteReg(conn, 1, 0x11, 0x00, 1)
        demodWriteReg(conn, 1, 0x04, 0x00, 1)
        demodWriteReg(conn, 0, 0x61, 0x60, 1)
        demodWriteReg(conn, 0, 0x06, 0x80, 1)
        demodWriteReg(conn, 1, 0xB1, 0x1B, 1)
        demodWriteReg(conn, 0, 0x0D, 0x83, 1)
    }

    private fun detectAndInitTuner(conn: UsbDeviceConnection) {
        setI2cRepeater(conn, true)
        val r820tChip = i2cReadReg(conn, R820T_I2C_ADDR, 0x00)
        val r828dChip = i2cReadReg(conn, R828D_I2C_ADDR, 0x00)

        tunerType = when {
            r820tChip == 0x69 -> TunerType.R820T
            r828dChip == 0x69 -> TunerType.R828D
            else -> TunerType.R820T
        }

        val i2cAddr = if (tunerType == TunerType.R828D) R828D_I2C_ADDR else R820T_I2C_ADDR
        for (i in R82XX_INIT_REGS.indices) {
            i2cWriteReg(conn, i2cAddr, 0x05 + i, R82XX_INIT_REGS[i])
        }
        setR82xxMux(conn, i2cAddr, currentCenterFreqHz.coerceIn(24_000_000L, 1_766_000_000L))
        setI2cRepeater(conn, false)
        setIfFrequency(conn, R82XX_IF_FREQ_HZ)
        // Enable spectral inversion for high-side LO in R820T/R828D
        demodWriteReg(conn, 1, 0x15, 0x01, 1)
    }

    private fun tuneR82xx(conn: UsbDeviceConnection, freqHz: Long) {
        val i2cAddr = if (tunerType == TunerType.R828D) R828D_I2C_ADDR else R820T_I2C_ADDR
        val safeFreqHz = freqHz.coerceIn(24_000_000L, 1_766_000_000L)
        setR82xxMux(conn, i2cAddr, safeFreqHz)

        val loFreqHz = safeFreqHz + R82XX_IF_FREQ_HZ
        val vcoMin = 1_770_000_000L
        var mixDiv = 2
        var divNum = 0
        while (mixDiv < 64 && loFreqHz * mixDiv < vcoMin) {
            mixDiv = mixDiv shl 1
            divNum++
        }

        // Write divider bits [7:5] in register 0x10 while preserving lower bits
        writeR82xxRegMask(conn, i2cAddr, 0x10, (divNum and 0x07) shl 5, 0xE0)

        val vcoFreq = loFreqHz.toDouble() * mixDiv.toDouble()
        val pllRef = RTL_XTAL_HZ.toDouble()
        val nint = (vcoFreq / (2.0 * pllRef)).toInt().coerceAtLeast(13)
        val vcoFra = vcoFreq - 2.0 * pllRef * nint
        val sdm = ((65536.0 * vcoFra) / (2.0 * pllRef)).roundToLong().toInt().coerceIn(0, 65535)

        val ni = ((nint - 13) / 4).coerceIn(0, 63)
        val si = (nint - 13) % 4
        writeR82xxReg(conn, i2cAddr, 0x14, (ni and 0x3F) or ((si and 0x03) shl 6))
        // Toggle only PW_SDM bit 3 in 0x12 so VCO bias bit (0x80) stays intact on R820T/R820T2
        writeR82xxRegMask(conn, i2cAddr, 0x12, if (sdm == 0) 0x08 else 0x00, 0x08)
        writeR82xxReg(conn, i2cAddr, 0x16, sdm and 0xFF)
        writeR82xxReg(conn, i2cAddr, 0x15, (sdm ushr 8) and 0xFF)
    }

    private fun setR82xxMux(conn: UsbDeviceConnection, i2cAddr: Int, freqHz: Long) {
        val range = selectR82xxFreqRange(freqHz)
        // Open-drain setting (bit 3) for VHF low / UHF sub-bands
        writeR82xxRegMask(conn, i2cAddr, 0x17, range.openD, 0x08)
        // RF mux and polyphase filter bypass/routing (bits [7:6] and [1:0])
        writeR82xxRegMask(conn, i2cAddr, 0x1A, range.rfMuxPloy, 0xC3)
        // Tracking preselector capacitor (tf_c)
        writeR82xxReg(conn, i2cAddr, 0x1B, range.tfC)
        // Low crystal load cap (0 pF for R820T2 TCXO)
        writeR82xxRegMask(conn, i2cAddr, 0x10, 0x00, 0x03)
        // Clear IMR phase/gain calibration bits [5:0] before PLL lock
        writeR82xxRegMask(conn, i2cAddr, 0x08, 0x00, 0x3F)
        writeR82xxRegMask(conn, i2cAddr, 0x09, 0x00, 0x3F)
    }

    private fun setR82xxBandwidth(conn: UsbDeviceConnection, sampleRateHz: Int) {
        val i2cAddr = if (tunerType == TunerType.R828D) R828D_I2C_ADDR else R820T_I2C_ADDR
        val (reg0AVal, reg0BVal) = when {
            sampleRateHz <= 600_000 -> 0x1F to 0x6B
            sampleRateHz <= 1_200_000 -> 0x1F to 0x68
            sampleRateHz <= 2_000_000 -> 0x1E to 0x60
            else -> 0x1B to 0x60
        }
        writeR82xxRegMask(conn, i2cAddr, 0x0A, reg0AVal, 0x1F)
        writeR82xxRegMask(conn, i2cAddr, 0x0B, reg0BVal, 0xEF)
    }

    private fun setR82xxGainMode(conn: UsbDeviceConnection, manual: Boolean) {
        val i2cAddr = if (tunerType == TunerType.R828D) R828D_I2C_ADDR else R820T_I2C_ADDR
        // LNA AGC: 0x05 bit 4 (1 = manual, 0 = AGC)
        writeR82xxRegMask(conn, i2cAddr, 0x05, if (manual) 0x10 else 0x00, 0x10)
        // Mixer AGC: 0x07 bit 4 (0 = manual, 1 = AGC)
        writeR82xxRegMask(conn, i2cAddr, 0x07, if (manual) 0x00 else 0x10, 0x10)
        // VGA gain mode: 0x0C mask 0x9F (0x08 manual / 0x0B auto)
        writeR82xxRegMask(conn, i2cAddr, 0x0C, if (manual) 0x08 else 0x0B, 0x9F)
    }

    private fun setR82xxGain(conn: UsbDeviceConnection, tenthsDb: Int) {
        val i2cAddr = if (tunerType == TunerType.R828D) R828D_I2C_ADDR else R820T_I2C_ADDR
        val nearest = RtlSdrDeviceRegistry.nearestR820tGain(tenthsDb)
        val idx = RtlSdrDeviceRegistry.r820tGainsTenthsDb.indexOf(nearest).coerceIn(0, 28)
        val lnaIndex = ((idx + 1) / 2).coerceIn(0, 15)
        val mixerIndex = (idx / 2).coerceIn(0, 15)
        writeR82xxRegMask(conn, i2cAddr, 0x05, lnaIndex, 0x0F)
        writeR82xxRegMask(conn, i2cAddr, 0x07, mixerIndex, 0x0F)
    }

    private fun writeR82xxRegMask(
        conn: UsbDeviceConnection,
        i2cAddr: Int,
        reg: Int,
        value: Int,
        mask: Int
    ) {
        val idx = reg - 5
        val cur = if (idx in r82xxRegs.indices) r82xxRegs[idx] else 0
        val next = (cur and mask.inv()) or (value and mask)
        writeR82xxReg(conn, i2cAddr, reg, next)
    }

    private fun writeR82xxReg(conn: UsbDeviceConnection, i2cAddr: Int, reg: Int, value: Int) {
        val idx = reg - 5
        if (idx in r82xxRegs.indices) {
            r82xxRegs[idx] = value and 0xFF
        }
        i2cWriteReg(conn, i2cAddr, reg, value and 0xFF)
    }

    private fun setIfFrequency(conn: UsbDeviceConnection, freqHz: Long) {
        val ifFreq = ((-freqHz.toDouble() * (1 shl 22)) / RTL_XTAL_HZ.toDouble()).roundToLong()
        demodWriteReg(conn, 1, 0x19, ((ifFreq ushr 16) and 0x3F).toInt(), 1)
        demodWriteReg(conn, 1, 0x1A, ((ifFreq ushr 8) and 0xFF).toInt(), 1)
        demodWriteReg(conn, 1, 0x1B, (ifFreq and 0xFF).toInt(), 1)
    }

    private fun setGpioOutput(conn: UsbDeviceConnection, gpio: Int) {
        var r = readReg(conn, BLOCK_SYSB, REG_GPD, 1)
        writeReg(conn, BLOCK_SYSB, REG_GPD, r and (1 shl gpio).inv(), 1)
        r = readReg(conn, BLOCK_SYSB, REG_GPOE, 1)
        writeReg(conn, BLOCK_SYSB, REG_GPOE, r or (1 shl gpio), 1)
    }

    private fun setGpioBit(conn: UsbDeviceConnection, gpio: Int, high: Boolean) {
        val r = readReg(conn, BLOCK_SYSB, REG_GPO, 1)
        val next = if (high) r or (1 shl gpio) else r and (1 shl gpio).inv()
        writeReg(conn, BLOCK_SYSB, REG_GPO, next, 1)
    }

    private fun resetBulkEndpointBuffer(conn: UsbDeviceConnection) {
        writeReg(conn, BLOCK_USBB, REG_USB_EPA_CTL, 0x1002, 2)
        writeReg(conn, BLOCK_USBB, REG_USB_EPA_CTL, 0x0000, 2)
    }

    private fun setI2cRepeater(conn: UsbDeviceConnection, enable: Boolean) {
        demodWriteReg(conn, 1, 0x01, if (enable) 0x18 else 0x10, 1)
    }

    private fun i2cWriteReg(conn: UsbDeviceConnection, i2cAddr: Int, reg: Int, value: Int) {
        val buf = byteArrayOf(reg.toByte(), value.toByte())
        conn.controlTransfer(
            CTRL_OUT,
            0,
            i2cAddr,
            (BLOCK_IICB shl 8) or 0x10,
            buf,
            buf.size,
            CTRL_TIMEOUT_MS
        )
    }

    private fun i2cReadReg(conn: UsbDeviceConnection, i2cAddr: Int, reg: Int): Int {
        val regBuf = byteArrayOf(reg.toByte())
        conn.controlTransfer(CTRL_OUT, 0, i2cAddr, (BLOCK_IICB shl 8) or 0x10, regBuf, 1, CTRL_TIMEOUT_MS)
        val readBuf = ByteArray(1)
        val rc = conn.controlTransfer(CTRL_IN, 0, i2cAddr, BLOCK_IICB shl 8, readBuf, 1, CTRL_TIMEOUT_MS)
        return if (rc > 0) readBuf[0].toInt() and 0xFF else -1
    }

    private fun writeReg(conn: UsbDeviceConnection, block: Int, addr: Int, value: Int, len: Int) {
        val data = if (len == 1) {
            byteArrayOf((value and 0xFF).toByte())
        } else {
            byteArrayOf(((value ushr 8) and 0xFF).toByte(), (value and 0xFF).toByte())
        }
        conn.controlTransfer(CTRL_OUT, 0, addr, (block shl 8) or 0x10, data, len, CTRL_TIMEOUT_MS)
    }

    private fun readReg(conn: UsbDeviceConnection, block: Int, addr: Int, len: Int): Int {
        val buf = ByteArray(len)
        val rc = conn.controlTransfer(CTRL_IN, 0, addr, block shl 8, buf, len, CTRL_TIMEOUT_MS)
        if (rc <= 0) return 0
        return if (len == 1) buf[0].toInt() and 0xFF
        else ((buf[1].toInt() and 0xFF) shl 8) or (buf[0].toInt() and 0xFF)
    }

    private fun demodWriteReg(conn: UsbDeviceConnection, page: Int, addr: Int, value: Int, len: Int) {
        val index = 0x10 or page
        val shiftedAddr = (addr shl 8) or 0x20
        val data = if (len == 1) {
            byteArrayOf((value and 0xFF).toByte())
        } else {
            byteArrayOf(((value ushr 8) and 0xFF).toByte(), (value and 0xFF).toByte())
        }
        conn.controlTransfer(CTRL_OUT, 0, shiftedAddr, index, data, len, CTRL_TIMEOUT_MS)
        // Dummy demod read required by RTL2832U register latch
        val dummy = ByteArray(1)
        conn.controlTransfer(CTRL_IN, 0, 0x0120, 0x0A, dummy, 1, CTRL_TIMEOUT_MS)
    }

    private fun findInterface(device: UsbDevice): UsbInterface? {
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            if (findBulkInEndpoint(iface) != null) return iface
        }
        return null
    }

    private fun findBulkInEndpoint(iface: UsbInterface): UsbEndpoint? {
        for (i in 0 until iface.endpointCount) {
            val ep = iface.getEndpoint(i)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK &&
                ep.direction == UsbConstants.USB_DIR_IN
            ) {
                return ep
            }
        }
        return null
    }

    companion object {
        private const val CTRL_OUT = UsbConstants.USB_TYPE_VENDOR or UsbConstants.USB_DIR_OUT
        private const val CTRL_IN = UsbConstants.USB_TYPE_VENDOR or UsbConstants.USB_DIR_IN
        private const val CTRL_TIMEOUT_MS = 300

        private const val RTL_XTAL_HZ = 28_800_000L
        private const val R82XX_IF_FREQ_HZ = 3_570_000L

        private const val BLOCK_DEMOD = 0
        private const val BLOCK_USBB = 1
        private const val BLOCK_SYSB = 2
        private const val BLOCK_IICB = 6

        private const val REG_USB_SYSCTL = 0x2000
        private const val REG_USB_EPA_CTL = 0x2148
        private const val REG_USB_EPA_MAXPKT = 0x2158

        private const val REG_GPO = 0x3001
        private const val REG_GPOE = 0x3003
        private const val REG_GPD = 0x3004
        private const val REG_DEMOD_CTL = 0x3000
        private const val REG_DEMOD_CTL_1 = 0x300B

        private const val R820T_I2C_ADDR = 0x34
        private const val R828D_I2C_ADDR = 0x74
        private const val R82XX_NUM_REGS = 27

        private val FIR_COEFFS = intArrayOf(
            0xCA, 0xDC, 0xD7, 0xD8, 0xE0, 0xF2, 0x0E, 0x35,
            0x06, 0x50, 0x9C, 0x0D, 0x71, 0x11, 0x14, 0x71,
            0x74, 0x19, 0x41, 0xA5
        )

        private val R82XX_INIT_REGS = intArrayOf(
            0x83, 0x32, 0x75, 0xC0, 0x40, 0xD6, 0x6C, 0xF5,
            0x63, 0x75, 0x68, 0x6C, 0x83, 0x80, 0x00, 0x0F,
            0x00, 0xC0, 0x30, 0x48, 0xCC, 0x60, 0x00, 0x54,
            0xAE, 0x4A, 0xC0
        )

        internal data class R82xxFreqRange(
            val freqMhz: Int,
            val openD: Int,
            val rfMuxPloy: Int,
            val tfC: Int
        )

        private val R82XX_FREQ_RANGES = listOf(
            R82xxFreqRange(0, 0x08, 0x02, 0xDF),
            R82xxFreqRange(50, 0x08, 0x02, 0xBE),
            R82xxFreqRange(55, 0x08, 0x02, 0x8B),
            R82xxFreqRange(60, 0x08, 0x02, 0x7B),
            R82xxFreqRange(65, 0x08, 0x02, 0x69),
            R82xxFreqRange(70, 0x08, 0x02, 0x58),
            R82xxFreqRange(75, 0x00, 0x02, 0x48),
            R82xxFreqRange(80, 0x00, 0x02, 0x38),
            R82xxFreqRange(85, 0x00, 0x02, 0x28),
            R82xxFreqRange(90, 0x00, 0x02, 0x18),
            R82xxFreqRange(100, 0x00, 0x02, 0x18),
            R82xxFreqRange(110, 0x00, 0x02, 0x08),
            R82xxFreqRange(120, 0x00, 0x02, 0x24),
            R82xxFreqRange(140, 0x00, 0x02, 0x24),
            R82xxFreqRange(180, 0x00, 0x02, 0x13),
            R82xxFreqRange(220, 0x00, 0x02, 0x13),
            R82xxFreqRange(250, 0x08, 0x02, 0x13),
            R82xxFreqRange(280, 0x08, 0x02, 0x12),
            R82xxFreqRange(300, 0x08, 0x02, 0x12),
            R82xxFreqRange(320, 0x08, 0x02, 0x11),
            R82xxFreqRange(350, 0x08, 0x02, 0x11),
            R82xxFreqRange(400, 0x08, 0x02, 0x10),
            R82xxFreqRange(450, 0x08, 0x02, 0x10),
            R82xxFreqRange(500, 0x08, 0x42, 0x10),
            R82xxFreqRange(600, 0x08, 0x42, 0x10),
            R82xxFreqRange(650, 0x00, 0x40, 0x00)
        )

        internal fun selectR82xxFreqRange(freqHz: Long): R82xxFreqRange {
            val freqMhz = (freqHz / 1_000_000L).toInt()
            for (i in 0 until R82XX_FREQ_RANGES.lastIndex) {
                if (freqMhz < R82XX_FREQ_RANGES[i + 1].freqMhz) {
                    return R82XX_FREQ_RANGES[i]
                }
            }
            return R82XX_FREQ_RANGES.last()
        }
    }
}
