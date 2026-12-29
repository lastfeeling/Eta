package io.github.mangi.eta.ui.screens.providers

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal fun <T> moveListItem(items: List<T>, fromIndex: Int, toIndex: Int): List<T> {
    if (fromIndex == toIndex || fromIndex !in items.indices || toIndex !in items.indices) return items
    return items.toMutableList().apply {
        add(toIndex, removeAt(fromIndex))
    }
}

/**
 * 以视口绝对 Y 坐标判定相邻换位，并要求 LazyColumn 已完成上一次交换的布局，
 * 避免高刷屏同帧连续触控基于旧 offset 重复交换导致回弹闪烁。
 */
internal fun <T> trySwapDraggedListItem(
    activeKey: Any,
    targetViewportY: Float,
    currentItems: List<T>,
    keyOf: (T) -> Any,
    firstItemIndex: Int,
    listState: LazyListState,
    onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    onSwapped: () -> Unit,
): Boolean {
    val currentIndex = currentItems.indexOfFirst { keyOf(it) == activeKey }
    if (currentIndex == -1) return false
    val visible = listState.layoutInfo.visibleItemsInfo
    val currentInfo = visible.firstOrNull { it.key == activeKey } ?: return false
    if (currentInfo.index != firstItemIndex + currentIndex) return false

    val offsetDelta = targetViewportY - currentInfo.offset
    val draggedCenter = targetViewportY + currentInfo.size / 2f
    val targetIndex = when {
        offsetDelta > 0f && currentIndex < currentItems.lastIndex -> {
            val nextKey = keyOf(currentItems[currentIndex + 1])
            val nextInfo = visible.firstOrNull { it.key == nextKey }
            if (nextInfo != null && draggedCenter > nextInfo.offset + nextInfo.size / 2f) {
                currentIndex + 1
            } else {
                null
            }
        }
        offsetDelta < 0f && currentIndex > 0 -> {
            val prevKey = keyOf(currentItems[currentIndex - 1])
            val prevInfo = visible.firstOrNull { it.key == prevKey }
            if (prevInfo != null && draggedCenter < prevInfo.offset + prevInfo.size / 2f) {
                currentIndex - 1
            } else {
                null
            }
        }
        else -> null
    } ?: return false

    val anchorIndex = listState.firstVisibleItemIndex
    val anchorOffset = listState.firstVisibleItemScrollOffset
    onMove(currentIndex, targetIndex)
    listState.requestScrollToItem(anchorIndex, anchorOffset)
    onSwapped()
    return true
}

@Stable
internal class LongPressReorderState<T>(
    internal val listState: LazyListState,
    private val scope: CoroutineScope,
    private val haptics: HapticFeedback,
    internal val keyOf: (T) -> Any,
) {
    internal var latestItems: List<T> = emptyList()
    internal var latestFirstItemIndex: Int = 0
    internal var latestOnMove: (Int, Int) -> Unit = { _, _ -> }
    internal var latestOnDragEnd: () -> Unit = {}

    var draggedKey by mutableStateOf<Any?>(null)
        private set
    var settlingKey by mutableStateOf<Any?>(null)
        private set
    internal var draggedTargetViewportY by mutableFloatStateOf(0f)
    internal val settleOffset = Animatable(0f)
    private var settleJob: Job? = null
    private var swappedDuringDrag = false

    val isDragging: Boolean
        get() = draggedKey != null

    fun isItemDragging(key: Any): Boolean = draggedKey == key

    fun isItemDraggingOrSettling(key: Any): Boolean = draggedKey == key || settlingKey == key

    internal fun onDragStart(key: Any) {
        val currentInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return
        settleJob?.cancel()
        settlingKey = null
        swappedDuringDrag = false
        draggedKey = key
        draggedTargetViewportY = currentInfo.offset.toFloat()
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    internal fun onDragDelta(key: Any, deltaY: Float) {
        if (draggedKey != key) return
        draggedTargetViewportY += deltaY
        trySwap(key)
    }

    internal fun trySwap(key: Any): Boolean = trySwapDraggedListItem(
        activeKey = key,
        targetViewportY = draggedTargetViewportY,
        currentItems = latestItems,
        keyOf = keyOf,
        firstItemIndex = latestFirstItemIndex,
        listState = listState,
        onMove = { from, to ->
            swappedDuringDrag = true
            latestOnMove(from, to)
        },
        onSwapped = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        },
    )

    internal fun onDragFinish(key: Any) {
        if (draggedKey != key) return
        val currentOffset = listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.key == key }
            ?.offset
        val remaining = if (currentOffset != null) draggedTargetViewportY - currentOffset else 0f
        val shouldPersist = swappedDuringDrag
        draggedKey = null
        swappedDuringDrag = false
        settlingKey = key
        settleJob?.cancel()
        settleJob = scope.launch {
            settleOffset.snapTo(remaining)
            settleOffset.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            )
            if (settlingKey == key) settlingKey = null
        }
        if (shouldPersist) {
            latestOnDragEnd()
        }
    }

    internal fun reset() {
        settleJob?.cancel()
        draggedKey = null
        settlingKey = null
        swappedDuringDrag = false
        scope.launch { settleOffset.snapTo(0f) }
    }
}

