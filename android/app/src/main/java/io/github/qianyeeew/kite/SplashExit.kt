package io.github.qianyeeew.kite

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.os.Build
import android.view.View
import android.view.animation.PathInterpolator
import androidx.core.splashscreen.SplashScreenViewProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.PI
import kotlin.math.sin

/** 风筝飞到顶栏时的终点：缩放和位移（以图标中心为轴）。 */
internal data class KiteFlight(
    val scale: Float,
    val translationX: Float,
    val translationY: Float,
)

/**
 * 算风筝从启动页正中飞到 ([targetX], [targetY]) 并缩成 [markWidth] 宽要怎么缩放、移动。
 *
 * 图标是 108 单位见方的画布（`splash_kite.xml`），风筝的中心在 (61.95, 46)、宽 27.96 单位。
 * 图标视图的宽 [iconSize] 横跨 [viewportAcross] 个单位：安卓 12 起系统把画布放大，视图只是中间 72 单位的圆
 * （画布 288dp、圆 192dp）；8–11 上 core-splashscreen 的视图就是整块 108 单位的画布。
 */
internal fun kiteFlight(
    iconLeft: Float,
    iconTop: Float,
    iconSize: Float,
    viewportAcross: Float,
    targetX: Float,
    targetY: Float,
    markWidth: Float,
): KiteFlight {
    val unit = iconSize / viewportAcross
    val scale = markWidth / (KITE_WIDTH * unit)
    val kiteX = iconLeft + iconSize / 2 + (KITE_CENTER_X - VIEWPORT / 2) * unit * scale
    val kiteY = iconTop + iconSize / 2 + (KITE_CENTER_Y - VIEWPORT / 2) * unit * scale
    return KiteFlight(scale, targetX - kiteX, targetY - kiteY)
}

/**
 * 启动页退场（设计规格「启动页」，画板 `SplashFlow`），300ms：底色淡去，风筝缩小、偏一下，飞到左上角，
 * 落在顶栏「全部电脑」前面的记号上再淡掉。系统关掉动画时直接去掉。线跟着风筝一起缩小，不单独收起。
 */
internal fun playSplashExit(provider: SplashScreenViewProvider) {
    val splash = provider.view
    val icon = provider.iconView
    if (!ValueAnimator.areAnimatorsEnabled() || icon.width == 0) {
        provider.remove()
        return
    }
    val density = splash.resources.displayMetrics.density
    val statusBar =
        ViewCompat
            .getRootWindowInsets(splash)
            ?.getInsets(WindowInsetsCompat.Type.statusBars())
            ?.top ?: 0
    val flight =
        kiteFlight(
            iconLeft = offsetIn(icon, splash, horizontal = true),
            iconTop = offsetIn(icon, splash, horizontal = false),
            iconSize = icon.width.toFloat(),
            viewportAcross = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) SYSTEM_VIEWPORT_ACROSS else VIEWPORT,
            targetX = MARK_CENTER_X_DP * density,
            targetY = statusBar + MARK_CENTER_Y_DP * density,
            markWidth = MARK_WIDTH_DP * density,
        )
    val background = splash.background?.mutate()
    ValueAnimator.ofFloat(0f, 1f).apply {
        duration = EXIT_MILLIS
        interpolator = PathInterpolator(0.3f, 0f, 0.2f, 1f)
        addUpdateListener { animator ->
            val f = animator.animatedValue as Float
            if (background != null) background.alpha = ((1 - f) * OPAQUE).toInt() else splash.alpha = 1 - f
            val scale = 1 + (flight.scale - 1) * f
            icon.scaleX = scale
            icon.scaleY = scale
            icon.translationX = flight.translationX * f
            icon.translationY = flight.translationY * f
            // 飞的路上被风带着偏一下，落下时摆正
            icon.rotation = TILT_DEGREES * sin(PI * f).toFloat()
            // 最后一段淡掉，交给顶栏上真的记号
            icon.alpha = if (f < FADE_FROM) 1f else (1 - f) / (1 - FADE_FROM)
        }
        addListener(
            object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = provider.remove()
            },
        )
        start()
    }
}

/** [child] 左上角在 [root] 里的位置。 */
private fun offsetIn(
    child: View,
    root: View,
    horizontal: Boolean,
): Float {
    val c = IntArray(2).also(child::getLocationInWindow)
    val r = IntArray(2).also(root::getLocationInWindow)
    return (if (horizontal) c[0] - r[0] else c[1] - r[1]).toFloat()
}

private const val VIEWPORT = 108f
private const val SYSTEM_VIEWPORT_ACROSS = 72f
private const val KITE_CENTER_X = 61.95f
private const val KITE_CENTER_Y = 46f
private const val KITE_WIDTH = 27.96f

// 顶栏「全部电脑」前面的记号（HomeTopBar）：左边 12 + 8 的边距、记号宽 16；状态栏下面先空 8，再是 52 高的一行，记号竖着居中
private const val MARK_CENTER_X_DP = 28f
private const val MARK_CENTER_Y_DP = 34f
private const val MARK_WIDTH_DP = 16f
private const val EXIT_MILLIS = 300L
private const val TILT_DEGREES = -12f
private const val FADE_FROM = 0.7f
private const val OPAQUE = 255
