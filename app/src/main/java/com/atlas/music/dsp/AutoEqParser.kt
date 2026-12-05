package com.atlas.music.dsp

import com.atlas.music.util.HeadphoneProfiles
import kotlin.math.abs

/**
 * Parses and exports AutoEQ / EqualizerAPO / Wavelet headphone & EQ curves
 * (`ParametricEQ.txt`, `GraphicEQ: ...`, and Atlas DSP JSON/key-value bundles).
 */
object AutoEqParser {

    sealed interface ImportResult {
        data class Headphone(val profile: ImportedHeadphoneProfile) : ImportResult
        data class Studio(val config: StudioPresetConfig) : ImportResult
        data class Invalid(val reason: String) : ImportResult
    }

    private val PARAMETRIC_LINE = Regex(
        """^Filter\s+\d*\s*:?\s*(ON|OFF)\s+([A-Za-z]+)\s+Fc\s+([\d.]+)\s*(?:Hz)?(?:\s+Gain\s+([+-]?[\d.]+)\s*(?:dB)?)?(?:\s+Q\s+([\d.]+))?.*$""",
        RegexOption.IGNORE_CASE,
    )
    private val PREAMP_LINE = Regex("""^Preamp\s*:\s*([+-]?[\d.]+)\s*(?:dB)?$""", RegexOption.IGNORE_CASE)

