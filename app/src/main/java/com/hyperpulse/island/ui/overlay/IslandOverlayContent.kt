package com.hyperpulse.island.ui.overlay

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyperpulse.island.data.IslandPreferences
import com.hyperpulse.island.data.IslandRepository
import com.hyperpulse.island.model.IslandActivity
import com.hyperpulse.island.model.NotificationActionItem
import com.hyperpulse.island.system.PermissionHelper
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun IslandOverlayContent() {
    val ui by IslandRepository.uiState.collectAsState()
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

    val collapsedWidth = when (primary) {
        is IslandActivity.Media -> 176.dp + extraGap
        is IslandActivity.Timer -> 180.dp + extraGap
        is IslandActivity.Charging -> 184.dp + extraGap
        is IslandActivity.ChatNotification -> 224.dp + extraGap
        is IslandActivity.OngoingTask -> 192.dp + extraGap
        null -> 96.dp + extraGap
    }

    val expandedHeight = when (primary) {
        is IslandActivity.Media -> if (ui.activities.size > 1) 194.dp else 164.dp
        is IslandActivity.Timer -> if (ui.activities.size > 1) 168.dp else 138.dp
        is IslandActivity.Charging -> if (ui.activities.size > 1) 168.dp else 138.dp
        is IslandActivity.ChatNotification -> {
            val base = if (ui.isReplying && !isDeviceLocked) 206.dp else 164.dp
            if (ui.activities.size > 1) base + 28.dp else base
        }
        is IslandActivity.OngoingTask -> if (ui.activities.size > 1) 168.dp else 138.dp
        null -> cfg.collapsedHeightDp.dp
    }

    val animWidth by animateDpAsState(
        targetValue = if (ui.isExpanded) expandedWidth else collapsedWidth,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "islandWidth"
    )
    val animHeight by animateDpAsState(
        targetValue = if (ui.isExpanded) expandedHeight else cfg.collapsedHeightDp.dp,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
        label = "islandHeight"
    )
    val animCorner by animateDpAsState(
        targetValue = if (ui.isExpanded) 28.dp else cfg.cornerRadiusDp.dp,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMedium),
        label = "islandCorner"
    )

    val accentColor = remember(primary) { resolveAccentColor(primary) }
    val showDualMini = !ui.isExpanded && secondary != null && cfg.enableDualPill
    val maskLockedChat = isDeviceLocked && cfg.hideChatContentOnLockscreen

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (showDualMini) {
            Spacer(modifier = Modifier.width(40.dp))
        }

        IslandMainCapsule(
            width = animWidth,
            height = animHeight,
            cornerRadius = animCorner,
            accentColor = accentColor,
            pillOpacity = cfg.pillOpacity,
            isExpanded = ui.isExpanded,
            primary = primary,
            allActivities = ui.activities,
            cameraGap = cfg.cameraGapDp.dp,
            nowElapsedMs = nowElapsedMs,
            isReplying = ui.isReplying,
            maskLockedChat = maskLockedChat,
            onTapCollapsed = {
                when (primary) {
                    null -> Unit
                    is IslandActivity.ChatNotification, is IslandActivity.OngoingTask -> {
                        if (!maskLockedChat && cfg.tapNotifOpensDirectly) {
                            val opened = openPrimarySourceApp(context, primary)
                            if (opened && primary is IslandActivity.ChatNotification && !primary.isCall) {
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
                    null -> Unit
                    is IslandActivity.ChatNotification, is IslandActivity.OngoingTask -> {
                        if (!maskLockedChat && cfg.tapNotifOpensDirectly) {
                            // Since 1-tap opens app directly, long-press lets user inspect/reply in expanded card
                            IslandRepository.setExpanded(true)
                        } else if (!maskLockedChat) {
                            openPrimarySourceApp(context, primary)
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
    width: Dp,
    height: Dp,
    cornerRadius: Dp,
    accentColor: Color,
    pillOpacity: Float,
    isExpanded: Boolean,
    primary: IslandActivity?,
    allActivities: List<IslandActivity>,
    cameraGap: Dp,
    nowElapsedMs: Long,
    isReplying: Boolean,
    maskLockedChat: Boolean,
    onTapCollapsed: () -> Unit,
    onLongPressCollapsed: () -> Unit,
    onSwipeCollapsed: () -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val glassBorder = Brush.linearGradient(
        colors = listOf(
            accentColor.copy(alpha = if (isExpanded) 0.58f else 0.42f),
            Color.White.copy(alpha = 0.16f),
            accentColor.copy(alpha = 0.24f)
        )
    )

    var accumulatedDrag by remember(primary?.id) { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .clip(shape)
            .background(Color(0xFF030508).copy(alpha = pillOpacity.coerceIn(0.75f, 1f)))
            .border(width = 1.dp, brush = glassBorder, shape = shape)
            .pointerInput(primary?.id, isExpanded) {
                detectHorizontalDragGestures(
                    onDragStart = { accumulatedDrag = 0f },
                    onHorizontalDrag = { _, dragAmount -> accumulatedDrag += dragAmount },
                    onDragEnd = {
                        if (kotlin.math.abs(accumulatedDrag) > 48f) {
                            if (isExpanded) {
                                IslandRepository.setExpanded(false)
                            } else {
                                onSwipeCollapsed()
                            }
                        }
                        accumulatedDrag = 0f
                    }
                )
            }
            .then(
                if (!isExpanded) {
                    Modifier.combinedClickable(
                        onClick = onTapCollapsed,
                        onLongClick = onLongPressCollapsed
                    )
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = isExpanded,
            transitionSpec = {
                (fadeIn(tween(180)) + scaleIn(initialScale = 0.94f, animationSpec = tween(180)))
                    .togetherWith(fadeOut(tween(120)) + scaleOut(targetScale = 0.96f, animationSpec = tween(120)))
            },
            label = "islandModeContent"
        ) { expanded ->
            if (!expanded) {
                CollapsedPillContent(
                    activity = primary,
                    cameraGap = cameraGap,
                    nowElapsedMs = nowElapsedMs,
                    accentColor = accentColor,
                    maskLockedChat = maskLockedChat
                )
            } else {
                ExpandedCardContent(
                    primary = primary,
                    allActivities = allActivities,
                    nowElapsedMs = nowElapsedMs,
                    accentColor = accentColor,
                    isReplying = isReplying,
                    maskLockedChat = maskLockedChat
                )
            }
        }
    }
}

@Composable
private fun CollapsedPillContent(
    activity: IslandActivity?,
    cameraGap: Dp,
    nowElapsedMs: Long,
    accentColor: Color,
    maskLockedChat: Boolean
) {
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
            contentAlignment = Alignment.CenterStart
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
                            Image(
                                bitmap = activity.appIcon.asImageBitmap(),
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
                    // Clean idle pill with no text label
                    Spacer(modifier = Modifier.width(12.dp))
                }
            }
        }

        // Camera punch-hole safe spacer
        Spacer(modifier = Modifier.width(cameraGap))

        // Right wing
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterEnd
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
                    // Clean minimal idle pill without "HP" text
                    Spacer(modifier = Modifier.width(12.dp))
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
    nowElapsedMs: Long,
    accentColor: Color,
    isReplying: Boolean,
    maskLockedChat: Boolean
) {
    if (primary == null) return
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(modifier = Modifier.weight(1f)) {
            when (primary) {
                is IslandActivity.Media -> ExpandedMediaCard(primary, nowElapsedMs, accentColor)
                is IslandActivity.Timer -> ExpandedTimerCard(primary, nowElapsedMs, accentColor)
                is IslandActivity.Charging -> ExpandedChargingCard(primary)
                is IslandActivity.ChatNotification -> ExpandedChatCard(primary, accentColor, isReplying, maskLockedChat)
                is IslandActivity.OngoingTask -> ExpandedOngoingCard(primary, accentColor)
            }
        }

        if (allActivities.size > 1) {
            Spacer(modifier = Modifier.height(6.dp))
            MultiActivitySwitcher(
                activities = allActivities,
                selectedId = primary.id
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
                    openPrimarySourceApp(context, chat)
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
    selectedId: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        activities.take(4).forEach { act ->
            val selected = act.id == selectedId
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
                    .clickable { IslandRepository.selectActivity(act.id) }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = label,
                    color = if (selected) Color.White else Color.White.copy(alpha = 0.65f),
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                )
            }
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
        Image(
            bitmap = bitmap.asImageBitmap(),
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
        Image(
            bitmap = bmp.asImageBitmap(),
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

private fun openPrimarySourceApp(context: android.content.Context, primary: IslandActivity?): Boolean {
    if (primary == null) return false
    val isDemoItem = when (primary) {
        is IslandActivity.Media -> primary.isDemo
        is IslandActivity.Timer -> primary.isBuiltIn
        is IslandActivity.ChatNotification -> primary.isDemo
        else -> false
    }
    if (isDemoItem) return false

    val popupAllowed = PermissionHelper.isMiuiBackgroundPopupAllowed(context)
    if (!popupAllowed) {
        PermissionHelper.notifyBackgroundPopupBlocked(context)
    }

    val attempted = when (primary) {
        is IslandActivity.Media -> {
            (IslandRepository.mediaControlsHandler?.openApp(context) == true) ||
                PermissionHelper.launchPackage(context, primary.packageName)
        }
        is IslandActivity.Timer -> {
            PermissionHelper.sendPendingIntentBalSafe(context, primary.contentIntent) ||
                PermissionHelper.launchPackage(context, primary.packageName)
        }
        is IslandActivity.ChatNotification -> {
            PermissionHelper.sendPendingIntentBalSafe(context, primary.contentIntent) ||
                PermissionHelper.launchPackage(context, primary.packageName)
        }
        is IslandActivity.OngoingTask -> {
            if (PermissionHelper.sendPendingIntentBalSafe(context, primary.contentIntent)) {
                true
            } else if (primary.isHotspot) {
                PermissionHelper.openTetherSettings(context)
                true
            } else {
                PermissionHelper.launchPackage(context, primary.packageName)
            }
        }
        else -> false
    }
    return attempted && popupAllowed
}
