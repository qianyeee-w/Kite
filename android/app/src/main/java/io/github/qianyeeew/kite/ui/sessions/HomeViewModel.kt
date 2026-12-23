package io.github.qianyeeew.kite.ui.sessions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.qianyeeew.kite.data.api.AgentInfo
import io.github.qianyeeew.kite.data.api.Attention
import io.github.qianyeeew.kite.data.api.ModelList
import io.github.qianyeeew.kite.data.api.ModelRef
import io.github.qianyeeew.kite.data.api.OutgoingMessage
import io.github.qianyeeew.kite.data.api.PermissionPresetList
import io.github.qianyeeew.kite.data.api.PluginApi
import io.github.qianyeeew.kite.data.api.SessionSummary
import io.github.qianyeeew.kite.data.api.ThinkingLevelList
import io.github.qianyeeew.kite.data.api.Workspace
import io.github.qianyeeew.kite.data.host.Host
import io.github.qianyeeew.kite.data.live.HostLiveState
import io.github.qianyeeew.kite.data.live.LinkStatus
import io.github.qianyeeew.kite.data.live.LiveEvent
import io.github.qianyeeew.kite.data.live.OfflineException
import io.github.qianyeeew.kite.data.seen.Reconnect
import io.github.qianyeeew.kite.data.seen.SeenRecord
import io.github.qianyeeew.kite.data.seen.isUnread
import io.github.qianyeeew.kite.data.seen.offlineResults
import io.github.qianyeeew.kite.ui.attention.AttentionCardActions
import io.github.qianyeeew.kite.ui.attention.AttentionHandler
import io.github.qianyeeew.kite.ui.attention.AttentionResponder
import io.github.qianyeeew.kite.ui.attention.AttentionUi
import io.github.qianyeeew.kite.ui.attention.Resolution
import io.github.qianyeeew.kite.ui.chat.pendingAttention
import io.github.qianyeeew.kite.ui.common.toPhoneTime
import io.github.qianyeeew.kite.ui.hosts.MachineGroup
import io.github.qianyeeew.kite.ui.hosts.StatusTone
import io.github.qianyeeew.kite.ui.hosts.groupByMachine
import io.github.qianyeeew.kite.ui.hosts.machineKeys
import io.github.qianyeeew.kite.ui.hosts.menuStatus
import io.github.qianyeeew.kite.ui.hosts.offersRepair
import io.github.qianyeeew.kite.ui.hosts.statusOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 首页上一台电脑的内容。时间已经换成手机的时钟（[toPhoneTime]），几台电脑的会话可以直接比。 */
data class HostSlice(
    val hostId: String,
    val name: String,
    val status: LinkStatus,
    /** 不在线时是最后一次连接时的内容，可能已经过时。 */
    val sessions: List<SessionSummary> = emptyList(),
    /** 不属于列表中任何会话的待处理事项（例如子代理发起的）。 */
    val otherAttention: List<Attention> = emptyList(),
    /** 各会话最早的、还没在这台手机上处理完的事项（按会话 id）。 */
    val pending: Map<String, Attention> = emptyMap(),
    /** 这台电脑接的 agent（protocol.md 第 4 节「多个 agent」）。 */
    val agents: List<AgentInfo> = emptyList(),
    /** 这台电脑上登记的项目，用来显示项目名。 */
    val workspaces: List<Workspace> = emptyList(),
    /** 票据里处理事项的状态（提交中、失败），按事项 id。 */
    val attentionUi: Map<String, AttentionUi> = emptyMap(),
    /** 没看过结果的会话 id。 */
    val unread: Set<String> = emptySet(),
    /** 各会话没发出去的草稿（落地方案 B3），最近结果第二行显示「草稿：…」。 */
    val drafts: Map<String, String> = emptyMap(),
    /** 断线一段时间后重新连上，离线期间有新结果时的提示（设计规格 7.1）。 */
    val reconnect: ReconnectLine? = null,
    /** 属于哪台电脑（[io.github.qianyeeew.kite.ui.hosts.machineKeys]）：同一台电脑上的 DSH 插件和 host 相同。 */
    val machine: String = hostId,
) {
    val online: Boolean get() = status is LinkStatus.Online
}

