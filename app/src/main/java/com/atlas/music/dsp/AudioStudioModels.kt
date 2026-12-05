package com.atlas.music.dsp

import com.atlas.music.util.HeadphoneProfiles
import com.atlas.music.util.OutputDevice
import com.atlas.music.util.OutputKind
import java.util.Locale
import kotlin.math.abs

enum class ParametricFilterType(val label: String, val apoCode: String) {
    PEAK("Peak", "PK"),
    LOW_SHELF("Low Shelf", "LSC"),
    HIGH_SHELF("High Shelf", "HSC"),
    LOW_PASS("Low Pass", "LPQ"),
    HIGH_PASS("High Pass", "HPQ"),
    BAND_PASS("Band Pass", "BP"),
    NOTCH("Notch", "NO"),
}

data class ParametricBand(
    val id: String,
    val enabled: Boolean = true,
    val type: ParametricFilterType = ParametricFilterType.PEAK,
    val frequencyHz: Float = 1000f,
    val gainDb: Float = 0f,
    val q: Float = 1.41f,
) {
    val sanitized: ParametricBand
        get() = copy(
            frequencyHz = (frequencyHz.takeIf { it.isFinite() } ?: 1000f).coerceIn(20f, 20_000f),
            gainDb = (gainDb.takeIf { it.isFinite() } ?: 0f).coerceIn(-15f, 15f),
            q = (q.takeIf { it.isFinite() } ?: 1.41f).coerceIn(0.25f, 12f),
        )
}

enum class DspStage(val title: String, val subtitle: String) {
    PARAMETRIC_EQ("Parametric + AutoEQ", "Biquad EQ stack, Sound Check & headroom"),
    CROSSFEED("Headphone Crossfeed", "Speaker-like stereo bleed & acoustic delay"),
    SOUNDSTAGE_BALANCE("Soundstage & L/R", "Mid/Side width expansion & channel balance"),
    LOUDNESS_NORM("LUFS Loudness", "Modern gated ReplayGain normalization"),
    TRUE_PEAK_LIMITER("True-Peak Limiter", "4x inter-sample ceiling protection"),
}

data class ImportedHeadphoneProfile(
    val id: String,
    val name: String,
    val source: String,
    val preampDb: Float,
    val bands: List<ParametricBand>,
)

enum class AorBSlot { A, B }

data class StudioPresetConfig(
    val profileName: String = "Default",
    val headphoneProfileId: String = "",
    val customHeadphone: ImportedHeadphoneProfile? = null,
    val parametricBands: List<ParametricBand> = defaultParametricBands(),
    val preampDb: Float = 0f,
    val autoHeadroomEnabled: Boolean = true,
    val soundCheckWarmth: Float = 0f,
    val soundCheckPunch: Float = 0f,
    val crossfeedEnabled: Boolean = false,
    val crossfeedStrength: Int = 35,
    val virtualizerStrength: Int = 0,
    val channelBalance: Float = 0f,
    val bassBoostEnabled: Boolean = false,
    val bassBoostStrength: Int = 55,
    val loudnessEnabled: Boolean = false,
    val targetLufs: Float = -14.0f,
    val limiterEnabled: Boolean = true,
    val limiterCeilingDb: Float = -0.5f,
    val chainOrder: List<DspStage> = DEFAULT_CHAIN_ORDER,
) {
    val activeHeadphoneName: String?
        get() = customHeadphone?.name ?: HeadphoneProfiles.byId(headphoneProfileId)?.displayName

    companion object {
        val DEFAULT_CHAIN_ORDER: List<DspStage> = listOf(
            DspStage.LOUDNESS_NORM,
            DspStage.PARAMETRIC_EQ,
            DspStage.CROSSFEED,
            DspStage.SOUNDSTAGE_BALANCE,
            DspStage.TRUE_PEAK_LIMITER,
        )

        fun defaultParametricBands(): List<ParametricBand> = listOf(
            ParametricBand("p1", enabled = true, type = ParametricFilterType.LOW_SHELF, frequencyHz = 85f, gainDb = 0f, q = 0.71f),
            ParametricBand("p2", enabled = true, type = ParametricFilterType.PEAK, frequencyHz = 250f, gainDb = 0f, q = 1.2f),
            ParametricBand("p3", enabled = true, type = ParametricFilterType.PEAK, frequencyHz = 1000f, gainDb = 0f, q = 1.2f),
            ParametricBand("p4", enabled = true, type = ParametricFilterType.PEAK, frequencyHz = 3200f, gainDb = 0f, q = 1.4f),
            ParametricBand("p5", enabled = true, type = ParametricFilterType.HIGH_SHELF, frequencyHz = 10000f, gainDb = 0f, q = 0.71f),
        )
    }
}

