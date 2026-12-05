package com.atlas.music.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class SpectralSuggestion(
    val diagnosis: String,
    val suggestedBands: List<ParametricBand>,
)

/**
 * Pure Kotlin 512-point Hann-windowed Cooley-Tukey Radix-2 FFT analyzer
 * producing 32 log-spaced display bars [0..1] and perceptual spectral-tilt
 * EQ suggestions directly from live audio samples without needing RECORD_AUDIO.
 */
object SpectrumFft {

    const val FFT_SIZE = 512
    const val BAR_COUNT = 32

    private val hannWindow = DoubleArray(FFT_SIZE) { i ->
        0.5 * (1.0 - cos(2.0 * PI * i / (FFT_SIZE - 1)))
    }

    /** Compute 32 normalized display bars (0f..1f) from [samples] (length >= [FFT_SIZE]). */
    fun computeBars(samples: FloatArray, sampleRate: Int): FloatArray {
        val mag = computeMagnitudeDb(samples)
        val sr = sampleRate.coerceAtLeast(8000).toDouble()
        val half = FFT_SIZE / 2
        val bars = FloatArray(BAR_COUNT)

        for (b in 0 until BAR_COUNT) {
            val fLow = 28.0 * (18_000.0 / 28.0).pow(b.toDouble() / BAR_COUNT)
            val fHigh = 28.0 * (18_000.0 / 28.0).pow((b + 1).toDouble() / BAR_COUNT)
            val binLow = (fLow * FFT_SIZE / sr).toInt().coerceIn(1, half - 1)
            val binHigh = (fHigh * FFT_SIZE / sr).toInt().coerceIn(binLow, half - 1)
            var peakDb = -80f
            for (k in binLow..binHigh) {
                if (mag[k] > peakDb) peakDb = mag[k]
            }
            // Map -72 dBFS .. -4 dBFS onto 0..1
            bars[b] = ((peakDb + 72f) / 68f).coerceIn(0f, 1f)
        }
        return bars
    }

    /** Return half-spectrum magnitudes in dBFS (length = FFT_SIZE / 2). */
    fun computeMagnitudeDb(samples: FloatArray): FloatArray {
        val re = DoubleArray(FFT_SIZE)
        val im = DoubleArray(FFT_SIZE)
        val count = minOf(samples.size, FFT_SIZE)
        for (i in 0 until count) {
            re[i] = samples[i] * hannWindow[i]
        }

        // Bit-reversal permutation
        var j = 0
        for (i in 1 until FFT_SIZE) {
            var bit = FFT_SIZE shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }

        // Cooley-Tukey butterfly stages
        var len = 2
        while (len <= FFT_SIZE) {
            val half = len shr 1
            val ang = -2.0 * PI / len
            val wStepRe = cos(ang)
            val wStepIm = sin(ang)
            var start = 0
            while (start < FFT_SIZE) {
                var wRe = 1.0
                var wIm = 0.0
                for (k in 0 until half) {
                    val uRe = re[start + k]
                    val uIm = im[start + k]
                    val tIdx = start + k + half
                    val vRe = re[tIdx] * wRe - im[tIdx] * wIm
                    val vIm = re[tIdx] * wIm + im[tIdx] * wRe
                    re[start + k] = uRe + vRe
                    im[start + k] = uIm + vIm
                    re[tIdx] = uRe - vRe
                    im[tIdx] = uIm - vIm
                    val nextRe = wRe * wStepRe - wIm * wStepIm
                    wIm = wRe * wStepIm + wIm * wStepRe
                    wRe = nextRe
                }
                start += len
            }
            len = len shl 1
        }

        val scale = 2.0 / (FFT_SIZE * 0.5)
        return FloatArray(FFT_SIZE / 2) { k ->
            val mag = sqrt(re[k] * re[k] + im[k] * im[k]) * scale
            (20.0 * log10(mag.coerceAtLeast(1e-6))).toFloat()
        }
    }

    /**
     * Analyze 32 perceptual bars averaged over active playback and derive gentle,
     * musical parametric corrections toward a balanced -3 dB/oct listening curve.
     */
    fun suggestCorrectiveEq(avgBars: FloatArray): SpectralSuggestion {
        if (avgBars.size < BAR_COUNT || avgBars.maxOrNull() ?: 0f < 0.08f) {
            return SpectralSuggestion(
                diagnosis = "Play audio for a moment so the analyzer can sample the mix.",
                suggestedBands = emptyList(),
            )
        }
        // Group 32 log bars into 6 perceptual frequency zones
        val sub = avgBars.slice(0..4).average().toFloat()
        val bass = avgBars.slice(5..9).average().toFloat()
        val lowMid = avgBars.slice(10..15).average().toFloat()
        val mid = avgBars.slice(16..20).average().toFloat()
        val presence = avgBars.slice(21..25).average().toFloat()
        val brilliance = avgBars.slice(26..31).average().toFloat()

        val overall = (sub + bass + lowMid + mid + presence + brilliance) / 6f
        val bands = mutableListOf<ParametricBand>()
        val notes = mutableListOf<String>()

        if (sub < overall - 0.08f) {
            bands += ParametricBand("spec_sub", true, ParametricFilterType.LOW_SHELF, 70f, 2.8f, 0.71f)
            notes += "light sub-bass (+2.8 dB shelf)"
        }
        if (lowMid > mid + 0.09f) {
            val cut = (-((lowMid - mid) * 14f)).coerceIn(-4.0f, -1.5f)
            bands += ParametricBand("spec_mud", true, ParametricFilterType.PEAK, 240f, cut, 1.4f)
            notes += "boxy 240 Hz mud (${"%.1f".format(cut)} dB)"
        }
        if (presence < mid - 0.07f) {
            val lift = (((mid - presence) * 12f)).coerceIn(1.5f, 3.8f)
            bands += ParametricBand("spec_pres", true, ParametricFilterType.PEAK, 3200f, lift, 1.3f)
            notes += "recessed 3.2 kHz vocals (+${"%.1f".format(lift)} dB)"
        }
        if (brilliance < mid - 0.12f) {
            bands += ParametricBand("spec_air", true, ParametricFilterType.HIGH_SHELF, 10500f, 2.6f, 0.71f)
            notes += "rolled-off top air (+2.6 dB)"
        }
        if (presence > mid + 0.11f) {
            bands += ParametricBand("spec_harsh", true, ParametricFilterType.PEAK, 4500f, -2.5f, 1.8f)
            notes += "sharp 4.5 kHz glare (-2.5 dB)"
        }

        if (bands.isEmpty()) {
            return SpectralSuggestion(
                diagnosis = "Spectrum already sits near a balanced listening tilt — applied subtle audiophile air & warmth.",
                suggestedBands = listOf(
                    ParametricBand("spec_warm", true, ParametricFilterType.LOW_SHELF, 85f, 1.5f, 0.71f),
                    ParametricBand("spec_air", true, ParametricFilterType.HIGH_SHELF, 11000f, 1.5f, 0.71f),
                ),
            )
        }
        return SpectralSuggestion(
            diagnosis = "Detected ${notes.joinToString(", ")}.",
            suggestedBands = bands,
        )
    }
}
