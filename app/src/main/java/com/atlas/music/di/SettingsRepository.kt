package com.atlas.music.di

import android.content.Context
import android.content.Intent

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.atlas.music.dsp.AorBSlot
import com.atlas.music.dsp.ImportedHeadphoneProfile
import com.atlas.music.dsp.StudioConfigCodec
import com.atlas.music.dsp.StudioPresetConfig
import com.atlas.music.ui.theme.CustomThemeCodec
import com.atlas.music.ui.theme.CustomThemeConfig
import com.atlas.music.util.ArtworkStyle
import com.atlas.music.util.CoverDisplayMode
import com.atlas.music.util.SortOption
import com.atlas.music.util.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "atlas_settings")

class SettingsRepository(private val context: Context) {
    private val store = context.settingsDataStore

    private object K {
        val THEME = stringPreferencesKey("theme_mode")
        val DYNAMIC = booleanPreferencesKey("dynamic_color")
        val ARTWORK = stringPreferencesKey("artwork_style")
        val COVER_DISPLAY_MODE = stringPreferencesKey("cover_display_mode")
        val PLACEHOLDER_URIS = stringSetPreferencesKey("cover_placeholder_uris")
        val REAL_URIS = stringSetPreferencesKey("cover_real_uris")
        val FETCH_ONLINE_ART = booleanPreferencesKey("fetch_online_artwork")
        val SORT = stringPreferencesKey("default_sort")
        val GAPLESS = booleanPreferencesKey("gapless_enabled")
        val CROSSFADE = booleanPreferencesKey("crossfade_enabled")
        val CROSSFADE_SECS = intPreferencesKey("crossfade_seconds")
        val EQ = booleanPreferencesKey("equalizer_enabled")
        val BASS = booleanPreferencesKey("bass_boost_enabled")
        val BASS_STRENGTH = intPreferencesKey("bass_boost_strength")
        val NORMALIZE = booleanPreferencesKey("normalization_enabled")
        val LOUDNESS_GAIN_MB = intPreferencesKey("loudness_gain_mb")
        val HP_PROFILE = stringPreferencesKey("headphone_profile_id")
        val PREAMP_DB = floatPreferencesKey("preamp_db")
        val AUTO_HEADROOM = booleanPreferencesKey("auto_headroom_enabled")
        val VIRTUALIZER_STRENGTH = intPreferencesKey("virtualizer_strength")
        val CHANNEL_BALANCE = floatPreferencesKey("channel_balance")
        val LIMITER = booleanPreferencesKey("limiter_enabled")
        val SC_WARMTH = floatPreferencesKey("sound_check_warmth")
        val SC_PUNCH = floatPreferencesKey("sound_check_punch")
        val STUDIO_SLOT = stringPreferencesKey("studio_active_slot")
        val STUDIO_A = stringPreferencesKey("studio_slot_a")
        val STUDIO_B = stringPreferencesKey("studio_slot_b")
        val PER_OUTPUT_PROFILES = booleanPreferencesKey("per_output_profiles_enabled")
        val DEVICE_PROFILES = stringPreferencesKey("studio_device_profiles")
        val IMPORTED_HEADPHONES = stringPreferencesKey("studio_imported_headphones")
        val AUTH_DOWNLOAD_CONFIRMED = booleanPreferencesKey("authorized_download_confirmed")
        val SPEED = floatPreferencesKey("playback_speed")
        val IPOD_ENABLED = booleanPreferencesKey("ipod_mode_enabled")
        val IPOD_UNLOCKED = booleanPreferencesKey("ipod_mode_unlocked")
        val IPOD_FINISH = stringPreferencesKey("ipod_shell_finish")
        val IPOD_CLICK = booleanPreferencesKey("ipod_click_sound")
        val SLEEP_MIN = intPreferencesKey("sleep_timer_default_minutes")
        val EXCLUDED = stringSetPreferencesKey("excluded_folders")
        val MUSIC_FOLDER_URI = stringPreferencesKey("music_folder_uri")
        val MUSIC_FOLDER_NAME = stringPreferencesKey("music_folder_name")
        val MUSIC_FOLDER_ONLY = booleanPreferencesKey("music_folder_only")
        val DL_FORMAT = stringPreferencesKey("download_format")
        val DL_DEST = stringPreferencesKey("download_destination_uri")
        val DL_CONCURRENCY = intPreferencesKey("download_concurrency")
        val AUTO_IMPORT = booleanPreferencesKey("auto_import_downloads")
        val AUTO_YTDLP = booleanPreferencesKey("auto_check_ytdlp")
        val DIAGNOSTICS = booleanPreferencesKey("diagnostics_enabled")
        val BG_MODE = stringPreferencesKey("background_mode")
        val BG_DENSITY = intPreferencesKey("background_density")
        val BG_SPEED = intPreferencesKey("background_speed")
        val BG_TRAIL = intPreferencesKey("background_trail")
        val BG_REACT = booleanPreferencesKey("background_react")
        val SORT_ALGO = stringPreferencesKey("sort_algo")
        val INCLUDE_UNSUPPORTED = booleanPreferencesKey("library_include_unsupported")
        val EQ_BANDS = stringPreferencesKey("equalizer_band_gains") // comma-separated mB
        val POMODORO_FOCUS = intPreferencesKey("pomodoro_focus_minutes")
        val POMODORO_BREAK = intPreferencesKey("pomodoro_break_minutes")
        val POMODORO_SYNC = booleanPreferencesKey("pomodoro_sync_playback")
        val QUEUE_IDS = stringPreferencesKey(AtlasKeys.QUEUE_IDS)
        val QUEUE_INDEX = intPreferencesKey(AtlasKeys.QUEUE_INDEX)
        val POSITION_MS = longPreferencesKey(AtlasKeys.POSITION_MS)
        val QUEUE_HINT = stringPreferencesKey(AtlasKeys.QUEUE_TITLE_HINT)
        val YTDLP_NOTICE = stringPreferencesKey(AtlasKeys.YTDLP_UPDATE_NOTICE)
        val LAST_SCAN = longPreferencesKey(AtlasKeys.LAST_SCAN_MS)
        val SLEEP_END_AT = longPreferencesKey("sleep_timer_end_at")
        val SLEEP_END_OF_TRACK = booleanPreferencesKey("sleep_timer_end_of_track")
        val CUSTOM_THEME = stringPreferencesKey("custom_theme_config")
        val SAVED_CUSTOM_THEMES = stringPreferencesKey("saved_custom_themes")
    }