    fun parseImport(raw: String, suggestedName: String = "Imported Curve"): ImportResult {
        if (raw.length > 256_000) {
            return ImportResult.Invalid("EQ profile too large (max 256 KB).")
        }
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ImportResult.Invalid("Paste or choose a non-empty EQ profile.")

        // 1. Native Atlas DSP config file
        StudioConfigCodec.decodeConfig(trimmed)?.let { cfg ->
            return ImportResult.Studio(cfg)
        }

        // 2. Wavelet / AutoEQ FixedBand / GraphicEQ line: "GraphicEQ: 20 -3.2; 25 -2.8; ..."
        if (trimmed.contains("GraphicEQ:", ignoreCase = true)) {
            val body = trimmed.substringAfter("GraphicEQ:", "").trim()
            val points = body.split(';')
                .asSequence()
                .take(512)
                .mapNotNull { token ->
                    val parts = token.trim().split(Regex("""\s+"""))
                    val freq = parts.getOrNull(0)?.toFloatOrNull()?.takeIf { it.isFinite() }
                    val gain = parts.getOrNull(1)?.toFloatOrNull()?.takeIf { it.isFinite() }
                    if (freq != null && gain != null && freq in 15f..22_000f) freq to gain else null
                }
                .toList()
            if (points.isEmpty()) {
                return ImportResult.Invalid("Couldn't read frequency/gain pairs from GraphicEQ line.")
            }
            // Reduce 127-band Wavelet curve onto 10 ISO centers cleanly using nearest-log average
            val isoBands = HeadphoneProfiles.ISO_FREQUENCIES_HZ.mapIndexed { idx, targetHz ->
                val nearest = points.minByOrNull { abs(kotlin.math.ln(it.first / targetHz.toDouble())) }
                ParametricBand(
                    id = "geq_$idx",
                    enabled = true,
                    type = ParametricFilterType.PEAK,
                    frequencyHz = targetHz.toFloat(),
                    gainDb = (nearest?.second ?: 0f).coerceIn(-15f, 15f),
                    q = 1.41f,
                )
            }
            val maxPeak = (isoBands.maxOfOrNull { it.gainDb } ?: 0f).coerceAtLeast(0f)
            return ImportResult.Headphone(
                ImportedHeadphoneProfile(
                    id = "imp_${suggestedName.lowercase().replace(Regex("[^a-z0-9]+"), "_").take(24)}_${points.size}",
                    name = suggestedName.ifBlank { "Wavelet AutoEQ" },
                    source = "AutoEQ Graphic (${points.size} pts)",
                    preampDb = (-maxPeak).coerceIn(-12f, 0f),
                    bands = isoBands,
                )
            )
        }

        // 3. EqualizerAPO / AutoEQ ParametricEQ.txt
        var preamp = 0f
        val bands = mutableListOf<ParametricBand>()
        var foundPreamp = false
        for ((idx, lineRaw) in trimmed.lineSequence().take(2000).withIndex()) {
            val line = lineRaw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val preampMatch = PREAMP_LINE.matchEntire(line)
            if (preampMatch != null) {
                preamp = (preampMatch.groupValues[1].toFloatOrNull()?.takeIf { it.isFinite() } ?: 0f).coerceIn(-15f, 6f)
                foundPreamp = true
                continue
            }
            if (bands.size >= 64) break
            PARAMETRIC_LINE.matchEntire(line)?.let { m ->
                val enabled = m.groupValues[1].equals("ON", ignoreCase = true)
                val code = m.groupValues[2].uppercase()
                val freq = (m.groupValues[3].toFloatOrNull()?.takeIf { it.isFinite() } ?: 1000f).coerceIn(20f, 20_000f)
                val gain = (m.groupValues[4].toFloatOrNull()?.takeIf { it.isFinite() } ?: 0f).coerceIn(-15f, 15f)
                val q = (m.groupValues[5].toFloatOrNull()?.takeIf { it.isFinite() } ?: 1.41f).coerceIn(0.25f, 12f)
                val type = when {
                    code.startsWith("PK") || code == "PEQ" -> ParametricFilterType.PEAK
                    code.startsWith("LS") -> ParametricFilterType.LOW_SHELF
                    code.startsWith("HS") -> ParametricFilterType.HIGH_SHELF
                    code.startsWith("LP") -> ParametricFilterType.LOW_PASS
                    code.startsWith("HP") -> ParametricFilterType.HIGH_PASS
                    code.startsWith("BP") -> ParametricFilterType.BAND_PASS
                    code.startsWith("NO") -> ParametricFilterType.NOTCH
                    else -> ParametricFilterType.PEAK
                }
                bands += ParametricBand(
                    id = "apo_${bands.size + 1}_$idx",
                    enabled = enabled,
                    type = type,
                    frequencyHz = freq,
                    gainDb = gain,
                    q = q,
                )
            }
        }

        if (bands.isNotEmpty() || foundPreamp) {
            return ImportResult.Headphone(
                ImportedHeadphoneProfile(
                    id = "apo_${suggestedName.lowercase().replace(Regex("[^a-z0-9]+"), "_").take(24)}_${bands.size}",
                    name = suggestedName.ifBlank { "AutoEQ Parametric" },
                    source = "AutoEQ Parametric (${bands.size} filters)",
                    preampDb = preamp,
                    bands = bands,
                )
            )
        }

        return ImportResult.Invalid("Unrecognized format. Paste AutoEQ ParametricEQ.txt, Wavelet GraphicEQ:, or an Atlas DSP preset.")
    }

    /** Export as standard EqualizerAPO / Peace compatible ParametricEQ.txt. */
    fun exportToEqualizerApo(config: StudioPresetConfig, sampleRate: Int = 48000): String {
        val eval = ParametricEqMath.evaluateCurve(config, sampleRate)
        val stack = ParametricEqMath.buildFilterStack(config)
        return buildString {
            appendLine("# Atlas Music Sound Studio Export — ${config.profileName}")
            config.activeHeadphoneName?.let { appendLine("# Headphone: $it") }
            appendLine("Preamp: ${"%.2f".format(eval.effectivePreampDb)} dB")
            stack.forEachIndexed { idx, b ->
                val state = if (b.enabled) "ON" else "OFF"
                val gainStr = if (b.type in setOf(ParametricFilterType.PEAK, ParametricFilterType.LOW_SHELF, ParametricFilterType.HIGH_SHELF)) {
                    " Gain ${"%.2f".format(b.gainDb)} dB"
                } else ""
                appendLine("Filter ${idx + 1}: $state ${b.type.apoCode} Fc ${b.frequencyHz.toInt()} Hz$gainStr Q ${"%.2f".format(b.q)}")
            }
        }
    }
}
