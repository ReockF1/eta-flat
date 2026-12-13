package io.github.mangi.eta.ui.components

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment

/**
 * 全应用统一过渡节奏。
 *
 * 目的是让所有界面切换用同一套时长/曲线，避免各页面各写一套 tween 导致快慢不一。
 * 时长刻意偏短（160–280ms）：连续操作（连续开关面板、快速切换会话）时不会排队卡顿。
 * 需要“跟手”的尺寸变化一律用 [springSpec]，需要“干净利落”的显隐用 [tweenFast] 系列。
 */
internal object EtaMotion {
    /** 轻微反馈（图标切换、小徽标） */
    const val FAST = 160
    /** 常规面板展开/收起 */
    const val BASE = 220
    /** 整页/整块内容切换 */
    const val SLOW = 280

    val Curve = FastOutSlowInEasing

    // 泛型规格：fadeIn/fadeOut 与 animateFloatAsState 推导为 Float，
    // expandVertically/shrinkVertically 推导为 IntSize，slideIn/Out 与 animateItem
    // 的 placementSpec 推导为 IntOffset。固定 Float 返回类型无法传入尺寸类过渡。
    fun <T> tweenFast(): FiniteAnimationSpec<T> = tween(durationMillis = FAST, easing = Curve)
    fun <T> tweenBase(): FiniteAnimationSpec<T> = tween(durationMillis = BASE, easing = Curve)
    fun <T> tweenSlow(): FiniteAnimationSpec<T> = tween(durationMillis = SLOW, easing = Curve)

    /** 跟手的尺寸过渡：略带回弹，但不抖。 */
    fun <T> springSpec(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.88f, stiffness = 420f)

    /** 面板向上/下展开。 */
    fun expandDown(): EnterTransition =
        expandVertically(tweenBase(), expandFrom = Alignment.Top) + fadeIn(tweenFast())

    /** 面板向上/下收起。 */
    fun shrinkUp(): ExitTransition =
        shrinkVertically(tweenFast(), shrinkTowards = Alignment.Top) + fadeOut(tweenFast())

    /** 从下方滑入的输入面板/底部弹层。 */
    fun slideInFromBottom(): EnterTransition =
        slideInVertically(tweenBase()) { height -> height / 6 } + fadeIn(tweenFast())

    /** 向下方滑出的输入面板/底部弹层。 */
    fun slideOutToBottom(): ExitTransition =
        slideOutVertically(tweenFast()) { height -> height / 6 } + fadeOut(tweenFast())

    /** 通用淡入。 */
    fun fadeEnter(): EnterTransition = fadeIn(tweenBase())

    /** 通用淡出。 */
    fun fadeExit(): ExitTransition = fadeOut(tweenFast())
}
