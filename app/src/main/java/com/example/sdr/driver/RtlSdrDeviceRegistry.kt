package com.example.sdr.driver

import com.example.sdr.model.TunerType

data class KnownRtlDevice(
    val vendorId: Int,
    val productId: Int,
    val label: String
)

object RtlSdrDeviceRegistry {
    val knownDevices = listOf(
        KnownRtlDevice(0x0BDA, 0x2838, "Nooelec NESDR SMArt v5 / RTL-SDR (RTL2832U + R820T2)"),
        KnownRtlDevice(0x0BDA, 0x2832, "Generic RTL2832U DVB-T"),
        KnownRtlDevice(0x0CCD, 0x00A9, "Terratec Cinergy T Stick Black"),
        KnownRtlDevice(0x0CCD, 0x00B3, "Terratec NOXON DAB/DAB+"),
        KnownRtlDevice(0x0CCD, 0x00D7, "Terratec Cinergy T Stick+"),
        KnownRtlDevice(0x1F4D, 0xB803, "Sweex DVB-T USB"),
        KnownRtlDevice(0x1D19, 0x1101, "Dexatek DK DVB-T Dongle"),
        KnownRtlDevice(0x1D19, 0x1102, "Dexatek DK mini DVB-T"),
        KnownRtlDevice(0x185B, 0x8632, "Compro Videomate U620F"),
        KnownRtlDevice(0x0458, 0x707F, "Genius TVGo DVB-T03")
    )

    // Standard Rafael Micro R820T / R820T2 / R828D gain steps in tenths of dB
    val r820tGainsTenthsDb = intArrayOf(
        0, 9, 14, 27, 37, 77, 87, 125, 144, 157,
        166, 197, 207, 229, 254, 280, 297, 328, 338, 364,
        372, 386, 402, 421, 434, 439, 445, 480, 496
    )

    val supportedSampleRates = listOf(
        250_000,
        1_024_000,
        1_800_000,
        2_048_000,
        2_400_000,
        2_800_000
    )

    fun isKnownRtlDevice(vendorId: Int, productId: Int): Boolean {
        return knownDevices.any { it.vendorId == vendorId && it.productId == productId }
    }

    fun findLabel(vendorId: Int, productId: Int): String? {
        return knownDevices.firstOrNull { it.vendorId == vendorId && it.productId == productId }?.label
    }

    fun nearestR820tGain(requestedTenthsDb: Int): Int {
        return r820tGainsTenthsDb.minByOrNull { kotlin.math.abs(it - requestedTenthsDb) } ?: 297
    }

    fun tunerFromRtlTcpCode(code: Int): TunerType {
        return when (code) {
            1 -> TunerType.E4000
            2 -> TunerType.FC0012
            3 -> TunerType.FC0013
            4 -> TunerType.FC2580
            5 -> TunerType.R820T
            6 -> TunerType.R828D
            else -> TunerType.UNKNOWN
        }
    }
}
