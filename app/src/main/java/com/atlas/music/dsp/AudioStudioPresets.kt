package com.atlas.music.dsp

import com.atlas.music.util.EqCurves

/** Parametric preset curves converting classic tonal signatures into authentic biquads. */
object AudioStudioPresets {

    val PRESET_NAMES = listOf(
        "Flat",
        "Harman Warm",
        "V-Shape Clarity",
        "Vocal Focus",
        "Bass Boost",
        "Acoustic",
        "Rock",
        "Jazz",
        "Electronic",
        "Night",
    )

    fun bandsFor(name: String): List<ParametricBand> = when (name) {
        "Flat" -> StudioPresetConfig.defaultParametricBands()
        "Harman Warm" -> listOf(
            ParametricBand("hw1", true, ParametricFilterType.LOW_SHELF, 95f, 3.2f, 0.71f),
            ParametricBand("hw2", true, ParametricFilterType.PEAK, 240f, -1.2f, 1.1f),
            ParametricBand("hw3", true, ParametricFilterType.PEAK, 1500f, 0.6f, 1.0f),
            ParametricBand("hw4", true, ParametricFilterType.PEAK, 3200f, 1.8f, 1.4f),
            ParametricBand("hw5", true, ParametricFilterType.HIGH_SHELF, 9000f, -0.8f, 0.71f),
        )
        "V-Shape Clarity" -> listOf(
            ParametricBand("vs1", true, ParametricFilterType.LOW_SHELF, 85f, 4.5f, 0.71f),
            ParametricBand("vs2", true, ParametricFilterType.PEAK, 450f, -2.0f, 1.0f),
            ParametricBand("vs3", true, ParametricFilterType.PEAK, 3400f, 2.8f, 1.3f),
            ParametricBand("vs4", true, ParametricFilterType.HIGH_SHELF, 9500f, 3.5f, 0.71f),
        )
        "Vocal Focus" -> listOf(
            ParametricBand("vf1", true, ParametricFilterType.LOW_SHELF, 110f, -2.2f, 0.71f),
            ParametricBand("vf2", true, ParametricFilterType.PEAK, 1200f, 2.2f, 1.1f),
            ParametricBand("vf3", true, ParametricFilterType.PEAK, 2800f, 3.6f, 1.3f),
            ParametricBand("vf4", true, ParametricFilterType.HIGH_SHELF, 10000f, 0.8f, 0.71f),
        )
        "Bass Boost" -> listOf(
            ParametricBand("bb1", true, ParametricFilterType.LOW_SHELF, 80f, 5.8f, 0.71f),
            ParametricBand("bb2", true, ParametricFilterType.PEAK, 140f, 2.4f, 1.2f),
            ParametricBand("bb3", true, ParametricFilterType.PEAK, 320f, -1.0f, 1.1f),
            ParametricBand("bb4", true, ParametricFilterType.PEAK, 3000f, 0.8f, 1.2f),
            ParametricBand("bb5", true, ParametricFilterType.HIGH_SHELF, 11000f, 0.6f, 0.71f),
        )
        "Night" -> listOf(
            ParametricBand("nt1", true, ParametricFilterType.LOW_SHELF, 100f, 4.0f, 0.71f),
            ParametricBand("nt2", true, ParametricFilterType.PEAK, 1800f, -3.5f, 0.9f),
            ParametricBand("nt3", true, ParametricFilterType.HIGH_SHELF, 6500f, -2.8f, 0.71f),
        )
        else -> {
            val legacy = EqCurves.gainsFor(name)
            if (legacy.isEmpty()) {
                StudioPresetConfig.defaultParametricBands()
            } else {
                val freqs = listOf(60f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
                freqs.mapIndexed { idx, hz ->
                    ParametricBand(
                        id = "pre_${name.lowercase()}_$idx",
                        enabled = true,
                        type = when (idx) {
                            0 -> ParametricFilterType.LOW_SHELF
                            freqs.lastIndex -> ParametricFilterType.HIGH_SHELF
                            else -> ParametricFilterType.PEAK
                        },
                        frequencyHz = hz,
                        gainDb = (legacy.getOrElse(idx) { 0 } / 100f).coerceIn(-12f, 12f),
                        q = if (idx == 0 || idx == freqs.lastIndex) 0.71f else 1.41f,
                    )
                }
            }
        }
    }

    fun matchingName(bands: List<ParametricBand>): String {
        if (bands.isEmpty() || bands.all { !it.enabled || kotlin.math.abs(it.gainDb) < 0.05f }) return "Flat"
        return PRESET_NAMES.drop(1).firstOrNull { preset ->
            val ref = bandsFor(preset)
            ref.size == bands.size && ref.zip(bands).all { (a, b) ->
                a.type == b.type &&
                    kotlin.math.abs(a.frequencyHz - b.frequencyHz) < 2f &&
                    kotlin.math.abs(a.gainDb - b.gainDb) < 0.1f
            }
        } ?: "Custom"
    }
}
