package io.github.qianyeeew.kite.ui.chat

import io.github.qianyeeew.kite.data.api.Message
import io.github.qianyeeew.kite.data.api.MessagePart
import io.github.qianyeeew.kite.data.api.MessageRole
import io.github.qianyeeew.kite.data.api.TextPart
import io.github.qianyeeew.kite.data.api.ToolPart
import io.github.qianyeeew.kite.data.api.ToolStatus
import io.github.qianyeeew.kite.data.api.Turn
import io.github.qianyeeew.kite.data.api.TurnResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 改动卡片和看改动（设计规格 docs/design/kite-concept/README.md 第 7 节第 4、6 条）。 */
class ChangesTest {
    private fun tool(
        id: String,
        name: String,
        vararg input: Pair<String, String>,
        status: ToolStatus = ToolStatus.DONE,
        truncated: Boolean = false,
    ) = ToolPart(
        callId = id,
        name = name,
        status = status,
        input = JsonObject(input.associate { it.first to JsonPrimitive(it.second) }),
        truncated = truncated,
    )

    private fun step(part: ToolPart) = stepOf(part.callId, part)

    @Test
    fun filesAreListedInOrderWithSummedCounts() {
        val changes =
            fileChanges(
                listOf(
                    step(tool("1", "edit", "file_path" to "/r/relay/backoff.js", "old_string" to "a\nb", "new_string" to "a\nc\nd")),
                    step(tool("2", "read", "file_path" to "/r/relay/tunnel.js")),
                    step(tool("3", "write", "file_path" to "/r/test/backoff.test.js", "content" to "x\ny\nz")),
                    step(tool("4", "edit", "file_path" to "/r/relay/backoff.js", "old_string" to "q", "new_string" to "r")),
                ),
            )
        assertEquals(listOf("backoff.js", "backoff.test.js"), changes.map { it.name })
        assertEquals("/r/relay/backoff.js", changes[0].path)
        // 第一次 +2 −1，第二次 +1 −1
        assertEquals(3, changes[0].added)
        assertEquals(2, changes[0].removed)
        assertEquals(2, changes[0].hunks.size)
        // 写入：全是新增
        assertEquals(3, changes[1].added)
        assertEquals(0, changes[1].removed)
        assertTrue(
            changes[1]
                .hunks
                .single()
                .lines
                .all { it.kind == DiffKind.ADDED },
        )
    }

    /** 失败和被拒绝的修改没有改动文件，不算。 */
    @Test
    fun failedAndRejectedEditsAreNotChanges() {
        val changes =
            fileChanges(
                listOf(
                    step(tool("1", "edit", "file_path" to "/a.js", "old_string" to "a", "new_string" to "b", status = ToolStatus.ERROR)),
                    step(tool("2", "write", "file_path" to "/b.js", "content" to "x", status = ToolStatus.REJECTED)),
                ),
            )
        assertEquals(emptyList<FileChange>(), changes)
    }

    /** 有一次修改算不出行数（参数被截断），这个文件就只列名字，不编数字；对比照样给，标出不完整。 */
    @Test
    fun countsAreOmittedWhenAnyEditIsIncomplete() {
        val changes =
            fileChanges(
                listOf(
                    step(tool("1", "edit", "file_path" to "/a.js", "old_string" to "a", "new_string" to "b")),
                    step(tool("2", "edit", "file_path" to "/a.js", "old_string" to "long…", "new_string" to "b", truncated = true)),
                ),
            )
        val file = changes.single()
        assertNull(file.added)
        assertNull(file.removed)
        assertEquals(listOf(false, true), file.hunks.map { it.clipped })
    }

    @Test
    fun editsWithoutContentStillListTheFile() {
        val file = fileChanges(listOf(step(tool("1", "edit", "file_path" to "/a.js")))).single()
        assertEquals("a.js", file.name)
        assertNull(file.added)
        assertEquals(emptyList<ChangeHunk>(), file.hunks)
    }

    /** 改动卡片放在一轮的结尾上面；没改文件的轮次没有卡片；还在跑的轮次也没有。 */
    @Test
    fun changeCardSitsAboveTheTurnEnd() {
        fun entry(
            id: String,
            role: MessageRole,
            turn: Int,
            vararg parts: MessagePart,
        ) = ChatItem.Entry(id, Message(id, role, parts.toList(), 0, turn = turn))
        val items =
            listOf(
                entry("u1", MessageRole.USER, 1, TextPart("修一下")),
                entry(
                    "a1",
                    MessageRole.ASSISTANT,
                    1,
                    tool("e", "edit", "file_path" to "/a.js", "old_string" to "a", "new_string" to "b"),
                    TextPart("好了"),
                ),
                entry("u2", MessageRole.USER, 2, TextPart("看看")),
                entry("a2", MessageRole.ASSISTANT, 2, tool("r", "read", "file_path" to "/a.js"), TextPart("看过了")),
                entry("u3", MessageRole.USER, 3, TextPart("再改")),
                entry("a3", MessageRole.ASSISTANT, 3, tool("e3", "edit", "file_path" to "/b.js", "old_string" to "a", "new_string" to "b")),
            )
        val turns =
            mapOf(
                1 to Turn(1, endedAt = 1, result = TurnResult.COMPLETED),
                2 to Turn(2, endedAt = 2, result = TurnResult.COMPLETED),
                3 to Turn(3, startedAt = 3),
            )
        val keys = chatBlocks(items, turns).map { it.key }
        assertEquals(
            listOf("u1", "steps:a1:0", "a1:1", "changes:1", "turn-end:1", "u2", "steps:a2:0", "a2:1", "turn-end:2", "u3", "steps:a3:0"),
            keys,
        )
    }

    @Test
    fun quotedLineGoesUnderTheLeadWithoutIndentation() {
        assertEquals("引用 a.js 里的这一行：\n> failures += 1\n", quoteText("引用 a.js 里的这一行：", "      failures += 1  "))
    }
}
