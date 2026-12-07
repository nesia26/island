package com.hyperpulse.island.system

import android.Manifest
import android.app.ActivityOptions
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.hyperpulse.island.model.NotificationActionItem
import com.hyperpulse.island.model.PermissionSnapshot
import com.hyperpulse.island.service.IslandAccessibilityService
import com.hyperpulse.island.service.IslandNotificationListenerService
import com.hyperpulse.island.service.IslandOverlayService

object PermissionHelper {

    fun snapshot(context: Context): PermissionSnapshot {
        return PermissionSnapshot(
            overlayServiceRunning = IslandOverlayService.isRunning,
            accessibilityEnabled = isAccessibilityEnabled(context),
            notificationListenerEnabled = isNotificationListenerEnabled(context),
            overlayPermissionGranted = Settings.canDrawOverlays(context),
            batteryOptimizationIgnored = isBatteryOptimizationIgnored(context),
            postNotificationsGranted = isPostNotificationsGranted(context),
            writeSecureSettingsGranted = SystemHeadsUpManager.hasWriteSecureSettings(context)
        )
    }

    fun openAllNotificationsSettings(context: Context) {
        val intent = Intent(Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (!startSafely(context, intent)) {
            openAppDetailsSettings(context)
        }
    }

    fun openTetherSettings(context: Context) {
        val intent = Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startSafely(context, intent)
    }

    fun isAccessibilityEnabled(context: Context): Boolean {
        if (IslandAccessibilityService.isRunning) return true
        val enabledFlag = runCatching {
            Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
        }.getOrDefault(0)
        if (enabledFlag != 1) return false

        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val expectedFull = ComponentName(context, IslandAccessibilityService::class.java).flattenToString()
        val expectedShort = ComponentName(context, IslandAccessibilityService::class.java).flattenToShortString()
        return enabledServices.split(':').any { entry ->
            entry.equals(expectedFull, ignoreCase = true) ||
                entry.equals(expectedShort, ignoreCase = true)
        }
    }

    fun isNotificationListenerEnabled(context: Context): Boolean {
        if (IslandNotificationListenerService.isConnected) return true
        return NotificationManagerCompat.getEnabledListenerPackages(context)
            .contains(context.packageName)
    }

    fun isBatteryOptimizationIgnored(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun isPostNotificationsGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun ensureActiveOverlayService(context: Context) {
        if (IslandAccessibilityService.isRunning) return
        if (Settings.canDrawOverlays(context)) {
            startOverlayService(context)
        }
    }

    fun startOverlayService(context: Context) {
        val intent = Intent(context, IslandOverlayService::class.java)
        runCatching {
            ContextCompat.startForegroundService(context, intent)
        }
    }

    fun stopOverlayService(context: Context) {
        runCatching {
            context.stopService(Intent(context, IslandOverlayService::class.java))
        }
    }

    fun disableAccessibilityAndFallback(context: Context) {
        IslandAccessibilityService.requestDisableSelf()
        if (Settings.canDrawOverlays(context)) {
            startOverlayService(context)
        }
    }

    fun openOverlayPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (!startSafely(context, intent)) {
            openAppDetailsSettings(context)
        }
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startSafely(context, intent)
    }

    fun openNotificationListenerSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startSafely(context, intent)
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startSafely(context, intent)
    }

    fun requestIgnoreBatteryOptimizations(context: Context) {
        val directIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (!startSafely(context, directIntent)) {
            openAppDetailsSettings(context)
        }
    }

    fun openHyperOsOtherPermissions(context: Context) {
        val miuiEditor = Intent("miui.intent.action.APP_PERM_EDITOR").apply {
            setClassName(
                "com.miui.securitycenter",
                "com.miui.permcenter.permissions.PermissionsEditorActivity"
            )
            putExtra("extra_pkgname", context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (!startSafely(context, miuiEditor)) {
            openAppDetailsSettings(context)
        }
    }

    fun openHyperOsAutostart(context: Context) {
        val autostart = Intent().apply {
            component = ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity"
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (!startSafely(context, autostart)) {
            openAppDetailsSettings(context)
        }
    }

    fun sendPendingIntentBalSafe(context: Context, pendingIntent: PendingIntent?): Boolean {
        if (pendingIntent == null) return false
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val options = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                    .toBundle()
                pendingIntent.send(context, 0, null, null, null, null, options)
            } else {
                pendingIntent.send()
            }
            true
        }.getOrDefault(false)
    }

    fun launchPackage(context: Context, packageName: String): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return startSafely(context, launchIntent)
    }

    fun sendRemoteInputReply(
        context: Context,
        action: NotificationActionItem,
        replyText: String
    ): Boolean {
        val pendingIntent = action.pendingIntent ?: return false
        val inputs = action.remoteInputs.toTypedArray()
        if (inputs.isEmpty()) return false
        return runCatching {
            val fillInIntent = Intent()
            val results = Bundle()
            for (input in inputs) {
                results.putCharSequence(input.resultKey, replyText)
            }
            RemoteInput.addResultsToIntent(inputs, fillInIntent, results)
            pendingIntent.send(context, 0, fillInIntent)
            true
        }.getOrDefault(false)
    }

    private fun startSafely(context: Context, intent: Intent): Boolean {
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
