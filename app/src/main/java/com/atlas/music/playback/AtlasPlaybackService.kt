@file:Suppress("DEPRECATION")

package com.atlas.music.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.LibraryResult
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.atlas.music.MainActivity
import com.atlas.music.R
import com.atlas.music.data.db.TrackEntity
import com.atlas.music.di.ServiceLocator
import com.atlas.music.dsp.AtlasDspAudioProcessor
import com.atlas.music.dsp.OutputProfileKeys
import com.atlas.music.dsp.OutputRouteIdentity
import com.atlas.music.util.AudioOutput
import com.atlas.music.util.OutputKind
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Background playback engine as a MediaLibraryService. Owns the ExoPlayer, the
 * media session, a small browsable library tree (Android Auto / lock-screen resume),
 * the boundary crossfade, gapless playlist behavior, and system audio effects.
 * UI talks to this only through a MediaController.
 */
class AtlasPlaybackService : MediaLibraryService() {

        @Volatile private var lastMediaItemId: String? = null
    companion object {
        /** Exposed so the UI knows whether PCM/DSP effects are live. */
        val EffectsStatus = kotlinx.coroutines.flow.MutableStateFlow<Boolean?>(true)
        /** True when full Parametric EQ / AutoEQ / Crossfeed / True-Peak DSP engine is active in ExoPlayer. */
        val DynamicsStatus = kotlinx.coroutines.flow.MutableStateFlow<Boolean>(true)
        /** Live active output route identity for per-device Sound Studio profiles. */
        val ActiveOutput = kotlinx.coroutines.flow.MutableStateFlow(
            OutputRouteIdentity("speaker", "Phone speaker", OutputKind.SPEAKER)
        )

        const val ACTION_SET_OUTPUT_DEVICE = "com.atlas.music.SET_OUTPUT_DEVICE"
        const val ACTION_SET_FOCUS_VOLUME = "com.atlas.music.SET_FOCUS_VOLUME"
        const val EXTRA_FOCUS_VOLUME = "focus_volume"
        const val ACTION_TOGGLE_FAVORITE = "com.atlas.music.TOGGLE_FAVORITE"
        const val EXTRA_DEVICE_ID = "device_id"

        private const val ROOT = "atlas_root"
        private const val RECENT = "recent"
        private const val FAVORITES = "favorites"
        private const val PLAYLISTS = "playlists"
        private const val PLAYLIST_PREFIX = "playlist:"
        private const val MAX_BROWSE = 50

        /** Sentinel meaning "clear the preferred device" (system-chosen route). */
        const val NULL_DEVICE = Int.MIN_VALUE
    }

    private var mediaLibrarySession: MediaLibrarySession? = null
    private var player: ExoPlayer? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val dspAudioProcessor = AtlasDspAudioProcessor()
    private var deviceCallback: AudioDeviceCallback? = null
    private var lastAppliedOutputKey: String? = null
    private var preferredDeviceId: Int? = null

    @Volatile var audioEffectsAvailable: Boolean = true
        private set

    private var crossfadeJob: kotlinx.coroutines.Job? = null
    private var fadeState = FadeState.IDLE
    private enum class FadeState { IDLE, FADING_OUT, FADING_IN }
    private var focusVolume = 1f
    private var latestSettings: com.atlas.music.di.AtlasSettings = com.atlas.music.di.AtlasSettings()
    private var settingsJob: kotlinx.coroutines.Job? = null

