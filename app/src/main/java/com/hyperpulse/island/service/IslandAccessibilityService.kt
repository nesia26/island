package com.hyperpulse.island.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.hyperpulse.island.data.IslandPreferences
import com.hyperpulse.island.data.IslandRepository
import com.hyperpulse.island.model.IslandActivity
import com.hyperpulse.island.model.IslandStyleConfig
import com.hyperpulse.island.model.IslandUiState
import com.hyperpulse.island.system.BatteryMonitor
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

class IslandAccessibilityService : AccessibilityService(),
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    companion object {
        @Volatile
        var isRunning: Boolean = false
            private set
    }

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var windowManager: WindowManager
    private var rootContainer: OverlayRootFrameLayout? = null
    private var composeView: ComposeView? = null
    private var batteryMonitor: BatteryMonitor? = null

    private var windowParams: WindowManager.LayoutParams? = null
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

    override fun onCreate() {
        super.onCreate()
        IslandPreferences.init(this)
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isRunning = true
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        autoCalibrateFromDisplayCutout()
        attachOverlayWindow()

        batteryMonitor = BatteryMonitor(this).also { it.start() }

        serviceScope.launch {
            combine(IslandRepository.uiState, IslandPreferences.config) { ui, cfg -> ui to cfg }
                .collect { (ui, cfg) ->
                    syncWindowBounds(ui, cfg)
                }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Not reading screen content; overlay-only service
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        isRunning = false
        batteryMonitor?.stop()
        batteryMonitor = null
        serviceScope.cancel()

        rootContainer?.let { view ->
            runCatching { windowManager.removeViewImmediate(view) }
        }
        rootContainer = null
        composeView = null

        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
        super.onDestroy()
    }

    private fun autoCalibrateFromDisplayCutout() {
        runCatching {
            val metrics = windowManager.currentWindowMetrics
            val cutout = metrics.windowInsets.displayCutout ?: return
            val rect = cutout.boundingRects.firstOrNull() ?: return
            val density = resources.displayMetrics.density.coerceAtLeast(1f)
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
                context = this,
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

        val container = OverlayRootFrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
            visibility = View.GONE
            setViewTreeLifecycleOwner(this@IslandAccessibilityService)
            setViewTreeViewModelStoreOwner(this@IslandAccessibilityService)
            setViewTreeSavedStateRegistryOwner(this@IslandAccessibilityService)
        }

        val cv = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@IslandAccessibilityService)
            setViewTreeViewModelStoreOwner(this@IslandAccessibilityService)
            setViewTreeSavedStateRegistryOwner(this@IslandAccessibilityService)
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
            dpToPx(cfg.collapsedHeightDp + 6f),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            baseFlags(focusable = false),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = dpToPx(cfg.offsetXdp)
            y = dpToPx(cfg.offsetYdp)
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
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

        // When collapsing from EXPANDED -> COLLAPSED/HIDDEN, delay shrinking the WindowManager
        // bounds slightly so Compose's spring collapse finishes smoothly without relayout flicker.
        if (lastAppliedWindowMode == WindowMode.EXPANDED && targetMode != WindowMode.EXPANDED) {
            collapseWindowResizeJob?.cancel()
            collapseWindowResizeJob = serviceScope.launch {
                // Immediately release keyboard focus if replying ended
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
            .getOrElse { resources.displayMetrics.widthPixels }

        val extraGap = (cfg.cameraGapDp - 36f).coerceAtLeast(0f)
        val collapsedWidthDp = when (ui.primaryActivity) {
            is IslandActivity.Media -> 176f + extraGap
            is IslandActivity.Timer -> 180f + extraGap
            is IslandActivity.Charging -> 184f + extraGap
            is IslandActivity.ChatNotification -> 214f + extraGap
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
                targetW = dpToPx(collapsedWidthDp).coerceAtMost(screenWidthPx - dpToPx(24f))
                targetH = dpToPx(cfg.collapsedHeightDp + 6f)
            }
            WindowMode.COLLAPSED_DUAL -> {
                container.visibility = View.VISIBLE
                // Reserve symmetric space on left and right so the primary pill remains dead-center over punch-hole
                targetW = dpToPx(collapsedWidthDp + 84f).coerceAtMost(screenWidthPx - dpToPx(12f))
                targetH = dpToPx(cfg.collapsedHeightDp + 6f)
            }
            WindowMode.EXPANDED -> {
                container.visibility = View.VISIBLE
                targetW = (screenWidthPx - dpToPx(20f)).coerceAtLeast(dpToPx(300f))
                targetH = dpToPx(248f)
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
        params.flags = baseFlags(focusable)

        lastAppliedWindowMode = mode
        lastAppliedFocusable = focusable
        lastOffsetXpx = xPx
        lastOffsetYpx = yPx

        runCatching { windowManager.updateViewLayout(container, params) }
    }

    private fun baseFlags(focusable: Boolean): Int {
        var flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (!focusable) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        return flags
    }

    private fun dpToPx(dp: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            resources.displayMetrics
        ).toInt()
    }

    private class OverlayRootFrameLayout(context: Context) : FrameLayout(context) {
        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            if (ev.action == MotionEvent.ACTION_OUTSIDE && IslandRepository.uiState.value.isExpanded) {
                IslandRepository.setExpanded(false)
                return true
            }
            return super.dispatchTouchEvent(ev)
        }
    }
}
