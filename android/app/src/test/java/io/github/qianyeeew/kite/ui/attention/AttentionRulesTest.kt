package io.github.qianyeeew.kite.ui.attention

import io.github.qianyeeew.kite.data.api.Approval
import io.github.qianyeeew.kite.data.api.Attention
import io.github.qianyeeew.kite.data.api.AttentionKind
import io.github.qianyeeew.kite.data.api.AttentionRef
import io.github.qianyeeew.kite.data.api.Question
import io.github.qianyeeew.kite.data.api.QuestionSet
import io.github.qianyeeew.kite.data.api.SessionSummary
import io.github.qianyeeew.kite.data.live.HostLiveState
import io.github.qianyeeew.kite.ui.chat.DiffKind
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttentionRulesTest {
    private fun approval(
        tool: String,
        vararg input: Pair<String, String>,
        id: String = "a",
        session: String = "s",
    ) = Attention(
        id,
        session,
        AttentionKind.APPROVAL,
        approval =
            Approval(
                tool,
                "原因",
                input =
                    if (input.isEmpty()) {
                        null
                    } else {
                        JsonObject(
                            input.associate {
                                it.first to
                                    JsonPrimitive(it.second)
                            },
                        )
                    },
            ),
        createdAt = 0,
    )

    private fun question(
        vararg ids: String,
        id: String = "q",
    ) = Attention(id, "s", AttentionKind.QUESTION, question = QuestionSet(ids.map { Question(it, "问题 $it") }), createdAt = 0)

    @Test
    fun composerFollowsTheOldestPendingItem() {
        assertEquals(ComposerAttention.None, composerAttention(emptyList()))
        val shell = approval("bash")
        assertEquals(ComposerAttention.Approval(shell), composerAttention(listOf(shell, question("q1"))))
        val single = question("q1")
        assertEquals(ComposerAttention.Answer(single, "q1"), composerAttention(listOf(single)))
        val many = question("q1", "q2")
        assertEquals(ComposerAttention.AnswerAbove(many), composerAttention(listOf(many)))
        assertEquals(ComposerAttention.None, composerAttention(listOf(Attention("u", "s", AttentionKind.UNKNOWN, createdAt = 0))))
    }

    @Test
    fun approvalHeadlineAndTarget() {
        assertEquals(ApprovalAction.RUN, approvalAction("bash"))
        assertEquals(ApprovalAction.RUN, approvalAction("pwsh"))
        assertEquals(ApprovalAction.EDIT, approvalAction("edit"))
        assertEquals(ApprovalAction.EDIT, approvalAction("write"))
        assertEquals(ApprovalAction.OTHER, approvalAction("web_fetch"))
        assertEquals("./gradlew test", approvalTarget(approval("bash", "command" to "./gradlew test").approval!!))
        assertEquals("/src/A.kt", approvalTarget(approval("edit", "file_path" to "/src/A.kt").approval!!))
        // 没找到工具调用、参数里没有这一项、其他工具：改为显示 reason
        assertNull(approvalTarget(approval("bash").approval!!))
        assertNull(approvalTarget(approval("bash", "description" to "x").approval!!))
        assertNull(approvalTarget(approval("web_fetch", "url" to "https://x").approval!!))
    }

    @Test
    fun notificationOpensTheSessionThatOwnsTheItem() {
        val own = approval("bash", id = "a1", session = "s1")
        val child = approval("bash", id = "a2", session = "child")
        val host =
            HostLiveState(
                sessions =
                    mapOf(
                        "s1" to SessionSummary("s1", updatedAt = 0),
                        "s2" to SessionSummary("s2", attention = listOf(AttentionRef("a2")), updatedAt = 0),
                    ),
                attention = mapOf("a1" to own, "a2" to child),
            )
        assertEquals("s1", attentionSession(host, "a1"))
        // 子代理的事项挂在父会话上
        assertEquals("s2", attentionSession(host, "a2"))
        // 找不到会话（还没连上、事项不在列表里）：用独立的处理页
        assertNull(attentionSession(host, "missing"))
        assertNull(attentionSession(null, "a1"))
        assertNull(attentionSession(host.copy(sessions = emptyMap()), "a1"))
    }

    @Test
    fun editApprovalChangeIsTheDiffOfOldAndNew() {
        val change =
            approvalChange(
                Approval(
                    "edit",
                    input =
                        JsonObject(
                            mapOf(
                                "file_path" to JsonPrimitive("/home/me/kite/src/a.kt"),
                                "old_string" to JsonPrimitive("val a = 1\nval b = 2"),
                                "new_string" to JsonPrimitive("val a = 1\nval b = 3\nval c = 4"),
                            ),
                        ),
                ),
            )!!
        assertEquals("a.kt", change.name)
        assertEquals(2, change.added)
        assertEquals(1, change.removed)
        val preview = changePreview(change)
        // 预览只放改了的行，不放没变的上下文
        assertEquals(listOf(DiffKind.REMOVED, DiffKind.ADDED, DiffKind.ADDED), preview.lines.map { it.kind })
        assertEquals(0, preview.more)
        assertEquals(false, preview.clipped)
    }

    @Test
    fun writeApprovalPreviewsTheFirstFourLines() {
        val content = (1..19).joinToString("\n") { "line $it" }
        val change = approvalChange(approval("write", "file_path" to "README.md", "content" to content).approval!!)!!
        assertEquals(19, change.added)
        val preview = changePreview(change)
        assertEquals(listOf("line 1", "line 2", "line 3", "line 4"), preview.lines.map { it.text })
        assertEquals(APPROVAL_PREVIEW_LINES, preview.lines.size)
        assertEquals(15, preview.more)
    }

    @Test
    fun clippedApprovalInputHasNoLineCounts() {
        val clipped = "x".repeat(2_000) + "…"
        val change = approvalChange(approval("write", "file_path" to "big.txt", "content" to clipped).approval!!)!!
        assertNull(change.added)
        assertEquals(true, changePreview(change).clipped)
        // 没有内容、不是改文件时没有预览
        assertNull(approvalChange(approval("write", "file_path" to "a.txt").approval!!))
        assertNull(approvalChange(approval("bash", "command" to "ls").approval!!))
    }

    @Test
    fun directoriesUnderHomeAreShortened() {
        assertEquals("~/code/kite", displayDirectory("/home/me/code/kite"))
        assertEquals("~/code", displayDirectory("/Users/me/code"))
        assertEquals("/srv/app", displayDirectory("/srv/app"))
        assertEquals("C:\\Users\\me\\code", displayDirectory("C:\\Users\\me\\code"))
    }

    @Test
    fun collapsedPreviewSummarizesTargetInOneLineAndResetsKeyWhenItemsChange() {
        val multilineCmd =
            approval(
                "pwsh",
                "command" to "\n  cd 'E:\\Project\\club_manager\\backend'  \nmvn -o -B package\n",
                id = "a1",
            )
        assertEquals("cd 'E:\\Project\\club_manager\\backend'", collapsedAttentionDetail(multilineCmd))
        assertTrue(isCollapsedDetailCode(multilineCmd))

        val editFile = approval("edit", "file_path" to "host/README.md", id = "a2")
        assertEquals("README.md", collapsedAttentionDetail(editFile))
        assertTrue(isCollapsedDetailCode(editFile))

        val noInput = approval("web_fetch", id = "a3")
        assertEquals("原因", collapsedAttentionDetail(noInput))
        assertFalse(isCollapsedDetailCode(noInput))

        val ask = question("q1", id = "q1")
        assertEquals("问题 q1", collapsedAttentionDetail(ask))
        assertFalse(isCollapsedDetailCode(ask))

        val unknown = Attention("u", "s", AttentionKind.UNKNOWN, createdAt = 0)
        assertNull(collapsedAttentionDetail(unknown))
        assertFalse(isCollapsedDetailCode(unknown))

        assertNull(attentionCollapseKey(emptyList()))
        val firstKey = attentionCollapseKey(listOf(multilineCmd))
        assertEquals("a1", firstKey)
        // 新增事项或切换成下一件事项时标识变化，界面据此自动重新展开
        assertNotEquals(firstKey, attentionCollapseKey(listOf(multilineCmd, editFile)))
        assertNotEquals(firstKey, attentionCollapseKey(listOf(editFile)))
    }
}
