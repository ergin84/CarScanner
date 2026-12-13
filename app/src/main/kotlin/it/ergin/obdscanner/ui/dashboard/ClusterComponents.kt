package it.ergin.obdscanner.ui.dashboard

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.CarRepair
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

/** Colori fissi del quadro: scuro come in auto, indipendente dal tema dell'app. */
object ClusterColors {
    val Background = Color(0xFF0B0F14)
    val Panel = Color(0xFF151B23)
    val Track = Color(0xFF2A3340)
    val Tick = Color(0xFFDDE3EA)
    val TextPrimary = Color(0xFFF2F5F8)
    val TextSecondary = Color(0xFF8C98A6)
    val Needle = Color(0xFFFF5A1F)
    val RedZone = Color(0xFFD32F2F)
    val Amber = Color(0xFFFFB300)
    val Red = Color(0xFFFF3B30)
    val Blue = Color(0xFF42A5F5)
    val Green = Color(0xFF43A047)
    val LightOff = Color(0xFF2E3742)
}

private const val GAUGE_START_ANGLE = 135f
private const val GAUGE_SWEEP = 270f

/**
 * Strumento circolare con lancetta (contagiri / tachimetro).
 * @param labelEvery etichette numeriche ogni N unità; [labelDivisor] per mostrare es. "3" invece di 3000.
 */
@Composable
fun RoundGauge(
    value: Double?,
    min: Double,
    max: Double,
    labelEvery: Double,
    labelDivisor: Double,
    minorTicksPerLabel: Int,
    valueText: String,
    unit: String,
    modifier: Modifier = Modifier,
    redZoneFrom: Double? = null,
    scaleCaption: String? = null,
) {
    val fraction = ((value ?: min) - min) / (max - min)
    val animated by animateFloatAsState(
        targetValue = fraction.coerceIn(0.0, 1.0).toFloat(),
        animationSpec = tween(durationMillis = 300, easing = LinearEasing),
        label = "needle",
    )
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = ClusterColors.Tick, fontSize = 11.sp, fontWeight = FontWeight.Medium)

    Box(modifier = modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val stroke = size.minDimension * 0.035f
            val radius = size.minDimension / 2f - stroke
            val center = Offset(size.width / 2f, size.height / 2f)
            val arcTopLeft = Offset(center.x - radius, center.y - radius)
            val arcSize = Size(radius * 2, radius * 2)

            drawArc(
                color = ClusterColors.Track, startAngle = GAUGE_START_ANGLE, sweepAngle = GAUGE_SWEEP,
                useCenter = false, topLeft = arcTopLeft, size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            redZoneFrom?.let { red ->
                val f = ((red - min) / (max - min)).toFloat()
                drawArc(
                    color = ClusterColors.RedZone, startAngle = GAUGE_START_ANGLE + GAUGE_SWEEP * f,
                    sweepAngle = GAUGE_SWEEP * (1f - f), useCenter = false,
                    topLeft = arcTopLeft, size = arcSize, style = Stroke(width = stroke),
                )
            }

            // Tacche e numeri
            val totalMinor = (((max - min) / labelEvery) * minorTicksPerLabel).toInt()
            for (i in 0..totalMinor) {
                val f = i.toFloat() / totalMinor
                val angle = Math.toRadians((GAUGE_START_ANGLE + GAUGE_SWEEP * f).toDouble())
                val isMajor = i % minorTicksPerLabel == 0
                val outer = radius - stroke
                val inner = outer - if (isMajor) radius * 0.12f else radius * 0.06f
                drawLine(
                    color = ClusterColors.Tick,
                    start = Offset(center.x + outer * cos(angle).toFloat(), center.y + outer * sin(angle).toFloat()),
                    end = Offset(center.x + inner * cos(angle).toFloat(), center.y + inner * sin(angle).toFloat()),
                    strokeWidth = if (isMajor) stroke * 0.6f else stroke * 0.3f,
                )
                if (isMajor) {
                    val labelValue = min + (max - min) * f
                    val text = "%.0f".format(labelValue / labelDivisor)
                    val layout = measurer.measure(text, labelStyle)
                    val labelRadius = inner - radius * 0.12f
                    val pos = Offset(
                        center.x + labelRadius * cos(angle).toFloat() - layout.size.width / 2f,
                        center.y + labelRadius * sin(angle).toFloat() - layout.size.height / 2f,
                    )
                    drawText(layout, topLeft = pos)
                }
            }

            // Lancetta
            if (value != null) {
                val angle = Math.toRadians((GAUGE_START_ANGLE + GAUGE_SWEEP * animated).toDouble())
                val tip = radius * 0.82f
                drawLine(
                    color = ClusterColors.Needle,
                    start = Offset(center.x - radius * 0.1f * cos(angle).toFloat(), center.y - radius * 0.1f * sin(angle).toFloat()),
                    end = Offset(center.x + tip * cos(angle).toFloat(), center.y + tip * sin(angle).toFloat()),
                    strokeWidth = stroke * 0.7f,
                    cap = StrokeCap.Round,
                )
            }
            drawCircle(color = ClusterColors.Panel, radius = radius * 0.3f, center = center)
            drawCircle(color = ClusterColors.Track, radius = radius * 0.3f, center = center, style = Stroke(stroke * 0.4f))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(valueText, color = ClusterColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(unit, color = ClusterColors.TextSecondary, fontSize = 11.sp)
        }
        scaleCaption?.let {
            Text(
                it, color = ClusterColors.TextSecondary, fontSize = 10.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp),
            )
        }
    }
}

