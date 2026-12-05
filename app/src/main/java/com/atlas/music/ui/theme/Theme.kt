package com.atlas.music.ui.theme

// Atlas Music — deep observatory console (brief)
// Primary task: tap → hear your own files in <2s, no account, no ads.
// Composition: full-bleed background (0 planes) + boxed hero (1 plane: Resume) + ruled rows (everything else).
// Boxed systems (2): Resume hero, mini-player bar. Everything else is ruled rows.
// Radius tokens (3): SM=10dp (art thumbnails/controls), LG=16dp (rail cards), XL=24dp (Resume/cover/NowPlaying). Pill=999dp only for badge/chip.
// Type: Space Grotesk (display) + JetBrains Mono (metadata). Lineage: last project used Inter+Georgia+Mono — this uses Grotesk+Mono because cartographic precision needs a technical grotesk, not an editorial serif.
// Motion: "MERIDIAN SETTLE" — artwork+arc spring Medium (stiffness 180, damping 18), gold dot rides progress. Stagger VECTOR: center-out for Jump Back rail, top-to-bottom for rows. Ease-out imports, ease-in only off-screen.
// Accent job: gold = action + signal only. No other hue.


import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.atlas.music.di.AtlasSettings
import com.atlas.music.util.ThemeMode

private val AtlasDarkScheme = darkColorScheme(
    background = AtlasDark.Background,
    surface = AtlasDark.Surface,
    surfaceVariant = AtlasDark.SurfaceElevated,
    surfaceContainer = AtlasDark.Surface,
    surfaceContainerLow = AtlasDark.Background,
    surfaceContainerHigh = AtlasDark.SurfaceElevated,
    surfaceContainerHighest = AtlasDark.SurfaceHighest,
    onBackground = AtlasDark.OnBackground,
    onSurface = AtlasDark.OnBackground,
    onSurfaceVariant = AtlasDark.OnSurfaceMuted,
    primary = AtlasDark.Accent,
    onPrimary = AtlasDark.OnAccent,
    secondary = AtlasDark.Accent,
    onSecondary = AtlasDark.OnAccent,
    secondaryContainer = AtlasDark.SurfaceHighest,
    onSecondaryContainer = AtlasDark.AccentBright,
    error = AtlasDark.Error,
    outline = AtlasDark.SurfaceHighest,
    outlineVariant = AtlasDark.SurfaceElevated,
)

private val AtlasLightScheme = lightColorScheme(
    background = AtlasLight.Background,
    surface = AtlasLight.Surface,
    surfaceVariant = AtlasLight.SurfaceElevated,
    surfaceContainer = AtlasLight.Surface,
    surfaceContainerLow = AtlasLight.Background,
    surfaceContainerHigh = AtlasLight.SurfaceElevated,
    surfaceContainerHighest = AtlasLight.SurfaceHighest,
    onBackground = AtlasLight.OnBackground,
    onSurface = AtlasLight.OnBackground,
    onSurfaceVariant = AtlasLight.OnSurfaceMuted,
    primary = AtlasLight.Accent,
    onPrimary = AtlasLight.OnAccent,
    secondary = AtlasLight.Accent,
    onSecondary = AtlasLight.OnAccent,
    secondaryContainer = AtlasLight.SurfaceHighest,
    onSecondaryContainer = AtlasLight.AccentDim,
    error = AtlasLight.Error,
    outline = AtlasLight.SurfaceHighest,
    outlineVariant = AtlasLight.SurfaceElevated,
)


// ── Curated & Custom Themes (backed by BuiltinThemePalettes + ThemeColorMath) ───────────
private fun presetColorScheme(mode: ThemeMode): androidx.compose.material3.ColorScheme {
    val p = BuiltinThemePalettes.paletteFor(mode)
    val primary = Color(p.blue)
    val onPrimary = if (p.isLight) Color(0xFFEFF1F5L) else Color(0xFF11111BL)
    return if (p.isLight) lightColorScheme(
        background = Color(p.base), surface = Color(p.mantle), surfaceVariant = Color(p.s0), surfaceContainer = Color(p.mantle),
        surfaceContainerLow = Color(p.base), surfaceContainerHigh = Color(p.s1), surfaceContainerHighest = Color(p.s2),
        onBackground = Color(p.text), onSurface = Color(p.text), onSurfaceVariant = Color(p.sub),
        primary = primary, onPrimary = onPrimary, secondary = Color(p.teal), onSecondary = onPrimary,
        secondaryContainer = Color(p.s1), onSecondaryContainer = Color(p.text), error = Color(p.red),
        outline = Color(p.border), outlineVariant = Color(p.s0),
    ) else darkColorScheme(
        background = Color(p.base), surface = Color(p.mantle), surfaceVariant = Color(p.s0), surfaceContainer = Color(p.mantle),
        surfaceContainerLow = Color(p.base), surfaceContainerHigh = Color(p.s1), surfaceContainerHighest = Color(p.s2),
        onBackground = Color(p.text), onSurface = Color(p.text), onSurfaceVariant = Color(p.sub),
        primary = primary, onPrimary = onPrimary, secondary = Color(p.teal), onSecondary = onPrimary,
        secondaryContainer = Color(p.s1), onSecondaryContainer = Color(p.text), error = Color(p.red),
        outline = Color(p.border), outlineVariant = Color(p.s0),
    )
}

