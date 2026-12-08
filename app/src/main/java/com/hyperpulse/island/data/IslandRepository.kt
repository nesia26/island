package com.hyperpulse.island.data

import android.app.PendingIntent
import android.os.SystemClock
import com.hyperpulse.island.model.IslandActivity
import com.hyperpulse.island.model.IslandUiState
import com.hyperpulse.island.model.NotificationActionItem
import com.hyperpulse.island.model.NotificationHistoryEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

object IslandRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val activityMap = LinkedHashMap<String, IslandActivity>()
    private val dismissedChatSignatures = HashMap<String, String>()

    private var hotspotBroadcastActive: Boolean = false
    private var hotspotNotificationKey: String? = null
    private var chargingDismissedByUser: Boolean = false

    private var expiryTickerJob: Job? = null
    private var chargingSplashJob: Job? = null
    private var builtInTimerJob: Job? = null

    private const val MAX_NOTIFICATION_HISTORY = 10
    private val notificationHistoryList = ArrayList<NotificationHistoryEntry>()

    private val _uiState = MutableStateFlow(IslandUiState())
    val uiState: StateFlow<IslandUiState> = _uiState.asStateFlow()

    private val _notificationHistory = MutableStateFlow<List<NotificationHistoryEntry>>(emptyList())
    val notificationHistory: StateFlow<List<NotificationHistoryEntry>> = _notificationHistory.asStateFlow()

    private val _isDeviceLocked = MutableStateFlow(false)
    val isDeviceLocked: StateFlow<Boolean> = _isDeviceLocked.asStateFlow()

    var mediaControlsHandler: MediaControlsHandler? = null
    var replyHandler: ((IslandActivity.ChatNotification, String) -> Boolean)? = null

    interface MediaControlsHandler {
        fun togglePlayPause()
        fun next()
        fun previous()
        fun seekTo(positionMs: Long)
        fun openApp(context: android.content.Context): Boolean
        fun dismissCurrentSession()
    }

    fun setDeviceLocked(locked: Boolean) {
        if (_isDeviceLocked.value != locked) {
            _isDeviceLocked.value = locked
            if (locked && _uiState.value.isReplying) {
                setReplying(false)
            }
        }
    }

    @Synchronized
    fun recordNotificationHistory(entry: NotificationHistoryEntry) {
        notificationHistoryList.removeAll { existing ->
            existing.id == entry.id ||
                (existing.sbnKey == entry.sbnKey && existing.message == entry.message) ||
                (existing.packageName == entry.packageName &&
                    existing.senderOrTitle == entry.senderOrTitle &&
                    existing.message == entry.message &&
                    kotlin.math.abs(existing.timestampMs - entry.timestampMs) <= 2500L)
        }
        notificationHistoryList.add(0, entry)
        while (notificationHistoryList.size > MAX_NOTIFICATION_HISTORY) {
            notificationHistoryList.removeAt(notificationHistoryList.lastIndex)
        }
        _notificationHistory.value = notificationHistoryList.toList()
    }

    @Synchronized
    fun removeNotificationHistory(
        entry: NotificationHistoryEntry,
        dismissMatchingActiveChat: Boolean = false
    ) {
        if (notificationHistoryList.removeAll { it.id == entry.id }) {
            _notificationHistory.value = notificationHistoryList.toList()
        }
        if (dismissMatchingActiveChat) {
            val activeId = if (entry.isDemo) "demo_chat" else "chat_${entry.sbnKey}"
            val existing = activityMap[activeId] as? IslandActivity.ChatNotification
            if (existing != null && !existing.isCall && existing.timestampMs == entry.timestampMs) {
                dismissedChatSignatures[activeId] = "${existing.timestampMs}_${existing.message.hashCode()}"
                activityMap.remove(activeId)
                recomputeState()
            }
        }
    }

    @Synchronized
    fun removeNotificationHistoryBySbnKey(sbnKey: String) {
        if (notificationHistoryList.removeAll { it.sbnKey == sbnKey }) {
            _notificationHistory.value = notificationHistoryList.toList()
        }
    }

    @Synchronized
    fun removeNotificationHistoryForChat(chat: IslandActivity.ChatNotification) {
        val rawSbnKey = chat.id.removePrefix("chat_")
        val removed = notificationHistoryList.removeAll { entry ->
            (chat.isDemo && entry.isDemo) ||
                (!chat.isDemo && (
                    entry.sbnKey == rawSbnKey ||
                        (entry.packageName == chat.packageName &&
                            entry.timestampMs == chat.timestampMs &&
                            entry.message == chat.message)
                    ))
        }
        if (removed) {
            _notificationHistory.value = notificationHistoryList.toList()
        }
    }

    @Synchronized
    fun clearNotificationHistory() {
        notificationHistoryList.clear()
        _notificationHistory.value = emptyList()
    }

    @Synchronized
    fun isChatSignatureDismissed(id: String, signature: String): Boolean {
        return dismissedChatSignatures[id] == signature
    }

    @Synchronized
    fun upsertMedia(media: IslandActivity.Media?) {
        val cfg = IslandPreferences.config.value
        if (!cfg.enableMusic || media == null) {
            activityMap.remove("media_session")
            if (_uiState.value.selectedActivityId == "media_session") {
                _uiState.value = _uiState.value.copy(selectedActivityId = null, isExpanded = false, isReplying = false)
            }
        } else {
            activityMap[media.id] = media
            if (!media.isPlaying && media.pausedAutoHideAtElapsedMs != null) {
                ensureExpiryLoopRunning()
            }
        }
        recomputeState()
    }

    @Synchronized
    fun upsertTimer(timer: IslandActivity.Timer) {
        if (!IslandPreferences.config.value.enableTimer) return
        activityMap[timer.id] = timer
        recomputeState()
    }

    @Synchronized
    fun removeById(id: String) {
        activityMap.remove(id)
        if (_uiState.value.selectedActivityId == id) {
            _uiState.value = _uiState.value.copy(selectedActivityId = null, isExpanded = false, isReplying = false)
        }
        recomputeState()
    }

    @Synchronized
    fun upsertCharging(charging: IslandActivity.Charging, triggerSplash: Boolean) {
        val cfg = IslandPreferences.config.value
        if (!cfg.enableCharging || !charging.isCharging) {
            chargingDismissedByUser = false
            chargingSplashJob?.cancel()
            activityMap.remove("charging_status")
            recomputeState()
            return
        }

        if (triggerSplash) {
            chargingDismissedByUser = false
        }
        if (chargingDismissedByUser) return

        val shouldShow = triggerSplash || cfg.keepChargingBadge
        if (!shouldShow) {
            activityMap.remove("charging_status")
            recomputeState()
            return
        }

        activityMap[charging.id] = charging
        if (triggerSplash) {
            chargingSplashJob?.cancel()
            chargingSplashJob = scope.launch {
                delay(4000L)
                expireChargingSplash()
            }
        }
        recomputeState(preferId = if (triggerSplash) charging.id else null)
    }

    @Synchronized
    private fun expireChargingSplash() {
        val existing = activityMap["charging_status"] as? IslandActivity.Charging ?: return
        if (IslandPreferences.config.value.keepChargingBadge && existing.isCharging && !chargingDismissedByUser) {
            activityMap["charging_status"] = existing.copy(showAsSplash = false)
        } else {
            activityMap.remove("charging_status")
        }
        recomputeState()
    }

    @Synchronized
    fun setHotspotFromBroadcast(active: Boolean) {
        hotspotBroadcastActive = active
        if (!active && hotspotNotificationKey == null) {
            removeById("system_hotspot")
            return
        }
        if (!active) {
            // If broadcast explicitly says disabled, clear notification fallback too
            hotspotNotificationKey = null
            removeById("system_hotspot")
            return
        }
        if (!IslandPreferences.config.value.enableOngoing) return
        val existing = activityMap["system_hotspot"] as? IslandActivity.OngoingTask
        activityMap["system_hotspot"] = existing ?: IslandActivity.OngoingTask(
            id = "system_hotspot",
            packageName = "com.android.settings",
            appName = "Hotspot",
            title = "Hotspot Portable Aktif",
            subtitle = "Berbagi koneksi Wi-Fi",
            progress = 0,
            maxProgress = 0,
            indeterminate = false,
            accentColorArgb = 0xFF38BDF8L,
            isHotspot = true
        )
        recomputeState()
    }

    @Synchronized
    fun setHotspotFromNotification(
        sbnKey: String,
        active: Boolean,
        title: String = "Hotspot Portable Aktif",
        subtitle: String = "Berbagi koneksi Wi-Fi",
        contentIntent: PendingIntent? = null,
        actions: List<NotificationActionItem> = emptyList()
    ) {
        if (active) {
            if (!IslandPreferences.config.value.enableOngoing) return
            hotspotNotificationKey = sbnKey
            activityMap["system_hotspot"] = IslandActivity.OngoingTask(
                id = "system_hotspot",
                packageName = "com.android.settings",
                appName = "Hotspot",
                title = title.ifBlank { "Hotspot Portable Aktif" },
                subtitle = subtitle.ifBlank { "Berbagi koneksi Wi-Fi" },
                progress = 0,
                maxProgress = 0,
                indeterminate = false,
                accentColorArgb = 0xFF38BDF8L,
                contentIntent = contentIntent,
                actions = actions,
                isHotspot = true
            )
            recomputeState()
        } else if (hotspotNotificationKey == sbnKey) {
            hotspotNotificationKey = null
            if (!hotspotBroadcastActive) {
                removeById("system_hotspot")
            }
        }
    }

    @Synchronized
    fun upsertChatNotification(chat: IslandActivity.ChatNotification) {
        val cfg = IslandPreferences.config.value
        if (!cfg.enableChat && !chat.isCall) return

        val timeoutMs = (cfg.autoCollapseSeconds.coerceIn(3, 15)) * 1000L
        val timedChat = if (chat.isCall) {
            chat.copy(expiresAtElapsedMs = null)
        } else {
            chat.copy(expiresAtElapsedMs = SystemClock.elapsedRealtime() + timeoutMs)
        }

        dismissedChatSignatures.remove(chat.id)
        activityMap[chat.id] = timedChat

        val expand = if (cfg.autoExpandOnChat && !chat.isCall && !_isDeviceLocked.value) true else _uiState.value.isExpanded
        recomputeState(preferId = chat.id, forceExpanded = if (expand) true else null)
        if (!chat.isCall) {
            ensureExpiryLoopRunning()
        }
    }

    @Synchronized
    fun upsertOngoingTask(task: IslandActivity.OngoingTask) {
        if (!IslandPreferences.config.value.enableOngoing) return
        activityMap[task.id] = task
        recomputeState()
    }

    @Synchronized
    fun selectActivity(id: String) {
        if (activityMap.containsKey(id)) {
            recomputeState(preferId = id)
        }
    }

    @Synchronized
    fun cycleNextActivity() {
        val ordered = sortActivities(activityMap.values.toList())
        if (ordered.size <= 1) return
        val currentId = _uiState.value.primaryActivity?.id
        val idx = ordered.indexOfFirst { it.id == currentId }
        val next = ordered[(idx + 1) % ordered.size]
        recomputeState(preferId = next.id)
    }

    @Synchronized
    fun dismissPrimary() {
        val primary = _uiState.value.primaryActivity ?: return
        when (primary) {
            is IslandActivity.Media -> {
                if (primary.isDemo) {
                    removeById(primary.id)
                } else {
                    mediaControlsHandler?.dismissCurrentSession()
                    removeById(primary.id)
                }
            }
            is IslandActivity.Charging -> {
                chargingDismissedByUser = true
                chargingSplashJob?.cancel()
                removeById(primary.id)
            }
            is IslandActivity.Timer -> {
                if (primary.isBuiltIn) {
                    stopBuiltInTimer()
                } else {
                    removeById(primary.id)
                }
            }
            is IslandActivity.ChatNotification -> {
                dismissedChatSignatures[primary.id] = "${primary.timestampMs}_${primary.message.hashCode()}"
                removeById(primary.id)
            }
            else -> removeById(primary.id)
        }
    }

    @Synchronized
    fun setExpanded(expanded: Boolean) {
        val current = _uiState.value
        if (!expanded) {
            val primary = current.primaryActivity
            if (primary is IslandActivity.ChatNotification && !primary.isCall) {
                val now = SystemClock.elapsedRealtime()
                val currentExp = primary.expiresAtElapsedMs ?: now
                if (currentExp <= now + 1500L) {
                    activityMap[primary.id] = primary.copy(expiresAtElapsedMs = now + 1500L)
                }
                ensureExpiryLoopRunning()
            }
            _uiState.value = current.copy(isExpanded = false, isReplying = false)
            recomputeState()
        } else if (current.primaryActivity != null || IslandPreferences.config.value.showIdlePill) {
            _uiState.value = current.copy(isExpanded = true)
        }
    }

    @Synchronized
    fun setReplying(replying: Boolean) {
        if (_isDeviceLocked.value && replying) return
        _uiState.value = _uiState.value.copy(isReplying = replying)
    }

    @Synchronized
    fun sendReply(chat: IslandActivity.ChatNotification, replyText: String): Boolean {
        val trimmed = replyText.trim()
        if (trimmed.isEmpty()) return false

        if (chat.isDemo) {
            activityMap[chat.id] = chat.copy(
                message = "Anda membalas: \"$trimmed\"",
                timestampMs = System.currentTimeMillis(),
                expiresAtElapsedMs = SystemClock.elapsedRealtime() + 2500L
            )
            setReplying(false)
            setExpanded(false)
            recomputeState(preferId = chat.id)
            ensureExpiryLoopRunning()
            return true
        }

        val ok = replyHandler?.invoke(chat, trimmed) ?: false
        if (ok) {
            setReplying(false)
            dismissedChatSignatures[chat.id] = "${chat.timestampMs}_${chat.message.hashCode()}"
            removeById(chat.id)
        }
        return ok
    }

    private fun ensureExpiryLoopRunning() {
        if (expiryTickerJob?.isActive == true) return
        expiryTickerJob = scope.launch {
            while (true) {
                delay(400L)
                val now = SystemClock.elapsedRealtime()
                val shouldContinue = processExpirations(now)
                if (!shouldContinue) break
            }
        }
    }

    @Synchronized
    private fun processExpirations(now: Long): Boolean {
        val ui = _uiState.value
        val toRemove = ArrayList<String>()

        for (item in activityMap.values) {
            val isFocusedExpanded = ui.isExpanded && ui.primaryActivity?.id == item.id
            when (item) {
                is IslandActivity.ChatNotification -> {
                    val exp = item.expiresAtElapsedMs
                    if (!item.isCall && exp != null && now >= exp && !isFocusedExpanded && !ui.isReplying) {
                        dismissedChatSignatures[item.id] = "${item.timestampMs}_${item.message.hashCode()}"
                        toRemove.add(item.id)
                    }
                }
                is IslandActivity.Media -> {
                    val hideAt = item.pausedAutoHideAtElapsedMs
                    if (!item.isPlaying && !item.isDemo && hideAt != null && now >= hideAt && !isFocusedExpanded) {
                        mediaControlsHandler?.dismissCurrentSession()
                        toRemove.add(item.id)
                    }
                }
                else -> Unit
            }
        }

        if (toRemove.isNotEmpty()) {
            toRemove.forEach { id ->
                activityMap.remove(id)
                if (_uiState.value.selectedActivityId == id) {
                    _uiState.value = _uiState.value.copy(selectedActivityId = null, isExpanded = false, isReplying = false)
                }
            }
            recomputeState()
        }

        return activityMap.values.any {
            (it is IslandActivity.ChatNotification && !it.isCall && it.expiresAtElapsedMs != null) ||
                (it is IslandActivity.Media && !it.isPlaying && !it.isDemo && it.pausedAutoHideAtElapsedMs != null)
        }
    }

    // ---- Built-in Quick Timer + Demo Simulator Triggers ----

    @Synchronized
    fun startBuiltInTimer(durationSeconds: Int, label: String = "Timer Cepat") {
        builtInTimerJob?.cancel()
        val durationMs = durationSeconds * 1000L
        val targetElapsed = SystemClock.elapsedRealtime() + durationMs
        val timer = IslandActivity.Timer(
            id = "built_in_timer",
            packageName = "com.hyperpulse.island",
            label = label,
            isCountDown = true,
            targetOrBaseElapsedMs = targetElapsed,
            totalDurationMs = durationMs,
            isPaused = false,
            isBuiltIn = true,
            actions = listOf(
                NotificationActionItem(title = "Jeda", isDemo = true, demoActionTag = "builtin_timer_toggle"),
                NotificationActionItem(title = "Hentikan", isDemo = true, demoActionTag = "builtin_timer_stop")
            )
        )
        upsertTimer(timer)
        recomputeState(preferId = timer.id)

        builtInTimerJob = scope.launch {
            while (true) {
                val active = activityMap["built_in_timer"] as? IslandActivity.Timer ?: break
                if (!active.isPaused) {
                    val remaining = active.targetOrBaseElapsedMs - SystemClock.elapsedRealtime()
                    if (remaining <= 0L) {
                        activityMap["built_in_timer"] = active.copy(
                            label = "$label Selesai!",
                            pausedDisplayMs = 0L,
                            isPaused = true
                        )
                        recomputeState(preferId = "built_in_timer")
                        delay(3000L)
                        removeById("built_in_timer")
                        break
                    }
                }
                delay(500L)
            }
        }
    }

    @Synchronized
    fun handleBuiltInOrDemoAction(tag: String) {
        when (tag) {
            "builtin_timer_toggle" -> {
                val t = activityMap["built_in_timer"] as? IslandActivity.Timer ?: return
                val now = SystemClock.elapsedRealtime()
                val updated = if (t.isPaused) {
                    val rem = t.pausedDisplayMs ?: 0L
                    t.copy(
                        isPaused = false,
                        targetOrBaseElapsedMs = now + rem,
                        pausedDisplayMs = null,
                        actions = listOf(
                            NotificationActionItem(title = "Jeda", isDemo = true, demoActionTag = "builtin_timer_toggle"),
                            NotificationActionItem(title = "Hentikan", isDemo = true, demoActionTag = "builtin_timer_stop")
                        )
                    )
                } else {
                    val rem = (t.targetOrBaseElapsedMs - now).coerceAtLeast(0L)
                    t.copy(
                        isPaused = true,
                        pausedDisplayMs = rem,
                        actions = listOf(
                            NotificationActionItem(title = "Lanjut", isDemo = true, demoActionTag = "builtin_timer_toggle"),
                            NotificationActionItem(title = "Hentikan", isDemo = true, demoActionTag = "builtin_timer_stop")
                        )
                    )
                }
                activityMap["built_in_timer"] = updated
                recomputeState(preferId = t.id)
            }
            "builtin_timer_stop" -> stopBuiltInTimer()
            "demo_media_toggle" -> {
                val m = activityMap["media_session"] as? IslandActivity.Media ?: return
                if (!m.isDemo) return
                val now = SystemClock.elapsedRealtime()
                val elapsed = if (m.isPlaying) {
                    (m.positionMs + ((now - m.lastPositionUpdateElapsedMs) * m.playbackSpeed).toLong())
                        .coerceIn(0L, m.durationMs)
                } else {
                    m.positionMs
                }
                activityMap["media_session"] = m.copy(
                    isPlaying = !m.isPlaying,
                    positionMs = elapsed,
                    lastPositionUpdateElapsedMs = now
                )
                recomputeState(preferId = m.id)
            }
            "demo_chat_mark_read" -> removeById("demo_chat")
        }
    }

    @Synchronized
    fun stopBuiltInTimer() {
        builtInTimerJob?.cancel()
        builtInTimerJob = null
        removeById("built_in_timer")
    }

    @Synchronized
    fun triggerDemoMusic() {
        val now = SystemClock.elapsedRealtime()
        val demo = IslandActivity.Media(
            id = "media_session",
            packageName = "com.spotify.music",
            appName = "Spotify (Demo)",
            title = "Midnight City (HyperOS Mix)",
            artist = "M83 • HyperPulse Preview",
            isPlaying = true,
            durationMs = 243_000L,
            positionMs = 68_000L,
            lastPositionUpdateElapsedMs = now,
            playbackSpeed = 1f,
            accentColorArgb = 0xFF38BDF8L,
            isDemo = true
        )
        upsertMedia(demo)
        recomputeState(preferId = demo.id)
    }

    @Synchronized
    fun triggerDemoCharging() {
        chargingDismissedByUser = false
        upsertCharging(
            IslandActivity.Charging(
                levelPercent = 67,
                isCharging = true,
                plugTypeLabel = "67W Turbo Charge (Demo)",
                temperatureCelsius = 34.2f,
                currentMa = 4250,
                showAsSplash = true,
                updatedAtElapsedMs = SystemClock.elapsedRealtime()
            ),
            triggerSplash = true
        )
    }

    @Synchronized
    fun triggerDemoChat() {
        val demoChat = IslandActivity.ChatNotification(
            id = "demo_chat",
            packageName = "com.whatsapp",
            appName = "WhatsApp (Demo)",
            sender = "Raka Pratama",
            message = "Bro, tampilan HyperIsland di Xiaomi 12 Lite udah mulus banget nih!",
            timestampMs = System.currentTimeMillis(),
            accentColorArgb = 0xFF25D366L,
            actions = listOf(
                NotificationActionItem(
                    title = "Tandai Dibaca",
                    isDemo = true,
                    demoActionTag = "demo_chat_mark_read"
                )
            ),
            replyAction = NotificationActionItem(
                title = "Balas",
                isDemo = true,
                demoActionTag = "demo_chat_reply"
            ),
            isDemo = true
        )
        recordNotificationHistory(
            NotificationHistoryEntry(
                id = "demo_chat_${demoChat.timestampMs}",
                sbnKey = demoChat.id,
                packageName = demoChat.packageName,
                appName = demoChat.appName,
                senderOrTitle = demoChat.sender,
                message = demoChat.message,
                timestampMs = demoChat.timestampMs,
                accentColorArgb = demoChat.accentColorArgb,
                isChat = true,
                isDemo = true
            )
        )
        upsertChatNotification(demoChat)
    }

    @Synchronized
    fun triggerDemoHotspot() {
        setHotspotFromNotification(
            sbnKey = "demo_hotspot",
            active = true,
            title = "Hotspot Portable Aktif (Demo)",
            subtitle = "2 perangkat terhubung"
        )
    }

    @Synchronized
    fun clearAllDemos() {
        val toRemove = activityMap.values.filter {
            (it is IslandActivity.Media && it.isDemo) ||
                (it is IslandActivity.ChatNotification && it.isDemo) ||
                it.id == "built_in_timer" ||
                (it is IslandActivity.Charging && it.plugTypeLabel.contains("Demo"))
        }.map { it.id }
        toRemove.forEach { removeById(it) }
        if (hotspotNotificationKey == "demo_hotspot") {
            setHotspotFromNotification("demo_hotspot", active = false)
        }
        if (notificationHistoryList.removeAll { it.isDemo }) {
            _notificationHistory.value = notificationHistoryList.toList()
        }
    }

    @Synchronized
    fun refreshVisibilityFromConfig() {
        val cfg = IslandPreferences.config.value
        if (!cfg.enableMusic) activityMap.remove("media_session")
        if (!cfg.enableTimer) activityMap.keys.filter { it.contains("timer") || it.contains("clock") }.forEach { activityMap.remove(it) }
        if (!cfg.enableCharging) activityMap.remove("charging_status")
        if (!cfg.enableChat) activityMap.values.filterIsInstance<IslandActivity.ChatNotification>().filter { !it.isCall }.map { it.id }.forEach { activityMap.remove(it) }
        if (!cfg.enableOngoing) activityMap.values.filterIsInstance<IslandActivity.OngoingTask>().map { it.id }.forEach { activityMap.remove(it) }
        recomputeState()
    }

    private fun recomputeState(preferId: String? = null, forceExpanded: Boolean? = null) {
        val ordered = sortActivities(activityMap.values.toList())
        val current = _uiState.value

        val preferredId = preferId ?: current.selectedActivityId
        val primary = ordered.firstOrNull { it.id == preferredId } ?: ordered.firstOrNull()
        val secondary = if (IslandPreferences.config.value.enableDualPill) {
            ordered.firstOrNull { it.id != primary?.id }
        } else {
            null
        }

        val expanded = when {
            forceExpanded != null -> forceExpanded
            primary == null -> current.isExpanded && IslandPreferences.config.value.showIdlePill
            else -> current.isExpanded
        }

        _uiState.value = IslandUiState(
            activities = ordered,
            primaryActivity = primary,
            secondaryActivity = secondary,
            isExpanded = expanded,
            isReplying = if (expanded && !_isDeviceLocked.value) current.isReplying else false,
            selectedActivityId = primary?.id
        )
    }

    private fun sortActivities(items: List<IslandActivity>): List<IslandActivity> {
        return items.sortedWith(compareBy { priorityRank(it) })
    }

    private fun priorityRank(item: IslandActivity): Int = when (item) {
        is IslandActivity.ChatNotification -> if (item.isCall) 0 else 1
        is IslandActivity.Charging -> if (item.showAsSplash) 2 else 6
        is IslandActivity.Timer -> if (!item.isPaused) 3 else 5
        is IslandActivity.Media -> if (item.isPlaying) 4 else 5
        is IslandActivity.OngoingTask -> if (item.isHotspot) 4 else 4
    }
}
