package com.hyperpulse.island.service

import android.app.Notification
import android.app.NotificationManager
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
import com.hyperpulse.island.system.ScreenLockObserver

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
    private val lastSeenSignatureByKey = HashMap<String, String>()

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
        ScreenLockObserver.refresh(this)
        PermissionHelper.ensureActiveOverlayService(this)
        mediaObserver = MediaSessionObserver(
            context = this,
            hasActiveMediaNotification = ::hasActiveMediaNotificationForPackage
        ).also { it.start() }

        runCatching {
            activeNotifications?.forEach { parseAndPublish(it, rankingMap = currentRanking, isInitialScan = true) }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        isConnected = false
        mediaObserver?.stop()
        mediaObserver = null
        lastSeenSignatureByKey.clear()
    }

    override fun onDestroy() {
        isConnected = false
        mediaObserver?.stop()
        mediaObserver = null
        lastSeenSignatureByKey.clear()
        IslandRepository.replyHandler = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        if (sbn == null) return
        ScreenLockObserver.refresh(this)
        parseAndPublish(sbn, rankingMap = rankingMap ?: currentRanking, isInitialScan = false)
        mediaObserver?.refreshActiveSessions()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        lastSeenSignatureByKey.remove(sbn.key)
        IslandRepository.removeById("timer_${sbn.key}")
        IslandRepository.removeById("chat_${sbn.key}")
        IslandRepository.removeById("task_${sbn.key}")
        mediaObserver?.onNotificationRemoved(sbn.packageName)
        mediaObserver?.refreshActiveSessions()
    }

    private fun hasActiveMediaNotificationForPackage(packageName: String): Boolean {
        return runCatching {
            activeNotifications?.any { sbn ->
                if (sbn.packageName != packageName) return@any false
                val extras = sbn.notification?.extras ?: return@any false
                val template = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty()
                template.contains("MediaStyle") ||
                    (sbn.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
            } ?: false
        }.getOrDefault(false)
    }

    private fun parseAndPublish(
        sbn: StatusBarNotification,
        rankingMap: RankingMap?,
        isInitialScan: Boolean
    ) {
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

        // 4. Ongoing Navigation or active Download Progress
        val maxProgress = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val progress = extras.getInt(Notification.EXTRA_PROGRESS, 0)
        val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        val isNav = notification.category == Notification.CATEGORY_NAVIGATION
        val activeProgress = maxProgress > 0 && progress in 0 until maxProgress
        if (isOngoing && (isNav || activeProgress) && cfg.enableOngoing) {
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
        } else if (maxProgress > 0 && progress >= maxProgress) {
            IslandRepository.removeById("task_${sbn.key}")
        }

        // 5. Chat & Important Notifications
        if (isInitialScan) return
        if (!cfg.enableChat) return
        if (isOngoing) return

        // Skip silent low-importance notifications
        if (rankingMap != null) {
            val ranking = Ranking()
            if (rankingMap.getRanking(sbn.key, ranking) && ranking.importance < NotificationManager.IMPORTANCE_DEFAULT) {
                return
            }
        }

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

        val chatId = "chat_${sbn.key}"
        val signature = "${sbn.postTime}_${message.hashCode()}"

        if (!isCall) {
            if (IslandRepository.isChatSignatureDismissed(chatId, signature)) return
            val onlyAlertOnce = (notification.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0
            if (onlyAlertOnce && lastSeenSignatureByKey[sbn.key] == signature) return
            lastSeenSignatureByKey[sbn.key] = signature
        }

        val largeBmp = BitmapUtils.iconToBitmap(this, notification.getLargeIcon(), 120)
        val smallBmp = BitmapUtils.iconToBitmap(this, notification.smallIcon, 72)
        val accent = BitmapUtils.extractAccentColor(largeBmp ?: smallBmp, if (isCall) 0xFF22C55EL else 0xFF34D399L)

        val allActions = extractActions(notification)
        val replyAction = allActions.firstOrNull { it.remoteInputs.isNotEmpty() }
        val nonReplyActions = allActions.filter { it.remoteInputs.isEmpty() }.take(2)

        IslandRepository.upsertChatNotification(
            IslandActivity.ChatNotification(
                id = chatId,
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