    val settings: Flow<AtlasSettings> = store.data.map { p ->
        AtlasSettings(
            themeMode = ThemeMode.fromKey(p[K.THEME]),
            customTheme = CustomThemeCodec.decodeTheme(p[K.CUSTOM_THEME]) ?: CustomThemeConfig(),
            savedCustomThemes = CustomThemeCodec.decodeSavedList(p[K.SAVED_CUSTOM_THEMES]),
            dynamicColor = p[K.DYNAMIC] ?: false,
            artworkStyle = ArtworkStyle.entries.firstOrNull { it.name == p[K.ARTWORK] } ?: ArtworkStyle.LARGE,
            coverDisplayMode = CoverDisplayMode.fromKey(p[K.COVER_DISPLAY_MODE]),
            placeholderOverrideUris = p[K.PLACEHOLDER_URIS] ?: emptySet(),
            realOverrideUris = p[K.REAL_URIS] ?: emptySet(),
            fetchOnlineArtwork = p[K.FETCH_ONLINE_ART] ?: true,
            defaultSort = SortOption.fromKey(p[K.SORT]),
            gaplessEnabled = p[K.GAPLESS] ?: true,
            crossfadeEnabled = p[K.CROSSFADE] ?: false,
            crossfadeSeconds = (p[K.CROSSFADE_SECS] ?: 6).coerceIn(2, 12),
            equalizerEnabled = p[K.EQ] ?: true,
            bassBoostEnabled = p[K.BASS] ?: false,
            bassBoostStrength = (p[K.BASS_STRENGTH] ?: 60).coerceIn(0, 100),
            normalizationEnabled = p[K.NORMALIZE] ?: false,
            loudnessGainMb = (p[K.LOUDNESS_GAIN_MB] ?: 400).coerceIn(0, 1000),
            headphoneProfileId = p[K.HP_PROFILE] ?: "",
            preampDb = (p[K.PREAMP_DB] ?: 0f).coerceIn(-12f, 6f),
            autoHeadroomEnabled = p[K.AUTO_HEADROOM] ?: true,
            virtualizerStrength = (p[K.VIRTUALIZER_STRENGTH] ?: 0).coerceIn(0, 100),
            channelBalance = (p[K.CHANNEL_BALANCE] ?: 0f).coerceIn(-1f, 1f),
            limiterEnabled = p[K.LIMITER] ?: true,
            soundCheckWarmth = (p[K.SC_WARMTH] ?: 0f).coerceIn(-1f, 1f),
            soundCheckPunch = (p[K.SC_PUNCH] ?: 0f).coerceIn(-1f, 1f),
            studioActiveSlot = if (p[K.STUDIO_SLOT] == AorBSlot.B.name) AorBSlot.B else AorBSlot.A,
            studioSlotA = StudioConfigCodec.decodeConfig(p[K.STUDIO_A]) ?: StudioPresetConfig(
                profileName = "Slot A",
                headphoneProfileId = p[K.HP_PROFILE] ?: "",
                preampDb = (p[K.PREAMP_DB] ?: 0f).coerceIn(-12f, 6f),
                autoHeadroomEnabled = p[K.AUTO_HEADROOM] ?: true,
                virtualizerStrength = (p[K.VIRTUALIZER_STRENGTH] ?: 0).coerceIn(0, 100),
                channelBalance = (p[K.CHANNEL_BALANCE] ?: 0f).coerceIn(-1f, 1f),
                bassBoostEnabled = p[K.BASS] ?: false,
                bassBoostStrength = (p[K.BASS_STRENGTH] ?: 60).coerceIn(0, 100),
                loudnessEnabled = p[K.NORMALIZE] ?: false,
                limiterEnabled = p[K.LIMITER] ?: true,
                soundCheckWarmth = (p[K.SC_WARMTH] ?: 0f).coerceIn(-1f, 1f),
                soundCheckPunch = (p[K.SC_PUNCH] ?: 0f).coerceIn(-1f, 1f),
            ),
            studioSlotB = StudioConfigCodec.decodeConfig(p[K.STUDIO_B]) ?: StudioPresetConfig(profileName = "Slot B"),
            perOutputProfilesEnabled = p[K.PER_OUTPUT_PROFILES] ?: true,
            deviceProfiles = StudioConfigCodec.decodeDeviceMap(p[K.DEVICE_PROFILES]),
            importedHeadphones = StudioConfigCodec.decodeHeadphoneList(p[K.IMPORTED_HEADPHONES]),
            playbackSpeed = (p[K.SPEED] ?: 1.0f).coerceIn(0.5f, 2.0f),
            ipodModeEnabled = p[K.IPOD_ENABLED] ?: false,
            ipodModeUnlocked = p[K.IPOD_UNLOCKED] ?: false,
            ipodShellFinish = p[K.IPOD_FINISH] ?: "silver",
            ipodClickSound = p[K.IPOD_CLICK] ?: true,
            sleepTimerDefaultMinutes = (p[K.SLEEP_MIN] ?: 30).coerceIn(5, 180),
            excludedFolders = p[K.EXCLUDED] ?: emptySet(),
            musicFolderUri = p[K.MUSIC_FOLDER_URI] ?: "",
            musicFolderName = p[K.MUSIC_FOLDER_NAME] ?: "",
            musicFolderOnly = p[K.MUSIC_FOLDER_ONLY] ?: true,
            downloadFormat = p[K.DL_FORMAT] ?: "opus",
            downloadDestinationUri = p[K.DL_DEST] ?: "",
            downloadConcurrency = (p[K.DL_CONCURRENCY] ?: 3).coerceIn(1, 4),
            autoImportDownloads = p[K.AUTO_IMPORT] ?: true,
            authorizedDownloadConfirmed = p[K.AUTH_DOWNLOAD_CONFIRMED] ?: false,
            autoCheckYtdlpUpdates = p[K.AUTO_YTDLP] ?: true,
            diagnosticsEnabled = p[K.DIAGNOSTICS] ?: false,
            libraryIncludesUnsupported = p[K.INCLUDE_UNSUPPORTED] ?: false,
            backgroundMode = p[K.BG_MODE] ?: "wave",
            backgroundDensity = (p[K.BG_DENSITY] ?: 45).coerceIn(1, 100),
            backgroundSpeed = (p[K.BG_SPEED] ?: 55).coerceIn(1, 100),
            backgroundTrail = (p[K.BG_TRAIL] ?: 72).coerceIn(1, 95),
            backgroundReact = p[K.BG_REACT] ?: true,
            sortAlgo = p[K.SORT_ALGO] ?: "random",
            sleepTimerEndOfTrack = p[K.SLEEP_END_OF_TRACK] ?: false,
            pomodoroFocusMinutes = (p[K.POMODORO_FOCUS] ?: 25).coerceIn(5, 180),
            pomodoroBreakMinutes = (p[K.POMODORO_BREAK] ?: 5).coerceIn(1, 60),
            pomodoroSyncPlayback = p[K.POMODORO_SYNC] ?: true,
        )
    }

