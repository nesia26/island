package com.hyperpulse.island.system

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.hyperpulse.island.data.IslandRepository
import com.hyperpulse.island.model.IslandActivity
import com.hyperpulse.island.service.IslandNotificationListenerService

class MediaSessionObserver(private val context: Context) {

    private val sessionManager =
        context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
    private val listenerComponent =
        ComponentName(context, IslandNotificationListenerService::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var started = false
    private var activeController: MediaController? = null

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            publishCurrentController()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            publishCurrentController()
        }

        override fun onSessionDestroyed() {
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
        return controllers.firstOrNull {
            val st = it.playbackState?.state
            st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING
        } ?: controllers.firstOrNull {
            val st = it.playbackState?.state
            val hasTitle = !it.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank()
            hasTitle && (st == PlaybackState.STATE_PAUSED || st == PlaybackState.STATE_CONNECTING)
        }
    }

    private fun publishCurrentController() {
        val ctrl = activeController
        if (ctrl == null) {
            val currentMedia = IslandRepository.uiState.value.activities
                .filterIsInstance<IslandActivity.Media>()
                .firstOrNull()
            if (currentMedia?.isDemo != true) {
                IslandRepository.upsertMedia(null)
            }
            return
        }

        val metadata = ctrl.metadata
        val playback = ctrl.playbackState
        val state = playback?.state ?: PlaybackState.STATE_NONE
        if (state == PlaybackState.STATE_STOPPED || state == PlaybackState.STATE_ERROR) {
            IslandRepository.upsertMedia(null)
            return
        }

        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: "Memutar Media"
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: resolveAppLabel(ctrl.packageName)

        val rawArt = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val scaledArt = rawArt?.let { BitmapUtils.scaleBitmapIfNeeded(it, 144) }
        val accent = BitmapUtils.extractAccentColor(scaledArt, 0xFF38BDF8L)

        val duration = (metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L).coerceAtLeast(0L)
        val position = (playback?.position ?: 0L).coerceAtLeast(0L)
        val updateElapsed = playback?.lastPositionUpdateTime?.takeIf { it > 0L }
            ?: SystemClock.elapsedRealtime()
        val speed = (playback?.playbackSpeed ?: 1f).let { if (it <= 0f) 1f else it }
        val isPlaying = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING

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
                isDemo = false
            )
        )
    }

    private fun resolveAppLabel(packageName: String): String {
        return runCatching {
            val ai = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(packageName)
    }
}
