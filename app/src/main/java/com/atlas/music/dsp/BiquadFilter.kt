package com.atlas.music.dsp

import com.atlas.music.util.AudioDspMath
import com.atlas.music.util.HeadphoneProfiles
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Stereo DF2T (Direct Form II Transposed) Biquad IIR filter computed from
 * Robert Bristow-Johnson's Audio EQ Cookbook in Double precision, paired with
 * analytical transfer-function evaluation `H(e^{jω})` for plotting.
 */
data class BiquadCoefficients(
    val b0: Double,
    val b1: Double,
    val b2: Double,
    val a1: Double,
    val a2: Double,
) {
    /** Magnitude response in dB at [freqHz] for [sampleRate]. */
    fun magnitudeDb(freqHz: Double, sampleRate: Int): Double {
        val omega = 2.0 * PI * freqHz / sampleRate.toDouble()
        val cos1 = cos(omega)
        val sin1 = sin(omega)
        val cos2 = cos(2.0 * omega)
        val sin2 = sin(2.0 * omega)

        val numRe = b0 + b1 * cos1 + b2 * cos2
        val numIm = -(b1 * sin1 + b2 * sin2)
        val denRe = 1.0 + a1 * cos1 + a2 * cos2
        val denIm = -(a1 * sin1 + a2 * sin2)

        val numMag2 = numRe * numRe + numIm * numIm
        val denMag2 = (denRe * denRe + denIm * denIm).coerceAtLeast(1e-24)
        val ratio = sqrt((numMag2 / denMag2).coerceAtLeast(1e-12))
        return 20.0 * kotlin.math.log10(ratio)
    }

    companion object {
        val BYPASS = BiquadCoefficients(1.0, 0.0, 0.0, 0.0, 0.0)

        fun compute(
            type: ParametricFilterType,
            freqHz: Float,
            gainDb: Float,
            q: Float,
            sampleRate: Int,
        ): BiquadCoefficients {
            val sr = sampleRate.coerceAtLeast(8000).toDouble()
            val fc = freqHz.toDouble().coerceIn(15.0, sr * 0.47)
            val safeQ = q.toDouble().coerceIn(0.2, 16.0)
            val w0 = 2.0 * PI * fc / sr
            val cosW = cos(w0)
            val sinW = sin(w0)
            val alpha = sinW / (2.0 * safeQ)
            val a = 10.0.pow(gainDb.toDouble() / 40.0)

            var b0: Double; var b1: Double; var b2: Double
            var a0: Double; var a1: Double; var a2: Double

            when (type) {
                ParametricFilterType.PEAK -> {
                    if (abs(gainDb) < 0.01f) return BYPASS
                    b0 = 1.0 + alpha * a
                    b1 = -2.0 * cosW
                    b2 = 1.0 - alpha * a
                    a0 = 1.0 + alpha / a
                    a1 = -2.0 * cosW
                    a2 = 1.0 - alpha / a
                }
                ParametricFilterType.LOW_SHELF -> {
                    if (abs(gainDb) < 0.01f) return BYPASS
                    val beta = sqrt(a) / safeQ
                    b0 = a * ((a + 1.0) - (a - 1.0) * cosW + beta * sinW)
                    b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW)
                    b2 = a * ((a + 1.0) - (a - 1.0) * cosW - beta * sinW)
                    a0 = (a + 1.0) + (a - 1.0) * cosW + beta * sinW
                    a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW)
                    a2 = (a + 1.0) + (a - 1.0) * cosW - beta * sinW
                }
                ParametricFilterType.HIGH_SHELF -> {
                    if (abs(gainDb) < 0.01f) return BYPASS
                    val beta = sqrt(a) / safeQ
                    b0 = a * ((a + 1.0) + (a - 1.0) * cosW + beta * sinW)
                    b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW)
                    b2 = a * ((a + 1.0) + (a - 1.0) * cosW - beta * sinW)
                    a0 = (a + 1.0) - (a - 1.0) * cosW + beta * sinW
                    a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW)
                    a2 = (a + 1.0) - (a - 1.0) * cosW - beta * sinW
                }
                ParametricFilterType.LOW_PASS -> {
                    b0 = (1.0 - cosW) / 2.0
                    b1 = 1.0 - cosW
                    b2 = (1.0 - cosW) / 2.0
                    a0 = 1.0 + alpha
                    a1 = -2.0 * cosW
                    a2 = 1.0 - alpha
                }
                ParametricFilterType.HIGH_PASS -> {
                    b0 = (1.0 + cosW) / 2.0
                    b1 = -(1.0 + cosW)
                    b2 = (1.0 + cosW) / 2.0
                    a0 = 1.0 + alpha
                    a1 = -2.0 * cosW
                    a2 = 1.0 - alpha
                }
                ParametricFilterType.BAND_PASS -> {
                    b0 = alpha
                    b1 = 0.0
                    b2 = -alpha
                    a0 = 1.0 + alpha
                    a1 = -2.0 * cosW
                    a2 = 1.0 - alpha
                }
                ParametricFilterType.NOTCH -> {
                    b0 = 1.0
                    b1 = -2.0 * cosW
                    b2 = 1.0
                    a0 = 1.0 + alpha
                    a1 = -2.0 * cosW
                    a2 = 1.0 - alpha
                }
            }
            if (abs(a0) < 1e-12) return BYPASS
            return BiquadCoefficients(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
        }
    }
}

