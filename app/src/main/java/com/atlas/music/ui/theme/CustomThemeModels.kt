package com.atlas.music.ui.theme

import com.atlas.music.util.ThemeMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure Kotlin model + color math for Atlas custom user themes.
 * Kept Android-free so contrast math, encoding, and preset derivation run on JVM unit tests.
 */
data class CustomThemeConfig(
    val id: String = "custom-default",
    val name: String = "My Observatory",
    val isLight: Boolean = false,
    val backgroundArgb: Long = 0xFF0B0D12L,
    val surfaceArgb: Long = 0xFF141822L,
    val textArgb: Long = 0xFFF4F1E8L,
    val accentArgb: Long = 0xFFE5A83DL,
    val secondaryAccentArgb: Long = 0xFF94E2D5L,
)

enum class CustomColorRole(val label: String, val shortLabel: String) {
    BACKGROUND("Background", "Bg"),
    SURFACE("Surface", "Surface"),
    TEXT("Primary text", "Text"),
    ACCENT("Accent", "Accent"),
    SECONDARY("Secondary accent", "Sub accent"),
}

data class DerivedThemeColors(
    val isLight: Boolean,
    val background: Long,
    val surface: Long,
    val surfaceElevated: Long,
    val surfaceHighest: Long,
    val text: Long,
    val textMuted: Long,
    val primary: Long,
    val onPrimary: Long,
    val secondary: Long,
    val onSecondary: Long,
    val outline: Long,
    val outlineVariant: Long,
    val error: Long,
)

data class PresetPalette(
    val token: String,
    val isLight: Boolean,
    val base: Long,
    val mantle: Long,
    val s0: Long,
    val s1: Long,
    val s2: Long,
    val text: Long,
    val sub: Long,
    val dim: Long,
    val blue: Long,
    val mauve: Long,
    val green: Long,
    val yellow: Long,
    val peach: Long,
    val red: Long,
    val teal: Long,
    val border: Long,
)