    private fun readSlotConfig(p: androidx.datastore.preferences.core.Preferences, slot: AorBSlot): StudioPresetConfig {
        val raw = if (slot == AorBSlot.B) p[K.STUDIO_B] else p[K.STUDIO_A]
        return StudioConfigCodec.decodeConfig(raw) ?: StudioPresetConfig(
            profileName = if (slot == AorBSlot.B) "Slot B" else "Slot A",
            headphoneProfileId = if (slot == AorBSlot.A) (p[K.HP_PROFILE] ?: "") else "",
            preampDb = if (slot == AorBSlot.A) (p[K.PREAMP_DB] ?: 0f).coerceIn(-12f, 6f) else 0f,
            autoHeadroomEnabled = p[K.AUTO_HEADROOM] ?: true,
            virtualizerStrength = if (slot == AorBSlot.A) (p[K.VIRTUALIZER_STRENGTH] ?: 0).coerceIn(0, 100) else 0,
            channelBalance = if (slot == AorBSlot.A) (p[K.CHANNEL_BALANCE] ?: 0f).coerceIn(-1f, 1f) else 0f,
            bassBoostEnabled = if (slot == AorBSlot.A) (p[K.BASS] ?: false) else false,
            bassBoostStrength = p[K.BASS_STRENGTH] ?: 60,
            loudnessEnabled = if (slot == AorBSlot.A) (p[K.NORMALIZE] ?: false) else false,
            limiterEnabled = p[K.LIMITER] ?: true,
            soundCheckWarmth = if (slot == AorBSlot.A) (p[K.SC_WARMTH] ?: 0f).coerceIn(-1f, 1f) else 0f,
            soundCheckPunch = if (slot == AorBSlot.A) (p[K.SC_PUNCH] ?: 0f).coerceIn(-1f, 1f) else 0f,
        )
    }

