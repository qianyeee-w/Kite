package io.github.qianyeeew.kite.ui.attention

import io.github.qianyeeew.kite.data.api.Approval
import io.github.qianyeeew.kite.data.api.Attention
import io.github.qianyeeew.kite.data.api.AttentionKind
import io.github.qianyeeew.kite.data.live.HostLiveState
import io.github.qianyeeew.kite.ui.chat.ChangeHunk
import io.github.qianyeeew.kite.ui.chat.DiffKind
import io.github.qianyeeew.kite.ui.chat.DiffLine
import io.github.qianyeeew.kite.ui.chat.FileChange
import io.github.qianyeeew.kite.ui.chat.TRUNCATION_MARK
import io.github.qianyeeew.kite.ui.chat.fileName
import io.github.qianyeeew.kite.ui.chat.lineDiff
import io.github.qianyeeew.kite.ui.chat.lines
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** 有待处理事项时，会话页底部的输入框怎么配合（设计规格 6.3、7.4、7.5）。 */
sealed interface ComposerAttention {
    /** 没有事项，照常发消息。 */
    data object None : ComposerAttention

    /**
     * 有审批在等。DSH 停在这里等审批，这时发的消息不会改变这次审批（用户确认过的行为），所以输入框不可用，
     * 只保留停止。
     */
    data class Approval(
        val attention: Attention,
    ) : ComposerAttention

    /** 只有一个问题的提问：输入框里写的就是自己的答案，作为 `custom` 提交。 */
    data class Answer(
        val attention: Attention,
        val questionId: String,
    ) : ComposerAttention

    /** 有多个问题的提问：每题下面有自己的输入框，底部输入框暂时不可用，免得不知道答的是哪一题。 */
    data class AnswerAbove(
        val attention: Attention,
    ) : ComposerAttention
}

/** 按最早的那个事项决定（面板也按这个顺序排）。 */
fun composerAttention(pending: List<Attention>): ComposerAttention {
    val first = pending.firstOrNull() ?: return ComposerAttention.None
    return when {
        first.kind == AttentionKind.APPROVAL -> ComposerAttention.Approval(first)
        first.kind == AttentionKind.QUESTION -> {
            val questions = first.question?.questions.orEmpty()
            when (questions.size) {
                0 -> ComposerAttention.None
                1 -> ComposerAttention.Answer(first, questions.single().id)
                else -> ComposerAttention.AnswerAbove(first)
            }
        }
        else -> ComposerAttention.None
    }
}

/** 审批面板第一行写的是什么事（设计规格 7.4）。 */
enum class ApprovalAction { RUN, EDIT, OTHER }

fun approvalAction(toolName: String): ApprovalAction =
    when (toolName) {
        "bash", "pwsh" -> ApprovalAction.RUN
        "edit", "write" -> ApprovalAction.EDIT
        else -> ApprovalAction.OTHER
    }

/**
 * 审批面板第二行：命令或文件。插件没能找到对应的工具调用（`input` 为 null，协议 5.3）或者参数里没有这一项时为 null，
 * 面板改为显示审批的 `reason`。
 */
fun approvalTarget(approval: Approval): String? {
    val input = approval.input ?: return null
    val key =
        when (approvalAction(approval.toolName)) {
            ApprovalAction.RUN -> "command"
            ApprovalAction.EDIT -> "file_path"
            ApprovalAction.OTHER -> return null
        }
    return input.string(key)?.takeIf { it.isNotBlank() }
}

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

/**
 * 审批改文件时要做的改动（还没改，设计规格「会话：审批改文件」）：`edit` 是改动前后的对比，`write` 是写入的全部内容。
 * 参数里没有路径或内容时为 null。插件截断过的参数（protocol.md 5.2）对比不完整，不给行数。
 */
fun approvalChange(approval: Approval): FileChange? {
    if (approvalAction(approval.toolName) != ApprovalAction.EDIT) return null
    val input = approval.input ?: return null
    val path = input.string("file_path")?.takeIf { it.isNotBlank() } ?: return null
    val hunk =
        if (approval.toolName == "edit") {
            val old = input.string("old_string") ?: return null
            val new = input.string("new_string") ?: return null
            ChangeHunk(lineDiff(old, new), clipped = isClippedInput(old) || isClippedInput(new))
        } else {
            val content = input.string("content") ?: return null
            ChangeHunk(if (content.isEmpty()) emptyList() else lines(content).map { DiffLine(DiffKind.ADDED, it) }, isClippedInput(content))
        }
    val added = hunk.lines.count { it.kind == DiffKind.ADDED }
    val removed = hunk.lines.count { it.kind == DiffKind.REMOVED }
    return FileChange(path, fileName(path), added.takeUnless { hunk.clipped }, removed.takeUnless { hunk.clipped }, listOf(hunk))
}