    override fun onCreate() {
        super.onCreate()
        // Deterministic audio session + in-process ExoPlayer PCM DSP chain (Parametric EQ,
        // AutoEQ, Crossfeed, M/S Soundstage, LUFS Loudness, True-Peak Limiter, Live FFT).
        val audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        val generatedId = runCatching { audioManager.generateAudioSessionId() }.getOrDefault(0)
        val audioSessionId = if (generatedId != 0) generatedId else 0
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(dspAudioProcessor))
                    .build()
            }
        }
        val sessionPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        if (audioSessionId != 0) {
            runCatching { sessionPlayer.setAudioSessionId(audioSessionId) }
        }
        registerOutputDeviceWatcher(audioManager)
        // If we couldn't generate one, effects will attach to whatever the player picks.

        sessionPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    // Queue finished on its own — the outgoing track is still owed a play event
                    // (and a save; otherwise a kill now restores the listen position at 0:00).
                    lastMediaItemId?.toLongOrNull()?.let { trackId ->
                        scope.launch { ServiceLocator.musicRepository.recordPlay(trackId) }
                    }
                    scope.launch { saveQueueState() }
                }
            }

                        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                // Flawless skip: bad / missing file → next playable, never dead-stop mid-queue.
                if (error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND) {
                    if (sessionPlayer.mediaItemCount > 1) {
                        sessionPlayer.seekToNextMediaItem()
                    }
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // The outgoing item — credit it with the play when it ended on its own.
                // Previously the NEW item got the credit, which double-counted successors
                // and starved finished tracks (found in the polish pass).
                val outgoingId = lastMediaItemId
                lastMediaItemId = mediaItem?.mediaId
                scope.launch {
                    saveQueueState()
                    val id = mediaItem?.mediaId?.toLongOrNull()
                    val fav = id?.let { ServiceLocator.musicRepository.getTrack(it)?.isFavorite } ?: false
                    AtlasNotificationState.isFavorite = fav
                    AtlasNotificationState.trackId = id ?: -1L
                    runCatching { mediaLibrarySession?.let { onUpdateNotification(it, true) } }
                }
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    if (outgoingId != null) {
                        outgoingId.toLongOrNull()?.let { trackId ->
                            scope.launch { ServiceLocator.musicRepository.recordPlay(trackId) }
                        }
                    }
                    if (latestSettings.sleepTimerEndOfTrack) {
                        sessionPlayer.pause()
                        sessionPlayer.seekTo(0L)
                        scope.launch { runCatching { ServiceLocator.settings.setSleepTimerEndOfTrack(false) } }
                        return
                    }
                }
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
                ) {
                    // Crossfade: new track starts from silence and rises gently.
                    maybeStartFadeIn(sessionPlayer)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) scope.launch { saveQueueState() }
            }
        })

        player = sessionPlayer
        setMediaNotificationProvider(AtlasNotificationProvider(this))
        mediaLibrarySession = MediaLibrarySession.Builder(this, sessionPlayer, libraryCallback)
            .setBitmapLoader(AtlasBitmapLoader(this))
            .setSessionActivity(sessionActivity())
            .build()
        attachAudioEffects()
        settingsJob = scope.launch {
            ServiceLocator.settings.settings.collect { latestSettings = it }
        }
        scope.launch { applyAudioSettings() }
        startCrossfadeWatcher(sessionPlayer)
        scope.launch { restoreSavedQueue(sessionPlayer) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaLibrarySession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep music playing when the app is swiped away if something is playing.
        val current = player
        if (current == null || !current.isPlaying) {
            runCatching { kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { kotlinx.coroutines.withTimeout(750) { saveQueueState() } } }
            super.onTaskRemoved(rootIntent)
        }
    }

    override fun onDestroy() {
        runCatching { kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { kotlinx.coroutines.withTimeout(750) { saveQueueState() } } }
        settingsJob?.cancel()
        crossfadeJob?.cancel()
        deviceCallback?.let { cb ->
            runCatching { (getSystemService(AUDIO_SERVICE) as AudioManager).unregisterAudioDeviceCallback(cb) }
        }
        deviceCallback = null
        mediaLibrarySession?.run {
            player.release()
            release()
        }
        mediaLibrarySession = null
        player = null
        scope.cancel()
        super.onDestroy()
    }

    private fun sessionActivity(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    // ---------- Media library tree (Android Auto / lock-screen resume) ----------

    private fun <T> completeAsync(block: suspend () -> T): ListenableFuture<T> {
        val future = com.google.common.util.concurrent.SettableFuture.create<T>()
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                future.set(block())
            } catch (t: Throwable) {
                future.setException(t)
            }
        }
        return future
    }

    private val libraryCallback = object : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = MediaItem.Builder()
                .setMediaId(ROOT)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(getString(R.string.app_name))
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .build()
                )
                .build()
            return Futures.immediateFuture(
                LibraryResult.ofItem(root, params)
            )
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            return completeAsync {
                val items = buildChildren(parentId, params)
                LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
            }
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            return completeAsync {
                val id = mediaId.toLongOrNull()
                val track = id?.let { ServiceLocator.musicRepository.getTrack(it) }
                if (track != null) {
                    LibraryResult.ofItem(playableItem(track), null)
                } else {
                    LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
                }
            }
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            return completeAsync {
                val results = ServiceLocator.musicRepository.search(query).tracks.take(pageSize)
                LibraryResult.ofItemList(
                    ImmutableList.copyOf(results.map(::playableItem)),
                    params,
                )
            }
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> =
            Futures.immediateFuture(LibraryResult.ofVoid(params))

        // onSetMediaItems left as the default: browse-tree items already carry URIs.

        override fun onCustomCommand(
            session: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            command: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            val callerIsOwnApp = controllerInfo.packageName == packageName
            if (command.customAction == ACTION_SET_OUTPUT_DEVICE) {
                if (!callerIsOwnApp) {
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_PERMISSION_DENIED))
                }
                val deviceId = args.getInt(EXTRA_DEVICE_ID, NULL_DEVICE)
                preferredDeviceId = if (deviceId == NULL_DEVICE) null else deviceId
                val device = preferredDeviceId?.let(::findOutputDeviceById)
                player?.setPreferredAudioDevice(device)
                scope.launch { refreshActiveOutputAndProfile() }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            if (command.customAction == ACTION_SET_FOCUS_VOLUME) {
                if (!callerIsOwnApp) {
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_PERMISSION_DENIED))
                }
                focusVolume = args.getFloat(EXTRA_FOCUS_VOLUME, 1f).coerceIn(0f, 1f)
                player?.volume = effectiveVolume()
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            if (command.customAction == ACTION_TOGGLE_FAVORITE) {
                val currentId = player?.currentMediaItem?.mediaId?.toLongOrNull()
                if (currentId != null) {
                    scope.launch {
                        val track = ServiceLocator.musicRepository.getTrack(currentId)
                        if (track != null) {
                            val next = !track.isFavorite
                            ServiceLocator.musicRepository.setFavorite(currentId, next)
                            AtlasNotificationState.isFavorite = next
                            AtlasNotificationState.trackId = currentId
                            runCatching { mediaLibrarySession?.let { onUpdateNotification(it, true) } }
                        }
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            }
            return super.onCustomCommand(session, controllerInfo, command, args)
        }

    }

    private suspend fun buildChildren(parentId: String, params: MediaLibraryService.LibraryParams?): List<MediaItem> {
        val recentParams = params?.isRecent == true
        return when (parentId) {
            ROOT -> {
                if (recentParams) {
                    recentlyPlayedItems(MAX_BROWSE)
                } else {
                    listOf(
                        browsableItem(RECENT, "Recently played"),
                        browsableItem(FAVORITES, "Favorites"),
                        browsableItem(PLAYLISTS, "Playlists"),
                    )
                }
            }
            RECENT -> recentlyPlayedItems(MAX_BROWSE)
            FAVORITES -> ServiceLocator.musicRepository.observeFavorites().first().take(MAX_BROWSE).map(::playableItem)
            PLAYLISTS -> ServiceLocator.database.playlistDao().observePlaylists().first()
                .map { playlist ->
                    MediaItem.Builder()
                        .setMediaId(PLAYLIST_PREFIX + playlist.id)
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(playlist.name)
                                .setIsBrowsable(true)
                                .setIsPlayable(false)
                                .build()
                        )
                        .build()
                }
            else -> {
                if (parentId.startsWith(PLAYLIST_PREFIX)) {
                    val playlistId = parentId.removePrefix(PLAYLIST_PREFIX).toLongOrNull()
                    if (playlistId != null) {
                        val ids = ServiceLocator.database.playlistDao().observePlaylistTrackIds(playlistId).first()
                        ServiceLocator.musicRepository.getTracks(ids)
                            .let { tracks -> val index = ids.withIndex().associate { it.value to it.index }; tracks.sortedBy { index[it.id] ?: Int.MAX_VALUE } }
                            .map(::playableItem)
                    } else emptyList()
                } else emptyList()
            }
        }
    }

    private suspend fun recentlyPlayedItems(limit: Int): List<MediaItem> =
        ServiceLocator.musicRepository.observeRecentlyPlayed().first().take(limit).map(::playableItem)

    private fun browsableItem(id: String, title: String): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .build()
        )
        .build()

    private fun playableItem(track: TrackEntity): MediaItem {
        val item = MediaItemFactory.fromTrack(track)
        return item.buildUpon()
            .setMediaMetadata(
                item.mediaMetadata.buildUpon()
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()
    }

    private fun findOutputDeviceById(deviceId: Int): android.media.AudioDeviceInfo? {
        val audioManager = getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
        return audioManager.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.id == deviceId }
    }

    private fun effectiveVolume(): Float = focusVolume.coerceIn(0f, 1f)

    // ---------- In-process PCM DSP Engine & Per-Output Route Profiles ----------

    private fun registerOutputDeviceWatcher(audioManager: AudioManager) {
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                scope.launch { refreshActiveOutputAndProfile() }
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                scope.launch { refreshActiveOutputAndProfile() }
            }
        }
        deviceCallback = cb
        runCatching { audioManager.registerAudioDeviceCallback(cb, null) }
        scope.launch { refreshActiveOutputAndProfile() }
    }

    private suspend fun refreshActiveOutputAndProfile() {
        val outputs = AudioOutput.listOutputs(this)
        val picked = preferredDeviceId?.let { id -> outputs.firstOrNull { it.id == id } }
            ?: outputs.firstOrNull { it.kind != OutputKind.SPEAKER && it.kind != OutputKind.EARPIECE }
            ?: outputs.firstOrNull()
        val route = OutputProfileKeys.forDevice(picked)
        ActiveOutput.value = route
        if (lastAppliedOutputKey != route.key) {
            val prevKey = lastAppliedOutputKey
            lastAppliedOutputKey = route.key
            val st = ServiceLocator.settings.settings.first()
            if (st.perOutputProfilesEnabled && (prevKey != null || st.deviceProfiles.containsKey(route.key))) {
                ServiceLocator.settings.applySavedOutputProfileIfPresent(route.key)
            }
        }
    }

    private fun attachAudioEffects() {
        // Real-time 32-bit/Double PCM DSP runs inside ExoPlayer's AudioProcessor on all devices.
        DynamicsStatus.value = true
        EffectsStatus.value = true
        audioEffectsAvailable = true
    }

    private suspend fun applyAudioSettings() {
        ServiceLocator.settings.settings.collect { settings ->
            dspAudioProcessor.updateSettings(
                masterEnabled = settings.equalizerEnabled,
                config = settings.activeStudioConfig,
            )
            DynamicsStatus.value = true
            EffectsStatus.value = true
        }
    }

    // ---------- Gapless + boundary crossfade ----------

    private fun startCrossfadeWatcher(exoPlayer: ExoPlayer) {
        crossfadeJob?.cancel()
        crossfadeJob = scope.launch {
            while (isActive) {
                delay(200)
                val settings = latestSettings
                val duration = exoPlayer.duration.takeIf { it > 0 }
                val remaining = if (duration != null) duration - exoPlayer.currentPosition else Long.MAX_VALUE
                // Sleep timer "end of track": works regardless of crossfade or queue position.
                if (settings.sleepTimerEndOfTrack && exoPlayer.isPlaying && remaining in 1..600) {
                    exoPlayer.pause()
                    exoPlayer.volume = effectiveVolume()
                    fadeState = FadeState.IDLE
                    scope.launch { runCatching { ServiceLocator.settings.setSleepTimerEndOfTrack(false) } }
                    continue
                }
                if (!settings.crossfadeEnabled) {
                    if (exoPlayer.volume != effectiveVolume()) exoPlayer.volume = effectiveVolume()
                    fadeState = FadeState.IDLE
                    continue
                }
                if (duration == null) continue
                val fadeMs = settings.crossfadeSeconds * 1000L
                val hasNextTrack = (exoPlayer.repeatMode != Player.REPEAT_MODE_ONE &&
                    exoPlayer.currentMediaItemIndex < exoPlayer.mediaItemCount - 1) ||
                    exoPlayer.repeatMode == Player.REPEAT_MODE_ALL
                if (exoPlayer.isPlaying && remaining in 1..fadeMs && hasNextTrack) {
                    fadeState = FadeState.FADING_OUT
                    val fraction = remaining.toFloat() / fadeMs.toFloat()
                    exoPlayer.volume = (fraction.coerceIn(0f, 1f) * effectiveVolume())
                } else if (fadeState == FadeState.FADING_OUT && remaining > fadeMs) {
                    exoPlayer.volume = effectiveVolume()
                    fadeState = FadeState.IDLE
                }
            }
        }
    }

    private fun maybeStartFadeIn(exoPlayer: ExoPlayer) {
        scope.launch {
            val settings = latestSettings
            if (!settings.crossfadeEnabled) {
                exoPlayer.volume = effectiveVolume()
                return@launch
            }
            val fadeMs = settings.crossfadeSeconds * 1000L
            fadeState = FadeState.FADING_IN
            exoPlayer.volume = 0f
            val steps = (fadeMs / 100L).coerceAtLeast(1)
            for (i in 1..steps) {
                delay(100)
                if (fadeState != FadeState.FADING_IN) return@launch
                exoPlayer.volume = (i.toFloat() / steps).coerceIn(0f, 1f) * effectiveVolume()
            }
            fadeState = FadeState.IDLE
        }
    }

    // ---------- Queue save / restore ----------

    private suspend fun saveQueueState() {
        val exoPlayer = player ?: return
        val ids = (0 until exoPlayer.mediaItemCount)
            .mapNotNull { index -> exoPlayer.getMediaItemAt(index).mediaId.toLongOrNull() }
        if (ids.isEmpty()) return
        ServiceLocator.settings.saveQueue(
            ids = ids,
            index = exoPlayer.currentMediaItemIndex.coerceAtLeast(0),
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0),
            hint = exoPlayer.currentMediaItem?.mediaMetadata?.title?.toString(),
        )
    }

    private suspend fun restoreSavedQueue(exoPlayer: ExoPlayer) {
        val saved = ServiceLocator.settings.loadQueue() ?: return
        val tracks = ServiceLocator.musicRepository.getTracks(saved.ids)
        if (tracks.isEmpty()) return
        val trackIndex = tracks.associateBy { it.id }
        val items = saved.ids.mapNotNull { id -> trackIndex[id]?.let(MediaItemFactory::fromTrack) }
        if (items.isEmpty()) return
        val restoredIndex = saved.index.coerceIn(0, items.lastIndex)
        val restoredTrackId = saved.ids.getOrNull(restoredIndex)
        // Clamp saved position into the restored track: a position saved at/past the end of a
        // short sample (or after a crash at 00:00) yields a dead restore that never plays.
        val restoredDuration = restoredTrackId?.let { trackIndex[it]?.durationMs ?: 0L } ?: 0L
        val safePosition = if (restoredDuration > 0) saved.positionMs.coerceIn(0L, restoredDuration - 500L) else 0L
        exoPlayer.setMediaItems(items, restoredIndex, safePosition)
        // Seed notification heart state from restored track
        val restoredId = saved.ids.getOrNull(restoredIndex)
        AtlasNotificationState.trackId = restoredId ?: -1L
        AtlasNotificationState.isFavorite = restoredId?.let { trackIndex[it]?.isFavorite } ?: false
        exoPlayer.prepare()
        exoPlayer.pause() // restoration never autoplays
    }
}
