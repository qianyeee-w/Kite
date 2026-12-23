package io.github.qianyeeew.kite.ui

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qianyeeew.kite.ui.common.RoundedPressIndication

/**
 * 设计规格（docs/design/kite-concept/README.md）第 4 节的颜色。
 *
 * 两种信号色，各管一件事：鸢黄只表示「轮到你」（票据底色、风筝记号），风蓝只表示「正在跑」（尾巴末端的点、流式输出的光标）。
 * 朱色只用于失败、危险写法的划线和移除，其余是墨、灰、白。深色只换底和字，鸢黄不变。
 * Material 组件用的 [ColorScheme] 也从这里推出，见 [colorSchemeOf]。
 */
@Immutable
data class DesignColors(
    /** 纸：所有页面的背景。 */
    val page: Color,
    /** 白／面：输入框、改动卡片、浮层、配对图案的底。 */
    val panel: Color,
    /** 上述面板的 1dp 描边（和分隔线同色）。 */
    val panelBorder: Color,
    /** 焦点框（链接蓝）。 */
    val focusBorder: Color,
    /** 浅色胶囊：项目名、切换按钮的底、行内代码、空闲的发送键、次要按钮。 */
    val fill: Color,
    /** 代码块、改动对比、命令输出的底。 */
    val codeBackground: Color,
    /** 细线：同一段里的行之间（直接铺在纸上的列表）。 */
    val divider: Color,
    /** 白卡里行与行之间的细线，比 [divider] 浅一档（白底上不用那么深就看得见）。 */
    val cardDivider: Color,
    /** 墨：正文、标题、主按钮的底色、尾巴里改文件的那几根。 */
    val text: Color,
    /** 墨二：说明、时间、图标。在纸上对比度约 5.6:1，新加的灰色文字不要比它浅。 */
    val textSecondary: Color,
    /** 鸢黄：只用于轮到你（票据底色、风筝记号）。上面的字一律用 [onKite]、[onKiteSecondary]，不放白字。 */
    val kite: Color,
    /** 黄字：纸上的「等你决定」「还差一步」这类等你处理的提示文字。 */
    val waitingText: Color,
    /** 首页一叠票据下面露出的那一条（后面还有几件）。 */
    val kiteStack: Color,
    /** 朱：失败、移除、危险写法的说明文字。 */
    val danger: Color,
    /** 朱（图形）：危险写法的划线、尾巴里失败的那一根。 */
    val dangerMark: Color,
    /** 风蓝：正在跑。 */
    val run: Color,
    /** 链接蓝：文字链接、「＋」这类文字按钮。 */
    val link: Color,
    /** 色带：一页里换一段时的 8dp 通栏。 */
    val band: Color,
    /** 换底色：一块里的一部分（新任务卡片里「放进项目」那部分、首页白卡里的项目组标题、输入框顶部正在跑的那一步）。 */
    val tint: Color,
    /** 浅蓝灰：你发的消息、引用。 */
    val userBubble: Color,
    /** 尾巴里思考、读取、搜索那几根的颜色。 */
    val stepMuted: Color,
    /** 运行中标记的浅色部分、一轮结尾那条居中的线、尾巴的基线。 */
    val spinnerTrack: Color,
    /** 发送键外圈的轨道。 */
    val ringTrack: Color,
    /** 发送键外圈的进度。 */
    val ringProgress: Color,
    /** 改动卡片、改动对比里「+12」和行首的 `+`。 */
    val addedText: Color,
    /** 改动对比里新增行的整行底色。 */
    val diffAdded: Color,
    /** 改动对比里删除行的整行底色。 */
    val diffRemoved: Color,
    /** 代码高亮里唯一的额外颜色。 */
    val codeString: Color,
    /** 附件缩略图加载前。 */
    val imagePlaceholder: Color,
) {
    /** 输入框展开、单子升起时盖在后面页面上的一层。 */
    val scrim: Color get() = page.copy(alpha = 0.7f)

    /** 浮层的阴影颜色：主文字的 10%。 */
    val shadow: Color get() = text.copy(alpha = 0.1f)

    /** 浮在内容上的输入框的阴影：浅色是墨色的 16%；深色的墨是浅色，换成黑色，描边另外负责轮廓。 */
    val floatShadow: Color get() = if (page.luminance() < 0.5f) Color.Black.copy(alpha = 0.5f) else text.copy(alpha = 0.16f)

    /** 黄色票据上的字和实心风筝：墨色，两种明暗都一样（黄色不变）。 */
    val onKite: Color get() = KiteInk

    /** 黄色票据上的次要字。 */
    val onKiteSecondary: Color get() = KiteInkSecondary

    /** 黄色票据上的朱色：危险写法的划线、提示图标和改动预览里的减号（图形和白底上的字，两种明暗都一样）。 */
    val onKiteDanger: Color get() = KiteDanger

    /** 黄色票据上改动预览（白底）里的加号。 */
    val onKiteAdded: Color get() = KiteAdded
}