/** 插件截断的字符串：截到上限再加一个省略号（protocol.md 5.2）。 */
private fun isClippedInput(text: String) = text.length > TOOL_INPUT_STRING_LIMIT && text.endsWith(TRUNCATION_MARK)

private const val TOOL_INPUT_STRING_LIMIT = 2_000

/** 票据上的改动预览：改了的行（不含没变的上下文）里的前几行，[more] 是剩下的行数。 */
data class ChangePreview(
    val lines: List<DiffLine>,
    val more: Int,
    /** 参数被截断过，后面还有看不到的内容。 */
    val clipped: Boolean,
)

fun changePreview(change: FileChange): ChangePreview {
    val changed = change.hunks.flatMap { hunk -> hunk.lines.filter { it.kind != DiffKind.CONTEXT } }
    return ChangePreview(
        lines = changed.take(APPROVAL_PREVIEW_LINES),
        more = (changed.size - APPROVAL_PREVIEW_LINES).coerceAtLeast(0),
        clipped = change.hunks.any { it.clipped },
    )
}

/** 票据上最多预览几行改动（设计规格：最多 4 行，「看全部」进看改动）。 */
const val APPROVAL_PREVIEW_LINES = 4

/** 显示用的目录：Linux、macOS 的家目录写成 `~`（`/home/me/code/kite` → `~/code/kite`）。 */
fun displayDirectory(path: String): String {
    val home = HOME_PREFIX.find(path)?.value ?: return path
    return "~" + path.substring(home.length)
}

private val HOME_PREFIX = Regex("^(/home/[^/]+|/Users/[^/]+)(?=/|$)")

/**
 * 从通知点进一个事项时打开哪个会话：事项自己的会话，或者在会话摘要里列出了它的会话（子代理发起的事项挂在父会话上）。
 * 都不在会话列表里（例如还没连上、事项已经结束）时为 null，改用独立的处理页。
 */
fun attentionSession(
    host: HostLiveState?,
    attentionId: String,
): String? {
    if (host == null) return null
    val attention = host.attention[attentionId]
    if (attention != null && host.sessions.containsKey(attention.sessionId)) return attention.sessionId
    return host.sessions.values
        .firstOrNull { session -> session.attention.any { it.attentionId == attentionId } }
        ?.sessionId
}

/**
 * 当前这一组待处理事项的标识：用来判断用户收起的是不是还是同一批事项。
 * 只要有新事项进来，或者前面的事项在别处处理掉了，标识就会改变，弹窗自动重新展开。
 */
fun attentionCollapseKey(pending: List<Attention>): String? = pending.takeIf { it.isNotEmpty() }?.joinToString("\u0000") { it.attentionId }

/**
 * 票据收起成一行时跟在标题后面的简短对象（单行省略）：
 * - 运行命令：命令的第一条非空行；
 * - 修改／写入文件：文件名（不含前面的长路径）；
 * - 没有工具参数的其他审批：`reason` 或 `summary` 的第一条非空行；
 * - 提问：第一个问题的题目。
 */
fun collapsedAttentionDetail(attention: Attention): String? =
    when (attention.kind) {
        AttentionKind.APPROVAL -> {
            val approval = attention.approval ?: return null
            val target = approvalTarget(approval)
            when {
                target != null && approvalAction(approval.toolName) == ApprovalAction.EDIT -> fileName(target)
                target != null -> firstNonBlankLine(target)
                else -> firstNonBlankLine(approval.reason.ifBlank { approval.summary.orEmpty() })
            }
        }
        AttentionKind.QUESTION ->
            attention.question
                ?.questions
                ?.firstOrNull()
                ?.question
                ?.let(::firstNonBlankLine)
        else -> null
    }

/** 收起的那一行里，[collapsedAttentionDetail] 是不是命令或文件名（用等宽字显示）。 */
fun isCollapsedDetailCode(attention: Attention): Boolean =
    attention.kind == AttentionKind.APPROVAL && attention.approval?.let(::approvalTarget) != null

private fun firstNonBlankLine(text: String): String? =
    text
        .lineSequence()
        .firstOrNull { it.isNotBlank() }
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
