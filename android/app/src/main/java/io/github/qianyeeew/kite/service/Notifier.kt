package io.github.qianyeeew.kite.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.qianyeeew.kite.MainActivity
import io.github.qianyeeew.kite.NotificationActionActivity
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.ApprovalDecision
import io.github.qianyeeew.kite.data.api.Attention
import io.github.qianyeeew.kite.data.api.AttentionKind
import io.github.qianyeeew.kite.data.api.TurnResult
import io.github.qianyeeew.kite.data.live.HostLiveState
import io.github.qianyeeew.kite.ui.attention.ApprovalAction
import io.github.qianyeeew.kite.ui.attention.approvalAction
import io.github.qianyeeew.kite.ui.attention.dangerTemplate
import io.github.qianyeeew.kite.ui.attention.displayDirectory
import io.github.qianyeeew.kite.ui.common.sessionDisplayTitle
import java.util.UUID

/** 点通知后要打开的页面。 */
sealed interface NotificationTarget {
    data class AttentionPage(
        val hostId: String,
        val attentionId: String,
    ) : NotificationTarget

    data class SessionPage(
        val hostId: String,
        val sessionId: String,
    ) : NotificationTarget
}

/**
 * 点通知后打开哪个页面，只记在这个进程的内存里，通知的 Intent 中只有一个随机的令牌（m2-android.md 3.6）。
 *
 * MainActivity 是对外开放的（桌面启动入口），如果把 hostId、attentionId 直接放进 Intent，其他 App 可以伪造同样的 Intent
 * 把用户带到处理页面。用令牌时，伪造的 Intent 拿不到有效的令牌，会被忽略。进程被杀后令牌失效，点通知只打开首页。
 */
object NotificationTargets {
    const val ACTION_OPEN = "io.github.qianyeeew.kite.action.OPEN_NOTIFICATION"
    const val EXTRA_TOKEN = "token"
    private const val MAX = 256

    private val byToken = LinkedHashMap<String, NotificationTarget>()
    private val byTarget = HashMap<NotificationTarget, String>()

    @Synchronized
    fun tokenFor(target: NotificationTarget): String =
        byTarget.getOrPut(target) {
            UUID.randomUUID().toString().also { token ->
                byToken[token] = target
                if (byToken.size > MAX) {
                    val oldest = byToken.keys.first()
                    byTarget.remove(byToken.remove(oldest))
                }
            }
        }

    /** 令牌对应的页面；不认识的令牌（伪造的，或者进程重启前的）返回 null。 */
    @Synchronized
    fun resolve(token: String?): NotificationTarget? = token?.let { byToken[it] }
}

/**
 * 通知渠道和通知的样式（m2-android.md 3.6，画板 Notify）。按 [NotificationRules] 给出的动作发出和撤回通知。
 *
 * - 审批、提问：标题用 agent 当主语（「Claude Code 想运行命令」「DSH 需要你决定」），电脑名放在小字里；
 *   审批带「拒绝」「允许」（agent 提供时还有「以后都允许」），提问带「解锁后回答」（ADR 0018）。
 * - 锁屏上只显示「需要你处理」，不显示命令和问题的内容；这个公开版本**不带按钮**，免得没看到命令就批准。
 * - 没有通知权限时什么也不做。只在主线程上调用。
 */
