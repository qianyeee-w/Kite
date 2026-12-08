package io.github.qianyeeew.kite.ui.attention

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.Approval
import io.github.qianyeeew.kite.data.api.ApprovalDecision
import io.github.qianyeeew.kite.data.api.Attention
import io.github.qianyeeew.kite.data.api.AttentionKind
import io.github.qianyeeew.kite.data.api.Question
import io.github.qianyeeew.kite.data.api.QuestionSet
import io.github.qianyeeew.kite.data.attention.AnswerForm
import io.github.qianyeeew.kite.data.attention.QuestionDraft
import io.github.qianyeeew.kite.data.attention.QuestionProblem
import io.github.qianyeeew.kite.ui.CodeTextStyles
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.chat.DiffKind
import io.github.qianyeeew.kite.ui.common.CounterPill
import io.github.qianyeeew.kite.ui.common.DesignDialog
import io.github.qianyeeew.kite.ui.common.DialogAction
import io.github.qianyeeew.kite.ui.common.KiteMark
import io.github.qianyeeew.kite.ui.common.StatusMark
import io.github.qianyeeew.kite.ui.common.StatusMarker
import io.github.qianyeeew.kite.ui.input

/** 处理一个事项时的操作，由 [AttentionHandler] 实现。 */
class AttentionCardActions(
    val onToggle: (attention: Attention, questionId: String, label: String) -> Unit = { _, _, _ -> },
    /** 只有一个问题且是单选时，点选项直接回答（其他情况等同 [onToggle]）。 */
    val onAnswerOption: (attention: Attention, questionId: String, label: String) -> Unit = { _, _, _ -> },
    val onCustom: (attention: Attention, questionId: String, text: String) -> Unit = { _, _, _ -> },
    /** 用底部输入框写的答案回答只有一个问题的提问。返回 true 表示已发出。 */
    val onAnswerWithCustom: (attention: Attention, questionId: String, text: String) -> Boolean = { _, _, _ -> false },
    val onDecide: (attention: Attention, decision: ApprovalDecision) -> Unit = { _, _ -> },
    val onSubmit: (attention: Attention) -> Unit = {},
    /** 「看全部」：整屏看审批要做的改动。为 null 时改动预览下面没有这个入口。 */
    val onOpenChange: ((attention: Attention) -> Unit)? = null,
) {
    companion object {
        fun of(
            handler: AttentionHandler,
            onOpenChange: ((attention: Attention) -> Unit)? = null,
        ) = AttentionCardActions(
            onToggle = handler::toggle,
            onAnswerOption = handler::answerOption,
            onCustom = handler::setCustom,
            onAnswerWithCustom = handler::answerWithCustom,
            onDecide = handler::decide,
            onSubmit = { handler.submitAnswers(it) },
            onOpenChange = onOpenChange,
        )
    }
}

/**
 * 审批和提问的黄色票据（设计规格 docs/design/kite-concept/README.md「会话：审批改文件」「提问」）：鸢黄底、圆角 24，
 * 上面的字一律墨色，次要字用 `onKiteSecondary`。两种明暗都一样。会话页底部、独立处理页共用。
 * [cwd] 是会话的工作目录，不知道时为 null；[agentName] 是发起它的 agent，写进「以后都允许」的范围说明和提问的提示。
 */
