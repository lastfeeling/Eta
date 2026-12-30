package io.github.mangi.eta.ui.components.chat

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.ui.components.TopLayer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.glassPress
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val ReasoningAccentLight = Color(0xFF157A36)
private val ReasoningAccentDark = Color(0xFF2FA858)
private val SliderPillHeight = 58.dp
private val SliderInnerPadding = 7.dp
private val SliderInnerBarHeight = 44.dp
private val SliderThumbOuterRadius = 22.dp
private val SliderWhiteThumbRadius = 16.5.dp
private val SliderHollowRingRadius = 18.5.dp
private val SliderHollowRingStroke = 3.5.dp
private val SliderDotRadius = 4.dp

@Composable
internal fun reasoningEffortLocalizedLabel(effort: ReasoningEffort): String = when (effort) {
    ReasoningEffort.OFF -> stringResource(R.string.reasoning_effort_off)
    ReasoningEffort.DEFAULT -> stringResource(R.string.reasoning_effort_default)
    ReasoningEffort.MINIMAL -> stringResource(R.string.reasoning_effort_minimal)
    ReasoningEffort.LOW -> stringResource(R.string.reasoning_effort_low)
    ReasoningEffort.MEDIUM -> stringResource(R.string.reasoning_effort_medium)
    ReasoningEffort.HIGH -> stringResource(R.string.reasoning_effort_high)
    ReasoningEffort.XHIGH -> stringResource(R.string.reasoning_effort_xhigh)
    ReasoningEffort.MAX -> stringResource(R.string.reasoning_effort_max)
}

/**
 * 输入栏右侧思考强度仪表盘按钮：
 * - 以 240° 开口圆弧 + 随档位平滑旋转的指针呈现当前思考强度；
 * - 点击在输入栏正上方浮出水平滑块，支持点选与横向滑动连续切换。
 */
@Composable
internal fun ThinkingEffortGaugeButton(
    effort: ReasoningEffort,
    options: List<ReasoningEffort>,
    enabled: Boolean,
    inputContainerTopPx: Float,
    onEffortChange: (ReasoningEffort) -> Unit,
    modifier: Modifier = Modifier,
    inputContainerCenterXPx: Float? = null,
) {
    var showSlider by remember { mutableStateOf(false) }
    val interactive = enabled && options.size > 1
    LaunchedEffect(interactive) {
        if (!interactive) showSlider = false
    }

    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val accentGreen = if (isDark) ReasoningAccentDark else ReasoningAccentLight
    val baseTint = when {
        effort == ReasoningEffort.OFF -> MiuixTheme.colorScheme.onSurface.copy(alpha = 0.36f)
        effort.rank > ReasoningEffort.DEFAULT.rank -> accentGreen
        else -> MiuixTheme.colorScheme.onSurface.copy(alpha = 0.78f)
    }
    val tint by animateColorAsState(
        targetValue = if (enabled) baseTint else baseTint.copy(alpha = baseTint.alpha * 0.55f),
        animationSpec = tween(durationMillis = 160),
        label = "thinking_gauge_tint",
    )

    val currentIndex = options.indexOf(effort).coerceAtLeast(0)
    val fraction = if (options.size > 1) {
        currentIndex.toFloat() / (options.size - 1).toFloat()
    } else {
        0.5f
    }
    val needleAngleDeg by animateFloatAsState(
        targetValue = 165f + fraction * 210f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "thinking_gauge_needle",
    )

    val effortLabel = reasoningEffortLocalizedLabel(effort)
    val accessibilityLabel = stringResource(R.string.chat_reasoning_effort, effortLabel)
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current

    Box(
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .glassPress(interactionSource, enabled = interactive)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = interactive,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showSlider = !showSlider
                },
            )
            .semantics { contentDescription = accessibilityLabel },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(22.dp)) {
            val strokePx = 2.dp.toPx()
            val inset = strokePx / 2f + 0.75.dp.toPx()
            val arcDiameter = (size.minDimension - inset * 2f).coerceAtLeast(0f)
            drawArc(
                color = tint,
                startAngle = 150f,
                sweepAngle = 240f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(arcDiameter, arcDiameter),
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            val radius = arcDiameter / 2f
            val hub = Offset(size.width / 2f, size.height / 2f + 1.dp.toPx())
            val radians = needleAngleDeg * (PI / 180.0)
            val needleLength = radius * 0.56f
            val tip = Offset(
                x = hub.x + (cos(radians) * needleLength).toFloat(),
                y = hub.y + (sin(radians) * needleLength).toFloat(),
            )
            drawLine(
                color = tint,
                start = hub,
                end = tip,
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
        }
    }

    ReasoningEffortSliderPopup(
        visible = showSlider && interactive,
        effort = effort,
        options = options,
        inputContainerTopPx = inputContainerTopPx,
        inputContainerCenterXPx = inputContainerCenterXPx,
        onEffortChange = onEffortChange,
        onDismiss = { showSlider = false },
    )
}