data class OutputRouteIdentity(
    val key: String,
    val label: String,
    val kind: OutputKind,
)

object OutputProfileKeys {
    fun forDevice(device: OutputDevice?): OutputRouteIdentity {
        if (device == null) return OutputRouteIdentity("speaker", "Phone speaker", OutputKind.SPEAKER)
        val cleanName = device.name.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_')
        return when (device.kind) {
            OutputKind.SPEAKER, OutputKind.EARPIECE -> OutputRouteIdentity("speaker", "Phone speaker", OutputKind.SPEAKER)
            OutputKind.WIRED -> OutputRouteIdentity("wired", device.name, OutputKind.WIRED)
            OutputKind.BLUETOOTH -> OutputRouteIdentity("bt_${cleanName.ifBlank { "audio" }}", device.name, OutputKind.BLUETOOTH)
            OutputKind.USB_DAC -> OutputRouteIdentity("usb_${cleanName.ifBlank { "dac" }}", device.name, OutputKind.USB_DAC)
            OutputKind.HDMI -> OutputRouteIdentity("hdmi", device.name, OutputKind.HDMI)
            OutputKind.OTHER -> OutputRouteIdentity("other_${cleanName.ifBlank { "out" }}", device.name, OutputKind.OTHER)
        }
    }
}

/**
 * Pure Kotlin deterministic key=value + section codec for [StudioPresetConfig],
 * imported headphone curves, and device profile maps. Zero dependency on Android JSON
 * stubs so JVM unit tests exercise identical serialization to runtime.
 */
object StudioConfigCodec {

    private const val HEADER = "ATLAS_DSP_V1"

    fun encodeConfig(cfg: StudioPresetConfig): String {
        val sb = StringBuilder()
        sb.appendLine(HEADER)
        sb.appendLine("name=${esc(cfg.profileName)}")
        sb.appendLine("hpId=${esc(cfg.headphoneProfileId)}")
        sb.appendLine("preamp=${cfg.preampDb}")
        sb.appendLine("autoHeadroom=${cfg.autoHeadroomEnabled}")
        sb.appendLine("scWarmth=${cfg.soundCheckWarmth}")
        sb.appendLine("scPunch=${cfg.soundCheckPunch}")
        sb.appendLine("crossfeed=${cfg.crossfeedEnabled}")
        sb.appendLine("crossfeedStr=${cfg.crossfeedStrength}")
        sb.appendLine("virt=${cfg.virtualizerStrength}")
        sb.appendLine("balance=${cfg.channelBalance}")
        sb.appendLine("bass=${cfg.bassBoostEnabled}")
        sb.appendLine("bassStr=${cfg.bassBoostStrength}")
        sb.appendLine("loudness=${cfg.loudnessEnabled}")
        sb.appendLine("targetLufs=${cfg.targetLufs}")
        sb.appendLine("limiter=${cfg.limiterEnabled}")
        sb.appendLine("ceiling=${cfg.limiterCeilingDb}")
        sb.appendLine("chain=${cfg.chainOrder.joinToString(",") { it.name }}")
        cfg.customHeadphone?.let { ch ->
            sb.appendLine("chp=${esc(ch.id)}|${esc(ch.name)}|${esc(ch.source)}|${ch.preampDb}")
            ch.bands.forEach { b ->
                sb.appendLine("chb=${encodeBand(b)}")
            }
        }
        cfg.parametricBands.forEach { b ->
            sb.appendLine("band=${encodeBand(b)}")
        }
        return sb.toString()
    }

