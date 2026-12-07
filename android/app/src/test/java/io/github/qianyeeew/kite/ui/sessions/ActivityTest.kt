package io.github.qianyeeew.kite.ui.sessions

import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.Activity
import io.github.qianyeeew.kite.data.api.ActivityKinds
import io.github.qianyeeew.kite.data.api.ActivityStep
import io.github.qianyeeew.kite.data.api.ApiJson
import io.github.qianyeeew.kite.data.api.SessionStatus
import io.github.qianyeeew.kite.data.api.SessionSummary
import io.github.qianyeeew.kite.data.api.ToolPart
import io.github.qianyeeew.kite.ui.chat.StepAction
import io.github.qianyeeew.kite.ui.chat.stepOf
import io.github.qianyeeew.kite.ui.common.TailKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 会话摘要的 activity（protocol.md 5.1，落地方案 P3）：会话页的步骤和电脑端算的 activity 用同一张对应表
 * （docs/vectors/activity-steps.json）；尾巴、动词、已运行的时间；解析和排序。
 */
class ActivityTest {
    /** 会话页步骤的动作 → protocol.md 5.1 的种类。 */
    private val kindOf =
        mapOf(
            StepAction.RUN to ActivityKinds.RUN,
            StepAction.READ to ActivityKinds.READ,
            StepAction.WRITE to ActivityKinds.WRITE,
            StepAction.EDIT to ActivityKinds.EDIT,
            StepAction.SEARCH to ActivityKinds.SEARCH,
            StepAction.OPEN to ActivityKinds.OPEN,
            StepAction.WEB_SEARCH to ActivityKinds.WEB_SEARCH,
            StepAction.CALL to ActivityKinds.CALL,
            StepAction.THINK to ActivityKinds.THINK,
        )

    @Test
    fun sessionStepsUseTheSameTableAsTheComputer() {
        val text = checkNotNull(javaClass.classLoader?.getResourceAsStream("activity-steps.json")) { "缺少测试向量" }.bufferedReader().readText()
        val vectors =
            Json
                .parseToJsonElement(text)
                .jsonObject
                .getValue("vectors")
                .jsonArray
        assertTrue(vectors.size >= 10)
        for (vector in vectors) {
            val v = vector.jsonObject
            val part = v.getValue("part").jsonObject
            val tool =
                ToolPart(
                    callId = "c",
                    name = part.getValue("name").jsonPrimitive.content,
                    input = part["input"] as? JsonObject ?: JsonObject(emptyMap()),
                )
            val step = stepOf("k", tool)
            assertEquals(part.toString(), v.getValue("kind").jsonPrimitive.content, kindOf.getValue(step.action))
            assertEquals(part.toString(), v["target"]?.jsonPrimitive?.content, step.target)
        }
    }

    @Test
    fun tailKindsMatchTheSessionPage() {
        assertEquals(TailKind.THINK, activityTailKind("think"))
        assertEquals(listOf(TailKind.LOOK), listOf("read", "search", "open", "web-search").map(::activityTailKind).distinct())
        assertEquals(listOf(TailKind.CHANGE), listOf("edit", "write").map(::activityTailKind).distinct())
        assertEquals(listOf(TailKind.RUN), listOf("run", "call").map(::activityTailKind).distinct())
        assertEquals(TailKind.FAILED, activityTailKind("failed"))
        // 电脑端以后新增的种类画成「运行」那一种
        assertEquals(TailKind.RUN, activityTailKind("deploy"))
    }

    @Test
    fun unknownStepKindsFallBackToRunning() {
        assertEquals(R.string.activity_run, activityVerb("run"))
        assertEquals(R.string.activity_reply, activityVerb("reply"))
        assertEquals(R.string.activity_web_search, activityVerb("web-search"))
        assertNull(activityVerb("deploy"))
        // failed 只出现在尾巴里，不会是「这一步」
        assertNull(activityVerb("failed"))
    }

    @Test
    fun elapsedIsRoundedDownToMinutes() {
        val start = 1_000_000L
        assertEquals(Elapsed.JustStarted, elapsedOf(start, start + 59_999))
        // 手机的时钟比开始时间还早（时钟误差）也算刚开始
        assertEquals(Elapsed.JustStarted, elapsedOf(start, start - 5_000))
        assertEquals(Elapsed.Minutes(1), elapsedOf(start, start + 60_000))
        assertEquals(Elapsed.Minutes(59), elapsedOf(start, start + 3_599_999))
        assertEquals(Elapsed.Hours(1, 0), elapsedOf(start, start + 3_600_000))
        assertEquals(Elapsed.Hours(2, 5), elapsedOf(start, start + 125 * 60_000L))
    }

    @Test
    fun activityIsParsedAndUnknownKindsAreKept() {
        val json =
            """
            {"sessionId":"s1","status":"running","updatedAt":5,
             "activity":{"startedAt":100,"step":{"kind":"deploy","target":"prod","extra":1},"recent":["think","deploy","failed"],"future":true}}
            """.trimIndent()
        val summary = ApiJson.decodeFromString<SessionSummary>(json)
        assertEquals(Activity(100, ActivityStep("deploy", "prod"), listOf("think", "deploy", "failed")), summary.activity)
        // 旧电脑端没有这个字段；字段不全时用默认值
        assertNull(ApiJson.decodeFromString<SessionSummary>("""{"sessionId":"s1","updatedAt":5}""").activity)
        assertEquals(Activity(), ApiJson.decodeFromString<SessionSummary>("""{"sessionId":"s1","updatedAt":5,"activity":{}}""").activity)
    }

    /** 正在做按这一轮的开始时间排：有 activity 的用它，没有的用手机第一次看到它在运行的时间。 */
    @Test
    fun runningIsOrderedByTheTurnStart() {
        fun running(
            id: String,
            updatedAt: Long,
            startedAt: Long? = null,
        ) = HostSession(
            "h",
            SessionSummary(id, status = SessionStatus.RUNNING, updatedAt = updatedAt, activity = startedAt?.let { Activity(it) }),
        )
        val sessions =
            listOf(running("a", updatedAt = 50, startedAt = 10), running("b", updatedAt = 20), running("c", updatedAt = 40, startedAt = 30))
        val since = RunningSince().update(sessions)
        assertEquals(listOf("h/c", "h/b", "h/a"), homeSections(sessions, emptyList(), runningSince = since) { null }.running.map { it.key })
        assertEquals(10L, runningStart(sessions[0], since))
        assertEquals(20L, runningStart(sessions[1], since))
    }
}