private val KiteInk = Color(0xFF161B2E)
private val KiteInkSecondary = Color(0xFF4D4111)
private val KiteDanger = Color(0xFFB42A12)
private val KiteAdded = Color(0xFF1F6B3B)

internal val LightDesignColors =
    DesignColors(
        page = Color(0xFFEAEDF2),
        panel = Color(0xFFFFFFFF),
        panelBorder = Color(0xFFD3D8E0),
        focusBorder = Color(0xFF2448D8),
        fill = Color(0xFFDFE4EB),
        codeBackground = Color(0xFFE4E8EE),
        divider = Color(0xFFD3D8E0),
        cardDivider = Color(0xFFE7EAEF),
        text = Color(0xFF161B2E),
        textSecondary = Color(0xFF565D72),
        kite = Color(0xFFFFC83D),
        waitingText = Color(0xFF8C5B00),
        kiteStack = Color(0xFFFFD866),
        danger = Color(0xFFB42A12),
        dangerMark = Color(0xFFC8371D),
        run = Color(0xFF2E5BFF),
        link = Color(0xFF2448D8),
        band = Color(0xFFDFE3EA),
        tint = Color(0xFFF4F6F9),
        userBubble = Color(0xFFDCE4F8),
        stepMuted = Color(0xFF767E92),
        spinnerTrack = Color(0xFFC5CCD7),
        ringTrack = Color(0xFFDFE4EB),
        ringProgress = Color(0xFF565D72),
        addedText = Color(0xFF1F6B3B),
        diffAdded = Color(0xFFE3F3E7),
        diffRemoved = Color(0xFFFCE8E3),
        codeString = Color(0xFF46607A),
        imagePlaceholder = Color(0xFFDFE4EB),
    )

/** 深色按设计规格第 4 节；表里没有的几项（胶囊、色带、改动对比等）按同样的关系补，真机看过后再调。 */
internal val DarkDesignColors =
    DesignColors(
        page = Color(0xFF0E1119),
        panel = Color(0xFF1B2030),
        panelBorder = Color(0xFF2A3143),
        focusBorder = Color(0xFF8FA8FF),
        fill = Color(0xFF2A3145),
        codeBackground = Color(0xFF141823),
        divider = Color(0xFF2A3143),
        cardDivider = Color(0xFF262C3D),
        text = Color(0xFFE9ECF3),
        textSecondary = Color(0xFFA3AABB),
        kite = Color(0xFFFFC83D),
        waitingText = Color(0xFFFFD873),
        kiteStack = Color(0xFF8A6E2A),
        danger = Color(0xFFFF876B),
        dangerMark = Color(0xFFFF876B),
        run = Color(0xFF7D9BFF),
        link = Color(0xFF8FA8FF),
        band = Color(0xFF1B2030),
        tint = Color(0xFF161A27),
        userBubble = Color(0xFF24305A),
        stepMuted = Color(0xFF6E768C),
        spinnerTrack = Color(0xFF343C52),
        ringTrack = Color(0xFF2A3143),
        ringProgress = Color(0xFFA3AABB),
        addedText = Color(0xFF7FD49A),
        diffAdded = Color(0xFF1B3224),
        diffRemoved = Color(0xFF3A2320),
        codeString = Color(0xFF9DB4CC),
        imagePlaceholder = Color(0xFF2A3145),
    )

