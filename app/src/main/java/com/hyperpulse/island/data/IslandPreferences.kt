package com.hyperpulse.island.data

import android.content.Context
import android.content.SharedPreferences
import com.hyperpulse.island.model.AppFilterPreset
import com.hyperpulse.island.model.IslandStyleConfig
import com.hyperpulse.island.system.ShortcutHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object IslandPreferences {
    private const val PREFS_NAME = "hyperpulse_island_prefs"
    private const val CURRENT_SCHEMA_VERSION = 4

    private const val KEY_SCHEMA_VERSION = "prefs_schema_version"
    private const val KEY_OFFSET_X = "offset_x_dp"
    private const val KEY_OFFSET_Y = "offset_y_dp"
    private const val KEY_CAMERA_GAP = "camera_gap_dp"
    private const val KEY_COLLAPSED_HEIGHT = "collapsed_height_dp"
    private const val KEY_CORNER_RADIUS = "corner_radius_dp"
    private const val KEY_PILL_OPACITY = "pill_opacity"
    private const val KEY_SHOW_IDLE_PILL = "show_idle_pill"
    private const val KEY_SHOW_IDLE_EYES = "show_idle_eyes"
    private const val KEY_SHORTCUT_PACKAGES = "shortcut_packages"
    private const val KEY_ENABLE_DUAL_PILL = "enable_dual_pill"
    private const val KEY_ENABLE_MUSIC = "enable_music"
    private const val KEY_ENABLE_TIMER = "enable_timer"
    private const val KEY_ENABLE_CHARGING = "enable_charging"
    private const val KEY_KEEP_CHARGING_BADGE = "keep_charging_badge"
    private const val KEY_ENABLE_CHAT = "enable_chat"
    private const val KEY_ENABLE_ONGOING = "enable_ongoing"
    private const val KEY_AUTO_EXPAND_CHAT = "auto_expand_chat"
    private const val KEY_AUTO_COLLAPSE_SEC = "auto_collapse_sec"
    private const val KEY_HIDE_CHAT_LOCKSCREEN = "hide_chat_lockscreen"
    private const val KEY_PAUSED_MUSIC_TIMEOUT_SEC = "paused_music_timeout_sec"
    private const val KEY_HIDE_SYSTEM_HEADS_UP = "hide_system_heads_up"
    private const val KEY_HIDE_SYSTEM_OVERLAY_ALERT = "hide_system_overlay_alert"
    private const val KEY_CANCEL_SYSTEM_NOTIF_ON_ISLAND = "cancel_system_notif_on_island"
    private const val KEY_TAP_NOTIF_DIRECTLY = "tap_notif_opens_directly"
    private const val KEY_TAP_MEDIA_DIRECTLY = "tap_media_opens_directly"
    private const val KEY_FILTER_CHAT_PACKAGES = "filter_chat_packages"
    private const val KEY_ALLOWED_CHAT_PACKAGES = "allowed_chat_packages"
    private const val KEY_CUTOUT_AUTO_CALIBRATED = "cutout_auto_calibrated"

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _config = MutableStateFlow(IslandStyleConfig())
    val config: StateFlow<IslandStyleConfig> = _config.asStateFlow()

    val chatPresets: List<AppFilterPreset> = listOf(
        AppFilterPreset("com.whatsapp", "WhatsApp", "Chat"),
        AppFilterPreset("com.whatsapp.w4b", "WhatsApp Business", "Chat"),
        AppFilterPreset("org.telegram.messenger", "Telegram", "Chat"),
        AppFilterPreset("org.thunderdog.challegram", "Telegram X", "Chat"),
        AppFilterPreset("com.instagram.android", "Instagram", "Social"),
        AppFilterPreset("com.facebook.orca", "Messenger", "Chat"),
        AppFilterPreset("com.discord", "Discord", "Chat"),
        AppFilterPreset("jp.naver.line.android", "LINE", "Chat"),
        AppFilterPreset("com.google.android.apps.messaging", "Google Messages", "SMS"),
        AppFilterPreset("com.android.mms", "Pesan HyperOS", "SMS")
    )

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            val schema = sp.getInt(KEY_SCHEMA_VERSION, 1)
            val editor = sp.edit()
            var changed = false
            if (schema < 2) {
                // Upgrade existing v1.x installs so persistent charging pill stays active by default
                editor.putBoolean(KEY_KEEP_CHARGING_BADGE, true)
                changed = true
            }
            if (schema < 3) {
                // Enable idle animated-eye pill by default starting v1.2.6
                editor.putBoolean(KEY_SHOW_IDLE_PILL, true)
                editor.putBoolean(KEY_SHOW_IDLE_EYES, true)
                changed = true
            }
            if (schema < CURRENT_SCHEMA_VERSION) {
                // Ensure collapsed capsule extends slightly below StatusBar touch bounds (~36dp)
                editor.putBoolean(KEY_CUTOUT_AUTO_CALIBRATED, false)
                editor.putFloat(KEY_OFFSET_Y, 5f)
                editor.putFloat(KEY_COLLAPSED_HEIGHT, 40f)
                changed = true
            }
            if (!sp.contains(KEY_SHORTCUT_PACKAGES)) {
                val defaults = ShortcutHelper.pickDefaultInstalledPackages(context.applicationContext)
                editor.putString(KEY_SHORTCUT_PACKAGES, defaults.joinToString(","))
                changed = true
            }
            if (changed) {
                editor.putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION).apply()
            }
            _config.value = readFromPrefs(sp)
        }
    }

    private fun readFromPrefs(sp: SharedPreferences): IslandStyleConfig {
        val savedPackages = sp.getStringSet(KEY_ALLOWED_CHAT_PACKAGES, null)
        val rawShortcuts = sp.getString(KEY_SHORTCUT_PACKAGES, "").orEmpty()
        val shortcuts = rawShortcuts.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        return IslandStyleConfig(
            offsetXdp = sp.getFloat(KEY_OFFSET_X, 0f),
            offsetYdp = sp.getFloat(KEY_OFFSET_Y, 5f),
            cameraGapDp = sp.getFloat(KEY_CAMERA_GAP, 36f),
            collapsedHeightDp = sp.getFloat(KEY_COLLAPSED_HEIGHT, 40f),
            cornerRadiusDp = sp.getFloat(KEY_CORNER_RADIUS, 22f),
            pillOpacity = sp.getFloat(KEY_PILL_OPACITY, 0.94f),
            showIdlePill = sp.getBoolean(KEY_SHOW_IDLE_PILL, true),
            showIdleEyes = sp.getBoolean(KEY_SHOW_IDLE_EYES, true),
            shortcutPackages = shortcuts,
            enableDualPill = sp.getBoolean(KEY_ENABLE_DUAL_PILL, true),
            enableMusic = sp.getBoolean(KEY_ENABLE_MUSIC, true),
            enableTimer = sp.getBoolean(KEY_ENABLE_TIMER, true),
            enableCharging = sp.getBoolean(KEY_ENABLE_CHARGING, true),
            keepChargingBadge = sp.getBoolean(KEY_KEEP_CHARGING_BADGE, true),
            enableChat = sp.getBoolean(KEY_ENABLE_CHAT, true),
            enableOngoing = sp.getBoolean(KEY_ENABLE_ONGOING, true),
            autoExpandOnChat = sp.getBoolean(KEY_AUTO_EXPAND_CHAT, false),
            autoCollapseSeconds = sp.getInt(KEY_AUTO_COLLAPSE_SEC, 5),
            hideChatContentOnLockscreen = sp.getBoolean(KEY_HIDE_CHAT_LOCKSCREEN, true),
            pausedMusicTimeoutSeconds = sp.getInt(KEY_PAUSED_MUSIC_TIMEOUT_SEC, 20),
            hideSystemHeadsUp = sp.getBoolean(KEY_HIDE_SYSTEM_HEADS_UP, true),
            hideSystemOverlayAlert = sp.getBoolean(KEY_HIDE_SYSTEM_OVERLAY_ALERT, true),
            cancelSystemNotifOnIsland = sp.getBoolean(KEY_CANCEL_SYSTEM_NOTIF_ON_ISLAND, false),
            tapNotifOpensDirectly = sp.getBoolean(KEY_TAP_NOTIF_DIRECTLY, true),
            tapMediaOpensDirectly = sp.getBoolean(KEY_TAP_MEDIA_DIRECTLY, false),
            filterChatPackages = sp.getBoolean(KEY_FILTER_CHAT_PACKAGES, true),
            allowedChatPackages = savedPackages?.toSet() ?: IslandStyleConfig.DEFAULT_CHAT_PACKAGES,
            cutoutAutoCalibrated = sp.getBoolean(KEY_CUTOUT_AUTO_CALIBRATED, false)
        )
    }

    fun update(context: Context, transform: (IslandStyleConfig) -> IslandStyleConfig) {
        init(context)
        val updated = transform(_config.value)
        _config.value = updated
        prefs?.edit()?.apply {
            putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
            putFloat(KEY_OFFSET_X, updated.offsetXdp)
            putFloat(KEY_OFFSET_Y, updated.offsetYdp)
            putFloat(KEY_CAMERA_GAP, updated.cameraGapDp)
            putFloat(KEY_COLLAPSED_HEIGHT, updated.collapsedHeightDp)
            putFloat(KEY_CORNER_RADIUS, updated.cornerRadiusDp)
            putFloat(KEY_PILL_OPACITY, updated.pillOpacity)
            putBoolean(KEY_SHOW_IDLE_PILL, updated.showIdlePill)
            putBoolean(KEY_SHOW_IDLE_EYES, updated.showIdleEyes)
            putString(
                KEY_SHORTCUT_PACKAGES,
                updated.shortcutPackages.filter { it.isNotBlank() }.distinct().joinToString(",")
            )
            putBoolean(KEY_ENABLE_DUAL_PILL, updated.enableDualPill)
            putBoolean(KEY_ENABLE_MUSIC, updated.enableMusic)
            putBoolean(KEY_ENABLE_TIMER, updated.enableTimer)
            putBoolean(KEY_ENABLE_CHARGING, updated.enableCharging)
            putBoolean(KEY_KEEP_CHARGING_BADGE, updated.keepChargingBadge)
            putBoolean(KEY_ENABLE_CHAT, updated.enableChat)
            putBoolean(KEY_ENABLE_ONGOING, updated.enableOngoing)
            putBoolean(KEY_AUTO_EXPAND_CHAT, updated.autoExpandOnChat)
            putInt(KEY_AUTO_COLLAPSE_SEC, updated.autoCollapseSeconds)
            putBoolean(KEY_HIDE_CHAT_LOCKSCREEN, updated.hideChatContentOnLockscreen)
            putInt(KEY_PAUSED_MUSIC_TIMEOUT_SEC, updated.pausedMusicTimeoutSeconds)
            putBoolean(KEY_HIDE_SYSTEM_HEADS_UP, updated.hideSystemHeadsUp)
            putBoolean(KEY_HIDE_SYSTEM_OVERLAY_ALERT, updated.hideSystemOverlayAlert)
            putBoolean(KEY_CANCEL_SYSTEM_NOTIF_ON_ISLAND, updated.cancelSystemNotifOnIsland)
            putBoolean(KEY_TAP_NOTIF_DIRECTLY, updated.tapNotifOpensDirectly)
            putBoolean(KEY_TAP_MEDIA_DIRECTLY, updated.tapMediaOpensDirectly)
            putBoolean(KEY_FILTER_CHAT_PACKAGES, updated.filterChatPackages)
            putStringSet(KEY_ALLOWED_CHAT_PACKAGES, updated.allowedChatPackages.toSet())
            putBoolean(KEY_CUTOUT_AUTO_CALIBRATED, updated.cutoutAutoCalibrated)
            apply()
        }
    }

    fun toggleShortcut(context: Context, packageName: String) {
        update(context) { current ->
            val next = if (packageName in current.shortcutPackages) {
                current.shortcutPackages.filterNot { it == packageName }
            } else {
                (current.shortcutPackages + packageName).distinct()
            }
            current.copy(shortcutPackages = next)
        }
    }

    fun removeShortcut(context: Context, packageName: String) {
        update(context) { current ->
            current.copy(shortcutPackages = current.shortcutPackages.filterNot { it == packageName })
        }
    }

    data class CutoutCalibration(
        val offsetXdp: Float,
        val offsetYdp: Float,
        val cameraGapDp: Float,
        val collapsedHeightDp: Float
    )

    fun computeCutoutCalibration(
        cutoutLeftPx: Int,
        cutoutRightPx: Int,
        cutoutBottomPx: Int,
        screenWidthPx: Int,
        density: Float
    ): CutoutCalibration {
        val safeDensity = density.coerceAtLeast(1f)
        val screenCenterX = screenWidthPx / 2f
        val cutoutCenterX = (cutoutLeftPx + cutoutRightPx) / 2f
        val offsetXdp = ((cutoutCenterX - screenCenterX) / safeDensity).let {
            if (kotlin.math.abs(it) < 2f) 0f else it
        }
        val cutoutBottomDp = cutoutBottomPx / safeDensity
        val offsetYdp = (cutoutBottomDp * 0.14f).coerceIn(4f, 8f)
        // Ensure at least ~10dp of the visible capsule clears StatusBar top touch bounds
        val collapsedHeightDp = ((cutoutBottomDp + 10f) - offsetYdp).coerceIn(38f, 46f)
        val cameraGapDp = ((cutoutRightPx - cutoutLeftPx) / safeDensity + 12f).coerceIn(28f, 64f)
        return CutoutCalibration(
            offsetXdp = offsetXdp,
            offsetYdp = offsetYdp,
            cameraGapDp = cameraGapDp,
            collapsedHeightDp = collapsedHeightDp
        )
    }

    fun applyCutoutCalibrationIfNeeded(
        context: Context,
        offsetXdp: Float,
        offsetYdp: Float,
        cameraGapDp: Float,
        collapsedHeightDp: Float,
        force: Boolean = false
    ) {
        init(context)
        if (!force && _config.value.cutoutAutoCalibrated) return
        update(context) { current ->
            current.copy(
                offsetXdp = offsetXdp,
                offsetYdp = offsetYdp,
                cameraGapDp = cameraGapDp.coerceIn(28f, 64f),
                collapsedHeightDp = collapsedHeightDp.coerceIn(28f, 48f),
                cutoutAutoCalibrated = true
            )
        }
    }
}
