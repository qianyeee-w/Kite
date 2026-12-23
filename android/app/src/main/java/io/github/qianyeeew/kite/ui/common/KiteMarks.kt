package io.github.qianyeeew.kite.ui.common

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qianyeeew.kite.ui.DesignColors
import io.github.qianyeeew.kite.ui.DesignTheme

// ---------------------------------------------------------------------------
// 「放线」的记号和分隔（docs/design/kite-concept/README.md 第 6 节和「分隔」）。
// 风筝 = 轮到你；尾巴 + 蓝点 = 正在跑；没有记号 = 结束了。
// ---------------------------------------------------------------------------

/** 风筝的形状，在 16 × 20 的格子里：上短下长的菱形。 */
private val KITE_POINTS = listOf(Offset(8f, 1f), Offset(15f, 7f), Offset(8f, 19f), Offset(1f, 7f))

/**
 * 风筝记号（轮到你）。纸上是鸢黄填充加墨色描边（单靠黄色在浅底上看不清）；
 * 放在黄色票据上时传 [onTicket]，换成实心墨色。[height] 是看上去的高度，宽是高的 0.8 倍。
 */
@Composable
fun KiteMark(
    modifier: Modifier = Modifier,
    height: Dp = 14.dp,
    onTicket: Boolean = false,
) {
    val colors = DesignTheme.colors
    Canvas(modifier.size(width = height * 0.8f, height = height).clearAndSetSemantics {}) {
        val scale = size.height / 20f
        val path =
            Path().apply {
                KITE_POINTS.forEachIndexed { i, p ->
                    if (i == 0) moveTo(p.x * scale, p.y * scale) else lineTo(p.x * scale, p.y * scale)
                }
                close()
            }
        if (onTicket) {
            drawPath(path, colors.onKite, style = Fill)
        } else {
            drawPath(path, colors.kite, style = Fill)
            drawPath(path, colors.text, style = Stroke(width = 1.3f * scale, join = StrokeJoin.Round))
        }
    }
}

/** 系统设置里关掉了动画（「移除动画」或动画时长缩放为 0）。这时蓝点不呼吸、启动页不放动画。 */
@Composable
fun rememberReducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** 正在跑：7dp 的风蓝圆点，带一圈 1.6 秒的呼吸光晕；系统关掉动画时不动。 */
@Composable
fun RunDot(modifier: Modifier = Modifier) {
    val color = DesignTheme.colors.run
    val still = rememberReducedMotion()
    if (still) {
        Canvas(modifier.size(RUN_DOT_SIZE).clearAndSetSemantics {}) { drawCircle(color) }
        return
    }
    val phase by rememberInfiniteTransition(label = "run-dot").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1600, easing = LinearEasing)),
        label = "run-dot-phase",
    )
    // 光晕画在点的外面，不占布局
    Canvas(modifier.size(RUN_DOT_SIZE).clearAndSetSemantics {}) {
        val r = size.minDimension / 2
        val grow = (phase / HALO_PEAK).coerceAtMost(1f)
        val alpha = if (phase < HALO_PEAK) HALO_ALPHA * (1f - grow) else 0f
        drawCircle(color.copy(alpha = alpha), radius = r + HALO_SPREAD.toPx() * grow)
        drawCircle(color, radius = r)
    }
}

private val RUN_DOT_SIZE = 7.dp
private val HALO_SPREAD = 7.dp
private const val HALO_PEAK = 0.7f
private const val HALO_ALPHA = 0.45f

/** 尾巴里一步的样子。高度和颜色只看步骤的种类，见 [tailBarHeight]、[tailBarColor]。 */
enum class TailKind {
    /** 思考。 */
    THINK,

    /** 读取、搜索、打开。 */
    LOOK,

    /** 运行命令、调用其他工具。 */
    RUN,

    /** 修改、写入。 */
    CHANGE,

    /** 失败（不论哪一种）。 */
    FAILED,
}

/** 尾巴末端：还在跑是蓝点，在等你是小风筝，结束了什么都没有。 */
enum class TailEnd { RUNNING, WAITING, NONE }

/** 设计规格第 6 节「尾巴（横）」的高度表。 */
fun tailBarHeight(kind: TailKind): Dp =
    when (kind) {
        TailKind.THINK -> 3.dp
        TailKind.LOOK -> 5.dp
        TailKind.RUN -> 10.dp
        TailKind.CHANGE -> 16.dp
        TailKind.FAILED -> 10.dp
    }

/** 设计规格第 6 节「尾巴（横）」的颜色表：改文件的最重，失败用朱色。 */
fun tailBarColor(
    kind: TailKind,
    colors: DesignColors,
): Color =
    when (kind) {
        TailKind.THINK, TailKind.LOOK -> colors.stepMuted
        TailKind.RUN -> colors.textSecondary
        TailKind.CHANGE -> colors.text
        TailKind.FAILED -> colors.dangerMark
    }

