package com.hyperpulse.island.model

import android.app.PendingIntent
import android.app.RemoteInput
import android.graphics.Bitmap

data class NotificationActionItem(
    val title: String,
    val pendingIntent: PendingIntent? = null,
    val remoteInputs: List<RemoteInput> = emptyList(),
    val isDemo: Boolean = false,
    val demoActionTag: String? = null
)

sealed interface IslandActivity {
    val id: String
    val packageName: String

    data class Media(
        override val id: String = "media_session",
        override val packageName: String,
        val appName: String,
        val title: String,
        val artist: String,
        val isPlaying: Boolean,
        val durationMs: Long,
        val positionMs: Long,
        val lastPositionUpdateElapsedMs: Long,
        val playbackSpeed: Float = 1f,
        val albumArt: Bitmap? = null,
        val accentColorArgb: Long = 0xFF38BDF8L,
        val sessionActivity: PendingIntent? = null,
        val pausedAutoHideAtElapsedMs: Long? = null,
        val isDemo: Boolean = false
    ) : IslandActivity

    data class Timer(
        override val id: String,
        override val packageName: String,
        val label: String,
        val isCountDown: Boolean,
        val targetOrBaseElapsedMs: Long,
        val pausedDisplayMs: Long? = null,
        val totalDurationMs: Long = 0L,
        val isPaused: Boolean = false,
        val actions: List<NotificationActionItem> = emptyList(),
        val contentIntent: PendingIntent? = null,
        val isBuiltIn: Boolean = false
    ) : IslandActivity

    data class Charging(
        override val id: String = "charging_status",
        override val packageName: String = "android",
        val levelPercent: Int,
        val isCharging: Boolean,
        val plugTypeLabel: String,
        val temperatureCelsius: Float,
        val currentMa: Int,
        val showAsSplash: Boolean,
        val updatedAtElapsedMs: Long
    ) : IslandActivity

    data class ChatNotification(
        override val id: String,
        override val packageName: String,
        val appName: String,
        val sender: String,
        val message: String,
        val timestampMs: Long,
        val avatar: Bitmap? = null,
        val appIcon: Bitmap? = null,
        val accentColorArgb: Long = 0xFF34D399L,
        val contentIntent: PendingIntent? = null,
        val actions: List<NotificationActionItem> = emptyList(),
        val replyAction: NotificationActionItem? = null,
        val expiresAtElapsedMs: Long? = null,
        val isCall: Boolean = false,
        val isDemo: Boolean = false
    ) : IslandActivity

    data class OngoingTask(
        override val id: String,
        override val packageName: String,
        val appName: String,
        val title: String,
        val subtitle: String,
        val progress: Int,
        val maxProgress: Int,
        val indeterminate: Boolean,
        val icon: Bitmap? = null,
        val accentColorArgb: Long = 0xFF60A5FAL,
        val contentIntent: PendingIntent? = null,
        val actions: List<NotificationActionItem> = emptyList(),
        val isHotspot: Boolean = false
    ) : IslandActivity
}

data class IslandStyleConfig(
    val offsetXdp: Float = 0f,
    val offsetYdp: Float = 5f,
    val cameraGapDp: Float = 36f,
    val collapsedHeightDp: Float = 40f,
    val cornerRadiusDp: Float = 22f,
    val pillOpacity: Float = 0.94f,
    val showIdlePill: Boolean = true,
    val showIdleEyes: Boolean = true,
    val shortcutPackages: List<String> = emptyList(),
    val enableDualPill: Boolean = true,
    val enableMusic: Boolean = true,
    val enableTimer: Boolean = true,
    val enableCharging: Boolean = true,
    val keepChargingBadge: Boolean = true,
    val enableChat: Boolean = true,
    val enableOngoing: Boolean = true,
    val autoExpandOnChat: Boolean = false,
    val autoCollapseSeconds: Int = 5,
    val hideChatContentOnLockscreen: Boolean = true,
    val pausedMusicTimeoutSeconds: Int = 20,
    val hideSystemHeadsUp: Boolean = true,
    val hideSystemOverlayAlert: Boolean = true,
    val cancelSystemNotifOnIsland: Boolean = false,
    val tapNotifOpensDirectly: Boolean = true,
    val tapMediaOpensDirectly: Boolean = false,
    val filterChatPackages: Boolean = true,
    val allowedChatPackages: Set<String> = DEFAULT_CHAT_PACKAGES,
    val cutoutAutoCalibrated: Boolean = false
) {
    companion object {
        val DEFAULT_CHAT_PACKAGES = setOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "org.telegram.messenger",
            "org.thunderdog.challegram",
            "com.instagram.android",
            "com.facebook.orca",
            "com.discord",
            "jp.naver.line.android",
            "com.google.android.apps.messaging",
            "com.android.mms"
        )
    }
}

data class IslandUiState(
    val activities: List<IslandActivity> = emptyList(),
    val primaryActivity: IslandActivity? = null,
    val secondaryActivity: IslandActivity? = null,
    val isExpanded: Boolean = false,
    val isReplying: Boolean = false,
    val selectedActivityId: String? = null,
    val statusBannerText: String? = null
)

data class PermissionSnapshot(
    val overlayServiceRunning: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val notificationListenerEnabled: Boolean = false,
    val overlayPermissionGranted: Boolean = false,
    val batteryOptimizationIgnored: Boolean = false,
    val postNotificationsGranted: Boolean = true,
    val writeSecureSettingsGranted: Boolean = false,
    val miuiBackgroundPopupAllowed: Boolean = true
) {
    val activeOverlayReady: Boolean
        get() = overlayPermissionGranted || accessibilityEnabled

    val coreReady: Boolean
        get() = activeOverlayReady && notificationListenerEnabled
}

data class AppFilterPreset(
    val packageName: String,
    val displayName: String,
    val category: String
)

data class NotificationHistoryEntry(
    val id: String,
    val sbnKey: String,
    val packageName: String,
    val appName: String,
    val senderOrTitle: String,
    val message: String,
    val timestampMs: Long,
    val icon: Bitmap? = null,
    val accentColorArgb: Long = 0xFF38BDF8L,
    val contentIntent: PendingIntent? = null,
    val isChat: Boolean = false,
    val isDemo: Boolean = false
)
