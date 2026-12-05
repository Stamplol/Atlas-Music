package com.atlas.music.util

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.atlas.music.data.db.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.graphics.Paint
import android.graphics.Typeface
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Procedural cover art generator ported from me-when-music (app.js paintCover).
 *
 * Seed = file checksum (SHA-256 of content, sampled). Drop the same file anywhere
 * on the device and the same cover appears — stable forever. The art is uniquely
 * generated per content hash, not per path/name.
 *
 * Variants: geo | rings | grid | diag | dunes | glyph — auto-selected by seed,
 * exactly like the original: coverVariant = AUTO_COVERS[seed % 6].
 */
enum class CoverVariant { GEO, RINGS, GRID, DIAG, DUNES, AURORA, MERIDIAN, ARCS, NOISE, SPARK, HORIZON, ORBIT }

object CoverArtGenerator {

    // Catppuccin Mocha palette from me-when-music (app.js)
    val PALETTE: List<Color> = listOf(
        Color(0xFF89B4FA), // blue
        Color(0xFF94E2D5), // teal
        Color(0xFFCBA6F7), // mauve
        Color(0xFFA6E3A1), // green
        Color(0xFFF9E2AF), // yellow
        Color(0xFFFAB387), // peach
        Color(0xFFF38BA8), // red
    )
    val MANTLE = Color(0xFF181825)
    val BORDER = Color(0xFF313244)
    val TEXT_COLOR = Color(0xFFCDD6F4)
    val DIM = Color(0xFF6C7086)

    // Curated deep vinyl/sleeve backdrop gradients (top -> bottom) per seed
    val GROUND_PAIRS: List<Pair<Color, Color>> = listOf(
        Color(0xFF15192B) to Color(0xFF0D101B), // deep midnight navy
        Color(0xFF1D1729) to Color(0xFF110D1A), // plum velvet
        Color(0xFF132226) to Color(0xFF0A1417), // abyssal teal
        Color(0xFF21181C) to Color(0xFF130D10), // burgundy ink
        Color(0xFF17201B) to Color(0xFF0D1310), // forest obsidian
        Color(0xFF221D16) to Color(0xFF14100C), // espresso bronze
        Color(0xFF181D24) to Color(0xFF0E1117), // gunmetal studio
        Color(0xFF1D1622) to Color(0xFF100C15), // ultraviolet dusk
    )

    fun groundForSeed(seed: Int): Pair<Color, Color> =
        GROUND_PAIRS[((seed % GROUND_PAIRS.size) + GROUND_PAIRS.size) % GROUND_PAIRS.size]

    val AUTO_COVERS: List<CoverVariant> = listOf(
        CoverVariant.GEO, CoverVariant.RINGS, CoverVariant.GRID,
        CoverVariant.DIAG, CoverVariant.DUNES, CoverVariant.AURORA,
        CoverVariant.MERIDIAN, CoverVariant.ARCS, CoverVariant.NOISE,
        CoverVariant.SPARK, CoverVariant.HORIZON, CoverVariant.ORBIT,
    )

    private val seedCache = ConcurrentHashMap<String, Int>()

    /** FNV-1a hash (matches hashStr in me-when-music) — used for fallback seeds. */
    fun hashStr(s: String): Int {
        var h: Int = -375076303 // 2166136261 as signed 32-bit
        for (ch in s) {
            h = h xor ch.code
            h = h * 16777619
        }
        return h
    }

    /** mulberry32 — same PRNG as the web project, deterministic per seed. */
    fun mulberry(seed: Int): () -> Double {
        var a = seed
        return {
            a = (a + 0x6D2B79F5)
            var t = a
            // Integer math mimics JS Math.imul / >>> 0 via 32-bit wrapping
            t = ((t xor (t ushr 15)) * (t or 1))
            t = (t + ((t xor (t ushr 7)) * (t or 61))) xor t
            ((t xor (t ushr 14)) ushr 0).toUInt().toDouble() / 4294967296.0
        }
    }

