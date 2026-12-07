package io.github.qianyeeew.kite.service

import io.github.qianyeeew.kite.data.api.AgentInfo
import io.github.qianyeeew.kite.data.api.ApiException
import io.github.qianyeeew.kite.data.api.Approval
import io.github.qianyeeew.kite.data.api.ApprovalDecision
import io.github.qianyeeew.kite.data.api.ApprovalDecision.ALLOW
import io.github.qianyeeew.kite.data.api.ApprovalDecision.ALLOW_ALWAYS
import io.github.qianyeeew.kite.data.api.ApprovalDecision.REJECT
import io.github.qianyeeew.kite.data.api.Attention
import io.github.qianyeeew.kite.data.api.AttentionAnswer
import io.github.qianyeeew.kite.data.api.AttentionKind
import io.github.qianyeeew.kite.data.api.AttentionRef
import io.github.qianyeeew.kite.data.api.ErrorCode
import io.github.qianyeeew.kite.data.api.Question
import io.github.qianyeeew.kite.data.api.QuestionSet
import io.github.qianyeeew.kite.data.api.SessionSummary
import io.github.qianyeeew.kite.data.host.HostAddress
import io.github.qianyeeew.kite.data.live.HostLiveState
import io.github.qianyeeew.kite.data.live.LinkStatus
import io.github.qianyeeew.kite.data.live.OfflineException
import io.github.qianyeeew.kite.data.live.OfflineReason
import io.github.qianyeeew.kite.ui.attention.ApprovalAction
import io.github.qianyeeew.kite.ui.attention.AttentionResponder
import io.github.qianyeeew.kite.ui.attention.DangerRule
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * 通知里直接审批（ADR 0018，docs/plans/notification-actions.md 第 4 节）：一次有效的令牌、入口的解锁检查、
 * 解锁后的核对和提交、通知上的按钮和正文。roadmap 第 3 节要求的反向用例都标了【反向】。
 */
class NotificationActionsTest {
    private val online = LinkStatus.Online(HostAddress("192.168.1.5", 3190))
    private val allowA1 = ActionRequest("h1", "a1", ALLOW)

    // ---------------------------------------------------------------- 令牌

    @Test
    fun aTokenWorksOnceAndTakesTheOtherButtonsOfTheSameItemWithIt() {
        val tokens = ActionTokens()
        val allow = tokens.issue(allowA1)
        val reject = tokens.issue(ActionRequest("h1", "a1", REJECT))
        val other = tokens.issue(ActionRequest("h1", "a2", ALLOW))
        assertNotEquals(allow, reject)
        assertEquals(TakenAction.Fresh(allowA1), tokens.take(allow))
        // 【反向】重复点击：同一个按钮、同一条通知上的另一个按钮都不再有效
        assertEquals(TakenAction.Used, tokens.take(allow))
        assertEquals(TakenAction.Used, tokens.take(reject))
        // 别的事项不受影响
        assertEquals(TakenAction.Fresh(ActionRequest("h1", "a2", ALLOW)), tokens.take(other))
    }

    @Test
    fun forgedOrStaleTokensAreUnknown() {
        val tokens = ActionTokens()
        tokens.issue(allowA1)
        // 【反向】伪造的令牌、空令牌、进程重启前的令牌（新的令牌表里没有）：不认识，不提交
        assertEquals(TakenAction.Unknown, tokens.take("00000000-0000-0000-0000-000000000000"))
        assertEquals(TakenAction.Unknown, tokens.take(null))
        assertEquals(TakenAction.Unknown, tokens.take(""))
        val before = ActionTokens().issue(allowA1)
        assertEquals(TakenAction.Unknown, tokens.take(before))
    }

    @Test
    fun replacingOrWithdrawingTheNotificationRevokesItsButtons() {
        val tokens = ActionTokens()
        val old = tokens.issue(allowA1)
        tokens.revoke("h1", "a1")
        assertEquals(TakenAction.Used, tokens.take(old))
        val fresh = tokens.issue(allowA1)
        assertEquals(TakenAction.Fresh(allowA1), tokens.take(fresh))
    }

