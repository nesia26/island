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
import com.hyperpulse.island.model.IslandStyleConfig
import com.hyperpulse.island.model.NotificationActionItem
import com.hyperpulse.island.model.NotificationHistoryEntry
import com.hyperpulse.island.system.BitmapUtils
import com.hyperpulse.island.system.MediaSessionObserver
import com.hyperpulse.island.system.PermissionHelper
import com.hyperpulse.island.system.ScreenLockObserver
import java.util.concurrent.ConcurrentHashMap

class IslandNotificationListenerService : NotificationListenerService() {

    companion object {
        @Volatile
        var isConnected: Boolean = false
            private set

        @Volatile
        private var activeInstance: IslandNotificationListenerService? = null

        private const val ALERT_WINDOW_CHANNEL_PREFIX = "com.android.server.wm.AlertWindowNotification - "
        private const val SNOOZE_OVERLAY_ALERT_MS = 365L * 24L * 60L * 60L * 1000L

        fun syncOverlayAlertSuppression() {
            activeInstance?.applyOverlayAlertSuppression()
        }

        private const val EXTRA_CHRONOMETER_COUNTDOWN = "android.chronometerCountDown"

        private val CLOCK_PACKAGES = setOf(
            "com.android.deskclock",
            "com.google.android.deskclock",
            "com.miui.clock"
        )

        private val BLOCKED_SYSTEM_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "miui.systemui.plugin",
            "com.android.settings",
            "com.miui.securitycenter",
            "com.xiaomi.misettings",
            "com.miui.powerkeeper",
            "com.miui.daemon",
            "com.xiaomi.xmsf",
            "com.xiaomi.finddevice",
            "com.google.android.gms"
        )

