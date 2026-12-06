package io.github.qianyeeew.kite.ui.sessions

import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.Approval
import io.github.qianyeeew.kite.data.api.Attention
import io.github.qianyeeew.kite.data.api.AttentionKind
import io.github.qianyeeew.kite.data.api.AttentionRef
import io.github.qianyeeew.kite.data.api.LastTurn
import io.github.qianyeeew.kite.data.api.SessionStatus
import io.github.qianyeeew.kite.data.api.SessionSummary
import io.github.qianyeeew.kite.data.api.TurnResult
import io.github.qianyeeew.kite.data.api.Workspace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class HomeSectionsTest {
    private fun session(
        id: String,
        status: SessionStatus = SessionStatus.IDLE,
        updatedAt: Long = 0,
        workspaceId: String? = null,
        cwd: String? = null,
        attention: List<AttentionRef> = emptyList(),
        lastTurn: LastTurn? = null,
        lastReply: String? = null,
    ) = SessionSummary(
        id,
        title = id,
        workspaceId = workspaceId,
        cwd = cwd,
        status = status,
        attention = attention,
        updatedAt = updatedAt,
        lastTurn = lastTurn,
        lastReply = lastReply,
    )

    private fun approval(
        id: String,
        session: String,
        createdAt: Long = 0,
    ) = Attention(id, session, AttentionKind.APPROVAL, approval = Approval("bash", "r"), createdAt = createdAt)

    private val workspaces = listOf(Workspace("w1", "Kite", "/code/kite"), Workspace("w2", "工具脚本", "/code/tools"))

    private fun ended(
        id: String,
        endedAt: Long,
        workspaceId: String? = null,
        result: TurnResult = TurnResult.COMPLETED,
        cwd: String? = null,
    ) = session(id, updatedAt = endedAt + 100, workspaceId = workspaceId, cwd = cwd, lastTurn = LastTurn(result, endedAt))

    @Test
    fun everySessionIsInExactlyOneSection() {
        val sessions =
            listOf(
                session("idle-old", updatedAt = 1),
                session("running", SessionStatus.RUNNING, updatedAt = 9),
                session("waiting", SessionStatus.WAITING, updatedAt = 2),
                // 在运行、但摘要里挂着事项：算等你
                session("listed", SessionStatus.RUNNING, updatedAt = 3, attention = listOf(AttentionRef("x"))),
                session("idle-new", updatedAt = 8),
            )
        val orphan = approval("o", "child", createdAt = 5)
        val sections = homeSections(sessions, listOf(orphan)) { null }
        assertEquals(listOf("waiting:waiting", "waiting:listed", "orphan:o"), sections.waiting.map { it.key })
        assertEquals(listOf("running"), sections.running.map { it.sessionId })
        assertEquals(listOf("idle-new", "idle-old"), sections.recent.map { it.sessionId })
    }

    /** 等得最久的在最上面：按事项出现的时间，事项还没到时按会话的更新时间。 */
    @Test
    fun theLongestWaitComesFirst() {
        val sessions =
            listOf(
                session("late", SessionStatus.WAITING, updatedAt = 1),
                session("early", SessionStatus.WAITING, updatedAt = 50),
                session("unknown", SessionStatus.WAITING, updatedAt = 20),
            )
        val attention = mapOf("late" to approval("a-late", "late", createdAt = 30), "early" to approval("a-early", "early", createdAt = 10))
        val sections = homeSections(sessions, listOf(approval("o", "child", createdAt = 25))) { attention[it.sessionId] }
        assertEquals(listOf("waiting:early", "waiting:unknown", "orphan:o", "waiting:late"), sections.waiting.map { it.key })
        assertEquals(listOf(10L, 20L, 25L, 30L), sections.waiting.map { it.since })
    }

    @Test
    fun waitingTicketsCarryTheirEarliestAttention() {
        val a = approval("a1", "s")
        val sections = homeSections(listOf(session("s", SessionStatus.WAITING)), emptyList()) { a }
        assertEquals(WaitingItem.Session(session("s", SessionStatus.WAITING), a), sections.waiting.single())
        assertEquals(a, sections.waiting.single().attention)
    }

    /** 正在做按开始时间，新开始的在上；跑的过程中更新时间变了也不挪。 */
    @Test
    fun runningIsOrderedByStartAndStaysPut() {
        val since = RunningSince()
        val first =
            listOf(
                session("a", SessionStatus.RUNNING, updatedAt = 10),
                session("b", SessionStatus.RUNNING, updatedAt = 20),
            )
        val start = since.update(first)
        assertEquals(listOf("b", "a"), homeSections(first, emptyList(), runningSince = start) { null }.running.map { it.sessionId })
        // a 又跑了一步，更新时间比 b 新，但开始时间没变，顺序不变
        val later = listOf(session("a", SessionStatus.RUNNING, updatedAt = 40), session("b", SessionStatus.RUNNING, updatedAt = 30))
        val kept = since.update(later)
        assertEquals(mapOf("a" to 10L, "b" to 20L), kept)
        assertEquals(listOf("b", "a"), homeSections(later, emptyList(), runningSince = kept) { null }.running.map { it.sessionId })
        // a 跑完了又开始：重新记开始时间，排到最上面
        since.update(listOf(session("a", updatedAt = 50), session("b", SessionStatus.RUNNING, updatedAt = 30)))
        val again =
            since.update(
                listOf(session("a", SessionStatus.RUNNING, updatedAt = 60), session("b", SessionStatus.RUNNING, updatedAt = 35)),
            )
        assertEquals(mapOf("a" to 60L, "b" to 20L), again)
    }

    /** 最近结果按结果出来的时间排；没看过的、失败的都不挪到前面。 */
    @Test
    fun recentFollowsTheResultTimeOnly() {
        val sessions =
            listOf(
                ended("old-unread", endedAt = 1),
                ended("failed", endedAt = 2, result = TurnResult.FAILED),
                ended("new", endedAt = 3),
                // 旧插件没有轮次数据：用更新时间
                session("legacy", updatedAt = 150),
            )
        val sections = homeSections(sessions, emptyList(), unread = setOf("old-unread", "gone")) { null }
        assertEquals(listOf("legacy", "new", "failed", "old-unread"), sections.recent.map { it.sessionId })
        assertEquals(setOf("old-unread"), sections.unread)
    }

    @Test
    fun projectGroupsFollowTheirNewestResultAndUnregisteredDirectoriesCannotStartTasks() {
        val sessions =
            listOf(
                ended("a", endedAt = 3, workspaceId = "w1"),
                ended("b", endedAt = 5, workspaceId = "w2"),
                session("c", updatedAt = 1, cwd = "/tmp/scratch"),
                session("d", SessionStatus.RUNNING, workspaceId = "w2"),
                session("e", updatedAt = 400),
                ended("f", endedAt = 0, workspaceId = "w1"),
            )
        val recent = homeSections(sessions, emptyList()) { null }.recent
        val groups = recentGroups(recent, HomeGrouping.PROJECT, workspaces, now = 10)
        // 正在做的 d 不在最近结果里；不在项目里的会话放在最后，哪怕它最新
        assertEquals(listOf("project:w2", "project:w1", "project:cwd:/tmp/scratch", "project:none"), groups.map { it.key })
        assertEquals(listOf("工具脚本", "Kite", "scratch", null), groups.map { it.name })
        assertEquals(true, groups.last().noProject)
        assertEquals(listOf(listOf("b"), listOf("a", "f"), listOf("c"), listOf("e")), groups.map { g -> g.sessions.map { it.sessionId } })
        // 只有登记过的项目能在组名右边开新任务
        assertEquals(listOf("w2", "w1", null, null), groups.map { it.workspace?.workspaceId })
    }

    /** 新结果出来时，只有它所在的组挪到最上面，其他组的顺序不变。 */
    @Test
    fun aNewResultMovesOnlyItsOwnGroup() {
        val before =
            listOf(
                ended("x1", endedAt = 30, workspaceId = "w1"),
                ended("y1", endedAt = 20, workspaceId = "w2"),
                ended("z1", endedAt = 10, cwd = "/code/z"),
            )

        fun order(list: List<SessionSummary>) =
            recentGroups(homeSections(list, emptyList()) { null }.recent, HomeGrouping.PROJECT, workspaces, now = 0).map { it.key }
        assertEquals(listOf("project:w1", "project:w2", "project:cwd:/code/z"), order(before))
        val after = before + ended("z2", endedAt = 40, cwd = "/code/z")
        assertEquals(listOf("project:cwd:/code/z", "project:w1", "project:w2"), order(after))
    }

    @Test
    fun groupTitlesCountTodaysResultsOnTheComputerClock() {
        val zone = ZoneId.of("Asia/Shanghai")
        val now =
            LocalDate
                .of(2026, 11, 14)
                .atTime(10, 0)
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
        val hour = 3_600_000L
        val sessions =
            listOf(
                ended("today-1", endedAt = now - hour, workspaceId = "w1"),
                ended("today-2", endedAt = now - 9 * hour, workspaceId = "w1"),
                ended("yesterday", endedAt = now - 11 * hour, workspaceId = "w1"),
                ended("old", endedAt = now - 30 * 24 * hour, workspaceId = "w2"),
            )
        val groups = recentGroups(sessions, HomeGrouping.PROJECT, workspaces, now, zone)
        assertEquals(listOf(2, 0), groups.map { it.today })
    }

    /** 按时间：一组，沿用最近结果的顺序；首页按项目每组 2 条，按时间 6 条，其余进所有会话。 */
    @Test
    fun byTimeIsOneListAndTheHomeShowsOnlyAFewRows() {
        val sessions = (1..8).map { ended("s$it", endedAt = it.toLong(), workspaceId = if (it % 2 == 0) "w1" else "w2") }
        val recent = homeSections(sessions, emptyList()) { null }.recent
        val time = recentGroups(recent, HomeGrouping.TIME, workspaces, now = 0).single()
        assertEquals(recent, time.sessions)
        assertEquals(6, homeRowLimit(HomeGrouping.TIME))
        assertEquals(2, homeRowLimit(HomeGrouping.PROJECT))
        val project = recentGroups(recent, HomeGrouping.PROJECT, workspaces, now = 0)
        assertEquals(
            listOf("s8", "s6"),
            project
                .first()
                .sessions
                .take(homeRowLimit(HomeGrouping.PROJECT))
                .map { it.sessionId },
        )
        assertEquals(emptyList<RecentGroup>(), recentGroups(emptyList(), HomeGrouping.TIME, workspaces, now = 0))
    }

    @Test
    fun storedGroupingNamesMapToTheTwoChoices() {
        assertEquals(HomeGrouping.PROJECT, HomeGrouping.of(null))
        assertEquals(HomeGrouping.PROJECT, HomeGrouping.of("gone"))
        assertEquals(HomeGrouping.PROJECT, HomeGrouping.of("STATUS"))
        assertEquals(HomeGrouping.TIME, HomeGrouping.of("DATE"))
        assertEquals(HomeGrouping.TIME, HomeGrouping.of("TIME"))
        assertEquals(HomeGrouping.PROJECT, HomeGrouping.of("PROJECT"))
    }

    /** 所有会话：最近有动静的项目在前，正在做、等你的也在里面；没放进项目的在最后。 */
    @Test
    fun allSessionsAreGroupedByProjectWithTheLatestActivityFirst() {
        val sessions =
            listOf(
                session("a", updatedAt = 1, workspaceId = "w1"),
                session("b", SessionStatus.RUNNING, updatedAt = 9, workspaceId = "w2"),
                session("c", updatedAt = 99),
                session("d", SessionStatus.WAITING, updatedAt = 5, workspaceId = "w1"),
                session("e", updatedAt = 3, cwd = "/srv/app"),
            )
        val groups = allSessionGroups(sessions, workspaces)
        assertEquals(listOf("project:w2", "project:w1", "project:cwd:/srv/app", "project:none"), groups.map { it.key })
        assertEquals(listOf(listOf("b"), listOf("d", "a"), listOf("e"), listOf("c")), groups.map { g -> g.sessions.map { it.sessionId } })
        assertEquals(listOf("/code/tools", "/code/kite", "/srv/app", null), groups.map { it.path })
        assertEquals(listOf("工具脚本", "Kite", "app", null), groups.map { it.name })
    }

    @Test
    fun projectNameUsesTheRegisteredTitleOrTheDirectory() {
        val known = workspaces.associateBy { it.workspaceId }
        assertEquals("Kite", projectNameOf(session("a", workspaceId = "w1", cwd = "/x/y"), known))
        assertEquals("y", projectNameOf(session("a", workspaceId = "unknown", cwd = "/x/y"), known))
        assertEquals("app", projectNameOf(session("a", cwd = "C:\\code\\app"), known))
        assertNull(projectNameOf(session("a"), known))
    }

    /** 用户确认：多台电脑时直接进上次用的那台；那台已经移除时用第一台。 */
    @Test
    fun homeShowsTheLastUsedComputer() {
        assertEquals("b", homeHost(listOf("a", "b"), "b"))
        assertEquals("a", homeHost(listOf("a", "b"), "removed"))
        assertEquals("a", homeHost(listOf("a", "b"), null))
        assertNull(homeHost(emptyList(), "a"))
    }

    @Test
    fun offlineRunningSessionsMoveToRecent() {
        val sessions =
            listOf(session("running", SessionStatus.RUNNING, updatedAt = 2), session("waiting", SessionStatus.WAITING, updatedAt = 1))
        val sections = homeSections(sessions, emptyList(), online = false) { null }
        assertEquals(listOf("waiting:waiting"), sections.waiting.map { it.key })
        assertEquals(emptyList<SessionSummary>(), sections.running)
        assertEquals(listOf("running"), sections.recent.map { it.sessionId })
    }

    @Test
    fun recentLineFollowsTheLastTurn() {
        fun line(
            result: TurnResult?,
            reply: String? = "改好了，\n  测试都过了",
            error: String? = null,
        ) = recentLine(session("s", lastTurn = result?.let { LastTurn(it, 1, error) }, lastReply = reply), online = true)

        assertEquals(RecentLine.Reply("改好了， 测试都过了"), line(TurnResult.COMPLETED))
        assertEquals(RecentLine.Reply("改好了， 测试都过了"), line(TurnResult.OTHER))
        // 正常结束但没有回复文字
        assertEquals(RecentLine.Status(R.string.turn_ended), line(TurnResult.COMPLETED, reply = null))
        assertEquals(RecentLine.Failed("rate limited"), line(TurnResult.FAILED, error = " rate\nlimited "))
        assertEquals(RecentLine.Failed(null), line(TurnResult.FAILED))
        assertEquals(RecentLine.Status(R.string.turn_stopped), line(TurnResult.STOPPED))
        assertEquals(RecentLine.Status(R.string.turn_interrupted), line(TurnResult.INTERRUPTED))
        // 旧插件：没有轮次数据，只显示项目名
        assertEquals(RecentLine.None, line(null, reply = null))
    }

    @Test
    fun runningWhenTheLinkDroppedIsUnconfirmed() {
        val running = session("s", SessionStatus.RUNNING, lastTurn = LastTurn(TurnResult.COMPLETED, 1), lastReply = "上一轮")
        assertEquals(RecentLine.Status(R.string.turn_unconfirmed), recentLine(running, online = false))
        // 断线时已经不在运行：照常显示最后的结果
        assertEquals(RecentLine.Reply("上一轮"), recentLine(running.copy(status = SessionStatus.IDLE), online = false))
    }

    /** 落地方案 B3：有草稿时先显示草稿（换行合成空格），空白的草稿不算。 */
    @Test
    fun draftComesFirst() {
        val failed = session("s", lastTurn = LastTurn(TurnResult.FAILED, 1, "rate limited"))
        assertEquals(RecentLine.Draft("先看一下 再改"), recentLine(failed, online = true, draft = "先看一下\n再改"))
        assertEquals(RecentLine.Failed("rate limited"), recentLine(failed, online = true, draft = "  "))
    }
}
