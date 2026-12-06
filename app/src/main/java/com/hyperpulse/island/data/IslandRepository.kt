package com.hyperpulse.island.data

import android.os.SystemClock
import com.hyperpulse.island.model.IslandActivity
import com.hyperpulse.island.model.IslandUiState
import com.hyperpulse.island.model.NotificationActionItem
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
    private val dismissedTempJobs = HashMap<String, Job>()

    private var autoCollapseJob: Job? = null
    private var chargingSplashJob: Job? = null
    private var builtInTimerJob: Job? = null

    private val _uiState = MutableStateFlow(IslandUiState())
    val uiState: StateFlow<IslandUiState> = _uiState.asStateFlow()

    // Callback hooks wired by active services so UI actions affect real system sessions
    var mediaControlsHandler: MediaControlsHandler? = null
    var replyHandler: ((IslandActivity.ChatNotification, String) -> Boolean)? = null

    interface MediaControlsHandler {
        fun togglePlayPause()
        fun next()
        fun previous()
        fun seekTo(positionMs: Long)
        fun openApp()
    }

    @Synchronized
    fun upsertMedia(media: IslandActivity.Media?) {
        val cfg = IslandPreferences.config.value
        if (!cfg.enableMusic || media == null) {
            activityMap.remove("media_session")
        } else {
            activityMap[media.id] = media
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
        dismissedTempJobs.remove(id)?.cancel()
        activityMap.remove(id)
        if (_uiState.value.selectedActivityId == id) {
            _uiState.value = _uiState.value.copy(selectedActivityId = null, isExpanded = false, isReplying = false)
        }
        recomputeState()
    }

    @Synchronized
    fun removeByPackageAndPrefix(prefix: String) {
        val keys = activityMap.keys.filter { it.startsWith(prefix) }
        keys.forEach {
            dismissedTempJobs.remove(it)?.cancel()
            activityMap.remove(it)
        }
        recomputeState()
    }

    @Synchronized
    fun upsertCharging(charging: IslandActivity.Charging, triggerSplash: Boolean) {
        val cfg = IslandPreferences.config.value
        if (!cfg.enableCharging) {
            activityMap.remove("charging_status")
            recomputeState()
            return
        }

        if (!charging.isCharging) {
            chargingSplashJob?.cancel()
            activityMap.remove("charging_status")
            recomputeState()
            return
        }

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
        if (IslandPreferences.config.value.keepChargingBadge && existing.isCharging) {
            activityMap["charging_status"] = existing.copy(showAsSplash = false)
        } else {
            activityMap.remove("charging_status")
        }
        recomputeState()
    }

    @Synchronized
    fun upsertChatNotification(chat: IslandActivity.ChatNotification) {
        val cfg = IslandPreferences.config.value
        if (!cfg.enableChat && !chat.isCall) return

        activityMap[chat.id] = chat
        val expand = if (cfg.autoExpandOnChat && !chat.isCall) true else _uiState.value.isExpanded

        // Non-call temporary chat heads automatically clear from the island after timeout
        // unless the user is currently expanded / typing a reply
        if (!chat.isCall) {
            dismissedTempJobs.remove(chat.id)?.cancel()
            val timeoutMs = (cfg.autoCollapseSeconds.coerceIn(3, 15)) * 1000L
            dismissedTempJobs[chat.id] = scope.launch {
                delay(timeoutMs)
                if (!_uiState.value.isReplying && !_uiState.value.isExpanded) {
                    removeById(chat.id)
                } else {
                    // Retry once user finishes interaction
                    delay(4000L)
                    if (!_uiState.value.isReplying && !_uiState.value.isExpanded) {
                        removeById(chat.id)
                    }
                }
            }
        }

        recomputeState(preferId = chat.id, forceExpanded = if (expand) true else null)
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
        if (primary is IslandActivity.Media && !primary.isDemo) {
            // For live music, collapse instead of killing the media session
            setExpanded(false)
            return
        }
        if (primary is IslandActivity.Timer && primary.isBuiltIn) {
            stopBuiltInTimer()
            return
        }
        removeById(primary.id)
    }

    @Synchronized
    fun setExpanded(expanded: Boolean) {
        val current = _uiState.value
        if (!expanded) {
            autoCollapseJob?.cancel()
            _uiState.value = current.copy(isExpanded = false, isReplying = false)
            // If primary was a temporary chat whose timer already passed, schedule clean fade
            val primary = current.primaryActivity
            if (primary is IslandActivity.ChatNotification && !primary.isCall && !dismissedTempJobs.containsKey(primary.id)) {
                dismissedTempJobs[primary.id] = scope.launch {
                    delay(2500L)
                    if (!_uiState.value.isExpanded) removeById(primary.id)
                }
            }
        } else if (current.primaryActivity != null) {
            _uiState.value = current.copy(isExpanded = true)
        }
    }

    @Synchronized
    fun setReplying(replying: Boolean) {
        _uiState.value = _uiState.value.copy(isReplying = replying)
    }

    @Synchronized
    fun sendReply(chat: IslandActivity.ChatNotification, replyText: String): Boolean {
        val trimmed = replyText.trim()
        if (trimmed.isEmpty()) return false

        if (chat.isDemo) {
            activityMap[chat.id] = chat.copy(
                message = "Anda membalas: \"$trimmed\"",
                timestampMs = System.currentTimeMillis()
            )
            setReplying(false)
            setExpanded(false)
            recomputeState(preferId = chat.id)
            return true
        }

        val ok = replyHandler?.invoke(chat, trimmed) ?: false
        if (ok) {
            setReplying(false)
            removeById(chat.id)
        }
        return ok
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
        upsertChatNotification(demoChat)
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
            primary == null -> false
            forceExpanded != null -> forceExpanded
            else -> current.isExpanded
        }

        _uiState.value = IslandUiState(
            activities = ordered,
            primaryActivity = primary,
            secondaryActivity = secondary,
            isExpanded = expanded,
            isReplying = if (expanded) current.isReplying else false,
            selectedActivityId = primary?.id
        )
    }

    private fun sortActivities(items: List<IslandActivity>): List<IslandActivity> {
        return items.sortedWith(compareBy<IslandActivity> { priorityRank(it) })
    }

    private fun priorityRank(item: IslandActivity): Int = when (item) {
        is IslandActivity.ChatNotification -> if (item.isCall) 0 else 1
        is IslandActivity.Charging -> if (item.showAsSplash) 2 else 6
        is IslandActivity.Timer -> if (!item.isPaused) 3 else 5
        is IslandActivity.Media -> if (item.isPlaying) 4 else 5
        is IslandActivity.OngoingTask -> 4
    }
}
