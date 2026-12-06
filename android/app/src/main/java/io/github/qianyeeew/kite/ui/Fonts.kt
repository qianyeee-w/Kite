package io.github.qianyeeew.kite.ui

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import io.github.qianyeeew.kite.R

/**
 * 界面和正文：Atkinson Hyperlegible Next（设计规格 docs/design/kite-concept/README.md 第 5 节）。
 * 它只有拉丁字母、数字和常用符号，中文由系统字体回退（思源黑体／Noto Sans CJK、MiSans 等），不打包中文字体。
 *
 * 用的是从可变字体切出来的固定字重（来源见 android/font-sources.md）：系统按 Typeface 记录的字重挑回退的中文字体，
 * 可变字体设了 `wght` 也只记着 400，中文标题会比英文细一档。
 *
 * 字族是进程级的单例：Compose 的字体解析器和 `ResourcesCompat` 都按资源缓存已加载的 Typeface。
 * 不要在 Composable 里新建字族或用 `Font.Builder` 读字体文件——以前打包中文字库时这样做，每次创建界面都重新加载，
 * 真机测试进程因此内存不足。
 */
val InterfaceFontFamily =
    FontFamily(
        Font(R.font.atkinson_next_regular, FontWeight.Normal),
        Font(R.font.atkinson_next_medium, FontWeight.Medium),
        Font(R.font.atkinson_next_semibold, FontWeight.SemiBold),
        Font(R.font.atkinson_next_bold, FontWeight.Bold),
    )

/** 命令、路径、代码：Atkinson Hyperlegible Mono，400 和 600（审批里的危险写法、代码关键字）。 */
val CodeFontFamily =
    FontFamily(
        Font(R.font.atkinson_mono_regular, FontWeight.Normal),
        Font(R.font.atkinson_mono_semibold, FontWeight.SemiBold),
    )
