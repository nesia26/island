package com.hyperpulse.island.service

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.hyperpulse.island.system.PermissionHelper

class IslandQuickTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        when {
            IslandAccessibilityService.isRunning -> {
                PermissionHelper.disableAccessibilityAndFallback(this)
            }
            IslandOverlayService.isRunning -> {
                PermissionHelper.stopOverlayService(this)
            }
            Settings.canDrawOverlays(this) -> {
                PermissionHelper.startOverlayService(this)
            }
            else -> {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val pi = PendingIntent.getActivity(
                        this,
                        0,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    startActivityAndCollapse(pi)
                } else {
                    @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
                    startActivityAndCollapse(intent)
                }
            }
        }
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        when {
            IslandAccessibilityService.isRunning -> {
                tile.state = Tile.STATE_ACTIVE
                tile.label = "Island (Akses.)"
            }
            IslandOverlayService.isRunning -> {
                tile.state = Tile.STATE_ACTIVE
                tile.label = "HyperPulse"
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                tile.label = "HyperPulse"
            }
        }
        tile.updateTile()
    }
}