    private fun writeConfigMirrors(
        m: androidx.datastore.preferences.core.MutablePreferences,
        slot: AorBSlot,
        cfg: StudioPresetConfig,
    ) {
        val encoded = StudioConfigCodec.encodeConfig(cfg)
        if (slot == AorBSlot.B) m[K.STUDIO_B] = encoded else m[K.STUDIO_A] = encoded
        m[K.HP_PROFILE] = cfg.headphoneProfileId
        m[K.PREAMP_DB] = cfg.preampDb.coerceIn(-12f, 6f)
        m[K.AUTO_HEADROOM] = cfg.autoHeadroomEnabled
        m[K.VIRTUALIZER_STRENGTH] = cfg.virtualizerStrength.coerceIn(0, 100)
        m[K.CHANNEL_BALANCE] = cfg.channelBalance.coerceIn(-1f, 1f)
        m[K.BASS] = cfg.bassBoostEnabled
        m[K.BASS_STRENGTH] = cfg.bassBoostStrength.coerceIn(0, 100)
        m[K.NORMALIZE] = cfg.loudnessEnabled
        m[K.LIMITER] = cfg.limiterEnabled
        m[K.SC_WARMTH] = cfg.soundCheckWarmth.coerceIn(-1f, 1f)
        m[K.SC_PUNCH] = cfg.soundCheckPunch.coerceIn(-1f, 1f)
    }

    suspend fun updateActiveStudioConfig(transform: (StudioPresetConfig) -> StudioPresetConfig) = store.edit { p ->
        val slot = if (p[K.STUDIO_SLOT] == AorBSlot.B.name) AorBSlot.B else AorBSlot.A
        val next = transform(readSlotConfig(p, slot))
        writeConfigMirrors(p, slot, next)
    }

    suspend fun setActiveStudioSlot(slot: AorBSlot) = store.edit { p ->
        p[K.STUDIO_SLOT] = slot.name
        val activeCfg = readSlotConfig(p, slot)
        writeConfigMirrors(p, slot, activeCfg)
    }

