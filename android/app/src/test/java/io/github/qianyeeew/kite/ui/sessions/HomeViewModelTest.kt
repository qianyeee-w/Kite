package io.github.qianyeeew.kite.ui.sessions

import io.github.qianyeeew.kite.data.api.AgentInfo
import io.github.qianyeeew.kite.data.api.Approval
import io.github.qianyeeew.kite.data.api.ApprovalDecision
import io.github.qianyeeew.kite.data.api.Attention
import io.github.qianyeeew.kite.data.api.AttentionKind
import io.github.qianyeeew.kite.data.api.AttentionRef
import io.github.qianyeeew.kite.data.api.ModelList
import io.github.qianyeeew.kite.data.api.ModelRef
import io.github.qianyeeew.kite.data.api.OutgoingMessage
import io.github.qianyeeew.kite.data.api.PermissionPresetList
import io.github.qianyeeew.kite.data.api.SessionStatus
import io.github.qianyeeew.kite.data.api.SessionSummary
import io.github.qianyeeew.kite.data.api.Workspace
import io.github.qianyeeew.kite.data.host.HostAddress
import io.github.qianyeeew.kite.data.live.HostLiveState
import io.github.qianyeeew.kite.data.live.LinkStatus
import io.github.qianyeeew.kite.data.live.OfflineReason
import io.github.qianyeeew.kite.data.live.PairingReason
import io.github.qianyeeew.kite.ui.FakePairer.Companion.host
import io.github.qianyeeew.kite.ui.hosts.StatusTone
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** 首页：所有电脑合在一起、筛选、新任务开在哪台电脑上、票据用自己那台电脑处理。 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val address = HostAddress("192.168.1.5", 3190)
    private val hosts = MutableStateFlow(listOf(host("h1", "MY-PC"), host("h2", "LAB")))
    private val states = MutableStateFlow<Map<String, HostLiveState>>(emptyMap())
    private val creator = FakeCreator()

    /** 各台电脑上处理过的事项（「电脑:事项」）。 */
    private val answers = mutableListOf<String>()
    private val savedHosts = mutableListOf<String>()

    @Before
    fun setMain() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun resetMain() = Dispatchers.resetMain()

    @Test
    fun everyComputerIsMergedAndAnOfflineOneKeepsItsLastSessions() =
        runBlocking<Unit> {
            val vm = viewModel()
            states.value =
                mapOf(
                    "h1" to online(session("a", SessionStatus.IDLE, 1), session("b", SessionStatus.WAITING, 0)),
                    "h2" to
                        HostLiveState(
                            LinkStatus.Offline(OfflineReason.DISCONNECTED, 1_000),
                            sessions = mapOf("a" to session("a", SessionStatus.RUNNING, 5)),
                        ),
                )
            var state = withTimeout(5_000) { vm.state.first { it?.sessions?.size == 3 } }!!
            assertEquals(listOf("MY-PC", "LAB"), state.hosts.map { it.name })
            assertEquals(listOf(true, false), state.hosts.map { it.online })
            // 两台电脑上都有会话 a，分得开；没连上的那台上正在做的会话不知道现在怎么样，放进最近结果
            assertEquals(listOf("waiting:h1/b"), state.sections.waiting.map { it.key })
            assertEquals(emptyList<HostSession>(), state.sections.running)
            assertEquals(listOf("h2/a", "h1/a"), state.sections.recent.map { it.key })

            // 一台的凭据丢了：只有它要重新配对
            hosts.value = listOf(host("h1", "MY-PC"), host("h2", "LAB", credentials = null))
            state = withTimeout(5_000) { vm.state.first { it?.host("h2")?.status is LinkStatus.NeedsPairing } }!!
            assertEquals(LinkStatus.NeedsPairing(PairingReason.CREDENTIALS_LOST), state.host("h2")?.status)
            assertEquals(true, state.host("h1")?.online)

            // 移除一台：它的会话一起消失
            hosts.value = listOf(host("h1", "MY-PC"))
            state = withTimeout(5_000) { vm.state.first { it?.hosts?.size == 1 } }!!
            assertEquals(listOf("h1/a", "h1/b"), state.sessions.map { it.key }.sorted())
            hosts.value = emptyList()
            assertEquals(emptyList<HostSlice>(), withTimeout(5_000) { vm.state.first { it?.hosts?.isEmpty() == true } }!!.hosts)
        }

    /** 各台电脑的时钟不一样快：时间都换成手机的时钟再合在一起排。 */
    @Test
    fun timesAreMovedToThePhoneClockBeforeMerging() =
        runBlocking<Unit> {
            val vm = viewModel()
            val hour = 3_600_000L
            states.value =
                mapOf(
                    // h1 的时钟快一小时：它写的 10 点其实是手机的 9 点，比 h2 的 9 点半早
                    "h1" to online(session("early", SessionStatus.IDLE, 10 * hour)).copy(clockOffsetMillis = hour),
                    "h2" to online(session("late", SessionStatus.IDLE, 9 * hour + hour / 2)),
                )
            val state = withTimeout(5_000) { vm.state.first { it?.sessions?.size == 2 } }!!
            assertEquals(listOf("h2/late", "h1/early"), state.sections.recent.map { it.key })
            assertEquals(
                9 * hour,
                state
                    .host("h1")
                    ?.sessions
                    ?.single()
                    ?.updatedAt,
            )
        }

    @Test
    fun theFilterShowsOneComputer() =
        runBlocking<Unit> {
            val vm = viewModel()
            states.value = mapOf("h1" to online(session("a", SessionStatus.IDLE, 1)), "h2" to online(session("b", SessionStatus.IDLE, 2)))
            withTimeout(5_000) { vm.state.first { it?.sessions?.size == 2 } }
            vm.chooseFilter("h2")
            var state = withTimeout(5_000) { vm.state.first { it?.activeFilter == "h2" } }!!
            assertEquals(listOf("h2/b"), state.sessions.map { it.key })
            assertEquals(listOf("LAB"), state.shown.map { it.name })
            // 筛选到一台时，新任务也开在那台上
            assertEquals("h2", state.taskHost)
            // 那台被移除了：回到全部电脑
            hosts.value = listOf(host("h1", "MY-PC"))
            state = withTimeout(5_000) { vm.state.first { it?.hosts?.size == 1 } }!!
            assertNull(state.activeFilter)
            assertEquals(listOf("h1/a"), state.sessions.map { it.key })
            vm.chooseFilter(null)
            assertNull(withTimeout(5_000) { vm.state.first { it?.filter == null } }!!.activeFilter)
        }

    /** 还有电脑连着时，连不上的不占首页，只有顶栏的小点；重连时在「连接中」和「连不上」之间来回变，结果一样。 */
    @Test
    fun anUnreachableComputerIsOnlyADotWhileAnotherIsOnline() {
        val good = HostSlice("h1", "台式机", LinkStatus.Online(HostAddress("10.0.0.1", 3190)))
        for (status in listOf(LinkStatus.Offline(OfflineReason.UNREACHABLE, 1_000), LinkStatus.Connecting)) {
            val bad = HostSlice("h2", "笔记本", status)
            val home = HomeState(listOf(good, bad))
            assertEquals(emptyList<HostSlice>(), home.bannerHosts)
            assertEquals(StatusTone.NORMAL, home.hiddenProblem)
            // 只看这一台、或者一台都没连上：写完整的说明，不再加点
            for (alone in listOf(home.copy(filter = "h2"), HomeState(listOf(bad)))) {
                assertEquals(listOf(bad), alone.bannerHosts)
                assertNull(alone.hiddenProblem)
            }
        }
        val old = HostSlice("h3", "旧电脑", LinkStatus.DshIncompatible("9.0.0"))
        assertEquals(StatusTone.WAITING, HomeState(listOf(good, old)).hiddenProblem)
        assertNull(HomeState(listOf(good)).hiddenProblem)
        assertEquals(emptyList<HostSlice>(), HomeState(listOf(good)).bannerHosts)
    }

    /** 【反向】证书不匹配、配对失效不能悄悄藏起来：别的电脑连着时也要写在首页上。 */
    @Test
    fun aRefusedOrRevokedComputerIsAlwaysShown() {
        val good = HostSlice("h1", "台式机", LinkStatus.Online(HostAddress("10.0.0.1", 3190)))
        for (status in listOf(LinkStatus.FingerprintMismatch(), LinkStatus.NeedsPairing(PairingReason.TOKEN_REVOKED))) {
            val bad = HostSlice("h2", "笔记本", status)
            val home = HomeState(listOf(good, bad))
            assertEquals(listOf(bad), home.bannerHosts)
            assertNull(home.hiddenProblem)
        }
    }

    /** 新任务默认开在上次那台电脑上，它没连上时换成在线的；点过项目组的「＋」就开在那个项目的电脑上。 */
    @Test
    fun theNewTaskGoesToTheLastOnlineComputerOrTheChosenProject() =
        runBlocking<Unit> {
            val vm = viewModel(lastHost = "h2")
            states.value =
                mapOf(
                    "h1" to online(),
                    "h2" to HostLiveState(LinkStatus.Offline(OfflineReason.UNREACHABLE, 1_000)),
                )
            assertEquals("h1", withTimeout(5_000) { vm.state.first { it?.hosts?.size == 2 } }!!.taskHost)
            states.value = states.value + ("h2" to online())
            assertEquals("h2", withTimeout(5_000) { vm.state.first { it?.taskHost == "h2" } }!!.taskHost)

            val kite = Workspace("w1", "Kite", "/code/kite")
            vm.targetProject("h1", kite)
            assertEquals("h1", withTimeout(5_000) { vm.state.first { it?.taskHost == "h1" } }!!.taskHost)
            assertEquals(ProjectPick.Existing(kite), withTimeout(5_000) { vm.newTask.first { it.project != null } }.project)
            // 返回键：不再指定这个项目，回到上次那台
            vm.clearTarget()
            assertEquals("h2", withTimeout(5_000) { vm.state.first { it?.taskHost == "h2" } }!!.taskHost)
            assertNull(vm.newTask.value.project)

            // 任务开始了：记住这台电脑
            vm.consumeStarted("h1")
            assertEquals(listOf("h1"), savedHosts)
        }

    /** 「所有会话」里点「＋」：选中项目，请求首页展开输入框；首页展开后清掉，不会再展开一次。首页自己的「＋」不走这个请求。 */
    @Test
    fun allSessionsPlusAsksTheHomeToOpenTheNewTaskOnce() =
        runBlocking<Unit> {
            val vm = viewModel()
            states.value = mapOf("h1" to online(), "h2" to online())
            withTimeout(5_000) { vm.state.first { it?.hosts?.size == 2 } }
            val kite = Workspace("w1", "Kite", "/code/kite")
            vm.targetProject("h2", kite)
            assertEquals(false, vm.openNewTask.value)
            vm.openNewTaskIn("h2", kite)
            assertEquals(true, vm.openNewTask.value)
            assertEquals("h2", withTimeout(5_000) { vm.state.first { it?.taskHost == "h2" } }!!.taskHost)
            assertEquals(ProjectPick.Existing(kite), withTimeout(5_000) { vm.newTask.first { it.project != null } }.project)
            vm.newTaskOpened()
            assertEquals(false, vm.openNewTask.value)
        }

    /** 选了另一台电脑上的 agent 或项目：新任务换到那台电脑上，原来那台上这次选的项目丢掉。 */
    @Test
    fun choosingAnAgentOrProjectOnAnotherComputerMovesTheNewTask() =
        runBlocking<Unit> {
            val vm = viewModel(lastHost = "h1")
            val agents = listOf(AgentInfo("claude", "Claude Code"), AgentInfo("agy", "Antigravity"))
            states.value = mapOf("h1" to online(), "h2" to online().copy(agents = agents))
            withTimeout(5_000) { vm.state.first { it?.taskHost == "h1" && it.hosts.size == 2 } }
            val kite = Workspace("w1", "Kite", "/code/kite")
            vm.chooseProject("h1", ProjectPick.Existing(kite))
            assertEquals(ProjectPick.Existing(kite), withTimeout(5_000) { vm.newTask.first { it.project != null } }.project)

            vm.chooseAgent("h2", "agy")
            withTimeout(5_000) { vm.state.first { it?.taskHost == "h2" } }
            val task = withTimeout(5_000) { vm.newTask.first { it.agent == "agy" } }
            assertNull("换到那台电脑上次用的项目", task.project)

            // 回到第一台电脑上选「不放进项目」：之前选的 Kite 已经丢掉
            vm.chooseProject("h1", ProjectPick.None)
            withTimeout(5_000) { vm.state.first { it?.taskHost == "h1" } }
            assertEquals(ProjectPick.None, withTimeout(5_000) { vm.newTask.first { it.project != null } }.project)
            // 没有这台电脑：什么也不变
            vm.chooseAgent("gone", "agy")
            vm.chooseProject("gone", ProjectPick.None)
            assertEquals("h1", vm.state.value?.taskHost)
        }

    /** 票据上的事项用它自己那台电脑处理；处理完马上从票据上去掉，不等插件推送，另一台的不受影响。 */
    @Test
    fun aTicketIsAnsweredThroughItsOwnComputer() =
        runBlocking<Unit> {
            val vm = viewModel()
            val first = Attention("a1", "w", AttentionKind.APPROVAL, approval = Approval("bash", "r"), createdAt = 0)
            val second = Attention("a2", "w", AttentionKind.APPROVAL, approval = Approval("bash", "r"), createdAt = 1)
            states.value =
                mapOf(
                    "h1" to online(session("w", SessionStatus.WAITING, 1)).copy(attention = mapOf("a1" to first)),
                    "h2" to online(session("w", SessionStatus.WAITING, 1)).copy(attention = mapOf("a2" to second)),
                )
            val state = withTimeout(5_000) { vm.state.first { it?.sections?.waiting?.size == 2 } }!!
            assertEquals(listOf("waiting:h1/w", "waiting:h2/w"), state.sections.waiting.map { it.key })
            assertEquals(listOf(first, second), state.sections.waiting.map { it.attention })

            vm.actions("h2").onDecide(second, ApprovalDecision.ALLOW)
            val after =
                withTimeout(5_000) {
                    vm.state.first {
                        it
                            ?.sections
                            ?.waiting
                            ?.last()
                            ?.attention == null
                    }
                }!!
            assertEquals(listOf("h2:a2"), answers)
            assertEquals(
                first,
                after.sections.waiting
                    .first()
                    .attention,
            )
            // 没有这台电脑：什么也不做
            vm.actions("gone").onDecide(first, ApprovalDecision.ALLOW)
            assertEquals(listOf("h2:a2"), answers)
        }

    @Test
    fun attentionOutsideAnyListedSessionIsShownSeparately() {
        val approval =
            io.github.qianyeeew.kite.data.api
                .Approval("bash")

        fun item(
            id: String,
            sessionId: String,
        ) = io.github.qianyeeew.kite.data.api
            .Attention(id, sessionId, AttentionKind.APPROVAL, approval = approval, createdAt = 0)
        val state =
            HostLiveState(
                LinkStatus.Online(address),
                sessions = mapOf("s1" to session("s1", SessionStatus.WAITING, 0)),
                attention =
                    listOf(
                        // 属于 s1
                        item("a-s1", "s1"),
                        // 子代理的，s1 的摘要里列出了它（session() 给 waiting 的会话加上 a-<id>）
                        item("a-x", "sub-1").copy(attentionId = "a-s1-sub"),
                        // 不属于任何会话
                        item("a-orphan", "sub-2"),
                    ).associateBy { it.attentionId },
            )
        val listed =
            state.copy(
                sessions =
                    mapOf(
                        "s1" to state.sessions.getValue("s1").copy(attention = listOf(AttentionRef("a-s1-sub", AttentionKind.APPROVAL))),
                    ),
            )
        assertEquals(listOf("a-orphan"), otherAttention(listed).map { it.attentionId })
        assertEquals(emptyList<String>(), otherAttention(null).map { it.attentionId })
    }

    private fun viewModel(lastHost: String? = null) =
        HomeViewModel(
            hosts,
            states,
            depsOf = { hostId ->
                HostHomeDeps(creator, PluginProjectBackend { null }, responder = { id, _ -> answers += "$hostId:$id" })
            },
            lastHost = flowOf(lastHost),
            saveLastHost = { savedHosts += it },
        )

    private fun online(vararg sessions: SessionSummary) =
        HostLiveState(LinkStatus.Online(address), sessions = sessions.associateBy { it.sessionId })

    private fun session(
        id: String,
        status: SessionStatus,
        updatedAt: Long,
    ) = SessionSummary(
        sessionId = id,
        status = status,
        updatedAt = updatedAt,
        attention = if (status == SessionStatus.WAITING) listOf(AttentionRef("a-$id", AttentionKind.APPROVAL)) else emptyList(),
    )

    private class FakeCreator : SessionCreator {
        var workspaces = emptyList<Workspace>()
        var workspacesError: Exception? = null
        var createError: Exception? = null
        var gate: CompletableDeferred<Unit>? = null
        val created = mutableListOf<String?>()

        override suspend fun workspaces(): List<Workspace> {
            workspacesError?.let { throw it }
            return workspaces
        }

        override suspend fun create(
            workspaceId: String?,
            agent: String?,
        ): String {
            created += workspaceId
            gate?.await()
            createError?.let { throw it }
            return "s_new"
        }

        override suspend fun models(agent: String?) = ModelList(default = null, models = emptyList())

        override suspend fun presets(agent: String?) = PermissionPresetList(default = null, presets = emptyList())

        override suspend fun setModel(
            sessionId: String,
            model: ModelRef,
        ) = Unit

        override suspend fun setPreset(
            sessionId: String,
            preset: String,
        ) = Unit

        override suspend fun prompt(
            sessionId: String,
            message: OutgoingMessage,
        ) = Unit
    }
}
