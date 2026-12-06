package io.github.qianyeeew.kite.ui.common

import androidx.compose.ui.unit.dp
import io.github.qianyeeew.kite.ui.DarkDesignColors
import io.github.qianyeeew.kite.ui.LightDesignColors
import io.github.qianyeeew.kite.ui.chat.Step
import io.github.qianyeeew.kite.ui.chat.StepAction
import io.github.qianyeeew.kite.ui.chat.StepStatus
import io.github.qianyeeew.kite.ui.chat.tailKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 尾巴（设计规格 docs/design/kite-concept/README.md 第 6 节）。 */
class TailTest {
    @Test
    fun barHeightsFollowTheSpec() {
        assertEquals(3.dp, tailBarHeight(TailKind.THINK))
        assertEquals(5.dp, tailBarHeight(TailKind.LOOK))
        assertEquals(10.dp, tailBarHeight(TailKind.RUN))
        assertEquals(16.dp, tailBarHeight(TailKind.CHANGE))
        assertEquals(10.dp, tailBarHeight(TailKind.FAILED))
    }

    @Test
    fun barColorsFollowTheSpec() {
        for (c in listOf(LightDesignColors, DarkDesignColors)) {
            assertEquals(c.stepMuted, tailBarColor(TailKind.THINK, c))
            assertEquals(c.stepMuted, tailBarColor(TailKind.LOOK, c))
            assertEquals(c.textSecondary, tailBarColor(TailKind.RUN, c))
            assertEquals(c.text, tailBarColor(TailKind.CHANGE, c))
            assertEquals(c.dangerMark, tailBarColor(TailKind.FAILED, c))
        }
    }

    /** 尾巴里只有风蓝（末端的点）和朱色（失败）两种信号，绝不出现鸢黄：黄色只表示轮到你。 */
    @Test
    fun tailNeverUsesKiteYellow() {
        for (c in listOf(LightDesignColors, DarkDesignColors)) {
            TailKind.entries.forEach { assertTrue(tailBarColor(it, c) != c.kite) }
        }
    }

    @Test
    fun stepsMapToTheirKind() {
        fun step(
            action: StepAction,
            status: StepStatus = StepStatus.DONE,
        ) = Step(key = "k", action = action, target = null, status = status)

        assertEquals(TailKind.THINK, step(StepAction.THINK).tailKind())
        listOf(StepAction.READ, StepAction.SEARCH, StepAction.OPEN, StepAction.WEB_SEARCH).forEach {
            assertEquals(it.name, TailKind.LOOK, step(it).tailKind())
        }
        listOf(StepAction.RUN, StepAction.CALL).forEach { assertEquals(it.name, TailKind.RUN, step(it).tailKind()) }
        listOf(StepAction.EDIT, StepAction.WRITE).forEach { assertEquals(it.name, TailKind.CHANGE, step(it).tailKind()) }
        // 还在跑的按种类画
        assertEquals(TailKind.RUN, step(StepAction.RUN, StepStatus.RUNNING).tailKind())
    }

    /** 失败的一律是朱色那一根；被拒绝的不是失败，照种类画。 */
    @Test
    fun failedStepsAreFailedButRejectedOnesAreNot() {
        StepAction.entries.forEach {
            assertEquals(it.name, TailKind.FAILED, Step("k", it, null, StepStatus.FAILED).tailKind())
        }
        assertEquals(TailKind.CHANGE, Step("k", StepAction.EDIT, null, StepStatus.REJECTED).tailKind())
    }

    @Test
    fun onlyTheLatestStepsAreDrawn() {
        assertEquals(20, TAIL_MAX_STEPS)
    }
}