    suspend fun copyActiveSlotToOther() = store.edit { p ->
        val slot = if (p[K.STUDIO_SLOT] == AorBSlot.B.name) AorBSlot.B else AorBSlot.A
        val other = if (slot == AorBSlot.A) AorBSlot.B else AorBSlot.A
        val current = readSlotConfig(p, slot)
        val copied = current.copy(profileName = if (other == AorBSlot.B) "Slot B" else "Slot A")
        val enc = StudioConfigCodec.encodeConfig(copied)
        if (other == AorBSlot.B) p[K.STUDIO_B] = enc else p[K.STUDIO_A] = enc
    }

    suspend fun setPerOutputProfilesEnabled(enabled: Boolean) = store.edit { it[K.PER_OUTPUT_PROFILES] = enabled }

    suspend fun saveActiveStudioForOutput(deviceKey: String, displayName: String) = store.edit { p ->
        val slot = if (p[K.STUDIO_SLOT] == AorBSlot.B.name) AorBSlot.B else AorBSlot.A
        val activeCfg = readSlotConfig(p, slot).copy(profileName = displayName)
        val map = StudioConfigCodec.decodeDeviceMap(p[K.DEVICE_PROFILES]).toMutableMap()
        map[deviceKey] = activeCfg
        p[K.DEVICE_PROFILES] = StudioConfigCodec.encodeDeviceMap(map)
    }

    suspend fun applySavedOutputProfileIfPresent(deviceKey: String): Boolean {
        var applied = false
        store.edit { p ->
            val map = StudioConfigCodec.decodeDeviceMap(p[K.DEVICE_PROFILES])
            val saved = map[deviceKey] ?: return@edit
            val slot = if (p[K.STUDIO_SLOT] == AorBSlot.B.name) AorBSlot.B else AorBSlot.A
            writeConfigMirrors(p, slot, saved)
            applied = true
        }
        return applied
    }

    suspend fun deleteOutputProfile(deviceKey: String) = store.edit { p ->
        val map = StudioConfigCodec.decodeDeviceMap(p[K.DEVICE_PROFILES]).toMutableMap()
        map.remove(deviceKey)
        p[K.DEVICE_PROFILES] = StudioConfigCodec.encodeDeviceMap(map)
    }

    suspend fun addImportedHeadphone(profile: ImportedHeadphoneProfile) = store.edit { p ->
        val existing = StudioConfigCodec.decodeHeadphoneList(p[K.IMPORTED_HEADPHONES])
            .filterNot { it.id == profile.id }
        p[K.IMPORTED_HEADPHONES] = StudioConfigCodec.encodeHeadphoneList(listOf(profile) + existing)
        val slot = if (p[K.STUDIO_SLOT] == AorBSlot.B.name) AorBSlot.B else AorBSlot.A
        val next = readSlotConfig(p, slot).copy(headphoneProfileId = "", customHeadphone = profile)
        writeConfigMirrors(p, slot, next)
    }

    suspend fun removeImportedHeadphone(id: String) = store.edit { p ->
        val existing = StudioConfigCodec.decodeHeadphoneList(p[K.IMPORTED_HEADPHONES])
            .filterNot { it.id == id }
        p[K.IMPORTED_HEADPHONES] = StudioConfigCodec.encodeHeadphoneList(existing)
    }

    suspend fun setAuthorizedDownloadConfirmed(confirmed: Boolean) = store.edit { it[K.AUTH_DOWNLOAD_CONFIRMED] = confirmed }

    suspend fun setTheme(mode: ThemeMode) = store.edit { it[K.THEME] = mode.name }
    suspend fun setCustomTheme(config: CustomThemeConfig, activate: Boolean = true) = store.edit { p ->
        p[K.CUSTOM_THEME] = CustomThemeCodec.encodeTheme(config)
        if (activate) p[K.THEME] = ThemeMode.CUSTOM.name
    }

    suspend fun saveCustomThemePreset(config: CustomThemeConfig, activate: Boolean = true) = store.edit { p ->
        val normalized = config.copy(
            id = CustomThemeCodec.sanitizeId(config.id),
            name = CustomThemeCodec.sanitizeName(config.name),
        )
        val existing = CustomThemeCodec.decodeSavedList(p[K.SAVED_CUSTOM_THEMES])
            .filterNot { it.id == normalized.id }
        val updated = (listOf(normalized) + existing).take(CustomThemeCodec.MAX_SAVED_THEMES)
        p[K.SAVED_CUSTOM_THEMES] = CustomThemeCodec.encodeSavedList(updated)
        p[K.CUSTOM_THEME] = CustomThemeCodec.encodeTheme(normalized)
        if (activate) p[K.THEME] = ThemeMode.CUSTOM.name
    }

