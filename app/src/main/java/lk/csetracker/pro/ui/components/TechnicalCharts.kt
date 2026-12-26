package lk.csetracker.pro.ui.components

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lk.csetracker.pro.domain.model.DailyAnalysis
import lk.csetracker.pro.domain.model.DailyClose
import lk.csetracker.pro.ui.theme.CseColors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

@Composable
fun PriceForecastChart(
    closes: List<DailyClose>,
    analysis: DailyAnalysis,
    window: Int = 120,
    modifier: Modifier = Modifier
) {
    if (closes.isEmpty()) return
    val totalN = closes.size
    val startIdx = max(0, totalN - window)
    val closeSlice = closes.subList(startIdx, totalN).map { it.close }
    val e20Slice = analysis.ema20Series.subList(startIdx, totalN)
    val e50Slice = analysis.ema50Series.subList(startIdx, totalN)
    val bbUpSlice = analysis.bbUpperSeries.subList(startIdx, totalN)
    val bbLoSlice = analysis.bbLowerSeries.subList(startIdx, totalN)
    val visiblePivots = analysis.pivots.filter { it.index >= startIdx }.map { it.copy(index = it.index - startIdx) }
    val n = closeSlice.size
    val h = analysis.forecast.size
    val totalSlots = n + h

    val fcMid = listOf(closeSlice.last()) + analysis.forecast.map { it.mid }
    val fcLo = listOf(closeSlice.last()) + analysis.forecast.map { max(0.0, it.low) }
    val fcHi = listOf(closeSlice.last()) + analysis.forecast.map { it.high }

    var minVal = Double.MAX_VALUE
    var maxVal = -Double.MAX_VALUE
    fun expand(v: Double?) {
        if (v != null && v.isFinite()) {
            if (v < minVal) minVal = v
            if (v > maxVal) maxVal = v
        }
    }
    closeSlice.forEach(::expand)
    e20Slice.forEach(::expand)
    e50Slice.forEach(::expand)
    bbUpSlice.forEach(::expand)
    bbLoSlice.forEach(::expand)
    fcLo.forEach(::expand)
    fcHi.forEach(::expand)
    if (minVal == Double.MAX_VALUE || maxVal <= minVal) {
        minVal = 0.0
        maxVal = 1.0
    } else {
        val pad = (maxVal - minVal) * 0.06
        minVal -= pad
        maxVal += pad
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CseColors.Card)
            .border(1.dp, CseColors.Line.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            .padding(8.dp)
    ) {
        Text(
            text = "Close + EMA20 / EMA50 + BB + Forecast (last $n sessions)",
            color = CseColors.Muted,
            fontSize = 11.sp
        )
        Spacer(Modifier.height(4.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
        ) {
            val rightAxisWidth = 48.dp.toPx()
            val plotW = size.width - rightAxisWidth
            val plotH = size.height - 12.dp.toPx()
            val topPad = 6.dp.toPx()
            val denom = max(1, totalSlots - 1).toFloat()

            fun xOf(i: Int): Float = (i / denom) * plotW
            fun yOf(v: Double): Float = topPad + ((maxVal - v) / (maxVal - minVal)).toFloat() * plotH

            // Horizontal guide lines + axis labels
            val labelPaint = Paint().apply {
                color = android.graphics.Color.parseColor("#87A0B6")
                textSize = 9.5.dp.toPx()
                textAlign = Paint.Align.RIGHT
                isAntiAlias = true
            }
            listOf(minVal, (minVal + maxVal) / 2.0, maxVal).forEach { level ->
                val y = yOf(level)
                drawLine(
                    color = CseColors.Line.copy(alpha = 0.8f),
                    start = Offset(0f, y),
                    end = Offset(plotW, y),
                    strokeWidth = 1f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                )
                val fmt = if (level > 200) "%.0f".format(level) else "%.1f".format(level)
                drawContext.canvas.nativeCanvas.drawText(fmt, size.width - 2f, y + 4.dp.toPx(), labelPaint)
            }

            // Forecast confidence band
            val bandPath = Path().apply {
                fcHi.forEachIndexed { idx, v ->
                    val x = xOf(n - 1 + idx)
                    val y = yOf(v)
                    if (idx == 0) moveTo(x, y) else lineTo(x, y)
                }
                for (idx in fcLo.indices.reversed()) {
                    lineTo(xOf(n - 1 + idx), yOf(fcLo[idx]))
                }
                close()
            }
            drawPath(bandPath, color = CseColors.Up.copy(alpha = 0.22f))

            // Bollinger Bands dashed
            drawNullableLine(bbUpSlice, ::xOf, ::yOf, CseColors.Muted.copy(alpha = 0.55f), 1.2.dp.toPx(), dashed = true)
            drawNullableLine(bbLoSlice, ::xOf, ::yOf, CseColors.Muted.copy(alpha = 0.55f), 1.2.dp.toPx(), dashed = true)

            // EMA50 & EMA20
            drawSeriesLine(e50Slice, ::xOf, ::yOf, CseColors.Warn, 1.3.dp.toPx())
            drawSeriesLine(e20Slice, ::xOf, ::yOf, CseColors.Accent, 1.3.dp.toPx())

            // Close price
            drawSeriesLine(closeSlice, ::xOf, ::yOf, CseColors.Text, 2.dp.toPx())

            // Forecast midline
            val fcPath = Path().apply {
                fcMid.forEachIndexed { idx, v ->
                    val x = xOf(n - 1 + idx)
                    val y = yOf(v)
                    if (idx == 0) moveTo(x, y) else lineTo(x, y)
                }
            }
            drawPath(
                fcPath,
                color = CseColors.Up,
                style = Stroke(
                    width = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                )
            )

            // ZigZag confirmed pivots
            visiblePivots.forEach { p ->
                val cx = xOf(p.index)
                val cy = yOf(p.price)
                val r = 4.dp.toPx()
                val tri = Path().apply {
                    if (p.isHigh) {
                        moveTo(cx, cy - r * 1.4f)
                        lineTo(cx - r, cy - r * 2.8f)
                        lineTo(cx + r, cy - r * 2.8f)
                    } else {
                        moveTo(cx, cy + r * 1.4f)
                        lineTo(cx - r, cy + r * 2.8f)
                        lineTo(cx + r, cy + r * 2.8f)
                    }
                    close()
                }
                drawPath(tri, color = if (p.isHigh) CseColors.Down else CseColors.Up)
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LegendSwatch(CseColors.Text, "Close")
            Spacer(Modifier.width(10.dp))
            LegendSwatch(CseColors.Accent, "EMA20")
            Spacer(Modifier.width(10.dp))
            LegendSwatch(CseColors.Warn, "EMA50")
            Spacer(Modifier.width(10.dp))
            LegendSwatch(CseColors.Up, "Forecast")
        }
    }
}

@Composable
fun RsiChart(
    rsiSeries: List<Double>,
    forecastLength: Int,
    window: Int = 120,
    modifier: Modifier = Modifier
) {
    if (rsiSeries.isEmpty()) return
    val startIdx = max(0, rsiSeries.size - window)
    val slice = rsiSeries.subList(startIdx, rsiSeries.size)
    val totalSlots = slice.size + forecastLength

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CseColors.Card)
            .border(1.dp, CseColors.Line.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            .padding(8.dp)
    ) {
        Text(
            text = "RSI (14) · 30 / 70 guides",
            color = CseColors.Muted,
            fontSize = 11.sp
        )
        Spacer(Modifier.height(4.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
        ) {
            val rightAxisWidth = 48.dp.toPx()
            val plotW = size.width - rightAxisWidth
            val plotH = size.height - 8.dp.toPx()
            val topPad = 4.dp.toPx()
            val denom = max(1, totalSlots - 1).toFloat()

            fun xOf(i: Int): Float = (i / denom) * plotW
            fun yOf(v: Double): Float = topPad + ((100.0 - v.coerceIn(0.0, 100.0)) / 100.0).toFloat() * plotH

            val labelPaint = Paint().apply {
                color = android.graphics.Color.parseColor("#87A0B6")
                textSize = 9.5.dp.toPx()
                textAlign = Paint.Align.RIGHT
                isAntiAlias = true
            }
            listOf(30.0, 70.0).forEach { lvl ->
                val y = yOf(lvl)
                drawLine(
                    color = CseColors.Line,
                    start = Offset(0f, y),
                    end = Offset(plotW, y),
                    strokeWidth = 1.2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                )
                drawContext.canvas.nativeCanvas.drawText("%.0f".format(lvl), size.width - 2f, y + 3.dp.toPx(), labelPaint)
            }
            drawSeriesLine(slice, ::xOf, ::yOf, CseColors.Violet, 1.6.dp.toPx())
        }
    }
}

@Composable
fun MacdHistogramChart(
    macdHist: List<Double>,
    forecastLength: Int,
    window: Int = 120,
    modifier: Modifier = Modifier
) {
    if (macdHist.isEmpty()) return
    val startIdx = max(0, macdHist.size - window)
    val slice = macdHist.subList(startIdx, macdHist.size)
    val totalSlots = slice.size + forecastLength
    val maxAbs = max(0.0001, slice.maxOfOrNull { abs(it) } ?: 1.0)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CseColors.Card)
            .border(1.dp, CseColors.Line.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            .padding(8.dp)
    ) {
        Text(
            text = "MACD Histogram",
            color = CseColors.Muted,
            fontSize = 11.sp
        )
        Spacer(Modifier.height(4.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
        ) {
            val rightAxisWidth = 48.dp.toPx()
            val plotW = size.width - rightAxisWidth
            val plotH = size.height - 8.dp.toPx()
            val topPad = 4.dp.toPx()
            val denom = max(1, totalSlots - 1).toFloat()

            fun xOf(i: Int): Float = (i / denom) * plotW
            fun yOf(v: Double): Float = topPad + ((maxAbs - v) / (2.0 * maxAbs)).toFloat() * plotH
            val zeroY = yOf(0.0)

            drawLine(
                color = CseColors.Line,
                start = Offset(0f, zeroY),
                end = Offset(plotW, zeroY),
                strokeWidth = 1.2f
            )

            val barW = max(1.5f, (plotW / totalSlots) - 1f)
            slice.forEachIndexed { i, v ->
                val x = xOf(i) - barW / 2f
                val y = yOf(v)
                val top = min(zeroY, y)
                val height = max(1.5f, abs(y - zeroY))
                drawRect(
                    color = if (v >= 0.0) CseColors.Up.copy(alpha = 0.85f) else CseColors.Down.copy(alpha = 0.85f),
                    topLeft = Offset(x, top),
                    size = Size(barW, height)
                )
            }

            val labelPaint = Paint().apply {
                color = android.graphics.Color.parseColor("#87A0B6")
                textSize = 9.5.dp.toPx()
                textAlign = Paint.Align.RIGHT
                isAntiAlias = true
            }
            drawContext.canvas.nativeCanvas.drawText("0", size.width - 2f, zeroY + 3.dp.toPx(), labelPaint)
        }
    }
}

@Composable
private fun LegendSwatch(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(modifier = Modifier.width(12.dp).height(3.dp)) {
            drawLine(color = color, start = Offset(0f, size.height / 2f), end = Offset(size.width, size.height / 2f), strokeWidth = size.height)
        }
        Spacer(Modifier.width(4.dp))
        Text(text = label, color = CseColors.Muted, fontSize = 10.sp)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSeriesLine(
    data: List<Double>,
    xOf: (Int) -> Float,
    yOf: (Double) -> Float,
    color: Color,
    strokeWidth: Float
) {
    if (data.isEmpty()) return
    val path = Path()
    var started = false
    data.forEachIndexed { i, v ->
        if (!v.isFinite()) {
            started = false
            return@forEachIndexed
        }
        val x = xOf(i)
        val y = yOf(v)
        if (!started) {
            path.moveTo(x, y)
            started = true
        } else {
            path.lineTo(x, y)
        }
    }
    if (started) {
        drawPath(path, color = color, style = Stroke(width = strokeWidth, cap = StrokeCap.Round))
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawNullableLine(
    data: List<Double?>,
    xOf: (Int) -> Float,
    yOf: (Double) -> Float,
    color: Color,
    strokeWidth: Float,
    dashed: Boolean = false
) {
    val path = Path()
    var started = false
    data.forEachIndexed { i, v ->
        if (v == null || !v.isFinite()) {
            started = false
            return@forEachIndexed
        }
        val x = xOf(i)
        val y = yOf(v)
        if (!started) {
            path.moveTo(x, y)
            started = true
        } else {
            path.lineTo(x, y)
        }
    }
    if (started) {
        drawPath(
            path,
            color = color,
            style = Stroke(
                width = strokeWidth,
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6f, 6f)) else null
            )
        )
    }
}
