package io.github.mangi.eta.agent.overlay.ui

import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.overlay.OverlayDockEdge
import io.github.mangi.eta.agent.virtualdisplay.VirtualDisplaySnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 顶部画面窗口：
 * - 虚拟屏激活：窗口内只有虚拟屏画面本身（[ExpandedStageSurface]）——没有状态文字、思考行、
 *   阶段指示器、微缩镜、按钮或标题；右下角只有一个 1/4 圆弧手柄用于拖拽改尺寸；
 * - 贴左右边缘停靠时收成 28×66.dp 的窄条，点击窄条还原画面；
 * - 虚拟屏未激活：这里什么都不画（宿主同时把窗口隐藏成 GONE + 触摸穿透）。
 *
 * 该 composable 刻意不读取 [io.github.mangi.eta.agent.overlay.AgentOverlayState]：
 * 状态文字全部移除后，每一步 status/thought 更新都不应再触发这个窗口重组。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AgentOverlayCapsule(
    yielded: Boolean,
    virtualDisplay: VirtualDisplaySnapshot,
    dockEdge: OverlayDockEdge,
    onTapVirtualCanvas: (Float, Float, Boolean) -> Unit,
    onSwipeVirtualCanvas: (Float, Float, Float, Float, Int) -> Unit,
    onDragStart: () -> Unit,
    onDragTotal: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onUndock: () -> Unit,
    onResetPosition: () -> Unit,
    onResizeStart: () -> Unit,
    onResize: (Float, Float) -> Unit,
    onResizeEnd: () -> Unit,
) {
    // 没有虚拟屏就没有胶囊：不进 AnimatedVisibility，也不画任何像素。
    if (!virtualDisplay.active) return

    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    // 为 Agent 手势让路：使用平滑减速曲线，不用弹簧回弹。
    val clearance by animateFloatAsState(
        targetValue = if (yielded) 1f else 0f,
        animationSpec = if (yielded) {
            tween(durationMillis = 180, easing = FastOutLinearInEasing)
        } else {
            tween(durationMillis = 240, easing = SmoothOutEasing)
        },
        label = "capsule_clearance",
    )
    // 画面里已没有任何状态元素，底色直接用主题主色，不再订阅 phase。
    val accent = MiuixTheme.colorScheme.primary
    val surfaceStyle = rememberAgentOverlaySurfaceStyle()

    AnimatedVisibility(
        visible = visible && !virtualDisplay.materializingToMain,
        enter = slideInVertically(tween(durationMillis = 260, easing = SmoothOutEasing)) { -it } +
            fadeIn(tween(180)),
        exit = slideOutVertically(tween(durationMillis = 200, easing = FastOutSlowInEasing)) { -it } +
            fadeOut(tween(140)),
    ) {
        if (dockEdge != OverlayDockEdge.NONE) {
            CapsuleDockStrip(
                dockEdge = dockEdge,
                clearance = clearance,
                surfaceStyle = surfaceStyle,
                accent = accent,
                onTap = onUndock,
                onLongPress = onResetPosition,
                onDragStart = onDragStart,
                onDragTotal = onDragTotal,
                onDragEnd = onDragEnd,
            )
            return@AnimatedVisibility
        }

        ExpandedStageSurface(
            snapshot = virtualDisplay,
            accent = accent,
            expansion = 1f,
            onTapFrame = {},
            onLongPressFrame = onResetPosition,
            onDragFrameStart = onDragStart,
            onDragFrameTotal = onDragTotal,
            onDragFrameEnd = onDragEnd,
            onTapCanvas = onTapVirtualCanvas,
            onSwipeCanvas = onSwipeVirtualCanvas,
            onResizeStart = onResizeStart,
            onResize = onResize,
            onResizeEnd = onResizeEnd,
        )
    }
}

