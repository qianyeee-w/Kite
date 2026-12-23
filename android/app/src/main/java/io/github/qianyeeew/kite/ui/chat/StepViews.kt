package io.github.qianyeeew.kite.ui.chat

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.OutputOmission
import io.github.qianyeeew.kite.ui.CodeTextStyles
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.common.StatusMark
import io.github.qianyeeew.kite.ui.common.StatusMarker
import io.github.qianyeeew.kite.ui.common.Tail
import io.github.qianyeeew.kite.ui.common.TailEnd
import io.github.qianyeeew.kite.ui.common.TailKind
import kotlinx.coroutines.delay

/**
 * 一段连续的思考和工具调用（设计规格 docs/design/kite-concept/README.md 第 6 节）：默认折成一行，
 * 左边是横着的尾巴，右边「14 步，改了 2 个文件」；点了在原地展开成竖着的尾巴，每一步是线上的一个节点，
 * 再点某一步展开它的详情（改动、输出的最后 4 行）。
 */
@Composable
fun StepsView(
    block: ChatBlock.Steps,
    modifier: Modifier = Modifier,
) {
    val colors = DesignTheme.colors
    var open by rememberSaveable(block.key) { mutableStateOf(false) }
    val summary =
        if (block.changedFiles > 0) {
            stringResource(R.string.chat_steps_files, block.steps.size, block.changedFiles)
        } else {
            stringResource(R.string.chat_steps, block.steps.size)
        }
    Column(modifier.fillMaxWidth().animateContentSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                // 过程折成一条浅色的可点的条，和回复正文分开：一眼看出「这里能展开」
                .clip(RoundedCornerShape(14.dp))
                .background(colors.fill)
                .clickable(
                    onClickLabel = stringResource(if (open) R.string.chat_steps_collapse else R.string.chat_steps_expand),
                    role = Role.Button,
                ) { open = !open }
                .padding(start = 14.dp, end = 12.dp)
                .testTag("steps-summary"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!open) Tail(block.steps.map { it.tailKind() })
            Text(
                summary,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (open) FontWeight.SemiBold else FontWeight.Normal,
                color = colors.text,
                modifier = Modifier.weight(1f),
            )
            if (open) {
                Text(
                    stringResource(R.string.chat_steps_fold),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
            Icon(
                painterResource(R.drawable.ic_dsh_chevron_down),
                contentDescription = null,
                modifier = Modifier.size(16.dp).rotate(if (open) 180f else 0f),
                tint = colors.textSecondary,
            )
        }
        if (open) {
            // 竖着的尾巴：一条 2dp 的线穿过每一步的节点
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .drawBehind {
                        val x = NODE_COLUMN.toPx() / 2
                        drawLine(colors.spinnerTrack, Offset(x, 14.dp.toPx()), Offset(x, size.height), strokeWidth = 2.dp.toPx())
                    }.testTag("steps-list"),
            ) {
                block.steps.forEach { step -> StepItem(step) }
            }
        }
    }
}

@Composable
private fun StepItem(step: Step) {
    var open by rememberSaveable(step.key) { mutableStateOf(false) }
    val hasDetail = step.thinking != null || step.tool != null
    Column(Modifier.fillMaxWidth()) {
        StepRow(step, onClick = if (hasDetail) ({ open = !open }) else null)
        if (open) {
            Box(Modifier.fillMaxWidth().padding(start = NODE_COLUMN + 10.dp, bottom = 10.dp)) { StepDetail(step) }
        }
    }
}

/** 竖着的尾巴上的节点所占的宽度。 */
private val NODE_COLUMN = 20.dp

/**
 * 步骤行：线上的节点、两个字的动作（灰色）、对象（等宽，一行）、结果（灰色小字，能确定时才有）。
 * 节点：读取／搜索是灰色实心圆，思考是空心小圆，运行是圆环，修改／写入是墨色方块，失败是朱色圆环；还在跑的是蓝点。
 */