/** Stereo DF2T Biquad instance maintaining independent left/right delay registers. */
class StereoBiquad(var coeffs: BiquadCoefficients) {
    private var z1L = 0.0
    private var z2L = 0.0
    private var z1R = 0.0
    private var z2R = 0.0

    fun reset() {
        z1L = 0.0; z2L = 0.0; z1R = 0.0; z2R = 0.0
    }

    fun processLeft(x: Double): Double {
        val c = coeffs
        val y = c.b0 * x + z1L
        z1L = c.b1 * x - c.a1 * y + z2L
        z2L = c.b2 * x - c.a2 * y
        return y
    }

    fun processRight(x: Double): Double {
        val c = coeffs
        val y = c.b0 * x + z1R
        z1R = c.b1 * x - c.a1 * y + z2R
        z2R = c.b2 * x - c.a2 * y
        return y
    }
}

/**
 * Evaluates full continuous parametric + AutoEQ + SoundCheck + SubBass EQ filter stacks
 * and computes exact peak headroom across the audible spectrum.
 */
object ParametricEqMath {

    /** Logarithmically spaced evaluation frequencies (20 Hz .. 20 kHz, 64 points) for accurate curves & headroom. */
    val GRAPH_FREQUENCIES_HZ: List<Float> = List(64) { i ->
        val t = i / 63.0
        (20.0 * 1000.0.pow(t)).toFloat()
    }

    /** Build complete active biquad specs combining headphone profile, parametric bands, Sound Check, & bass boost. */
    fun buildFilterStack(config: StudioPresetConfig): List<ParametricBand> {
        val out = mutableListOf<ParametricBand>()

        // 1. AutoEQ / Custom Headphone Calibration curve
        val customHp = config.customHeadphone
        if (customHp != null) {
            out += customHp.bands.filter { it.enabled && shouldApply(it) }
        } else if (config.headphoneProfileId.isNotBlank()) {
            HeadphoneProfiles.byId(config.headphoneProfileId)?.let { hp ->
                HeadphoneProfiles.ISO_FREQUENCIES_HZ.forEachIndexed { idx, hz ->
                    val g = hp.gainsDb10.getOrElse(idx) { 0f }
                    if (abs(g) >= 0.05f) {
                        out += ParametricBand(
                            id = "autoeq_$idx",
                            enabled = true,
                            type = ParametricFilterType.PEAK,
                            frequencyHz = hz.toFloat(),
                            gainDb = g,
                            q = 1.41f,
                        )
                    }
                }
            }
        }

        // 2. Sound Check XY pad (Warmth / Brightness shelf + Punch low-mid / presence peaks)
        if (abs(config.soundCheckWarmth) >= 0.02f) {
            out += ParametricBand(
                id = "sc_warm_ls",
                enabled = true,
                type = ParametricFilterType.LOW_SHELF,
                frequencyHz = 180f,
                gainDb = config.soundCheckWarmth * 2.8f,
                q = 0.71f,
            )
            out += ParametricBand(
                id = "sc_warm_hs",
                enabled = true,
                type = ParametricFilterType.HIGH_SHELF,
                frequencyHz = 4500f,
                gainDb = -config.soundCheckWarmth * 3.4f,
                q = 0.71f,
            )
        }
        if (abs(config.soundCheckPunch) >= 0.02f) {
            out += ParametricBand(
                id = "sc_punch_sub",
                enabled = true,
                type = ParametricFilterType.PEAK,
                frequencyHz = 65f,
                gainDb = config.soundCheckPunch * 3.6f,
                q = 0.9f,
            )
            out += ParametricBand(
                id = "sc_punch_att",
                enabled = true,
                type = ParametricFilterType.PEAK,
                frequencyHz = 3200f,
                gainDb = config.soundCheckPunch * 2.2f,
                q = 1.2f,
            )
        }

        // 3. Dedicated Sub-Bass shelf boost
        if (config.bassBoostEnabled && config.bassBoostStrength > 0) {
            out += ParametricBand(
                id = "sub_bass",
                enabled = true,
                type = ParametricFilterType.LOW_SHELF,
                frequencyHz = 95f,
                gainDb = (config.bassBoostStrength / 100f) * 6.5f,
                q = 0.71f,
            )
        }

        // 4. User parametric EQ bands
        config.parametricBands.forEach { band ->
            if (band.enabled && shouldApply(band)) out += band.sanitized
        }
        return out
    }