/** 贴边窄条：只有一条竖直高光，不放任何状态元素；点击即还原画面。 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CapsuleDockStrip(
    dockEdge: OverlayDockEdge,
    clearance: Float,
    surfaceStyle: AgentOverlaySurfaceStyle,
    accent: Color,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDragStart: () -> Unit,
    onDragTotal: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val dockShape = if (dockEdge == OverlayDockEdge.LEFT) {
        RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp)
    } else {
        RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp)
    }
    val align = if (dockEdge == OverlayDockEdge.LEFT) Alignment.CenterStart else Alignment.CenterEnd
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = align) {
        Box(
            modifier = Modifier
                .size(width = 28.dp, height = 66.dp)
                .graphicsLayer {
                    val shrink = 1f - 0.08f * clearance
                    scaleX = shrink
                    scaleY = shrink
                    alpha = 1f - clearance
                }
                .shadow(
                    elevation = surfaceStyle.capsuleShadowElevation,
                    shape = dockShape,
                    ambientColor = surfaceStyle.capsuleShadowColor,
                    spotColor = surfaceStyle.capsuleShadowColor,
                )
                .clip(dockShape)
                .background(surfaceStyle.capsuleFill, dockShape)
                .border(surfaceStyle.capsuleBorderWidth, surfaceStyle.capsuleBorderBrush, dockShape)
                .capsuleRawTouchHandler(
                    enabled = true,
                    onTap = onTap,
                    onLongPress = onLongPress,
                    onDragStart = onDragStart,
                    onDragTotal = onDragTotal,
                    onDragEnd = onDragEnd,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(30.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(accent.copy(alpha = 0.55f)),
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.capsuleRawTouchHandler(
    enabled: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDragStart: () -> Unit,
    onDragTotal: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
): Modifier = composed {
    if (!enabled) return@composed this
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val touchSlop = remember(context) { ViewConfiguration.get(context).scaledTouchSlop.toFloat() }
    val longPressTimeoutMs = remember { ViewConfiguration.getLongPressTimeout().toLong() }
    val handler = remember { Handler(Looper.getMainLooper()) }

    val latestTap by rememberUpdatedState(onTap)
    val latestLongPress by rememberUpdatedState(onLongPress)
    val latestDragStart by rememberUpdatedState(onDragStart)
    val latestDragTotal by rememberUpdatedState(onDragTotal)
    val latestDragEnd by rememberUpdatedState(onDragEnd)

    val touchState = remember { CapsuleRawTouchState() }
    val longPressRunnable = remember {
        Runnable {
            if (touchState.active && !touchState.dragging && !touchState.longPressTriggered) {
                touchState.longPressTriggered = true
                touchState.active = false
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                latestLongPress()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { handler.removeCallbacks(longPressRunnable) }
    }

    this.pointerInteropFilter { event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                handler.removeCallbacks(longPressRunnable)
                touchState.active = true
                touchState.dragging = false
                touchState.longPressTriggered = false
                touchState.downRawX = event.rawX
                touchState.downRawY = event.rawY
                handler.postDelayed(longPressRunnable, longPressTimeoutMs)
                true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!touchState.active || touchState.longPressTriggered) return@pointerInteropFilter true
                val totalDx = event.rawX - touchState.downRawX
                val totalDy = event.rawY - touchState.downRawY
                if (!touchState.dragging && hypot(totalDx.toDouble(), totalDy.toDouble()) > touchSlop) {
                    handler.removeCallbacks(longPressRunnable)
                    touchState.dragging = true
                    latestDragStart()
                }
                if (touchState.dragging) {
                    latestDragTotal(totalDx, totalDy)
                }
                true
            }
            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPressRunnable)
                val wasDragging = touchState.dragging
                val wasActive = touchState.active
                val didLongPress = touchState.longPressTriggered
                touchState.reset()
                if (!didLongPress && wasActive) {
                    if (wasDragging) {
                        latestDragEnd()
                    } else {
                        latestTap()
                    }
                }
                true
            }
            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                val wasDragging = touchState.dragging
                touchState.reset()
                if (wasDragging) {
                    latestDragEnd()
                }
                true
            }
            else -> false
        }
    }
}

private class CapsuleRawTouchState {
    var active = false
    var dragging = false
    var longPressTriggered = false
    var downRawX = 0f
    var downRawY = 0f

    fun reset() {
        active = false
        dragging = false
        longPressTriggered = false
        downRawX = 0f
        downRawY = 0f
    }
}

/**
 * 展开态专属表面：整个胶囊窗口里只有虚拟屏画面。
 *
 * 手势分区：
 * - 画布本体：点按 / 长按 / 滑动 → 注入虚拟屏（行为与改动前一致）；
 * - 右下角 1/4 圆弧手柄：唯一的 resize 触发区；
 * - 装裱留白边框：拖动移动窗口、长按复位（已无「展开/收起」两档，点按留白不再切换形态）。
 * 后两者都会在按下时立刻 consume，边框处理要求 requireUnconsumed，因此互不干扰。
 */