fun customColorScheme(cfg: CustomThemeConfig): androidx.compose.material3.ColorScheme {
    val d = ThemeColorMath.deriveColorRoles(cfg)
    return if (d.isLight) {
        lightColorScheme(
            background = Color(d.background),
            surface = Color(d.surface),
            surfaceVariant = Color(d.surfaceElevated),
            surfaceContainer = Color(d.surface),
            surfaceContainerLow = Color(d.background),
            surfaceContainerHigh = Color(d.surfaceElevated),
            surfaceContainerHighest = Color(d.surfaceHighest),
            onBackground = Color(d.text),
            onSurface = Color(d.text),
            onSurfaceVariant = Color(d.textMuted),
            primary = Color(d.primary),
            onPrimary = Color(d.onPrimary),
            secondary = Color(d.secondary),
            onSecondary = Color(d.onSecondary),
            secondaryContainer = Color(d.surfaceHighest),
            onSecondaryContainer = Color(d.text),
            error = Color(d.error),
            outline = Color(d.outline),
            outlineVariant = Color(d.outlineVariant),
        )
    } else {
        darkColorScheme(
            background = Color(d.background),
            surface = Color(d.surface),
            surfaceVariant = Color(d.surfaceElevated),
            surfaceContainer = Color(d.surface),
            surfaceContainerLow = Color(d.background),
            surfaceContainerHigh = Color(d.surfaceElevated),
            surfaceContainerHighest = Color(d.surfaceHighest),
            onBackground = Color(d.text),
            onSurface = Color(d.text),
            onSurfaceVariant = Color(d.textMuted),
            primary = Color(d.primary),
            onPrimary = Color(d.onPrimary),
            secondary = Color(d.secondary),
            onSecondary = Color(d.onSecondary),
            secondaryContainer = Color(d.surfaceHighest),
            onSecondaryContainer = Color(d.text),
            error = Color(d.error),
            outline = Color(d.outline),
            outlineVariant = Color(d.outlineVariant),
        )
    }
}

@Composable
fun AtlasTheme(settings: AtlasSettings, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.DARK, ThemeMode.MOCHA, ThemeMode.GRUVBOX, ThemeMode.TOKYO_NIGHT, ThemeMode.NORD,
        ThemeMode.DRACULA, ThemeMode.KANAGAWA, ThemeMode.ROSE_PINE, ThemeMode.EVERFOREST, ThemeMode.OXOCARBON -> true
        ThemeMode.LIGHT, ThemeMode.LATTE -> false
        ThemeMode.CUSTOM -> !ThemeColorMath.deriveColorRoles(settings.customTheme).isLight
    }
    val context = LocalContext.current
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (context as? Activity)?.window ?: (view.context as? Activity)?.window ?: return@SideEffect
            val lightBars = if (settings.ipodModeEnabled) {
                settings.ipodShellFinish == "silver" || settings.ipodShellFinish == "gold"
            } else {
                !useDark
            }
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = lightBars
                isAppearanceLightNavigationBars = lightBars
            }
        }
    }
    val dynamic = settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val scheme = when {
        settings.themeMode == ThemeMode.CUSTOM -> customColorScheme(settings.customTheme)
        // Presets win over dynamic (explicit user pick)
        settings.themeMode in listOf(ThemeMode.MOCHA, ThemeMode.LATTE, ThemeMode.GRUVBOX, ThemeMode.TOKYO_NIGHT, ThemeMode.NORD, ThemeMode.DRACULA, ThemeMode.KANAGAWA, ThemeMode.ROSE_PINE, ThemeMode.EVERFOREST, ThemeMode.OXOCARBON) -> presetColorScheme(settings.themeMode)
        dynamic && useDark -> dynamicDarkColorScheme(context)
        dynamic -> dynamicLightColorScheme(context)
        useDark -> AtlasDarkScheme
        else -> AtlasLightScheme
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = AtlasTypography,
        content = content,
    )
}
