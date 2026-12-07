package com.hyperpulse.island.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.hyperpulse.island.data.IslandPreferences
import com.hyperpulse.island.data.IslandRepository
import com.hyperpulse.island.model.IslandActivity
import com.hyperpulse.island.model.IslandStyleConfig
import com.hyperpulse.island.model.IslandUiState
import com.hyperpulse.island.system.BatteryMonitor
import com.hyperpulse.island.system.HotspotMonitor
import com.hyperpulse.island.system.ScreenLockObserver
import com.hyperpulse.island.system.SystemHeadsUpManager
import com.hyperpulse.island.ui.overlay.IslandOverlayContent
import com.hyperpulse.island.ui.theme.HyperPulseTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class OverlayWindowController(
    private val context: Context,
    private val windowType: Int,
    private val lifecycleOwner: LifecycleOwner,
    private val viewModelStoreOwner: ViewModelStoreOwner,
    private val savedStateRegistryOwner: SavedStateRegistryOwner
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var rootContainer: OverlayRootFrameLayout? = null
    private var composeView: ComposeView? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var batteryMonitor: BatteryMonitor? = null
    private var hotspotMonitor: HotspotMonitor? = null
    private var screenLockObserver: ScreenLockObserver? = null

    private var collapseWindowResizeJob: Job? = null
    private var lastAppliedWindowMode: WindowMode? = null
    private var lastAppliedFocusable: Boolean = false
    private var lastOffsetXpx: Int = Int.MIN_VALUE
    private var lastOffsetYpx: Int = Int.MIN_VALUE

    private enum class WindowMode {
        HIDDEN,
        COLLAPSED_SINGLE,
        COLLAPSED_DUAL,
        EXPANDED
    }

    fun start() {
        if (windowType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY &&
            !Settings.canDrawOverlays(context)
        ) {
            return
        }

        autoCalibrateFromDisplayCutout()
        attachOverlayWindow()

        batteryMonitor = BatteryMonitor(context).also { it.start() }
        hotspotMonitor = HotspotMonitor(context).also { it.start() }
        screenLockObserver = ScreenLockObserver(context).also { it.start() }

        scope.launch {
            combine(IslandRepository.uiState, IslandPreferences.config) { ui, cfg -> ui to cfg }
                .collect { (ui, cfg) ->
                    SystemHeadsUpManager.sync(context, cfg.hideSystemHeadsUp)
                    syncWindowBounds(ui, cfg)
                }
        }
    }

    fun stop() {
        collapseWindowResizeJob?.cancel()
        batteryMonitor?.stop()
        batteryMonitor = null
        hotspotMonitor?.stop()
        hotspotMonitor = null
        screenLockObserver?.stop()
        screenLockObserver = null
        SystemHeadsUpManager.restoreIfModified(context)
        scope.cancel()

        rootContainer?.let { view ->
            runCatching { windowManager.removeViewImmediate(view) }
        }
        rootContainer = null
        composeView = null
        windowParams = null
    }

    private fun autoCalibrateFromDisplayCutout() {
        runCatching {
            val metrics = windowManager.currentWindowMetrics
            val cutout = metrics.windowInsets.displayCutout ?: return
            val rect = cutout.boundingRects.firstOrNull() ?: return
            val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
            val screenCenterX = metrics.bounds.width() / 2f
            val cutoutCenterX = (rect.left + rect.right) / 2f
            val cutoutCenterY = (rect.top + rect.bottom) / 2f

            val targetPillHeightDp = 34f
            val pillHeightPx = targetPillHeightDp * density
            val offsetYdp = ((cutoutCenterY - pillHeightPx / 2f) / density).coerceAtLeast(2f)
            val offsetXdp = ((cutoutCenterX - screenCenterX) / density).let {
                if (kotlin.math.abs(it) < 2f) 0f else it
            }
            val cameraGapDp = (rect.width() / density) + 12f

            IslandPreferences.applyCutoutCalibrationIfNeeded(
                context = context,
                offsetXdp = offsetXdp,
                offsetYdp = offsetYdp,
                cameraGapDp = cameraGapDp,
                collapsedHeightDp = targetPillHeightDp,
                force = false
            )
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOverlayWindow() {
        if (rootContainer != null) return

        val container = OverlayRootFrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            visibility = View.GONE
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(viewModelStoreOwner)
            setViewTreeSavedStateRegistryOwner(savedStateRegistryOwner)
        }

        val cv = ComposeView(context).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(viewModelStoreOwner)
            setViewTreeSavedStateRegistryOwner(savedStateRegistryOwner)
            setContent {
                HyperPulseTheme(darkTheme = true) {
                    IslandOverlayContent()
                }
            }
        }

        container.addView(
            cv,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            )
        )

        val cfg = IslandPreferences.config.value
        val params = WindowManager.LayoutParams(
            dpToPx(220f),
            dpToPx(cfg.collapsedHeightDp + 22f),
            windowType,
            baseFlags(focusable = false, watchOutside = false),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = dpToPx(cfg.offsetXdp)
            y = dpToPx(cfg.offsetYdp)
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        runCatching {
            windowManager.addView(container, params)
            rootContainer = container
            composeView = cv
            windowParams = params
        }
    }

    private fun syncWindowBounds(ui: IslandUiState, cfg: IslandStyleConfig) {
        val container = rootContainer ?: return
        val params = windowParams ?: return

        val hasContent = ui.primaryActivity != null || cfg.showIdlePill
        val targetMode = when {
            !hasContent -> WindowMode.HIDDEN
            ui.isExpanded -> WindowMode.EXPANDED
            ui.secondaryActivity != null && cfg.enableDualPill -> WindowMode.COLLAPSED_DUAL
            else -> WindowMode.COLLAPSED_SINGLE
        }

        val targetFocusable = ui.isExpanded && ui.isReplying
        val xPx = dpToPx(cfg.offsetXdp)
        val yPx = dpToPx(cfg.offsetYdp)

        if (lastAppliedWindowMode == WindowMode.EXPANDED && targetMode != WindowMode.EXPANDED) {
            collapseWindowResizeJob?.cancel()
            collapseWindowResizeJob = scope.launch {
                if (lastAppliedFocusable != targetFocusable) {
                    applyWindowLayout(container, params, WindowMode.EXPANDED, targetFocusable, xPx, yPx, cfg, ui)
                }
                delay(280L)
                applyWindowLayout(container, params, targetMode, targetFocusable, xPx, yPx, cfg, ui)
            }
            return
        }

        collapseWindowResizeJob?.cancel()
        applyWindowLayout(container, params, targetMode, targetFocusable, xPx, yPx, cfg, ui)
    }

    private fun applyWindowLayout(
        container: OverlayRootFrameLayout,
        params: WindowManager.LayoutParams,
        mode: WindowMode,
        focusable: Boolean,
        xPx: Int,
        yPx: Int,
        cfg: IslandStyleConfig,
        ui: IslandUiState
    ) {
        val screenWidthPx = runCatching { windowManager.currentWindowMetrics.bounds.width() }
            .getOrElse { context.resources.displayMetrics.widthPixels }

        val extraGap = (cfg.cameraGapDp - 36f).coerceAtLeast(0f)
        val collapsedWidthDp = when (ui.primaryActivity) {
            is IslandActivity.Media -> 176f + extraGap
            is IslandActivity.Timer -> 180f + extraGap
            is IslandActivity.Charging -> 184f + extraGap
            is IslandActivity.ChatNotification -> 224f + extraGap
            is IslandActivity.OngoingTask -> 192f + extraGap
            null -> 104f + extraGap
        }

        val targetW: Int
        val targetH: Int
        when (mode) {
            WindowMode.HIDDEN -> {
                container.visibility = View.GONE
                lastAppliedWindowMode = mode
                return
            }
            WindowMode.COLLAPSED_SINGLE -> {
                container.visibility = View.VISIBLE
                targetW = dpToPx(collapsedWidthDp + 28f).coerceAtMost(screenWidthPx - dpToPx(8f))
                targetH = dpToPx(cfg.collapsedHeightDp + 22f)
            }
            WindowMode.COLLAPSED_DUAL -> {
                container.visibility = View.VISIBLE
                targetW = dpToPx(collapsedWidthDp + 112f).coerceAtMost(screenWidthPx - dpToPx(8f))
                targetH = dpToPx(cfg.collapsedHeightDp + 22f)
            }
            WindowMode.EXPANDED -> {
                container.visibility = View.VISIBLE
                targetW = (screenWidthPx - dpToPx(20f)).coerceAtLeast(dpToPx(300f))
                targetH = dpToPx(276f)
            }
        }

        val changed = mode != lastAppliedWindowMode ||
            focusable != lastAppliedFocusable ||
            xPx != lastOffsetXpx ||
            yPx != lastOffsetYpx ||
            params.width != targetW ||
            params.height != targetH

        if (!changed) return

        params.width = targetW
        params.height = targetH
        params.x = if (mode == WindowMode.EXPANDED) 0 else xPx
        params.y = yPx
        params.flags = baseFlags(focusable, watchOutside = mode == WindowMode.EXPANDED)

        lastAppliedWindowMode = mode
        lastAppliedFocusable = focusable
        lastOffsetXpx = xPx
        lastOffsetYpx = yPx

        runCatching { windowManager.updateViewLayout(container, params) }
    }

    private fun baseFlags(focusable: Boolean, watchOutside: Boolean): Int {
        var flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (watchOutside) {
            flags = flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        }
        if (!focusable) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        return flags
    }

    private fun dpToPx(dp: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            context.resources.displayMetrics
        ).toInt()
    }

    private class OverlayRootFrameLayout(context: Context) : FrameLayout(context) {
        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN ||
                ev.actionMasked == MotionEvent.ACTION_UP ||
                ev.actionMasked == MotionEvent.ACTION_OUTSIDE
            ) {
                Log.d(
                    "HyperPulseTouch",
                    "action=${ev.actionMasked} x=${ev.x.toInt()} y=${ev.y.toInt()} expanded=${IslandRepository.uiState.value.isExpanded}"
                )
            }
            if (ev.action == MotionEvent.ACTION_OUTSIDE && IslandRepository.uiState.value.isExpanded) {
                IslandRepository.setExpanded(false)
                return true
            }
            return super.dispatchTouchEvent(ev)
        }
    }
}
