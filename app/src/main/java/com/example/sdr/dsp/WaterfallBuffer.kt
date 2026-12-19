package com.example.sdr.dsp

import android.graphics.Bitmap
import com.example.sdr.model.WaterfallColormap

/**
 * Ring-buffered spectrogram history that stores raw dBFS values and renders an ARGB Bitmap
 * sorted newest-at-top for smooth waterfall scrolling.
 */
class WaterfallBuffer(
    val width: Int = 512,
    val height: Int = 180
) {
    private val historyDb = Array(height) { FloatArray(width) { -120f } }
    private var headRow = 0
    private var filledRows = 0
    private val pixels = IntArray(width * height)
    private val bitmap: Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

    @Synchronized
    fun clear() {
        for (row in historyDb) {
            row.fill(-120f)
        }
        headRow = 0
        filledRows = 0
    }

    @Synchronized
    fun pushRow(binsDbFs: FloatArray) {
        if (binsDbFs.isEmpty()) return
        headRow = (headRow - 1 + height) % height
        val targetRow = historyDb[headRow]
        val srcLen = binsDbFs.size
        if (srcLen == width) {
            binsDbFs.copyInto(targetRow)
        } else {
            // Peak-preserving downsampling or linear interpolation when upsampling
            val ratio = srcLen.toFloat() / width.toFloat()
            for (x in 0 until width) {
                if (ratio >= 1f) {
                    val start = (x * ratio).toInt().coerceIn(0, srcLen - 1)
                    val end = (((x + 1) * ratio).toInt()).coerceIn(start + 1, srcLen)
                    var maxVal = binsDbFs[start]
                    for (k in start + 1 until end) {
                        if (binsDbFs[k] > maxVal) maxVal = binsDbFs[k]
                    }
                    targetRow[x] = maxVal
                } else {
                    val fIdx = x * ratio
                    val i0 = fIdx.toInt().coerceIn(0, srcLen - 1)
                    val i1 = (i0 + 1).coerceIn(0, srcLen - 1)
                    val frac = fIdx - i0
                    targetRow[x] = binsDbFs[i0] + (binsDbFs[i1] - binsDbFs[i0]) * frac
                }
            }
        }
        if (filledRows < height) filledRows++
    }

    @Synchronized
    fun renderBitmap(
        dbMin: Float,
        dbMax: Float,
        colormap: WaterfallColormap
    ): Bitmap {
        val lut = WaterfallColormaps.lutFor(colormap)
        val span = (dbMax - dbMin).coerceAtLeast(10f)
        val invSpan = 255f / span

        for (y in 0 until height) {
            val rowIdx = (headRow + y) % height
            val row = historyDb[rowIdx]
            val rowOffset = y * width
            if (y >= filledRows) {
                val bg = lut[0]
                for (x in 0 until width) {
                    pixels[rowOffset + x] = bg
                }
            } else {
                for (x in 0 until width) {
                    val norm = ((row[x] - dbMin) * invSpan).toInt().coerceIn(0, 255)
                    pixels[rowOffset + x] = lut[norm]
                }
            }
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        return bitmap
    }
}