/**
 * Barra a segmenti come gli indicatori temperatura/carburante del quadro.
 * @param lowLabel/highLabel es. "C"/"H" o "E"/"F".
 */
@Composable
fun SegmentBarGauge(
    title: String,
    value: Double?,
    min: Double,
    max: Double,
    valueText: String,
    lowLabel: String,
    highLabel: String,
    modifier: Modifier = Modifier,
    segments: Int = 10,
    colorFor: (fraction: Float) -> Color = { ClusterColors.Tick },
) {
    val fraction = value?.let { ((it - min) / (max - min)).coerceIn(0.0, 1.0).toFloat() }
    Column(modifier = modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, color = ClusterColors.TextSecondary, fontSize = 11.sp)
            Text(valueText, color = ClusterColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(lowLabel, color = ClusterColors.TextSecondary, fontSize = 11.sp)
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(14.dp)
                    .padding(horizontal = 6.dp),
            ) {
                val gap = size.width * 0.015f
                val segWidth = (size.width - gap * (segments - 1)) / segments
                val lit = fraction?.let { (it * segments).toInt().coerceAtLeast(if (it > 0f) 1 else 0) } ?: 0
                for (i in 0 until segments) {
                    val segFraction = (i + 1f) / segments
                    drawRect(
                        color = if (i < lit) colorFor(segFraction) else ClusterColors.LightOff,
                        topLeft = Offset(i * (segWidth + gap), 0f),
                        size = Size(segWidth, size.height),
                    )
                }
            }
            Text(highLabel, color = ClusterColors.TextSecondary, fontSize = 11.sp)
        }
    }
}

/** Spia del quadro: grigia se spenta, colorata (ed eventualmente lampeggiante) se accesa. */
@Composable
fun WarningLightIcon(light: WarningLight, modifier: Modifier = Modifier) {
    val color = when (light.level) {
        LightLevel.OFF -> ClusterColors.LightOff
        LightLevel.INFO -> ClusterColors.Blue
        LightLevel.WARNING -> ClusterColors.Amber
        LightLevel.CRITICAL -> ClusterColors.Red
    }
    val blinkAlpha = if (light.blinking && light.level != LightLevel.OFF) {
        val transition = rememberInfiniteTransition(label = "blink")
        val alpha by transition.animateFloat(
            initialValue = 1f, targetValue = 0.25f,
            animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse),
            label = "blinkAlpha",
        )
        alpha
    } else {
        1f
    }
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            imageVector = light.kind.icon(),
            contentDescription = light.label,
            tint = color,
            modifier = Modifier
                .size(30.dp)
                .alpha(blinkAlpha),
        )
        Text(
            light.label,
            color = if (light.level == LightLevel.OFF) ClusterColors.TextSecondary else color,
            fontSize = 10.sp,
        )
    }
}

private fun LightKind.icon(): ImageVector = when (this) {
    LightKind.ENGINE -> Icons.Filled.CarRepair
    LightKind.DPF -> Icons.Filled.LocalFireDepartment
    LightKind.COOLANT -> Icons.Filled.Thermostat
    LightKind.BATTERY -> Icons.Filled.BatteryAlert
    LightKind.DTC_PENDING -> Icons.Filled.ErrorOutline
}
