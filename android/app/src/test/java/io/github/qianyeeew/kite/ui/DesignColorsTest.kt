package io.github.qianyeeew.kite.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 设计规格（docs/design/kite-concept/README.md）第 4 节的颜色。 */
class DesignColorsTest {
    @Test
    fun lightColorsMatchTheSpec() {
        val c = LightDesignColors
        val expected =
            mapOf(
                "page" to (c.page to 0xEAEDF2),
                "panel" to (c.panel to 0xFFFFFF),
                "panelBorder" to (c.panelBorder to 0xD3D8E0),
                "focusBorder" to (c.focusBorder to 0x2448D8),
                "divider" to (c.divider to 0xD3D8E0),
                "cardDivider" to (c.cardDivider to 0xE7EAEF),
                "text" to (c.text to 0x161B2E),
                "textSecondary" to (c.textSecondary to 0x565D72),
                "kite" to (c.kite to 0xFFC83D),
                "waitingText" to (c.waitingText to 0x8C5B00),
                "danger" to (c.danger to 0xB42A12),
                "dangerMark" to (c.dangerMark to 0xC8371D),
                "run" to (c.run to 0x2E5BFF),
                "link" to (c.link to 0x2448D8),
                "band" to (c.band to 0xDFE3EA),
                "tint" to (c.tint to 0xF4F6F9),
                "userBubble" to (c.userBubble to 0xDCE4F8),
                "stepMuted" to (c.stepMuted to 0x767E92),
                "diffAdded" to (c.diffAdded to 0xE3F3E7),
                "diffRemoved" to (c.diffRemoved to 0xFCE8E3),
            )
        expected.forEach { (name, pair) -> assertEquals(name, Color(0xFF000000 or pair.second.toLong()), pair.first) }
    }

    @Test
    fun darkColorsMatchTheSpec() {
        val c = DarkDesignColors
        val expected =
            mapOf(
                "page" to (c.page to 0x0E1119),
                "panel" to (c.panel to 0x1B2030),
                "divider" to (c.divider to 0x2A3143),
                "cardDivider" to (c.cardDivider to 0x262C3D),
                "text" to (c.text to 0xE9ECF3),
                "textSecondary" to (c.textSecondary to 0xA3AABB),
                "kite" to (c.kite to 0xFFC83D),
                "waitingText" to (c.waitingText to 0xFFD873),
                "danger" to (c.danger to 0xFF876B),
                "run" to (c.run to 0x7D9BFF),
                "link" to (c.link to 0x8FA8FF),
                "band" to (c.band to 0x1B2030),
            )
        expected.forEach { (name, pair) -> assertEquals(name, Color(0xFF000000 or pair.second.toLong()), pair.first) }
    }

    /** 鸢黄在深色下也不变，票据上的字两种明暗都是墨色。 */
    @Test
    fun kiteYellowAndItsInkAreTheSameInBothThemes() {
        assertEquals(LightDesignColors.kite, DarkDesignColors.kite)
        assertEquals(LightDesignColors.onKite, DarkDesignColors.onKite)
        assertEquals(LightDesignColors.onKiteSecondary, DarkDesignColors.onKiteSecondary)
    }

    /** 文字在它会出现的每一种底色上都要达到 4.5:1。新加的灰色文字不能比墨二更浅。 */
    @Test
    fun textIsReadableOnEveryBackgroundInBothThemes() {
        for ((theme, c) in listOf("light" to LightDesignColors, "dark" to DarkDesignColors)) {
            val backgrounds =
                mapOf(
                    "page" to c.page,
                    "panel" to c.panel,
                    "fill" to c.fill,
                    "codeBackground" to c.codeBackground,
                    "band" to c.band,
                    "tint" to c.tint,
                    "userBubble" to c.userBubble,
                    "diffAdded" to c.diffAdded,
                    "diffRemoved" to c.diffRemoved,
                )
            val texts =
                mapOf(
                    "text" to c.text,
                    "textSecondary" to c.textSecondary,
                    "waitingText" to c.waitingText,
                    "danger" to c.danger,
                    "link" to c.link,
                    "codeString" to c.codeString,
                )
            for ((fgName, fg) in texts) {
                for ((bgName, bg) in backgrounds) {
                    val ratio = contrast(fg, bg)
                    assertTrue("$theme: $fgName on $bgName is $ratio", ratio >= 4.5)
                }
            }
            // 主按钮：墨色底上的字
            assertTrue("$theme: primary button", contrast(c.panel, c.text) >= 4.5)
            // 黄色票据：字和次要字都在 6:1 以上（设计规格第 4 节）
            assertTrue("$theme: ink on kite", contrast(c.onKite, c.kite) >= 6.0)
            assertTrue("$theme: secondary ink on kite", contrast(c.onKiteSecondary, c.kite) >= 6.0)
        }
    }

