package com.hyperpulse.island.system

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.hyperpulse.island.data.IslandPreferences
import com.hyperpulse.island.data.IslandRepository
import com.hyperpulse.island.model.IslandActivity
import com.hyperpulse.island.service.IslandNotificationListenerService

class MediaSessionObserver(
    private val context: Context,
    private val hasActiveMediaNotification: (String) -> Boolean
) {

    private val sessionManager =
        context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
    private val listenerComponent =
        ComponentName(context, IslandNotificationListenerService::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var started = false
    private var activeController: MediaController? = null
    private var dismissedToken: MediaSession.Token? = null
    private var pausedSinceElapsedMs: Long? = null
    private var lastPausedToken: MediaSession.Token? = null

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            publishCurrentController()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            publishCurrentController()
        }

        override fun onSessionDestroyed() {
            dismissedToken = null
            pausedSinceElapsedMs = null
            refreshActiveSessions()
        }
    }

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            updateController(controllers)
        }

    private val controlsHandler = object : IslandRepository.MediaControlsHandler {
        override fun togglePlayPause() {
            val ctrl = activeController ?: return
            val state = ctrl.playbackState?.state
            if (state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING) {
                ctrl.transportControls.pause()
            } else {
                dismissedToken = null
                ctrl.transportControls.play()
            }
        }

        override fun next() {
            activeController?.transportControls?.skipToNext()
        }

        override fun previous() {
            activeController?.transportControls?.skipToPrevious()
        }

        override fun seekTo(positionMs: Long) {
            activeController?.transportControls?.seekTo(positionMs.coerceAtLeast(0L))
        }

        override fun openApp() {
            val ctrl = activeController ?: return
            if (!PermissionHelper.sendPendingIntentBalSafe(context, ctrl.sessionActivity)) {
                PermissionHelper.launchPackage(context, ctrl.packageName)
            }
        }

        override fun dismissCurrentSession() {
            dismissedToken = activeController?.sessionToken
            pausedSinceElapsedMs = null
        }
    }

    fun start() {
        if (started) return
        started = true
        IslandRepository.mediaControlsHandler = controlsHandler
        runCatching {
            sessionManager?.addOnActiveSessionsChangedListener(
                sessionsChangedListener,
                listenerComponent,
                mainHandler
            )
            refreshActiveSessions()
        }
    }

    fun stop() {
        if (!started) return
        started = false
        runCatching {
            sessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        }
        detachController()
        if (IslandRepository.mediaControlsHandler === controlsHandler) {
            IslandRepository.mediaControlsHandler = null
        }
    }

    fun refreshActiveSessions() {
        runCatching {
            val list = sessionManager?.getActiveSessions(listenerComponent)
            updateController(list)
        }
    }

    fun onNotificationRemoved(packageName: String) {
        val currentCtrl = activeController
        val activeUiMedia = IslandRepository.uiState.value.activities
            .filterIsInstance<IslandActivity.Media>()
            .firstOrNull { !it.isDemo }

        val matchesPkg = (currentCtrl?.packageName == packageName) ||
            (activeUiMedia?.packageName == packageName)
        if (!matchesPkg) return

        val st = currentCtrl?.playbackState?.state ?: PlaybackState.STATE_NONE
        val isActivelyPlaying = st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING

        // If the media notification was removed (swiped away or app closed from Recents)
        // and no media notification remains for that app, immediately clear the island
        if (!hasActiveMediaNotification(packageName) && !isActivelyPlaying) {
            dismissedToken = currentCtrl?.sessionToken
            pausedSinceElapsedMs = null
            IslandRepository.upsertMedia(null)
        } else if (!hasActiveMediaNotification(packageName) && currentCtrl == null) {
            IslandRepository.upsertMedia(null)
        }
    }

    private fun updateController(controllers: List<MediaController>?) {
        val candidate = selectBestController(controllers.orEmpty())
        if (candidate?.sessionToken != activeController?.sessionToken) {
            detachController()
            activeController = candidate
            candidate?.registerCallback(controllerCallback, mainHandler)
        }
        publishCurrentController()
    }

    private fun detachController() {
        runCatching { activeController?.unregisterCallback(controllerCallback) }
        activeController = null
    }

    private fun selectBestController(controllers: List<MediaController>): MediaController? {
        if (controllers.isEmpty()) return null

        val playing = controllers.firstOrNull {
            val st = it.playbackState?.state
            st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING
        }
        if (playing != null) return playing

        return controllers.firstOrNull { ctrl ->
            val st = ctrl.playbackState?.state
            val hasTitle = !ctrl.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank()
            val isPausedOrConnecting = st == PlaybackState.STATE_PAUSED || st == PlaybackState.STATE_CONNECTING
            val notDismissed = ctrl.sessionToken != dismissedToken
            val hasNotif = hasActiveMediaNotification(ctrl.packageName)
            hasTitle && isPausedOrConnecting && notDismissed && hasNotif
        }
    }

    private fun publishCurrentController() {
        val ctrl = activeController
        if (ctrl == null) {
            clearIfNotDemo()
            return
        }

        val metadata = ctrl.metadata ?: run {
            clearIfNotDemo()
            return
        }
        val playback = ctrl.playbackState
        val state = playback?.state ?: PlaybackState.STATE_NONE

        // Stopped, NONE, or Error immediately clears the Dynamic Island music pill
        if (state == PlaybackState.STATE_NONE ||
            state == PlaybackState.STATE_STOPPED ||
            state == PlaybackState.STATE_ERROR
        ) {
            if (ctrl.sessionToken == dismissedToken) {
                dismissedToken = null
            }
            pausedSinceElapsedMs = null
            clearIfNotDemo()
            return
        }

        val isPlaying = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
        if (isPlaying) {
            if (ctrl.sessionToken == dismissedToken) {
                dismissedToken = null
            }
            pausedSinceElapsedMs = null
            lastPausedToken = null
        } else {
            // Paused / Connecting: if user closed the app or swiped notification, remove immediately
            if (ctrl.sessionToken == dismissedToken || !hasActiveMediaNotification(ctrl.packageName)) {
                pausedSinceElapsedMs = null
                clearIfNotDemo()
                return
            }
            if (lastPausedToken != ctrl.sessionToken || pausedSinceElapsedMs == null) {
                lastPausedToken = ctrl.sessionToken
                pausedSinceElapsedMs = SystemClock.elapsedRealtime()
            }
        }

        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: run {
                clearIfNotDemo()
                return
            }
        val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: resolveAppLabel(ctrl.packageName)

        val rawArt = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val scaledArt = rawArt?.let { BitmapUtils.scaleBitmapIfNeeded(it, 144) }
        val accent = BitmapUtils.extractAccentColor(scaledArt, 0xFF38BDF8L)

        val duration = (metadata.getLong(MediaMetadata.METADATA_KEY_DURATION)).coerceAtLeast(0L)
        val position = (playback?.position ?: 0L).coerceAtLeast(0L)
        val updateElapsed = playback?.lastPositionUpdateTime?.takeIf { it > 0L }
            ?: SystemClock.elapsedRealtime()
        val speed = (playback?.playbackSpeed ?: 1f).let { if (it <= 0f) 1f else it }

        val autoHideMs = IslandPreferences.config.value.pausedMusicTimeoutSeconds.coerceIn(5, 120) * 1000L
        val pausedAutoHideAt = if (!isPlaying) {
            (pausedSinceElapsedMs ?: SystemClock.elapsedRealtime()) + autoHideMs
        } else {
            null
        }

        IslandRepository.upsertMedia(
            IslandActivity.Media(
                id = "media_session",
                packageName = ctrl.packageName,
                appName = resolveAppLabel(ctrl.packageName),
                title = title,
                artist = artist,
                isPlaying = isPlaying,
                durationMs = duration,
                positionMs = position,
                lastPositionUpdateElapsedMs = updateElapsed,
                playbackSpeed = speed,
                albumArt = scaledArt,
                accentColorArgb = accent,
                sessionActivity = ctrl.sessionActivity,
                pausedAutoHideAtElapsedMs = pausedAutoHideAt,
                isDemo = false
            )
        )
    }

    private fun clearIfNotDemo() {
        val currentMedia = IslandRepository.uiState.value.activities
            .filterIsInstance<IslandActivity.Media>()
            .firstOrNull()
        if (currentMedia?.isDemo != true) {
            IslandRepository.upsertMedia(null)
        }
    }

    private fun resolveAppLabel(packageName: String): String {
        return runCatching {
            val ai = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(packageName)
    }
}