    fun decodeConfig(raw: String?): StudioPresetConfig? {
        if (raw.isNullOrBlank()) return null
        val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.firstOrNull() != HEADER) return null

        var cfg = StudioPresetConfig()
        val bands = mutableListOf<ParametricBand>()
        var chpMeta: List<String>? = null
        val chpBands = mutableListOf<ParametricBand>()

        for (line in lines.drop(1)) {
            val eqIdx = line.indexOf('=')
            if (eqIdx <= 0) continue
            val k = line.substring(0, eqIdx)
            val v = line.substring(eqIdx + 1)
            when (k) {
                "name" -> cfg = cfg.copy(profileName = unesc(v))
                "hpId" -> cfg = cfg.copy(headphoneProfileId = unesc(v))
                "preamp" -> v.toFloatOrNull()?.takeIf { it.isFinite() }?.let { cfg = cfg.copy(preampDb = it.coerceIn(-12f, 12f)) }
                "autoHeadroom" -> cfg = cfg.copy(autoHeadroomEnabled = v.toBoolean())
                "scWarmth" -> v.toFloatOrNull()?.takeIf { it.isFinite() }?.let { cfg = cfg.copy(soundCheckWarmth = it.coerceIn(-1f, 1f)) }
                "scPunch" -> v.toFloatOrNull()?.takeIf { it.isFinite() }?.let { cfg = cfg.copy(soundCheckPunch = it.coerceIn(-1f, 1f)) }
                "crossfeed" -> cfg = cfg.copy(crossfeedEnabled = v.toBoolean())
                "crossfeedStr" -> v.toIntOrNull()?.let { cfg = cfg.copy(crossfeedStrength = it.coerceIn(0, 100)) }
                "virt" -> v.toIntOrNull()?.let { cfg = cfg.copy(virtualizerStrength = it.coerceIn(0, 100)) }
                "balance" -> v.toFloatOrNull()?.takeIf { it.isFinite() }?.let { cfg = cfg.copy(channelBalance = it.coerceIn(-1f, 1f)) }
                "bass" -> cfg = cfg.copy(bassBoostEnabled = v.toBoolean())
                "bassStr" -> v.toIntOrNull()?.let { cfg = cfg.copy(bassBoostStrength = it.coerceIn(0, 100)) }
                "loudness" -> cfg = cfg.copy(loudnessEnabled = v.toBoolean())
                "targetLufs" -> v.toFloatOrNull()?.takeIf { it.isFinite() }?.let { cfg = cfg.copy(targetLufs = it.coerceIn(-24f, -8f)) }
                "limiter" -> cfg = cfg.copy(limiterEnabled = v.toBoolean())
                "ceiling" -> v.toFloatOrNull()?.takeIf { it.isFinite() }?.let { cfg = cfg.copy(limiterCeilingDb = it.coerceIn(-6f, -0.1f)) }
                "chain" -> {
                    val parsed = v.split(',').mapNotNull { token ->
                        runCatching { DspStage.valueOf(token.trim()) }.getOrNull()
                    }
                    val missing = DspStage.entries.filter { it !in parsed }
                    if (parsed.isNotEmpty()) cfg = cfg.copy(chainOrder = (parsed + missing).distinct())
                }
                "chp" -> chpMeta = splitUnesc(v, '|')
                "chb" -> decodeBand(v)?.let(chpBands::add)
                "band" -> decodeBand(v)?.let(bands::add)
            }
        }

