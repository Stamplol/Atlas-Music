package com.atlas.music.di

import com.atlas.music.dsp.AorBSlot
import com.atlas.music.dsp.ImportedHeadphoneProfile
import com.atlas.music.dsp.StudioPresetConfig
import com.atlas.music.ui.theme.CustomThemeConfig
import com.atlas.music.util.ArtworkStyle
import com.atlas.music.util.CoverDisplayMode
import com.atlas.music.util.SortOption
import com.atlas.music.util.ThemeMode

data class AtlasSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val customTheme: CustomThemeConfig = CustomThemeConfig(),
    val savedCustomThemes: List<CustomThemeConfig> = emptyList(),
    val dynamicColor: Boolean = false,
    val artworkStyle: ArtworkStyle = ArtworkStyle.LARGE,
    val coverDisplayMode: CoverDisplayMode = CoverDisplayMode.REAL,
    val placeholderOverrideUris: Set<String> = emptySet(),
    val realOverrideUris: Set<String> = emptySet(),
    val fetchOnlineArtwork: Boolean = true,
    val defaultSort: SortOption = SortOption.TITLE,
    val gaplessEnabled: Boolean = true,
    val crossfadeEnabled: Boolean = false,
    val crossfadeSeconds: Int = 6,
    val equalizerEnabled: Boolean = true,
    val bassBoostEnabled: Boolean = false,
    val bassBoostStrength: Int = 60, // 0..100
    val normalizationEnabled: Boolean = false,
    val loudnessGainMb: Int = 400,
    val headphoneProfileId: String = "",
    val preampDb: Float = 0f,
    val autoHeadroomEnabled: Boolean = true,
    val virtualizerStrength: Int = 0, // 0..100 (soundstage width)
    val channelBalance: Float = 0f,   // -1f (Left) .. +1f (Right)
    val limiterEnabled: Boolean = true,
    val soundCheckWarmth: Float = 0f, // -1f (Bright) .. +1f (Warm)
    val soundCheckPunch: Float = 0f,  // -1f (Relaxed) .. +1f (Punchy)
    val studioActiveSlot: AorBSlot = AorBSlot.A,
    val studioSlotA: StudioPresetConfig = StudioPresetConfig(profileName = "Slot A"),
    val studioSlotB: StudioPresetConfig = StudioPresetConfig(profileName = "Slot B"),
    val perOutputProfilesEnabled: Boolean = true,
    val deviceProfiles: Map<String, StudioPresetConfig> = emptyMap(),
    val importedHeadphones: List<ImportedHeadphoneProfile> = emptyList(),
    val playbackSpeed: Float = 1.0f,
    val ipodModeEnabled: Boolean = false,
    val ipodModeUnlocked: Boolean = false,
    val ipodShellFinish: String = "silver",
    val ipodClickSound: Boolean = true,
    val sleepTimerDefaultMinutes: Int = 30,
    val excludedFolders: Set<String> = emptySet(),
    val musicFolderUri: String = "", // SAF tree URI; empty = automatic (MediaStore everywhere)
    val musicFolderName: String = "",
    val musicFolderOnly: Boolean = true, // when custom folder set, limit scan to it
    val downloadFormat: String = "opus",   // opus | m4a | best
    val downloadDestinationUri: String = "", // SAF tree URI; empty = MediaStore Music/Atlas Music
    val downloadConcurrency: Int = 3,    // 1..4 parallel downloads
    val autoImportDownloads: Boolean = true,
    val authorizedDownloadConfirmed: Boolean = false,
    val autoCheckYtdlpUpdates: Boolean = true,
    val diagnosticsEnabled: Boolean = false,
    val libraryIncludesUnsupported: Boolean = false,
    val backgroundMode: String = "wave",
    val backgroundDensity: Int = 45,
    val backgroundSpeed: Int = 55,
    val backgroundTrail: Int = 72,
    val backgroundReact: Boolean = true,
    val sortAlgo: String = "random",
    val pomodoroFocusMinutes: Int = 25,
    val pomodoroBreakMinutes: Int = 5,
    val pomodoroSyncPlayback: Boolean = true,
    val sleepTimerEndOfTrack: Boolean = false,
) {
    val activeStudioConfig: StudioPresetConfig
        get() = if (studioActiveSlot == AorBSlot.B) studioSlotB else studioSlotA

    fun preferPlaceholderFor(trackUri: String): Boolean = when (coverDisplayMode) {
        CoverDisplayMode.PLACEHOLDER -> trackUri !in realOverrideUris
        CoverDisplayMode.REAL -> trackUri in placeholderOverrideUris
    }
}

object AtlasKeys {
    const val QUEUE_IDS = "playback_queue_ids"
    const val QUEUE_INDEX = "playback_queue_index"
    const val POSITION_MS = "playback_position_ms"
    const val QUEUE_TITLE_HINT = "playback_queue_hint"
    const val YTDLP_UPDATE_NOTICE = "ytdlp_update_notice_version"
    const val LAST_SCAN_MS = "library_last_scan_ms"
}
