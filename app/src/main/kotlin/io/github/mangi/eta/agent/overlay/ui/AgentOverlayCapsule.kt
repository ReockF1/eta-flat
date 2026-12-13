package io.github.mangi.eta.agent.overlay.ui

import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.overlay.AgentOverlayPhase
import io.github.mangi.eta.agent.overlay.AgentOverlayState
import io.github.mangi.eta.agent.overlay.OverlayDockEdge
import io.github.mangi.eta.agent.overlay.localizedText
import io.github.mangi.eta.agent.virtualdisplay.VirtualDisplaySnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlin.math.hypot

/**
 * 顶部状态胶囊：
 * - 收起态：只显示一句当前步骤（后台虚拟屏激活时右侧镶嵌 18×32.dp 实时微缩镜），点击展开；
 * - 展开态：只渲染虚拟屏画面本身，不含状态文字、阶段指示器、思考行、标题或任何按钮，
 *   右下角只有一个 1/4 圆弧手柄用于拖拽改尺寸；
 * - 位置固定在状态栏下方居中，不随 Agent 的点击位置移动，避免和目标控件重叠。
 *
 * 状态文字只在语义变化时以上滑淡入切换，流式正文不进入胶囊。
 */
@OptIn(ExperimentalFoundationApi::class)
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun AgentOverlayCapsule(
    state: AgentOverlayState,
    expanded: Boolean,
    yielded: Boolean,
    onToggleExpanded: () -> Unit,
    onCollapsedSettled: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onSupplementModeChange: (Boolean) -> Unit,
    onSupplement: (String) -> Unit,
    virtualDisplay: VirtualDisplaySnapshot = VirtualDisplaySnapshot.Inactive,
    onTakeOverVirtualDisplay: () -> Unit = {},
    onResumeVirtualDisplay: () -> Unit = {},
    onFullscreenVirtualDisplay: () -> Unit = {},
    onTapVirtualCanvas: (Float, Float, Boolean) -> Unit = { _, _, _ -> },
    onSwipeVirtualCanvas: (Float, Float, Float, Float, Int) -> Unit = { _, _, _, _, _ -> },
    dockEdge: OverlayDockEdge = OverlayDockEdge.NONE,
    expandUpward: Boolean = false,
    onDragStart: () -> Unit = {},
    onDragTotal: (Float, Float) -> Unit = { _, _ -> },
    onDragEnd: () -> Unit = {},
    onUndock: () -> Unit = {},
    onResetPosition: () -> Unit = {},
    onResizeStart: () -> Unit = {},
    onResize: (Float, Float) -> Unit = { _, _ -> },
    onResizeEnd: () -> Unit = {},
) {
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
    val accent by animateColorAsState(overlayPhaseAccent(state.phase), tween(240), label = "capsule_accent")
    val statusText = state.status.localizedText()
    val expandDescription = stringResource(R.string.overlay_capsule_toggle, statusText)
    // 展开进度只驱动绘制层的透明度与缩放，不参与测量。
    val expansion by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(durationMillis = 260, easing = SmoothOutEasing),
        label = "capsule_expansion",
        finishedListener = { value -> if (value == 0f) onCollapsedSettled() },
    )

    // 收起态宽度：虚拟屏激活时给右侧微缩镜留位；展开态宽度完全由宿主的固定绝对尺寸决定。
    val targetCapsuleWidth by animateDpAsState(
        targetValue = if (virtualDisplay.active) MicroLensCapsuleWidth else DefaultCapsuleWidth,
        animationSpec = tween(durationMillis = 260, easing = SmoothOutEasing),
        label = "capsule_width",
    )

    AnimatedVisibility(
        visible = visible && !virtualDisplay.materializingToMain,
        enter = slideInVertically(tween(durationMillis = 260, easing = SmoothOutEasing)) { -it } +
            fadeIn(tween(180)),
        exit = slideOutVertically(tween(durationMillis = 200, easing = FastOutSlowInEasing)) { -it } +
            fadeOut(tween(140)),
    ) {
        val surfaceStyle = rememberAgentOverlaySurfaceStyle()
        if (dockEdge != OverlayDockEdge.NONE && !expanded) {
            val dockShape = if (dockEdge == OverlayDockEdge.LEFT) {
                RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp)
            } else {
                RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp)
            }
            val align = if (dockEdge == OverlayDockEdge.LEFT) Alignment.CenterStart else Alignment.CenterEnd
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = align) {
                Column(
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
                            onTap = onUndock,
                            onLongPress = onResetPosition,
                            onDragStart = onDragStart,
                            onDragTotal = onDragTotal,
                            onDragEnd = onDragEnd,
                        )
                        .semantics { contentDescription = expandDescription },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    PhaseIndicator(phase = state.phase, accent = accent)
                    Spacer(Modifier.height(6.dp))
                    Icon(
                        imageVector = if (dockEdge == OverlayDockEdge.LEFT) {
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight
                        } else {
                            Icons.AutoMirrored.Rounded.KeyboardArrowLeft
                        },
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            return@AnimatedVisibility
        }

        // ── 展开态：只渲染虚拟屏画面（未激活时是极简空态） ─────────────────────
        // 窗口宽高由宿主按固定绝对尺寸（AGENT_OVERLAY_CAPSULE_EXPANDED_WIDTH_DP/HEIGHT_DP）撑开，
        // 这里不再渲染状态文字、阶段指示器、思考行、标题或任何按钮，画布铺满整个窗口。
        if (expanded) {
            ExpandedStageSurface(
                snapshot = virtualDisplay,
                accent = accent,
                expansion = expansion,
                onTapFrame = onToggleExpanded,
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
            return@AnimatedVisibility
        }

        // ── 收起态：保留原有窄条胶囊外观，点击展开 ─────────────────────────────
        val capsuleShape = RoundedCornerShape(CapsuleCorner)
        val anchorBottom = expandUpward
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = if (anchorBottom) Alignment.BottomCenter else Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .width(targetCapsuleWidth)
                    .graphicsLayer {
                        val shrink = 1f - 0.08f * clearance
                        scaleX = shrink
                        scaleY = shrink
                        translationY = (if (anchorBottom) 12.dp.toPx() else -12.dp.toPx()) * clearance
                        alpha = 1f - clearance
                        transformOrigin = TransformOrigin(0.5f, if (anchorBottom) 1f else 0f)
                    }
                    .shadow(
                        elevation = surfaceStyle.capsuleShadowElevation,
                        shape = capsuleShape,
                        ambientColor = surfaceStyle.capsuleShadowColor,
                        spotColor = surfaceStyle.capsuleShadowColor,
                    )
                    .clip(capsuleShape)
                    .background(surfaceStyle.capsuleFill, capsuleShape)
                    .then(
                        surfaceStyle.capsuleSheenBrush?.let {
                            Modifier.background(it, capsuleShape)
                        } ?: Modifier,
                    )
                    .border(surfaceStyle.capsuleBorderWidth, surfaceStyle.capsuleBorderBrush, capsuleShape),
            ) {
                val headerRow: @Composable () -> Unit = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .capsuleRawTouchHandler(
                                enabled = true,
                                onTap = onToggleExpanded,
                                onLongPress = onResetPosition,
                                onDragStart = onDragStart,
                                onDragTotal = onDragTotal,
                                onDragEnd = onDragEnd,
                            )
                            .semantics { contentDescription = expandDescription }
                            .padding(
                                start = 13.dp,
                                end = if (virtualDisplay.active) 10.dp else 16.dp,
                                top = 9.5.dp,
                                bottom = 9.5.dp,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PhaseIndicator(phase = state.phase, accent = accent)
                        Spacer(Modifier.width(9.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            AnimatedContent(
                                targetState = statusText,
                                transitionSpec = {
                                    (slideInVertically(tween(220)) { it / 2 } + fadeIn(tween(220))) togetherWith
                                        (slideOutVertically(tween(180)) { -it / 2 } + fadeOut(tween(160))) using
                                        SizeTransform(clip = true) { _, _ -> snap() }
                                },
                                label = "capsule_status",
                            ) { text ->
                                Text(
                                    text = text,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            ThoughtLine(thought = state.thought.takeIf { state.phase == AgentOverlayPhase.RUNNING }.orEmpty())
                        }
                        AnimatedVisibility(
                            visible = virtualDisplay.active,
                            enter = fadeIn(tween(180)),
                            exit = fadeOut(tween(120)),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.width(8.dp))
                                VirtualDisplayMicroLens(
                                    snapshot = virtualDisplay,
                                    accent = accent,
                                )
                            }
                        }
                    }
                }

                headerRow()
            }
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

/** 运行中是旋转的弧形光点，暂停为静止空心环，结束为实心点；只在运行时持有帧动画。 */
@Composable
private fun PhaseIndicator(phase: AgentOverlayPhase, accent: Color) {
    val size = 14.dp
    if (phase != AgentOverlayPhase.RUNNING) {
        Box(
            modifier = Modifier
                .size(size)
                .drawBehind {
                    val radius = this.size.minDimension / 2f
                    if (phase == AgentOverlayPhase.PAUSED) {
                        drawCircle(accent, radius * 0.78f, style = androidx.compose.ui.graphics.drawscope.Stroke(radius * 0.32f))
                    } else {
                        drawCircle(accent, radius * 0.6f)
                    }
                },
        )
        return
    }
    val transition = rememberInfiniteTransition(label = "capsule_indicator")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1100, easing = androidx.compose.animation.core.LinearEasing)),
        label = "capsule_indicator_rotation",
    )
    val breathe by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "capsule_indicator_breathe",
    )
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer { rotationZ = rotation }
            .drawBehind {
                val radius = this.size.minDimension / 2f
                val center = Offset(radius, radius)
                drawCircle(accent.copy(alpha = 0.18f), radius)
                drawArc(
                    brush = Brush.sweepGradient(listOf(Color.Transparent, accent), center),
                    startAngle = 0f,
                    sweepAngle = 300f,
                    useCenter = false,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(radius * 0.34f, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                )
                drawCircle(accent.copy(alpha = breathe), radius * 0.26f, center)
            },
    )
}