val LocalDesignColors = staticCompositionLocalOf { LightDesignColors }

/** 新界面的颜色，在 Composable 里用 `DesignTheme.colors.xxx` 取。 */
object DesignTheme {
    val colors: DesignColors
        @Composable get() = LocalDesignColors.current
}

/**
 * Material 组件按设计颜色上色。没有对应设计色的槽位一律落在黑、灰、白上，不引入新的颜色。
 * 主按钮（primary）是主文字色，容器类是浅填充，面板类（surfaceContainerLowest）是白。
 */
internal fun colorSchemeOf(
    c: DesignColors,
    dark: Boolean,
): ColorScheme {
    val onDanger = if (dark) Color(0xFF690005) else Color.White
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = c.text,
        onPrimary = c.panel,
        primaryContainer = c.fill,
        onPrimaryContainer = c.text,
        inversePrimary = c.textSecondary,
        secondary = c.textSecondary,
        onSecondary = c.panel,
        secondaryContainer = c.fill,
        onSecondaryContainer = c.text,
        tertiary = c.textSecondary,
        onTertiary = c.panel,
        tertiaryContainer = c.fill,
        onTertiaryContainer = c.text,
        background = c.page,
        onBackground = c.text,
        surface = c.page,
        onSurface = c.text,
        surfaceVariant = c.fill,
        onSurfaceVariant = c.textSecondary,
        surfaceTint = Color.Transparent,
        inverseSurface = c.text,
        inverseOnSurface = c.page,
        error = c.danger,
        onError = onDanger,
        errorContainer = c.diffRemoved,
        onErrorContainer = c.danger,
        outline = c.textSecondary,
        outlineVariant = c.divider,
        scrim = c.text,
        surfaceBright = c.panel,
        surfaceDim = c.fill,
        surfaceContainerLowest = c.panel,
        surfaceContainerLow = c.codeBackground,
        surfaceContainer = c.fill,
        surfaceContainerHigh = c.fill,
        surfaceContainerHighest = c.imagePlaceholder,
    )
}

/** 跟随系统明暗；不增加可切换主题功能。 */
@Composable
fun KiteTheme(
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (dark) DarkDesignColors else LightDesignColors
    CompositionLocalProvider(LocalDesignColors provides colors) {
        MaterialTheme(
            colorScheme = colorSchemeOf(colors, dark),
            typography = InterfaceTypography,
            shapes =
                Shapes(
                    extraSmall = RoundedCornerShape(5.dp),
                    small = RoundedCornerShape(12.dp),
                    medium = RoundedCornerShape(14.dp),
                    large = RoundedCornerShape(18.dp),
                    extraLarge = RoundedCornerShape(22.dp),
                ),
        ) {
            // 点击反馈：圆角浅色底块，不用水波纹（见 ui/common/PressFeedback.kt）
            CompositionLocalProvider(
                LocalIndication provides RoundedPressIndication(colors.text.copy(alpha = PRESS_ALPHA)),
                content = content,
            )
        }
    }
}

/** 按下底块的浓度：主文字色的 7%。 */
private const val PRESS_ALPHA = 0.07f

private fun style(
    font: FontFamily,
    size: TextUnit,
    height: TextUnit,
    weight: FontWeight = FontWeight.Normal,
) = TextStyle(fontFamily = font, fontSize = size, lineHeight = height, fontWeight = weight, letterSpacing = 0.sp)