        private val RECORDER_CAST_PACKAGES = setOf(
            "com.miui.screenrecorder",
            "com.android.soundrecorder",
            "com.miui.soundrecorder",
            "com.milink.service",
            "com.xiaomi.mirror"
        )
    }

    private var mediaObserver: MediaSessionObserver? = null
    private val lastSeenSignatureByKey = HashMap<String, String>()
    private val selfCanceledKeys = ConcurrentHashMap.newKeySet<String>()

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
        activeInstance = this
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
        if (activeInstance === this) activeInstance = null
        mediaObserver?.stop()
        mediaObserver = null
        lastSeenSignatureByKey.clear()
        selfCanceledKeys.clear()
    }

    override fun onDestroy() {
        isConnected = false
        if (activeInstance === this) activeInstance = null
        mediaObserver?.stop()
        mediaObserver = null
        lastSeenSignatureByKey.clear()
        selfCanceledKeys.clear()
        IslandRepository.replyHandler = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        if (sbn == null) return
        ScreenLockObserver.refresh(this)
        parseAndPublish(sbn, rankingMap = rankingMap ?: currentRanking, isInitialScan = false)
        mediaObserver?.refreshActiveSessions()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?, reason: Int) {
        if (sbn == null) return
        // Ignore removal callbacks caused by our own cancelSystemNotifOnIsland action
        if (selfCanceledKeys.remove(sbn.key)) {
            return
        }
        lastSeenSignatureByKey.remove(sbn.key)
        if (reason == REASON_CLICK) {
            IslandRepository.removeNotificationHistoryBySbnKey(sbn.key)
        }
        IslandRepository.removeById("timer_${sbn.key}")
        IslandRepository.removeById("chat_${sbn.key}")
        IslandRepository.removeById("task_${sbn.key}")
        IslandRepository.setHotspotFromNotification(sbn.key, active = false)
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

    private fun applyOverlayAlertSuppression() {
        val hide = IslandPreferences.config.value.hideSystemOverlayAlert
        runCatching {
            if (hide) {
                activeNotifications?.forEach { sbn ->
                    if (isOwnOverlayAlertNotification(sbn)) {
                        snoozeNotification(sbn.key, SNOOZE_OVERLAY_ALERT_MS)
                    }
                }
            } else {
                snoozedNotifications?.forEach { sbn ->
                    if (isOwnOverlayAlertNotification(sbn)) {
                        snoozeNotification(sbn.key, 50L)
                    }
                }
            }
        }
    }

    private fun isOwnOverlayAlertNotification(sbn: StatusBarNotification): Boolean {
        if (sbn.packageName != "android") return false
        val expected = "$ALERT_WINDOW_CHANNEL_PREFIX$packageName"
        val channelId = sbn.notification?.channelId.orEmpty()
        val tag = sbn.tag.orEmpty()
        return channelId == expected || tag == expected
    }

    private fun parseAndPublish(
        sbn: StatusBarNotification,
        rankingMap: RankingMap?,
        isInitialScan: Boolean
    ) {
        if (sbn.packageName == packageName) return
        if (isOwnOverlayAlertNotification(sbn)) {
            if (IslandPreferences.config.value.hideSystemOverlayAlert) {
                runCatching { snoozeNotification(sbn.key, SNOOZE_OVERLAY_ALERT_MS) }
            }
            return
        }
        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notification.extras ?: Bundle.EMPTY
        val cfg = IslandPreferences.config.value

        // 1. Timer / Stopwatch detection (stays active until stopped/removed)
        val usesChronometer = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        val isClockPkg = sbn.packageName in CLOCK_PACKAGES
        val isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val isCountDown = extras.getBoolean(EXTRA_CHRONOMETER_COUNTDOWN, false)

        if ((isClockPkg || (usesChronometer && isCountDown && sbn.packageName !in BLOCKED_SYSTEM_PACKAGES)) && isOngoing && cfg.enableTimer) {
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

        // 4. Hotspot Portable & Meaningful Ongoing Activities (stay until ended!)
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val subtitle = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val combinedLower = "$title $subtitle".lowercase()

        if (isOngoing && cfg.enableOngoing) {
            if (isHotspotNotification(sbn.packageName, combinedLower)) {
                IslandRepository.setHotspotFromNotification(
                    sbnKey = sbn.key,
                    active = true,
                    title = title.ifBlank { "Hotspot Portable Aktif" },
                    subtitle = subtitle.ifBlank { "Berbagi koneksi Wi-Fi" },
                    contentIntent = notification.contentIntent,
                    actions = extractActions(notification).filter { it.remoteInputs.isEmpty() }.take(2)
                )
                return
            }

            if (sbn.packageName in BLOCKED_SYSTEM_PACKAGES ||
                isSystemNoiseOngoing(sbn.packageName, combinedLower, notification.category)
            ) {
                return
            }

            val maxProgress = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
            val progress = extras.getInt(Notification.EXTRA_PROGRESS, 0)
            val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)

            if (maxProgress > 0 && progress >= maxProgress) {
                IslandRepository.removeById("task_${sbn.key}")
                return
            }

            val isKnownOngoingApp = sbn.packageName in RECORDER_CAST_PACKAGES ||
                notification.category == Notification.CATEGORY_NAVIGATION ||
                combinedLower.contains("rekam") ||
                combinedLower.contains("record") ||
                combinedLower.contains("vpn") ||
                combinedLower.contains("cast") ||
                combinedLower.contains("proyeksi")

            val activeProgress = maxProgress > 0 && progress in 0 until maxProgress
            val isChatBgSync = sbn.packageName in IslandStyleConfig.DEFAULT_CHAT_PACKAGES && !activeProgress

            if (!isChatBgSync && (isKnownOngoingApp || activeProgress)) {
                val iconBmp = BitmapUtils.iconToBitmap(this, notification.getLargeIcon() ?: notification.smallIcon, 96)
                val accent = BitmapUtils.extractAccentColor(iconBmp, 0xFF60A5FAL)
                IslandRepository.upsertOngoingTask(
                    IslandActivity.OngoingTask(
                        id = "task_${sbn.key}",
                        packageName = sbn.packageName,
                        appName = resolveAppName(sbn.packageName),
                        title = title.ifBlank { resolveAppName(sbn.packageName) },
                        subtitle = subtitle,
                        progress = progress,
                        maxProgress = maxProgress,
                        indeterminate = indeterminate,
                        icon = iconBmp,
                        accentColorArgb = accent,
                        contentIntent = notification.contentIntent,
                        actions = extractActions(notification).filter { it.remoteInputs.isEmpty() }.take(2),
                        isHotspot = false
                    )
                )
                return
            }
        }

        // 5. Chat & Important Notifications (temporary auto-dismissing heads-up + 10-item history)
        if (isInitialScan) return
        if (isOngoing) return
        if (sbn.packageName in BLOCKED_SYSTEM_PACKAGES) return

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

        if (!cfg.enableChat || !allowedByWhitelist) {
            recordGeneralNotificationHistory(sbn, notification, extras, title, subtitle)
            return
        }
        val published = publishChatOrCall(sbn, notification, extras, isCall = false)

        if (published && cfg.cancelSystemNotifOnIsland && isConnected) {
            if (selfCanceledKeys.size > 128) selfCanceledKeys.clear()
            selfCanceledKeys.add(sbn.key)
            runCatching { cancelNotification(sbn.key) }
                .onFailure { selfCanceledKeys.remove(sbn.key) }
        }
    }

    private fun recordGeneralNotificationHistory(
        sbn: StatusBarNotification,
        notification: Notification,
        extras: Bundle,
        fallbackTitle: String,
        fallbackText: String
    ) {
        val (parsedSender, parsedMessage) = extractSenderAndMessage(sbn.packageName, extras)
        val sender = parsedSender.ifBlank { fallbackTitle }.trim()
        val body = parsedMessage.ifBlank { fallbackText }.trim()
        if (sender.isBlank() && body.isBlank()) return

        val historyKey = "hist_${sbn.key}_${sbn.postTime}"
        val iconBmp = BitmapUtils.iconToBitmap(this, notification.getLargeIcon() ?: notification.smallIcon, 72)
        val accent = BitmapUtils.extractAccentColor(iconBmp, 0xFF38BDF8L)
        val appLabel = resolveAppName(sbn.packageName)

        IslandRepository.recordNotificationHistory(
            NotificationHistoryEntry(
                id = historyKey,
                sbnKey = sbn.key,
                packageName = sbn.packageName,
                appName = appLabel,
                senderOrTitle = sender.ifBlank { appLabel },
                message = body.ifBlank { "Notifikasi baru" },
                timestampMs = sbn.postTime,
                icon = iconBmp,
                accentColorArgb = accent,
                contentIntent = notification.contentIntent,
                isChat = false
            )
        )
    }

    private fun isHotspotNotification(pkg: String, combinedLower: String): Boolean {
        val fromSystem = pkg == "android" || pkg == "com.android.systemui" ||
            pkg == "com.android.settings" || pkg.contains("tethering") || pkg.contains("wifi")
        if (!fromSystem) return false
        return combinedLower.contains("hotspot") ||
            combinedLower.contains("tethering") ||
            combinedLower.contains("penambatan") ||
            combinedLower.contains("berbagi koneksi")
    }

    private fun isSystemNoiseOngoing(pkg: String, combinedLower: String, category: String?): Boolean {
        // BatteryMonitor already handles charging/USB power status cleanly
        if ((pkg == "android" || pkg == "com.android.systemui" || pkg == "com.android.settings") &&
            (combinedLower.contains("charging this device") ||
                combinedLower.contains("mengisi daya perangkat") ||
                combinedLower.contains("usb debugging") ||
                combinedLower.contains("debug usb") ||
                combinedLower.contains("berjalan di latar belakang") ||
                combinedLower.contains("running in the background") ||
                combinedLower.contains("displaying over other apps") ||
                combinedLower.contains("menampilkan di atas aplikasi lain"))
        ) {
            return true
        }
        if (category == Notification.CATEGORY_SERVICE && (pkg == "android" || pkg == "com.android.systemui")) {
            return true
        }
        return false
    }

    private fun publishChatOrCall(
        sbn: StatusBarNotification,
        notification: Notification,
        extras: Bundle,
        isCall: Boolean
    ): Boolean {
        val (sender, message) = extractSenderAndMessage(sbn.packageName, extras)
        if (sender.isBlank() && message.isBlank()) return false

        val chatId = "chat_${sbn.key}"
        val signature = "${sbn.postTime}_${message.hashCode()}"

        if (!isCall) {
            if (IslandRepository.isChatSignatureDismissed(chatId, signature)) return false
            val onlyAlertOnce = (notification.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0
            if (onlyAlertOnce && lastSeenSignatureByKey[sbn.key] == signature) return false
            lastSeenSignatureByKey[sbn.key] = signature
        }

        val largeBmp = BitmapUtils.iconToBitmap(this, notification.getLargeIcon(), 120)
        val smallBmp = BitmapUtils.iconToBitmap(this, notification.smallIcon, 72)
        val accent = BitmapUtils.extractAccentColor(largeBmp ?: smallBmp, if (isCall) 0xFF22C55EL else 0xFF34D399L)

        val allActions = extractActions(notification)
        val replyAction = allActions.firstOrNull { it.remoteInputs.isNotEmpty() }
        val nonReplyActions = allActions.filter { it.remoteInputs.isEmpty() }.take(2)

        val appLabel = resolveAppName(sbn.packageName)
        val resolvedSender = sender.ifBlank { appLabel }
        val resolvedMessage = message.ifBlank { if (isCall) "Panggilan berlangsung / masuk" else "Pesan baru" }

        IslandRepository.recordNotificationHistory(
            NotificationHistoryEntry(
                id = "hist_${sbn.key}_${sbn.postTime}",
                sbnKey = sbn.key,
                packageName = sbn.packageName,
                appName = appLabel,
                senderOrTitle = resolvedSender,
                message = resolvedMessage,
                timestampMs = sbn.postTime,
                icon = largeBmp ?: smallBmp,
                accentColorArgb = accent,
                contentIntent = notification.contentIntent,
                isChat = true
            )
        )

        IslandRepository.upsertChatNotification(
            IslandActivity.ChatNotification(
                id = chatId,
                packageName = sbn.packageName,
                appName = appLabel,
                sender = resolvedSender,
                message = resolvedMessage,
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
        return true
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