object BuiltinThemePalettes {
    val PRESETS: Map<String, PresetPalette> = mapOf(
        "latte" to PresetPalette("latte", true, 0xFFEFF1F5L, 0xFFE6E9EFL, 0xFFCCD0DAL, 0xFFBCC0CCL, 0xFFACB0BEL, 0xFF4C4F69L, 0xFF5C5F77L, 0xFF8C8FA1L, 0xFF1E66F5L, 0xFF8839EFL, 0xFF40A02BL, 0xFFDF8E1DL, 0xFFFE640BL, 0xFFD20F39L, 0xFF179299L, 0xFFBCC0CCL),
        "gruvbox" to PresetPalette("gruvbox", false, 0xFF282828L, 0xFF1D2021L, 0xFF3C3836L, 0xFF504945L, 0xFF665C54L, 0xFFEBDBB2L, 0xFFD5C4A1L, 0xFF928374L, 0xFF83A598L, 0xFFB16286L, 0xFFB8BB26L, 0xFFFABD2FL, 0xFFFE8019L, 0xFFFB4934L, 0xFF8EC07CL, 0xFF504945L),
        "tokyonight" to PresetPalette("tokyonight", false, 0xFF1A1B26L, 0xFF16161EL, 0xFF24283BL, 0xFF414868L, 0xFF565F89L, 0xFFC0CAF5L, 0xFFA9B1D6L, 0xFF565F89L, 0xFF7AA2F7L, 0xFFBB9AF7L, 0xFF9ECE6AL, 0xFFE0AF68L, 0xFFFF9E64L, 0xFFF7768EL, 0xFF7DCFFFL, 0xFF2F354DL),
        "nord" to PresetPalette("nord", false, 0xFF2E3440L, 0xFF242933L, 0xFF3B4252L, 0xFF434C5EL, 0xFF4C566AL, 0xFFECEFF4L, 0xFFD8DEE9L, 0xFF7B88A1L, 0xFF81A1C1L, 0xFFB48EADL, 0xFFA3BE8CL, 0xFFEBCB8BL, 0xFFD08770L, 0xFFBF616AL, 0xFF88C0D0L, 0xFF434C5EL),
        "dracula" to PresetPalette("dracula", false, 0xFF282A36L, 0xFF21222CL, 0xFF343746L, 0xFF44475AL, 0xFF6272A4L, 0xFFF8F8F2L, 0xFFE2E2DCL, 0xFF8B8FA8L, 0xFF8BE9FDL, 0xFFBD93F9L, 0xFF50FA7BL, 0xFFF1FA8CL, 0xFFFFB86CL, 0xFFFF5555L, 0xFF8BE9FDL, 0xFF44475AL),
        "kanagawa" to PresetPalette("kanagawa", false, 0xFF1F1F28L, 0xFF16161DL, 0xFF2A2A37L, 0xFF363646L, 0xFF54546DL, 0xFFDCD7BAL, 0xFFC8C093L, 0xFF727169L, 0xFF7E9CD8L, 0xFF957FB8L, 0xFF98BB6CL, 0xFFE6C384L, 0xFFFF9E3BL, 0xFFE46876L, 0xFF7AA89FL, 0xFF363646L),
        "rosepine" to PresetPalette("rosepine", false, 0xFF191724L, 0xFF1F1D2EL, 0xFF26233AL, 0xFF403D52L, 0xFF524F67L, 0xFFE0DEF4L, 0xFF908CAAL, 0xFF6E6A86L, 0xFF9CCFD8L, 0xFFEBBCBAL, 0xFF9CCFD8L, 0xFFF6C177L, 0xFFEBBCBAL, 0xFFEB6F92L, 0xFF3E8FB0L, 0xFF403D52L),
        "everforest" to PresetPalette("everforest", false, 0xFF2D353BL, 0xFF232A2EL, 0xFF343F44L, 0xFF3D484DL, 0xFF475258L, 0xFFD3C6AAL, 0xFFC5B896L, 0xFF859289L, 0xFF7FBBB3L, 0xFFD699B6L, 0xFFA7C080L, 0xFFDBBC7FL, 0xFFE69875L, 0xFFE67E80L, 0xFF83C092L, 0xFF3D484DL),
        "oxocarbon" to PresetPalette("oxocarbon", false, 0xFF161616L, 0xFF0F0F0FL, 0xFF262626L, 0xFF393939L, 0xFF525252L, 0xFFDDE1E6L, 0xFFC1C7CDL, 0xFF6F6F6FL, 0xFF82CFFFL, 0xFFBE95FFL, 0xFF42BE65L, 0xFFE5B567L, 0xFFFF7EB6L, 0xFFEE5396L, 0xFF3DDBD9L, 0xFF393939L),
        "mocha" to PresetPalette("mocha", false, 0xFF11111BL, 0xFF181825L, 0xFF1E1E2EL, 0xFF313244L, 0xFF45475AL, 0xFFCDD6F4L, 0xFFA6ADC8L, 0xFF6C7086L, 0xFF89B4FAL, 0xFFCBA6F7L, 0xFFA6E3A1L, 0xFFF9E2AFL, 0xFFFAB387L, 0xFFF38BA8L, 0xFF94E2D5L, 0xFF313244L),
    )

    fun tokenFor(mode: ThemeMode): String = when (mode) {
        ThemeMode.MOCHA -> "mocha"
        ThemeMode.LATTE -> "latte"
        ThemeMode.GRUVBOX -> "gruvbox"
        ThemeMode.TOKYO_NIGHT -> "tokyonight"
        ThemeMode.NORD -> "nord"
        ThemeMode.DRACULA -> "dracula"
        ThemeMode.KANAGAWA -> "kanagawa"
        ThemeMode.ROSE_PINE -> "rosepine"
        ThemeMode.EVERFOREST -> "everforest"
        ThemeMode.OXOCARBON -> "oxocarbon"
        else -> "mocha"
    }

