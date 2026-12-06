package io.github.qianyeeew.kite.ui.attention

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.Approval
import io.github.qianyeeew.kite.data.api.ApprovalDecision
import io.github.qianyeeew.kite.data.api.Attention
import io.github.qianyeeew.kite.data.api.QuestionSet
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.common.CounterPill

/**
 * 首页「等你」最上面的那张票据（设计规格「首页的排列」、画板 `Main`）。第一行是会话名，下面一行
 * 「Claude Code，在 kite 里，2 分钟前」（[meta]），一件以上时右上角写「1 / N」（[total]）。点这两行进会话。
 *
 * - 审批：一块浅墨底里写「想运行命令」、命令（危险写法加粗划线）和工作目录；改文件时下面是改动预览；
 *   命中的危险写法各写一句后果；最下面「拒绝」「允许」。「以后都允许」只在会话里给，首页不放。
 * - 提问：问题（17 号）。只有一个单选问题时选项是一排胶囊，点了就是回答，最后是「其他回答」（进会话）；
 *   多选、多个问题时只有一个「去回答」（进会话）。
 * - 事项还没到（会话在等，但还没收到是哪一件）：只写「等你处理」。
 *
 * [enabled] 为 false（没连上电脑）时按钮都不能点。
 */
@Composable
fun HomeTicket(
    title: String,
    meta: String,
    attention: Attention?,
    ui: AttentionUi,
    actions: AttentionCardActions,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    total: Int = 1,
    cwd: String? = null,
    enabled: Boolean = true,
) {
    val colors = DesignTheme.colors
    Column(
        modifier
            .fillMaxWidth()
            .clip(TICKET_SHAPE)
            .background(colors.kite)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.home_ticket_open), onClick = onOpen)
                .testTag(HOME_TICKET_OPEN_TAG),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium.copy(lineHeight = 20.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onKite,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    meta,
                    style = MaterialTheme.typography.labelMedium.copy(lineHeight = 17.sp),
                    color = colors.onKiteSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (total > 1) {
                CounterPill(
                    "1 / $total",
                    stringResource(R.string.home_ticket_counter, 1, total),
                    Modifier.testTag(HOME_TICKET_COUNTER_TAG),
                )
            }
        }
        val approval = attention?.approval
        val question = attention?.question
        val busy = ui.submitting || !enabled
        when {
            attention != null && approval != null -> HomeApproval(attention, approval, ui, actions, cwd, busy)
            attention != null && question != null -> HomeQuestion(attention, question, ui, actions, onOpen, busy)
            else ->
                Text(
                    stringResource(R.string.home_waiting),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onKiteSecondary,
                )
        }
    }
}

/** 审批：浅墨底的一块里是要做的事，下面是改动预览、危险写法的后果、「拒绝」「允许」。 */
@Composable
private fun HomeApproval(
    attention: Attention,
    approval: Approval,
    ui: AttentionUi,
    actions: AttentionCardActions,
    cwd: String?,
    busy: Boolean,
) {
    val colors = DesignTheme.colors
    val action = approvalAction(approval.toolName)
    val change = remember(approval) { approvalChange(approval) }
    val target = approvalTarget(approval)
    val hits = remember(approval, cwd) { approvalDangers(approval, cwd) }
    val well = colors.onKite.copy(alpha = INSET_ALPHA)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(well)
            .padding(start = 14.dp, end = 14.dp, top = 11.dp, bottom = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (action) {
                    ApprovalAction.RUN -> stringResource(R.string.attention_run)
                    ApprovalAction.EDIT -> stringResource(R.string.attention_edit)
                    ApprovalAction.OTHER -> stringResource(R.string.attention_use, approval.toolName)
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onKiteSecondary,
                modifier = Modifier.weight(1f),
            )
            change?.let { changeNote(approval.toolName, it.added, it.removed) }?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = colors.onKiteSecondary, maxLines = 1)
            }
        }
        if (target != null) {
            ApprovalTarget(
                target,
                hits,
                cwd?.takeIf { it.isNotBlank() && action == ApprovalAction.RUN },
                fade = well.compositeOver(colors.kite),
            )
        } else {
            Text(
                approval.reason.ifBlank { approval.summary ?: approval.toolName },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onKite,
            )
        }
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
            enabled = !busy,
        )
        TicketButton(
            stringResource(R.string.attention_allow),
            { actions.onDecide(attention, ApprovalDecision.ALLOW) },
            Modifier.weight(ALLOW_WEIGHT),
            filled = true,
            enabled = !busy,
        )
    }
}

/** 提问：问题，下面是选项胶囊（第一项实心）和「其他回答」，或者一个「去回答」。 */
@Composable
private fun HomeQuestion(
    attention: Attention,
    set: QuestionSet,
    ui: AttentionUi,
    actions: AttentionCardActions,
    onOpen: () -> Unit,
    busy: Boolean,
) {
    val colors = DesignTheme.colors
    val single = set.questions.singleOrNull()?.takeIf { !it.multiSelect && it.options.isNotEmpty() }
    set.questions.firstOrNull()?.let {
        Text(
            it.question,
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 17.sp, lineHeight = 25.sp),
            fontWeight = FontWeight.SemiBold,
            color = colors.onKite,
        )
    }
    StatusLine(ui, onRetry = if (single != null) ({ actions.onSubmit(attention) }) else null)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (single != null) {
            single.options.forEachIndexed { index, option ->
                TicketButton(
                    option.label,
                    { actions.onAnswerOption(attention, single.id, option.label) },
                    Modifier.testTag("option-${single.id}-${option.label}"),
                    filled = index == 0,
                    enabled = !busy,
                    height = 44.dp,
                    textSize = 14.sp,
                )
            }
            Box(
                Modifier
                    .height(44.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .clickable(role = Role.Button, onClick = onOpen)
                    .padding(horizontal = 14.dp)
                    .testTag(HOME_TICKET_OTHER_TAG),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.home_other_answer),
                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp),
                    color = colors.onKite,
                )
            }
        } else {
            TicketButton(
                stringResource(R.string.home_go_answer),
                onOpen,
                Modifier.testTag(HOME_TICKET_OTHER_TAG),
                filled = true,
                height = 44.dp,
                textSize = 14.sp,
            )
        }
    }
}

/** 审批那一块的浅墨底（墨色 8%）。 */
private const val INSET_ALPHA = 0.08f

/** 「允许」比「拒绝」宽一些（画板 1 : 1.35）。 */
private const val ALLOW_WEIGHT = 1.35f

/** 票据最上面两行（点了进会话）、右上角的「1 / N」、「其他回答」和「去回答」（界面测试用） */
const val HOME_TICKET_OPEN_TAG = "home-ticket-open"
const val HOME_TICKET_COUNTER_TAG = "home-ticket-counter"
const val HOME_TICKET_OTHER_TAG = "home-ticket-other"