@Composable
internal fun <T> rememberLongPressReorderState(
    listState: LazyListState,
    items: List<T>,
    keyOf: (T) -> Any,
    firstItemIndex: Int = 0,
    onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    onDragEnd: () -> Unit,
): LongPressReorderState<T> {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val state = remember(listState, keyOf) {
        LongPressReorderState(
            listState = listState,
            scope = scope,
            haptics = haptics,
            keyOf = keyOf,
        )
    }
    state.latestItems = items
    state.latestFirstItemIndex = firstItemIndex
    state.latestOnMove = onMove
    state.latestOnDragEnd = onDragEnd

    // 拖至列表顶部或底部边缘时自动平滑滚动。
    LaunchedEffect(state.draggedKey) {
        val activeKey = state.draggedKey ?: return@LaunchedEffect
        val thresholdPx = with(density) { 64.dp.toPx() }
        val maxStepPx = with(density) { 14.dp.toPx() }
        while (state.draggedKey == activeKey) {
            val layoutInfo = listState.layoutInfo
            val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.key == activeKey }
            if (itemInfo != null) {
                val itemTop = state.draggedTargetViewportY
                val itemBottom = itemTop + itemInfo.size
                val topEdge = layoutInfo.viewportStartOffset + thresholdPx
                val bottomEdge = layoutInfo.viewportEndOffset - thresholdPx
                val delta = when {
                    itemBottom > bottomEdge && listState.canScrollForward ->
                        ((itemBottom - bottomEdge) / thresholdPx).coerceIn(0.2f, 1f) * maxStepPx
                    itemTop < topEdge && listState.canScrollBackward ->
                        -((topEdge - itemTop) / thresholdPx).coerceIn(0.2f, 1f) * maxStepPx
                    else -> 0f
                }
                if (delta != 0f && listState.scrollBy(delta) != 0f) {
                    state.trySwap(activeKey)
                }
            }
            withFrameNanos { }
        }
    }

    return state
}

@Composable
internal fun <T> Modifier.longPressReorderItem(
    state: LongPressReorderState<T>,
    key: Any,
    enabled: Boolean = true,
    dragShape: Shape? = null,
    dragElevation: Dp = 10.dp,
): Modifier {
    val isDragged = state.isItemDragging(key)
    val isSettling = state.settlingKey == key
    val scale by animateFloatAsState(
        targetValue = if (isDragged) 1.02f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "long_press_reorder_scale",
    )
    val elevationPx = with(LocalDensity.current) { dragElevation.toPx() }
    val gestureModifier = if (enabled) {
        Modifier.pointerInput(key, state) {
            detectDragGesturesAfterLongPress(
                onDragStart = { state.onDragStart(key) },
                onDragEnd = { state.onDragFinish(key) },
                onDragCancel = { state.onDragFinish(key) },
                onDrag = { change, dragAmount ->
                    change.consume()
                    state.onDragDelta(key, dragAmount.y)
                },
            )
        }
    } else {
        Modifier
    }
    return this
        .zIndex(if (isDragged || isSettling) 1f else 0f)
        .graphicsLayer {
            val offsetY = when {
                isDragged -> {
                    val currentOffset = state.listState.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.key == key }
                        ?.offset
                    if (currentOffset != null) state.draggedTargetViewportY - currentOffset else 0f
                }
                isSettling -> state.settleOffset.value
                else -> 0f
            }
            translationY = offsetY
            scaleX = scale
            scaleY = scale
            if (isDragged) {
                shadowElevation = elevationPx
                if (dragShape != null) {
                    shape = dragShape
                    clip = false
                }
            }
        }
        .then(gestureModifier)
}