@Composable
private fun StepRow(
    step: Step,
    onClick: (() -> Unit)?,
) {
    val colors = DesignTheme.colors
    val action = stringResource(actionLabel(step.action))
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .let { if (onClick != null) it.clickable(role = Role.Button, onClick = onClick) else it }
            .testTag("step-row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.width(NODE_COLUMN), contentAlignment = Alignment.Center) {
            if (step.status == StepStatus.RUNNING) StatusMarker(StatusMark.RUNNING) else StepNode(step.tailKind())
        }
        Text(
            action,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            maxLines = 1,
            modifier = Modifier.width(30.dp),
        )
        Text(
            step.target.orEmpty(),
            style = CodeTextStyles.command.copy(fontSize = 13.sp),
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        StepResultText(step)
    }
}

/** 竖着的尾巴上的一个节点，外面一圈纸色，把线断开。 */
@Composable
private fun StepNode(kind: TailKind) {
    val colors = DesignTheme.colors
    Canvas(Modifier.size(NODE_COLUMN)) {
        val gap = 4.dp.toPx()

        fun ring(
            diameter: Dp,
            width: Dp,
            color: Color,
        ) {
            val r = diameter.toPx() / 2
            drawCircle(colors.page, radius = r + width.toPx() + gap)
            drawCircle(color, radius = r + width.toPx() / 2, style = Stroke(width.toPx()))
        }
        when (kind) {
            TailKind.THINK -> ring(6.dp, 1.5.dp, colors.stepMuted)
            TailKind.LOOK -> {
                drawCircle(colors.page, radius = 3.dp.toPx() + gap)
                drawCircle(colors.stepMuted, radius = 3.dp.toPx())
            }
            TailKind.RUN -> ring(8.dp, 2.dp, colors.textSecondary)
            TailKind.FAILED -> ring(8.dp, 2.dp, colors.dangerMark)
            TailKind.CHANGE -> {
                val side = 10.dp.toPx()
                drawCircle(colors.page, radius = side / 2 + gap)
                drawRoundRect(
                    colors.text,
                    topLeft = Offset(center.x - side / 2, center.y - side / 2),
                    size = Size(side, side),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                )
            }
        }
    }
}

@Composable
private fun StepResultText(step: Step) {
    val colors = DesignTheme.colors
    when (step.status) {
        StepStatus.FAILED ->
            Text(
                stringResource(R.string.chat_step_failed),
                style = MaterialTheme.typography.labelSmall,
                color = colors.danger,
            )
        StepStatus.REJECTED ->
            Text(
                stringResource(R.string.chat_step_rejected),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
            )
        else ->
            when (val result = step.result) {
                is StepResult.Lines ->
                    Text(
                        stringResource(R.string.chat_step_lines, result.count),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                    )
                is StepResult.Changed ->
                    Text(
                        when {
                            result.removed == 0 -> stringResource(R.string.chat_step_added, result.added)
                            result.added == 0 -> stringResource(R.string.chat_step_removed, result.removed)
                            else -> stringResource(R.string.chat_step_changed, result.added, result.removed)
                        },
                        style = CodeTextStyles.diff,
                        color = colors.textSecondary,
                    )
                null -> Unit
            }
    }
}

private fun actionLabel(action: StepAction): Int =
    when (action) {
        StepAction.RUN -> R.string.chat_step_run
        StepAction.READ -> R.string.chat_step_read
        StepAction.WRITE -> R.string.chat_step_write
        StepAction.EDIT -> R.string.chat_step_edit
        StepAction.SEARCH -> R.string.chat_step_search
        StepAction.OPEN -> R.string.chat_step_open
        StepAction.WEB_SEARCH -> R.string.chat_step_web
        StepAction.THINK -> R.string.chat_step_think
        StepAction.CALL -> R.string.chat_step_call
    }

/** 运行中的那一行文字：「运行 ./gradlew test」。 */
@Composable
internal fun stepText(step: Step): String = listOfNotNull(stringResource(actionLabel(step.action)), step.target).joinToString(" ")