        val chp = chpMeta?.takeIf { it.size >= 4 }?.let { m ->
            ImportedHeadphoneProfile(
                id = m[0],
                name = m[1],
                source = m[2],
                preampDb = (m[3].toFloatOrNull()?.takeIf { it.isFinite() } ?: 0f).coerceIn(-15f, 6f),
                bands = chpBands,
            )
        }
        return cfg.copy(
            customHeadphone = chp,
            parametricBands = if (bands.isNotEmpty()) bands else cfg.parametricBands,
        )
    }

    fun encodeDeviceMap(map: Map<String, StudioPresetConfig>): String {
        if (map.isEmpty()) return ""
        return map.entries.joinToString("\n===DEVICE===\n") { (devKey, cfg) ->
            "DEV:${esc(devKey)}\n${encodeConfig(cfg)}"
        }
    }

    fun decodeDeviceMap(raw: String?): Map<String, StudioPresetConfig> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = linkedMapOf<String, StudioPresetConfig>()
        raw.split("\n===DEVICE===\n").forEach { block ->
            val trimmed = block.trim()
            if (!trimmed.startsWith("DEV:")) return@forEach
            val nl = trimmed.indexOf('\n')
            if (nl <= 4) return@forEach
            val devKey = unesc(trimmed.substring(4, nl))
            val cfg = decodeConfig(trimmed.substring(nl + 1)) ?: return@forEach
            out[devKey] = cfg
        }
        return out
    }

    fun encodeHeadphoneList(list: List<ImportedHeadphoneProfile>): String {
        if (list.isEmpty()) return ""
        return list.joinToString("\n===HP===\n") { hp ->
            buildString {
                appendLine("chp=${esc(hp.id)}|${esc(hp.name)}|${esc(hp.source)}|${hp.preampDb}")
                hp.bands.forEach { b -> appendLine("chb=${encodeBand(b)}") }
            }
        }
    }

    fun decodeHeadphoneList(raw: String?): List<ImportedHeadphoneProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split("\n===HP===\n").mapNotNull { block ->
            var meta: List<String>? = null
            val bands = mutableListOf<ParametricBand>()
            block.lines().forEach { line ->
                val t = line.trim()
                if (t.startsWith("chp=")) meta = splitUnesc(t.removePrefix("chp="), '|')
                else if (t.startsWith("chb=")) decodeBand(t.removePrefix("chb="))?.let(bands::add)
            }
            val m = meta?.takeIf { it.size >= 4 } ?: return@mapNotNull null
            ImportedHeadphoneProfile(m[0], m[1], m[2], (m[3].toFloatOrNull()?.takeIf { it.isFinite() } ?: 0f).coerceIn(-15f, 6f), bands)
        }
    }

    private fun encodeBand(b: ParametricBand): String =
        "${esc(b.id)}|${b.enabled}|${b.type.name}|${b.frequencyHz}|${b.gainDb}|${b.q}"

    private fun decodeBand(raw: String): ParametricBand? {
        val p = splitUnesc(raw, '|')
        if (p.size < 6) return null
        val type = runCatching { ParametricFilterType.valueOf(p[2]) }.getOrNull() ?: ParametricFilterType.PEAK
        return ParametricBand(
            id = p[0],
            enabled = p[1].toBoolean(),
            type = type,
            frequencyHz = p[3].toFloatOrNull() ?: 1000f,
            gainDb = p[4].toFloatOrNull() ?: 0f,
            q = p[5].toFloatOrNull() ?: 1.41f,
        ).sanitized
    }

    private fun esc(s: String): String =
        s.replace("\\", "\\\\").replace("\n", "\\n").replace("|", "\\p").replace("=", "\\e")

    private fun unesc(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    '\\' -> sb.append('\\')
                    'n' -> sb.append('\n')
                    'p' -> sb.append('|')
                    'e' -> sb.append('=')
                    else -> sb.append(s[i + 1])
                }
                i += 2
            } else {
                sb.append(s[i])
                i++
            }
        }
        return sb.toString()
    }

    private fun splitUnesc(s: String, delim: Char): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    '\\' -> cur.append('\\')
                    'n' -> cur.append('\n')
                    'p' -> cur.append('|')
                    'e' -> cur.append('=')
                    else -> cur.append(s[i + 1])
                }
                i += 2
            } else if (s[i] == delim) {
                out.add(cur.toString())
                cur.setLength(0)
                i++
            } else {
                cur.append(s[i])
                i++
            }
        }
        out.add(cur.toString())
        return out
    }
}
