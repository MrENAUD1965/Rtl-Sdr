package com.example.sdr.dsp

import com.example.sdr.model.WaterfallColormap
import kotlin.math.roundToInt

/**
 * 256-entry precomputed ARGB lookup tables for high-FPS waterfall spectrogram rendering.
 */
object WaterfallColormaps {

    private val tables: Map<WaterfallColormap, IntArray> = mapOf(
        WaterfallColormap.TURBO to buildLut(
            listOf(
                0xFF0A0F2C.toInt(),
                0xFF1D4ED8.toInt(),
                0xFF06B6D4.toInt(),
                0xFF22C55E.toInt(),
                0xFFEAB308.toInt(),
                0xFFF97316.toInt(),
                0xFFEF4444.toInt(),
                0xFFFFF7ED.toInt()
            )
        ),
        WaterfallColormap.VIRIDIS to buildLut(
            listOf(
                0xFF0D0826.toInt(),
                0xFF3B1C63.toInt(),
                0xFF2C538B.toInt(),
                0xFF1E848E.toInt(),
                0xFF3CB371.toInt(),
                0xFF9CD93B.toInt(),
                0xFFFDE725.toInt()
            )
        ),
        WaterfallColormap.INFERNO to buildLut(
            listOf(
                0xFF03020A.toInt(),
                0xFF290C4C.toInt(),
                0xFF721F81.toInt(),
                0xFFB73779.toInt(),
                0xFFF1605D.toInt(),
                0xFFFEAF77.toInt(),
                0xFFFCFFA4.toInt()
            )
        ),
        WaterfallColormap.CLASSIC_RF to buildLut(
            listOf(
                0xFF050A14.toInt(),
                0xFF0A2A5C.toInt(),
                0xFF007EA7.toInt(),
                0xFF00E5FF.toInt(),
                0xFFFFB300.toInt(),
                0xFFFF3355.toInt(),
                0xFFFFFFFF.toInt()
            )
        )
    )

    fun lutFor(colormap: WaterfallColormap): IntArray {
        return tables[colormap] ?: tables.getValue(WaterfallColormap.TURBO)
    }

    private fun buildLut(stops: List<Int>): IntArray {
        val lut = IntArray(256)
        val segments = stops.size - 1
        for (i in 0 until 256) {
            val pos = (i / 255f) * segments
            val idx = pos.toInt().coerceIn(0, segments - 1)
            val frac = pos - idx
            val c0 = stops[idx]
            val c1 = stops[idx + 1]
            val r = lerp((c0 ushr 16) and 0xFF, (c1 ushr 16) and 0xFF, frac)
            val g = lerp((c0 ushr 8) and 0xFF, (c1 ushr 8) and 0xFF, frac)
            val b = lerp(c0 and 0xFF, c1 and 0xFF, frac)
            lut[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return lut
    }

    private fun lerp(a: Int, b: Int, t: Float): Int {
        return (a + (b - a) * t).roundToInt().coerceIn(0, 255)
    }
}