class Notifier(
    private val context: Context,
    /** hostId → 电脑名（小字里写）。 */
    private val hostName: (String) -> String?,
    /** 这台电脑现在的实时状态：取事项所在会话的 agent 名字和工作目录。 */
    private val liveState: (String) -> HostLiveState? = { null },
    /** 审批按钮的令牌（一次有效）。 */
    private val tokens: ActionTokens = ActionTokens(),
) {
    private val manager = NotificationManagerCompat.from(context)

    /** 发出去的事项通知（按通知的 tag），提交时把它换成「正在提交」等样子要用。 */
    private val posted = HashMap<String, Attention>()

    init {
        createChannels(context)
    }

    fun apply(actions: List<NotificationAction>) = actions.forEach(::apply)

    private fun apply(action: NotificationAction) {
        when (action) {
            is NotificationAction.PostAttention -> postAttention(action.hostId, action.attention)
            is NotificationAction.CancelAttention -> cancelAttention(action.hostId, action.attentionId)
            is NotificationAction.PostTaskDone -> post(taskTag(action.hostId, action.sessionId), taskDone(action))
            is NotificationAction.CancelTaskDone -> manager.cancel(taskTag(action.hostId, action.sessionId), ID)
        }
    }

    private fun post(
        tag: String,
        notification: Notification,
    ) {
        if (!canPost(context)) return
        try {
            manager.notify(tag, ID, notification)
        } catch (_: SecurityException) {
            // 权限刚好在这一刻被用户收回
        }
    }

    /** 发出（或者原样换上新按钮重发）一个事项的通知。同一个事项的旧按钮一律作废。 */
    fun postAttention(
        hostId: String,
        attention: Attention,
    ) {
        val tag = attentionTag(hostId, attention.attentionId)
        tokens.revoke(hostId, attention.attentionId)
        posted[tag] = attention
        post(tag, attention(hostId, attention))
    }

    /** 按钮没用上（取消了解锁或确认）：通知还在就原样重发，换上新按钮；已经撤回了就不管。 */
    fun repost(
        hostId: String,
        attentionId: String,
    ) {
        posted[attentionTag(hostId, attentionId)]?.let { postAttention(hostId, it) }
    }

    fun cancelAttention(
        hostId: String,
        attentionId: String,
    ) {
        val tag = attentionTag(hostId, attentionId)
        tokens.revoke(hostId, attentionId)
        posted.remove(tag)
        manager.cancel(tag, ID)
    }

    /** 点了按钮、正在提交：去掉按钮，写「正在提交……」。 */
    fun showSubmitting(request: ActionRequest) = showStatus(request, context.getString(R.string.notification_action_submitting))

    /** 提交的结果（ADR 0018）：生效了、在别处处理了就撤回；没有提交、不确定就写在通知里，点它进事项页。 */
    fun showOutcome(
        request: ActionRequest,
        outcome: ActionOutcome,
    ) {
        when (outcome) {
            ActionOutcome.SUBMITTED, ActionOutcome.ELSEWHERE -> cancelAttention(request.hostId, request.attentionId)
            else -> outcomeText(request.hostId, outcome)?.let { showStatus(request, it) }
        }
    }

    /** 按了按钮以后的一句话（通知和 Toast 共用）；生效了为 null，不另外提示。 */
    fun outcomeText(
        hostId: String,
        outcome: ActionOutcome,
    ): String? =
        when (outcome) {
            ActionOutcome.SUBMITTED -> null
            ActionOutcome.ELSEWHERE -> context.getString(R.string.notification_action_elsewhere)
            ActionOutcome.OFFLINE ->
                context.getString(
                    R.string.notification_action_offline,
                    hostName(hostId) ?: context.getString(R.string.notification_this_computer),
                )
            ActionOutcome.UNCERTAIN -> context.getString(R.string.notification_action_uncertain)
            ActionOutcome.FAILED -> context.getString(R.string.notification_action_failed)
        }

    private fun showStatus(
        request: ActionRequest,
        text: String,
    ) {
        val tag = attentionTag(request.hostId, request.attentionId)
        // 通知已经撤回了（事项在别处处理掉、用户打开了这个会话）：不再把它发出来
        val attention = posted[tag] ?: return
        tokens.revoke(request.hostId, request.attentionId)
        post(
            tag,
            base(request.hostId, attention)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .build(),
        )
    }

    private fun attention(
        hostId: String,
        attention: Attention,
    ): Notification {
        val place = attentionPlace(liveState(hostId), attention.attentionId)
        val body = bodyOf(attention, place.cwd)
        val builder =
            base(hostId, attention, place.agent)
                .setContentText(body.first)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body.second))
        for (decision in notificationDecisions(attention)) {
            val action =
                NotificationCompat.Action
                    .Builder(
                        R.drawable.ic_notification,
                        context.getString(decisionLabel(decision)),
                        decide(hostId, attention.attentionId, decision),
                    )
                    // ADR 0018 的第一道：安卓 12 起系统要求先解锁才把点击交给 App（更早的版本忽略它，靠入口自己查）
                    .setAuthenticationRequired(true)
                    .build()
            builder.addAction(action)
        }
        if (attention.kind == AttentionKind.QUESTION) {
            builder.addAction(
                NotificationCompat.Action
                    .Builder(
                        R.drawable.ic_notification,
                        context.getString(R.string.notification_answer_unlocked),
                        openAttention(hostId, attention),
                    ).build(),
            )
        }
        return builder.build()
    }

    /** 事项通知共用的部分：标题、小字里的电脑名、锁屏上的公开版本（不带按钮）、点了进事项页。 */
    private fun base(
        hostId: String,
        attention: Attention,
        agent: String? = attentionPlace(liveState(hostId), attention.attentionId).agent,
    ): NotificationCompat.Builder {
        val public =
            NotificationCompat
                .Builder(context, CHANNEL_ATTENTION)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.notification_attention_public))
                .build()
        return NotificationCompat
            .Builder(context, CHANNEL_ATTENTION)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(titleOf(attention, agent))
            .setSubText(hostName(hostId))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            // 换成「正在提交」等样子时不再响一次
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setWhen(attention.createdAt)
            .setContentIntent(openAttention(hostId, attention))
    }

    private fun openAttention(
        hostId: String,
        attention: Attention,
    ) = open(NotificationTarget.AttentionPage(hostId, attention.attentionId))

    private fun taskDone(action: NotificationAction.PostTaskDone): Notification =
        NotificationCompat
            .Builder(context, CHANNEL_TASK_DONE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(withHost(context.getString(taskDoneTitle(action.result)), action.hostId))
            .setContentText(sessionDisplayTitle(action.title) ?: context.getString(R.string.sessions_untitled))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(open(NotificationTarget.SessionPage(action.hostId, action.sessionId)))
            .build()

    /** 「Claude Code 想运行命令」「DSH 需要你决定」；不知道 agent 时是「需要你批准」「需要你回答」。 */
    private fun titleOf(
        attention: Attention,
        agent: String?,
    ): String {
        val approval = attention.approval
        if (agent == null) {
            return context.getString(if (approval == null) R.string.attention_question_title else R.string.attention_approval_title)
        }
        val verb =
            when {
                approval == null -> context.getString(R.string.attention_decide)
                else ->
                    when (approvalAction(approval.toolName)) {
                        ApprovalAction.RUN -> context.getString(R.string.attention_run)
                        ApprovalAction.EDIT -> context.getString(R.string.attention_edit)
                        ApprovalAction.OTHER -> context.getString(R.string.attention_use, approval.toolName)
                    }
            }
        return context.getString(R.string.notification_agent_title, agent, verb)
    }

    /**
     * 正文：收起时一行（命令、文件或问题），展开后是命令、命令的说明、在哪个目录，以及命中的危险写法各一句后果
     * （通知里画不了划线，只写说明；只是提示，不判断安不安全）。
     */
    private fun bodyOf(
        attention: Attention,
        cwd: String?,
    ): Pair<String, String> {
        val approval = attention.approval
        if (approval == null) {
            val question =
                attention.question
                    ?.questions
                    ?.firstOrNull()
                    ?.question ?: context.getString(R.string.notification_attention_public)
            return question to question
        }
        val notice = approvalNotice(approval, cwd)
        val main =
            notice.target ?: approval.reason.ifBlank { approval.summary ?: context.getString(R.string.attention_tool, approval.toolName) }
        val lines = mutableListOf(main)
        notice.description?.let { lines += it }
        if (notice.action == ApprovalAction.RUN && cwd != null) lines += context.getString(R.string.attention_in_dir, displayDirectory(cwd))
        for ((rule, token) in notice.dangers) {
            lines +=
                context.getString(R.string.notification_danger, context.getString(dangerTemplate(rule), token))
        }
        return main.lineSequence().first() to lines.joinToString("\n")
    }

    @StringRes
    private fun decisionLabel(decision: ApprovalDecision): Int =
        when (decision) {
            ApprovalDecision.ALLOW -> R.string.attention_allow
            ApprovalDecision.ALLOW_ALWAYS -> R.string.attention_allow_always
            ApprovalDecision.REJECT -> R.string.attention_reject
        }

    /**
     * 审批按钮（ADR 0018）：打开不对外开放的 [NotificationActionActivity]。Intent 里只有一个一次有效的令牌，
     * 放在 data 里，每个按钮的 PendingIntent 因此各不相同（只差 extras 的 PendingIntent 会被系统当成同一个）。
     */
    private fun decide(
        hostId: String,
        attentionId: String,
        decision: ApprovalDecision,
    ): PendingIntent {
        val token = tokens.issue(ActionRequest(hostId, attentionId, decision))
        val intent =
            Intent(context, NotificationActionActivity::class.java)
                .setData(Uri.fromParts(ACTION_SCHEME, token, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun withHost(
        title: String,
        hostId: String,
    ): String = hostName(hostId)?.let { context.getString(R.string.notification_title_with_host, title, it) } ?: title

    private fun open(target: NotificationTarget): PendingIntent {
        val token = NotificationTargets.tokenFor(target)
        val intent =
            Intent(context, MainActivity::class.java)
                .setAction(NotificationTargets.ACTION_OPEN)
                .putExtra(NotificationTargets.EXTRA_TOKEN, token)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        // 显式 Intent，不可修改（FLAG_IMMUTABLE），其他 App 拿到也改不了目标
        return PendingIntent.getActivity(
            context,
            token.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    companion object {
        const val CHANNEL_ATTENTION = "attention"

        /** 安静地提醒、不响铃（设计规格第 13 条）。原来响铃的渠道 [OLD_CHANNEL_TASK_DONE] 已删掉：渠道的重要性建好后改不了。 */
        const val CHANNEL_TASK_DONE = "task_done_quiet"

        private const val OLD_CHANNEL_TASK_DONE = "task_done"
        const val CHANNEL_LINK = "link"
        private const val ID = 1

        /** 审批按钮的 Intent 的 data：`kite-action:<令牌>`。 */
        const val ACTION_SCHEME = "kite-action"

        private fun attentionTag(
            hostId: String,
            attentionId: String,
        ) = "attention:$hostId:$attentionId"

        private fun taskTag(
            hostId: String,
            sessionId: String,
        ) = "task:$hostId:$sessionId"

        /** Android 13 起发通知需要权限。 */
        fun canPost(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        fun createChannels(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.deleteNotificationChannel(OLD_CHANNEL_TASK_DONE)
            manager.createNotificationChannels(
                listOf(
                    NotificationChannel(
                        CHANNEL_ATTENTION,
                        context.getString(R.string.channel_attention),
                        NotificationManager.IMPORTANCE_HIGH,
                    ).apply { description = context.getString(R.string.channel_attention_description) },
                    NotificationChannel(
                        CHANNEL_TASK_DONE,
                        context.getString(R.string.channel_task_done),
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply { description = context.getString(R.string.channel_task_done_description) },
                    NotificationChannel(
                        CHANNEL_LINK,
                        context.getString(R.string.channel_link),
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply {
                        description = context.getString(R.string.channel_link_description)
                        setShowBadge(false)
                    },
                ),
            )
        }
    }
}

/** 运行结束通知的标题：跟着这一轮的真实结果走，不把「运行结束」说成「完成」。 */
@StringRes
fun taskDoneTitle(result: TurnResult?): Int =
    when (result) {
        TurnResult.FAILED -> R.string.notification_turn_failed
        TurnResult.STOPPED -> R.string.notification_turn_stopped
        TurnResult.INTERRUPTED -> R.string.notification_turn_interrupted
        TurnResult.COMPLETED, TurnResult.OTHER, TurnResult.UNKNOWN, null -> R.string.notification_turn_ended
    }