@Composable
fun AttentionCard(
    attention: Attention,
    ui: AttentionUi,
    actions: AttentionCardActions,
    modifier: Modifier = Modifier,
    cwd: String? = null,
    agentName: String? = null,
    /** 会话页底部传进来：收起票据先翻看上面的对话和步骤；独立处理页没有上下文可翻，不传。 */
    onCollapse: (() -> Unit)? = null,
) {
    val approval = attention.approval
    val question = attention.question
    val isApproval = attention.kind == AttentionKind.APPROVAL && approval != null
    val allowAlways = isApproval && ApprovalDecision.ALLOW_ALWAYS in approval.decisions
    Column(
        modifier
            .fillMaxWidth()
            .clip(TICKET_SHAPE)
            .background(DesignTheme.colors.kite)
            .padding(
                start = if (isApproval) 14.dp else 12.dp,
                end = if (isApproval) 14.dp else 12.dp,
                top = 14.dp,
                // 「以后都允许」本身有 44 高，底边留得少一些（画板）
                bottom = if (allowAlways) 4.dp else 14.dp,
            ).testTag("attention-${attention.attentionId}"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val agent = agentName ?: stringResource(R.string.attention_agent)
        when {
            isApproval -> ApprovalContent(attention, approval, ui, actions, cwd, agent, onCollapse)
            attention.kind == AttentionKind.QUESTION && question != null ->
                QuestionContent(attention, question, ui, actions, agent, onCollapse)
            else -> {
                TicketHeader(stringResource(R.string.attention_decide), onCollapse = onCollapse)
                Text(
                    stringResource(R.string.attention_unknown_kind),
                    style = MaterialTheme.typography.bodySmall,
                    color = DesignTheme.colors.onKite,
                )
            }
        }
    }
}

/**
 * 收起后的待处理票据条：压在输入框上方，保留鸢黄底和风筝记号（一眼知道还有事等你决定），
 * 但只占一行高，把屏幕空间让给上面的对话和运行过程；点整条重新展开。
 * 收起时不放「允许」「拒绝」，避免没看全命令和风险提示就误点。
 */
@Composable
fun CollapsedAttentionBar(
    pending: List<Attention>,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val first = pending.firstOrNull() ?: return
    val colors = DesignTheme.colors
    val headline = attentionHeadline(first)
    val detail = remember(first) { collapsedAttentionDetail(first) }
    val detailIsCode = remember(first) { isCollapsedDetailCode(first) }
    val summary =
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = colors.onKite)) { append(headline) }
            if (detail != null) {
                append("  ")
                val detailSpan =
                    if (detailIsCode) {
                        CodeTextStyles.command.toSpanStyle().copy(color = colors.onKiteSecondary)
                    } else {
                        MaterialTheme.typography.labelMedium
                            .toSpanStyle()
                            .copy(color = colors.onKiteSecondary)
                    }
                withStyle(detailSpan) { append(detail) }
            }
        }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(TICKET_SHAPE)
            .background(colors.kite)
            .clickable(
                onClickLabel = stringResource(R.string.attention_unfold),
                role = Role.Button,
                onClick = onExpand,
            ).padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
            .testTag(ATTENTION_COLLAPSED_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KiteMark(height = 16.dp, onTicket = true)
        Text(
            summary,
            style = MaterialTheme.typography.labelLarge.copy(lineHeight = 19.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (pending.size > 1) {
            CounterPill(
                "1 / ${pending.size}",
                stringResource(R.string.home_ticket_counter, 1, pending.size),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                stringResource(R.string.attention_unfold),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onKite,
                maxLines = 1,
            )
            Icon(
                painterResource(R.drawable.ic_dsh_chevron_down),
                contentDescription = null,
                modifier = Modifier.size(14.dp).rotate(180f),
                tint = colors.onKite,
            )
        }
    }
}

@Composable
private fun attentionHeadline(attention: Attention): String {
    val approval = attention.approval
    return if (attention.kind == AttentionKind.APPROVAL && approval != null) {
        when (approvalAction(approval.toolName)) {
            ApprovalAction.RUN -> stringResource(R.string.attention_run)
            ApprovalAction.EDIT -> stringResource(R.string.attention_edit)
            ApprovalAction.OTHER -> stringResource(R.string.attention_use, approval.toolName)
        }
    } else {
        stringResource(R.string.attention_decide)
    }
}

/** 第一行：实心墨色风筝，一句 13 号的墨色字；右边可以有一句次要的说明和收起按钮。 */
@Composable
private fun TicketHeader(
    text: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    onCollapse: (() -> Unit)? = null,
) {
    val colors = DesignTheme.colors
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        KiteMark(height = 16.dp, onTicket = true)
        Text(
            text,
            style = MaterialTheme.typography.labelLarge.copy(lineHeight = 19.sp),
            fontWeight = FontWeight.SemiBold,
            color = colors.onKite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        note?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = colors.onKiteSecondary, maxLines = 1) }
        if (onCollapse != null) CollapseButton(onCollapse)
    }
}