    suspend fun deleteSavedCustomTheme(id: String) = store.edit { p ->
        val existing = CustomThemeCodec.decodeSavedList(p[K.SAVED_CUSTOM_THEMES])
            .filterNot { it.id == id }
        p[K.SAVED_CUSTOM_THEMES] = CustomThemeCodec.encodeSavedList(existing)
    }

    suspend fun setDynamicColor(enabled: Boolean) = store.edit { it[K.DYNAMIC] = enabled }
    suspend fun setArtworkStyle(style: ArtworkStyle) = store.edit { it[K.ARTWORK] = style.name }
    suspend fun setCoverDisplayMode(mode: CoverDisplayMode) = store.edit { p ->
        p[K.COVER_DISPLAY_MODE] = mode.name
        p[K.PLACEHOLDER_URIS] = emptySet()
        p[K.REAL_URIS] = emptySet()
    }

    suspend fun setTrackPreferPlaceholder(trackUri: String, preferPlaceholder: Boolean) = store.edit { p ->
        applyTrackCoverOverride(p, trackUri, preferPlaceholder)
    }

    suspend fun toggleTrackCoverOverride(trackUri: String) = store.edit { p ->
        val mode = CoverDisplayMode.fromKey(p[K.COVER_DISPLAY_MODE])
        val currentlyPlaceholder = when (mode) {
            CoverDisplayMode.PLACEHOLDER -> trackUri !in (p[K.REAL_URIS] ?: emptySet())
            CoverDisplayMode.REAL -> trackUri in (p[K.PLACEHOLDER_URIS] ?: emptySet())
        }
        applyTrackCoverOverride(p, trackUri, !currentlyPlaceholder)
    }

    private fun applyTrackCoverOverride(
        p: androidx.datastore.preferences.core.MutablePreferences,
        trackUri: String,
        preferPlaceholder: Boolean,
    ) {
        val mode = CoverDisplayMode.fromKey(p[K.COVER_DISPLAY_MODE])
        val ph = (p[K.PLACEHOLDER_URIS] ?: emptySet()).toMutableSet()
        val real = (p[K.REAL_URIS] ?: emptySet()).toMutableSet()
        if (mode == CoverDisplayMode.REAL) {
            real.remove(trackUri)
            if (preferPlaceholder) ph.add(trackUri) else ph.remove(trackUri)
        } else {
            ph.remove(trackUri)
            if (preferPlaceholder) real.remove(trackUri) else real.add(trackUri)
        }
        p[K.PLACEHOLDER_URIS] = ph
        p[K.REAL_URIS] = real
    }

