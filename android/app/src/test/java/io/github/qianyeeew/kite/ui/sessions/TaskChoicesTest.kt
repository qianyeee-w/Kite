package io.github.qianyeeew.kite.ui.sessions

import io.github.qianyeeew.kite.data.api.AgentInfo
import io.github.qianyeeew.kite.data.api.SessionSummary
import io.github.qianyeeew.kite.data.api.Workspace
import io.github.qianyeeew.kite.data.host.HostAddress
import io.github.qianyeeew.kite.data.live.LinkStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 新任务输入框里的选择（设计规格第 9、10 条）：最近的项目、按电脑分组的 agent 和项目。 */
class TaskChoicesTest {
    private val online = LinkStatus.Online(HostAddress("192.168.1.12", 3290))
    private val kite = Workspace("w1", "kite", "/home/me/code/kite")
    private val blog = Workspace("w2", "blog", "/home/me/sites/blog")
    private val notes = Workspace("w3", "dsh-notes", "/home/me/code/dsh-notes")
    private val tools = Workspace("w4", "Tools", "/home/me/tools")
    private val report = Workspace("n1", "周报", "D:/notes/report")

    private fun session(
        id: String,
        workspaceId: String?,
        updatedAt: Long,
    ) = SessionSummary(id, title = id, workspaceId = workspaceId, updatedAt = updatedAt)

    private fun desk(vararg sessions: SessionSummary) =
        HostSlice("desk", "书房台式机", online, sessions = sessions.toList(), workspaces = listOf(kite, blog, notes, tools))

    private fun laptop(
        vararg sessions: SessionSummary,
        status: LinkStatus = online,
    ) = HostSlice("laptop", "笔记本", status, sessions = sessions.toList(), workspaces = listOf(report))

    @Test
    fun recentProjectsFollowTheLatestSessionAcrossComputers() {
        val hosts =
            listOf(
                desk(session("a", "w2", 10), session("b", "w1", 30), session("c", "w2", 40), session("d", null, 99)),
                laptop(session("e", "n1", 35)),
            )
        assertEquals(
            listOf(TaskProject("desk", blog), TaskProject("laptop", report), TaskProject("desk", kite)),
            recentProjects(hosts, taskHost = "desk"),
        )
    }

    @Test
    fun projectsOfComputersThatAreNotConnectedAreLeftOut() {
        val hosts = listOf(desk(session("a", "w1", 10)), laptop(session("e", "n1", 50), status = LinkStatus.Stopped))
        assertEquals(TaskProject("desk", kite), recentProjects(hosts, taskHost = "desk").first())
        assertEquals(listOf("desk"), recentProjects(hosts, taskHost = "desk").map { it.hostId }.distinct())
    }

    @Test
    fun fewRecentProjectsAreFilledFromTheTaskComputer() {
        val hosts = listOf(desk(), laptop(session("e", "n1", 50)))
        // 会话里的项目在前，然后按登记的顺序补上新任务那台电脑的
        assertEquals(
            listOf(TaskProject("laptop", report), TaskProject("desk", kite), TaskProject("desk", blog)),
            recentProjects(hosts, taskHost = "desk"),
        )
        assertEquals(listOf(TaskProject("laptop", report)), recentProjects(hosts, taskHost = "laptop"))
    }

    @Test
    fun sessionsInProjectsTheComputerDoesNotKnowAreSkipped() {
        val hosts = listOf(desk(session("a", "gone", 50)))
        assertEquals(TaskProject("desk", kite), recentProjects(hosts, taskHost = "desk").first())
    }

    @Test
    fun aProjectPickedFromMoreIsPinnedToTheFront() {
        val recent = listOf(TaskProject("desk", kite), TaskProject("desk", blog), TaskProject("desk", notes))
        assertEquals(recent, projectChips(recent, TaskProject("desk", blog)))
        assertEquals(
            listOf(TaskProject("laptop", report), TaskProject("desk", kite), TaskProject("desk", blog)),
            projectChips(recent, TaskProject("laptop", report)),
        )
        // 「不放进项目」也排到前面
        assertEquals(TaskProject("desk", null), projectChips(recent, TaskProject("desk", null)).first())
        assertEquals(recent, projectChips(recent, null))
    }

    @Test
    fun taskProjectNeedsAComputer() {
        assertNull(taskProject(null, ProjectPick.Existing(kite)))
        assertEquals(TaskProject("desk", kite), taskProject("desk", ProjectPick.Existing(kite)))
        assertEquals(TaskProject("desk", null), taskProject("desk", ProjectPick.None))
        assertEquals(ProjectPick.None, TaskProject("desk", null).pick())
        assertEquals("desk/none", TaskProject("desk", null).key)
    }

    @Test
    fun agentsAreGroupedByComputerKeepingOfflineOnes() {
        val claude = AgentInfo("claude-code", "Claude Code")
        val agy = AgentInfo("agy", "Antigravity")
        val hosts =
            listOf(
                desk().copy(agents = listOf(claude, agy)),
                laptop(status = LinkStatus.Stopped).copy(agents = listOf(claude)),
                HostSlice("new", "新电脑", online),
            )
        assertEquals(
            listOf(
                AgentGroup("desk", "书房台式机", online = true, agents = listOf(claude, agy)),
                AgentGroup("laptop", "笔记本", online = false, agents = listOf(claude)),
            ),
            agentGroups(hosts),
        )
    }

    @Test
    fun projectGroupsAreSortedByNameAndSearchable() {
        val hosts = listOf(desk(), laptop(), HostSlice("off", "实验室", LinkStatus.Stopped, workspaces = listOf(kite)))
        assertEquals(
            listOf(
                ProjectGroupChoice("desk", "书房台式机", listOf(blog, notes, kite, tools)),
                ProjectGroupChoice("laptop", "笔记本", listOf(report)),
            ),
            projectGroups(hosts),
        )
        // 名字或路径里有，不分大小写；一个都没有的电脑不出现
        assertEquals(listOf(ProjectGroupChoice("desk", "书房台式机", listOf(notes, kite))), projectGroups(hosts, " CODE "))
        assertEquals(listOf(ProjectGroupChoice("laptop", "笔记本", listOf(report))), projectGroups(hosts, "周报"))
        assertEquals(emptyList<ProjectGroupChoice>(), projectGroups(hosts, "nothing"))
    }
}