    fun variantForSeed(seed: Int): CoverVariant {
        val idx = ((seed % AUTO_COVERS.size) + AUTO_COVERS.size) % AUTO_COVERS.size
        return AUTO_COVERS[idx]
    }

    /**
     * Compute a stable seed from the file's content checksum.
     * Reads up to 1 MB (first chunk) + file size, so it's fast even for long mixes.
     * Result is cached per URI so the same track never re-reads its file.
     */
    suspend fun seedForTrack(context: Context, track: TrackEntity): Int =
        withContext(Dispatchers.IO) {
            val key = track.uri
            seedCache[key]?.let { return@withContext it }
            val seed = runCatching {
                computeFileSeed(context, track)
            }.getOrElse {
                // Fallback: stable hash of URI + size (still unique per file identity)
                hashStr(track.uri + "|" + track.sizeBytes + "|" + track.durationMs)
            }
            seedCache[key] = seed
            seed
        }

    private fun computeFileSeed(context: Context, track: TrackEntity): Int {
        // Prefer a real file path (cheapest); fall back to ContentResolver stream.
        val bytes = readSample(context, track) ?: return hashStr(track.uri + track.sizeBytes)
        val md = MessageDigest.getInstance("SHA-256")
        md.update(bytes)
        md.update(track.sizeBytes.toString().toByteArray())
        val digest = md.digest()
        // First 4 bytes as Int (unsigned → signed, but variant math handles negatives)
        var seed = 0
        for (i in 0 until 4) {
            seed = (seed shl 8) or (digest[i].toInt() and 0xFF)
        }
        return seed
    }

    private fun readSample(context: Context, track: TrackEntity): ByteArray? {
        // Direct file
        if (track.filePath.isNotBlank()) {
            val f = File(track.filePath)
            if (f.exists() && f.canRead() && f.length() > 0) {
                FileInputStream(f).use { input ->
                    val buf = ByteArray(1024 * 1024) // 1 MB cap for seed
                    val n = input.read(buf)
                    if (n > 0) return buf.copyOf(minOf(n, 1024 * 1024))
                }
            }
        }
        // Content URI
        val uri = Uri.parse(track.uri)
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(1024 * 1024)
            val n = input.read(buf)
            if (n > 0) return buf.copyOf(minOf(n, 1024 * 1024))
        }
        return null
    }

    /** For tests / previews where no file exists — deterministic from title+size. */
    fun seedForPreview(title: String, sizeBytes: Long): Int = hashStr(title + "|" + sizeBytes)
}