/** 票据右上角的「收起」按钮：浅墨底胶囊加朝下的小箭头，和底部的「拒绝」明显区分开。 */
@Composable
private fun CollapseButton(onClick: () -> Unit) {
    val colors = DesignTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    Row(
        Modifier
            .height(28.dp)
            .clip(shape)
            .background(colors.onKite.copy(alpha = COLLAPSE_PILL_ALPHA))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 10.dp, end = 7.dp)
            .testTag(ATTENTION_COLLAPSE_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            stringResource(R.string.attention_fold),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.onKite,
            maxLines = 1,
        )
        Icon(
            painterResource(R.drawable.ic_dsh_chevron_down),
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = colors.onKite,
        )
    }
}

/**
 * 审批：想运行命令 / 想修改文件 / 想使用某工具；命令或文件（等宽 15 号，可以折行，太长就在里面滚动）；工作目录；
 * 改文件时最多 4 行改动预览；命中的危险写法划线并各写一句后果；「拒绝」「允许」；agent 提供时有「以后都允许」。
 * 插件没能找到对应的工具调用时，命令一行换成审批的 `reason`。
 */
@Composable
private fun ApprovalContent(
    attention: Attention,
    approval: Approval,
    ui: AttentionUi,
    actions: AttentionCardActions,
    cwd: String?,
    agent: String,
    onCollapse: (() -> Unit)?,
) {
    val colors = DesignTheme.colors
    val action = approvalAction(approval.toolName)
    val change = remember(approval) { approvalChange(approval) }
    TicketHeader(
        attentionHeadline(attention),
        note = change?.let { changeNote(approval.toolName, it.added, it.removed) },
        onCollapse = onCollapse,
    )
    val target = approvalTarget(approval)
    val hits = remember(approval, cwd) { approvalDangers(approval, cwd) }
    if (target != null) {
        ApprovalTarget(target, hits, cwd?.takeIf { it.isNotBlank() && action == ApprovalAction.RUN })
    } else {
        Text(
            approval.reason.ifBlank { approval.summary ?: approval.toolName },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onKite,
        )
    }
    if (change != null) {
        val preview = remember(change) { changePreview(change) }
        if (preview.lines.isNotEmpty()) PreviewBox(preview, actions.onOpenChange?.let { open -> { open(attention) } })
    }
    if (target != null && hits.isNotEmpty()) DangerHints(target, hits)
    StatusLine(ui, onRetry = null)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TicketButton(
            stringResource(R.string.attention_reject),
            { actions.onDecide(attention, ApprovalDecision.REJECT) },
            Modifier.weight(1f),
            enabled = !ui.submitting,
        )
        TicketButton(
            stringResource(R.string.attention_allow),
            { actions.onDecide(attention, ApprovalDecision.ALLOW) },
            Modifier.weight(1f),
            filled = true,
            enabled = !ui.submitting,
        )
    }
    // 「以后都允许」（protocol.md 5.3）：agent 提供时才有，DSH 没有；会写进 agent 自己的允许规则，点了先确认一次（用户的决定）
    if (ApprovalDecision.ALLOW_ALWAYS in approval.decisions) {
        AllowAlways(attention, action, agent, ui.submitting, actions)
    }
}

/** 标题右边的一句：改了几行。参数被截断过、算不出行数时不写。 */
@Composable
internal fun changeNote(
    toolName: String,
    added: Int?,
    removed: Int?,
): String? {
    if (added == null || removed == null) return null
    return when {
        toolName == "write" -> stringResource(R.string.attention_write_lines, added)
        added > 0 && removed > 0 -> stringResource(R.string.attention_edit_both, added, removed)
        removed > 0 -> stringResource(R.string.attention_edit_removed, removed)
        added > 0 -> stringResource(R.string.attention_edit_added, added)
        else -> null
    }
}