/** 尾巴最多画多少步：只画最近的。 */
const val TAIL_MAX_STEPS = 20

/**
 * 横着的尾巴：每一步一根 3dp 宽的竖线，间隔 2dp，底部对齐在一条 1dp 的基线上，最多画最近的 [TAIL_MAX_STEPS] 步。
 * 末端按 [end] 画蓝点或小风筝。尾巴只是示意，旁边总有文字说明（「14 步，改了 2 个文件」），所以不朗读。
 */
@Composable
fun Tail(
    steps: List<TailKind>,
    modifier: Modifier = Modifier,
    end: TailEnd = TailEnd.NONE,
) {
    val colors = DesignTheme.colors
    val shown = steps.takeLast(TAIL_MAX_STEPS)
    Row(
        modifier
            .testTag(TAIL_TAG)
            .clearAndSetSemantics {}
            .height(17.dp)
            .drawBehind {
                val y = size.height - 0.5.dp.toPx()
                drawLine(colors.spinnerTrack, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            }.padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        shown.forEach { kind ->
            Box(
                Modifier
                    .padding(bottom = 1.dp)
                    .size(width = 3.dp, height = tailBarHeight(kind))
                    .background(tailBarColor(kind, colors), RoundedCornerShape(topStart = 1.dp, topEnd = 1.dp)),
            )
        }
        when (end) {
            TailEnd.RUNNING -> RunDot(Modifier.padding(start = 1.dp).offset(y = 3.dp))
            TailEnd.WAITING -> KiteMark(Modifier.padding(start = 1.dp).offset(y = 2.dp), height = 12.dp)
            TailEnd.NONE -> Unit
        }
    }
}

/**
 * 分段标题（等你、正在做、最近结果）：17/24 粗体墨色，是首页各段的路标；后面跟这一段有几件（[count]，墨二）。
 * 朗读时是标题。分段本身靠白卡和纸色空隙（[cardSegment]），不靠标题。
 */
@Composable
fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    count: Int? = null,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text,
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge.copy(lineHeight = 24.sp),
            fontWeight = FontWeight.Bold,
            color = DesignTheme.colors.text,
        )
        if (count != null && count > 0) {
            Text(
                count.toString(),
                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
                fontWeight = FontWeight.SemiBold,
                color = DesignTheme.colors.textSecondary,
                modifier = Modifier.testTag(SECTION_COUNT_TAG),
            )
        }
    }
}

/** 一张白卡在 LazyColumn 里拆成几项时，这一项在卡里的位置。 */
enum class CardEdge {
    /** 只有这一项，四角都圆。 */
    SINGLE,

    /** 第一项：上面两个角圆。 */
    TOP,

    /** 中间：没有圆角，只画左右两边的描边。 */
    MIDDLE,

    /** 最后一项：下面两个角圆。 */
    BOTTOM,
    ;

    companion object {
        /** 一张卡里第 [index] 项（共 [count] 项）的位置。 */
        fun of(
            index: Int,
            count: Int,
        ): CardEdge =
            when {
                count <= 1 -> SINGLE
                index == 0 -> TOP
                index == count - 1 -> BOTTOM
                else -> MIDDLE
            }
    }
}

/**
 * 首页的白卡（设计规格「分隔」）：白底、1dp 描边、18dp 圆角。一张卡的几行是 LazyColumn 里的几项，
 * 每一项按 [edge] 画自己那一段的底色和描边，拼起来是一张完整的卡，接缝处不画线。卡里行与行之间的细线由行自己画。
 */
fun Modifier.cardSegment(
    edge: CardEdge,
    fill: Color,
    border: Color,
    radius: Dp = CARD_RADIUS,
): Modifier {
    val shape =
        when (edge) {
            CardEdge.SINGLE -> RoundedCornerShape(radius)
            CardEdge.TOP -> RoundedCornerShape(topStart = radius, topEnd = radius)
            CardEdge.MIDDLE -> RectangleShape
            CardEdge.BOTTOM -> RoundedCornerShape(bottomStart = radius, bottomEnd = radius)
        }
    return clip(shape).background(fill).drawWithContent {
        drawContent()
        val w = 1.dp.toPx()
        val h = w / 2
        val r = radius.toPx()
        val right = size.width - h
        val bottom = size.height - h
        val stroke = Stroke(width = w)
        when (edge) {
            CardEdge.SINGLE ->
                drawRoundRect(
                    border,
                    topLeft = Offset(h, h),
                    size = Size(size.width - w, size.height - w),
                    cornerRadius = CornerRadius(r - h),
                    style = stroke,
                )
            CardEdge.TOP -> {
                val path =
                    Path().apply {
                        moveTo(h, size.height)
                        lineTo(h, r)
                        arcTo(Rect(h, h, 2 * r - h, 2 * r - h), 180f, 90f, false)
                        lineTo(size.width - r, h)
                        arcTo(Rect(size.width - 2 * r + h, h, right, 2 * r - h), 270f, 90f, false)
                        lineTo(right, size.height)
                    }
                drawPath(path, border, style = stroke)
            }
            CardEdge.MIDDLE -> {
                drawLine(border, Offset(h, 0f), Offset(h, size.height), strokeWidth = w)
                drawLine(border, Offset(right, 0f), Offset(right, size.height), strokeWidth = w)
            }
            CardEdge.BOTTOM -> {
                val path =
                    Path().apply {
                        moveTo(h, 0f)
                        lineTo(h, size.height - r)
                        arcTo(Rect(h, size.height - 2 * r + h, 2 * r - h, bottom), 180f, -90f, false)
                        lineTo(size.width - r, bottom)
                        arcTo(Rect(size.width - 2 * r + h, size.height - 2 * r + h, right, bottom), 90f, -90f, false)
                        lineTo(right, 0f)
                    }
                drawPath(path, border, style = stroke)
            }
        }
    }
}