@Composable
private fun ExpandedStageSurface(
    snapshot: VirtualDisplaySnapshot,
    accent: Color,
    expansion: Float,
    onTapFrame: () -> Unit,
    onLongPressFrame: () -> Unit,
    onDragFrameStart: () -> Unit,
    onDragFrameTotal: (Float, Float) -> Unit,
    onDragFrameEnd: () -> Unit,
    onTapCanvas: (Float, Float, Boolean) -> Unit,
    onSwipeCanvas: (Float, Float, Float, Float, Int) -> Unit,
    onResizeStart: () -> Unit,
    onResize: (Float, Float) -> Unit,
    onResizeEnd: () -> Unit,
) {
    val surfaceStyle = rememberAgentOverlaySurfaceStyle()
    val stageShape = RoundedCornerShape(StageOuterCorner)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val progress = expansion.coerceIn(0f, 1f)
                val scale = 0.96f + 0.04f * progress
                scaleX = scale
                scaleY = scale
                alpha = progress
            }
            .shadow(
                elevation = surfaceStyle.capsuleShadowElevation,
                shape = stageShape,
                ambientColor = surfaceStyle.capsuleShadowColor,
                spotColor = surfaceStyle.capsuleShadowColor,
            )
            .clip(stageShape)
            .background(surfaceStyle.capsuleFill, stageShape)
            .then(
                surfaceStyle.capsuleSheenBrush?.let {
                    Modifier.background(it, stageShape)
                } ?: Modifier,
            )
            .border(surfaceStyle.capsuleBorderWidth, surfaceStyle.capsuleBorderBrush, stageShape)
            .stageFrameTouchHandler(
                onTap = onTapFrame,
                onLongPress = onLongPressFrame,
                onDragStart = onDragFrameStart,
                onDragTotal = onDragFrameTotal,
                onDragEnd = onDragFrameEnd,
            ),
    ) {
        if (snapshot.active) {
            VirtualDisplayStageCanvasFill(
                snapshot = snapshot,
                accent = accent,
                onTapCanvas = onTapCanvas,
                onSwipeCanvas = onSwipeCanvas,
                touchExclusionZone = CapsuleResizeHandleZone,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(StageExpandedFrameInset),
            )
            CapsuleResizeHandle(
                accent = accent,
                onResizeStart = onResizeStart,
                onResize = onResize,
                onResizeEnd = onResizeEnd,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(CapsuleResizeHandleMargin),
            )
        }
    }
}

/**
 * 右下角 1/4 圆弧缩放手柄（唯一触发 resize 的区域）。
 * 拖动按 delta 各自独立改变窗口宽高（不锁比例），松手后由宿主持久化。
 */
@Composable
private fun CapsuleResizeHandle(
    accent: Color,
    onResizeStart: () -> Unit,
    onResize: (Float, Float) -> Unit,
    onResizeEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var resizing by remember { mutableStateOf(false) }
    val highlight by animateFloatAsState(
        targetValue = if (resizing) 1f else 0f,
        animationSpec = tween(durationMillis = 160),
        label = "capsule_resize_handle",
    )
    val latestResizeStart by rememberUpdatedState(onResizeStart)
    val latestResize by rememberUpdatedState(onResize)
    val latestResizeEnd by rememberUpdatedState(onResizeEnd)
    val resizeRaw = remember { FloatArray(2) }

    Canvas(
        modifier = modifier
            .size(CapsuleResizeHandleSize)
            // 缩放增量用屏幕 raw 坐标：窗口宽高会跟手变化，窗内局部增量会被
            // 窗口自身缩放「吃掉」形成反馈回路，导致缩放抖动。与拖动同一套机制。
            .pointerInteropFilter { event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        resizeRaw[0] = event.rawX
                        resizeRaw[1] = event.rawY
                        resizing = true
                        latestResizeStart()
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - resizeRaw[0]
                        val dy = event.rawY - resizeRaw[1]
                        resizeRaw[0] = event.rawX
                        resizeRaw[1] = event.rawY
                        if (dx != 0f || dy != 0f) {
                            latestResize(dx, dy)
                        }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        resizing = false
                        latestResizeEnd()
                        true
                    }
                    else -> false
                }
            },
    ) {
        val radius = CapsuleResizeHandleRadius.toPx()
        drawArc(
            color = accent.copy(alpha = 0.38f + 0.5f * highlight),
            startAngle = 0f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(size.width - radius, size.height - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = (1.4f + 0.9f * highlight).dp.toPx(), cap = StrokeCap.Round),
        )
        // 内侧细弧：浅色画面（例如白色页面）上也能看清手柄位置。
        drawArc(
            color = accent.copy(alpha = 0.14f + 0.22f * highlight),
            startAngle = 0f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(size.width - radius * 0.58f, size.height - radius * 0.58f),
            size = Size(radius * 1.16f, radius * 1.16f),
            style = Stroke(width = 0.8.dp.toPx()),
        )
    }
}

/**
 * 展开态装裱留白上的窗口手势（移动窗口 / 点击收起 / 长按复位）。
 *
 * 用 pointerInteropFilter + MotionEvent.rawX/rawY（屏幕坐标）：窗口自身会跟手平移，
 * 窗内局部坐标的位移会被窗口自身移动「吃掉」形成反馈回路，表现为拖动抖动/乱跳；
 * raw 坐标方案与收起态胶囊一致（已验证丝滑）。按下先做区域判定：落在画布或缩放
 * 手柄内的按下返回 false 让子手势接管，只有装裱留白上的按下才由本处理器接管。
 */