/** 命令或文件：等宽 15/23，命中的危险写法加粗并在下面画朱色波浪线。长命令在这一块里滚动，「拒绝」「允许」始终看得见。 */
@Composable
internal fun ApprovalTarget(
    target: String,
    hits: List<DangerHit>,
    cwd: String?,
    /** 底边渐隐到什么颜色：放在哪种底上就传哪种。 */
    fade: Color = DesignTheme.colors.kite,
) {
    val colors = DesignTheme.colors
    val scroll = rememberScrollState()
    val text =
        remember(target, hits) {
            buildAnnotatedString {
                append(target)
                hits.forEach { addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), it.start, it.end) }
            }
        }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val danger = colors.onKiteDanger
    Column(
        Modifier
            .heightIn(max = APPROVAL_TARGET_MAX)
            .drawWithContent {
                drawContent()
                // 下面还有内容：底边渐隐，提示可以往下滑
                if (scroll.canScrollForward) {
                    val h = APPROVAL_FADE.toPx()
                    drawRect(
                        Brush.verticalGradient(listOf(fade.copy(alpha = 0f), fade), startY = size.height - h, endY = size.height),
                        topLeft = Offset(0f, size.height - h),
                    )
                }
            }.verticalScroll(scroll)
            .testTag(APPROVAL_TARGET_SCROLL_TAG),
    ) {
        Text(
            text,
            style = CodeTextStyles.approval,
            color = colors.onKite,
            onTextLayout = { layout = it },
            modifier =
                Modifier
                    .drawWithContent {
                        drawContent()
                        layout?.let { drawDangerLines(it, hits, danger) }
                    }.testTag("approval-target"),
        )
        cwd?.let {
            Text(
                stringResource(R.string.attention_in_dir, displayDirectory(it)),
                style = CodeTextStyles.diff.copy(lineHeight = 18.sp),
                color = colors.onKiteSecondary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** 每处命中在每一行上画一段朱色波浪线（2dp 粗，在基线下面）。 */
private fun DrawScope.drawDangerLines(
    layout: TextLayoutResult,
    hits: List<DangerHit>,
    color: Color,
) {
    val length = layout.layoutInput.text.length
    val stroke = 1.8.dp.toPx()
    val amplitude = 1.4.dp.toPx()
    val wave = 5.dp.toPx()
    for (hit in hits) {
        val start = hit.start.coerceIn(0, length)
        val end = hit.end.coerceIn(0, length)
        if (end <= start) continue
        for (line in layout.getLineForOffset(start)..layout.getLineForOffset(end - 1)) {
            val from = maxOf(start, layout.getLineStart(line))
            val to = minOf(end, layout.getLineEnd(line, visibleEnd = true))
            if (to <= from) continue
            val x0 = layout.getBoundingBox(from).left
            val x1 = layout.getBoundingBox(to - 1).right
            val y = layout.getLineBaseline(line) + 3.5.dp.toPx()
            val path = Path()
            var x = minOf(x0, x1)
            val right = maxOf(x0, x1)
            path.moveTo(x, y)
            var up = true
            while (x < right) {
                val next = minOf(x + wave / 2, right)
                path.quadraticTo((x + next) / 2, if (up) y - amplitude * 2 else y + amplitude * 2, next, y)
                x = next
                up = !up
            }
            drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round))
        }
    }
}

/**
 * 改动预览：白色半透明底，最多 4 行改了的行（行首 `+`、`−`，一行放不下就省略），下面「还有 N 行」和「看全部」。
 */
@Composable
internal fun PreviewBox(
    preview: ChangePreview,
    onOpenAll: (() -> Unit)?,
) {
    val colors = DesignTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(TICKET_WELL)
            .padding(top = 6.dp, bottom = if (onOpenAll != null || preview.more > 0 || preview.clipped) 0.dp else 6.dp)
            .testTag(CHANGE_PREVIEW_TAG),
    ) {
        val added = stringResource(R.string.chat_diff_added)
        val removed = stringResource(R.string.chat_diff_removed)
        preview.lines.forEach { line ->
            val adding = line.kind == DiffKind.ADDED
            Row(
                Modifier
                    .padding(horizontal = 10.dp)
                    .semantics(mergeDescendants = true) { contentDescription = "${if (adding) added else removed} ${line.text}" },
            ) {
                Text(
                    if (adding) "+" else "−",
                    style = CodeTextStyles.diff,
                    fontWeight = FontWeight.SemiBold,
                    color = if (adding) colors.onKiteAdded else colors.onKiteDanger,
                    modifier = Modifier.width(16.dp),
                )
                Text(line.text, style = CodeTextStyles.diff, color = colors.onKite, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val left =
            when {
                preview.more > 0 -> stringResource(R.string.attention_preview_more, preview.more)
                preview.clipped -> stringResource(R.string.attention_preview_clipped)
                else -> null
            }
        if (left != null || onOpenAll != null) {
            Row(Modifier.fillMaxWidth().padding(start = 26.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    left.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onKiteSecondary,
                    modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                )
                if (onOpenAll != null) {
                    Box(
                        Modifier
                            .heightIn(min = 36.dp)
                            .clickable(role = Role.Button, onClick = onOpenAll)
                            .padding(horizontal = 10.dp)
                            .testTag(PREVIEW_ALL_TAG),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(R.string.attention_preview_all),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onKite,
                        )
                    }
                }
            }
        }
    }
}

/** 命中的危险写法：每条规则一行，朱色三角加一句后果，命中的那段字加粗。只做提示，不写「安全」之类的判断。 */
@Composable
internal fun DangerHints(
    target: String,
    hits: List<DangerHit>,
) {
    val colors = DesignTheme.colors
    Column(Modifier.fillMaxWidth().testTag(DANGER_HINTS_TAG), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        hits.groupBy { it.rule }.forEach { (rule, found) ->
            val first = found.first()
            val token = target.substring(first.start.coerceIn(0, target.length), first.end.coerceIn(0, target.length))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("danger-${rule.name.lowercase()}")) {
                Icon(
                    painterResource(R.drawable.ic_warning),
                    null,
                    Modifier.padding(top = 2.dp).size(16.dp),
                    tint = colors.onKiteDanger,
                )
                Text(
                    dangerText(rule, shortDangerToken(token)),
                    style = MaterialTheme.typography.labelLarge.copy(lineHeight = 19.sp),
                    color = colors.onKite,
                )
            }
        }
    }
}

/** 一句后果，命中的那段字加粗。 */
@Composable
private fun dangerText(
    rule: DangerRule,
    token: String,
): AnnotatedString {
    val template = stringResource(dangerTemplate(rule), TOKEN_MARK)
    val at = template.indexOf(TOKEN_MARK)
    if (at < 0) return AnnotatedString(template)
    return buildAnnotatedString {
        append(template.substring(0, at))
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(token) }
        append(template.substring(at + TOKEN_MARK.length))
    }
}