/** 白卡的圆角。 */
val CARD_RADIUS = 18.dp

/** 白卡里行与行之间的细线：画在行的顶上（卡里第一行不画）。 */
fun Modifier.cardRowDivider(
    show: Boolean,
    color: Color,
): Modifier =
    if (!show) {
        this
    } else {
        drawBehind { drawLine(color, Offset(0f, 0.5.dp.toPx()), Offset(size.width, 0.5.dp.toPx()), strokeWidth = 1.dp.toPx()) }
    }

/**
 * 色带：一页里换一段（首页「正在做」和「最近结果」之间等）。8dp 通栏，上下各留 [spacing]。
 * 页面左右有边距时，用 [bleed] 把色带伸到屏幕边上。
 */
@Composable
fun SectionBand(
    modifier: Modifier = Modifier,
    spacing: Dp = 20.dp,
    bleed: Dp = 0.dp,
) {
    Box(
        modifier
            .padding(vertical = spacing)
            .layoutBleed(bleed)
            .height(8.dp)
            .background(DesignTheme.colors.band)
            .testTag(SECTION_BAND_TAG)
            .clearAndSetSemantics {},
    )
}

/** 让子项左右各伸出 [bleed]，用来把色带铺满屏幕宽。 */
private fun Modifier.layoutBleed(bleed: Dp): Modifier =
    if (bleed == 0.dp) {
        fillMaxWidth()
    } else {
        layout { measurable, constraints ->
            val extra = (bleed * 2).roundToPx()
            val width = constraints.maxWidth + extra
            val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
            layout(constraints.maxWidth, placeable.height) { placeable.place(-bleed.roundToPx(), 0) }
        }
    }

/** 项目胶囊：24dp 高，浅色底，12.5 号 600。黄色票据上不放胶囊，项目写在 agent 后面。 */
@Composable
fun ProjectChip(
    name: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .height(24.dp)
            .background(DesignTheme.colors.fill, RoundedCornerShape(12.dp))
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = DesignTheme.colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 票据右上角的「1 / 2」：墨底黄字，只在一件以上时显示（调用方判断）。
 * [description] 是朗读的文字，例如「第 1 件，共 2 件」。
 */
@Composable
fun CounterPill(
    text: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    val colors = DesignTheme.colors
    Box(
        modifier
            .height(24.dp)
            .background(colors.onKite, RoundedCornerShape(12.dp))
            .padding(horizontal = 9.dp)
            .clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = colors.kite, maxLines = 1)
    }
}

/**
 * 居中的线：细线中间写一句话。用在会话里一轮的结尾（「这一轮用了 3 分 12 秒」），线下面就是下一轮。
 * 话太长时折行，两边的线至少留一小段。
 */
@Composable
fun CenteredLine(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = DesignTheme.colors.textSecondary,
) {
    val colors = DesignTheme.colors
    Row(
        modifier.fillMaxWidth().testTag(CENTERED_LINE_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Spacer(Modifier.weight(1f).height(1.dp).background(colors.spinnerTrack))
        Text(
            text,
            Modifier.widthIn(max = 280.dp),
            style = MaterialTheme.typography.labelMedium,
            color = color,
            textAlign = TextAlign.Center,
            maxLines = 3,
        )
        Spacer(Modifier.weight(1f).height(1.dp).background(colors.spinnerTrack))
    }
}

/** 只有一段文字时的 [CenteredLine]。 */
@Composable
fun CenteredLine(
    text: String,
    modifier: Modifier = Modifier,
) = CenteredLine(AnnotatedString(text), modifier)

/** 换底色：一块里的一部分（新任务卡片里「放进项目」那部分）。 */
@Composable
fun Modifier.tinted(): Modifier = background(DesignTheme.colors.tint)

const val TAIL_TAG = "tail"
const val SECTION_BAND_TAG = "section-band"

/** 分段标题后面的数量。 */
const val SECTION_COUNT_TAG = "section-count"
const val CENTERED_LINE_TAG = "centered-line"