    private fun shouldApply(band: ParametricBand): Boolean = when (band.type) {
        ParametricFilterType.PEAK,
        ParametricFilterType.LOW_SHELF,
        ParametricFilterType.HIGH_SHELF,
        -> abs(band.gainDb) >= 0.05f
        else -> true
    }

    data class EvaluatedCurve(
        val frequenciesHz: List<Float>,
        val totalDb: List<Float>,
        val headphoneOnlyDb: List<Float>,
        val peakBoostDb: Float,
        val autoHeadroomCutDb: Float,
        val effectivePreampDb: Float,
    )

    fun evaluateCurve(
        config: StudioPresetConfig,
        sampleRate: Int = 48000,
    ): EvaluatedCurve {
        val totalStack = buildFilterStack(config).map {
            BiquadCoefficients.compute(it.type, it.frequencyHz, it.gainDb, it.q, sampleRate)
        }
        val hpOnlyStack = buildFilterStack(
            config.copy(
                parametricBands = emptyList(),
                soundCheckWarmth = 0f,
                soundCheckPunch = 0f,
                bassBoostEnabled = false,
            )
        ).map { BiquadCoefficients.compute(it.type, it.frequencyHz, it.gainDb, it.q, sampleRate) }

        val totalDb = GRAPH_FREQUENCIES_HZ.map { f ->
            totalStack.sumOf { c -> c.magnitudeDb(f.toDouble(), sampleRate) }
                .toFloat()
                .coerceIn(-24f, 24f)
        }
        val hpDb = GRAPH_FREQUENCIES_HZ.map { f ->
            hpOnlyStack.sumOf { c -> c.magnitudeDb(f.toDouble(), sampleRate) }
                .toFloat()
                .coerceIn(-24f, 24f)
        }

        val customHpPreamp = config.customHeadphone?.preampDb ?: 0f
        val peakBoost = (totalDb.maxOrNull() ?: 0f).coerceAtLeast(0f)
        val cut = if (config.autoHeadroomEnabled) max(peakBoost, -customHpPreamp.coerceAtMost(0f)) else 0f
        val basePreamp = if (abs(config.preampDb) >= 0.05f) config.preampDb else customHpPreamp
        val effPreamp = (basePreamp - cut).coerceIn(-18f, AudioDspMath.MAX_PREAMP_DB)

        return EvaluatedCurve(
            frequenciesHz = GRAPH_FREQUENCIES_HZ,
            totalDb = totalDb,
            headphoneOnlyDb = hpDb,
            peakBoostDb = peakBoost,
            autoHeadroomCutDb = cut,
            effectivePreampDb = effPreamp,
        )
    }

    /** Linear log-axis position [0..1] for [freqHz] across 20 Hz .. 20 kHz. */
    fun freqToNormalizedX(freqHz: Float): Float {
        val f = freqHz.coerceIn(20f, 20_000f)
        return (ln(f / 20.0) / ln(1000.0)).toFloat().coerceIn(0f, 1f)
    }

    fun normalizedXToFreq(normX: Float): Float {
        val x = normX.coerceIn(0f, 1f)
        return (20.0 * 1000.0.pow(x.toDouble())).toFloat().coerceIn(20f, 20_000f)
    }
}