    fun paletteFor(mode: ThemeMode): PresetPalette = PRESETS[tokenFor(mode)] ?: PRESETS.getValue("mocha")

    fun starterConfig(mode: ThemeMode, keepId: String = "custom-default"): CustomThemeConfig {
        return when (mode) {
            ThemeMode.DARK, ThemeMode.SYSTEM -> CustomThemeConfig(
                id = keepId,
                name = "Obsidian Gold",
                isLight = false,
                backgroundArgb = 0xFF0B0D12L,
                surfaceArgb = 0xFF12151DL,
                textArgb = 0xFFF4F1E8L,
                accentArgb = 0xFFE5A83DL,
                secondaryAccentArgb = 0xFF94E2D5L,
            )
            ThemeMode.LIGHT -> CustomThemeConfig(
                id = keepId,
                name = "Warm Brass",
                isLight = true,
                backgroundArgb = 0xFFFAF7EFL,
                surfaceArgb = 0xFFF0EDE1L,
                textArgb = 0xFF1A1C22L,
                accentArgb = 0xFF9A6B12L,
                secondaryAccentArgb = 0xFF2D6A68L,
            )
            else -> {
                val p = paletteFor(mode)
                CustomThemeConfig(
                    id = keepId,
                    name = "${mode.label} Remix",
                    isLight = p.isLight,
                    backgroundArgb = p.base,
                    surfaceArgb = p.mantle,
                    textArgb = p.text,
                    accentArgb = p.blue,
                    secondaryAccentArgb = p.teal,
                )
            }
        }
    }

    val REMIXABLE_MODES: List<ThemeMode> = listOf(
        ThemeMode.DARK,
        ThemeMode.LIGHT,
        ThemeMode.MOCHA,
        ThemeMode.LATTE,
        ThemeMode.TOKYO_NIGHT,
        ThemeMode.NORD,
        ThemeMode.DRACULA,
        ThemeMode.GRUVBOX,
        ThemeMode.KANAGAWA,
        ThemeMode.ROSE_PINE,
        ThemeMode.EVERFOREST,
        ThemeMode.OXOCARBON,
    )
}

object ThemeColorMath {
    private val HEX_REGEX = Regex("^[0-9a-fA-F]{6}$")

    fun parseHex(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().removePrefix("#")
        if (!HEX_REGEX.matches(cleaned)) return null
        val rgb = cleaned.toLongOrNull(16) ?: return null
        return 0xFF000000L or rgb
    }

    fun formatHex(argb: Long): String {
        val rgb = (argb and 0xFFFFFFL).toInt()
        return String.format(Locale.US, "#%06X", rgb)
    }

