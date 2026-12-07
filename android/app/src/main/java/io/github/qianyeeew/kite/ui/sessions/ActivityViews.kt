package io.github.qianyeeew.kite.ui.sessions

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.Activity
import io.github.qianyeeew.kite.data.api.ActivityKinds
import io.github.qianyeeew.kite.ui.CodeTextStyles
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.common.RunDot
import io.github.qianyeeew.kite.ui.common.Tail
import io.github.qianyeeew.kite.ui.common.TailEnd
import io.github.qianyeeew.kite.ui.common.TailKind
import kotlinx.coroutines.delay

// ---------------------------------------------------------------------------
// 首页「正在做」和所有会话里正在做的会话：尾巴、正在做的这一步、已运行的时间（protocol.md 5.1 activity，落地方案 P3）。
// ---------------------------------------------------------------------------

/**
 * activity 里的一步在尾巴里的样子（和会话页 [io.github.qianyeeew.kite.ui.chat.tailKind] 同一张表）。
 * 不认识的种类画成「运行」那一种（protocol.md 5.1）。
 */
fun activityTailKind(kind: String): TailKind =
    when (kind) {
        ActivityKinds.THINK -> TailKind.THINK
        ActivityKinds.READ, ActivityKinds.SEARCH, ActivityKinds.OPEN, ActivityKinds.WEB_SEARCH -> TailKind.LOOK
        ActivityKinds.EDIT, ActivityKinds.WRITE -> TailKind.CHANGE
        ActivityKinds.FAILED -> TailKind.FAILED
        else -> TailKind.RUN
    }

/** 正在做的这一步的动词（「在运行」「在改」）；不认识的种类为 null，整句写「运行中」。 */
internal fun activityVerb(kind: String): Int? =
    when (kind) {
        ActivityKinds.RUN -> R.string.activity_run
        ActivityKinds.READ -> R.string.activity_read
        ActivityKinds.WRITE -> R.string.activity_write
        ActivityKinds.EDIT -> R.string.activity_edit
        ActivityKinds.SEARCH -> R.string.activity_search
        ActivityKinds.OPEN -> R.string.activity_open
        ActivityKinds.WEB_SEARCH -> R.string.activity_web_search
        ActivityKinds.CALL -> R.string.activity_call
        ActivityKinds.THINK -> R.string.activity_think
        ActivityKinds.REPLY -> R.string.activity_reply
        else -> null
    }

/**
 * 「DSH 在运行 go test ./relay/...」：agent 名用正文色 600，动作用次要色，对象用等宽字。
 * 没有 activity（旧电脑端）、没有这一步或者不认识它的种类时写「DSH 运行中」。
 */
@Composable
internal fun activitySentence(
    agent: String?,
    activity: Activity?,
): AnnotatedString {
    val colors = DesignTheme.colors
    val step = activity?.step
    val verb =
        step?.let { activityVerb(it.kind) } ?: return agentSentence(agent, stringResource(R.string.home_running), colors.textSecondary)
    val action = stringResource(verb)
    return buildAnnotatedString {
        if (agent != null) {
            withStyle(SpanStyle(color = colors.text, fontWeight = FontWeight.SemiBold)) { append(agent) }
            append(" ")
        }
        withStyle(SpanStyle(color = colors.textSecondary)) { append(action) }
        step.target?.takeIf { it.isNotBlank() }?.let {
            append(" ")
            withStyle(CodeTextStyles.command.toSpanStyle().copy(color = colors.text)) { append(it) }
        }
    }
}

/** 已运行的时间，按分钟取整。 */
sealed interface Elapsed {
    /** 不到一分钟。 */
    data object JustStarted : Elapsed

    data class Minutes(
        val minutes: Int,
    ) : Elapsed

    data class Hours(
        val hours: Int,
        val minutes: Int,
    ) : Elapsed
}

/** 从 [startedAt] 到 [now] 跑了多久（两个都按手机的时钟）。时钟误差让 [now] 早于 [startedAt] 时算刚开始。 */
fun elapsedOf(
    startedAt: Long,
    now: Long,
): Elapsed {
    val minutes = ((now - startedAt) / 60_000).coerceAtLeast(0)
    return when {
        minutes < 1 -> Elapsed.JustStarted
        minutes < 60 -> Elapsed.Minutes(minutes.toInt())
        else -> Elapsed.Hours((minutes / 60).toInt(), (minutes % 60).toInt())
    }
}

/** 「刚开始」「12 分钟」「1 小时 5 分」。 */
@Composable
internal fun elapsedText(elapsed: Elapsed): String =
    when (elapsed) {
        Elapsed.JustStarted -> stringResource(R.string.elapsed_just_started)
        is Elapsed.Minutes -> stringResource(R.string.elapsed_minutes, elapsed.minutes)
        is Elapsed.Hours ->
            if (elapsed.minutes == 0) {
                stringResource(R.string.elapsed_hours, elapsed.hours)
            } else {
                stringResource(R.string.elapsed_hours_minutes, elapsed.hours, elapsed.minutes)
            }
    }

/** 手机的「现在」，每到整分钟走一次（已运行的时间按分钟写，不用每秒重画）。 */
@Composable
internal fun rememberMinuteNow(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(MINUTE_MILLIS - System.currentTimeMillis() % MINUTE_MILLIS)
            value = System.currentTimeMillis()
        }
    }
    return now
}

/** 正在做的会话前面：有 activity 时画这一轮的尾巴（末端是呼吸的蓝点），旧电脑端只画蓝点。 */
@Composable
internal fun ActivityTail(
    activity: Activity?,
    modifier: Modifier = Modifier,
) {
    if (activity == null) {
        RunDot(modifier)
    } else {
        Tail(activity.recent.map(::activityTailKind), modifier, end = TailEnd.RUNNING)
    }
}

/** 右边已运行的时间（「12 分钟」），等宽数字；朗读「已运行 12 分钟」。[startedAt] 已经换成手机的时钟。 */
@Composable
internal fun ElapsedText(
    startedAt: Long,
    modifier: Modifier = Modifier,
) {
    val text = elapsedText(elapsedOf(startedAt, rememberMinuteNow()))
    val spoken = stringResource(R.string.elapsed_spoken, text)
    Text(
        text,
        modifier.semantics { contentDescription = spoken },
        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        color = DesignTheme.colors.textSecondary,
        maxLines = 1,
    )
}

private const val MINUTE_MILLIS = 60_000L
