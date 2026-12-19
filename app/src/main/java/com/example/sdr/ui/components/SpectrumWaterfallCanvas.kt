package com.example.sdr.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.sdr.dsp.WaterfallColormaps
import com.example.sdr.model.SpectrumFrame
import com.example.sdr.model.WaterfallColormap
import com.example.ui.theme.AmberPeak
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.ObsidDeep
import com.example.ui.theme.ObsidOutlineSubtle
import com.example.ui.theme.ObsidSurface
import com.example.ui.theme.VioletAccent
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Composable
fun SpectrumPlotCanvas(
    frame: SpectrumFrame?,
    dbMin: Float,
    dbMax: Float,
    showPeakHold: Boolean,
    showAverage: Boolean,
    markerFreqHz: Long?,
    zoomFactor: Float,
    panFraction: Float,
    onPlaceMarker: (Long) -> Unit,
    onPanDelta: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val gridColor = ObsidOutlineSubtle
    val axisLabelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(210, 148, 163, 184)
            textSize = 24f
            typeface = Typeface.MONOSPACE
        }
    }
    val freqLabelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(225, 203, 213, 225)
            textSize = 24f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(ObsidDeep)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(frame?.startFreqHz, frame?.stopFreqHz, zoomFactor, panFraction) {
                    detectTapGestures { offset ->
                        val f = frame ?: return@detectTapGestures
                        val plotLeft = 58f
                        val plotWidth = (size.width - plotLeft - 12f).coerceAtLeast(1f)
                        val relX = ((offset.x - plotLeft) / plotWidth).coerceIn(0f, 1f)
                        val visSpanStart = panFraction
                        val visSpanWidth = 1f / zoomFactor
                        val normFreq = (visSpanStart + relX * visSpanWidth).coerceIn(0f, 1f)
                        val freqHz = f.startFreqHz + ((f.stopFreqHz - f.startFreqHz) * normFreq.toDouble()).roundToLong()
                        onPlaceMarker(freqHz)
                    }
                }
                .pointerInput(frame?.startFreqHz, frame?.stopFreqHz, zoomFactor, panFraction) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        if (zoomFactor > 1.01f) {
                            onPanDelta(-dragAmount.x / size.width.coerceAtLeast(1))
                        } else if (frame != null) {
                            val plotLeft = 58f
                            val plotWidth = (size.width - plotLeft - 12f).coerceAtLeast(1f)
                            val relX = ((change.position.x - plotLeft) / plotWidth).coerceIn(0f, 1f)
                            val freqHz = frame.startFreqHz +
                                ((frame.stopFreqHz - frame.startFreqHz) * relX.toDouble()).roundToLong()
                            onPlaceMarker(freqHz)
                        }
                    }
                }
        ) {
            val leftPad = 58f
            val rightPad = 12f
            val topPad = 14f
            val bottomPad = 32f
            val plotW = (size.width - leftPad - rightPad).coerceAtLeast(10f)
            val plotH = (size.height - topPad - bottomPad).coerceAtLeast(10f)
            val dbSpan = (dbMax - dbMin).coerceAtLeast(10f)

            // Horizontal dB grid lines
            val hSteps = 5
            for (i in 0..hSteps) {
                val frac = i / hSteps.toFloat()
                val y = topPad + frac * plotH
                val dbVal = dbMax - frac * dbSpan
                drawLine(
                    color = gridColor,
                    start = Offset(leftPad, y),
                    end = Offset(leftPad + plotW, y),
                    strokeWidth = 1f
                )
                drawContext.canvas.nativeCanvas.drawText(
                    "${dbVal.roundToInt()}",
                    8f,
                    y + 8f,
                    axisLabelPaint
                )
            }

            // Vertical frequency grid lines
            val vSteps = 4
            val fStart = frame?.startFreqHz ?: 88_000_000L
            val fStop = frame?.stopFreqHz ?: 108_000_000L
            val fullSpan = (fStop - fStart).coerceAtLeast(1L)
            val visStartFreq = fStart + (fullSpan * panFraction.toDouble()).roundToLong()
            val visSpan = (fullSpan / zoomFactor.toDouble()).roundToLong().coerceAtLeast(1L)

            for (i in 0..vSteps) {
                val frac = i / vSteps.toFloat()
                val x = leftPad + frac * plotW
                drawLine(
                    color = gridColor,
                    start = Offset(x, topPad),
                    end = Offset(x, topPad + plotH),
                    strokeWidth = 1f
                )
                val tickFreqHz = visStartFreq + (visSpan * frac.toDouble())
                val tickLabel = if (fStop < 3_000_000L) {
                    String.format(Locale.US, "%dk", (tickFreqHz / 1000.0).roundToInt())
                } else {
                    String.format(Locale.US, "%.2f", tickFreqHz / 1_000_000.0)
                }
                val labelX = when (i) {
                    0 -> x + 28f
                    vSteps -> x - 28f
                    else -> x
                }
                drawContext.canvas.nativeCanvas.drawText(
                    tickLabel,
                    labelX,
                    size.height - 6f,
                    freqLabelPaint
                )
            }

            if (frame == null || frame.binsDbFs.size < 2) return@Canvas

            val totalBins = frame.binsDbFs.size
            val startIdx = (panFraction * (totalBins - 1)).toInt().coerceIn(0, totalBins - 2)
            val endIdx = ((panFraction + 1f / zoomFactor) * (totalBins - 1))
                .roundToInt()
                .coerceIn(startIdx + 1, totalBins - 1)
            val visCount = (endIdx - startIdx).coerceAtLeast(1)

            fun mapY(db: Float): Float {
                val norm = ((dbMax - db) / dbSpan).coerceIn(0f, 1f)
                return topPad + norm * plotH
            }

            // Average trace (optional)
            if (showAverage && frame.averageDbFs.size == totalBins) {
                val avgPath = Path()
                for (i in startIdx..endIdx) {
                    val x = leftPad + ((i - startIdx).toFloat() / visCount.toFloat()) * plotW
                    val y = mapY(frame.averageDbFs[i])
                    if (i == startIdx) avgPath.moveTo(x, y) else avgPath.lineTo(x, y)
                }
                drawPath(
                    path = avgPath,
                    color = VioletAccent.copy(alpha = 0.85f),
                    style = Stroke(width = 1.6f)
                )
            }

            // Peak hold trace (optional)
            if (showPeakHold && frame.peakHoldDbFs.size == totalBins) {
                val peakPath = Path()
                for (i in startIdx..endIdx) {
                    val x = leftPad + ((i - startIdx).toFloat() / visCount.toFloat()) * plotW
                    val y = mapY(frame.peakHoldDbFs[i])
                    if (i == startIdx) peakPath.moveTo(x, y) else peakPath.lineTo(x, y)
                }
                drawPath(
                    path = peakPath,
                    color = AmberPeak.copy(alpha = 0.8f),
                    style = Stroke(
                        width = 1.6f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                    )
                )
            }

            // Live trace + gradient fill
            val linePath = Path()
            val fillPath = Path()
            for (i in startIdx..endIdx) {
                val x = leftPad + ((i - startIdx).toFloat() / visCount.toFloat()) * plotW
                val y = mapY(frame.binsDbFs[i])
                if (i == startIdx) {
                    linePath.moveTo(x, y)
                    fillPath.moveTo(x, topPad + plotH)
                    fillPath.lineTo(x, y)
                } else {
                    linePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(leftPad + plotW, topPad + plotH)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        CyanElectric.copy(alpha = 0.30f),
                        CyanElectric.copy(alpha = 0.02f)
                    ),
                    startY = topPad,
                    endY = topPad + plotH
                )
            )
            drawPath(
                path = linePath,
                color = CyanElectric,
                style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Peak triangle marker
            val peakRel = ((frame.peakFreqHz - visStartFreq).toDouble() / visSpan.toDouble())
            if (peakRel in 0.0..1.0) {
                val px = leftPad + (peakRel.toFloat() * plotW)
                val py = mapY(frame.peakPowerDbFs)
                drawCircle(
                    color = AmberPeak,
                    radius = 5.5f,
                    center = Offset(px, py)
                )
            }

            // Active user marker M1 crosshair
            if (markerFreqHz != null) {
                val mRel = ((markerFreqHz - visStartFreq).toDouble() / visSpan.toDouble())
                if (mRel in 0.0..1.0) {
                    val mx = leftPad + (mRel.toFloat() * plotW)
                    drawLine(
                        color = AmberPeak,
                        start = Offset(mx, topPad),
                        end = Offset(mx, topPad + plotH),
                        strokeWidth = 1.8f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                    )
                    val binIdx = ((((markerFreqHz - fStart).toDouble() / fullSpan.toDouble()) *
                        (totalBins - 1)).toInt()).coerceIn(0, totalBins - 1)
                    val my = mapY(frame.binsDbFs[binIdx])
                    drawCircle(color = AmberPeak, radius = 6.5f, center = Offset(mx, my))
                    drawCircle(color = ObsidDeep, radius = 3f, center = Offset(mx, my))
                }
            }
        }
    }
}