    fun argbToHsl(argb: Long): Triple<Float, Float, Float> {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val maxVal = max(r, max(g, b))
        val minVal = min(r, min(g, b))
        val l = (maxVal + minVal) / 2f
        val d = maxVal - minVal
        if (d < 1e-5f) return Triple(0f, 0f, l)
        val s = if (l > 0.5f) d / (2f - maxVal - minVal) else d / (maxVal + minVal)
        val h = when (maxVal) {
            r -> ((g - b) / d + (if (g < b) 6f else 0f)) * 60f
            g -> ((b - r) / d + 2f) * 60f
            else -> ((r - g) / d + 4f) * 60f
        }
        return Triple(((h % 360f) + 360f) % 360f, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }

    fun hslToArgb(hue: Float, sat: Float, light: Float): Long {
        val h = ((hue % 360f) + 360f) % 360f
        val s = sat.coerceIn(0f, 1f)
        val l = light.coerceIn(0f, 1f)
        if (s < 1e-5f) {
            val v = (l * 255f).roundToInt().coerceIn(0, 255).toLong()
            return 0xFF000000L or (v shl 16) or (v shl 8) or v
        }
        val q = if (l < 0.5f) l * (1f + s) else l + s - l * s
        val p = 2f * l - q
        val r = (hue2Rgb(p, q, h / 360f + 1f / 3f) * 255f).roundToInt().coerceIn(0, 255).toLong()
        val g = (hue2Rgb(p, q, h / 360f) * 255f).roundToInt().coerceIn(0, 255).toLong()
        val b = (hue2Rgb(p, q, h / 360f - 1f / 3f) * 255f).roundToInt().coerceIn(0, 255).toLong()
        return 0xFF000000L or (r shl 16) or (g shl 8) or b
    }

    private fun hue2Rgb(p: Float, q: Float, tRaw: Float): Float {
        var t = tRaw
        if (t < 0f) t += 1f
        if (t > 1f) t -= 1f
        return when {
            t < 1f / 6f -> p + (q - p) * 6f * t
            t < 1f / 2f -> q
            t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
            else -> p
        }
    }

    fun blendArgb(a: Long, b: Long, tRaw: Float): Long {
        val t = tRaw.coerceIn(0f, 1f)
        val r = (((a shr 16) and 0xFF) * (1f - t) + ((b shr 16) and 0xFF) * t).roundToInt().coerceIn(0, 255).toLong()
        val g = (((a shr 8) and 0xFF) * (1f - t) + ((b shr 8) and 0xFF) * t).roundToInt().coerceIn(0, 255).toLong()
        val bl = ((a and 0xFF) * (1f - t) + (b and 0xFF) * t).roundToInt().coerceIn(0, 255).toLong()
        return 0xFF000000L or (r shl 16) or (g shl 8) or bl
    }

    fun relativeLuminance(argb: Long): Double {
        fun lin(c: Int): Double {
            val s = c / 255.0
            return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        val r = lin(((argb shr 16) and 0xFF).toInt())
        val g = lin(((argb shr 8) and 0xFF).toInt())
        val b = lin((argb and 0xFF).toInt())
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    fun contrastRatio(fg: Long, bg: Long): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        val hi = max(l1, l2)
        val lo = min(l1, l2)
        return (hi + 0.05) / (lo + 0.05)
    }

    fun pickReadableOnColor(bg: Long): Long {
        val darkInk = 0xFF14161DL
        val brightIvory = 0xFFFAF8F2L
        return if (contrastRatio(darkInk, bg) >= contrastRatio(brightIvory, bg)) darkInk else brightIvory
    }

    /**
     * Nudges [fg] lightness away from [bg] luminance until WCAG contrast hits [minRatio].
     * Preserves original hue and saturation as closely as possible.
     */
    fun ensureContrast(fg: Long, bg: Long, minRatio: Double = 4.5): Long {
        if (contrastRatio(fg, bg) >= minRatio) return fg
        val (h, s, l0) = argbToHsl(fg)
        val bgLum = relativeLuminance(bg)
        val goLighter = bgLum < 0.22
        var best = fg
        var bestDiff = Double.MAX_VALUE
        // Search in target direction first; fall back to opposite extreme if needed
        val range = if (goLighter) {
            generateSequence(l0) { it + 0.02f }.takeWhile { it <= 0.98f }.toList() +
                generateSequence(l0) { it - 0.02f }.takeWhile { it >= 0.04f }.toList()
        } else {
            generateSequence(l0) { it - 0.02f }.takeWhile { it >= 0.04f }.toList() +
                generateSequence(l0) { it + 0.02f }.takeWhile { it <= 0.98f }.toList()
        }
        for (l in range) {
            val candidate = hslToArgb(h, s, l)
            val ratio = contrastRatio(candidate, bg)
            if (ratio >= minRatio) {
                val dist = abs(l - l0).toDouble()
                if (dist < bestDiff) {
                    bestDiff = dist
                    best = candidate
                    break
                }
            }
        }
        if (contrastRatio(best, bg) >= minRatio) return best
        return pickReadableOnColor(bg)
    }

    fun togglePolarityDefaults(cfg: CustomThemeConfig, toLight: Boolean): CustomThemeConfig {
        val (_, bgS, _) = argbToHsl(cfg.backgroundArgb)
        val (accH, accS, _) = argbToHsl(cfg.accentArgb)
        val (secH, secS, _) = argbToHsl(cfg.secondaryAccentArgb)
        val (bgH, _, _) = argbToHsl(cfg.backgroundArgb)
        val clampedBgSat = min(bgS, 0.25f)
        return if (toLight) {
            val newBg = hslToArgb(bgH, clampedBgSat.coerceAtMost(0.22f), 0.96f)
            val newSurface = hslToArgb(bgH, clampedBgSat.coerceAtMost(0.24f), 0.92f)
            val newText = hslToArgb(bgH, 0.14f, 0.12f)
            val rawAccent = hslToArgb(accH, max(accS, 0.55f), 0.38f)
            val newAccent = ensureContrast(rawAccent, newBg, 4.5)
            val newSec = ensureContrast(hslToArgb(secH, max(secS, 0.45f), 0.36f), newBg, 4.5)
            cfg.copy(
                isLight = true,
                backgroundArgb = newBg,
                surfaceArgb = newSurface,
                textArgb = newText,
                accentArgb = newAccent,
                secondaryAccentArgb = newSec,
            )
        } else {
            val newBg = hslToArgb(bgH, clampedBgSat.coerceAtMost(0.28f), 0.07f)
            val newSurface = hslToArgb(bgH, clampedBgSat.coerceAtMost(0.26f), 0.11f)
            val newText = hslToArgb(bgH, 0.16f, 0.93f)
            val rawAccent = hslToArgb(accH, max(accS, 0.62f), 0.62f)
            val newAccent = ensureContrast(rawAccent, newBg, 4.5)
            val newSec = ensureContrast(hslToArgb(secH, max(secS, 0.50f), 0.66f), newBg, 4.5)
            cfg.copy(
                isLight = false,
                backgroundArgb = newBg,
                surfaceArgb = newSurface,
                textArgb = newText,
                accentArgb = newAccent,
                secondaryAccentArgb = newSec,
            )
        }
    }

    /** Generates a harmonious, guaranteed WCAG-AA custom palette from a seed/random hue. */
    fun generateHarmonious(seedHue: Float, isLight: Boolean, name: String): CustomThemeConfig {
        val h = ((seedHue % 360f) + 360f) % 360f
        val bgHue = (h + 15f) % 360f
        val secHue = (h + 150f) % 360f
        val bg = hslToArgb(bgHue, if (isLight) 0.18f else 0.24f, if (isLight) 0.96f else 0.07f)
        val surf = hslToArgb(bgHue, if (isLight) 0.20f else 0.23f, if (isLight) 0.92f else 0.11f)
        val text = ensureContrast(hslToArgb(bgHue, 0.14f, if (isLight) 0.12f else 0.93f), bg, 7.0)
        val accent = ensureContrast(hslToArgb(h, 0.72f, if (isLight) 0.37f else 0.60f), bg, 4.5)
        val sec = ensureContrast(hslToArgb(secHue, 0.56f, if (isLight) 0.35f else 0.65f), bg, 4.5)
        return CustomThemeConfig(
            id = "custom-${System.currentTimeMillis().toString(36)}",
            name = name,
            isLight = isLight,
            backgroundArgb = bg,
            surfaceArgb = surf,
            textArgb = text,
            accentArgb = accent,
            secondaryAccentArgb = sec,
        )
    }

    fun deriveColorRoles(cfg: CustomThemeConfig): DerivedThemeColors {
        val bg = cfg.backgroundArgb
        val surf = cfg.surfaceArgb
        val txt = cfg.textArgb
        val isLight = cfg.isLight || relativeLuminance(bg) > 0.35
        val surfElevated = if (isLight) blendArgb(surf, 0xFF000000L, 0.045f) else blendArgb(surf, txt, 0.07f)
        val surfHighest = if (isLight) blendArgb(surf, 0xFF000000L, 0.095f) else blendArgb(surf, txt, 0.14f)
        val textMuted = blendArgb(txt, bg, 0.34f)
        val outline = if (isLight) blendArgb(surf, txt, 0.20f) else blendArgb(surf, txt, 0.18f)
        val outlineVariant = if (isLight) blendArgb(surf, txt, 0.11f) else blendArgb(surf, txt, 0.10f)
        val error = if (isLight) 0xFFB3261EL else 0xFFFF8A7AL
        return DerivedThemeColors(
            isLight = isLight,
            background = bg,
            surface = surf,
            surfaceElevated = surfElevated,
            surfaceHighest = surfHighest,
            text = txt,
            textMuted = textMuted,
            primary = cfg.accentArgb,
            onPrimary = pickReadableOnColor(cfg.accentArgb),
            secondary = cfg.secondaryAccentArgb,
            onSecondary = pickReadableOnColor(cfg.secondaryAccentArgb),
            outline = outline,
            outlineVariant = outlineVariant,
            error = error,
        )
    }
}

object CustomThemeCodec {
    private const val MAGIC = "atlastheme1"
    private const val MAX_SINGLE_LEN = 512
    private const val MAX_LIST_LEN = 16_384
    const val MAX_SAVED_THEMES = 24

    fun sanitizeName(raw: String?): String {
        val cleaned = (raw ?: "")
            .replace(Regex("[|\\r\\n\\u0000-\\u001F]"), " ")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
            .take(40)
            .trim()
        return cleaned.ifBlank { "Custom Theme" }
    }

    fun sanitizeId(raw: String?): String {
        val cleaned = (raw ?: "")
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9_-]"), "")
            .take(36)
        return cleaned.ifBlank { "custom-theme" }
    }

    fun encodeTheme(cfg: CustomThemeConfig): String = listOf(
        MAGIC,
        sanitizeId(cfg.id),
        sanitizeName(cfg.name),
        if (cfg.isLight) "L" else "D",
        ThemeColorMath.formatHex(cfg.backgroundArgb),
        ThemeColorMath.formatHex(cfg.surfaceArgb),
        ThemeColorMath.formatHex(cfg.textArgb),
        ThemeColorMath.formatHex(cfg.accentArgb),
        ThemeColorMath.formatHex(cfg.secondaryAccentArgb),
    ).joinToString("|")

    fun decodeTheme(raw: String?): CustomThemeConfig? {
        if (raw.isNullOrBlank() || raw.length > MAX_SINGLE_LEN) return null
        val parts = raw.trim().split('|')
        if (parts.size != 9 || parts[0] != MAGIC) return null
        val bg = ThemeColorMath.parseHex(parts[4]) ?: return null
        val surf = ThemeColorMath.parseHex(parts[5]) ?: return null
        val txt = ThemeColorMath.parseHex(parts[6]) ?: return null
        val acc = ThemeColorMath.parseHex(parts[7]) ?: return null
        val sec = ThemeColorMath.parseHex(parts[8]) ?: return null
        val isLight = when (parts[3]) {
            "L" -> true
            "D" -> false
            else -> return null
        }
        return CustomThemeConfig(
            id = sanitizeId(parts[1]),
            name = sanitizeName(parts[2]),
            isLight = isLight,
            backgroundArgb = bg,
            surfaceArgb = surf,
            textArgb = txt,
            accentArgb = acc,
            secondaryAccentArgb = sec,
        )
    }

    fun encodeSavedList(list: List<CustomThemeConfig>): String =
        list.take(MAX_SAVED_THEMES).joinToString("\n", transform = ::encodeTheme)

    fun decodeSavedList(raw: String?): List<CustomThemeConfig> {
        if (raw.isNullOrBlank() || raw.length > MAX_LIST_LEN) return emptyList()
        return raw.lineSequence()
            .take(MAX_SAVED_THEMES)
            .mapNotNull(::decodeTheme)
            .distinctBy { it.id }
            .toList()
    }
}
