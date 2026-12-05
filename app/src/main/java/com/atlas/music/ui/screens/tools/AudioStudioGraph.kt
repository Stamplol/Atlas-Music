package com.atlas.music.ui.screens.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlas.music.dsp.ParametricBand
import com.atlas.music.dsp.ParametricEqMath
import com.atlas.music.dsp.ParametricFilterType
import kotlin.math.abs
import kotlin.math.hypot

@Composable
internal fun ParametricSpectrumGraph(
    evaluated: ParametricEqMath.EvaluatedCurve,
    bands: List<ParametricBand>,
    selectedBandId: String?,
    spectrumBars: List<Float>,
    showSpectrum: Boolean,
    enabled: Boolean,
    hasHeadphoneProfile: Boolean,
    onSelectBand: (String) -> Unit,
    onMoveBand: (ParametricBand) -> Unit,
) {
    val accent = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val refColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.48f)
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
    val zeroLineColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.24f)
    val spectrumColor = accent.copy(alpha = 0.24f)

    val latestBands by rememberUpdatedState(bands)
    val latestSelected by rememberUpdatedState(selectedBandId)
    val latestOnSelect by rememberUpdatedState(onSelectBand)
    val latestOnMove by rememberUpdatedState(onMoveBand)
    var activeDragId by remember { mutableStateOf<String?>(null) }

    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f))
                .pointerInput(Unit) {
                    val maxDb = 15f
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val midY = h / 2f
                        fun dbToY(db: Float): Float = (midY - (db / maxDb) * (midY * 0.86f)).coerceIn(8f, h - 8f)
                        fun yToDb(y: Float): Float = (((midY - y) / (midY * 0.86f)) * maxDb).coerceIn(-15f, 15f)

                        val curBands = latestBands
                        if (curBands.isEmpty()) return@awaitEachGesture

                        // Find nearest node within hit threshold (~36dp)
                        var hitBand: ParametricBand? = null
                        var bestDist = 96f
                        for (b in curBands) {
                            val bx = ParametricEqMath.freqToNormalizedX(b.frequencyHz) * w
                            val by = dbToY(b.gainDb)
                            val d = hypot(down.position.x - bx, down.position.y - by)
                            if (d < bestDist) {
                                bestDist = d
                                hitBand = b
                            }
                        }
                        val target = hitBand ?: return@awaitEachGesture
                        activeDragId = target.id
                        latestOnSelect(target.id)
                        down.consume()

                        var working = target
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) {
                                ch.consume()
                                break
                            }
                            val newFreq = ParametricEqMath.normalizedXToFreq((ch.position.x / w).coerceIn(0f, 1f))
                            val rawGain = yToDb(ch.position.y)
                            val newGain = if (abs(rawGain) < 0.35f) 0f else rawGain
                            val nextGain = when (working.type) {
                                ParametricFilterType.PEAK,
                                ParametricFilterType.LOW_SHELF,
                                ParametricFilterType.HIGH_SHELF,
                                -> newGain
                                else -> working.gainDb
                            }
                            working = working.copy(enabled = true, frequencyHz = newFreq, gainDb = nextGain)
                            latestOnMove(working)
                            ch.consume()
                        }
                        activeDragId = null
                    }
                }
                .padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val midY = h / 2f
                val maxDb = 15f
                fun dbToY(db: Float): Float = (midY - (db / maxDb) * (midY * 0.86f)).coerceIn(4f, h - 4f)

                // Grid lines (-10, -5, 0, +5, +10 dB)
                listOf(-10f, -5f, 5f, 10f).forEach { db ->
                    val y = dbToY(db)
                    drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
                }
                drawLine(zeroLineColor, Offset(0f, midY), Offset(w, midY), strokeWidth = 1.2.dp.toPx())

                // Log frequency vertical markers (31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k)
                listOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f).forEach { hz ->
                    val x = ParametricEqMath.freqToNormalizedX(hz) * w
                    drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1.dp.toPx())
                }

                // Real-time 32-band FFT spectrum analyzer backdrop
                if (showSpectrum && spectrumBars.isNotEmpty()) {
                    val slotW = w / spectrumBars.size.toFloat()
                    val barW = (slotW * 0.62f).coerceAtLeast(2f)
                    spectrumBars.forEachIndexed { idx, amp ->
                        val norm = amp.coerceIn(0f, 1f)
                        if (norm > 0.015f) {
                            val bh = (h * 0.88f) * norm
                            val bx = idx * slotW + (slotW - barW) / 2f
                            drawRoundRect(
                                color = spectrumColor,
                                topLeft = Offset(bx, h - bh),
                                size = Size(barW, bh),
                                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                            )
                        }
                    }
                }

                // Dashed headphone AutoEQ curve
                if (hasHeadphoneProfile && evaluated.headphoneOnlyDb.isNotEmpty()) {
                    val hpPath = buildEvaluatedPath(evaluated.frequenciesHz, evaluated.headphoneOnlyDb, w, ::dbToY)
                    drawPath(
                        path = hpPath,
                        color = refColor,
                        style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 7f))),
                    )
                }

                // Main active continuous Parametric EQ + AutoEQ combined response curve
                val activeTotal = if (enabled) evaluated.totalDb else List(evaluated.frequenciesHz.size) { 0f }
                val mainPath = buildEvaluatedPath(evaluated.frequenciesHz, activeTotal, w, ::dbToY)
                val fillPath = Path().apply {
                    addPath(mainPath)
                    lineTo(w, midY)
                    lineTo(0f, midY)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        listOf(accent.copy(alpha = 0.28f), accent.copy(alpha = 0.04f)),
                    ),
                )
                drawPath(
                    path = mainPath,
                    color = accent,
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )

                // Interactive draggable parametric nodes
                bands.forEach { band ->
                    val x = ParametricEqMath.freqToNormalizedX(band.frequencyHz) * w
                    val y = dbToY(if (band.enabled) band.gainDb else 0f)
                    val isSel = band.id == selectedBandId || band.id == activeDragId
                    if (isSel) {
                        drawCircle(accent.copy(alpha = 0.25f), radius = 14.dp.toPx(), center = Offset(x, y))
                    }
                    drawCircle(
                        color = if (!band.enabled) refColor else accent,
                        radius = if (isSel) 6.5.dp.toPx() else 4.5.dp.toPx(),
                        center = Offset(x, y),
                    )
                    if (isSel) {
                        drawCircle(Color.White, radius = 2.5.dp.toPx(), center = Offset(x, y))
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k").forEach { hz ->
                Text(hz, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
            }
        }
    }
}