@Composable
private fun StepDetail(step: Step) {
    val colors = DesignTheme.colors
    val tool = step.tool
    when {
        step.thinking != null ->
            SelectionContainer {
                Text(step.thinking, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
        tool == null -> Unit
        step.action == StepAction.EDIT && tool.stringInput("old_string") != null && tool.stringInput("new_string") != null -> {
            val old = tool.stringInput("old_string").orEmpty()
            val new = tool.stringInput("new_string").orEmpty()
            DiffBlock(lineDiff(old, new), clipped = isClipped(tool, old) || isClipped(tool, new))
        }
        step.action == StepAction.RUN && tool.output != null ->
            OutputBlock(tool.output, tool.omitted, clipped = tool.omitted == null && isClipped(tool, tool.output), saved = tool.outputSaved)
        else ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (tool.input.isNotEmpty()) CodeSection(stringResource(R.string.chat_tool_input), prettyJson(tool.input))
                tool.output?.takeIf { it.isNotEmpty() }?.let { CodeSection(stringResource(R.string.chat_tool_output), it) }
                if (tool.outputSaved) {
                    Text(
                        stringResource(R.string.chat_output_saved),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                    )
                }
                if (tool.truncated) {
                    Text(
                        stringResource(R.string.chat_tool_truncated),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                    )
                }
            }
    }
}

/**
 * 改动对比：每行最左边一列是符号，新增行 `+` 加新增行底色，删除行 `−` 加删除行底色、文字用次要文字色，
 * 上下文行没有符号、文字用次要文字色。不只靠颜色区分。
 */
@Composable
internal fun DiffBlock(
    lines: List<DiffLine>,
    clipped: Boolean,
) {
    val colors = DesignTheme.colors
    val added = stringResource(R.string.chat_diff_added)
    val removed = stringResource(R.string.chat_diff_removed)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.codeBackground)
            .testTag("diff-block"),
    ) {
        val width = maxWidth
        Column(
            Modifier
                .horizontalScroll(rememberScrollState())
                .widthIn(min = width)
                .width(IntrinsicSize.Max)
                .padding(vertical = 8.dp),
        ) {
            lines.forEach { line ->
                val (symbol, background, color, label) =
                    when (line.kind) {
                        DiffKind.ADDED -> DiffStyle("+", colors.diffAdded, colors.text, added)
                        DiffKind.REMOVED -> DiffStyle("−", colors.diffRemoved, colors.textSecondary, removed)
                        DiffKind.CONTEXT -> DiffStyle("", null, colors.textSecondary, null)
                    }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .let { if (background != null) it.background(background) else it }
                        .padding(horizontal = 12.dp)
                        .semantics(mergeDescendants = true) { if (label != null) contentDescription = "$label ${line.text}" },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(symbol, style = CodeTextStyles.diff, color = color, modifier = Modifier.width(8.dp))
                    Text(line.text, style = CodeTextStyles.diff, color = color, softWrap = false)
                }
            }
            if (clipped) {
                Text(
                    stringResource(R.string.chat_tool_truncated),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/** 改动对比里一行的样式：符号、整行底色（上下文行没有）、文字颜色、读屏时念出的说明。 */
private data class DiffStyle(
    val symbol: String,
    val background: Color?,
    val color: Color,
    val label: String?,
)

/**
 * 命令输出：顶部一行写「输出的最后 N 行」，右边「全部 M 行」；默认只显示最后 4 行，因为结果通常在末尾。
 * 插件去掉了中间时（落地方案 B6，[omitted]），M 是原来的总行数，展开后在开头和末尾之间写「中间省略了 K 行」。
 * 旧插件只保留开头，被截断时（[clipped]）注明「只拿到了前面一部分」。
 */
@Composable
internal fun OutputBlock(
    output: String,
    omitted: OutputOmission?,
    clipped: Boolean,
    /** DSH 自己截断过（完整输出存在电脑上）：原来有多少行不知道，只说拿到了多少行。 */
    saved: Boolean = false,
) {
    val colors = DesignTheme.colors
    var all by rememberSaveable(output) { mutableStateOf(false) }
    val parts = commandOutput(output, omitted)
    val last = parts.tail.takeLast(OUTPUT_TAIL_LINES)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.codeBackground)
            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
            .testTag("output-block"),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
            val partial = parts.total > last.size && !all
            Text(
                if (partial) stringResource(R.string.chat_output_last, last.size) else stringResource(R.string.chat_output),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
                modifier = Modifier.weight(1f),
            )
            if (partial) {
                Text(
                    if (saved) {
                        stringResource(
                            R.string.chat_output_got,
                            parts.total,
                        )
                    } else {
                        stringResource(R.string.chat_output_all, parts.total)
                    },
                    style = MaterialTheme.typography.labelSmall.copy(textDecoration = TextDecoration.Underline),
                    color = colors.text,
                    modifier =
                        Modifier
                            .heightIn(min = 48.dp)
                            .clickable(role = Role.Button) { all = true }
                            .padding(vertical = 16.dp)
                            .testTag("output-all"),
                )
            }
        }
        if (saved) {
            Text(
                stringResource(R.string.chat_output_saved),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
                modifier = Modifier.padding(bottom = 4.dp).testTag("output-saved"),
            )
        }
        if (clipped) {
            Text(
                stringResource(R.string.chat_output_partial),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        // 横向滚动只在最外面一层：嵌套的横向滚动在 Compose 里会直接报错
        val code = @Composable { text: List<String> ->
            Text(text.joinToString("\n"), style = CodeTextStyles.diff, color = colors.textSecondary, softWrap = false)
        }
        SelectionContainer {
            Column(Modifier.horizontalScroll(rememberScrollState())) {
                if (!all) {
                    code(last)
                    return@Column
                }
                if (parts.head.isNotEmpty()) code(parts.head)
                parts.omittedLines?.let { count ->
                    Text(
                        stringResource(R.string.chat_output_omitted, count),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(vertical = 6.dp).testTag("output-omitted"),
                    )
                }
                code(parts.tail)
            }
        }
    }
}

/**
 * 运行中，对话末尾的一行：这一轮的尾巴（末端是呼吸的蓝点）、正在做的那一步（「运行 npm test」，对象用等宽字），
 * 右边是这一轮已经跑了多久（「1:48」，[startedAt] 按电脑的时钟，拿不到时不显示）。
 */
@Composable
fun RunningLine(
    step: Step?,
    replying: Boolean,
    modifier: Modifier = Modifier,
    tail: List<TailKind> = emptyList(),
    startedAt: Long? = null,
    clockOffsetMillis: Long = 0,
) {
    val colors = DesignTheme.colors
    val text =
        when {
            step != null ->
                buildAnnotatedString {
                    append(stringResource(actionLabel(step.action)))
                    step.target?.let {
                        append(" ")
                        withStyle(CodeTextStyles.command.toSpanStyle().copy(color = colors.text)) { append(it) }
                    }
                }
            replying -> AnnotatedString(stringResource(R.string.chat_replying))
            else -> AnnotatedString(stringResource(R.string.chat_running))
        }
    Row(
        modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("running-line"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Tail(tail, end = TailEnd.RUNNING)
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (startedAt != null) {
            // 每秒走一次。直接用估算的时钟差（精确到秒），不像「多久以前」那样忽略一分钟以内的差
            val now by produceState(System.currentTimeMillis() + clockOffsetMillis, clockOffsetMillis) {
                while (true) {
                    value = System.currentTimeMillis() + clockOffsetMillis
                    delay(ELAPSED_TICK_MILLIS - value % ELAPSED_TICK_MILLIS)
                }
            }
            val clock = elapsedClock(now - startedAt)
            val spoken = stringResource(R.string.chat_turn_elapsed, clock)
            Text(
                clock,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = colors.textSecondary,
                maxLines = 1,
                modifier = Modifier.semantics { contentDescription = spoken }.testTag("running-elapsed"),
            )
        }
    }
}

/** 会话停在审批或提问上：尾巴末端是小风筝，后面黄字「等你决定」。票据被收起时点这一行也能重新展开。 */
@Composable
fun WaitingLine(
    modifier: Modifier = Modifier,
    tail: List<TailKind> = emptyList(),
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .let {
                if (onClick != null) {
                    it
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            onClickLabel = stringResource(R.string.attention_unfold),
                            role = Role.Button,
                            onClick = onClick,
                        )
                } else {
                    it
                }
            }.testTag("waiting-line"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Tail(tail, end = TailEnd.WAITING)
        Text(
            stringResource(R.string.chat_waiting_decision),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = DesignTheme.colors.waitingText,
        )
    }
}

/** 断线前还在运行，重新连上之前不知道结果（落地方案 B1）：不转圈，只写一句。 */
@Composable
fun UnconfirmedLine(modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.turn_unconfirmed),
        style = MaterialTheme.typography.labelMedium,
        color = DesignTheme.colors.textSecondary,
        modifier = modifier.fillMaxWidth().testTag("unconfirmed-line"),
    )
}

private const val ELAPSED_TICK_MILLIS = 1_000L
