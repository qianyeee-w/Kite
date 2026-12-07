package io.github.qianyeeew.kite.service

import io.github.qianyeeew.kite.data.api.ApiException
import io.github.qianyeeew.kite.data.api.Approval
import io.github.qianyeeew.kite.data.api.ApprovalDecision
import io.github.qianyeeew.kite.data.api.Attention
import io.github.qianyeeew.kite.data.api.AttentionAnswer
import io.github.qianyeeew.kite.data.api.ErrorCode
import io.github.qianyeeew.kite.data.live.HostLiveState
import io.github.qianyeeew.kite.data.live.LinkStatus
import io.github.qianyeeew.kite.data.live.OfflineException
import io.github.qianyeeew.kite.ui.attention.ApprovalAction
import io.github.qianyeeew.kite.ui.attention.AttentionResponder
import io.github.qianyeeew.kite.ui.attention.DangerRule
import io.github.qianyeeew.kite.ui.attention.approvalAction
import io.github.qianyeeew.kite.ui.attention.approvalDangers
import io.github.qianyeeew.kite.ui.attention.approvalTarget
import io.github.qianyeeew.kite.ui.attention.attentionSession
import io.github.qianyeeew.kite.ui.attention.shortDangerToken
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.UUID

// ---------------------------------------------------------------------------
// 通知里直接审批（ADR 0018，docs/plans/notification-actions.md）：不碰安卓 API 的部分，都有 JVM 测试。
// ---------------------------------------------------------------------------

/** 通知按钮要做的事：哪台电脑上的哪个审批，允许、以后都允许还是拒绝。 */
data class ActionRequest(
    val hostId: String,
    val attentionId: String,
    val decision: ApprovalDecision,
)

/** 用令牌取按钮要做的事的结果。 */
sealed interface TakenAction {
    data class Fresh(
        val request: ActionRequest,
    ) : TakenAction

    /** 这个令牌用过了，或者同一个事项的另一个按钮已经点过（重复点击）。什么都不做。 */
    data object Used : TakenAction

    /** 不认识的令牌：伪造的，或者进程重启前发出的。不提交，只打开 Kite。 */
    data object Unknown : TakenAction
}

/**
 * 通知按钮的令牌（ADR 0018）。按钮的 Intent 里只有令牌，它对应的事只记在这个进程的内存里，**用一次就作废**；
 * 一个事项的几个按钮一起作废：点了「允许」以后，同一条通知上的「拒绝」也不再有效。
 */
class ActionTokens(
    private val max: Int = MAX,
) {
    private val live = LinkedHashMap<String, ActionRequest>()

    /** 作废了的令牌，用来把重复点击（[TakenAction.Used]）和不认识的令牌（[TakenAction.Unknown]）分开。 */
    private val spent = LinkedHashSet<String>()

    /** 发一个新令牌。 */
    @Synchronized
    fun issue(request: ActionRequest): String =
        UUID.randomUUID().toString().also { token ->
            live[token] = request
            while (live.size > max) spend(live.keys.first())
        }

    /** 取出令牌对应的事，同时作废它和同一个事项的其他按钮。 */
    @Synchronized
    fun take(token: String?): TakenAction {
        if (token.isNullOrEmpty()) return TakenAction.Unknown
        val request = live[token] ?: return if (token in spent) TakenAction.Used else TakenAction.Unknown
        revokeWhere { it.hostId == request.hostId && it.attentionId == request.attentionId }
        return TakenAction.Fresh(request)
    }

    /** 这个事项的通知换掉或撤回了：旧按钮一律作废。 */
    @Synchronized
    fun revoke(
        hostId: String,
        attentionId: String,
    ) = revokeWhere { it.hostId == hostId && it.attentionId == attentionId }

    private fun revokeWhere(predicate: (ActionRequest) -> Boolean) {
        live
            .filterValues(predicate)
            .keys
            .toList()
            .forEach(::spend)
    }

    private fun spend(token: String) {
        live.remove(token)
        spent += token
        while (spent.size > max) spent.remove(spent.first())
    }

    private companion object {
        const val MAX = 256
    }
}

/**
 * 入口的解锁检查（ADR 0018 的第二道，所有安卓版本都做；安卓 8–11 没有系统的那一道，靠的就是它）。
 *
 * 没锁着才往下走；锁着就请用户解锁，**解锁成功、并且确实不再锁着**才往下走。取消、出错、回调重复都只调用一次 refuse，
 * 不发任何请求。
 */
class NotificationActionGate(
    private val isLocked: () -> Boolean,
    private val requestUnlock: (onResult: (unlocked: Boolean) -> Unit) -> Unit,
) {
    fun pass(
        proceed: () -> Unit,
        refuse: () -> Unit,
    ) {
        if (!isLocked()) {
            proceed()
            return
        }
        var answered = false
        requestUnlock { unlocked ->
            if (answered) return@requestUnlock
            answered = true
            if (unlocked && !isLocked()) proceed() else refuse()
        }
    }
}

