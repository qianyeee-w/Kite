package io.github.qianyeeew.kite

import org.junit.Assert.assertEquals
import org.junit.Test

/** 启动页退场时风筝的终点（`kiteFlight`）：缩到记号的宽度，风筝的中心落在记号的中心。 */
class SplashExitTest {
    private fun landing(
        flight: KiteFlight,
        iconLeft: Float,
        iconTop: Float,
        iconSize: Float,
        viewportAcross: Float,
    ): Pair<Float, Float> {
        // 风筝中心相对图标中心的偏移按缩放比例变小，再加上位移
        val unit = iconSize / viewportAcross
        val x = iconLeft + iconSize / 2 + (61.95f - 54f) * unit * flight.scale + flight.translationX
        val y = iconTop + iconSize / 2 + (46f - 54f) * unit * flight.scale + flight.translationY
        return x to y
    }

    @Test
    fun systemSplashIconLandsOnTheMark() {
        // 安卓 12 起：图标视图 192dp（密度 3 时 576px）横跨 72 单位
        val flight = kiteFlight(252f, 1_080f, 576f, 72f, targetX = 84f, targetY = 222f, markWidth = 48f)
        assertEquals(48f / (27.96f * 8f), flight.scale, 1e-4f)
        val (x, y) = landing(flight, 252f, 1_080f, 576f, 72f)
        assertEquals(84f, x, 1e-3f)
        assertEquals(222f, y, 1e-3f)
    }

    @Test
    fun librarySplashIconLandsOnTheMark() {
        // 安卓 8–11：图标视图 288dp 横跨整块 108 单位
        val flight = kiteFlight(153f, 834f, 864f, 108f, targetX = 84f, targetY = 222f, markWidth = 48f)
        assertEquals(48f / (27.96f * 8f), flight.scale, 1e-4f)
        val (x, y) = landing(flight, 153f, 834f, 864f, 108f)
        assertEquals(84f, x, 1e-3f)
        assertEquals(222f, y, 1e-3f)
    }
}
