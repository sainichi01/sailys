package com.ayashii.kuro.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Speaker
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ayashii.kuro.R
import com.ayashii.kuro.data.model.Track
import com.ayashii.kuro.ui.motion.KuroFlowEngine
import com.ayashii.kuro.ui.motion.KuroFlowEngine.kuroElasticPress
import com.ayashii.kuro.ui.theme.KuroAppTheme
import com.ayashii.kuro.ui.theme.Typography
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.Brush
import com.ayashii.kuro.ui.theme.rememberDynamicDominantColor
import android.os.Build
import androidx.compose.ui.draw.blur
import kotlin.math.abs

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MiniPlayer(
    track: Track,
    isPlaying: Boolean,
    isLoading: Boolean = false,
    progress: Float = 0f,
    progressProvider: (() -> Float)? = null,
    onPlayPauseClick: () -> Unit,
    onSkipNextClick: () -> Unit,
    onSkipPreviousClick: (() -> Unit)? = null,
    onFavoriteClick: (() -> Unit)? = null,
    onAudioOutputClick: (() -> Unit)? = null,
    onSwipeDown: (() -> Unit)? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KuroAppTheme.colors
    val haptic = LocalHapticFeedback.current
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var lockedAxis by remember { mutableIntStateOf(0) }
    val interactionSource = remember { MutableInteractionSource() }
    val vinylOn by com.ayashii.kuro.data.settings.SettingsManager.getInstance().vinylCover.collectAsState()
    val blurOn by com.ayashii.kuro.data.settings.SettingsManager.getInstance().blurEnabled.collectAsState()
    val blurRadius by com.ayashii.kuro.data.settings.SettingsManager.getInstance().blurRadius.collectAsState()
    val showBlurCover = blurOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val animatedOffsetX by animateFloatAsState(
        targetValue = dragOffsetX,
        animationSpec = KuroFlowEngine.elasticSpring(),
        label = "mini_swipe_offset_x"
    )

    val animatedOffsetY by animateFloatAsState(
        targetValue = dragOffsetY,
        animationSpec = KuroFlowEngine.elasticSpring(),
        label = "mini_swipe_offset_y"
    )

    val liftProgress = ((-animatedOffsetY) / 140f).coerceIn(0f, 1f)
    val dynamicCornerDp = (liftProgress * 18f).dp
    val solidContainerColor = if (colors.isDark) Color(0xFF141414) else Color(0xFFF6F6F6)
    val dominantRaw = rememberDynamicDominantColor(track.thumbnailUrlForDisplay(160), colors.card)
    val dominant by animateColorAsState(
        targetValue = dominantRaw,
        animationSpec = tween(600),
        label = "mini_tint"
    )
    val tintBrush = Brush.horizontalGradient(
        0f to dominant.copy(alpha = 0.30f),
        1f to dominant.copy(alpha = 0.07f)
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .kuroElasticPress(interactionSource, pressedScale = 0.985f)
            .graphicsLayer {
                // Fluid ColorOS 17-style upward lift & rubber-band expansion when swiping up
                translationY = (animatedOffsetY * 0.62f).coerceIn(-96f, 34f)
                val liftScale = 1f + (liftProgress * 0.025f)
                scaleX = liftScale
                scaleY = liftScale
                alpha = (1f - (liftProgress * 0.12f)).coerceIn(0.88f, 1f)
            }
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(colors.card)
            .background(tintBrush)
            .border(1.dp, colors.border.copy(alpha = 0.4f), RoundedCornerShape(28.dp))
            .clickable(interactionSource = interactionSource, indication = null) { onClick() }
            .pointerInput(track.id, isPlaying) {
                detectDragGestures(
                    onDragStart = {
                        dragOffsetX = 0f
                        dragOffsetY = 0f
                        lockedAxis = 0
                    },
                    onDragEnd = {
                        if (lockedAxis == 2) {
                            if (dragOffsetY < -44f) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                dragOffsetX = 0f
                                dragOffsetY = 0f
                                lockedAxis = 0
                                onClick()
                            } else if (dragOffsetY > 48f) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                dragOffsetX = 0f
                                dragOffsetY = 0f
                                lockedAxis = 0
                                if (onSwipeDown != null) {
                                    onSwipeDown()
                                } else if (isPlaying) {
                                    onPlayPauseClick()
                                }
                            } else {
                                dragOffsetX = 0f
                                dragOffsetY = 0f
                                lockedAxis = 0
                            }
                        } else {
                            if (dragOffsetX < -95f) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                dragOffsetX = 0f
                                dragOffsetY = 0f
                                lockedAxis = 0
                                onSkipNextClick()
                            } else if (dragOffsetX > 95f && onSkipPreviousClick != null) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                dragOffsetX = 0f
                                dragOffsetY = 0f
                                lockedAxis = 0
                                onSkipPreviousClick()
                            } else {
                                dragOffsetX = 0f
                                dragOffsetY = 0f
                                lockedAxis = 0
                            }
                        }
                    },
                    onDragCancel = {
                        dragOffsetX = 0f
                        dragOffsetY = 0f
                        lockedAxis = 0
                    },
                    onDrag = { change, dragAmount ->
                        if (lockedAxis == 0) {
                            val nextX = dragOffsetX + dragAmount.x
                            val nextY = dragOffsetY + dragAmount.y
                            if (abs(nextX) > 10f || abs(nextY) > 10f) {
                                lockedAxis = if (abs(nextY) > abs(nextX) * 1.15f) 2 else 1
                            }
                        }
                        if (lockedAxis == 2) {
                            dragOffsetY = (dragOffsetY + dragAmount.y).coerceIn(-160f, 120f)
                            change.consume()
                        } else {
                            dragOffsetX = (dragOffsetX + dragAmount.x).coerceIn(-180f, 180f)
                            change.consume()
                        }
                    }
                )
            }
    ) {
        if (showBlurCover) {
            val bgContext = androidx.compose.ui.platform.LocalContext.current
            val bgRequest = remember(track.thumbnailUrlForDisplay(160)) {
                coil.request.ImageRequest.Builder(bgContext)
                    .data(track.thumbnailUrlForDisplay(160))
                    .size(24, 24)
                    .scale(coil.size.Scale.FILL)
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = bgRequest,
                contentDescription = null,
                modifier = Modifier
                    .matchParentSize()
                    .blur(blurRadius.dp),
                contentScale = ContentScale.Crop,
                filterQuality = androidx.compose.ui.graphics.FilterQuality.Low
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(colors.card.copy(alpha = 0.60f))
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .graphicsLayer {
                    translationX = animatedOffsetX * 0.42f
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(if (vinylOn) 50.dp else 44.dp),
                contentAlignment = Alignment.Center
            ) {
                if (vinylOn) {
                    VinylDisc(
                        track = track,
                        isPlaying = isPlaying,
                        coverFraction = 1f,
                        holeFraction = 0.13f
                    )
                } else AnimatedContent(
                    targetState = track,
                    contentKey = { it.id },
                    transitionSpec = {
                        (fadeIn(tween(220, easing = KuroFlowEngine.EmphasizedDecelerate)) +
                            slideInHorizontally(animationSpec = KuroFlowEngine.fluidSpring()) { it / 6 })
                            .togetherWith(
                                fadeOut(tween(150, easing = KuroFlowEngine.EmphasizedAccelerate)) +
                                    slideOutHorizontally(animationSpec = tween(150)) { -it / 6 }
                            )
                    },
                    label = "mini_artwork"
                ) { animatedTrack ->
                    AsyncImage(
                        model = animatedTrack.thumbnailUrlForDisplay(160),
                        contentDescription = animatedTrack.title,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.card),
                        contentScale = ContentScale.Crop
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                AnimatedContent(
                    targetState = track,
                    contentKey = { it.id },
                    transitionSpec = {
                        (fadeIn(tween(220, easing = KuroFlowEngine.EmphasizedDecelerate)) +
                            slideInHorizontally(animationSpec = KuroFlowEngine.fluidSpring()) { it / 8 })
                            .togetherWith(
                                fadeOut(tween(150, easing = KuroFlowEngine.EmphasizedAccelerate))
                            )
                    },
                    label = "mini_metadata"
                ) { animatedTrack ->
                    Column {
                        ScrollingTitle(
                            text = animatedTrack.title,
                            enabled = isPlaying,
                            color = colors.textPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = animatedTrack.artist,
                            style = Typography.bodySmall.copy(fontSize = 12.sp),
                            fontWeight = FontWeight.Normal,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.height(5.dp))
                val trackLineColor = colors.border.copy(alpha = 0.55f)
                val activeLineColor = colors.textPrimary
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .drawBehind {
                            val p = (progressProvider?.invoke() ?: progress).coerceIn(0f, 1f)
                            drawRect(color = trackLineColor, size = size)
                            if (p > 0f) {
                                drawRect(
                                    color = activeLineColor,
                                    topLeft = Offset.Zero,
                                    size = Size(width = size.width * p, height = size.height)
                                )
                            }
                        }
                )
            }

            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (onAudioOutputClick != null) {
                        onAudioOutputClick()
                    } else if (onFavoriteClick != null) {
                        onFavoriteClick()
                    }
                },
                modifier = Modifier.size(38.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Speaker,
                    contentDescription = "Cast / Audio Output",
                    tint = colors.textMuted,
                    modifier = Modifier.size(20.dp)
                )
            }

            if (isLoading) {
                Box(
                    modifier = Modifier.size(40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = colors.textPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else {
                IconButton(
                    onClick = onPlayPauseClick,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        painter = if (isPlaying) painterResource(R.drawable.ic_kuro_pause) else painterResource(R.drawable.ic_kuro_play),
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

    }
}

@Composable
private fun ScrollingTitle(
    text: String,
    enabled: Boolean,
    color: Color
) {
    val density = LocalDensity.current
    var boxWidth by remember { mutableFloatStateOf(0f) }
    var textWidth by remember(text) { mutableFloatStateOf(0f) }
    val offset = remember(text) { mutableFloatStateOf(0f) }
    val overflow = textWidth - boxWidth

    LaunchedEffect(enabled, overflow, text) {
        offset.floatValue = 0f
        if (!enabled || overflow <= 1f) return@LaunchedEffect
        val speed = with(density) { 32.dp.toPx() }
        while (true) {
            delay(1500L)
            var last = withFrameNanos { it }
            while (offset.floatValue < overflow) {
                val now = withFrameNanos { it }
                offset.floatValue = (offset.floatValue + (now - last) / 1_000_000_000f * speed)
                    .coerceAtMost(overflow)
                last = now
            }
            delay(1200L)
            offset.floatValue = 0f
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clipToBounds()
            .onSizeChanged { boxWidth = it.width.toFloat() }
    ) {
        Text(
            text = text,
            style = Typography.titleSmall.copy(fontSize = 14.sp),
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = if (enabled) TextOverflow.Visible else TextOverflow.Ellipsis,
            modifier = (if (enabled) Modifier.wrapContentWidth(align = Alignment.Start, unbounded = true) else Modifier)
                .onSizeChanged { textWidth = it.width.toFloat() }
                .graphicsLayer { translationX = -offset.floatValue }
        )
    }
}