/** 每条规则的后果说明，`%1$s` 是命中的那段字（通知里也用，ADR 0018）。 */
@StringRes
internal fun dangerTemplate(rule: DangerRule): Int =
    when (rule) {
        DangerRule.FORCE_PUSH -> R.string.danger_force_push
        DangerRule.RECURSIVE_DELETE -> R.string.danger_recursive_delete
        DangerRule.ADMIN -> R.string.danger_admin
        DangerRule.PIPE_TO_SHELL -> R.string.danger_pipe_to_shell
        DangerRule.DISCARD_CHANGES -> R.string.danger_discard_changes
        DangerRule.GIT_CLEAN -> R.string.danger_git_clean
        DangerRule.DISK_WRITE -> R.string.danger_disk_write
        DangerRule.OUTSIDE_PROJECT -> R.string.danger_outside_project
    }

/** 很长的路径只留末尾。 */
internal fun shortDangerToken(token: String): String = if (token.length <= TOKEN_MAX) token else "…" + token.takeLast(TOKEN_MAX - 1)

/** 「以后都允许」：加下划线的墨色字，旁边一句范围说明（由 agent 决定）。点了先确认一次。 */
@Composable
private fun AllowAlways(
    attention: Attention,
    action: ApprovalAction,
    agent: String,
    submitting: Boolean,
    actions: AttentionCardActions,
) {
    val colors = DesignTheme.colors
    var confirming by remember(attention.attentionId) { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clickable(enabled = !submitting, role = Role.Button) { confirming = true }
            .alpha(if (submitting) DISABLED_ALPHA else 1f)
            .testTag(ALLOW_ALWAYS_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        Text(
            stringResource(R.string.attention_allow_always),
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp, textDecoration = TextDecoration.Underline),
            fontWeight = FontWeight.SemiBold,
            color = colors.onKite,
        )
        Text(
            stringResource(
                when (action) {
                    ApprovalAction.RUN -> R.string.attention_allow_always_run
                    ApprovalAction.EDIT -> R.string.attention_allow_always_edit
                    ApprovalAction.OTHER -> R.string.attention_allow_always_other
                },
                agent,
            ),
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp),
            color = colors.onKiteSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
    if (confirming) {
        DesignDialog(
            onDismiss = { confirming = false },
            title = stringResource(R.string.attention_allow_always_title),
            body = stringResource(R.string.attention_allow_always_body),
            confirm =
                DialogAction(
                    stringResource(R.string.attention_allow_always_confirm),
                    {
                        confirming = false
                        actions.onDecide(attention, ApprovalDecision.ALLOW_ALWAYS)
                    },
                    tag = ALLOW_ALWAYS_CONFIRM_TAG,
                ),
            dismiss = DialogAction(stringResource(R.string.action_cancel), { confirming = false }),
        )
    }
}

/** 票据上的按钮：「允许」「回答」是墨色底白字，「拒绝」是 1.5 的墨色描边，都是 50 高的胶囊。 */
@Composable
internal fun TicketButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    enabled: Boolean = true,
    height: androidx.compose.ui.unit.Dp = 50.dp,
    textSize: TextUnit = 15.sp,
) {
    val colors = DesignTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier
            .height(height)
            .clip(shape)
            .let { if (filled) it.background(colors.onKite) else it.border(1.5.dp, colors.onKite, shape) }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleSmall.copy(fontSize = textSize),
            color = if (filled) Color.White else colors.onKite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 「以后都允许」按钮和确认框里的确定（界面测试用） */
const val ALLOW_ALWAYS_TAG = "approval-allow-always"
const val ALLOW_ALWAYS_CONFIRM_TAG = "approval-allow-always-confirm"

/** 改动预览、「看全部」、危险写法提示（界面测试用） */
const val CHANGE_PREVIEW_TAG = "change-preview"
const val PREVIEW_ALL_TAG = "change-preview-all"
const val DANGER_HINTS_TAG = "danger-hints"

/**
 * 提问：「需要你决定」、问题（18 号粗体）、选项（白色半透明的整行大按钮）。只有一个问题而且是单选时，点选项就是回答，
 * 没有提交按钮，下面一句「点一项就是回答」；多选或多个问题时选项左边是勾选框，底部一个「回答」。只有一个问题时
 * 自己写的答案用下面的输入框；多个问题时每题下面有自己的输入框（用户确认）。
 */
@Composable
private fun QuestionContent(
    attention: Attention,
    set: QuestionSet,
    ui: AttentionUi,
    actions: AttentionCardActions,
    agent: String,
    onCollapse: (() -> Unit)?,
) {
    val colors = DesignTheme.colors
    val direct = set.questions.size == 1 && !set.questions.single().multiSelect
    TicketHeader(stringResource(R.string.attention_decide), modifier = Modifier.padding(horizontal = 4.dp), onCollapse = onCollapse)
    val count = set.questions.size
    set.questions.forEachIndexed { index, question ->
        QuestionBlock(
            attention,
            question,
            ui.drafts[question.id] ?: QuestionDraft(),
            ui.problems[question.id],
            direct = direct,
            withCustom = count > 1,
            enabled = !ui.submitting,
            actions = actions,
            // 多个问题时每题前面写第几题，题和题之间多空一点（票据里不加分隔线）
            position = if (count > 1) index + 1 to count else null,
            modifier = Modifier.padding(top = if (index > 0) 10.dp else 0.dp),
        )
    }
    StatusLine(ui, onRetry = if (direct) ({ actions.onSubmit(attention) }) else null)
    when {
        direct ->
            Text(
                stringResource(R.string.attention_tap_answers, agent),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onKiteSecondary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        set.questions.size > 1 ->
            Text(
                stringResource(R.string.attention_partial_hint),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onKiteSecondary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
    }
    if (!direct) {
        TicketButton(
            stringResource(R.string.attention_answer),
            { actions.onSubmit(attention) },
            Modifier.fillMaxWidth().testTag("attention-answer"),
            filled = true,
            enabled = !ui.submitting,
        )
    }
}

@Composable
private fun QuestionBlock(
    attention: Attention,
    question: Question,
    draft: QuestionDraft,
    problem: QuestionProblem?,
    direct: Boolean,
    withCustom: Boolean,
    enabled: Boolean,
    actions: AttentionCardActions,
    position: Pair<Int, Int>?,
    modifier: Modifier = Modifier,
) {
    val colors = DesignTheme.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val header = question.header?.takeIf { it.isNotBlank() && withCustom }
        if (position != null || header != null) {
            Row(Modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                position?.let { (number, count) ->
                    Text(
                        stringResource(R.string.attention_question_position, number, count),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onKite,
                        modifier = Modifier.testTag("question-position-${question.id}"),
                    )
                }
                header?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = colors.onKiteSecondary) }
            }
        }
        Text(
            question.question,
            style = MaterialTheme.typography.headlineSmall,
            color = colors.onKite,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
        )
        question.options.forEach { option ->
            val checked = option.label in draft.selected
            val well = RoundedCornerShape(16.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .clip(well)
                    // 选上的那项：白底、墨色描边（和「用已有的文件夹」里选中的行一样）
                    .background(if (checked && !direct) Color.White else TICKET_WELL)
                    .let { if (checked && !direct) it.border(1.5.dp, colors.onKite, well) else it }
                    .let {
                        when {
                            direct ->
                                it.selectable(selected = checked, enabled = enabled, role = Role.Button) {
                                    actions.onAnswerOption(attention, question.id, option.label)
                                }
                            question.multiSelect ->
                                it.toggleable(value = checked, enabled = enabled, role = Role.Checkbox) {
                                    actions.onToggle(attention, question.id, option.label)
                                }
                            else ->
                                it.selectable(selected = checked, enabled = enabled, role = Role.RadioButton) {
                                    actions.onToggle(attention, question.id, option.label)
                                }
                        }
                    }.padding(horizontal = 14.dp, vertical = 9.dp)
                    .testTag("option-${question.id}-${option.label}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!direct) CheckMark(checked, round = !question.multiSelect)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        option.label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onKite,
                    )
                    option.description?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.labelMedium, color = colors.onKiteSecondary)
                    }
                }
                if (direct) {
                    Icon(painterResource(R.drawable.ic_dsh_chevron_right), null, Modifier.size(16.dp), tint = colors.onKite)
                }
            }
        }
        if (withCustom) CustomField(draft.custom, enabled, problem != null) { actions.onCustom(attention, question.id, it) }
    }
}