    suspend fun setFetchOnlineArtwork(enabled: Boolean) = store.edit { it[K.FETCH_ONLINE_ART] = enabled }
    suspend fun setDefaultSort(sort: SortOption) = store.edit { it[K.SORT] = sort.name }
    suspend fun setGapless(enabled: Boolean) = store.edit { it[K.GAPLESS] = enabled }
    suspend fun setCrossfade(enabled: Boolean) = store.edit { it[K.CROSSFADE] = enabled }
    suspend fun setCrossfadeSeconds(seconds: Int) = store.edit { it[K.CROSSFADE_SECS] = seconds.coerceIn(2, 12) }
    suspend fun setEqualizer(enabled: Boolean) = store.edit { it[K.EQ] = enabled }
    suspend fun setBassBoost(enabled: Boolean) = updateActiveStudioConfig { it.copy(bassBoostEnabled = enabled) }
    suspend fun setNormalization(enabled: Boolean) = updateActiveStudioConfig { it.copy(loudnessEnabled = enabled) }
    suspend fun setBassBoostStrength(strength: Int) = updateActiveStudioConfig { it.copy(bassBoostStrength = strength.coerceIn(0, 100)) }
    suspend fun setLoudnessGainMb(gainMb: Int) = store.edit { it[K.LOUDNESS_GAIN_MB] = gainMb.coerceIn(0, 1000) }
    suspend fun setHeadphoneProfile(id: String) = updateActiveStudioConfig {
        it.copy(headphoneProfileId = id, customHeadphone = if (id.isBlank()) null else it.customHeadphone.takeIf { ch -> ch?.id == id })
    }
    suspend fun setPreampDb(db: Float) = updateActiveStudioConfig { it.copy(preampDb = db.coerceIn(-12f, 6f)) }
    suspend fun setAutoHeadroom(enabled: Boolean) = updateActiveStudioConfig { it.copy(autoHeadroomEnabled = enabled) }
    suspend fun setVirtualizerStrength(strength: Int) = updateActiveStudioConfig { it.copy(virtualizerStrength = strength.coerceIn(0, 100)) }
    suspend fun setChannelBalance(balance: Float) = updateActiveStudioConfig { it.copy(channelBalance = balance.coerceIn(-1f, 1f)) }
    suspend fun setLimiterEnabled(enabled: Boolean) = updateActiveStudioConfig { it.copy(limiterEnabled = enabled) }
    suspend fun setSoundCheck(warmth: Float, punch: Float) = updateActiveStudioConfig {
        it.copy(soundCheckWarmth = warmth.coerceIn(-1f, 1f), soundCheckPunch = punch.coerceIn(-1f, 1f))
    }
    suspend fun setIpodModeEnabled(enabled: Boolean) = store.edit {
        it[K.IPOD_ENABLED] = enabled
        if (enabled) it[K.IPOD_UNLOCKED] = true
    }
    suspend fun setIpodShellFinish(finish: String) = store.edit { it[K.IPOD_FINISH] = finish }
    suspend fun setIpodClickSound(enabled: Boolean) = store.edit { it[K.IPOD_CLICK] = enabled }
    suspend fun resetAudio() = store.edit {
        val slot = if (it[K.STUDIO_SLOT] == AorBSlot.B.name) AorBSlot.B else AorBSlot.A
        it[K.EQ] = false
        it[K.EQ_BANDS] = ""
        it[K.CROSSFADE] = false
        it[K.SPEED] = 1.0f
        it[K.LOUDNESS_GAIN_MB] = 400
        writeConfigMirrors(it, slot, StudioPresetConfig(profileName = if (slot == AorBSlot.B) "Slot B" else "Slot A"))
    }
    suspend fun setPlaybackSpeed(speed: Float) = store.edit { it[K.SPEED] = speed.coerceIn(0.5f, 2.0f) }
    suspend fun setSleepTimerDefault(minutes: Int) = store.edit { it[K.SLEEP_MIN] = minutes.coerceIn(5, 180) }
    suspend fun setExcludedFolders(folders: Set<String>) = store.edit { it[K.EXCLUDED] = folders }
    suspend fun setMusicFolder(uri: String, name: String) {
        val old = store.data.first()[K.MUSIC_FOLDER_URI]
        if (old != null && old != uri) releasePersistableUriPermission(old)
        store.edit { it[K.MUSIC_FOLDER_URI] = uri; it[K.MUSIC_FOLDER_NAME] = name }
    }
    suspend fun clearMusicFolder() {
        val old = store.data.first()[K.MUSIC_FOLDER_URI]
        store.edit { it.remove(K.MUSIC_FOLDER_URI); it.remove(K.MUSIC_FOLDER_NAME) }
        releasePersistableUriPermission(old)
    }
    suspend fun setMusicFolderOnly(enabled: Boolean) = store.edit { it[K.MUSIC_FOLDER_ONLY] = enabled }
    suspend fun setDownloadFormat(format: String) = store.edit { it[K.DL_FORMAT] = format }
    suspend fun setDownloadConcurrency(concurrency: Int) = store.edit { it[K.DL_CONCURRENCY] = concurrency.coerceIn(1, 4) }
    suspend fun setDownloadDestinationUri(uri: String) {
        val old = store.data.first()[K.DL_DEST]
        if (old != null && old != uri) releasePersistableUriPermission(old)
        store.edit { it[K.DL_DEST] = uri }
    }
    suspend fun setAutoImportDownloads(enabled: Boolean) = store.edit { it[K.AUTO_IMPORT] = enabled }
    suspend fun setAutoCheckYtdlp(enabled: Boolean) = store.edit { it[K.AUTO_YTDLP] = enabled }
    suspend fun setDiagnostics(enabled: Boolean) = store.edit { it[K.DIAGNOSTICS] = enabled }
    suspend fun setBackgroundMode(id: String) = store.edit { it[K.BG_MODE] = id }
    suspend fun setBackgroundDensity(v: Int) = store.edit { it[K.BG_DENSITY] = v.coerceIn(1, 100) }
    suspend fun setBackgroundSpeed(v: Int) = store.edit { it[K.BG_SPEED] = v.coerceIn(1, 100) }
    suspend fun setBackgroundTrail(v: Int) = store.edit { it[K.BG_TRAIL] = v.coerceIn(1, 95) }
    suspend fun setBackgroundReact(enabled: Boolean) = store.edit { it[K.BG_REACT] = enabled }
    suspend fun setSortAlgo(id: String) = store.edit { it[K.SORT_ALGO] = id }
    suspend fun setPomodoroFocus(minutes: Int) = store.edit { it[K.POMODORO_FOCUS] = minutes.coerceIn(5, 180) }
    suspend fun setPomodoroBreak(minutes: Int) = store.edit { it[K.POMODORO_BREAK] = minutes.coerceIn(1, 60) }
    suspend fun setPomodoroSync(enabled: Boolean) = store.edit { it[K.POMODORO_SYNC] = enabled }
    suspend fun setIncludeUnsupported(enabled: Boolean) = store.edit { it[K.INCLUDE_UNSUPPORTED] = enabled }