private fun Modifier.stageFrameTouchHandler(
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDragStart: () -> Unit,
    onDragTotal: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
): Modifier = composed {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val frameView = LocalView.current
    val density = context.resources.displayMetrics.density
    // 拖动命中边框比视觉留白更宽：四周边框一大圈都能拖，减少误触画布。
    val frameInsetPx = StageFrameDragHitInset.value * density
    val handleZonePx = CapsuleResizeHandleZone.value * density
    val touchSlop = remember(context) { ViewConfiguration.get(context).scaledTouchSlop.toFloat() }
    val longPressTimeoutMs = remember { ViewConfiguration.getLongPressTimeout().toLong() }
    val handler = remember { Handler(Looper.getMainLooper()) }
    val touchState = remember { CapsuleRawTouchState() }

    val latestTap by rememberUpdatedState(onTap)
    val latestLongPress by rememberUpdatedState(onLongPress)
    val latestDragStart by rememberUpdatedState(onDragStart)
    val latestDragTotal by rememberUpdatedState(onDragTotal)
    val latestDragEnd by rememberUpdatedState(onDragEnd)

    val longPressRunnable = remember {
        Runnable {
            if (touchState.active && !touchState.dragging && !touchState.longPressTriggered) {
                touchState.longPressTriggered = true
                touchState.active = false
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                latestLongPress()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { handler.removeCallbacks(longPressRunnable) }
    }

    this.pointerInteropFilter { event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val w = frameView.width.toFloat()
                val h = frameView.height.toFloat()
                val x = event.x
                val y = event.y
                val inCanvas = x > frameInsetPx && x < w - frameInsetPx &&
                    y > frameInsetPx && y < h - frameInsetPx
                val inHandle = x > w - handleZonePx && y > h - handleZonePx
                if (inCanvas || inHandle) return@pointerInteropFilter false
                handler.removeCallbacks(longPressRunnable)
                touchState.active = true
                touchState.dragging = false
                touchState.longPressTriggered = false
                touchState.downRawX = event.rawX
                touchState.downRawY = event.rawY
                handler.postDelayed(longPressRunnable, longPressTimeoutMs)
                true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!touchState.active) return@pointerInteropFilter false
                if (touchState.longPressTriggered) return@pointerInteropFilter true
                val totalDx = event.rawX - touchState.downRawX
                val totalDy = event.rawY - touchState.downRawY
                if (!touchState.dragging && hypot(totalDx.toDouble(), totalDy.toDouble()) > touchSlop) {
                    handler.removeCallbacks(longPressRunnable)
                    touchState.dragging = true
                    latestDragStart()
                }
                if (touchState.dragging) {
                    latestDragTotal(totalDx, totalDy)
                }
                true
            }
            MotionEvent.ACTION_UP -> {
                val wasActive = touchState.active
                val didLongPress = touchState.longPressTriggered
                if (!wasActive && !didLongPress) return@pointerInteropFilter false
                handler.removeCallbacks(longPressRunnable)
                val wasDragging = touchState.dragging
                touchState.reset()
                if (!didLongPress) {
                    if (wasDragging) latestDragEnd() else latestTap()
                }
                true
            }
            MotionEvent.ACTION_CANCEL -> {
                val wasActive = touchState.active
                if (!wasActive) return@pointerInteropFilter false
                handler.removeCallbacks(longPressRunnable)
                val wasDragging = touchState.dragging
                touchState.reset()
                if (wasDragging) latestDragEnd()
                true
            }
            else -> false
        }
    }
}

private val StageOuterCorner = 28.dp
private val SmoothOutEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** 展开态画布与窗口边缘之间的装裱留白（也是收起手势的命中边框）。 */
private val StageExpandedFrameInset = 10.dp

/** 边框拖动命中范围：比视觉留白宽，四周一圈都可直接拖窗口，降低误触画布概率。 */
private val StageFrameDragHitInset = 26.dp

/** 右下角缩放手柄的方形触控区尺寸。 */
private val CapsuleResizeHandleSize = 32.dp

/** 1/4 圆弧手柄的半径。 */
private val CapsuleResizeHandleRadius = 14.dp

/** 手柄到窗口边缘的内边距。 */
private val CapsuleResizeHandleMargin = 2.dp

/**
 * 画布右下角让给手柄的方形死角。
 * 必须完整覆盖手柄足迹（手柄尺寸 + 内边距 + 装裱留白），保证手柄是唯一 resize 触发区。
 */
private val CapsuleResizeHandleZone = 34.dp