/** 多选、多个问题时选项左边的勾选框（多选方形，单选圆形），墨色。 */
@Composable
private fun CheckMark(
    checked: Boolean,
    round: Boolean,
) {
    val colors = DesignTheme.colors
    val shape = if (round) CircleShape else RoundedCornerShape(5.dp)
    Box(
        Modifier
            .size(20.dp)
            .clip(shape)
            .background(if (checked) colors.onKite else Color.Transparent)
            .border(1.5.dp, colors.onKite, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            if (round) {
                Box(Modifier.size(8.dp).background(colors.kite, CircleShape))
            } else {
                Icon(painterResource(R.drawable.ic_dsh_check), null, Modifier.size(14.dp), tint = colors.kite)
            }
        }
    }
}

/** 多个问题时每题下面「自己写」的输入框：白色半透明底，墨色字。 */
@Composable
private fun CustomField(
    value: String,
    enabled: Boolean,
    error: Boolean,
    onChange: (String) -> Unit,
) {
    val colors = DesignTheme.colors
    val hint = stringResource(R.string.attention_custom_hint)
    val shape = RoundedCornerShape(12.dp)
    BasicTextField(
        value = value,
        onValueChange = onChange,
        enabled = enabled,
        textStyle = MaterialTheme.typography.input.copy(color = colors.onKite),
        cursorBrush = SolidColor(colors.onKite),
        maxLines = 4,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(TICKET_WELL)
                .let { if (error) it.border(1.5.dp, colors.onKiteDanger, shape) else it }
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .semantics { contentDescription = hint },
        decorationBox = { field ->
            Box {
                if (value.isEmpty()) Text(hint, style = MaterialTheme.typography.input, color = colors.onKiteSecondary)
                field()
            }
        },
    )
}