    /** Equalizer band gains in millibels, one per band, comma-separated. */
    val equalizerBands: Flow<List<Int>> = store.data.map { p ->
        p[K.EQ_BANDS]?.split(',')?.mapNotNull { it.trim().toIntOrNull() } ?: emptyList()
    }

    suspend fun setEqualizerBands(gainsMb: List<Int>) =
        store.edit { it[K.EQ_BANDS] = gainsMb.joinToString(",") }

    // ---- Playback state persistence (queue + position) ----

    data class SavedQueue(val ids: List<Long>, val index: Int, val positionMs: Long, val hint: String?)

    suspend fun saveQueue(ids: List<Long>, index: Int, positionMs: Long, hint: String? = null) =
        store.edit {
            it[K.QUEUE_IDS] = ids.joinToString(",")
            it[K.QUEUE_INDEX] = index
            it[K.POSITION_MS] = positionMs
            if (hint != null) it[K.QUEUE_HINT] = hint
        }

    suspend fun loadQueue(): SavedQueue? {
        val p = store.data.first()
        val idsRaw = p[K.QUEUE_IDS] ?: return null
        val ids = idsRaw.split(',').mapNotNull { it.trim().toLongOrNull() }
        if (ids.isEmpty()) return null
        return SavedQueue(ids, p[K.QUEUE_INDEX] ?: 0, p[K.POSITION_MS] ?: 0L, p[K.QUEUE_HINT])
    }

    suspend fun clearSavedQueue() = store.edit {
        it.remove(K.QUEUE_IDS); it.remove(K.QUEUE_INDEX); it.remove(K.POSITION_MS); it.remove(K.QUEUE_HINT)
    }

    suspend fun setYtdlpUpdateNotice(version: String?) =
        store.edit { if (version == null) it.remove(K.YTDLP_NOTICE) else it[K.YTDLP_NOTICE] = version }

    suspend fun ytdlpUpdateNotice(): String? = store.data.first()[K.YTDLP_NOTICE]

    suspend fun setLastScanMs(ms: Long) = store.edit { it[K.LAST_SCAN] = ms }

    suspend fun saveSleepTimerEndAt(endAt: Long) = store.edit { it[K.SLEEP_END_AT] = endAt }
    suspend fun clearSleepTimerSaved() = store.edit { it.remove(K.SLEEP_END_AT) }
    suspend fun sleepTimerSaved(): Long = store.data.first()[K.SLEEP_END_AT] ?: 0L
    suspend fun setSleepTimerEndOfTrack(enabled: Boolean) = store.edit { it[K.SLEEP_END_OF_TRACK] = enabled }


    suspend fun releasePersistableUriPermission(uriString: String?) {
        if (uriString.isNullOrBlank()) return
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                android.net.Uri.parse(uriString),
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }.onFailure { android.util.Log.w("AtlasSettings", "releasePersistableUriPermission failed", it) }
    }
    val lastScanMs: Flow<Long> = store.data.map { it[K.LAST_SCAN] ?: 0L }
}
