package com.atlas.music.dsp

import com.atlas.music.util.OutputDevice
import com.atlas.music.util.OutputKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class SoundStudioAdvancedTest {

    @Test fun biquadPeakShelfAndNotchResponsesMatchTargets() {
        val peak = BiquadCoefficients.compute(ParametricFilterType.PEAK, 1000f, 6.0f, 1.41f, 48000)
        assertEquals(6.0, peak.magnitudeDb(1000.0, 48000), 0.15)
        assertTrue(abs(peak.magnitudeDb(60.0, 48000)) < 0.25)

        val lowShelf = BiquadCoefficients.compute(ParametricFilterType.LOW_SHELF, 100f, 4.5f, 0.71f, 48000)
        assertTrue(lowShelf.magnitudeDb(30.0, 48000) > 4.0)
        assertTrue(abs(lowShelf.magnitudeDb(4000.0, 48000)) < 0.2)

        val notch = BiquadCoefficients.compute(ParametricFilterType.NOTCH, 2500f, 0f, 4.0f, 48000)
        assertTrue(notch.magnitudeDb(2500.0, 48000) < -25.0)
        assertTrue(abs(notch.magnitudeDb(250.0, 48000)) < 0.2)

        val lowPass = BiquadCoefficients.compute(ParametricFilterType.LOW_PASS, 2000f, 0f, 0.707f, 48000)
        assertEquals(-3.0, lowPass.magnitudeDb(2000.0, 48000), 0.35)
        assertTrue(lowPass.magnitudeDb(12000.0, 48000) < -20.0)
    }

    @Test fun autoHeadroomPreventsClippingAcrossUnlimitedBands() {
        val cfg = StudioPresetConfig(
            autoHeadroomEnabled = true,
            preampDb = 0f,
            parametricBands = listOf(
                ParametricBand("b1", true, ParametricFilterType.PEAK, 120f, 7.5f, 1.2f),
                ParametricBand("b2", true, ParametricFilterType.PEAK, 3200f, 4.0f, 1.4f),
            ),
        )
        val eval = ParametricEqMath.evaluateCurve(cfg, 48000)
        assertTrue("Expected positive peak boost", eval.peakBoostDb >= 7.0f)
        assertTrue("Auto-headroom must attenuate preemptively", eval.effectivePreampDb <= -7.0f)

        val f = 1234f
        val x = ParametricEqMath.freqToNormalizedX(f)
        assertEquals(f, ParametricEqMath.normalizedXToFreq(x), 3f)
    }

    @Test fun autoEqParserImportsParametricWaveletAndExportsEqualizerApo() {
        val apoText = """
            # Sample AutoEQ profile
            Preamp: -5.4 dB
            Filter 1: ON LSC Fc 105 Hz Gain 4.5 dB Q 0.70
            Filter 2: ON PK Fc 250 Hz Gain -2.1 dB Q 1.40
            Filter 3: OFF HSC Fc 10000 Hz Gain 2.0 dB Q 0.71
            Filter 4: ON NO Fc 7200 Hz Q 6.0
        """.trimIndent()

        val parsed = AutoEqParser.parseImport(apoText, suggestedName = "HD 650 Harman")
        assertTrue(parsed is AutoEqParser.ImportResult.Headphone)
        val hp = (parsed as AutoEqParser.ImportResult.Headphone).profile
        assertEquals("HD 650 Harman", hp.name)
        assertEquals(-5.4f, hp.preampDb, 0.05f)
        assertEquals(4, hp.bands.size)
        assertEquals(ParametricFilterType.LOW_SHELF, hp.bands[0].type)
        assertFalse(hp.bands[2].enabled)
        assertEquals(ParametricFilterType.NOTCH, hp.bands[3].type)

        val waveletText = "GraphicEQ: 20 -2.0; 63 3.2; 125 2.0; 250 -1.5; 500 0.0; 1000 0.5; 2000 2.1; 4000 3.0; 8000 -1.0; 16000 1.2"
        val wavelet = AutoEqParser.parseImport(waveletText, suggestedName = "Wavelet Curve")
        assertTrue(wavelet is AutoEqParser.ImportResult.Headphone)
        assertEquals(10, (wavelet as AutoEqParser.ImportResult.Headphone).profile.bands.size)

        val exported = AutoEqParser.exportToEqualizerApo(
            StudioPresetConfig(profileName = "ExportTest", parametricBands = hp.bands.take(2)),
        )
        assertTrue(exported.contains("Preamp:"))
        assertTrue(exported.contains("LSC Fc 105 Hz"))
    }

    @Test fun studioCodecAndOutputProfileKeysRoundTripCleanly() {
        val cfg = StudioPresetConfig(
            profileName = "Late Night Cans",
            headphoneProfileId = "hd650",
            crossfeedEnabled = true,
            crossfeedStrength = 48,
            loudnessEnabled = true,
            targetLufs = -16f,
            limiterEnabled = true,
            limiterCeilingDb = -0.8f,
            chainOrder = listOf(
                DspStage.PARAMETRIC_EQ,
                DspStage.LOUDNESS_NORM,
                DspStage.CROSSFEED,
                DspStage.SOUNDSTAGE_BALANCE,
                DspStage.TRUE_PEAK_LIMITER,
            ),
            parametricBands = listOf(
                ParametricBand("p_custom", true, ParametricFilterType.NOTCH, 6400f, 0f, 5.5f),
            ),
        )
        val encoded = StudioConfigCodec.encodeConfig(cfg)
        val decoded = StudioConfigCodec.decodeConfig(encoded)
        assertNotNull(decoded)
        assertEquals(cfg.profileName, decoded!!.profileName)
        assertEquals(cfg.crossfeedEnabled, decoded.crossfeedEnabled)
        assertEquals(cfg.crossfeedStrength, decoded.crossfeedStrength)
        assertEquals(cfg.targetLufs, decoded.targetLufs, 0.01f)
        assertEquals(cfg.chainOrder, decoded.chainOrder)
        assertEquals(1, decoded.parametricBands.size)
        assertEquals(ParametricFilterType.NOTCH, decoded.parametricBands.first().type)

        val btKey = OutputProfileKeys.forDevice(OutputDevice(1, 8, OutputKind.BLUETOOTH, "Sony WH-1000XM5"))
        val mapEncoded = StudioConfigCodec.encodeDeviceMap(mapOf(btKey.key to cfg))
        val mapDecoded = StudioConfigCodec.decodeDeviceMap(mapEncoded)
        assertTrue(mapDecoded.containsKey("bt_sony_wh_1000xm5"))
        assertEquals("Late Night Cans", mapDecoded["bt_sony_wh_1000xm5"]?.profileName)
    }

    @Test fun spectrumFftDetectsPeakBinAndSuggestsEqForSkewedMix() {
        val sr = 48000
        val samples = FloatArray(SpectrumFft.FFT_SIZE) { n ->
            (0.6 * sin(2.0 * PI * 1000.0 * n / sr)).toFloat()
        }
        val bars = SpectrumFft.computeBars(samples, sr)
        assertEquals(SpectrumFft.BAR_COUNT, bars.size)
        val peakBarIdx = bars.indices.maxByOrNull { bars[it] } ?: -1
        // 1000 Hz falls right inside the midrange bars (roughly bars 16..20 across 28 Hz..18 kHz)
        assertTrue("Expected 1 kHz bin near middle bars, got idx=$peakBarIdx", peakBarIdx in 15..20)
        assertTrue(bars[peakBarIdx] > 0.7f)

        // Muddy/recessed spectrum triggers actionable suggestions
        val muddy = FloatArray(SpectrumFft.BAR_COUNT) { i ->
            when (i) {
                in 0..4 -> 0.12f   // weak sub
                in 10..15 -> 0.78f // heavy 240 Hz mud
                in 16..20 -> 0.55f
                in 21..25 -> 0.25f // recessed presence
                else -> 0.20f      // dull air
            }
        }
        val suggestion = SpectrumFft.suggestCorrectiveEq(muddy)
        assertTrue(suggestion.suggestedBands.size >= 3)
        assertTrue(suggestion.suggestedBands.any { it.frequencyHz in 200f..300f && it.gainDb < 0f })
        assertTrue(suggestion.suggestedBands.any { it.frequencyHz > 2500f && it.gainDb > 0f })
    }

    @Test fun truePeakLimiterAndCrossfeedPreserveSafetyAndStability() {
        val limiter = TruePeakLimiterProcessor(48000)
        val out = DoubleArray(2)
        // Drive 1.8x full-scale impulse burst through limiter at -1.0 dBTP ceiling (~0.891)
        val ceilingLin = Math.pow(10.0, -1.0 / 20.0)
        repeat(120) {
            limiter.process(1.8, -1.8, -1.0f, out)
            assertTrue("Left exceeded ceiling: ${out[0]}", abs(out[0]) <= ceilingLin + 1e-6)
            assertTrue("Right exceeded ceiling: ${out[1]}", abs(out[1]) <= ceilingLin + 1e-6)
        }
        assertTrue("Expected negative gain reduction in dB", limiter.lastGainReductionDb < -1.0f)

        val crossfeed = HeadphoneCrossfeedProcessor(48000)
        repeat(60) {
            crossfeed.process(0.8, 0.0, 50, out)
        }
        // Contralateral channel should receive smooth delayed LPF signal without NaN/clipping
        assertTrue(out[1] > 0.01 && out[1] < out[0])
        assertTrue(out[0].isFinite() && out[1].isFinite())
    }
}
