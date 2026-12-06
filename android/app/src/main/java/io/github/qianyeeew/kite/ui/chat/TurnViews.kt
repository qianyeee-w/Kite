package io.github.qianyeeew.kite.ui.chat

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.Turn
import io.github.qianyeeew.kite.data.api.TurnResult
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.common.CenteredLine

/** 用时的几段：小时、分、秒。不到一分钟只有秒，一小时以上不写秒。 */
data class Duration(
    val hours: Long,
    val minutes: Long,
    val seconds: Long,
)

fun durationOf(millis: Long): Duration {
    val total = millis.coerceAtLeast(0) / 1_000
    return Duration(total / 3_600, total % 3_600 / 60, total % 60)
}

/** 「50 秒」「4 分 50 秒」「1 小时 5 分」。 */
@Composable
fun durationText(millis: Long): String {
    val d = durationOf(millis)
    return when {
        d.hours > 0 -> stringResource(R.string.duration_hours, d.hours, d.minutes)
        d.minutes > 0 -> stringResource(R.string.duration_minutes, d.minutes, d.seconds)
        else -> stringResource(R.string.duration_seconds, d.seconds)
    }
}

/** 运行状态行右边的计时：「4:12」「1:04:12」。 */
fun elapsedClock(millis: Long): String {
    val d = durationOf(millis)
    return if (d.hours > 0) {
        "%d:%02d:%02d".format(d.hours, d.minutes, d.seconds)
    } else {
        "%d:%02d".format(d.minutes, d.seconds)
    }
}

/** 一轮结尾那条线上的第一句。 */
sealed interface TurnHead {
    /** 用时写进句子里：「这一轮用了 3 分 12 秒」「已停止，用了 40 秒」。 */
    data class Used(
        @param:StringRes val res: Int,
    ) : TurnHead

    /** 不带用时的一句：「本轮结束」「已中断……」。 */
    data class Plain(
        @param:StringRes val res: Int,
    ) : TurnHead

    /** 失败，有原因时写原因。用时另起一段。 */
    data class Failed(
        val reason: String?,
    ) : TurnHead
}

/**
 * 第一句怎么说（设计规格 docs/design/kite-concept/README.md 第 7 节第 4 条）。**不写「已完成」**：运行结束不等于需求完成。
 * 不认识的结果按「本轮结束」。
 */
fun turnHead(
    result: TurnResult?,
    error: String?,
    hasDuration: Boolean,
): TurnHead =
    when (result) {
        TurnResult.FAILED -> TurnHead.Failed(error?.takeIf { it.isNotBlank() })
        TurnResult.INTERRUPTED -> TurnHead.Plain(R.string.turn_interrupted)
        TurnResult.STOPPED -> if (hasDuration) TurnHead.Used(R.string.turn_stopped_used) else TurnHead.Plain(R.string.turn_stopped)
        TurnResult.COMPLETED, TurnResult.OTHER, TurnResult.UNKNOWN, null ->
            if (hasDuration) TurnHead.Used(R.string.turn_used) else TurnHead.Plain(R.string.turn_ended)
    }

/**
 * 一轮的结尾：居中的线上写「这一轮用了 3 分 12 秒」，后面跟 token 数和缓存命中（有的话），线下面就是下一轮。
 * 失败用朱色写原因。用时要有开始和结束时间才写；token 数要有这一轮完整的用量（落地方案 B4），
 * 缓存命中要每次请求都报告了缓存、分母不为零。
 */
@Composable
fun TurnEndLine(
    turn: Turn,
    modifier: Modifier = Modifier,
) {
    val colors = DesignTheme.colors
    val start = turn.startedAt
    val end = turn.endedAt
    val duration = if (start != null && end != null) durationText(end - start) else null
    val head = turnHead(turn.result, turn.error, duration != null)
    val separator = stringResource(R.string.separator_dot)
    val tokens = turn.usage?.let { stringResource(R.string.usage_tokens, formatTokens(it.totalTokens)) }
    val cacheHit = turn.usage?.cacheHit?.let { stringResource(R.string.usage_cache_hit, percent(it)) }
    val headText =
        when (head) {
            is TurnHead.Used -> stringResource(head.res, duration.orEmpty())
            is TurnHead.Plain -> stringResource(head.res)
            is TurnHead.Failed ->
                head.reason?.let { stringResource(R.string.turn_failed_reason, it) }
                    ?: stringResource(R.string.turn_failed)
        }
    val text =
        buildAnnotatedString {
            withStyle(SpanStyle(color = if (head is TurnHead.Failed) colors.danger else colors.textSecondary)) { append(headText) }
            // 用时已经写进第一句的不再重复
            if (duration != null && head !is TurnHead.Used) {
                append(separator)
                append(duration)
            }
            tokens?.let {
                append(separator)
                append(it)
            }
            cacheHit?.let {
                append(separator)
                append(it)
            }
        }
    CenteredLine(text, modifier.padding(top = 2.dp, bottom = 8.dp).testTag("turn-end:${turn.turn}"))
}
