package com.hyperpulse.island.service

import android.app.Notification
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.hyperpulse.island.data.IslandPreferences
import com.hyperpulse.island.data.IslandRepository
import com.hyperpulse.island.model.IslandActivity
import com.hyperpulse.island.model.NotificationActionItem
import com.hyperpulse.island.system.BitmapUtils
import com.hyperpulse.island.system.MediaSessionObserver
import com.hyperpulse.island.system.PermissionHelper

class IslandNotificationListenerService : NotificationListenerService() {

    companion object {
        @Volatile
        var isConnected: Boolean = false
            private set

        private const val EXTRA_CHRONOMETER_COUNTDOWN = "android.chronometerCountDown"

        private val CLOCK_PACKAGES = setOf(
            "com.android.deskclock",
            "com.google.android.deskclock",
            "com.miui.clock"
        )
    }

    private var mediaObserver: MediaSessionObserver? = null

    override fun onCreate() {
        super.onCreate()
        IslandPreferences.init(this)
        IslandRepository.replyHandler = { chat, replyText ->
            val replyAction = chat.replyAction
            if (replyAction != null) {
                PermissionHelper.sendRemoteInputReply(this, replyAction, replyText)
            } else {
                false
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
        mediaObserver = MediaSessionObserver(this).also { it.start() }
        runCatching {
            activeNotifications?.forEach { parseAndPublish(it, isInitialScan = true) }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        isConnected = false
        mediaObserver?.stop()
        mediaObserver = null
    }

    override fun onDestroy() {
        isConnected = false
        mediaObserver?.stop()
        mediaObserver = null
        IslandRepository.replyHandler = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        parseAndPublish(sbn, isInitialScan = false)
        mediaObserver?.refreshActiveSessions()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        IslandRepository.removeById("timer_${sbn.key}")
        IslandRepository.removeById("chat_${sbn.key}")
        IslandRepository.removeById("task_${sbn.key}")
    }

    private fun parseAndPublish(sbn: StatusBarNotification, isInitialScan: Boolean) {
        if (sbn.packageName == packageName) return
        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notification.extras ?: Bundle.EMPTY
        val cfg = IslandPreferences.config.value

        // 1. Timer / Stopwatch detection (Clock apps or chronometer ongoing alerts)
        val usesChronometer = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        val isClockPkg = sbn.packageName in CLOCK_PACKAGES
        val isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0

        if ((usesChronometer || isClockPkg) && isOngoing && cfg.enableTimer) {
            val isCountDown = extras.getBoolean(EXTRA_CHRONOMETER_COUNTDOWN, false)
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            val label = title.ifBlank { text.ifBlank { "Timer" } }

            // Notification.when is UTC wall-clock ms; convert delta to elapsedRealtime()
            val deltaFromNowMs = notification.`when` - System.currentTimeMillis()
            val targetOrBaseElapsed = SystemClock.elapsedRealtime() + deltaFromNowMs
            val isPaused = !usesChronometer && isClockPkg

            val parsedActions = extractActions(notification).filter { it.remoteInputs.isEmpty() }.take(3)
            IslandRepository.upsertTimer(
                IslandActivity.Timer(
                    id = "timer_${sbn.key}",
                    packageName = sbn.packageName,
                    label = label,
                    isCountDown = isCountDown,
                    targetOrBaseElapsedMs = targetOrBaseElapsed,
                    pausedDisplayMs = if (isPaused) extractMillisFallback(text, title) else null,
                    totalDurationMs = 0L,
                    isPaused = isPaused,
                    actions = parsedActions,
                    contentIntent = notification.contentIntent,
                    isBuiltIn = false
                )
            )
            return
        }

        // 2. Skip media-style notifications (handled natively via MediaSessionObserver)
        val template = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        if (template.contains("MediaStyle")) return

        // 3. Ongoing Calls
        val isCall = notification.category == Notification.CATEGORY_CALL
        if (isCall) {
            publishChatOrCall(sbn, notification, extras, isCall = true)
            return
        }

        // 4. Ongoing Navigation or Download Progress
        val maxProgress = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val progress = extras.getInt(Notification.EXTRA_PROGRESS, 0)
        val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        val isNav = notification.category == Notification.CATEGORY_NAVIGATION
        if (isOngoing && (isNav || maxProgress > 0 || indeterminate) && cfg.enableOngoing) {
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                .ifBlank { resolveAppName(sbn.packageName) }
            val subtitle = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            val iconBmp = BitmapUtils.iconToBitmap(this, notification.getLargeIcon() ?: notification.smallIcon, 96)
            val accent = BitmapUtils.extractAccentColor(iconBmp, 0xFF60A5FAL)
            IslandRepository.upsertOngoingTask(
                IslandActivity.OngoingTask(
                    id = "task_${sbn.key}",
                    packageName = sbn.packageName,
                    appName = resolveAppName(sbn.packageName),
                    title = title,
                    subtitle = subtitle,
                    progress = progress,
                    maxProgress = maxProgress,
                    indeterminate = indeterminate,
                    icon = iconBmp,
                    accentColorArgb = accent,
                    contentIntent = notification.contentIntent,
                    actions = extractActions(notification).filter { it.remoteInputs.isEmpty() }.take(2)
                )
            )
            return
        }

        // 5. Chat & Important Notifications (do not flood island with old pre-existing notifications on initial scan)
        if (isInitialScan) return
        if (!cfg.enableChat) return
        if (isOngoing) return

        val isMessaging = template.contains("MessagingStyle") ||
            notification.category == Notification.CATEGORY_MESSAGE
        val allowedByWhitelist = !cfg.filterChatPackages ||
            (sbn.packageName in cfg.allowedChatPackages) ||
            isMessaging

        if (!allowedByWhitelist) return
        publishChatOrCall(sbn, notification, extras, isCall = false)
    }

    private fun publishChatOrCall(
        sbn: StatusBarNotification,
        notification: Notification,
        extras: Bundle,
        isCall: Boolean
    ) {
        val (sender, message) = extractSenderAndMessage(sbn.packageName, extras)
        if (sender.isBlank() && message.isBlank()) return

        val largeBmp = BitmapUtils.iconToBitmap(this, notification.getLargeIcon(), 120)
        val smallBmp = BitmapUtils.iconToBitmap(this, notification.smallIcon, 72)
        val accent = BitmapUtils.extractAccentColor(largeBmp ?: smallBmp, if (isCall) 0xFF22C55EL else 0xFF34D399L)

        val allActions = extractActions(notification)
        val replyAction = allActions.firstOrNull { it.remoteInputs.isNotEmpty() }
        val nonReplyActions = allActions.filter { it.remoteInputs.isEmpty() }.take(2)

        IslandRepository.upsertChatNotification(
            IslandActivity.ChatNotification(
                id = "chat_${sbn.key}",
                packageName = sbn.packageName,
                appName = resolveAppName(sbn.packageName),
                sender = sender.ifBlank { resolveAppName(sbn.packageName) },
                message = message.ifBlank { if (isCall) "Panggilan berlangsung / masuk" else "Pesan baru" },
                timestampMs = sbn.postTime,
                avatar = largeBmp,
                appIcon = smallBmp,
                accentColorArgb = accent,
                contentIntent = notification.contentIntent,
                actions = nonReplyActions,
                replyAction = replyAction,
                isCall = isCall,
                isDemo = false
            )
        )
    }

    private fun extractSenderAndMessage(packageName: String, extras: Bundle): Pair<String, String> {
        val rawMessages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES, Bundle::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.mapNotNull { it as? Bundle }?.toTypedArray()
        }

        if (!rawMessages.isNullOrEmpty()) {
            val latest = rawMessages.last()
            val text = latest.getCharSequence("text")?.toString()?.trim().orEmpty()
            val sender = latest.getCharSequence("sender")?.toString()?.trim().orEmpty()
                .ifBlank { extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim().orEmpty() }
                .ifBlank { extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty() }
            if (text.isNotBlank()) return sender to text
        }

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        return title.ifBlank { resolveAppName(packageName) } to bigText.ifBlank { text }
    }

    private fun extractActions(notification: Notification): List<NotificationActionItem> {
        val raw = notification.actions ?: return emptyList()
        return raw.mapNotNull { act ->
            val title = act.title?.toString()?.trim() ?: return@mapNotNull null
            NotificationActionItem(
                title = title,
                pendingIntent = act.actionIntent,
                remoteInputs = act.remoteInputs?.toList().orEmpty()
            )
        }
    }

    private fun extractMillisFallback(vararg candidates: String): Long? {
        val regex = Regex("""(\d{1,2}):(\d{2})(?::(\d{2}))?""")
        for (c in candidates) {
            val match = regex.find(c) ?: continue
            val parts = match.groupValues.drop(1).filter { it.isNotEmpty() }.mapNotNull { it.toLongOrNull() }
            return when (parts.size) {
                2 -> (parts[0] * 60 + parts[1]) * 1000L
                3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000L
                else -> null
            }
        }
        return null
    }

    private fun resolveAppName(packageName: String): String {
        return runCatching {
            val ai = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(packageName)
    }
}