@Composable
fun WaterfallPlotCanvas(
    bitmap: ImageBitmap?,
    frame: SpectrumFrame?,
    colormap: WaterfallColormap,
    dbMin: Float,
    dbMax: Float,
    markerFreqHz: Long?,
    zoomFactor: Float,
    panFraction: Float,
    onPlaceMarker: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val lut = remember(colormap) { WaterfallColormaps.lutFor(colormap) }
    val legendStops = remember(lut) {
        (0..15).reversed().map { idx -> Color(lut[(idx * 17).coerceIn(0, 255)]) }
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(ObsidDeep)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(start = 58.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(frame?.startFreqHz, frame?.stopFreqHz, zoomFactor, panFraction) {
                        detectTapGestures { offset ->
                            val f = frame ?: return@detectTapGestures
                            val relX = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val visSpanWidth = 1f / zoomFactor
                            val normFreq = (panFraction + relX * visSpanWidth).coerceIn(0f, 1f)
                            val freqHz = f.startFreqHz +
                                ((f.stopFreqHz - f.startFreqHz) * normFreq.toDouble()).roundToLong()
                            onPlaceMarker(freqHz)
                        }
                    }
            ) {
                if (bitmap != null) {
                    val srcX = (panFraction * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
                    val srcW = (bitmap.width / zoomFactor).roundToInt().coerceIn(1, bitmap.width - srcX)
                    drawImage(
                        image = bitmap,
                        srcOffset = IntOffset(srcX, 0),
                        srcSize = IntSize(srcW, bitmap.height),
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
                    )
                }

                if (frame != null && markerFreqHz != null) {
                    val fullSpan = (frame.stopFreqHz - frame.startFreqHz).coerceAtLeast(1L)
                    val visStart = frame.startFreqHz + (fullSpan * panFraction.toDouble()).roundToLong()
                    val visSpan = (fullSpan / zoomFactor.toDouble()).roundToLong().coerceAtLeast(1L)
                    val rel = (markerFreqHz - visStart).toDouble() / visSpan.toDouble()
                    if (rel in 0.0..1.0) {
                        val x = (rel * size.width).toFloat()
                        drawLine(
                            color = AmberPeak.copy(alpha = 0.85f),
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = 1.6f
                        )
                    }
                }
            }
        }

        // Colorbar legend
        Column(
            modifier = Modifier
                .width(42.dp)
                .fillMaxHeight()
                .background(ObsidSurface)
                .padding(vertical = 6.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${dbMax.roundToInt()}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .width(10.dp)
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Brush.verticalGradient(legendStops))
            )
            Text(
                text = "${dbMin.roundToInt()}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