/**
 * 设计规格（docs/design/kite-concept/README.md）第 5 节的字号表落到 Material 的槽位上：
 *
 * | 槽位 | 用途 |
 * |---|---|
 * | headlineLarge 26/34 700 | 页面标题（配对、已拒绝连接） |
 * | headlineSmall 18/26 700 | 提问里的问题 |
 * | titleLarge 17/24 600 | 电脑名 |
 * | titleMedium 15/21 500 | 列表行标题（未读另加粗到 700） |
 * | titleSmall 16/22 600 | 顶栏标题、单子的标题 |
 * | bodyLarge 15/26 400 | 回复正文 |
 * | bodyMedium 15/24 400 | 你发的消息、输入框里的字 |
 * | bodySmall 13/19 400 | 说明、状态 |
 * | labelLarge 13/18 400 | 胶囊按钮（主按钮另加粗到 600） |
 * | labelMedium 12.5/18 400 | 列表第二行、时间、项目胶囊 |
 * | labelSmall 12/16 400 | 角标 |
 *
 * 分段小标题（13/20 600）见 [io.github.qianyeeew.kite.ui.common.SectionHeader]。
 * 其余 display、headline 只为 Material 组件的默认值保留。等宽的几种见 [CodeTextStyles]。
 */
internal val InterfaceTypography: Typography =
    InterfaceFontFamily.let { f ->
        Typography(
            displayLarge = style(f, 32.sp, 40.sp),
            displayMedium = style(f, 28.sp, 36.sp),
            displaySmall = style(f, 24.sp, 32.sp),
            headlineLarge = style(f, 26.sp, 34.sp, FontWeight.Bold),
            headlineMedium = style(f, 20.sp, 28.sp, FontWeight.Bold),
            headlineSmall = style(f, 18.sp, 26.sp, FontWeight.Bold),
            titleLarge = style(f, 17.sp, 24.sp, FontWeight.SemiBold),
            titleMedium = style(f, 15.sp, 21.sp, FontWeight.Medium),
            titleSmall = style(f, 16.sp, 22.sp, FontWeight.SemiBold),
            bodyLarge = style(f, 15.sp, 26.sp),
            bodyMedium = style(f, 15.sp, 24.sp),
            bodySmall = style(f, 13.sp, 19.sp),
            labelLarge = style(f, 13.sp, 18.sp),
            labelMedium = style(f, 12.5.sp, 18.sp),
            labelSmall = style(f, 12.sp, 16.sp),
        )
    }

/**
 * 输入框里的字和占位文字（bodyMedium 15/24）。行高多出来的空白默认按字体的 ascent:descent 分，大半放在字的上面；
 * 普通 Text 会把首行上方和末行下方裁掉，看不出来，输入框不裁，字就偏下。中文来自系统字体，各家手机的比例还不一样。
 * 这里把空白上下平分、不裁，输入的字和占位文字都在行里居中，打字时也不跳。
 */
val Typography.input: TextStyle
    get() = bodyMedium.copy(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))

/** 设计规格第 5 节里的等宽字号（Atkinson Hyperlegible Mono）。代码的关键字、审批里的危险写法用 [FontWeight.SemiBold]。 */
object CodeTextStyles {
    /** 代码块。 */
    val block = style(CodeFontFamily, 12.5.sp, 20.sp)

    /** 改动对比、命令输出。 */
    val diff = style(CodeFontFamily, 12.sp, 20.sp)

    /** 行内代码。 */
    val inline = style(CodeFontFamily, 13.sp, 20.sp)

    /** 列表和步骤行里的命令、文件名。 */
    val command = style(CodeFontFamily, 12.5.sp, 18.sp)

    /** 审批票据里的命令或文件：放大，方便核对。 */
    val approval = style(CodeFontFamily, 15.sp, 23.sp)
}
