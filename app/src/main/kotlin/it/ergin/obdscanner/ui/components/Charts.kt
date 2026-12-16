package it.ergin.obdscanner.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/** Arrotonda per eccesso a 1, 2, 5 × 10^k: assi con tacche leggibili. */
fun niceCeil(value: Double): Double {
    if (value <= 0 || !value.isFinite()) return 1.0
    val exp = floor(log10(value))
    val base = 10.0.pow(exp)
    val f = value / base
    val nice = when {
        f <= 1.0 -> 1.0
        f <= 2.0 -> 2.0
        f <= 5.0 -> 5.0
        else -> 10.0
    }
    return nice * base
}

private fun axisLabel(v: Double): String =
    if (abs(v) >= 10 || v == floor(v)) "%.0f".format(v) else "%.1f".format(v)

/**
 * Barre (asse sinistro) + punti (asse destro) per categoria: es. km al giorno e L/100 km.
 * Le etichette dell'asse X vengono diradate se le barre sono tante.
 */
@Composable
fun BarDotChart(
    labels: List<String>,
    bars: List<Double>,
    dots: List<Double?>,
    barColor: Color,
    dotColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.fillMaxWidth().height(height)) {
        val n = bars.size
        if (n == 0) return@Canvas
        val left = 32.dp.toPx()
        val right = 32.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = 18.dp.toPx()
        val w = size.width - left - right
        val h = size.height - top - bottom
        val maxBar = niceCeil(bars.maxOrNull() ?: 0.0)
        val maxDot = niceCeil(dots.filterNotNull().maxOrNull() ?: 0.0)

        val steps = 4
        for (i in 0..steps) {
            val y = top + h - h * i / steps
            drawLine(gridColor, Offset(left, y), Offset(left + w, y), strokeWidth = 1f)
            drawLabel(textMeasurer, axisLabel(maxBar * i / steps), labelStyle, Offset(2f, y), alignEnd = false)
            if (dots.any { it != null }) {
                drawLabel(textMeasurer, axisLabel(maxDot * i / steps), labelStyle, Offset(size.width - 2f, y), alignEnd = true)
            }
        }

        val slot = w / n
        val barW = slot * 0.6f
        val labelEvery = when {
            n <= 8 -> 1
            n <= 16 -> 2
            else -> 5
        }
        bars.forEachIndexed { i, v ->
            val x = left + slot * i + (slot - barW) / 2
            val bh = (v / maxBar * h).toFloat()
            if (bh > 0f) {
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(x, top + h - bh),
                    size = Size(barW, bh),
                    cornerRadius = CornerRadius(3.dp.toPx()),
                )
            }
            if (i % labelEvery == 0) {
                val layout = textMeasurer.measure(labels.getOrElse(i) { "" }, labelStyle)
                drawText(
                    layout,
                    topLeft = Offset(left + slot * i + slot / 2 - layout.size.width / 2, top + h + 2.dp.toPx()),
                )
            }
        }
        dots.forEachIndexed { i, v ->
            if (v == null) return@forEachIndexed
            val cx = left + slot * i + slot / 2
            val cy = top + h - (v / maxDot * h).toFloat()
            drawCircle(dotColor, radius = 4.dp.toPx(), center = Offset(cx, cy))
        }
    }
}

/** Una serie del grafico a linee: punti (tempo ms, valore). */
data class LineSeries(val label: String, val color: Color, val points: List<Pair<Long, Double>>)

/**
 * Grafico a più linee con asse tempo comune (ultimi [windowMs]). Se [centerOnZero]
 * l'asse Y è simmetrico attorno a 0 (utile per le correzioni degli iniettori).
 * [markersMs]: linee verticali (es. rigenerazioni) nel colore [markerColor].
 * [startLabel]: etichetta dell'inizio asse X (default "-N s").
 */
@Composable
fun MultiLineChart(
    series: List<LineSeries>,
    windowMs: Long,
    nowMs: Long,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    centerOnZero: Boolean = false,
    unit: String = "",
    markersMs: List<Long> = emptyList(),
    markerColor: Color = MaterialTheme.colorScheme.error,
    startLabel: String? = null,
) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.fillMaxWidth().height(height)) {
        val left = 40.dp.toPx()
        val top = 6.dp.toPx()
        val bottom = 16.dp.toPx()
        val w = size.width - left
        val h = size.height - top - bottom
        val from = nowMs - windowMs
        val values = series.flatMap { s -> s.points.filter { it.first >= from }.map { it.second } }

        val (minY, maxY) = when {
            values.isEmpty() -> 0.0 to 1.0
            centerOnZero -> {
                val m = niceCeil(values.maxOf { abs(it) })
                -m to m
            }
            else -> {
                val lo = values.min()
                val hi = values.max()
                val pad = max((hi - lo) * 0.15, max(abs(hi) * 0.01, 1.0))
                (lo - pad) to (hi + pad)
            }
        }
        val span = (maxY - minY).takeIf { it > 0 } ?: 1.0
        fun yOf(v: Double) = top + h - ((v - minY) / span * h).toFloat()

        for (i in 0..4) {
            val v = minY + span * i / 4
            val y = yOf(v)
            val isZero = centerOnZero && i == 2
            drawLine(
                gridColor,
                Offset(left, y),
                Offset(size.width, y),
                strokeWidth = if (isZero) 2f else 1f,
                pathEffect = if (isZero) null else PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
            )
            drawLabel(textMeasurer, axisLabel(v) + if (i == 4) " $unit" else "", labelStyle, Offset(2f, y), alignEnd = false)
        }
        markersMs.filter { it in from..nowMs }.forEach { t ->
            val x = left + ((t - from).toFloat() / windowMs) * w
            drawLine(markerColor, Offset(x, top), Offset(x, top + h), strokeWidth = 2.dp.toPx())
        }
        val secs = windowMs / 1000
        drawLabel(textMeasurer, startLabel ?: "-$secs s", labelStyle, Offset(left, top + h + 8.dp.toPx()), alignEnd = false)
        drawLabel(textMeasurer, "ora", labelStyle, Offset(size.width, top + h + 8.dp.toPx()), alignEnd = true)

        series.forEach { s ->
            val pts = s.points.filter { it.first >= from }
            if (pts.isEmpty()) return@forEach
            val path = Path()
            pts.forEachIndexed { i, (t, v) ->
                val x = left + ((t - from).toFloat() / windowMs) * w
                if (i == 0) path.moveTo(x, yOf(v)) else path.lineTo(x, yOf(v))
            }
            drawPath(path, s.color, style = Stroke(width = 2.dp.toPx()))
        }
    }
}

private fun DrawScope.drawLabel(
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
    anchor: Offset,
    alignEnd: Boolean,
) {
    val layout = measurer.measure(text, style)
    val x = if (alignEnd) anchor.x - layout.size.width else anchor.x
    val y = (anchor.y - layout.size.height / 2).coerceIn(0f, max(0f, size.height - layout.size.height))
    drawText(layout, topLeft = Offset(x, y))
}