    @Test
    fun theTokenTableIsBounded() {
        val tokens = ActionTokens(max = 3)
        val first = tokens.issue(ActionRequest("h1", "a0", ALLOW))
        repeat(3) { tokens.issue(ActionRequest("h1", "a${it + 1}", ALLOW)) }
        assertEquals(TakenAction.Used, tokens.take(first))
    }

    // ---------------------------------------------------------------- 解锁

    /** 记下请求解锁的次数，由测试决定解锁的结果。 */
    private class FakeLock(
        var locked: Boolean,
    ) {
        var requests = 0
        var answer: ((Boolean) -> Unit)? = null

        fun gate() =
            NotificationActionGate(isLocked = { locked }, requestUnlock = { onResult ->
                requests++
                answer = onResult
            })
    }

    private class Calls {
        var proceeded = 0
        var refused = 0
    }

    private fun NotificationActionGate.run(calls: Calls) = pass(proceed = { calls.proceeded++ }, refuse = { calls.refused++ })

    @Test
    fun unlockedGoesStraightThrough() {
        val lock = FakeLock(locked = false)
        val calls = Calls()
        lock.gate().run(calls)
        assertEquals(1, calls.proceeded)
        assertEquals(0, lock.requests)
    }

    @Test
    fun lockedAsksToUnlockAndProceedsOnlyAfterItSucceeded() {
        val lock = FakeLock(locked = true)
        val calls = Calls()
        lock.gate().run(calls)
        // 【反向】锁着的时候：只请求解锁，什么都没有往下走
        assertEquals(1, lock.requests)
        assertEquals(0, calls.proceeded)
        lock.locked = false
        lock.answer!!(true)
        assertEquals(1, calls.proceeded)
        assertEquals(0, calls.refused)
    }

    @Test
    fun cancellingTheUnlockSubmitsNothing() {
        val lock = FakeLock(locked = true)
        val calls = Calls()
        lock.gate().run(calls)
        // 【反向】用户取消解锁（或者出错）：不往下走
        lock.answer!!(false)
        assertEquals(0, calls.proceeded)
        assertEquals(1, calls.refused)
        // 回调重复也只算一次
        lock.locked = false
        lock.answer!!(true)
        assertEquals(0, calls.proceeded)
        assertEquals(1, calls.refused)
    }

    @Test
    fun aReportedUnlockWhileStillLockedIsRefused() {
        val lock = FakeLock(locked = true)
        val calls = Calls()
        lock.gate().run(calls)
        // 【反向】回调说解锁成功，但其实还锁着：不信它
        lock.answer!!(true)
        assertEquals(0, calls.proceeded)
        assertEquals(1, calls.refused)
    }

    // ---------------------------------------------------------------- 核对和提交

    private class FakeResponder(
        private val error: Exception? = null,
    ) : AttentionResponder {
        val answers = mutableListOf<Pair<String, AttentionAnswer>>()

        override suspend fun answer(
            attentionId: String,
            answer: AttentionAnswer,
        ) {
            answers += attentionId to answer
            error?.let { throw it }
        }
    }

    private fun approval(
        id: String = "a1",
        choices: List<String>? = null,
        input: Map<String, String> = mapOf("command" to "npm test"),
    ) = Attention(
        id,
        "s1",
        AttentionKind.APPROVAL,
        approval = Approval("bash", input = JsonObject(input.mapValues { JsonPrimitive(it.value) }), choices = choices),
        createdAt = 1,
    )

    private fun host(
        vararg attention: Attention,
        status: LinkStatus = online,
    ) = HostLiveState(status, attention = attention.associateBy { it.attentionId })

    private fun submitter(
        states: Map<String, HostLiveState>,
        responder: FakeResponder,
    ) = NotificationActionSubmitter(states = { states }, responder = { responder })

    @Test
    fun pendingOnAnOnlineComputerIsSubmittedOnce() =
        runTest {
            val responder = FakeResponder()
            assertEquals(ActionOutcome.SUBMITTED, submitter(mapOf("h1" to host(approval())), responder).submit(allowA1))
            assertEquals(listOf("a1" to AttentionAnswer.Decision(ALLOW)), responder.answers)
        }