/**
 * 首页的内容（设计规格「首页的排列」）：所有电脑的会话和事项合在一起排，顶栏可以筛选到一台。
 * 每条会话都带着它的电脑（[HostSession]），点进去、处理事项都用它自己那台电脑的连接。
 */
data class HomeState(
    /** 已配对的电脑，按配对的顺序。 */
    val hosts: List<HostSlice>,
    /** 只看这台电脑（电脑的 key，见 [HostSlice.machine]）；null 是全部电脑。 */
    val filter: String? = null,
    val grouping: HomeGrouping = HomeGrouping.PROJECT,
    /** 新任务开在哪台电脑上（见 [taskHost]）。 */
    val taskHost: String? = hosts.firstOrNull()?.hostId,
    /** 正在做的会话从什么时候开始（[RunningSince]）。 */
    val runningSince: Map<String, Long> = emptyMap(),
) {
    /** 筛选到的电脑；那台已经移除时为 null（回到全部电脑）。 */
    val activeFilter: String? = filter?.takeIf { key -> hosts.any { it.machine == key } }

    /** 按电脑分组：同一台电脑上的 DSH 插件和 host 合成一台（protocol.md 6.1「机器标识」）。 */
    val machines: List<MachineGroup<HostSlice>> = groupByMachine(hosts) { it.machine }

    /** 不止一台电脑：会话、提示前面要写电脑名。 */
    val manyMachines: Boolean = machines.size > 1

    /** 显示的几次配对（筛选到一台电脑时是它的几次配对）。 */
    val shown: List<HostSlice> = activeFilter?.let { key -> hosts.filter { it.machine == key } } ?: hosts

    /**
     * 要在首页最上面写连接状态的几次配对。还有电脑连着时，连不上的不写（只在顶栏加个小点，见 [hiddenProblem]）；
     * 证书不匹配、需要重新配对的始终写：它们不会自己恢复，要用户处理。
     */
    val bannerHosts: List<HostSlice> =
        shown.any { it.online }.let { anyOnline ->
            shown.filter { !it.online && (!anyOnline || it.status.offersRepair) }
        }

    /** 没写在首页上的连接问题里最要紧的一种，顶栏的小点用它的颜色；没有时为 null。 */
    val hiddenProblem: StatusTone? = (shown - bannerHosts.toSet()).mapNotNull { menuStatus(it.status)?.tone }.maxOrNull()

    /** 显示的电脑上的所有会话。 */
    val sessions: List<HostSession> = shown.flatMap { host -> host.sessions.map { HostSession(host.hostId, it) } }

    /** 各台电脑登记的项目。 */
    val workspaces: Map<String, List<Workspace>> = hosts.associate { it.hostId to it.workspaces }

    /** 同一种 agent 在两台以上电脑上都有：名字后面写电脑名（筛选到一台时不写）。 */
    val sharedAgents: Set<String> = sharedAgents(machines.associate { group -> group.key to group.members.flatMap { it.agents } })

    val sections: HomeSections =
        homeSections(
            sessions,
            shown.flatMap { host -> host.otherAttention.map { HostAttention(host.hostId, it) } },
            offline = shown.filterNot { it.online }.mapTo(HashSet()) { it.hostId },
            unread = shown.flatMapTo(HashSet()) { host -> host.unread.map { sessionKey(host.hostId, it) } },
            runningSince = runningSince,
        ) { entry -> host(entry.hostId)?.pending?.get(entry.session.sessionId) }

    fun host(hostId: String?): HostSlice? = hosts.firstOrNull { it.hostId == hostId }

    /** 和 [hostId] 在同一台电脑上的几次配对（包括它自己）有几次。 */
    fun pairingsOnMachine(hostId: String): Int = host(hostId)?.let { slice -> hosts.count { it.machine == slice.machine } } ?: 0
}