/**
 * 悬浮在输入栏正上方的思考强度胶囊滑块，挂载于 [TopLayer] 并接入 [NavigationBackHandler]，
 * 避免软键盘弹出期间开关浮层引起输入法闪烁或收起。
 */
@Composable
internal fun ReasoningEffortSliderPopup(
    visible: Boolean,
    effort: ReasoningEffort,
    options: List<ReasoningEffort>,
    inputContainerTopPx: Float,
    onEffortChange: (ReasoningEffort) -> Unit,
    onDismiss: () -> Unit,
    inputContainerCenterXPx: Float? = null,
) {
    val animProgress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (visible) {
            spring(dampingRatio = 0.84f, stiffness = 460f)
        } else {
            tween(durationMillis = 150)
        },
        label = "reasoning_slider_overlay_progress",
    )

    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = visible,
        onBackCompleted = onDismiss,
    )

    if ((!visible && animProgress <= 0.002f) || options.size <= 1) {
        return
    }

    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnEffortChange by rememberUpdatedState(onEffortChange)

    TopLayer {
        val density = LocalDensity.current
        val surface = MiuixTheme.colorScheme.surface
        val isDark = surface.luminance() < 0.5f
        val windowHeightPx = LocalWindowInfo.current.containerSize.height.toFloat()

        var hostWindowLeftPx by remember { mutableFloatStateOf(0f) }
        var hostWindowBottomPx by remember { mutableFloatStateOf(0f) }
        var hostWidthPx by remember { mutableFloatStateOf(0f) }
        var hostHeightPx by remember { mutableFloatStateOf(0f) }

        val committedIndex = options.indexOf(effort).coerceIn(0, options.lastIndex)
        var previewIndex by remember { mutableIntStateOf(committedIndex) }
        LaunchedEffect(committedIndex) {
            previewIndex = committedIndex
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    val bounds = coords.boundsInWindow()
                    hostWindowLeftPx = bounds.left
                    hostWindowBottomPx = bounds.bottom
                    hostWidthPx = bounds.width
                    hostHeightPx = bounds.height
                },
        ) {
            val pillWidth: Dp = (options.size * 44)
                .coerceIn(184, 304)
                .dp
                .coerceAtMost((maxWidth - 32.dp).coerceAtLeast(160.dp))

            val gapPx = with(density) { 14.dp.toPx() }
            val effectiveHostBottomPx = if (hostWindowBottomPx > 0f) hostWindowBottomPx else windowHeightPx
            val effectiveHostHeightPx = if (hostHeightPx > 0f) hostHeightPx else windowHeightPx
            val rawBottomOffsetPx = if (inputContainerTopPx > 0f) {
                (effectiveHostBottomPx - inputContainerTopPx).coerceAtLeast(0f) + gapPx
            } else {
                with(density) { 120.dp.toPx() }
            }
            val maxBottomOffsetPx = (effectiveHostHeightPx - with(density) { 150.dp.toPx() }).coerceAtLeast(0f)
            val clampedBottomOffsetPx = rawBottomOffsetPx.coerceIn(0f, maxBottomOffsetPx)

            val pillWidthPx = with(density) { pillWidth.toPx() }
            val marginPx = with(density) { 16.dp.toPx() }
            val deltaXPx = if (inputContainerCenterXPx != null && hostWidthPx > 0f) {
                val hostCenterXPx = hostWindowLeftPx + hostWidthPx / 2f
                val maxDelta = ((hostWidthPx - pillWidthPx) / 2f - marginPx).coerceAtLeast(0f)
                (inputContainerCenterXPx - hostCenterXPx).coerceIn(-maxDelta, maxDelta).roundToInt()
            } else {
                0
            }

            // 轻柔渐变遮罩：承托档位文字在消息流上方的清晰度，同时保持下方输入框隐约可见。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val p = animProgress.coerceIn(0f, 1f)
                        if (size.height <= 0f || p <= 0.001f) return@drawBehind
                        val pillCenterY = size.height - clampedBottomOffsetPx - (SliderPillHeight / 2f).toPx()
                        val topBandStop = ((pillCenterY - 150.dp.toPx()) / size.height).coerceIn(0f, 0.94f)
                        val labelPeakStop = ((pillCenterY - 36.dp.toPx()) / size.height)
                            .coerceIn(topBandStop + 0.01f, 0.96f)
                        val pillPeakStop = ((pillCenterY + 20.dp.toPx()) / size.height)
                            .coerceIn(labelPeakStop + 0.01f, 0.98f)
                        val composerStop = ((pillCenterY + 88.dp.toPx()) / size.height)
                            .coerceIn(pillPeakStop + 0.01f, 0.995f)
                        val topAlpha = (if (isDark) 0.22f else 0.16f) * p
                        val peakAlpha = (if (isDark) 0.86f else 0.84f) * p
                        val composerAlpha = (if (isDark) 0.44f else 0.38f) * p
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.0f to surface.copy(alpha = topAlpha),
                                topBandStop to surface.copy(alpha = topAlpha),
                                labelPeakStop to surface.copy(alpha = peakAlpha),
                                pillPeakStop to surface.copy(alpha = peakAlpha),
                                composerStop to surface.copy(alpha = composerAlpha),
                                1.0f to surface.copy(alpha = composerAlpha),
                            ),
                        )
                    }
                    .then(
                        if (visible) {
                            Modifier.pointerInput(Unit) {
                                detectTapGestures { currentOnDismiss() }
                            }
                        } else {
                            Modifier
                        },
                    ),
            )

            val previewEffort = options.getOrElse(previewIndex) { effort }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset {
                        IntOffset(
                            x = deltaXPx,
                            y = -clampedBottomOffsetPx.roundToInt(),
                        )
                    }
                    .graphicsLayer {
                        val p = animProgress.coerceIn(0f, 1f)
                        alpha = p
                        val scale = 0.92f + 0.08f * p
                        scaleX = scale
                        scaleY = scale
                        translationY = (1f - p) * 14.dp.toPx()
                    },
            ) {
                Text(
                    text = reasoningEffortLocalizedLabel(previewEffort),
                    style = MiuixTheme.textStyles.title3.copy(
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(12.dp))
                ReasoningEffortSliderPill(
                    options = options,
                    committedIndex = committedIndex,
                    pillWidth = pillWidth,
                    interactive = visible,
                    onPreviewIndexChange = { previewIndex = it },
                    onCommitEffort = { currentOnEffortChange(it) },
                )
            }
        }
    }
}

