package com.atlas.music.ui.theme

import com.atlas.music.util.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomThemeTest {

    @Test fun parseAndFormatHexValidatesStrictSixDigits() {
        assertEquals(0xFFE5A83DL, ThemeColorMath.parseHex("#e5a83d"))
        assertEquals(0xFF0B0D12L, ThemeColorMath.parseHex("0b0d12"))
        assertEquals("#E5A83D", ThemeColorMath.formatHex(0xFFE5A83DL))
        assertNull(ThemeColorMath.parseHex("#ZZZZZZ"))
        assertNull(ThemeColorMath.parseHex("12345"))
        assertNull(ThemeColorMath.parseHex(""))
    }

    @Test fun hslRoundTripAndContrastGuaranteeWork() {
        val sample = 0xFFE5A83DL
        val (h, s, l) = ThemeColorMath.argbToHsl(sample)
        val roundTrip = ThemeColorMath.hslToArgb(h, s, l)
        assertEquals(0xFFE5A83DL and 0xFFFFFFL, roundTrip and 0xFFFFFFL)

        // Low-contrast charcoal text on near-black background gets fixed to >= 4.5:1
        val darkBg = 0xFF0B0D12L
        val fixedText = ThemeColorMath.ensureContrast(0xFF1A1A22L, darkBg, minRatio = 4.5)
        assertTrue(ThemeColorMath.contrastRatio(fixedText, darkBg) >= 4.5)

        // Harmonious generator produces accessible themes in both dark and light modes
        val darkGen = ThemeColorMath.generateHarmonious(seedHue = 215f, isLight = false, name = "Cobalt")
        assertTrue(ThemeColorMath.contrastRatio(darkGen.textArgb, darkGen.backgroundArgb) >= 4.5)
        assertTrue(ThemeColorMath.contrastRatio(darkGen.accentArgb, darkGen.backgroundArgb) >= 4.5)

        val lightGen = ThemeColorMath.generateHarmonious(seedHue = 140f, isLight = true, name = "Sage")
        assertTrue(ThemeColorMath.contrastRatio(lightGen.textArgb, lightGen.backgroundArgb) >= 4.5)
        assertTrue(ThemeColorMath.contrastRatio(lightGen.accentArgb, lightGen.backgroundArgb) >= 4.5)
    }

    @Test fun codecRoundTripsAndRejectsMalformedOrOversizedPayloads() {
        val starter = BuiltinThemePalettes.starterConfig(ThemeMode.NORD, keepId = "nord-remix")
        val encoded = CustomThemeCodec.encodeTheme(starter)
        val decoded = CustomThemeCodec.decodeTheme(encoded)
        assertNotNull(decoded)
        assertEquals(starter, decoded)

        assertNull(CustomThemeCodec.decodeTheme("not-atlas-magic|a|b|D|#000000|#111111|#ffffff|#ff0000|#00ff00"))
        assertNull(CustomThemeCodec.decodeTheme("atlastheme1|id|Name|D|#GGGGGG|#111111|#ffffff|#ff0000|#00ff00"))
        assertNull(CustomThemeCodec.decodeTheme("x".repeat(600)))

        val saved = CustomThemeCodec.encodeSavedList(listOf(starter, BuiltinThemePalettes.starterConfig(ThemeMode.LIGHT, keepId = "light-mix")))
        val restored = CustomThemeCodec.decodeSavedList(saved)
        assertEquals(2, restored.size)
        assertEquals("light-mix", restored[1].id)
    }
}