/** 首页上一台电脑要用的接口和本地记录（ViewModel 测试中替换成假的），都按这台电脑区分。 */
class HostHomeDeps(
    val creator: SessionCreator,
    val projectBackend: ProjectBackend,
    val responder: AttentionResponder = AttentionResponder { _, _ -> throw OfflineException() },
    val resolvedEvents: Flow<LiveEvent.AttentionResolved> = emptyFlow(),
    /** 新任务上一次用的项目（[NO_PROJECT] 是不指定）。 */
    val lastProject: Flow<String?> = flowOf(null),
    val saveLastProject: suspend (String) -> Unit = {},
    val lastAgent: Flow<String?> = flowOf(null),
    val saveLastAgent: suspend (String) -> Unit = {},
    /** 「用已有的文件夹」「新建项目」上次用的位置（电脑上的路径）。 */
    val lastDirectory: Flow<String?> = flowOf(null),
    val saveLastDirectory: suspend (String) -> Unit = {},
    /** 这台电脑上哪些结果看过（[io.github.qianyeeew.kite.data.seen.ReadTracker.records]）。 */
    val seen: Flow<SeenRecord?> = flowOf(null),
    /** 这台电脑的重连提示（[io.github.qianyeeew.kite.data.seen.ReadTracker.reconnects]）。 */
    val reconnect: Flow<Reconnect?> = flowOf(null),
    val dismissReconnect: () -> Unit = {},
    /** 这台电脑上各会话的草稿。 */
    val drafts: Flow<Map<String, String>> = flowOf(emptyMap()),
)

/**
 * 首页上一台电脑的部分：处理事项、项目目录、新任务、新建和导入项目，都用这台电脑自己的连接。
 * 电脑被移除时 [close]，它的协程都停下。
 */
class HostHome(
    parent: CoroutineScope,
    val hostId: String,
    private val deps: HostHomeDeps,
    hosts: Flow<List<Host>>,
    states: Flow<Map<String, HostLiveState>>,
) {
    private val job = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + job)

    /** 票据里直接处理审批和提问，和会话页同一套提交逻辑（设计规格 7.1）。 */
    val attention = AttentionHandler(scope, deps.responder, deps.resolvedEvents)

    /** 已登记的项目（显示项目名）。页面可见、电脑在线时刷新。 */
    val catalog = WorkspaceCatalog(scope, deps.creator::workspaces)

    private val lastDirectory = deps.lastDirectory.stateIn(scope, SharingStarted.Eagerly, null)
    val projects = ProjectFlow(scope, deps.projectBackend, lastDirectory::value, deps.saveLastDirectory)

    private val agents = states.map { it[hostId]?.agents.orEmpty() }.stateIn(scope, SharingStarted.Eagerly, emptyList())
    private val lastAgent = deps.lastAgent.stateIn(scope, SharingStarted.Eagerly, null)

    /** 首页底部原地展开的新任务（设计规格 7.6），开在这台电脑上时用。 */
    val newTask = NewTaskFlow(scope, deps.creator, deps.saveLastProject, agents::value, lastAgent::value, deps.saveLastAgent)

    /** 新任务默认的项目：上一次用的，见 [defaultProject]。 */
    val defaultProject: StateFlow<ProjectPick> =
        combine(catalog.state, deps.lastProject) { workspaces, last -> defaultProject(workspaces.workspaces, last) }
            .stateIn(scope, SharingStarted.Eagerly, ProjectPick.None)

    /** 这台电脑在首页上的内容；电脑已经不在列表里时为 null。 */
    val slice: Flow<HostSlice?> =
        combine(
            hosts.map { list -> list.firstOrNull { it.hostId == hostId }?.let { it to (machineKeys(list)[hostId] ?: hostId) } },
            states.map { it[hostId] },
            combine(catalog.state, attention.ui, ::Pair),
            combine(deps.seen, deps.reconnect, ::Pair),
            deps.drafts,
        ) { found, live, (catalogState, ui), (record, offline), drafts ->
            val (host, machine) = found ?: return@combine null
            val sessions = live?.sessions?.values.orEmpty()
            val offset = live?.clockOffsetMillis ?: 0
            // 在这台手机上已经处理完的事项马上从票据上去掉，不等插件推送
            val done = { a: Attention -> ui[a.attentionId]?.resolution != null }
            HostSlice(
                hostId = hostId,
                name = host.name,
                status = statusOf(host, live),
                sessions = sessions.map { it.inPhoneTime(offset) },
                otherAttention = otherAttention(live).filterNot(done).map { it.inPhoneTime(offset) },
                pending =
                    sessions
                        .mapNotNull { s ->
                            pendingAttention(live, s, s.sessionId).firstOrNull { !done(it) }?.let { s.sessionId to it.inPhoneTime(offset) }
                        }.toMap(),
                agents = live?.agents.orEmpty(),
                workspaces = catalogState.workspaces,
                attentionUi = ui,
                unread = sessions.filter { record.isUnread(it) }.mapTo(HashSet()) { it.sessionId },
                drafts = drafts,
                reconnect =
                    offline?.let { r ->
                        offlineResults(sessions, record, r, offset).takeIf { it > 0 }?.let { ReconnectLine(r.offlineMillis, it) }
                    },
                machine = machine,
            )
        }

    /** 用户滑动了列表：重连提示消失。 */
    fun dismissReconnect() = deps.dismissReconnect()

    fun close() = job.cancel()
}