@Composable
private fun ReasoningEffortSliderPill(
    options: List<ReasoningEffort>,
    committedIndex: Int,
    pillWidth: Dp,
    interactive: Boolean,
    onPreviewIndexChange: (Int) -> Unit,
    onCommitEffort: (ReasoningEffort) -> Unit,
) {
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val pillBackground = if (isDark) Color(0xFF26282B) else Color.White
    val accentGreen = if (isDark) ReasoningAccentDark else ReasoningAccentLight
    val inactiveDotColor = MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.26f else 0.18f)
    val activeDotColor = Color.White.copy(alpha = 0.28f)
    val hollowRingColor = if (options.firstOrNull() == ReasoningEffort.OFF) {
        MiuixTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    } else {
        accentGreen
    }

    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val currentOnPreviewIndexChange by rememberUpdatedState(onPreviewIndexChange)
    val currentOnCommitEffort by rememberUpdatedState(onCommitEffort)

    val displayIndexAnim = remember { Animatable(committedIndex.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var lastSnappedIndex by remember { mutableIntStateOf(committedIndex) }

    LaunchedEffect(committedIndex) {
        if (!isDragging) {
            lastSnappedIndex = committedIndex
            displayIndexAnim.animateTo(
                targetValue = committedIndex.toFloat(),
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
            )
        }
    }

    val innerPaddingPx = with(density) { SliderInnerPadding.toPx() }
    val thumbOuterRadiusPx = with(density) { SliderThumbOuterRadius.toPx() }

    fun xToContinuousIndex(x: Float, widthPx: Float): Float {
        val leftCenterX = innerPaddingPx + thumbOuterRadiusPx
        val rightCenterX = widthPx - innerPaddingPx - thumbOuterRadiusPx
        val span = (rightCenterX - leftCenterX).coerceAtLeast(1f)
        val fraction = ((x - leftCenterX) / span).coerceIn(0f, 1f)
        return fraction * (options.size - 1)
    }

    fun selectStop(index: Int, animate: Boolean) {
        val clamped = index.coerceIn(0, options.lastIndex)
        if (clamped != lastSnappedIndex) {
            lastSnappedIndex = clamped
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            currentOnPreviewIndexChange(clamped)
            currentOnCommitEffort(options[clamped])
        }
        if (animate) {
            scope.launch {
                displayIndexAnim.animateTo(
                    targetValue = clamped.toFloat(),
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .width(pillWidth)
            .height(SliderPillHeight)
            .shadow(
                elevation = 14.dp,
                shape = CircleShape,
                ambientColor = Color.Black.copy(alpha = 0.14f),
                spotColor = Color.Black.copy(alpha = 0.16f),
            )
            .clip(CircleShape)
            .background(pillBackground, CircleShape)
            .then(
                if (isDark) {
                    Modifier.border(0.5.dp, Color.White.copy(alpha = 0.10f), CircleShape)
                } else {
                    Modifier
                },
            )
            .then(
                if (interactive) {
                    Modifier
                        .pointerInput(options) {
                            detectTapGestures { offset ->
                                val raw = xToContinuousIndex(offset.x, size.width.toFloat())
                                selectStop(raw.roundToInt(), animate = true)
                            }
                        }
                        .pointerInput(options) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    isDragging = true
                                    val raw = xToContinuousIndex(offset.x, size.width.toFloat())
                                    scope.launch { displayIndexAnim.snapTo(raw) }
                                    selectStop(raw.roundToInt(), animate = false)
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    val raw = xToContinuousIndex(change.position.x, size.width.toFloat())
                                    scope.launch { displayIndexAnim.snapTo(raw) }
                                    selectStop(raw.roundToInt(), animate = false)
                                },
                                onDragEnd = {
                                    isDragging = false
                                    val target = lastSnappedIndex.toFloat()
                                    scope.launch {
                                        displayIndexAnim.animateTo(
                                            targetValue = target,
                                            animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
                                        )
                                    }
                                },
                                onDragCancel = {
                                    isDragging = false
                                    val target = lastSnappedIndex.toFloat()
                                    scope.launch {
                                        displayIndexAnim.animateTo(
                                            targetValue = target,
                                            animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
                                        )
                                    }
                                },
                            )
                        }
                } else {
                    Modifier
                },
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val padPx = SliderInnerPadding.toPx()
            val barHeightPx = SliderInnerBarHeight.toPx()
            val outerRadiusPx = SliderThumbOuterRadius.toPx()
            val whiteThumbRadiusPx = SliderWhiteThumbRadius.toPx()
            val hollowRingRadiusPx = SliderHollowRingRadius.toPx()
            val hollowRingStrokePx = SliderHollowRingStroke.toPx()
            val dotRadiusPx = SliderDotRadius.toPx()

            val centerY = size.height / 2f
            val leftCenterX = padPx + outerRadiusPx
            val rightCenterX = size.width - padPx - outerRadiusPx
            val maxIndex = (options.size - 1).coerceAtLeast(1)
            val span = (rightCenterX - leftCenterX).coerceAtLeast(0f)
            val stopX: (Int) -> Float = { i ->
                leftCenterX + span * (i.toFloat() / maxIndex.toFloat())
            }

            val displayIndex = displayIndexAnim.value.coerceIn(0f, maxIndex.toFloat())
            val activeCenterX = leftCenterX + span * (displayIndex / maxIndex.toFloat())

            if (displayIndex <= 0.02f) {
                for (i in 1 until options.size) {
                    drawCircle(
                        color = inactiveDotColor,
                        radius = dotRadiusPx,
                        center = Offset(stopX(i), centerY),
                    )
                }
                drawCircle(
                    color = hollowRingColor,
                    radius = hollowRingRadiusPx,
                    center = Offset(leftCenterX, centerY),
                    style = Stroke(width = hollowRingStrokePx),
                )
            } else {
                for (i in 1 until options.size) {
                    drawCircle(
                        color = inactiveDotColor,
                        radius = dotRadiusPx,
                        center = Offset(stopX(i), centerY),
                    )
                }

                val barWidth = (activeCenterX + outerRadiusPx - padPx).coerceAtLeast(barHeightPx)
                drawRoundRect(
                    color = accentGreen,
                    topLeft = Offset(padPx, centerY - barHeightPx / 2f),
                    size = Size(width = barWidth, height = barHeightPx),
                    cornerRadius = CornerRadius(barHeightPx / 2f, barHeightPx / 2f),
                )

                for (i in 0 until options.size) {
                    val x = stopX(i)
                    if (x < activeCenterX) {
                        drawCircle(
                            color = activeDotColor,
                            radius = dotRadiusPx,
                            center = Offset(x, centerY),
                        )
                    }
                }

                drawCircle(
                    color = Color.White,
                    radius = whiteThumbRadiusPx,
                    center = Offset(activeCenterX, centerY),
                )
            }
        }
    }
}