/** 提交中、失败的提示。失败且没有「回答」按钮时（单选直答）给一个「重试」。 */
@Composable
internal fun StatusLine(
    ui: AttentionUi,
    onRetry: (() -> Unit)?,
) {
    val colors = DesignTheme.colors
    when {
        ui.submitting ->
            Row(
                Modifier.padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusMarker(StatusMark.LOADING, onTicket = true)
                Text(
                    stringResource(R.string.attention_submitting),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onKiteSecondary,
                )
            }
        ui.error != null ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(painterResource(R.drawable.ic_warning), null, Modifier.size(16.dp), tint = colors.onKiteDanger)
                Text(
                    when (ui.error) {
                        AttentionError.NOTHING_ANSWERED -> stringResource(R.string.attention_error_nothing)
                        AttentionError.CUSTOM_TOO_LONG -> stringResource(R.string.attention_error_too_long, AnswerForm.MAX_CUSTOM)
                        AttentionError.OFFLINE -> stringResource(R.string.attention_error_offline)
                        AttentionError.REJECTED -> stringResource(R.string.attention_error_rejected)
                        AttentionError.FAILED -> stringResource(R.string.attention_error_failed)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onKite,
                    modifier = Modifier.weight(1f).testTag("attention-error"),
                )
                if (onRetry != null && ui.error in RETRYABLE) {
                    TicketButton(stringResource(R.string.action_retry), onRetry, height = 36.dp)
                }
            }
    }
}