/**
 * 思考尾句：单行、从左侧裁掉旧内容，让最新的字始终可见。
 * 流式增量只改文字，不做逐字动画；行的出现与消失用高度不变的淡入淡出，避免胶囊上下跳动。
 */
@Composable
private fun ThoughtLine(thought: String) {
    val shown = thought.isNotBlank()
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(220), label = "thought_alpha")
    var lastThought by remember { mutableStateOf("") }
    if (shown) lastThought = thought
    Text(
        text = lastThought,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        maxLines = 1,
        // 起始端省略：保留尾部最新的推理，像滚动字幕一样向前推进。
        overflow = TextOverflow.StartEllipsis,
        modifier = Modifier
            .padding(top = 1.dp)
            .graphicsLayer { this.alpha = alpha },
    )
}

/**
 * 展开态专属表面：整个胶囊窗口里只有虚拟屏画面。
 *
 * 手势分区：
 * - 画布本体：点按 / 长按 / 滑动 → 注入虚拟屏（行为与改动前一致）；
 * - 右下角 1/4 圆弧手柄：唯一的 resize 触发区；
 * - 装裱留白边框：点击收起、拖动移动窗口、长按复位。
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
        } else {
            // 空态：纯色面 + 一条细窄高光条，不出现任何文字或按钮。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(surfaceStyle.stageFrameFill),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(46.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(accent.copy(alpha = 0.45f)),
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

    Canvas(
        modifier = modifier
            .size(CapsuleResizeHandleSize)
            .pointerInput(Unit) {
                awaitEachGesture {
                    // 按下立刻 consume：装裱边框手势用 requireUnconsumed = true，
                    // 因此手柄一旦按下，窗口拖动/收起就不会再接管这次手势。
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    resizing = true
                    latestResizeStart()
                    var lastPos = down.position
                    try {
                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change != null) {
                                val delta = change.position - lastPos
                                lastPos = change.position
                                if (delta.x != 0f || delta.y != 0f) {
                                    latestResize(delta.x, delta.y)
                                }
                                change.consume()
                            }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        resizing = false
                        latestResizeEnd()
                    }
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
 * 画布与缩放手柄都会在按下时立即 consume，这里用 `awaitFirstDown(requireUnconsumed = true)`，
 * 因此只有落在留白边框上的按下才会被接管，画布与手柄的手势行为完全不受影响。
 */