    /**
     * 不带文字的信号（蓝点、失败的那根尾巴、上下文外圈、风筝的墨色描边）至少 3:1。
     * 鸢黄本身在纸上看不清，所以纸上的风筝一定带墨色描边，这里检查的是描边。
     * 尾巴里思考、读取那几根（stepMuted）只是装饰，旁边总有「14 步，改了 2 个文件」，不要求 3:1。
     */
    @Test
    fun signalsAreVisibleOnPageAndPanel() {
        for ((theme, c) in listOf("light" to LightDesignColors, "dark" to DarkDesignColors)) {
            for ((bgName, bg) in mapOf("page" to c.page, "panel" to c.panel)) {
                assertTrue("$theme: run on $bgName", contrast(c.run, bg) >= 3.0)
                assertTrue("$theme: dangerMark on $bgName", contrast(c.dangerMark, bg) >= 3.0)
                assertTrue("$theme: ringProgress on $bgName", contrast(c.ringProgress, bg) >= 3.0)
                assertTrue("$theme: kite outline on $bgName", contrast(c.text, bg) >= 3.0)
            }
        }
    }

    /** 色带要和纸分得开，但比文字弱得多：它只是分段。 */
    @Test
    fun bandIsDistinctFromPage() {
        for ((theme, c) in listOf("light" to LightDesignColors, "dark" to DarkDesignColors)) {
            assertTrue("$theme: band differs from page", c.band != c.page)
            assertTrue("$theme: band is quiet", contrast(c.band, c.page) < 1.5)
        }
    }

    /**
     * 功能区靠明暗台阶分开（不加新的彩色）：白卡要从纸上浮起来，描边比纸深一档，
     * 卡里的细线比描边浅、但和白卡分得开。这些台阶太小，首页各段又会糊成一片。
     */
    @Test
    fun cardsStandOutFromThePage() {
        for ((theme, c) in listOf("light" to LightDesignColors, "dark" to DarkDesignColors)) {
            assertTrue("$theme: panel on page", contrast(c.panel, c.page) >= 1.12)
            assertTrue("$theme: card border on page", contrast(c.panelBorder, c.page) >= 1.2)
            assertTrue("$theme: card divider on panel", contrast(c.cardDivider, c.panel) >= 1.05)
            val divider = contrast(c.cardDivider, c.panel)
            assertTrue("$theme: card divider is quieter than the border", divider < contrast(c.panelBorder, c.panel))
        }
    }

    /** Material 组件也只用设计里的颜色：主按钮是主文字色，待处理不用错误色。 */
    @Test
    fun materialSchemeIsDerivedFromDesignColors() {
        for ((dark, c) in listOf(false to LightDesignColors, true to DarkDesignColors)) {
            val scheme = colorSchemeOf(c, dark)
            assertEquals(c.page, scheme.background)
            assertEquals(c.page, scheme.surface)
            assertEquals(c.text, scheme.onSurface)
            assertEquals(c.textSecondary, scheme.onSurfaceVariant)
            assertEquals(c.text, scheme.primary)
            assertEquals(c.panel, scheme.onPrimary)
            assertEquals(c.panel, scheme.surfaceContainerLowest)
            assertEquals(c.danger, scheme.error)
            assertEquals(c.divider, scheme.outlineVariant)
            val designed =
                listOf(
                    c.page,
                    c.panel,
                    c.panelBorder,
                    c.focusBorder,
                    c.fill,
                    c.codeBackground,
                    c.divider,
                    c.text,
                    c.textSecondary,
                    c.danger,
                    c.diffRemoved,
                    c.imagePlaceholder,
                    Color.Transparent,
                )
            val used =
                listOf(
                    scheme.primary,
                    scheme.primaryContainer,
                    scheme.onPrimaryContainer,
                    scheme.secondary,
                    scheme.secondaryContainer,
                    scheme.tertiary,
                    scheme.tertiaryContainer,
                    scheme.background,
                    scheme.surface,
                    scheme.surfaceVariant,
                    scheme.surfaceTint,
                    scheme.outline,
                    scheme.outlineVariant,
                    scheme.surfaceContainerLowest,
                    scheme.surfaceContainerLow,
                    scheme.surfaceContainer,
                    scheme.surfaceContainerHigh,
                    scheme.surfaceContainerHighest,
                    scheme.errorContainer,
                )
            used.forEach { assertTrue("dark=$dark: $it is not a design color", it in designed) }
        }
    }

    private fun contrast(
        a: Color,
        b: Color,
    ): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }
}
