package com.hyperpulse.island.ui.overlay

import android.graphics.Bitmap
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyperpulse.island.data.IslandPreferences
import com.hyperpulse.island.data.IslandRepository
import com.hyperpulse.island.model.IslandActivity
import com.hyperpulse.island.model.NotificationActionItem
import com.hyperpulse.island.model.NotificationHistoryEntry
import com.hyperpulse.island.system.PermissionHelper
import com.hyperpulse.island.system.ShortcutAppInfo
import com.hyperpulse.island.system.ShortcutHelper
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun IslandOverlayContent() {
    val ui by IslandRepository.uiState.collectAsState()
    val history by IslandRepository.notificationHistory.collectAsState()
    val cfg by IslandPreferences.config.collectAsState()
    val isDeviceLocked by IslandRepository.isDeviceLocked.collectAsState()
    val context = LocalContext.current

    val primary = ui.primaryActivity
    val secondary = ui.secondaryActivity
    if (primary == null && !cfg.showIdlePill) return

    var nowElapsedMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val needsLiveTick = (primary is IslandActivity.Media && primary.isPlaying) ||
        (primary is IslandActivity.Timer && !primary.isPaused) ||
        (secondary is IslandActivity.Timer && !secondary.isPaused)

    LaunchedEffect(needsLiveTick) {
        while (needsLiveTick) {
            nowElapsedMs = SystemClock.elapsedRealtime()
            delay(250L)
        }
        nowElapsedMs = SystemClock.elapsedRealtime()
    }

    val screenWidthDp = LocalConfiguration.current.screenWidthDp.dp
    val expandedWidth = (screenWidthDp - 20.dp).coerceIn(300.dp, 420.dp)
    val extraGap = (cfg.cameraGapDp - 36f).coerceAtLeast(0f).dp

    var idleTab by remember { mutableIntStateOf(0) }
    var isShortcutPickerOpen by remember { mutableStateOf(false) }
    var showHubWhileActive by remember { mutableStateOf(false) }
    LaunchedEffect(ui.isExpanded, primary?.id) {
        if (!ui.isExpanded) {
            isShortcutPickerOpen = false
            showHubWhileActive = false
            idleTab = 0
        } else if (primary == null) {
            showHubWhileActive = false
        }
    }

    val showingIdleHub = primary == null || showHubWhileActive
    val showBottomSwitcher = primary != null || cfg.showIdlePill

    val collapsedWidth = when (primary) {
        is IslandActivity.Media -> 176.dp + extraGap
        is IslandActivity.Timer -> 180.dp + extraGap
        is IslandActivity.Charging -> 184.dp + extraGap
        is IslandActivity.ChatNotification -> 224.dp + extraGap
        is IslandActivity.OngoingTask -> 192.dp + extraGap
        null -> 104.dp + extraGap
    }

    val expandedHeight = if (showingIdleHub) {
        val hubBase = if (idleTab == 1 || isShortcutPickerOpen) 250.dp else 164.dp
        if (showBottomSwitcher) hubBase + 28.dp else hubBase
    } else {
        when (primary) {
            is IslandActivity.Media -> if (showBottomSwitcher) 194.dp else 164.dp
            is IslandActivity.Timer -> if (showBottomSwitcher) 168.dp else 138.dp
            is IslandActivity.Charging -> if (showBottomSwitcher) 168.dp else 138.dp
            is IslandActivity.ChatNotification -> {
                val base = if (ui.isReplying && !isDeviceLocked) 206.dp else 164.dp
                if (showBottomSwitcher) base + 28.dp else base
            }
            is IslandActivity.OngoingTask -> if (showBottomSwitcher) 168.dp else 138.dp
            null -> 192.dp
        }
    }

    val animWidthState = animateDpAsState(
        targetValue = if (ui.isExpanded) expandedWidth else collapsedWidth,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 360f),
        label = "islandWidth"
    )
    val animHeightState = animateDpAsState(
        targetValue = if (ui.isExpanded) expandedHeight else cfg.collapsedHeightDp.dp,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 320f),
        label = "islandHeight"
    )
    val animCornerState = animateDpAsState(
        targetValue = if (ui.isExpanded) 28.dp else cfg.cornerRadiusDp.dp,
        animationSpec = spring(dampingRatio = 0.92f, stiffness = 380f),
        label = "islandCorner"
    )

    val accentColor = remember(primary, showingIdleHub, idleTab) {
        when {
            showingIdleHub && idleTab == 1 -> Color(0xFF34D399)
            showingIdleHub -> Color(0xFF38BDF8)
            else -> resolveAccentColor(primary)
        }
    }
    val showDualMini = !ui.isExpanded && secondary != null && cfg.enableDualPill
    val maskLockedChat = isDeviceLocked && cfg.hideChatContentOnLockscreen

    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.Center
    ) {
        if (showDualMini) {
            Spacer(modifier = Modifier.width(40.dp))
        }

        IslandMainCapsule(
            widthState = animWidthState,
            heightState = animHeightState,
            cornerRadiusState = animCornerState,
            expandedWidth = expandedWidth,
            expandedHeight = expandedHeight,
            accentColor = accentColor,
            pillOpacity = cfg.pillOpacity,
            isExpanded = ui.isExpanded,
            primary = primary,
            allActivities = ui.activities,
            cameraGap = cfg.cameraGapDp.dp,
            showIdleEyes = cfg.showIdleEyes,
            shortcutPackages = cfg.shortcutPackages,
            historyItems = history,
            idleTab = idleTab,
            onIdleTabChange = {
                idleTab = it
                if (it != 0) isShortcutPickerOpen = false
            },
            showHubWhileActive = showHubWhileActive,
            onToggleHubWhileActive = { showHubWhileActive = it },
            showBottomSwitcher = showBottomSwitcher,
            isShortcutPickerOpen = isShortcutPickerOpen,
            onShortcutPickerToggle = { isShortcutPickerOpen = it },
            nowElapsedMs = nowElapsedMs,
            isReplying = ui.isReplying,
            maskLockedChat = maskLockedChat,
            onTapCollapsed = {
                when (primary) {
                    null -> {
                        IslandRepository.setExpanded(true)
                    }
                    is IslandActivity.ChatNotification, is IslandActivity.OngoingTask -> {
                        if (!maskLockedChat && cfg.tapNotifOpensDirectly) {
                            val opened = openPrimarySourceApp(context, primary)
                            if (opened && primary is IslandActivity.ChatNotification && !primary.isCall) {
                                IslandRepository.removeNotificationHistoryForChat(primary)
                                IslandRepository.dismissPrimary()
                            } else if (!opened) {
                                IslandRepository.setExpanded(true)
                            }
                        } else {
                            IslandRepository.setExpanded(true)
                        }
                    }
                    is IslandActivity.Media, is IslandActivity.Timer -> {
                        if (cfg.tapMediaOpensDirectly) {
                            val opened = openPrimarySourceApp(context, primary)
                            if (!opened) {
                                IslandRepository.setExpanded(true)
                            }
                        } else {
                            IslandRepository.setExpanded(true)
                        }
                    }
                    is IslandActivity.Charging -> {
                        IslandRepository.setExpanded(true)
                    }
                }
            },
            onLongPressCollapsed = {
                when (primary) {
                    null -> {
                        IslandRepository.setExpanded(true)
                    }
                    is IslandActivity.ChatNotification, is IslandActivity.OngoingTask -> {
                        if (!maskLockedChat && cfg.tapNotifOpensDirectly) {
                            // Since 1-tap opens app directly, long-press lets user inspect/reply in expanded card
                            IslandRepository.setExpanded(true)
                        } else if (!maskLockedChat) {
                            val opened = openPrimarySourceApp(context, primary)
                            if (opened && primary is IslandActivity.ChatNotification && !primary.isCall) {
                                IslandRepository.removeNotificationHistoryForChat(primary)
                                IslandRepository.dismissPrimary()
                            }
                        }
                    }
                    is IslandActivity.Media, is IslandActivity.Timer -> {
                        if (cfg.tapMediaOpensDirectly) {
                            IslandRepository.setExpanded(true)
                        } else {
                            openPrimarySourceApp(context, primary)
                        }
                    }
                    is IslandActivity.Charging -> {
                        IslandRepository.setExpanded(true)
                    }
                }
            },
            onSwipeCollapsed = {
                IslandRepository.dismissPrimary()
            }
        )

        if (showDualMini && secondary != null) {
            Spacer(modifier = Modifier.width(6.dp))
            SecondaryMiniBubble(
                activity = secondary,
                sizeDp = cfg.collapsedHeightDp.dp,
                opacity = cfg.pillOpacity,
                maskLockedChat = maskLockedChat,
                onClick = { IslandRepository.selectActivity(secondary.id) }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun IslandMainCapsule(
    widthState: State<Dp>,
    heightState: State<Dp>,
    cornerRadiusState: State<Dp>,
    expandedWidth: Dp,
    expandedHeight: Dp,
    accentColor: Color,
    pillOpacity: Float,
    isExpanded: Boolean,
    primary: IslandActivity?,
    allActivities: List<IslandActivity>,
    cameraGap: Dp,
    showIdleEyes: Boolean,
    shortcutPackages: List<String>,
    historyItems: List<NotificationHistoryEntry>,
    idleTab: Int,
    onIdleTabChange: (Int) -> Unit,
    showHubWhileActive: Boolean,
    onToggleHubWhileActive: (Boolean) -> Unit,
    showBottomSwitcher: Boolean,
    isShortcutPickerOpen: Boolean,
    onShortcutPickerToggle: (Boolean) -> Unit,
    nowElapsedMs: Long,
    isReplying: Boolean,
    maskLockedChat: Boolean,
    onTapCollapsed: () -> Unit,
    onLongPressCollapsed: () -> Unit,
    onSwipeCollapsed: () -> Unit
) {
    val glassBorder = remember(accentColor, isExpanded) {
        Brush.linearGradient(
            colors = listOf(
                accentColor.copy(alpha = if (isExpanded) 0.58f else 0.42f),
                Color.White.copy(alpha = 0.16f),
                accentColor.copy(alpha = 0.24f)
            )
        )
    }

    var isTouchHeld by remember { mutableStateOf(false) }
    val pressScaleState = animateFloatAsState(
        targetValue = if (isTouchHeld) (if (isExpanded) 0.985f else 1.055f) else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "islandPressScale"
    )

    val touchModifier = Modifier.pointerInput(
        primary?.id,
        isExpanded,
        isShortcutPickerOpen,
        isReplying,
        showHubWhileActive,
        idleTab
    ) {
        val horizontalSwipePx = 28.dp.toPx()
        val pullDownExpandPx = 14.dp.toPx()
        val flickUpCollapsePx = 18.dp.toPx()
        val tapMoveLimitPx = 36.dp.toPx()
        val longPressMoveLimitPx = 14.dp.toPx()
        val longPressTimeoutMs = 430L
        val showingHistoryList = (primary == null || showHubWhileActive) && idleTab == 1

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            isTouchHeld = true
            val startX = down.position.x
            val startY = down.position.y
            var maxAbsDx = 0f
            var maxAbsDy = 0f
            var longPressTriggered = false
            var gestureHandled = false
            var childConsumedMove = false
            val startTime = SystemClock.uptimeMillis()

            try {
                while (true) {
                    val remainingWait = if (!isExpanded && !longPressTriggered && !gestureHandled) {
                        (longPressTimeoutMs - (SystemClock.uptimeMillis() - startTime)).coerceAtLeast(1L)
                    } else {
                        Long.MAX_VALUE
                    }

                    val event = if (remainingWait < Long.MAX_VALUE) {
                        withTimeoutOrNull(remainingWait) {
                            awaitPointerEvent(pass = PointerEventPass.Final)
                        }
                    } else {
                        awaitPointerEvent(pass = PointerEventPass.Final)
                    }

                    if (event == null) {
                        if (!isExpanded && !longPressTriggered && !gestureHandled && !down.isConsumed &&
                            maxAbsDx < longPressMoveLimitPx && maxAbsDy < longPressMoveLimitPx
                        ) {
                            longPressTriggered = true
                            onLongPressCollapsed()
                        }
                        continue
                    }

                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed) {
                        childConsumedMove = true
                    }
                    val dx = change.position.x - startX
                    val dy = change.position.y - startY
                    if (kotlin.math.abs(dx) > maxAbsDx) maxAbsDx = kotlin.math.abs(dx)
                    if (kotlin.math.abs(dy) > maxAbsDy) maxAbsDy = kotlin.math.abs(dy)

                    // Pull-down slightly on collapsed pill immediately blooms it open without waiting for release
                    if (!isExpanded && !gestureHandled && !change.isConsumed &&
                        dy >= pullDownExpandPx && dy > kotlin.math.abs(dx) * 1.1f
                    ) {
                        gestureHandled = true
                        onTapCollapsed()
                    }

                    // Flick-up slightly on expanded card immediately collapses it cleanly
                    if (isExpanded && !gestureHandled && !change.isConsumed && !childConsumedMove &&
                        dy <= -flickUpCollapsePx && kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.1f
                    ) {
                        gestureHandled = true
                        IslandRepository.setExpanded(false)
                    }

                    if (!change.pressed) {
                        if (!change.isConsumed && !childConsumedMove && !longPressTriggered && !gestureHandled) {
                            if (maxAbsDx >= horizontalSwipePx && maxAbsDx > maxAbsDy * 1.15f) {
                                if (isExpanded) {
                                    IslandRepository.setExpanded(false)
                                } else {
                                    onSwipeCollapsed()
                                }
                            } else if (!isExpanded && maxAbsDx < tapMoveLimitPx && maxAbsDy < tapMoveLimitPx) {
                                onTapCollapsed()
                            } else if (isExpanded && !isShortcutPickerOpen && !isReplying && !showingHistoryList &&
                                maxAbsDx < tapMoveLimitPx && maxAbsDy < tapMoveLimitPx
                            ) {
                                IslandRepository.setExpanded(false)
                            }
                        }
                        break
                    }
                }
            } finally {
                isTouchHeld = false
            }
        }
    }

    Box(
        modifier = Modifier
            .layout { measurable, _ ->
                val padW = if (!isExpanded) 36.dp.roundToPx() else 0
                val padH = if (!isExpanded) 26.dp.roundToPx() else 0
                val targetW = (widthState.value.roundToPx() + padW).coerceAtLeast(1)
                val targetH = (heightState.value.roundToPx() + padH).coerceAtLeast(1)
                val placeable = measurable.measure(Constraints(0, targetW, 0, targetH))
                layout(targetW, targetH) {
                    placeable.placeRelative(((targetW - placeable.width) / 2).coerceAtLeast(0), 0)
                }
            }
            .then(touchModifier),
        contentAlignment = Alignment.TopCenter
    ) {
        val bgAlpha = pillOpacity.coerceIn(0.75f, 1f)
        Box(
            modifier = Modifier
                .layout { measurable, _ ->
                    val w = widthState.value.roundToPx().coerceAtLeast(1)
                    val h = heightState.value.roundToPx().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(w, h))
                    layout(w, h) {
                        placeable.placeRelative(0, 0)
                    }
                }
                .graphicsLayer {
                    val s = pressScaleState.value
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(0.5f, 0.2f)
                    shape = RoundedCornerShape(cornerRadiusState.value.toPx())
                    clip = true
                }
                .drawBehind {
                    drawRect(Color(0xFF030508).copy(alpha = bgAlpha))
                }
                .drawWithContent {
                    drawContent()
                    val strokePx = 1.dp.toPx()
                    val half = strokePx / 2f
                    val c = cornerRadiusState.value.toPx()
                    drawRoundRect(
                        brush = glassBorder,
                        topLeft = Offset(half, half),
                        size = Size(
                            (size.width - strokePx).coerceAtLeast(1f),
                            (size.height - strokePx).coerceAtLeast(1f)
                        ),
                        cornerRadius = CornerRadius(c, c),
                        style = Stroke(width = strokePx)
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = isExpanded,
                transitionSpec = {
                    (fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                        scaleIn(initialScale = 0.88f, animationSpec = tween(220, easing = FastOutSlowInEasing)))
                        .togetherWith(
                            fadeOut(tween(90, easing = FastOutSlowInEasing)) +
                                scaleOut(targetScale = 0.90f, animationSpec = tween(110, easing = FastOutSlowInEasing))
                        )
                },
                label = "islandModeContent"
            ) { expanded ->
                if (!expanded) {
                    CollapsedPillContent(
                        activity = primary,
                        cameraGap = cameraGap,
                        showIdleEyes = showIdleEyes,
                        nowElapsedMs = nowElapsedMs,
                        accentColor = accentColor,
                        maskLockedChat = maskLockedChat
                    )
                } else {
                    Box(modifier = Modifier.requiredSize(expandedWidth, expandedHeight)) {
                        ExpandedCardContent(
                            primary = primary,
                            allActivities = allActivities,
                            showIdleEyes = showIdleEyes,
                            shortcutPackages = shortcutPackages,
                            historyItems = historyItems,
                            idleTab = idleTab,
                            onIdleTabChange = onIdleTabChange,
                            showHubWhileActive = showHubWhileActive,
                            onToggleHubWhileActive = onToggleHubWhileActive,
                            showBottomSwitcher = showBottomSwitcher,
                            isShortcutPickerOpen = isShortcutPickerOpen,
                            onShortcutPickerToggle = onShortcutPickerToggle,
                            nowElapsedMs = nowElapsedMs,
                            accentColor = accentColor,
                            isReplying = isReplying,
                            maskLockedChat = maskLockedChat
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CollapsedPillContent(
    activity: IslandActivity?,
    cameraGap: Dp,
    showIdleEyes: Boolean,
    nowElapsedMs: Long,
    accentColor: Color,
    maskLockedChat: Boolean
) {
    val eyeMotion = rememberIdleEyeMotion(enabled = activity == null && showIdleEyes)

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left wing
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = if (activity == null) Alignment.Center else Alignment.CenterStart
        ) {
            when (activity) {
                is IslandActivity.Media -> {
                    AlbumArtThumb(bitmap = activity.albumArt, accent = accentColor, size = 22.dp)
                }
                is IslandActivity.Timer -> {
                    Icon(
                        imageVector = Icons.Rounded.Timer,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                is IslandActivity.Charging -> {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = Color(0xFF34D399),
                        modifier = Modifier.size(19.dp)
                    )
                }
                is IslandActivity.ChatNotification -> {
                    if (maskLockedChat && !activity.isCall) {
                        // Lockscreen privacy: never show sender avatar, only app icon or lock badge
                        if (activity.appIcon != null && !activity.appIcon.isRecycled) {
                            val appImg = remember(activity.appIcon) { activity.appIcon.asImageBitmap() }
                            Image(
                                bitmap = appImg,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(20.dp).clip(CircleShape)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    } else {
                        ChatAvatarThumb(
                            avatar = activity.avatar,
                            appIcon = activity.appIcon,
                            isCall = activity.isCall,
                            accent = accentColor,
                            size = 22.dp
                        )
                    }
                }
                is IslandActivity.OngoingTask -> {
                    if (activity.isHotspot) {
                        Icon(
                            imageVector = Icons.Rounded.WifiTethering,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        AlbumArtThumb(bitmap = activity.icon, accent = accentColor, size = 20.dp)
                    }
                }
                null -> {
                    if (showIdleEyes) {
                        IdleEyeCanvas(motion = eyeMotion, size = 16.dp)
                    } else {
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                }
            }
        }

        // Camera punch-hole safe spacer
        Spacer(modifier = Modifier.width(cameraGap))

        // Right wing
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = if (activity == null) Alignment.Center else Alignment.CenterEnd
        ) {
            when (activity) {
                is IslandActivity.Media -> {
                    AudioWaveformBars(isPlaying = activity.isPlaying, accent = accentColor)
                }
                is IslandActivity.Timer -> {
                    val ms = computeTimerDisplayMs(activity, nowElapsedMs)
                    Text(
                        text = formatShortTime(ms),
                        color = accentColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        maxLines = 1
                    )
                }
                is IslandActivity.Charging -> {
                    Text(
                        text = "${activity.levelPercent}%",
                        color = Color(0xFF34D399),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        maxLines = 1
                    )
                }
                is IslandActivity.ChatNotification -> {
                    if (maskLockedChat && !activity.isCall) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = "Pesan",
                                color = Color.White.copy(alpha = 0.9f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                            PillCloseButton(onClick = { IslandRepository.dismissPrimary() })
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = activity.sender.substringBefore(" "),
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            PillCloseButton(onClick = { IslandRepository.dismissPrimary() })
                        }
                    }
                }
                is IslandActivity.OngoingTask -> {
                    val rightText = when {
                        activity.isHotspot -> "Hotspot"
                        activity.maxProgress > 0 -> "${(activity.progress * 100 / activity.maxProgress.coerceAtLeast(1))}%"
                        else -> activity.appName
                    }
                    Text(
                        text = rightText,
                        color = accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                null -> {
                    if (showIdleEyes) {
                        IdleEyeCanvas(motion = eyeMotion, size = 16.dp)
                    } else {
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PillCloseButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "Tutup",
            tint = Color.White,
            modifier = Modifier.size(12.dp)
        )
    }
}

@Composable
private fun SecondaryMiniBubble(
    activity: IslandActivity,
    sizeDp: Dp,
    opacity: Float,
    maskLockedChat: Boolean,
    onClick: () -> Unit
) {
    val accent = remember(activity) { resolveAccentColor(activity) }
    Box(
        modifier = Modifier
            .size(sizeDp)
            .clip(CircleShape)
            .background(Color(0xFF030508).copy(alpha = opacity.coerceIn(0.75f, 1f)))
            .border(1.dp, accent.copy(alpha = 0.55f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        when (activity) {
            is IslandActivity.Media -> {
                if (activity.albumArt != null) {
                    AlbumArtThumb(bitmap = activity.albumArt, accent = accent, size = sizeDp - 10.dp)
                } else {
                    Icon(Icons.Rounded.MusicNote, null, tint = accent, modifier = Modifier.size(16.dp))
                }
            }
            is IslandActivity.Timer -> {
                Icon(Icons.Rounded.Timer, null, tint = accent, modifier = Modifier.size(16.dp))
            }
            is IslandActivity.Charging -> {
                Icon(Icons.Rounded.Bolt, null, tint = Color(0xFF34D399), modifier = Modifier.size(17.dp))
            }
            is IslandActivity.ChatNotification -> {
                Icon(
                    imageVector = when {
                        activity.isCall -> Icons.Rounded.Call
                        maskLockedChat -> Icons.Rounded.Lock
                        else -> Icons.Rounded.ChatBubble
                    },
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(15.dp)
                )
            }
            is IslandActivity.OngoingTask -> {
                if (activity.isHotspot) {
                    Icon(Icons.Rounded.WifiTethering, null, tint = accent, modifier = Modifier.size(16.dp))
                } else {
                    AlbumArtThumb(bitmap = activity.icon, accent = accent, size = sizeDp - 12.dp)
                }
            }
        }
    }
}

@Composable
private fun ExpandedCardContent(
    primary: IslandActivity?,
    allActivities: List<IslandActivity>,
    showIdleEyes: Boolean,
    shortcutPackages: List<String>,
    historyItems: List<NotificationHistoryEntry>,
    idleTab: Int,
    onIdleTabChange: (Int) -> Unit,
    showHubWhileActive: Boolean,
    onToggleHubWhileActive: (Boolean) -> Unit,
    showBottomSwitcher: Boolean,
    isShortcutPickerOpen: Boolean,
    onShortcutPickerToggle: (Boolean) -> Unit,
    nowElapsedMs: Long,
    accentColor: Color,
    isReplying: Boolean,
    maskLockedChat: Boolean
) {
    val showingHub = primary == null || showHubWhileActive
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(modifier = Modifier.weight(1f)) {
            if (showingHub) {
                ExpandedIdleCard(
                    showIdleEyes = showIdleEyes,
                    shortcutPackages = shortcutPackages,
                    historyItems = historyItems,
                    activeTab = idleTab,
                    maskLockedChat = maskLockedChat,
                    isPickerOpen = isShortcutPickerOpen,
                    onPickerToggle = onShortcutPickerToggle
                )
            } else {
                when (primary) {
                    is IslandActivity.Media -> ExpandedMediaCard(primary, nowElapsedMs, accentColor)
                    is IslandActivity.Timer -> ExpandedTimerCard(primary, nowElapsedMs, accentColor)
                    is IslandActivity.Charging -> ExpandedChargingCard(primary)
                    is IslandActivity.ChatNotification -> ExpandedChatCard(primary, accentColor, isReplying, maskLockedChat)
                    is IslandActivity.OngoingTask -> ExpandedOngoingCard(primary, accentColor)
                    null -> Unit
                }
            }
        }

        if (showBottomSwitcher) {
            Spacer(modifier = Modifier.height(6.dp))
            MultiActivitySwitcher(
                activities = allActivities,
                selectedId = primary?.id,
                showingHub = showingHub,
                idleTab = idleTab,
                historyCount = historyItems.size,
                onSelectActivity = { actId ->
                    onShortcutPickerToggle(false)
                    onToggleHubWhileActive(false)
                    IslandRepository.selectActivity(actId)
                },
                onSelectShortcut = {
                    onShortcutPickerToggle(false)
                    onIdleTabChange(0)
                    onToggleHubWhileActive(true)
                },
                onSelectNotif = {
                    onShortcutPickerToggle(false)
                    onIdleTabChange(1)
                    onToggleHubWhileActive(true)
                }
            )
        }
    }
}

@Composable
private fun ExpandedMediaCard(
    media: IslandActivity.Media,
    nowElapsedMs: Long,
    accent: Color
) {
    val context = LocalContext.current
    val livePos = computeMediaPositionMs(media, nowElapsedMs)
    val duration = media.durationMs.coerceAtLeast(1L)
    var userDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val progressFraction = if (userDragging) {
        dragFraction
    } else if (media.durationMs > 0L) {
        (livePos.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.clickable {
                    if (media.isDemo) {
                        IslandRepository.setExpanded(false)
                    } else {
                        openPrimarySourceApp(context, media)
                        IslandRepository.setExpanded(false)
                    }
                }
            ) {
                AlbumArtThumb(bitmap = media.albumArt, accent = accent, size = 50.dp, corner = 14.dp)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = media.title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = media.artist,
                    color = Color.White.copy(alpha = 0.68f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AudioWaveformBars(isPlaying = media.isPlaying, accent = accent)
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(
                onClick = { IslandRepository.setExpanded(false) },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Rounded.KeyboardArrowUp, "Perkecil", tint = Color.White.copy(alpha = 0.7f))
            }
            IconButton(
                onClick = { IslandRepository.dismissPrimary() },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Rounded.Close, "Tutup Musik", tint = Color.White.copy(alpha = 0.65f))
            }
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Slider(
                value = progressFraction,
                onValueChange = {
                    userDragging = true
                    dragFraction = it
                },
                onValueChangeFinished = {
                    val targetMs = (dragFraction * duration).toLong()
                    if (!media.isDemo) {
                        IslandRepository.mediaControlsHandler?.seekTo(targetMs)
                    }
                    userDragging = false
                },
                colors = SliderDefaults.colors(
                    thumbColor = accent,
                    activeTrackColor = accent,
                    inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                ),
                modifier = Modifier.height(22.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatShortTime(if (userDragging) (dragFraction * duration).toLong() else livePos),
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 11.sp,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            if (!media.isDemo) IslandRepository.mediaControlsHandler?.previous()
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.SkipPrevious, "Prev", tint = Color.White)
                    }

                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.22f))
                            .border(1.dp, accent.copy(alpha = 0.6f), CircleShape)
                            .clickable {
                                if (media.isDemo) {
                                    IslandRepository.handleBuiltInOrDemoAction("demo_media_toggle")
                                } else {
                                    IslandRepository.mediaControlsHandler?.togglePlayPause()
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (media.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            if (!media.isDemo) IslandRepository.mediaControlsHandler?.next()
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White)
                    }
                }

                Text(
                    text = if (media.durationMs > 0L) formatShortTime(media.durationMs) else "--:--",
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 11.sp,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }
    }
}

@Composable
private fun ExpandedTimerCard(
    timer: IslandActivity.Timer,
    nowElapsedMs: Long,
    accent: Color
) {
    val context = LocalContext.current
    val remainingMs = computeTimerDisplayMs(timer, nowElapsedMs)
    val progress = if (timer.totalDurationMs > 0L && timer.isCountDown) {
        (remainingMs.toFloat() / timer.totalDurationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0.65f
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawArc(
                        color = Color.White.copy(alpha = 0.14f),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = accent,
                        startAngle = -90f,
                        sweepAngle = 360f * progress,
                        useCenter = false,
                        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                Icon(Icons.Rounded.Timer, null, tint = accent, modifier = Modifier.size(20.dp))
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = timer.label,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = formatShortTime(remainingMs),
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }

            IconButton(
                onClick = { IslandRepository.setExpanded(false) },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Rounded.KeyboardArrowUp, null, tint = Color.White.copy(alpha = 0.7f))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            timer.actions.take(2).forEach { action ->
                FilledTonalButton(
                    onClick = { triggerActionItem(context, action) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = accent.copy(alpha = 0.22f),
                        contentColor = Color.White
                    ),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text(action.title, fontSize = 12.sp, maxLines = 1)
                }
            }
            if (timer.contentIntent != null) {
                FilledTonalButton(
                    onClick = {
                        PermissionHelper.sendPendingIntentBalSafe(context, timer.contentIntent)
                        IslandRepository.setExpanded(false)
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color.White.copy(alpha = 0.12f),
                        contentColor = Color.White
                    ),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text("Buka Jam", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun ExpandedChargingCard(charging: IslandActivity.Charging) {
    val emerald = Color(0xFF34D399)
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawArc(
                        color = Color.White.copy(alpha = 0.14f),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = emerald,
                        startAngle = -90f,
                        sweepAngle = 360f * (charging.levelPercent / 100f),
                        useCenter = false,
                        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                Icon(Icons.Rounded.Bolt, null, tint = emerald, modifier = Modifier.size(22.dp))
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = charging.plugTypeLabel,
                    color = emerald,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    text = "${charging.levelPercent}%",
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(
                    onClick = { IslandRepository.dismissPrimary() },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Rounded.Close, "Tutup badge baterai", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = { IslandRepository.setExpanded(false) },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Rounded.KeyboardArrowUp, null, tint = Color.White.copy(alpha = 0.7f))
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            InfoPillChip(
                text = if (charging.currentMa > 0) "${charging.currentMa} mA" else "Arus Aktif",
                accent = emerald
            )
            if (charging.temperatureCelsius > 0f) {
                InfoPillChip(
                    text = String.format(Locale.US, "%.1f°C", charging.temperatureCelsius),
                    accent = Color(0xFF38BDF8)
                )
            }
        }
    }
}

@Composable
private fun ExpandedChatCard(
    chat: IslandActivity.ChatNotification,
    accent: Color,
    isReplying: Boolean,
    maskLockedChat: Boolean
) {
    val context = LocalContext.current
    var replyDraft by remember(chat.id) { mutableStateOf("") }

    if (maskLockedChat && !chat.isCall) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Lock, null, tint = accent, modifier = Modifier.size(20.dp))
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = chat.appName,
                        color = accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = "Isi chat disembunyikan di layar kunci",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Buka kunci layar untuk membaca pesan",
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
                IconButton(
                    onClick = { IslandRepository.dismissPrimary() },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(Icons.Rounded.Close, "Tutup", tint = Color.White)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                FilledTonalButton(
                    onClick = { IslandRepository.dismissPrimary() },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color.White.copy(alpha = 0.16f),
                        contentColor = Color.White
                    ),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text("Tutup Notifikasi", fontSize = 12.sp)
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChatAvatarThumb(
                avatar = chat.avatar,
                appIcon = chat.appIcon,
                isCall = chat.isCall,
                accent = accent,
                size = 42.dp
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${chat.sender} • ${chat.appName}",
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = chat.message,
                    color = Color.White,
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = { IslandRepository.dismissPrimary() },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Rounded.Close, "Tutup", tint = Color.White.copy(alpha = 0.7f))
            }
        }

        if (isReplying && chat.replyAction != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.1f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    value = replyDraft,
                    onValueChange = { replyDraft = it },
                    textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                    cursorBrush = SolidColor(accent),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (replyDraft.isEmpty()) {
                            Text("Ketik balasan cepat...", color = Color.White.copy(alpha = 0.45f), fontSize = 13.sp)
                        }
                        inner()
                    }
                )
                IconButton(
                    onClick = {
                        if (replyDraft.isNotBlank()) {
                            IslandRepository.sendReply(chat, replyDraft)
                            replyDraft = ""
                        }
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, "Kirim", tint = accent, modifier = Modifier.size(18.dp))
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (chat.replyAction != null) {
                FilledTonalButton(
                    onClick = { IslandRepository.setReplying(!isReplying) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = accent.copy(alpha = 0.24f),
                        contentColor = Color.White
                    ),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(if (isReplying) "Batal" else "Balas", fontSize = 12.sp)
                }
            }

            chat.actions.take(2).forEach { act ->
                FilledTonalButton(
                    onClick = { triggerActionItem(context, act) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color.White.copy(alpha = 0.12f),
                        contentColor = Color.White
                    ),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(act.title, fontSize = 11.sp, maxLines = 1)
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            FilledTonalButton(
                onClick = {
                    val opened = openPrimarySourceApp(context, chat)
                    if (opened && !chat.isCall) {
                        IslandRepository.removeNotificationHistoryForChat(chat)
                        IslandRepository.dismissPrimary()
                    }
                    IslandRepository.setExpanded(false)
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = Color.White.copy(alpha = 0.14f),
                    contentColor = Color.White
                ),
                modifier = Modifier.height(32.dp)
            ) {
                Text("Buka", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ExpandedOngoingCard(
    task: IslandActivity.OngoingTask,
    accent: Color
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (task.isHotspot) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.WifiTethering, null, tint = accent, modifier = Modifier.size(22.dp))
                }
            } else {
                AlbumArtThumb(bitmap = task.icon, accent = accent, size = 40.dp, corner = 12.dp)
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (task.subtitle.isNotBlank()) {
                    Text(
                        text = task.subtitle,
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = { IslandRepository.dismissPrimary() },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Rounded.Close, "Tutup", tint = Color.White.copy(alpha = 0.7f))
            }
        }

        if (task.maxProgress > 0) {
            val pct = (task.progress.toFloat() / task.maxProgress.toFloat()).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { pct },
                color = accent,
                trackColor = Color.White.copy(alpha = 0.15f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        } else if (task.indeterminate) {
            LinearProgressIndicator(
                color = accent,
                trackColor = Color.White.copy(alpha = 0.15f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            task.actions.take(2).forEach { act ->
                FilledTonalButton(
                    onClick = { triggerActionItem(context, act) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color.White.copy(alpha = 0.12f),
                        contentColor = Color.White
                    ),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(act.title, fontSize = 11.sp, maxLines = 1)
                }
            }
            FilledTonalButton(
                onClick = {
                    if (task.isHotspot && task.contentIntent == null) {
                        PermissionHelper.openTetherSettings(context)
                    } else {
                        openPrimarySourceApp(context, task)
                    }
                    IslandRepository.setExpanded(false)
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = accent.copy(alpha = 0.22f),
                    contentColor = Color.White
                ),
                modifier = Modifier.height(32.dp)
            ) {
                Text(if (task.isHotspot) "Setelan Hotspot" else "Buka ${task.appName}", fontSize = 12.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun MultiActivitySwitcher(
    activities: List<IslandActivity>,
    selectedId: String?,
    showingHub: Boolean,
    idleTab: Int,
    historyCount: Int,
    onSelectActivity: (String) -> Unit,
    onSelectShortcut: () -> Unit,
    onSelectNotif: () -> Unit
) {
    val shortcutSelected = showingHub && idleTab == 0
    val notifSelected = showingHub && idleTab == 1
    val shortcutAccent = Color(0xFF38BDF8)
    val notifAccent = Color(0xFF34D399)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        activities.take(3).forEach { act ->
            val selected = !showingHub && act.id == selectedId
            val label = when (act) {
                is IslandActivity.Media -> "Musik"
                is IslandActivity.Timer -> "Timer"
                is IslandActivity.Charging -> "Baterai"
                is IslandActivity.ChatNotification -> if (act.isCall) "Panggilan" else "Chat"
                is IslandActivity.OngoingTask -> if (act.isHotspot) "Hotspot" else act.appName.take(8)
            }
            val accent = resolveAccentColor(act)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) accent.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.08f))
                    .border(
                        width = 1.dp,
                        color = if (selected) accent.copy(alpha = 0.7f) else Color.Transparent,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable { onSelectActivity(act.id) }
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = label,
                    color = if (selected) Color.White else Color.White.copy(alpha = 0.65f),
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1
                )
            }
        }

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(if (shortcutSelected) shortcutAccent.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.08f))
                .border(
                    width = 1.dp,
                    color = if (shortcutSelected) shortcutAccent.copy(alpha = 0.7f) else Color.Transparent,
                    shape = RoundedCornerShape(10.dp)
                )
                .clickable(onClick = onSelectShortcut)
                .padding(horizontal = 9.dp, vertical = 4.dp)
        ) {
            Text(
                text = "Shortcut",
                color = if (shortcutSelected) Color.White else Color.White.copy(alpha = 0.75f),
                fontSize = 11.sp,
                fontWeight = if (shortcutSelected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1
            )
        }

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(if (notifSelected) notifAccent.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.08f))
                .border(
                    width = 1.dp,
                    color = if (notifSelected) notifAccent.copy(alpha = 0.7f) else Color.Transparent,
                    shape = RoundedCornerShape(10.dp)
                )
                .clickable(onClick = onSelectNotif)
                .padding(horizontal = 9.dp, vertical = 4.dp)
        ) {
            Text(
                text = if (historyCount > 0) "Notif ($historyCount)" else "Notif",
                color = if (notifSelected) Color.White else Color.White.copy(alpha = 0.75f),
                fontSize = 11.sp,
                fontWeight = if (notifSelected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun InfoPillChip(text: String, accent: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text = text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun AlbumArtThumb(
    bitmap: Bitmap?,
    accent: Color,
    size: Dp,
    corner: Dp = 99.dp
) {
    if (bitmap != null && !bitmap.isRecycled) {
        val img = remember(bitmap) { bitmap.asImageBitmap() }
        Image(
            bitmap = img,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
                .background(accent.copy(alpha = 0.24f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(size * 0.56f)
            )
        }
    }
}

@Composable
private fun ChatAvatarThumb(
    avatar: Bitmap?,
    appIcon: Bitmap?,
    isCall: Boolean,
    accent: Color,
    size: Dp
) {
    val bmp = avatar ?: appIcon
    if (bmp != null && !bmp.isRecycled) {
        val img = remember(bmp) { bmp.asImageBitmap() }
        Image(
            bitmap = img,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .border(1.dp, accent.copy(alpha = 0.65f), CircleShape)
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.24f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isCall) Icons.Rounded.Call else Icons.Rounded.ChatBubble,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(size * 0.54f)
            )
        }
    }
}

@Composable
private fun AudioWaveformBars(isPlaying: Boolean, accent: Color) {
    val transition = rememberInfiniteTransition(label = "waveform")
    val bar1 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "b1"
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.95f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(tween(340, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "b2"
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.90f,
        animationSpec = infiniteRepeatable(tween(500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "b3"
    )
    val bar4 by transition.animateFloat(
        initialValue = 0.80f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(380, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "b4"
    )

    val heights = if (isPlaying) {
        listOf(bar1, bar2, bar3, bar4)
    } else {
        listOf(0.35f, 0.35f, 0.35f, 0.35f)
    }

    Canvas(modifier = Modifier.width(22.dp).height(16.dp)) {
        val barWidth = 3.dp.toPx()
        val gap = (size.width - barWidth * 4) / 3f
        heights.forEachIndexed { index, frac ->
            val h = size.height * frac
            val x = index * (barWidth + gap) + barWidth / 2f
            val topY = (size.height - h) / 2f
            drawLine(
                color = if (isPlaying) accent else accent.copy(alpha = 0.55f),
                start = Offset(x, topY),
                end = Offset(x, topY + h),
                strokeWidth = barWidth,
                cap = StrokeCap.Round
            )
        }
    }
}

private fun resolveAccentColor(activity: IslandActivity?): Color {
    return when (activity) {
        is IslandActivity.Media -> Color(activity.accentColorArgb)
        is IslandActivity.Timer -> Color(0xFFFBBF24)
        is IslandActivity.Charging -> Color(0xFF34D399)
        is IslandActivity.ChatNotification -> Color(activity.accentColorArgb)
        is IslandActivity.OngoingTask -> Color(activity.accentColorArgb)
        null -> Color(0xFF38BDF8)
    }
}

private fun computeMediaPositionMs(media: IslandActivity.Media, nowElapsedMs: Long): Long {
    val live = if (media.isPlaying) {
        media.positionMs + ((nowElapsedMs - media.lastPositionUpdateElapsedMs).coerceAtLeast(0L) * media.playbackSpeed).toLong()
    } else {
        media.positionMs
    }
    return if (media.durationMs > 0L) live.coerceIn(0L, media.durationMs) else live.coerceAtLeast(0L)
}

private fun computeTimerDisplayMs(timer: IslandActivity.Timer, nowElapsedMs: Long): Long {
    if (timer.isPaused) {
        return (timer.pausedDisplayMs ?: 0L).coerceAtLeast(0L)
    }
    return if (timer.isCountDown) {
        (timer.targetOrBaseElapsedMs - nowElapsedMs).coerceAtLeast(0L)
    } else {
        (nowElapsedMs - timer.targetOrBaseElapsedMs).coerceAtLeast(0L)
    }
}

private fun formatShortTime(millis: Long): String {
    val totalSec = (millis / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

private fun triggerActionItem(context: android.content.Context, action: NotificationActionItem) {
    if (action.isDemo && action.demoActionTag != null) {
        IslandRepository.handleBuiltInOrDemoAction(action.demoActionTag)
        return
    }
    PermissionHelper.sendPendingIntentBalSafe(context, action.pendingIntent)
}

private fun openTargetIntentOrPackage(
    context: android.content.Context,
    packageName: String,
    contentIntent: android.app.PendingIntent?
): Boolean {
    val popupAllowed = PermissionHelper.isMiuiBackgroundPopupAllowed(context)
    if (!popupAllowed) {
        PermissionHelper.notifyBackgroundPopupBlocked(context)
    }
    val attempted = PermissionHelper.sendPendingIntentBalSafe(context, contentIntent) ||
        PermissionHelper.launchPackage(context, packageName)
    return attempted && popupAllowed
}

private fun openPrimarySourceApp(context: android.content.Context, primary: IslandActivity?): Boolean {
    if (primary == null) return false
    val isDemoItem = when (primary) {
        is IslandActivity.Media -> primary.isDemo
        is IslandActivity.Timer -> primary.isBuiltIn
        is IslandActivity.ChatNotification -> primary.isDemo
        else -> false
    }
    if (isDemoItem) return false

    return when (primary) {
        is IslandActivity.Media -> {
            val popupAllowed = PermissionHelper.isMiuiBackgroundPopupAllowed(context)
            if (!popupAllowed) {
                PermissionHelper.notifyBackgroundPopupBlocked(context)
            }
            val attempted = (IslandRepository.mediaControlsHandler?.openApp(context) == true) ||
                PermissionHelper.launchPackage(context, primary.packageName)
            attempted && popupAllowed
        }
        is IslandActivity.Timer -> openTargetIntentOrPackage(context, primary.packageName, primary.contentIntent)
        is IslandActivity.ChatNotification -> openTargetIntentOrPackage(context, primary.packageName, primary.contentIntent)
        is IslandActivity.OngoingTask -> {
            val popupAllowed = PermissionHelper.isMiuiBackgroundPopupAllowed(context)
            if (!popupAllowed) {
                PermissionHelper.notifyBackgroundPopupBlocked(context)
            }
            val attempted = if (PermissionHelper.sendPendingIntentBalSafe(context, primary.contentIntent)) {
                true
            } else if (primary.isHotspot) {
                PermissionHelper.openTetherSettings(context)
                true
            } else {
                PermissionHelper.launchPackage(context, primary.packageName)
            }
            attempted && popupAllowed
        }
        else -> false
    }
}

private data class IdleEyeMotion(
    val blinkScaleY: Float,
    val lookX: Float,
    val lookY: Float
)

@Composable
private fun rememberIdleEyeMotion(enabled: Boolean): IdleEyeMotion {
    val blinkScale = remember { Animatable(1f) }
    val lookX = remember { Animatable(0f) }
    val lookY = remember { Animatable(0f) }

    LaunchedEffect(enabled) {
        if (!enabled) {
            blinkScale.snapTo(1f)
            lookX.snapTo(0f)
            lookY.snapTo(0f)
            return@LaunchedEffect
        }
        var cycle = 0
        while (true) {
            when (cycle % 5) {
                0 -> {
                    delay(2300L)
                    blinkScale.animateTo(0.10f, tween(85, easing = FastOutSlowInEasing))
                    blinkScale.animateTo(1f, tween(115, easing = FastOutSlowInEasing))
                }
                1 -> {
                    delay(1400L)
                    lookX.animateTo(-1f, tween(260, easing = FastOutSlowInEasing))
                    delay(850L)
                    lookX.animateTo(0f, tween(250, easing = FastOutSlowInEasing))
                }
                2 -> {
                    delay(1750L)
                    blinkScale.animateTo(0.10f, tween(80))
                    blinkScale.animateTo(1f, tween(95))
                    delay(110L)
                    blinkScale.animateTo(0.10f, tween(80))
                    blinkScale.animateTo(1f, tween(105))
                }
                3 -> {
                    delay(1500L)
                    coroutineScope {
                        launch { lookX.animateTo(1f, tween(260, easing = FastOutSlowInEasing)) }
                        launch { lookY.animateTo(-0.45f, tween(260, easing = FastOutSlowInEasing)) }
                    }
                    delay(900L)
                    coroutineScope {
                        launch { lookX.animateTo(0f, tween(250, easing = FastOutSlowInEasing)) }
                        launch { lookY.animateTo(0f, tween(250, easing = FastOutSlowInEasing)) }
                    }
                }
                else -> {
                    delay(1900L)
                    lookY.animateTo(0.5f, tween(240, easing = FastOutSlowInEasing))
                    delay(680L)
                    blinkScale.animateTo(0.10f, tween(85))
                    blinkScale.animateTo(1f, tween(110))
                    lookY.animateTo(0f, tween(240, easing = FastOutSlowInEasing))
                }
            }
            cycle++
        }
    }

    return IdleEyeMotion(
        blinkScaleY = blinkScale.value,
        lookX = lookX.value,
        lookY = lookY.value
    )
}

@Composable
private fun IdleEyeCanvas(
    motion: IdleEyeMotion,
    size: Dp = 16.dp,
    eyeTint: Color = Color(0xFF93E5FF)
) {
    Canvas(modifier = Modifier.size(size)) {
        val scaleY = motion.blinkScaleY.coerceIn(0.12f, 1f)
        val squashX = 1f + (1f - scaleY) * 0.16f
        val eyeW = (this.size.width * 0.56f) * squashX
        val eyeH = (this.size.height * 0.72f) * scaleY
        val dx = motion.lookX * (this.size.width * 0.16f)
        val dy = motion.lookY * (this.size.height * 0.13f)
        val cx = this.size.width / 2f + dx
        val cy = this.size.height / 2f + dy

        if (scaleY > 0.25f) {
            drawCircle(
                color = eyeTint.copy(alpha = 0.22f),
                radius = (this.size.minDimension * 0.48f),
                center = Offset(cx, cy)
            )
        }

        drawRoundRect(
            color = eyeTint,
            topLeft = Offset(cx - eyeW / 2f, cy - eyeH / 2f),
            size = Size(eyeW, eyeH),
            cornerRadius = CornerRadius(eyeW / 2f, eyeH / 2f)
        )

        if (scaleY > 0.45f) {
            drawCircle(
                color = Color.White.copy(alpha = 0.92f),
                radius = (eyeW * 0.17f).coerceAtLeast(1.2f),
                center = Offset(cx - eyeW * 0.16f, cy - eyeH * 0.20f)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExpandedIdleCard(
    showIdleEyes: Boolean,
    shortcutPackages: List<String>,
    historyItems: List<NotificationHistoryEntry>,
    activeTab: Int,
    maskLockedChat: Boolean,
    isPickerOpen: Boolean,
    onPickerToggle: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val cyan = Color(0xFF38BDF8)
    val emerald = Color(0xFF34D399)
    val eyeMotion = rememberIdleEyeMotion(enabled = showIdleEyes && !isPickerOpen && activeTab == 0)

    var isEditMode by remember(isPickerOpen, activeTab) { mutableStateOf(false) }
    var resolvedShortcuts by remember { mutableStateOf<List<ShortcutAppInfo>>(emptyList()) }
    var allInstalledApps by remember { mutableStateOf<List<ShortcutAppInfo>>(emptyList()) }
    var loadingApps by remember { mutableStateOf(false) }

    LaunchedEffect(shortcutPackages) {
        resolvedShortcuts = ShortcutHelper.resolveShortcuts(context, shortcutPackages)
    }

    LaunchedEffect(isPickerOpen) {
        if (isPickerOpen && allInstalledApps.isEmpty()) {
            loadingApps = true
            allInstalledApps = ShortcutHelper.getLaunchableApps(context)
            loadingApps = false
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .height(26.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(horizontal = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (showIdleEyes && !isPickerOpen && activeTab == 0) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IdleEyeCanvas(motion = eyeMotion, size = 11.dp)
                            IdleEyeCanvas(motion = eyeMotion, size = 11.dp)
                        }
                    } else {
                        Icon(
                            imageVector = if (activeTab == 1 && !isPickerOpen) Icons.Rounded.History else Icons.Rounded.Apps,
                            contentDescription = null,
                            tint = if (activeTab == 1 && !isPickerOpen) emerald else cyan,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                if (isPickerOpen) {
                    Text(
                        text = "Pilih Aplikasi (${shortcutPackages.size})",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                        text = when {
                            activeTab == 1 && historyItems.isNotEmpty() -> "Notifikasi (${historyItems.size})"
                            activeTab == 1 -> "Notifikasi"
                            else -> "Shortcut"
                        },
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (isPickerOpen) {
                    FilledTonalButton(
                        onClick = { onPickerToggle(false) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = emerald.copy(alpha = 0.24f),
                            contentColor = emerald
                        ),
                        modifier = Modifier.height(26.dp)
                    ) {
                        Text("Selesai", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                } else if (activeTab == 0) {
                    if (resolvedShortcuts.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isEditMode) Color(0xFFF43F5E).copy(alpha = 0.26f)
                                    else Color.White.copy(alpha = 0.10f)
                                )
                                .clickable { isEditMode = !isEditMode },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isEditMode) Icons.Rounded.Check else Icons.Rounded.Edit,
                                contentDescription = if (isEditMode) "Selesai" else "Atur shortcut",
                                tint = if (isEditMode) Color(0xFFF43F5E) else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(cyan.copy(alpha = 0.22f))
                            .border(1.dp, cyan.copy(alpha = 0.45f), CircleShape)
                            .clickable {
                                isEditMode = false
                                onPickerToggle(true)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Add, "Tambah shortcut", tint = cyan, modifier = Modifier.size(15.dp))
                    }
                } else if (historyItems.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .height(24.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable { IslandRepository.clearNotificationHistory() }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Hapus", color = Color.White.copy(alpha = 0.8f), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                IconButton(
                    onClick = { IslandRepository.setExpanded(false) },
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(Icons.Rounded.KeyboardArrowUp, null, tint = Color.White.copy(alpha = 0.7f))
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (isPickerOpen) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (loadingApps) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Memuat aplikasi terpasang...",
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 12.sp
                        )
                    }
                } else if (allInstalledApps.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Daftar aplikasi belum tersedia",
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 12.sp
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 4.dp)
                    ) {
                        items(allInstalledApps, key = { it.packageName }) { app ->
                            val selected = app.packageName in shortcutPackages
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (selected) cyan.copy(alpha = 0.18f)
                                        else Color.White.copy(alpha = 0.06f)
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) cyan.copy(alpha = 0.65f) else Color.Transparent,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        IslandPreferences.toggleShortcut(context, app.packageName)
                                    }
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                                    ShortcutIconGraphic(app = app, size = 32.dp)
                                    if (selected) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .size(14.dp)
                                                .clip(CircleShape)
                                                .background(emerald),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = Color.Black,
                                                modifier = Modifier.size(10.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = app.label,
                                    color = Color.White.copy(alpha = 0.92f),
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        } else if (activeTab == 1) {
            if (maskLockedChat) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Lock, null, tint = emerald, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Riwayat notifikasi disembunyikan di layar kunci",
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 12.sp
                        )
                    }
                }
            } else if (historyItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsNone,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.45f),
                            modifier = Modifier.size(26.dp)
                        )
                        Text(
                            text = "Belum ada riwayat notifikasi masuk",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Ketuk untuk buka & hapus • Geser item untuk hapus",
                            color = Color.White.copy(alpha = 0.52f),
                            fontSize = 10.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 4.dp)
                ) {
                    items(historyItems, key = { it.id }) { entry ->
                        NotificationHistoryRow(
                            entry = entry,
                            modifier = Modifier.animateItem(),
                            onClick = {
                                openNotificationHistoryEntry(context, entry)
                                IslandRepository.removeNotificationHistory(entry, dismissMatchingActiveChat = true)
                                IslandRepository.setExpanded(false)
                            },
                            onDismiss = {
                                IslandRepository.removeNotificationHistory(entry, dismissMatchingActiveChat = true)
                            }
                        )
                    }
                }
            }
        } else {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 2.dp)
            ) {
                items(resolvedShortcuts, key = { it.packageName }) { item ->
                    Column(
                        modifier = Modifier
                            .width(56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .combinedClickable(
                                onClick = {
                                    if (isEditMode) {
                                        IslandPreferences.removeShortcut(context, item.packageName)
                                    } else {
                                        ShortcutHelper.openShortcutPackage(context, item.packageName)
                                        IslandRepository.setExpanded(false)
                                    }
                                },
                                onLongClick = { isEditMode = true }
                            )
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.10f))
                                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                ShortcutIconGraphic(app = item, size = 34.dp)
                            }
                            if (isEditMode) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFF43F5E)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Hapus shortcut",
                                        tint = Color.White,
                                        modifier = Modifier.size(10.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = item.label,
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                item(key = "add_shortcut_tile") {
                    Column(
                        modifier = Modifier
                            .width(56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                isEditMode = false
                                onPickerToggle(true)
                            }
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(cyan.copy(alpha = 0.16f))
                                .border(1.dp, cyan.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Add, null, tint = cyan, modifier = Modifier.size(22.dp))
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tambah",
                            color = cyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortcutIconGraphic(app: ShortcutAppInfo, size: Dp) {
    if (app.icon != null) {
        Image(
            bitmap = app.icon,
            contentDescription = app.label,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF38BDF8).copy(alpha = 0.24f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = app.label.take(1).uppercase(),
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun NotificationHistoryRow(
    entry: NotificationHistoryEntry,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = remember(entry.accentColorArgb) { Color(entry.accentColorArgb) }
    val timeLabel = remember(entry.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(entry.timestampMs))
    }
    val density = LocalDensity.current
    val dismissThresholdPx = remember(density) { with(density) { 68.dp.toPx() } }
    val offsetX = remember(entry.id) { Animatable(0f) }
    var rowWidthPx by remember { mutableFloatStateOf(0f) }
    var isPressed by remember { mutableStateOf(false) }
    var isDismissedState by remember(entry.id) { mutableStateOf(false) }
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 700f),
        label = "historyRowPressScale"
    )
    val scope = rememberCoroutineScope()
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    val slidePx = offsetX.value
    val absSlide = kotlin.math.abs(slidePx)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .onSizeChanged { rowWidthPx = it.width.toFloat() }
    ) {
        if (absSlide > 2f) {
            val progress = (absSlide / dismissThresholdPx).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Color(0xFFF43F5E).copy(alpha = 0.10f + 0.24f * progress))
                    .padding(horizontal = 14.dp),
                contentAlignment = if (slidePx > 0f) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Hapus notifikasi",
                    tint = Color(0xFFFDA4AF).copy(alpha = 0.45f + 0.55f * progress),
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer {
                            val iconScale = 0.8f + 0.25f * progress
                            scaleX = iconScale
                            scaleY = iconScale
                        }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationX = offsetX.value
                    scaleX = pressScale
                    scaleY = pressScale
                    if (rowWidthPx > 1f && absSlide > 1f) {
                        alpha = (1f - (absSlide / (rowWidthPx * 0.95f))).coerceIn(0.12f, 1f)
                    }
                }
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF151922))
                .border(0.8.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(14.dp))
                .pointerInput(entry.id) {
                    val touchSlop = viewConfiguration.touchSlop
                    val dismissVelPxPerSec = 520.dp.toPx()
                    awaitEachGesture {
                        if (isDismissedState) return@awaitEachGesture
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var trackedX = offsetX.value
                        if (offsetX.isRunning) {
                            scope.launch { offsetX.stop() }
                        }
                        isPressed = true
                        var totalDx = 0f
                        var totalDy = 0f
                        var isHorizontal = false
                        var handledRelease = false
                        var prevTimeMs = down.uptimeMillis
                        var smoothedVx = 0f

                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break

                                if (!change.pressed) {
                                    isPressed = false
                                    if (isHorizontal) {
                                        change.consume()
                                        handledRelease = true
                                        val ageMs = change.uptimeMillis - prevTimeMs
                                        val effectiveVx = if (ageMs <= 90L) smoothedVx else 0f
                                        val current = trackedX
                                        val targetWidth = rowWidthPx.takeIf { it > 1f }
                                            ?: size.width.toFloat().coerceAtLeast(300f)
                                        val shouldDismiss = kotlin.math.abs(current) >= dismissThresholdPx ||
                                            (kotlin.math.abs(effectiveVx) >= dismissVelPxPerSec &&
                                                ((effectiveVx > 0f && current > 12f) || (effectiveVx < 0f && current < -12f)))
                                        if (shouldDismiss) {
                                            isDismissedState = true
                                            val exitX = if (current >= 0f) targetWidth else -targetWidth
                                            scope.launch {
                                                offsetX.snapTo(current)
                                                offsetX.animateTo(
                                                    targetValue = exitX,
                                                    animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing)
                                                )
                                                currentOnDismiss()
                                            }
                                        } else {
                                            scope.launch {
                                                offsetX.snapTo(current)
                                                offsetX.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 580f)
                                                )
                                            }
                                        }
                                    } else if (!change.isConsumed &&
                                        kotlin.math.abs(totalDx) < touchSlop &&
                                        kotlin.math.abs(totalDy) < touchSlop
                                    ) {
                                        change.consume()
                                        currentOnClick()
                                    }
                                    break
                                }

                                val delta = change.position - change.previousPosition
                                totalDx += delta.x
                                totalDy += delta.y

                                val nowMs = change.uptimeMillis
                                if (nowMs > prevTimeMs) {
                                    val dtMs = (nowMs - prevTimeMs).coerceAtLeast(1L)
                                    val instVx = delta.x * 1000f / dtMs
                                    smoothedVx = smoothedVx * 0.45f + instVx * 0.55f
                                    prevTimeMs = nowMs
                                }

                                if (!isHorizontal) {
                                    if (change.isConsumed) {
                                        isPressed = false
                                        break
                                    }
                                    if (kotlin.math.abs(totalDx) > touchSlop &&
                                        kotlin.math.abs(totalDx) > kotlin.math.abs(totalDy) * 1.15f
                                    ) {
                                        isHorizontal = true
                                        isPressed = false
                                        change.consume()
                                        trackedX += totalDx
                                        val snapTarget = trackedX
                                        scope.launch { offsetX.snapTo(snapTarget) }
                                    } else if (kotlin.math.abs(totalDy) > touchSlop &&
                                        kotlin.math.abs(totalDy) > kotlin.math.abs(totalDx) * 1.15f
                                    ) {
                                        isPressed = false
                                        break
                                    }
                                } else {
                                    change.consume()
                                    trackedX += delta.x
                                    val snapTarget = trackedX
                                    scope.launch { offsetX.snapTo(snapTarget) }
                                }
                            }
                        } finally {
                            isPressed = false
                            if (isHorizontal && !handledRelease && !isDismissedState) {
                                val fallbackStart = trackedX
                                scope.launch {
                                    offsetX.snapTo(fallbackStart)
                                    offsetX.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 580f)
                                    )
                                }
                            }
                        }
                    }
                }
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AlbumArtThumb(bitmap = entry.icon, accent = accent, size = 30.dp, corner = 9.dp)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = entry.senderOrTitle,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    if (!entry.senderOrTitle.equals(entry.appName, ignoreCase = true)) {
                        Text(
                            text = entry.appName,
                            color = accent.copy(alpha = 0.90f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 76.dp)
                        )
                        Text(
                            text = " · $timeLabel",
                            color = Color.White.copy(alpha = 0.45f),
                            fontSize = 10.sp,
                            maxLines = 1
                        )
                    } else {
                        Text(
                            text = timeLabel,
                            color = Color.White.copy(alpha = 0.45f),
                            fontSize = 10.sp,
                            maxLines = 1
                        )
                    }
                }
                Text(
                    text = entry.message,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun openNotificationHistoryEntry(
    context: android.content.Context,
    entry: NotificationHistoryEntry
): Boolean {
    if (entry.isDemo) {
        Toast.makeText(context.applicationContext, "Simulasi notifikasi demo", Toast.LENGTH_SHORT).show()
        return false
    }
    return openTargetIntentOrPackage(context, entry.packageName, entry.contentIntent)
}