    @Test
    fun resolvedWhileUnlockingIsNotSubmitted() =
        runTest {
            val responder = FakeResponder()
            // 【反向】解锁期间电脑上已经处理掉了：在线的实时状态里没有它了，不发请求
            assertEquals(ActionOutcome.ELSEWHERE, submitter(mapOf("h1" to host()), responder).submit(allowA1))
            assertEquals(emptyList<Any>(), responder.answers)
        }

    @Test
    fun offlineIsNotSubmittedAndNotQueued() =
        runTest {
            val responder = FakeResponder()
            var states = mapOf("h1" to host(approval(), status = LinkStatus.Offline(OfflineReason.DISCONNECTED, 1_000)))
            val submitter = NotificationActionSubmitter(states = { states }, responder = { responder })
            // 【反向】电脑不在线（断开、重连中、要重新配对、没有这台电脑）：不发请求
            assertEquals(ActionOutcome.OFFLINE, submitter.submit(allowA1))
            states = mapOf("h1" to host(approval(), status = LinkStatus.Connecting))
            assertEquals(ActionOutcome.OFFLINE, submitter.submit(allowA1))
            states = emptyMap()
            assertEquals(ActionOutcome.OFFLINE, submitter.submit(allowA1))
            // 【反向】电脑重新上线以后也没有请求：决定没有被存起来
            states = mapOf("h1" to host(approval()))
            assertEquals(emptyList<Any>(), responder.answers)
            // 连接在核对之后、提交之前断开
            assertEquals(ActionOutcome.OFFLINE, submitter(states, FakeResponder(OfflineException())).submit(allowA1))
        }

    @Test
    fun concurrentHandlingFollowsTheProtocol() =
        runTest {
            val states = mapOf("h1" to host(approval()))
            val resolved = ApiException.Http(409, ErrorCode.ATTENTION_RESOLVED, null)
            // 【反向】提交的同时在别处处理了：409，不重试
            val responder = FakeResponder(resolved)
            assertEquals(ActionOutcome.ELSEWHERE, submitter(states, responder).submit(allowA1))
            assertEquals(1, responder.answers.size)
            assertEquals(
                ActionOutcome.ELSEWHERE,
                submitter(states, FakeResponder(ApiException.Http(404, ErrorCode.NOT_FOUND, null))).submit(allowA1),
            )
            assertEquals(
                ActionOutcome.FAILED,
                submitter(states, FakeResponder(ApiException.Http(400, ErrorCode.UNKNOWN, null))).submit(allowA1),
            )
        }

    @Test
    fun aLostResponseIsUncertainAndNotRetried() =
        runTest {
            val states = mapOf("h1" to host(approval()))
            val responder = FakeResponder(ApiException.Network(IOException("reset")))
            // 【反向】请求发出后网络断了：可能已经送到，不重试
            assertEquals(ActionOutcome.UNCERTAIN, submitter(states, responder).submit(allowA1))
            assertEquals(1, responder.answers.size)
            assertEquals(ActionOutcome.OFFLINE, outcomeOf(ApiException.Network(IOException("refused"), maybeDelivered = false)))
            assertEquals(ActionOutcome.UNCERTAIN, outcomeOf(ApiException.BadResponse("x")))
            assertEquals(ActionOutcome.FAILED, outcomeOf(ApiException.FingerprintMismatch(IOException("pin"))))
        }

    @Test
    fun allowAlwaysIsOnlySubmittedWhenTheApprovalOffersIt() =
        runTest {
            val always = ActionRequest("h1", "a1", ALLOW_ALWAYS)
            val responder = FakeResponder()
            // 【反向】审批没给这一项（DSH）：不发
            assertEquals(ActionOutcome.FAILED, submitter(mapOf("h1" to host(approval())), responder).submit(always))
            assertEquals(emptyList<Any>(), responder.answers)
            val offered = approval(choices = listOf("allow", "allow-always", "reject"))
            assertEquals(ActionOutcome.SUBMITTED, submitter(mapOf("h1" to host(offered)), responder).submit(always))
            assertEquals(listOf("a1" to AttentionAnswer.Decision(ALLOW_ALWAYS)), responder.answers)
        }

