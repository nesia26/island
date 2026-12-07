package com.hyperpulse.island

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.ViewCompat
import com.hyperpulse.island.data.IslandPreferences
import com.hyperpulse.island.model.PermissionSnapshot
import com.hyperpulse.island.system.PermissionHelper
import com.hyperpulse.island.ui.dashboard.MainScreen
import com.hyperpulse.island.ui.theme.HyperPulseTheme
import kotlin.math.abs

class MainActivity : ComponentActivity() {

    private var permissionSnapshot by mutableStateOf(PermissionSnapshot())

    private val postNotificationsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            permissionSnapshot = PermissionHelper.snapshot(this)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        IslandPreferences.init(this)
        PermissionHelper.ensureActiveOverlayService(this)
        permissionSnapshot = PermissionHelper.snapshot(this)

        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { view, insets ->
            val cutout = insets.displayCutout
            if (cutout != null) {
                applyCutoutGeometry(cutout, force = false)
            }
            ViewCompat.onApplyWindowInsets(view, insets)
        }

        setContent {
            HyperPulseTheme {
                MainScreen(
                    permissions = permissionSnapshot,
                    onRefreshPermissions = {
                        PermissionHelper.ensureActiveOverlayService(this)
                        permissionSnapshot = PermissionHelper.snapshot(this)
                    },
                    onRecalibrateCutout = {
                        val cutout = ViewCompat.getRootWindowInsets(window.decorView)?.displayCutout
                        if (cutout != null) {
                            applyCutoutGeometry(cutout, force = true)
                            Toast.makeText(
                                this,
                                "Posisi punch-hole terkalibrasi otomatis",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            Toast.makeText(
                                this,
                                "DisplayCutout belum terdeteksi; gunakan slider manual",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    onRequestPostNotifications = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            postNotificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        PermissionHelper.ensureActiveOverlayService(this)
        permissionSnapshot = PermissionHelper.snapshot(this)
    }

    private fun applyCutoutGeometry(cutout: androidx.core.view.DisplayCutoutCompat, force: Boolean) {
        val rect = cutout.boundingRects.firstOrNull() ?: return
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val screenWidthPx = windowManager.currentWindowMetrics.bounds.width()
        val screenCenterX = screenWidthPx / 2f
        val cutoutCenterX = (rect.left + rect.right) / 2f
        val cutoutCenterY = (rect.top + rect.bottom) / 2f

        val targetPillHeightDp = 34f
        val pillHeightPx = targetPillHeightDp * density
        val offsetYdp = ((cutoutCenterY - pillHeightPx / 2f) / density).coerceAtLeast(2f)
        val offsetXdp = ((cutoutCenterX - screenCenterX) / density).let {
            if (abs(it) < 2f) 0f else it
        }
        val cameraGapDp = (rect.width() / density) + 12f

        IslandPreferences.applyCutoutCalibrationIfNeeded(
            context = this,
            offsetXdp = offsetXdp,
            offsetYdp = offsetYdp,
            cameraGapDp = cameraGapDp,
            collapsedHeightDp = targetPillHeightDp,
            force = force
        )
    }
}