@Composable
fun ProceduralCoverArt(
    seed: Int,
    title: String,
    ext: String,
    sizeBytes: Long,
    modifier: Modifier = Modifier,
    showStrip: Boolean = true,
) {
    val variant = remember(seed) { CoverArtGenerator.variantForSeed(seed) }
    val ground = remember(seed) { CoverArtGenerator.groundForSeed(seed) }
    val pal = CoverArtGenerator.PALETTE
    val base = CoverArtGenerator.MANTLE
    val border = CoverArtGenerator.BORDER
    val textColor = CoverArtGenerator.TEXT_COLOR
    val primaryAccent = remember(seed) {
        pal[((seed % pal.size) + pal.size) % pal.size]
    }
    val secondaryAccent = remember(seed) {
        pal[(((seed + 2) % pal.size) + pal.size) % pal.size]
    }

    Box(
        modifier = modifier.background(
            Brush.linearGradient(colors = listOf(ground.first, ground.second)),
        ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val W = size.width
            val H = size.height
            if (W <= 0 || H <= 0) return@Canvas
            val minWH = minOf(W, H)
            // Normalize stroke & glyph density from 44dp rows to 272dp Now Playing sleeves
            val pxScale = (minWH / 140.dp.toPx()).coerceIn(0.42f, 1.55f)
            val rnd = CoverArtGenerator.mulberry(seed)
            fun col(idx: Int) = pal[((seed + idx) % pal.size + pal.size) % pal.size]

            // Layered studio ambient glow behind pattern
            val glowX = W * (0.25f + (rnd().toFloat() * 0.5f))
            val glowY = H * (0.22f + (rnd().toFloat() * 0.45f))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryAccent.copy(alpha = 0.22f),
                        secondaryAccent.copy(alpha = 0.08f),
                        Color.Transparent,
                    ),
                    center = Offset(glowX, glowY),
                    radius = minWH * 0.85f,
                ),
                radius = minWH * 0.85f,
                center = Offset(glowX, glowY),
            )

            when (variant) {
                CoverVariant.GEO -> {
                    val step = (minWH / 6.5f).coerceAtLeast(10f)
                    val dotSize = (1.6f * pxScale).coerceAtLeast(1.2f)
                    var gy = step * 0.5f
                    while (gy < H) {
                        var gx = step * 0.5f
                        while (gx < W) {
                            drawCircle(
                                color = border.copy(alpha = 0.55f),
                                radius = dotSize * 0.55f,
                                center = Offset(gx, gy),
                            )
                            gx += step
                        }
                        gy += step
                    }
                    for (i in 0 until 5) {
                        val c = col(i * 2)
                        val kind = (rnd() * 4).toInt()
                        val x = (W * (0.14f + rnd().toFloat() * 0.72f))
                        val y = (H * (0.14f + rnd().toFloat() * 0.68f))
                        val r = minWH * (0.09f + rnd().toFloat() * 0.20f)
                        val strokeW = (2.4.dp.toPx() * pxScale).coerceAtLeast(1.2f)
                        when (kind) {
                            0 -> drawCircle(
                                color = c.copy(alpha = 0.88f),
                                radius = r,
                                style = Stroke(width = strokeW),
                                center = Offset(x, y),
                            )
                            1 -> drawCircle(
                                color = c.copy(alpha = 0.26f),
                                radius = r,
                                center = Offset(x, y),
                            )
                            2 -> {
                                val off = minWH * 0.03f
                                drawLine(
                                    color = c.copy(alpha = 0.88f),
                                    start = Offset(x - r, y + r),
                                    end = Offset(x + r, y - r),
                                    strokeWidth = strokeW,
                                    cap = StrokeCap.Round,
                                )
                                drawLine(
                                    color = c.copy(alpha = 0.36f),
                                    start = Offset(x - r + off, y + r),
                                    end = Offset(x + r + off, y - r),
                                    strokeWidth = strokeW,
                                    cap = StrokeCap.Round,
                                )
                            }
                            else -> drawRoundRect(
                                color = c.copy(alpha = 0.82f),
                                topLeft = Offset(x - r * 0.55f, y - r * 0.55f),
                                size = Size(r * 1.1f, r * 1.1f),
                                cornerRadius = CornerRadius(minWH * 0.03f, minWH * 0.03f),
                                style = Stroke(width = strokeW),
                            )
                        }
                    }
                }
                CoverVariant.RINGS -> {
                    val cx = (W * (0.3f + rnd() * 0.4)).toFloat()
                    val cy = (H * (0.28f + rnd() * 0.36)).toFloat()
                    for (i in 6 downTo 1) {
                        val c = col(i)
                        val radius = i * minWH / 7.5f
                        val alpha = if (i == 6) 0.9f else 0.52f
                        val width = ((if (i == 6) 4.2f else 1.9f).dp.toPx() * pxScale).coerceAtLeast(1.1f)
                        drawCircle(
                            color = c.copy(alpha = alpha),
                            radius = radius,
                            style = Stroke(width = width),
                            center = Offset(cx, cy),
                        )
                    }
                    val dotR = (1.6.dp.toPx() * pxScale).coerceAtLeast(1f)
                    for (i in 0 until 20) {
                        val a = (0.25 + rnd() * 0.6).toFloat()
                        drawCircle(
                            color = col(i).copy(alpha = a),
                            radius = dotR,
                            center = Offset((rnd() * W).toFloat(), (rnd() * H).toFloat()),
                        )
                    }
                }
                CoverVariant.GRID -> {
                    val n = 6
                    val pad = minWH * 0.08f
                    val avail = W - pad * 2f
                    val s = avail / n
                    val gap = (s * 0.14f).coerceAtLeast(1.5f)
                    val corner = (s * 0.22f).coerceAtLeast(2f)
                    val strokeW = (1.4.dp.toPx() * pxScale).coerceAtLeast(0.9f)
                    for (gy in 0 until n) for (gx in 0 until n) {
                        val r = rnd()
                        val left = pad + gx * s + gap * 0.5f
                        val top = pad + gy * s + gap * 0.5f
                        val cell = s - gap
                        if (r < 0.44) {
                            val c = pal[(((gx * 3 + gy * 5 + seed) % pal.size) + pal.size) % pal.size]
                            val a = (0.34 + rnd() * 0.54).toFloat()
                            drawRoundRect(
                                color = c.copy(alpha = a),
                                topLeft = Offset(left, top),
                                size = Size(cell, cell),
                                cornerRadius = CornerRadius(corner, corner),
                            )
                        } else if (r < 0.56) {
                            drawRoundRect(
                                color = CoverArtGenerator.DIM.copy(alpha = 0.55f),
                                topLeft = Offset(left, top),
                                size = Size(cell, cell),
                                cornerRadius = CornerRadius(corner, corner),
                                style = Stroke(width = strokeW),
                            )
                        }
                    }
                }
                CoverVariant.DIAG -> {
                    val stride = (minWH / 9f).coerceAtLeast(8f)
                    val strokeW = (2.6.dp.toPx() * pxScale).coerceAtLeast(1.2f)
                    var pos = -H
                    var stepIdx = 0
                    while (pos < W + H) {
                        val c = col(stepIdx)
                        drawLine(
                            color = c.copy(alpha = 0.48f),
                            start = Offset(pos, 0f),
                            end = Offset(pos + H, H),
                            strokeWidth = strokeW,
                        )
                        pos += stride
                        stepIdx++
                    }
                    drawCircle(
                        color = textColor.copy(alpha = 0.92f),
                        radius = minWH * 0.2f,
                        style = Stroke(width = (3.dp.toPx() * pxScale).coerceAtLeast(1.5f)),
                        center = Offset(W * 0.68f, H * 0.34f),
                    )
                }
                CoverVariant.DUNES -> {
                    val strokeW = (2.5.dp.toPx() * pxScale).coerceAtLeast(1.2f)
                    val step = (W / 40f).coerceAtLeast(2f)
                    for (r in 0 until 4) {
                        val c = col(r * 2)
                        var first = true
                        val baseY = H * (0.25f + r * 0.16f)
                        val amp = H * 0.055f
                        val phase = (r * 1.9 + (seed % 100)).toFloat()
                        var x = 0f
                        var prevX = 0f
                        var prevY = baseY + sin(phase) * amp
                        while (x <= W + step) {
                            val clampedX = minOf(x, W)
                            val nx = clampedX / W
                            val y = baseY + sin(nx * 6.8f + phase) * amp
                            if (!first) {
                                drawLine(
                                    color = c.copy(alpha = 0.85f),
                                    start = Offset(prevX, prevY),
                                    end = Offset(clampedX, y),
                                    strokeWidth = strokeW,
                                    cap = StrokeCap.Round,
                                )
                            }
                            prevX = clampedX; prevY = y; first = false
                            x += step
                        }
                    }
                    val dotX = (W * (0.2 + rnd() * 0.6)).toFloat()
                    drawCircle(
                        color = col(3).copy(alpha = 0.65f),
                        radius = minWH * 0.065f,
                        center = Offset(dotX, H * 0.16f),
                    )
                }
                CoverVariant.AURORA -> {
                    val strokeW = (6.5.dp.toPx() * pxScale).coerceAtLeast(2.4f)
                    val step = (W / 36f).coerceAtLeast(2f)
                    for (r in 0 until 5) {
                        val c = pal[((r + seed) % pal.size + pal.size) % pal.size]
                        var first = true
                        var prevX = 0f
                        val baseY = H * (0.24f + r * 0.13f)
                        val amp = H * 0.07f
                        val phase = r * 1.3f + (seed % 20)
                        var prevY = baseY + sin(phase) * amp
                        var x = 0f
                        while (x <= W + step) {
                            val clampedX = minOf(x, W)
                            val nx = clampedX / W
                            val y = baseY + sin(nx * 8.2f + phase) * amp + sin(nx * 2.6f - phase * 2f) * amp * 0.45f
                            if (!first) {
                                drawLine(
                                    color = c.copy(alpha = 0.56f),
                                    start = Offset(prevX, prevY),
                                    end = Offset(clampedX, y),
                                    strokeWidth = strokeW,
                                    cap = StrokeCap.Round,
                                )
                            }
                            prevX = clampedX; prevY = y; first = false
                            x += step
                        }
                    }
                    val dotStep = (minWH / 6f).coerceAtLeast(10f)
                    var gy = dotStep * 0.5f
                    while (gy < H) {
                        var gx = dotStep * 0.5f
                        while (gx < W) {
                            drawCircle(
                                color = textColor.copy(alpha = 0.12f),
                                radius = (1f * pxScale).coerceAtLeast(0.8f),
                                center = Offset(gx, gy),
                            )
                            gx += dotStep
                        }
                        gy += dotStep
                    }
                }
                CoverVariant.MERIDIAN -> {
                    val cx = W / 2f; val cy = H / 2f; val r = minWH * 0.34f
                    val ringW = (2.8.dp.toPx() * pxScale).coerceAtLeast(1.3f)
                    val thinW = (1.8.dp.toPx() * pxScale).coerceAtLeast(1f)
                    drawCircle(color = col(0).copy(alpha = 0.9f), radius = r, style = Stroke(width = ringW), center = Offset(cx, cy))
                    drawOval(color = col(1).copy(alpha = 0.55f), topLeft = Offset(cx - r * 0.55f, cy - r), size = Size(r * 1.1f, r * 2f), style = Stroke(width = thinW))
                    drawOval(color = col(2).copy(alpha = 0.55f), topLeft = Offset(cx - r, cy - r * 0.55f), size = Size(r * 2f, r * 1.1f), style = Stroke(width = thinW))
                    val star = androidx.compose.ui.graphics.Path().apply {
                        moveTo(cx, cy - r * 0.85f)
                        lineTo(cx + r * 0.16f, cy - r * 0.12f)
                        lineTo(cx + r * 0.85f, cy)
                        lineTo(cx + r * 0.16f, cy + r * 0.12f)
                        lineTo(cx, cy + r * 0.85f)
                        lineTo(cx - r * 0.16f, cy + r * 0.12f)
                        lineTo(cx - r * 0.85f, cy)
                        lineTo(cx - r * 0.16f, cy - r * 0.12f)
                        close()
                    }
                    drawPath(path = star, color = col(3).copy(alpha = 0.95f))
                    drawCircle(color = ground.second, radius = minWH * 0.045f, center = Offset(cx, cy))
                    val orbitDot = (2.3.dp.toPx() * pxScale).coerceAtLeast(1.2f)
                    for (i in 0 until 12) {
                        val a = (rnd() * 360).toFloat() * PI.toFloat() / 180f
                        drawCircle(color = col(i).copy(alpha = 0.8f), radius = orbitDot, center = Offset(cx + cos(a) * r, cy + sin(a) * r))
                    }
                }
                CoverVariant.ARCS -> {
                    val cx = 0f; val cy = H
                    val arcW = (3.6.dp.toPx() * pxScale).coerceAtLeast(1.5f)
                    for (i in 6 downTo 1) {
                        val c = col(i)
                        drawArc(
                            color = c.copy(alpha = 0.78f),
                            startAngle = 270f,
                            sweepAngle = 90f,
                            useCenter = false,
                            topLeft = Offset(cx - i * minWH / 6.5f, cy - i * minWH / 6.5f),
                            size = Size(i * minWH / 3.25f, i * minWH / 3.25f),
                            style = Stroke(width = arcW, cap = StrokeCap.Round),
                        )
                    }
                    val dotR = (1.8.dp.toPx() * pxScale).coerceAtLeast(1f)
                    for (i in 0 until 18) {
                        drawCircle(
                            color = col(i).copy(alpha = 0.45f),
                            radius = dotR,
                            center = Offset((rnd() * W).toFloat(), (rnd() * H).toFloat()),
                        )
                    }
                }
                CoverVariant.NOISE -> {
                    for (i in 0 until 150) {
                        val a = (0.25f + rnd() * 0.75f).toFloat()
                        val r = minWH * (0.006f + rnd().toFloat() * 0.015f)
                        drawCircle(
                            color = pal[(rnd() * pal.size).toInt()].copy(alpha = a),
                            radius = r.coerceAtLeast(1f),
                            center = Offset((rnd() * W).toFloat(), (rnd() * H).toFloat()),
                        )
                    }
                    val step = (minWH / 4.2f).coerceAtLeast(12f)
                    val strokeW = (1.8.dp.toPx() * pxScale).coerceAtLeast(1f)
                    for (i in 0 until 2) {
                        val c = col(i * 2 + 1)
                        var x = -H
                        while (x < W) {
                            drawLine(
                                color = c.copy(alpha = 0.34f),
                                start = Offset(x, 0f),
                                end = Offset(x + H * 0.42f, H),
                                strokeWidth = strokeW,
                            )
                            x += step
                        }
                    }
                }
                CoverVariant.SPARK -> {
                    val cx = W / 2f; val cy = H / 2f
                    val rayW = (2.6.dp.toPx() * pxScale).coerceAtLeast(1.2f)
                    val tipR = (2.8.dp.toPx() * pxScale).coerceAtLeast(1.4f)
                    for (i in 0 until 16) {
                        val a = (i / 16f) * 2f * PI.toFloat()
                        val len = minWH * (0.24f + rnd().toFloat() * 0.24f)
                        val x2 = cx + cos(a) * len; val y2 = cy + sin(a) * len
                        drawLine(color = col(i).copy(alpha = 0.78f), start = Offset(cx, cy), end = Offset(x2, y2), strokeWidth = rayW, cap = StrokeCap.Round)
                        drawCircle(color = col(i).copy(alpha = 0.92f), radius = tipR, center = Offset(x2, y2))
                    }
                    drawCircle(color = col(0), radius = minWH * 0.075f, center = Offset(cx, cy))
                    drawCircle(color = ground.second, radius = minWH * 0.032f, center = Offset(cx, cy))
                }
                CoverVariant.HORIZON -> {
                    val sunY = H * 0.58f; val sunR = minWH * 0.22f; val cx = W / 2f
                    val marginX = minWH * 0.14f
                    val lineW = (2.8.dp.toPx() * pxScale).coerceAtLeast(1.3f)
                    drawCircle(color = col(3).copy(alpha = 0.92f), radius = sunR, center = Offset(cx, sunY))
                    for (i in 0 until 3) {
                        val y = H * (0.60f + i * 0.11f)
                        drawLine(
                            color = col(i).copy(alpha = 0.78f),
                            start = Offset(marginX, y),
                            end = Offset(W - marginX, y),
                            strokeWidth = lineW,
                            cap = StrokeCap.Round,
                        )
                    }
                    val starR = (1.5.dp.toPx() * pxScale).coerceAtLeast(0.9f)
                    for (i in 0 until 24) {
                        drawCircle(
                            color = col(i).copy(alpha = 0.45f),
                            radius = starR,
                            center = Offset((rnd() * W).toFloat(), (rnd() * H * 0.58f).toFloat()),
                        )
                    }
                }
                CoverVariant.ORBIT -> {
                    val cx = W / 2f; val cy = H / 2f
                    val ringW = (1.9.dp.toPx() * pxScale).coerceAtLeast(1f)
                    val satR = (3.4.dp.toPx() * pxScale).coerceAtLeast(1.6f)
                    drawCircle(color = col(0).copy(alpha = 0.94f), radius = minWH * 0.068f, center = Offset(cx, cy))
                    for (ring in 1..3) {
                        val r = minWH * (0.16f + ring * 0.11f)
                        drawCircle(color = col(ring).copy(alpha = 0.58f), radius = r, style = Stroke(width = ringW), center = Offset(cx, cy))
                        val nDots = 3 + ring * 2
                        for (k in 0 until nDots) {
                            val a = (k.toFloat() / nDots) * 2f * PI.toFloat() + ring * 0.7f
                            drawCircle(color = col(ring + k).copy(alpha = 0.95f), radius = satR, center = Offset(cx + cos(a) * r, cy + sin(a) * r))
                        }
                    }
                }
            }

            // Subtle vinyl-sleeve top-left specular sheen & soft bottom vignette
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color.White.copy(alpha = 0.07f), Color.Transparent),
                    start = Offset.Zero,
                    end = Offset(W * 0.65f, H * 0.65f),
                ),
            )
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, ground.second.copy(alpha = 0.32f)),
                    startY = H * 0.65f,
                    endY = H,
                ),
            )
        }

        if (showStrip) {
            // Smooth floating metadata scrim so artwork breathes underneath
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                ground.second.copy(alpha = 0.72f),
                                ground.second.copy(alpha = 0.94f),
                            ),
                        ),
                    )
                    .padding(start = 16.dp, end = 16.dp, top = 26.dp, bottom = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(28.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(1.5.dp))
                        .background(primaryAccent.copy(alpha = 0.92f)),
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        (title.trim().firstOrNull()?.uppercase() ?: "A").toString(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = textColor,
                    )
                    val cleanExt = ext.replace(".", "").trim().uppercase().ifBlank { "AUDIO" }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = primaryAccent.copy(alpha = 0.16f),
                    ) {
                        Text(
                            cleanExt,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = primaryAccent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Text(
                        Format.bytes(sizeBytes),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = textColor.copy(alpha = 0.72f),
                    )
                }
            }
        }
    }
}

/** Convenience: load seed for a track and show its procedural cover. */
@Composable
fun TrackProceduralCover(
    track: TrackEntity,
    modifier: Modifier = Modifier,
    showStrip: Boolean = true,
) {
    val context = LocalContext.current
    val seed by produceState(initialValue = 0, track.uri, track.sizeBytes) {
        value = CoverArtGenerator.seedForTrack(context, track)
    }
    val formatLabel = MediaFormatHelper.displayAudioFormatLabel(track.mimeType, track.displayName)
    if (seed == 0) {
        // Seed 0 is valid but rare; fall back to instant preview seed to avoid flicker
        ProceduralCoverArt(
            seed = CoverArtGenerator.seedForPreview(track.title, track.sizeBytes),
            title = track.title,
            ext = formatLabel,
            sizeBytes = track.sizeBytes,
            modifier = modifier,
            showStrip = showStrip,
        )
    } else {
        ProceduralCoverArt(
            seed = seed,
            title = track.title,
            ext = formatLabel,
            sizeBytes = track.sizeBytes,
            modifier = modifier,
            showStrip = showStrip,
        )
    }
}