/** 按了通知按钮以后的结果。 */
enum class ActionOutcome {
    /** 电脑收下了这台手机的决定。 */
    SUBMITTED,

    /** 解锁前后已经在别处处理掉了（实时状态里没有了、`409 ATTENTION_RESOLVED`、`404`），这次没有提交。 */
    ELSEWHERE,

    /** 这台电脑不在线，没有提交，之后也不会自动提交。 */
    OFFLINE,

    /** 请求发出去以后没收到回应，可能已经送到。不重试。 */
    UNCERTAIN,

    /** 其他错误，没有生效。 */
    FAILED,
}

/**
 * 解锁以后核对再提交（ADR 0018）：这台电脑在线、实时状态里还有这个事项，才调用 `POST /v1/attention/{id}/answer`。
 * 不重试，也不把决定存起来等联网以后再交。
 */
class NotificationActionSubmitter(
    private val states: () -> Map<String, HostLiveState>,
    private val responder: (hostId: String) -> AttentionResponder,
) {
    suspend fun submit(request: ActionRequest): ActionOutcome {
        val host = states()[request.hostId]
        if (host?.status !is LinkStatus.Online) return ActionOutcome.OFFLINE
        val attention = host.attention[request.attentionId] ?: return ActionOutcome.ELSEWHERE
        if (request.decision !in attention.approval?.decisions.orEmpty()) return ActionOutcome.FAILED
        return try {
            responder(request.hostId).answer(request.attentionId, AttentionAnswer.Decision(request.decision))
            ActionOutcome.SUBMITTED
        } catch (_: OfflineException) {
            ActionOutcome.OFFLINE
        } catch (e: ApiException) {
            outcomeOf(e)
        }
    }
}

internal fun outcomeOf(error: ApiException): ActionOutcome =
    when (error) {
        is ApiException.Http ->
            if (error.code == ErrorCode.ATTENTION_RESOLVED ||
                error.status == HTTP_NOT_FOUND
            ) {
                ActionOutcome.ELSEWHERE
            } else {
                ActionOutcome.FAILED
            }
        is ApiException.Network -> if (error.maybeDelivered) ActionOutcome.UNCERTAIN else ActionOutcome.OFFLINE
        // 2xx 但看不懂：电脑多半已经收下了
        is ApiException.BadResponse -> ActionOutcome.UNCERTAIN
        // 握手时就拒绝了，请求没有发出
        is ApiException.FingerprintMismatch -> ActionOutcome.FAILED
    }

private const val HTTP_NOT_FOUND = 404

/** 通知上的按钮，从左到右：「拒绝」「允许」，agent 提供时最后是「以后都允许」。提问没有决定按钮。 */
fun notificationDecisions(attention: Attention): List<ApprovalDecision> {
    val offered = attention.approval?.decisions ?: return emptyList()
    return listOf(ApprovalDecision.REJECT, ApprovalDecision.ALLOW, ApprovalDecision.ALLOW_ALWAYS).filter { it in offered }
}

/** 事项所在的会话给通知的两样东西：标题的主语（agent 的名字）和查危险写法用的工作目录。 */
data class AttentionPlace(
    val agent: String?,
    val cwd: String?,
)

/** 事项自己的会话，或者摘要里挂着它的会话（子代理的事项）；都找不到时 agent 用电脑的默认 agent，不知道工作目录。 */
fun attentionPlace(
    host: HostLiveState?,
    attentionId: String,
): AttentionPlace {
    if (host == null) return AttentionPlace(null, null)
    val session = attentionSession(host, attentionId)?.let { host.sessions[it] }
    return AttentionPlace(host.agentOf(session)?.name, session?.cwd?.takeIf { it.isNotBlank() })
}

/** 审批通知的正文（画板 Notify）：命令或文件、命令的说明、命中的危险写法（每条规则一句，带命中的那段字）。 */
data class ApprovalNotice(
    val action: ApprovalAction,
    /** 命令或文件；插件没找到对应的工具调用时为 null，正文改写审批的 `reason`。 */
    val target: String?,
    /** 运行命令时 agent 写的说明（参数里的 `description`）。 */
    val description: String?,
    val dangers: List<Pair<DangerRule, String>>,
)

fun approvalNotice(
    approval: Approval,
    cwd: String?,
): ApprovalNotice {
    val action = approvalAction(approval.toolName)
    val target = approvalTarget(approval)
    val description =
        (approval.input?.get("description") as? JsonPrimitive)
            ?.takeIf { it.isString && action == ApprovalAction.RUN }
            ?.contentOrNull
            ?.takeIf { it.isNotBlank() }
    val dangers =
        if (target == null) {
            emptyList()
        } else {
            approvalDangers(approval, cwd).groupBy { it.rule }.map { (rule, hits) ->
                val first = hits.first()
                rule to shortDangerToken(target.substring(first.start.coerceIn(0, target.length), first.end.coerceIn(0, target.length)))
            }
        }
    return ApprovalNotice(action, target, description, dangers)
}