private fun buildEvaluatedPath(
    freqs: List<Float>,
    dbs: List<Float>,
    width: Float,
    dbToY: (Float) -> Float,
): Path {
    val path = Path()
    if (freqs.isEmpty() || freqs.size != dbs.size) return path
    freqs.forEachIndexed { idx, f ->
        val x = ParametricEqMath.freqToNormalizedX(f) * width
        val y = dbToY(dbs[idx])
        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    return path
}

@Composable
internal fun SoundCheckXyPad(
    warmth: Float,
    punch: Float,
    onUpdate: (Float, Float) -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val surfaceBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    val axisColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text("Punchy", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Bright", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(46.dp), textAlign = TextAlign.Center)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(164.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(surfaceBg)
                    .border(1.dp, axisColor, RoundedCornerShape(18.dp))
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val w = ((offset.x / size.width) * 2f - 1f).coerceIn(-1f, 1f)
                            val p = (1f - (offset.y / size.height) * 2f).coerceIn(-1f, 1f)
                            onUpdate(if (abs(w) < 0.08f) 0f else w, if (abs(p) < 0.08f) 0f else p)
                        }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            val w = ((change.position.x / size.width) * 2f - 1f).coerceIn(-1f, 1f)
                            val p = (1f - (change.position.y / size.height) * 2f).coerceIn(-1f, 1f)
                            onUpdate(if (abs(w) < 0.08f) 0f else w, if (abs(p) < 0.08f) 0f else p)
                        }
                    },
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    drawLine(axisColor, Offset(cx, 0f), Offset(cx, size.height), strokeWidth = 1.dp.toPx())
                    drawLine(axisColor, Offset(0f, cy), Offset(size.width, cy), strokeWidth = 1.dp.toPx())
                    val dotX = ((warmth + 1f) / 2f) * size.width
                    val dotY = ((1f - punch) / 2f) * size.height
                    drawCircle(accent.copy(alpha = 0.20f), radius = 20.dp.toPx(), center = Offset(dotX, dotY))
                    drawCircle(accent, radius = 8.5.dp.toPx(), center = Offset(dotX, dotY))
                }
            }
            Text("Warm", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(46.dp), textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(4.dp))
        Text("Relaxed", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun CenterZeroSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val trackBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-4f)
    val midFrac = ((0f - valueRange.start) / span).coerceIn(0f, 1f)
    val valFrac = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(14.dp)) {
            val cy = size.height / 2f
            val trackH = 6.dp.toPx()
            drawRoundRect(
                color = trackBg,
                topLeft = Offset(0f, cy - trackH / 2f),
                size = Size(size.width, trackH),
                cornerRadius = CornerRadius(trackH / 2f),
            )
            val startX = size.width * minOf(midFrac, valFrac)
            val endX = size.width * maxOf(midFrac, valFrac)
            if (endX - startX > 1f) {
                drawRoundRect(
                    color = primary,
                    topLeft = Offset(startX, cy - trackH / 2f),
                    size = Size(endX - startX, trackH),
                    cornerRadius = CornerRadius(trackH / 2f),
                )
            }
            val midX = size.width * midFrac
            drawLine(
                color = primary.copy(alpha = 0.65f),
                start = Offset(midX, cy - 6.dp.toPx()),
                end = Offset(midX, cy + 6.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                activeTrackColor = Color.Transparent,
                inactiveTrackColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