/** 会话的时间换成手机的时钟。 */
private fun SessionSummary.inPhoneTime(offset: Long): SessionSummary =
    copy(
        updatedAt = toPhoneTime(updatedAt, offset),
        activity = activity?.let { a -> a.copy(startedAt = a.startedAt?.let { toPhoneTime(it, offset) }) },
        lastTurn =
            lastTurn?.let { turn ->
                turn.copy(endedAt = turn.endedAt?.let { toPhoneTime(it, offset) })
            },
    )

private fun Attention.inPhoneTime(offset: Long): Attention = copy(createdAt = toPhoneTime(createdAt, offset))

/**
 * 首页（设计规格「首页的排列」）：所有已配对电脑的会话和事项合在一起。每台电脑一个 [HostHome]，随电脑的增删创建和关闭。
 * 会话来自各台电脑的实时连接（`hello` 和之后的 `session.*` 事件），不单独请求 `/v1/sessions`。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val hosts: Flow<List<Host>>,
    private val states: Flow<Map<String, HostLiveState>>,
    private val depsOf: (hostId: String) -> HostHomeDeps,
    /** 最近结果的排法（存在本地设置里，见 [io.github.qianyeeew.kite.data.settings.SettingsRepository.homeGrouping]）。 */
    grouping: Flow<String?> = flowOf(null),
    private val saveGrouping: suspend (HomeGrouping) -> Unit = {},
    /** 上一次开新任务的电脑。 */
    lastHost: Flow<String?> = flowOf(null),
    private val saveLastHost: suspend (String) -> Unit = {},
) : ViewModel() {
    private val homes = MutableStateFlow<Map<String, HostHome>>(emptyMap())

    /** 顶栏筛选到的电脑；null 是全部电脑。只在这次打开期间有效。 */
    private val filter = MutableStateFlow<String?>(null)

    /** 点过项目组「＋」的那台电脑（新任务开在它上面）。 */
    private val chosenHost = MutableStateFlow<String?>(null)
    private val openRequest = MutableStateFlow(false)

    /** 「所有会话」里点了「＋」：首页要展开新任务。展开后由 [newTaskOpened] 清掉。 */
    val openNewTask: StateFlow<Boolean> = openRequest.asStateFlow()

    private val runningSince = RunningSince()

    init {
        viewModelScope.launch { hosts.collect { list -> sync(list.map { it.hostId }) } }
    }

    /** 电脑增删：新电脑建一个 [HostHome]，移除的电脑关掉它的。 */
    private fun sync(ids: List<String>) {
        val current = homes.value
        current.filterKeys { it !in ids }.values.forEach(HostHome::close)
        homes.value = ids.associateWith { id -> current[id] ?: HostHome(viewModelScope, id, depsOf(id), hosts, states) }
    }

    private val slices: StateFlow<List<HostSlice>?> =
        homes
            .flatMapLatest { map ->
                if (map.isEmpty()) flowOf(emptyList()) else combine(map.values.map { it.slice }) { it.filterNotNull() }
            }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val lastHostValue = lastHost.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** 新任务开在哪台电脑上，见 [taskHost]。 */
    private val taskHostId: StateFlow<String?> =
        combine(slices, chosenHost, filter, lastHostValue) { list, chosen, only, last ->
            list?.let { all ->
                taskHost(
                    all.map { it.hostId },
                    all.filter { it.online }.mapTo(HashSet()) { it.hostId },
                    chosen,
                    only,
                    last,
                    all.associate { it.hostId to it.machine },
                )
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** null 表示还在读取。 */
    val state: StateFlow<HomeState?> =
        combine(slices, filter, grouping, taskHostId) { list, only, groupingName, task ->
            list ?: return@combine null
            HomeState(
                hosts = list,
                filter = only,
                grouping = HomeGrouping.of(groupingName),
                taskHost = task,
                // 所有电脑的都记：筛选掉的电脑回来时顺序不变
                runningSince = runningSince.update(list.flatMap { host -> host.sessions.map { HostSession(host.hostId, it) } }),
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    private fun home(hostId: String?): HostHome? = hostId?.let { homes.value[it] }

    private val taskHome: Flow<HostHome?> = combine(homes, taskHostId) { map, id -> id?.let(map::get) }

    /** 新任务（开在 [HomeState.taskHost] 上）。 */
    val newTask: StateFlow<NewTaskState> =
        taskHome
            .flatMapLatest { it?.newTask?.state ?: flowOf(NewTaskState()) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, NewTaskState())

    val defaultProject: StateFlow<ProjectPick> =
        taskHome
            .flatMapLatest { it?.defaultProject ?: flowOf(ProjectPick.None) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, ProjectPick.None)

    /** 新建项目、导入已有项目（在新任务的那台电脑上）。 */
    val projects: StateFlow<ProjectState?> =
        taskHome
            .flatMapLatest { it?.projects?.state ?: flowOf(null) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** 票据上显示过的事项在别处被处理时为 [Resolution.ELSEWHERE]（哪台电脑的都算），显示后调用 [dismissNotice]。 */
    val notice: StateFlow<Resolution?> =
        homes
            .flatMapLatest { map ->
                if (map.isEmpty()) {
                    flowOf(
                        null,
                    )
                } else {
                    combine(map.values.map { it.attention.notice }) { all -> all.firstOrNull { it != null } }
                }
            }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** 新任务用的那台电脑上的流程。 */
    fun task(): NewTaskFlow? = home(taskHostId.value)?.newTask

    fun taskProjects(): ProjectFlow? = home(taskHostId.value)?.projects

    /** 处理这台电脑上的事项。[onOpenChange] 是改动预览的「看全部」。 */
    fun actions(
        hostId: String,
        onOpenChange: ((Attention) -> Unit)? = null,
    ): AttentionCardActions = home(hostId)?.let { AttentionCardActions.of(it.attention, onOpenChange) } ?: AttentionCardActions()

    /** 票据上显示了这些事项（之后它们在别处被处理时会提示）。 */
    fun shown(items: List<WaitingItem>) {
        items.groupBy { it.hostId }.forEach { (hostId, list) -> home(hostId)?.attention?.shown(list.mapNotNull(::attentionIdOf)) }
    }

    fun dismissNotice() = homes.value.values.forEach { it.attention.dismissNotice() }

    /** 页面可见时刷新在线电脑的项目目录，并读新任务的模型和审批方式。 */
    fun refresh(online: Set<String>) {
        homes.value.forEach { (id, home) -> if (id in online) home.catalog.refresh() }
        task()?.loadOptions()
    }

    /** 最近结果上方切换了「按项目」「按时间」。 */
    fun chooseGrouping(grouping: HomeGrouping) {
        viewModelScope.launch { saveGrouping(grouping) }
    }

    /** 顶栏选了只看一台电脑（电脑的 key，null 是全部电脑）。之前点过的「＋」作废。 */
    fun chooseFilter(machine: String?) {
        filter.value = machine
        clearTarget()
    }

    /** 点了项目组的「＋」：新任务开在这个项目所在的电脑上，选上这个项目。 */
    fun targetProject(
        hostId: String,
        workspace: Workspace,
    ) = chooseProject(hostId, ProjectPick.Existing(workspace))

    /** 「所有会话」里项目组的「＋」：选中这个项目，回到首页时展开输入框。 */
    fun openNewTaskIn(
        hostId: String,
        workspace: Workspace,
    ) {
        targetProject(hostId, workspace)
        openRequest.value = true
    }

    /** 首页已经展开了输入框。 */
    fun newTaskOpened() {
        openRequest.value = false
    }

    /**
     * 输入框里选了项目（最上面那一排、「放进哪个项目」、项目组的「＋」）：新任务开在这个项目的电脑上。
     * 换到另一台电脑时，agent 是那台电脑上上次用的（[NewTaskFlow] 里还没选过时）。
     */
    fun chooseProject(
        hostId: String,
        pick: ProjectPick,
    ) {
        val target = home(hostId) ?: return
        homes.value.values
            .filter { it !== target }
            .forEach { it.newTask.clearProject() }
        chosenHost.value = hostId
        target.newTask.chooseProject(pick)
        target.newTask.loadOptions()
        target.catalog.refresh()
    }

    /** 选了 agent。它在另一台电脑上时，新任务换到那台电脑，项目换成那台电脑上上次用的。 */
    fun chooseAgent(
        hostId: String,
        agent: String,
    ) {
        val target = home(hostId) ?: return
        if (hostId != taskHostId.value) {
            homes.value.values.forEach { it.newTask.clearProject() }
            chosenHost.value = hostId
            target.catalog.refresh()
        }
        target.newTask.chooseAgent(agent)
    }

    /** 不再指定这次的项目（返回键）：回到默认的电脑和项目。 */
    fun clearTarget() {
        homes.value.values.forEach { it.newTask.clearProject() }
        chosenHost.value = null
    }

    /** 任务已经开始、界面进了会话：记住这台电脑，下次新任务默认开在它上面。 */
    fun consumeStarted(hostId: String) {
        home(hostId)?.newTask?.consumeStarted()
        chosenHost.value = null
        viewModelScope.launch { saveLastHost(hostId) }
    }

    /** 用户滑动了列表：所有电脑的重连提示消失。 */
    fun dismissReconnect() = homes.value.values.forEach(HostHome::dismissReconnect)

    /**
     * 项目创建或导入好了：在新任务里选上它（新建会话等用户写好任务再开始，不再立即创建）。
     * 刷新项目目录，让新项目出现在列表里。
     */
    fun useProject(workspace: Workspace) {
        val hostId = taskHostId.value ?: return
        val home = home(hostId) ?: return
        if (home.projects.state.value
                ?.workspace != workspace
        ) {
            return
        }
        home.projects.dismiss()
        chosenHost.value = hostId
        home.newTask.chooseProject(ProjectPick.Existing(workspace))
        home.catalog.refresh()
    }

    override fun onCleared() {
        homes.value.values.forEach(HostHome::close)
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

/** 票据对应的事项 id（会话在等、事项还没到时为 null）。 */
internal fun attentionIdOf(item: WaitingItem): String? = item.attention?.attentionId

/** 「刚重新连上。离线的 [offlineMillis] 里有 [results] 条新结果。」 */
data class ReconnectLine(
    val offlineMillis: Long,
    val results: Int,
)

/** 新建会话和开始新任务用到的接口（ViewModel 测试中替换成假的实现）。都是 protocol.md 里已有的接口，不在线时抛出 [OfflineException]。 */
interface SessionCreator {
    suspend fun workspaces(): List<Workspace>

    /** 返回新会话的 id。[workspaceId] 为 null 时由电脑决定工作目录；[agent] 为 null 时用电脑的默认 agent。 */
    suspend fun create(
        workspaceId: String?,
        agent: String? = null,
    ): String

    suspend fun models(agent: String? = null): ModelList

    suspend fun presets(agent: String? = null): PermissionPresetList

    suspend fun setModel(
        sessionId: String,
        model: ModelRef,
    )

    suspend fun setPreset(
        sessionId: String,
        preset: String,
    )

    /** 思考强度的列表（protocol.md 第 4 节「思考强度」）。只对有 `thinkingLevels` 能力的 agent 调用。 */
    suspend fun thinkingLevels(agent: String? = null): ThinkingLevelList = throw OfflineException()

    suspend fun setThinkingLevel(
        sessionId: String,
        level: String,
    ): Unit = throw OfflineException()

    /** 发消息。重试时传同一个 [OutgoingMessage]（requestId 不变，插件据此去重）。 */
    suspend fun prompt(
        sessionId: String,
        message: OutgoingMessage,
    )
}

/** 通过这台主机当前在线的连接调用插件（[io.github.qianyeeew.kite.data.live.ConnectionManager.api]）。 */
class PluginSessionCreator(
    private val api: () -> PluginApi?,
) : SessionCreator {
    override suspend fun workspaces(): List<Workspace> = connected().workspaces()

    override suspend fun create(
        workspaceId: String?,
        agent: String?,
    ): String = connected().createSession(workspaceId, agent)

    override suspend fun models(agent: String?): ModelList = connected().models(agent)

    override suspend fun presets(agent: String?): PermissionPresetList = connected().permissionPresets(agent)

    override suspend fun setModel(
        sessionId: String,
        model: ModelRef,
    ) {
        connected().setModel(sessionId, model)
    }

    override suspend fun setPreset(
        sessionId: String,
        preset: String,
    ) {
        connected().setPermissionPreset(sessionId, preset)
    }

    override suspend fun thinkingLevels(agent: String?): ThinkingLevelList = connected().thinkingLevels(agent)

    override suspend fun setThinkingLevel(
        sessionId: String,
        level: String,
    ) {
        connected().setThinkingLevel(sessionId, level)
    }

    override suspend fun prompt(
        sessionId: String,
        message: OutgoingMessage,
    ) = connected().prompt(sessionId, message)

    private fun connected() = api() ?: throw OfflineException()
}

/** 不属于任何会话的待处理事项：`sessionId` 不在会话列表中，也没有出现在任何会话摘要的 `attention` 里。 */
internal fun otherAttention(state: HostLiveState?): List<Attention> {
    if (state == null) return emptyList()
    val listed = state.sessions.values.flatMapTo(HashSet()) { s -> s.attention.map { it.attentionId } }
    return state.attention.values
        .filter { it.sessionId !in state.sessions && it.attentionId !in listed }
        .sortedBy { it.createdAt }
}