    // ---------------------------------------------------------------- 通知上的按钮和正文

    @Test
    fun buttonsAreRejectAllowAndAllowAlwaysWhenOffered() {
        assertEquals(listOf(REJECT, ALLOW), notificationDecisions(approval()))
        assertEquals(
            listOf(REJECT, ALLOW, ALLOW_ALWAYS),
            notificationDecisions(approval(choices = listOf("allow-always", "allow", "reject"))),
        )
        val question =
            Attention(
                "q1",
                "s1",
                AttentionKind.QUESTION,
                question = QuestionSet(listOf(Question("q", "迁移前要先备份吗？"))),
                createdAt = 1,
            )
        assertEquals(emptyList<ApprovalDecision>(), notificationDecisions(question))
    }

    @Test
    fun theAgentAndDirectoryComeFromTheItemsSession() {
        val agents = listOf(AgentInfo("claude-code", "Claude Code"), AgentInfo("antigravity", "Antigravity"))
        val sessions =
            mapOf(
                "s1" to SessionSummary("s1", cwd = "/home/me/code/kite", agent = "antigravity", updatedAt = 1),
                "parent" to
                    SessionSummary(
                        "parent",
                        cwd = "/srv/app",
                        agent = "claude-code",
                        attention = listOf(AttentionRef("sub")),
                        updatedAt = 1,
                    ),
            )
        val host =
            HostLiveState(
                online,
                sessions = sessions,
                attention = mapOf("a1" to approval(), "sub" to approval(id = "sub").copy(sessionId = "subagent")),
                agents = agents,
            )
        assertEquals(AttentionPlace("Antigravity", "/home/me/code/kite"), attentionPlace(host, "a1"))
        // 子代理的事项挂在父会话上
        assertEquals(AttentionPlace("Claude Code", "/srv/app"), attentionPlace(host, "sub"))
        // 找不到会话：默认 agent，不知道目录
        assertEquals(AttentionPlace("Claude Code", null), attentionPlace(host, "nope"))
        assertEquals(AttentionPlace(null, null), attentionPlace(null, "a1"))
    }

    @Test
    fun theBodyCarriesTheCommandItsDescriptionAndDangerConsequences() {
        val notice =
            approvalNotice(
                approval(input = mapOf("command" to "git push --force origin release", "description" to "发布 v0.2 安装包")).approval!!,
                "/home/me/code/kite",
            )
        assertEquals(ApprovalAction.RUN, notice.action)
        assertEquals("git push --force origin release", notice.target)
        assertEquals("发布 v0.2 安装包", notice.description)
        assertEquals(listOf(DangerRule.FORCE_PUSH), notice.dangers.map { it.first })
        assertTrue(
            notice.dangers
                .single()
                .second
                .contains("--force"),
        )
        // 没有命中时什么都不写（不写「安全」）
        assertEquals(emptyList<Pair<DangerRule, String>>(), approvalNotice(approval().approval!!, "/home/me/code/kite").dangers)
        // 改文件：没有命令的说明；路径在项目外时有提示
        val edit =
            Approval(
                "write",
                input =
                    JsonObject(
                        mapOf(
                            "file_path" to JsonPrimitive("/etc/hosts"),
                            "description" to JsonPrimitive("x"),
                        ),
                    ),
            )
        val editNotice = approvalNotice(edit, "/home/me/code/kite")
        assertEquals(null, editNotice.description)
        assertEquals(listOf(DangerRule.OUTSIDE_PROJECT), editNotice.dangers.map { it.first })
        // 插件没找到工具调用：没有命令，正文改写 reason
        assertEquals(
            ApprovalNotice(ApprovalAction.RUN, null, null, emptyList()),
            approvalNotice(Approval("bash", reason = "要用 danger-full-access"), null),
        )
    }
}
