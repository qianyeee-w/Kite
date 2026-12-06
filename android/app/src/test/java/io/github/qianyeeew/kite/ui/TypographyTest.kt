package io.github.qianyeeew.kite.ui

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Test

/** 字号表（设计规格 docs/design/kite-concept/README.md 第 5 节）。 */
class TypographyTest {
    private fun assertStyle(
        name: String,
        style: TextStyle,
        size: Float,
        height: Float,
        weight: FontWeight,
    ) {
        assertEquals("$name size", size.sp, style.fontSize)
        assertEquals("$name line height", height.sp, style.lineHeight)
        assertEquals("$name weight", weight, style.fontWeight)
    }

    @Test
    fun interfaceStylesMatchTheSpec() {
        val t = InterfaceTypography
        assertStyle("page title", t.headlineLarge, 26f, 34f, FontWeight.Bold)
        assertStyle("question", t.headlineSmall, 18f, 26f, FontWeight.Bold)
        assertStyle("computer name", t.titleLarge, 17f, 24f, FontWeight.SemiBold)
        assertStyle("list title", t.titleMedium, 15f, 21f, FontWeight.Medium)
        assertStyle("top bar title", t.titleSmall, 16f, 22f, FontWeight.SemiBold)
        assertStyle("reply", t.bodyLarge, 15f, 26f, FontWeight.Normal)
        assertStyle("explanation", t.bodySmall, 13f, 19f, FontWeight.Normal)
        assertStyle("second line", t.labelMedium, 12.5f, 18f, FontWeight.Normal)
        listOf(t.headlineLarge, t.titleMedium, t.bodyLarge, t.labelMedium).forEach {
            assertEquals(InterfaceFontFamily, it.fontFamily)
        }
    }

    @Test
    fun approvalCommandIsLargeMono() {
        assertStyle("approval", CodeTextStyles.approval, 15f, 23f, FontWeight.Normal)
        assertEquals(CodeFontFamily, CodeTextStyles.approval.fontFamily)
    }
}