private fun Modifier.stageFrameTouchHandler(
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDragStart: () -> Unit,
    onDragTotal: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    // AwaitPointerEventScope 是 @RestrictsSuspension 的，不能在指针作用域里 launch，
    // 长按计时器挂在组合作用域的协程上，手势结束/取消时立刻 cancel。
    val timerScope = rememberCoroutineScope()
    val latestTap by rememberUpdatedState(onTap)
    val latestLongPress by rememberUpdatedState(onLongPress)
    val latestDragStart by rememberUpdatedState(onDragStart)
    val latestDragTotal by rememberUpdatedState(onDragTotal)
    val latestDragEnd by rememberUpdatedState(onDragEnd)

    this.pointerInput(Unit) {
        val touchSlopPx = viewConfiguration.touchSlop
        val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = true)
            down.consume()
            val startPos = down.position
            var lastPos = startPos
            var dragged = false
            var longPressed = false
            val longPressJob = timerScope.launch {
                delay(longPressTimeoutMs)
                longPressed = true
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                latestLongPress()
            }
            try {
                do {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change != null) {
                        lastPos = change.position
                        if (!dragged && !longPressed &&
                            hypot((lastPos.x - startPos.x).toDouble(), (lastPos.y - startPos.y).toDouble()) > touchSlopPx
                        ) {
                            longPressJob.cancel()
                            dragged = true
                            latestDragStart()
                        }
                        if (dragged) {
                            latestDragTotal(lastPos.x - startPos.x, lastPos.y - startPos.y)
                        }
                        change.consume()
                    }
                } while (event.changes.any { it.pressed })
            } finally {
                longPressJob.cancel()
            }
            when {
                longPressed -> Unit
                dragged -> latestDragEnd()
                else -> latestTap()
            }
        }
    }
}

private val CapsuleCorner = 22.dp
private val StageOuterCorner = 28.dp
private val SmoothOutEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** 展开态画布与窗口边缘之间的装裱留白（也是收起手势的命中边框）。 */
private val StageExpandedFrameInset = 10.dp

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