/** 换个时间再试可能成功的错误。没回答、太长这类要先改内容。 */
private val RETRYABLE = setOf(AttentionError.OFFLINE, AttentionError.FAILED, AttentionError.REJECTED)

internal val TICKET_SHAPE = RoundedCornerShape(24.dp)

/** 票据上的白色半透明底：改动预览、提问的选项、输入框。 */
internal val TICKET_WELL = Color.White.copy(alpha = 0.64f)

private const val DISABLED_ALPHA = 0.5f

/** 后果说明里占位的记号，换成加粗的那段字。 */
private const val TOKEN_MARK = "\u0000"

/** 后果说明里的那段字最长多少个字符，再长只留末尾。 */
private const val TOKEN_MAX = 40

/** 审批的命令或文件最多占多高（约 6 行），再长就在里面滚动。 */
private val APPROVAL_TARGET_MAX = 140.dp

/** 底边渐隐的高度。 */
private val APPROVAL_FADE = 24.dp

const val APPROVAL_TARGET_SCROLL_TAG = "approval-target-scroll"
const val ATTENTION_COLLAPSE_TAG = "attention-collapse"
const val ATTENTION_COLLAPSED_TAG = "attention-collapsed"

/** 「收起」胶囊按钮的浅墨底浓度（墨色 8%）。 */
private const val COLLAPSE_PILL_ALPHA = 0.08f
