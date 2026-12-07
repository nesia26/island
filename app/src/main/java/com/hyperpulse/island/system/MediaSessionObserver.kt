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

    private data class TrackedSession(
        val controller: MediaController,
        val callback: MediaController.Callback,
        var lastState: Int
    )

    private val trackedSessions = LinkedHashMap<MediaSession.Token, TrackedSession>()

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            syncTrackedControllers(controllers.orEmpty())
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

        override fun openApp(callerContext: Context): Boolean {
            val ctrl = activeController ?: return false
            if (PermissionHelper.sendPendingIntentBalSafe(callerContext, ctrl.sessionActivity)) {
                return true
            }
            return PermissionHelper.launchPackage(callerContext, ctrl.packageName)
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
        clearAllTrackedControllers()
        if (IslandRepository.mediaControlsHandler === controlsHandler) {
            IslandRepository.mediaControlsHandler = null
        }
    }

    fun refreshActiveSessions() {
        runCatching {
            val list = sessionManager?.getActiveSessions(listenerComponent).orEmpty()
            syncTrackedControllers(list)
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

        if (!hasActiveMediaNotification(packageName) && !isActivelyPlaying) {
            dismissedToken = currentCtrl?.sessionToken
            pausedSinceElapsedMs = null
            reconcileBestController()
        } else if (!hasActiveMediaNotification(packageName) && currentCtrl == null) {
            IslandRepository.upsertMedia(null)
        }
    }

    private fun syncTrackedControllers(controllers: List<MediaController>) {
        val incomingTokens = controllers.map { it.sessionToken }.toSet()

        // Detach controllers that were destroyed or removed from stack
        val toRemove = trackedSessions.keys.filter { it !in incomingTokens }
        for (token in toRemove) {
            trackedSessions.remove(token)?.let { tracked ->
                runCatching { tracked.controller.unregisterCallback(tracked.callback) }
            }
            if (dismissedToken == token) {
                dismissedToken = null
            }
        }

        // Preserve stack ordering while registering callbacks on ALL active sessions (including YouTube)
        val reordered = LinkedHashMap<MediaSession.Token, TrackedSession>()
        for (ctrl in controllers) {
            val existing = trackedSessions[ctrl.sessionToken]
            if (existing != null) {
                reordered[ctrl.sessionToken] = existing
            } else {
                val token = ctrl.sessionToken
                val initialState = ctrl.playbackState?.state ?: PlaybackState.STATE_NONE
                val cb = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: PlaybackState?) {
                        val newState = state?.state ?: PlaybackState.STATE_NONE
                        val tracked = trackedSessions[token]
                        val prevState = tracked?.lastState ?: PlaybackState.STATE_NONE
                        if (tracked != null) {
                            tracked.lastState = newState
                        }
                        val becamePlaying = (newState == PlaybackState.STATE_PLAYING || newState == PlaybackState.STATE_BUFFERING) &&
                            (prevState != PlaybackState.STATE_PLAYING && prevState != PlaybackState.STATE_BUFFERING)
                        if (becamePlaying && dismissedToken == token) {
                            dismissedToken = null
                        }
                        reconcileBestController()
                    }

                    override fun onMetadataChanged(metadata: MediaMetadata?) {
                        if (dismissedToken == token) {
                            val st = ctrl.playbackState?.state ?: PlaybackState.STATE_NONE
                            if (st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING) {
                                dismissedToken = null
                            }
                        }
                        reconcileBestController()
                    }

                    override fun onSessionDestroyed() {
                        trackedSessions.remove(token)
                        if (dismissedToken == token) dismissedToken = null
                        if (lastPausedToken == token) {
                            lastPausedToken = null
                            pausedSinceElapsedMs = null
                        }
                        refreshActiveSessions()
                    }
                }
                ctrl.registerCallback(cb, mainHandler)
                reordered[token] = TrackedSession(ctrl, cb, initialState)
            }
        }

        trackedSessions.clear()
        trackedSessions.putAll(reordered)
        reconcileBestController()
    }

    private fun clearAllTrackedControllers() {
        trackedSessions.values.forEach { tracked ->
            runCatching { tracked.controller.unregisterCallback(tracked.callback) }
        }
        trackedSessions.clear()
        activeController = null
    }

    private fun reconcileBestController() {
        val controllers = trackedSessions.values.map { it.controller }
        val candidate = selectBestController(controllers)
        activeController = candidate
        publishController(candidate)
    }

    private fun selectBestController(controllers: List<MediaController>): MediaController? {
        if (controllers.isEmpty()) return null

        // 1. Prefer any actively playing/buffering controller (handles foreground YouTube without notification)
        val playing = controllers.firstOrNull { ctrl ->
            val st = ctrl.playbackState?.state
            (st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING) &&
                ctrl.sessionToken != dismissedToken
        }
        if (playing != null) return playing

        // 2. Fallback to paused/connecting controller only if it still has an active media notification
        return controllers.firstOrNull { ctrl ->
            val st = ctrl.playbackState?.state
            val isPausedOrConnecting = st == PlaybackState.STATE_PAUSED || st == PlaybackState.STATE_CONNECTING
            val hasTitle = !extractTitle(ctrl).isNullOrBlank()
            val notDismissed = ctrl.sessionToken != dismissedToken
            val hasNotif = hasActiveMediaNotification(ctrl.packageName)
            isPausedOrConnecting && hasTitle && notDismissed && hasNotif
        }
    }

    private fun publishController(ctrl: MediaController?) {
        if (ctrl == null) {
            clearIfNotDemo()
            return
        }

        val playback = ctrl.playbackState
        val state = playback?.state ?: PlaybackState.STATE_NONE

        if (state == PlaybackState.STATE_NONE ||
            state == PlaybackState.STATE_STOPPED ||
            state == PlaybackState.STATE_ERROR
        ) {
            pausedSinceElapsedMs = null
            clearIfNotDemo()
            return
        }

        val isPlaying = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
        if (isPlaying) {
            pausedSinceElapsedMs = null
            lastPausedToken = null
        } else {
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

        val appLabel = resolveAppLabel(ctrl.packageName)
        val title = extractTitle(ctrl) ?: if (isPlaying) appLabel else {
            clearIfNotDemo()
            return
        }

        val metadata = ctrl.metadata
        val descSubtitle = metadata?.description?.subtitle?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)?.takeIf { it.isNotBlank() }
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)?.takeIf { it.isNotBlank() }
            ?: descSubtitle
            ?: appLabel

        val rawArt = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            ?: metadata?.description?.iconBitmap
        val scaledArt = rawArt?.let { BitmapUtils.scaleBitmapIfNeeded(it, 144) }

        val defaultAccent = if (ctrl.packageName == "com.google.android.youtube") 0xFFFF4444L else 0xFF38BDF8L
        val accent = BitmapUtils.extractAccentColor(scaledArt, defaultAccent)

        val duration = (metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L).coerceAtLeast(0L)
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
                appName = appLabel,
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

    private fun extractTitle(ctrl: MediaController): String? {
        val metadata = ctrl.metadata ?: return null
        return metadata.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.takeIf { it.isNotBlank() }
            ?: metadata.description?.title?.toString()?.trim()?.takeIf { it.isNotBlank() }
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
