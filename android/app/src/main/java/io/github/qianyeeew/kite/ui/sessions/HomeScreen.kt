package io.github.qianyeeew.kite.ui.sessions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.Workspace
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.attention.AttentionCardActions
import io.github.qianyeeew.kite.ui.attention.AttentionUi
import io.github.qianyeeew.kite.ui.attention.HomeTicket
import io.github.qianyeeew.kite.ui.attention.Resolution
import io.github.qianyeeew.kite.ui.attention.displayDirectory
import io.github.qianyeeew.kite.ui.chat.LocalImagePreparer
import io.github.qianyeeew.kite.ui.common.CardEdge
import io.github.qianyeeew.kite.ui.common.ChoiceChevron
import io.github.qianyeeew.kite.ui.common.ChoiceRow
import io.github.qianyeeew.kite.ui.common.Covered
import io.github.qianyeeew.kite.ui.common.DesignDivider
import io.github.qianyeeew.kite.ui.common.InlinePanel
import io.github.qianyeeew.kite.ui.common.KiteMark
import io.github.qianyeeew.kite.ui.common.LocalPanelDismiss
import io.github.qianyeeew.kite.ui.common.PillButton
import io.github.qianyeeew.kite.ui.common.SectionHeader
import io.github.qianyeeew.kite.ui.common.cardSegment
import io.github.qianyeeew.kite.ui.common.dismissPanelOnOutsideTap
import io.github.qianyeeew.kite.ui.common.relativeTime
import io.github.qianyeeew.kite.ui.common.rememberPanelDismiss
import io.github.qianyeeew.kite.ui.hosts.PairMethodDialog
import io.github.qianyeeew.kite.ui.hosts.color
import io.github.qianyeeew.kite.ui.hosts.menuStatus
import io.github.qianyeeew.kite.ui.hosts.needsAttention
import io.github.qianyeeew.kite.ui.hosts.offersRepair
import io.github.qianyeeew.kite.ui.hosts.offersRetry
import io.github.qianyeeew.kite.ui.hosts.statusDetail
import kotlinx.coroutines.flow.first

/** 首页上的导航操作。会话、事项都带着它所在的电脑。 */
class HomeNavigation(
    val onOpenSession: (hostId: String, sessionId: String) -> Unit,
    val onOpenAttention: (hostId: String, attentionId: String) -> Unit,
    val onRepair: (hostId: String, manual: Boolean) -> Unit,
    val onRetry: (hostId: String) -> Unit,
    val onOpenSettings: () -> Unit = {},
    /** 列表最上方的提示（例如后台运行的引导）。 */
    val hint: (@Composable () -> Unit)? = null,
    /** 新任务已经开始（会话已创建）：把没完成的步骤交给会话页，然后进入会话。 */
    val onTaskStarted: (hostId: String, StartedTask) -> Unit = { hostId, task -> onOpenSession(hostId, task.sessionId) },
    /** 首页底部的「所有会话」和「还有 N 个结果」。 */
    val onOpenAllSessions: () -> Unit = {},
    /** 票据上改动预览的「看全部」。 */
    val onOpenApprovalChange: (hostId: String, attentionId: String) -> Unit = { _, _ -> },
)

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    navigation: HomeNavigation,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val newTask by viewModel.newTask.collectAsStateWithLifecycle()
    val defaultProject by viewModel.defaultProject.collectAsStateWithLifecycle()
    val project by viewModel.projects.collectAsStateWithLifecycle()
    val attentionNotice by viewModel.notice.collectAsStateWithLifecycle()
    val openNewTask by viewModel.openNewTask.collectAsStateWithLifecycle()
    val preparer = LocalImagePreparer.current
    // 项目名来自电脑上登记的项目；输入框下面常驻模型和审批方式。页面可见时、有电脑连上时刷新
    val online =
        state
            ?.hosts
            .orEmpty()
            .filter { it.online }
            .mapTo(HashSet()) { it.hostId }
    LifecycleStartEffect(online) {
        if (online.isNotEmpty()) viewModel.refresh(online)
        onStopOrDispose {}
    }
    val current = state?.takeIf { it.hosts.isNotEmpty() } ?: return
    // 票据上显示过的事项在别处被处理时，提示「已在其他地方处理」。只算最上面那张：后面的只露出标题。
    // 放在界面里做：视图模型的状态没人看时就停
    val shown = current.sections.waiting.take(1)
    LaunchedEffect(shown) { viewModel.shown(shown) }
    // 项目登记好了：回到输入框，选上它（发送时才开始会话，仍是用户明确操作）
    val registered = project?.workspace
    LaunchedEffect(registered) { registered?.let(viewModel::useProject) }
    // 文件夹那两页盖在首页上时，下面的内容不给读屏
    val covered = if (project != null) Modifier.clearAndSetSemantics {} else Modifier
    Box(Modifier.fillMaxSize().then(covered)) {
        HomeContent(
            state = current,
            navigation = navigation,
            newTask = newTask,
            defaultProject = defaultProject,
            newTaskActions =
                NewTaskActions(
                    onExpand = { viewModel.refresh(online) },
                    onChooseProject = viewModel::chooseProject,
                    onClearProject = viewModel::clearTarget,
                    onChooseModel = { viewModel.task()?.chooseModel(it) },
                    onChoosePreset = { viewModel.task()?.choosePreset(it) },
                    onChooseThinking = { viewModel.task()?.chooseThinkingLevel(it) },
                    onChooseAgent = viewModel::chooseAgent,
                    onStart = { text, pick -> viewModel.task()?.start(text, pick) == true },
                    onStarted = { started ->
                        current.taskHost?.let { hostId ->
                            navigation.onTaskStarted(hostId, started)
                            viewModel.consumeStarted(hostId)
                        }
                    },
                    onAddImages = { uris -> viewModel.task()?.addImages(uris.map { uri -> suspend { preparer?.prepare(uri) } }) },
                    onRemoveImage = { viewModel.task()?.removeImage(it) },
                    onImagesUnavailable = { viewModel.task()?.explainImages() },
                ),
            onProject = { mode -> viewModel.taskProjects()?.open(mode) },
            attentionActions = { hostId -> viewModel.actions(hostId) { navigation.onOpenApprovalChange(hostId, it.attentionId) } },
            onGrouping = viewModel::chooseGrouping,
            onFilter = viewModel::chooseFilter,
            onTargetProject = viewModel::targetProject,
            openNewTask = openNewTask,
            onNewTaskOpened = viewModel::newTaskOpened,
            onDismissReconnect = viewModel::dismissReconnect,
            attentionNotice = attentionNotice,
            onDismissAttentionNotice = viewModel::dismissNotice,
        )
    }
    project?.takeIf { it.workspace == null }?.let { selection ->
        val projects = viewModel.taskProjects() ?: return@let
        val host = current.host(current.taskHost)
        ProjectPage(
            state = selection,
            hostName = host?.name.orEmpty(),
            projects = host?.workspaces.orEmpty().map { it.path },
            actions =
                ProjectPageActions(
                    onBrowse = projects::browse,
                    onSelect = projects::select,
                    onName = projects::name,
                    onMode = projects::switchMode,
                    onSubmit = projects::submit,
                    onRetry = projects::retry,
                    onDismiss = projects::dismiss,
                ),
        )
    }
}

/**
 * 首页（设计规格 docs/design/kite-concept/README.md「首页的排列」、画板 `Main`）：所有电脑的会话和事项合在一起排。
 * 顶栏是风筝记号、「全部电脑」（点了可以筛选到一台）和进「电脑与设置」的显示器图标；没连上的电脑在最上面各写一段状态。下面三段，顺序固定：
 * - 等你：一叠黄色票据，等得最久的在最上面，可以直接处理；没有事等你时整段不显示。
 * - 正在做：按开始时间，新开始的在上。
 * - 一条色带，然后是最近结果：默认按项目分组（每组最多 2 条，「还有 N 个结果」进所有会话），可以切换成按时间；
 *   项目组标题右边的「＋」在这个项目里开新任务。最底下是「所有会话」。
 * 底部是收起的输入框，点了原地向上展开（画板 `NewTask`）：放进哪个项目、交给哪个 agent、模型和审批方式都在里面选。
 */
@Composable
fun HomeContent(
    state: HomeState,
    navigation: HomeNavigation,
    newTask: NewTaskState = NewTaskState(),
    defaultProject: ProjectPick = ProjectPick.None,
    newTaskActions: NewTaskActions = NewTaskActions(),
    onProject: (ProjectMode) -> Unit = {},
    /** 处理某台电脑上的事项。 */
    attentionActions: (hostId: String) -> AttentionCardActions = { AttentionCardActions() },
    onGrouping: (HomeGrouping) -> Unit = {},
    /** 顶栏选了只看一台电脑（null 是全部电脑）。 */
    onFilter: (hostId: String?) -> Unit = {},
    /** 项目组的「＋」：新任务开在这个项目所在的电脑上，输入框随即展开。 */
    onTargetProject: (hostId: String, Workspace) -> Unit = { _, _ -> },
    /** 从「所有会话」点「＋」回来：展开输入框，展开后用 [onNewTaskOpened] 清掉，只生效一次。 */
    openNewTask: Boolean = false,
    onNewTaskOpened: () -> Unit = {},
    onDismissReconnect: () -> Unit = {},
    attentionNotice: Resolution? = null,
    onDismissAttentionNotice: () -> Unit = {},
) {
    // 正在选重新配对方式的电脑
    var repairing by remember { mutableStateOf<String?>(null) }
    // 电脑列表（设计规格 6.10）
    var panel by remember { mutableStateOf<HomePanel?>(null) }
    // 「放进哪个项目」的单子（画板 `NewTaskMore`）
    var moreOpen by remember { mutableStateOf(false) }
    // 新任务：写过的字在收起后保留（设计规格 7.6）
    var taskText by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(false) }
    // 这次是从项目组的「＋」进来的：项目已经定了，展开后不再让人选
    var fromPlus by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(newTask.started) {
        newTask.started?.let {
            taskText = ""
            expanded = false
            fromPlus = false
            newTaskActions.onStarted(it)
        }
    }
    val expand = {
        expanded = true
        newTaskActions.onExpand()
    }
    LaunchedEffect(openNewTask) {
        if (openNewTask) {
            fromPlus = true
            expand()
            onNewTaskOpened()
        }
    }
    BackHandler(enabled = expanded && !moreOpen) { expanded = false }
    // 选过项目、又收起了：返回键先取消这次的项目
    val target = newTask.project
    BackHandler(enabled = !expanded && target != null) {
        fromPlus = false
        newTaskActions.onClearProject()
    }
    val hint = newTaskHint(target)
    BackHandler(enabled = panel != null) { panel = null }
    val listState = rememberLazyListState()
    // 电脑列表在列表最上面：列表滑下去了也要让它看得见
    LaunchedEffect(panel) { if (panel == HomePanel.HOSTS) listState.animateScrollToItem(0) }
    // 重连提示：用户滑动列表后消失（进入会话后由 ReadTracker 去掉）
    val reconnecting = state.shown.any { it.reconnect != null }
    LaunchedEffect(reconnecting, listState) {
        if (reconnecting) {
            snapshotFlow { listState.isScrollInProgress }.first { it }
            onDismissReconnect()
        }
    }
    val uncover = { panel = null }
    // 新任务那台电脑在不在线
    val taskSlice = state.host(state.taskHost)
    val online = taskSlice?.online == true
    val colors = DesignTheme.colors
    val snackbar = remember { SnackbarHostState() }
    val elsewhere = stringResource(R.string.attention_elsewhere)
    LaunchedEffect(attentionNotice) {
        if (attentionNotice == Resolution.ELSEWHERE) {
            snackbar.showSnackbar(elsewhere)
            onDismissAttentionNotice()
        }
    }
    Scaffold(
        topBar = {
            HomeTopBar(
                state,
                navigation,
                open = panel == HomePanel.HOSTS,
                onToggle = { panel = if (panel == HomePanel.HOSTS) null else HomePanel.HOSTS },
            )
        },
        bottomBar = {
            if (!expanded) {
                Covered(panel != null, uncover) {
                    Column(Modifier.fillMaxWidth().background(colors.page).navigationBarsPadding()) {
                        NewTaskBar(taskText, hint, targeted = target is ProjectPick.Existing, enabled = online, onClick = expand)
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = colors.page,
    ) { padding ->
        val sections = state.sections
        val now = System.currentTimeMillis()
        val projects = remember(state.workspaces) { state.workspaces.mapValues { (_, list) -> list.associateBy { it.workspaceId } } }
        val stale = { hostId: String -> Modifier.alpha(if (state.host(hostId)?.online == true) 1f else STALE_ALPHA) }
        val many = state.manyMachines
        // 面板展开时，除了面板和触发它的那一行，其余内容都盖一层页面底色，点了收起
        val covered = panel != null
        LazyColumn(
            Modifier.padding(padding).fillMaxSize().testTag("home-list"),
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 24.dp),
        ) {
            item(key = "host-panel") {
                HostPanel(state, onFilter, navigation.onOpenSettings, visible = panel == HomePanel.HOSTS, onDone = uncover)
            }
            navigation.hint?.let { hint ->
                item(key = "hint") { Covered(covered, uncover, Modifier.padding(top = 10.dp, bottom = 2.dp)) { hint() } }
            }
            // 都没连上、或者要重新配对的电脑各写一段。还有电脑连着时，连不上的只在顶栏加个小点，它的会话照上次的内容显示（变淡）
            state.bannerHosts.forEach { host ->
                item(key = "status:${host.hostId}") {
                    Covered(covered, uncover, Modifier.padding(top = 10.dp)) {
                        StatusBanner(
                            host,
                            label = pairingName(host, state.hosts).takeIf { many || state.pairingsOnMachine(host.hostId) > 1 },
                            onRetry = { navigation.onRetry(host.hostId) },
                            onRepair = { repairing = host.hostId },
                        )
                    }
                }
            }
            state.shown.forEach { host ->
                host.reconnect?.let { line ->
                    item(key = "reconnect:${host.hostId}") {
                        Covered(covered, uncover, Modifier.padding(top = 10.dp)) { ReconnectNotice(line, host.name.takeIf { many }) }
                    }
                }
            }
            sections.waiting.firstOrNull()?.let { top ->
                item(key = "waiting") {
                    Covered(covered, uncover, Modifier.padding(top = 6.dp)) {
                        WaitingStack(
                            total = sections.waiting.size,
                            next = sections.waiting.getOrNull(1)?.let { waitingTitle(it) },
                            modifier = stale(top.hostId),
                        ) {
                            WaitingTicket(top, state, projects, now, attentionActions(top.hostId), navigation, sections.waiting.size)
                        }
                    }
                }
            }
            if (sections.running.isNotEmpty()) {
                item(key = "running-heading") {
                    Covered(covered, uncover, Modifier.padding(top = if (sections.waiting.isEmpty()) 6.dp else 28.dp)) {
                        SectionHeader(
                            stringResource(R.string.home_section_running),
                            Modifier.padding(start = 4.dp, end = 4.dp, bottom = 10.dp),
                            count = sections.running.size,
                        )
                    }
                }
                // 正在做的几行拼成一张白卡
                itemsIndexed(sections.running, key = { _, it -> "running:${it.key}" }) { index, entry ->
                    Covered(
                        covered,
                        uncover,
                        Modifier.cardSegment(CardEdge.of(index, sections.running.size), colors.panel, colors.panelBorder),
                    ) {
                        RunningRow(
                            entry,
                            projectNameOf(entry.session, projects[entry.hostId].orEmpty()),
                            rowAgentLabel(state, entry.hostId, entry.session.agent),
                            first = index == 0,
                        ) { navigation.onOpenSession(entry.hostId, entry.session.sessionId) }
                    }
                }
            }
            if (sections.recent.isNotEmpty()) {
                // 上面是还在进行的事，下面是做完的事：各自的白卡之间留一段纸色空隙，不再用色带
                val active = sections.waiting.isNotEmpty() || sections.running.isNotEmpty()
                item(key = "recent-heading") {
                    Covered(
                        covered,
                        uncover,
                        Modifier.padding(top = if (active) 28.dp else 6.dp),
                    ) { RecentHeader(state.grouping, sections.recent.size, onGrouping) }
                }
                val byTime = state.grouping == HomeGrouping.TIME
                val limit = homeRowLimit(state.grouping)
                val groups = recentGroups(sections.recent, state.grouping, state.workspaces, now)
                val sharedNames = sharedProjectNames(groups) { state.host(it)?.machine ?: it }
                groups.forEachIndexed { groupIndex, group ->
                    // 一组一张白卡：按项目时组标题是卡的顶上一条，下面是几行和「还有 N 个结果」；按时间时只有一组，没有组标题
                    val shown = group.sessions.take(limit)
                    val more = group.sessions.size - limit
                    val parts = (if (byTime) 0 else 1) + shown.size + (if (more > 0) 1 else 0)
                    val gap = if (groupIndex > 0) 10.dp else 0.dp
                    if (!byTime) {
                        item(key = "group:${group.key}") {
                            Covered(
                                covered,
                                uncover,
                                Modifier.padding(top = gap).cardSegment(CardEdge.of(0, parts), colors.panel, colors.panelBorder),
                            ) {
                                val hostId = group.hostId
                                RecentGroupHeader(
                                    group,
                                    // 几台电脑上有同名的项目时才写电脑名
                                    hostName = hostId?.takeIf { group.name in sharedNames }?.let { state.host(it)?.name },
                                    targeted =
                                        hostId == state.taskHost &&
                                            (target as? ProjectPick.Existing)?.workspace?.workspaceId == group.workspace?.workspaceId,
                                    onNewTask =
                                        group.workspace?.takeIf { hostId != null && state.host(hostId)?.online == true }?.let { workspace ->
                                            // 点「＋」：选中这个项目，输入框直接展开、弹出键盘
                                            {
                                                onTargetProject(checkNotNull(hostId), workspace)
                                                fromPlus = true
                                                expand()
                                            }
                                        },
                                )
                            }
                        }
                    }
                    itemsIndexed(shown, key = { _, it -> "recent:${it.key}" }) { index, entry ->
                        val host = state.host(entry.hostId)
                        val part = index + if (byTime) 0 else 1
                        val top = if (byTime && index == 0) gap else 0.dp
                        Covered(
                            covered,
                            uncover,
                            Modifier.padding(top = top).cardSegment(CardEdge.of(part, parts), colors.panel, colors.panelBorder),
                        ) {
                            ResultRow(
                                entry,
                                agent = rowAgentLabel(state, entry.hostId, entry.session.agent),
                                // 按项目分组时组名就是项目，按时间时每行带项目胶囊
                                project = if (byTime) projectNameOf(entry.session, projects[entry.hostId].orEmpty()) else null,
                                unread = entry.key in sections.unread,
                                draft = host?.drafts?.get(entry.session.sessionId),
                                online = host?.online == true,
                                time = relativeTime(resultTime(entry.session), now),
                                modifier = stale(entry.hostId),
                                first = part == 0,
                            ) { navigation.onOpenSession(entry.hostId, entry.session.sessionId) }
                        }
                    }
                    if (more > 0) {
                        item(key = "more:${group.key}") {
                            Covered(covered, uncover, Modifier.cardSegment(CardEdge.BOTTOM, colors.panel, colors.panelBorder)) {
                                MoreResults(more, Modifier.testTag("group-more:${group.key}"), navigation.onOpenAllSessions)
                            }
                        }
                    }
                }
            }
            if (state.sessions.isNotEmpty()) {
                item(key = "all-sessions") {
                    Covered(covered, uncover, Modifier.padding(top = 16.dp)) { AllSessionsEntry(onClick = navigation.onOpenAllSessions) }
                }
            }
            val nothing = state.sessions.isEmpty() && sections.waiting.isEmpty()
            if (nothing && state.shown.any { it.online }) {
                item(key = "empty") { Covered(covered, uncover) { EmptySessions() } }
            }
        }
    }
    if (expanded) {
        val selected = taskProject(state.taskHost, target ?: defaultProject)
        // 选择丢了（例如进程被系统回收）就回到可以选项目的样子，不把默认的项目当成定下的
        val pinned = fromPlus && target is ProjectPick.Existing
        val agent = taskSlice?.agents?.let { agents -> agents.firstOrNull { it.id == newTask.agent } ?: agents.firstOrNull() }
        val choices =
            NewTaskChoices(
                chips = projectChips(recentProjects(state.hosts, state.taskHost), selected),
                selected = selected,
                where = listOfNotNull(taskSlice?.name, selected?.workspace?.path?.let(::displayDirectory)).joinToString(" "),
                // 项目定了就只列它那里的 agent：选别处的会换掉项目
                agentGroups = agentGroups(if (pinned) listOfNotNull(taskSlice) else state.hosts),
                agentHost = state.taskHost,
                agent = agent,
                pinned = pinned,
            )
        // 展开时后面的首页盖一层页面底色，点外面收起，已输入的内容保留。选项面板开着时，点外面先只收起面板
        val panelDismiss = rememberPanelDismiss()
        CompositionLocalProvider(LocalPanelDismiss provides panelDismiss) {
            Box(Modifier.fillMaxSize().dismissPanelOnOutsideTap(panelDismiss)) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(colors.page.copy(alpha = SCRIM_ALPHA))
                        .clickable(interactionSource = null, indication = null, onClickLabel = stringResource(R.string.new_task_collapse)) {
                            expanded =
                                false
                        }.testTag("new-task-scrim"),
                )
                NewTaskComposer(
                    text = taskText,
                    onText = { taskText = it },
                    state = newTask,
                    choices = choices,
                    hint = hint,
                    online = online,
                    actions = newTaskActions,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .imePadding(),
                    onMore = { moreOpen = true },
                )
            }
        }
        if (moreOpen) {
            MoreProjectsSheet(
                hosts = state.hosts,
                selected = selected,
                taskHost = state.taskHost,
                // 新建项目、用已有的文件夹要那台电脑上的 agent 能浏览目录
                directories = agent?.capabilities?.directories == true,
                onChoose = { choice ->
                    moreOpen = false
                    newTaskActions.onChooseProject(choice.hostId, choice.pick())
                },
                onProject = { mode ->
                    moreOpen = false
                    onProject(mode)
                },
                onDismiss = { moreOpen = false },
            )
        }
    }
    repairing?.let { hostId ->
        PairMethodDialog(
            title = stringResource(R.string.repair_method_title),
            onChoose = { manual ->
                repairing = null
                navigation.onRepair(hostId, manual)
            },
            onDismiss = { repairing = null },
        )
    }
}

/** 首页上原地展开的面板（设计规格 6.10）。 */
private enum class HomePanel { HOSTS, }

/**
 * 顶栏：风筝记号、「全部电脑」或筛选到的那台电脑的名字（17 号 600）和一个小箭头，点了在顶栏下面展开电脑列表（设计规格 7.7）。
 * 只配对了一台电脑时不展开只有一行的列表：写这台电脑的名字，点了直接进「电脑与设置」，小箭头朝右。
 */
@Composable
private fun HomeTopBar(
    state: HomeState,
    navigation: HomeNavigation,
    open: Boolean,
    onToggle: () -> Unit,
) {
    val colors = DesignTheme.colors
    val single = state.machines.size <= 1
    val title =
        when {
            single ->
                state.hosts
                    .firstOrNull()
                    ?.name
                    .orEmpty()
            else -> state.host(state.activeFilter)?.name ?: stringResource(R.string.home_all_computers)
        }
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.page)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = 12.dp, end = 16.dp, top = 8.dp)
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 标题占满左边剩下的宽度（太长时截断），「电脑与设置」的图标贴在最右边
        Box(Modifier.weight(1f)) {
            Row(
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(
                        onClickLabel = stringResource(if (single) R.string.computers_and_settings else R.string.home_switch_host),
                        role = Role.Button,
                        onClick = if (single) navigation.onOpenSettings else onToggle,
                    ).padding(horizontal = 8.dp)
                    .testTag("home-host"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                KiteMark(height = 20.dp)
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                state.hiddenProblem?.let { tone ->
                    val label = stringResource(R.string.home_some_offline)
                    Box(
                        Modifier
                            .size(7.dp)
                            .background(tone.color(), CircleShape)
                            .semantics { contentDescription = label }
                            .testTag("home-offline-dot"),
                    )
                }
                if (single) {
                    Icon(
                        painterResource(R.drawable.ic_dsh_chevron_right),
                        null,
                        Modifier.size(14.dp).testTag("home-host-settings"),
                        tint = colors.textSecondary,
                    )
                } else {
                    ChoiceChevron(open, Modifier.size(14.dp))
                }
            }
        }
        val settings = stringResource(R.string.computers_and_settings)
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = settings, onClick = navigation.onOpenSettings)
                .testTag("home-settings"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_dsh_computer), settings, Modifier.size(22.dp), tint = colors.text)
        }
    }
}

/**
 * 电脑列表（设计规格 7.7），每行高 48：第一行「全部电脑」，下面每台电脑一行，点了只看这台；正在看的那行加粗带勾。
 * 有问题的电脑右边一个短状态（它的处理办法写在首页最上面）。分隔线下面是「电脑与设置」。
 */
@Composable
private fun HostPanel(
    state: HomeState,
    onFilter: (String?) -> Unit,
    onSettings: () -> Unit,
    visible: Boolean,
    onDone: () -> Unit,
) {
    InlinePanel(visible, Modifier.testTag("home-host-panel")) {
        ChoiceRow(
            stringResource(R.string.home_all_computers),
            {
                onDone()
                onFilter(null)
            },
            Modifier.testTag("home-host:all"),
            selected = state.activeFilter == null,
        )
        // 一台电脑一行：同一台电脑上的 DSH 插件和 host 合成一行（protocol.md 6.1「机器标识」），哪次配对有问题就写哪个
        state.machines.forEach { machine ->
            val host = machine.members.first()
            val problem = machine.members.firstNotNullOfOrNull { menuStatus(it.status) }
            ChoiceRow(
                host.name,
                {
                    onDone()
                    onFilter(machine.key)
                },
                Modifier.testTag("home-host:${machine.key}"),
                selected = machine.key == state.activeFilter,
                trailing = problem?.let { stringResource(it.text) },
                trailingColor = problem?.tone?.color() ?: Color.Unspecified,
            )
        }
        DesignDivider(Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        ChoiceRow(
            stringResource(R.string.computers_and_settings),
            {
                onDone()
                onSettings()
            },
            Modifier.testTag("home-computers-settings"),
            trailingIcon = R.drawable.ic_dsh_chevron_right,
            choice = false,
        )
    }
}

/**
 * 一台电脑没连上时显示连接状态和对应的操作（几台电脑时先写电脑名）。连上时不显示（设计原则 2）。
 * 它的会话照上次的内容显示，变淡。
 */
@Composable
private fun StatusBanner(
    host: HostSlice,
    /** 前面写的名字（几台电脑、或者同一台电脑上有几次配对时才写）。 */
    label: String?,
    onRetry: () -> Unit,
    onRepair: () -> Unit,
) {
    val colors = DesignTheme.colors
    val status = host.status
    Column(
        Modifier.fillMaxWidth().padding(bottom = 6.dp).testTag("home-status:${host.hostId}"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (label != null) {
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            statusDetail(status),
            style = MaterialTheme.typography.bodySmall,
            color = if (status.needsAttention) colors.danger else colors.textSecondary,
        )
        if (host.sessions.isNotEmpty()) {
            Text(stringResource(R.string.sessions_stale), style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        }
        if (status.offersRepair) {
            PillButton(stringResource(R.string.host_repair), onRepair, primary = true)
        } else if (status.offersRetry) {
            PillButton(stringResource(R.string.host_retry), onRetry)
        }
    }
}

/**
 * 「等你」最上面的那张票据：会话的标题、agent、项目和等了多久；子代理发起的事项用事项本身的说明，点了进处理页。
 * 处理、点进去都用这件事所在的那台电脑。
 */
@Composable
private fun WaitingTicket(
    item: WaitingItem,
    state: HomeState,
    projects: Map<String, Map<String, Workspace>>,
    now: Long,
    actions: AttentionCardActions,
    navigation: HomeNavigation,
    total: Int,
) {
    val attention = item.attention
    val host = state.host(item.hostId)
    val session = (item as? WaitingItem.Session)?.session
    HomeTicket(
        title = waitingTitle(item),
        meta =
            ticketMeta(
                agentLabel(state, item.hostId, session?.agent),
                session?.let { projectNameOf(it, projects[item.hostId].orEmpty()) },
                relativeTime(item.since, now),
            ),
        attention = attention,
        ui = attention?.let { host?.attentionUi?.get(it.attentionId) } ?: AttentionUi(),
        actions = actions,
        onOpen = {
            when (item) {
                is WaitingItem.Session -> navigation.onOpenSession(item.hostId, item.session.sessionId)
                is WaitingItem.Orphan -> navigation.onOpenAttention(item.hostId, item.attention.attentionId)
            }
        },
        modifier = Modifier.testTag(item.key),
        total = total,
        cwd = session?.cwd,
        enabled = host?.online == true,
    )
}

/** 重连提示（设计规格 7.1）：一行灰字。几台电脑时写是哪台（[hostName]）。 */
@Composable
private fun ReconnectNotice(
    line: ReconnectLine,
    hostName: String?,
) {
    val duration = offlineDuration(line.offlineMillis)
    Text(
        hostName?.let { stringResource(R.string.home_reconnected_on, it, duration, line.results) }
            ?: stringResource(R.string.home_reconnected, duration, line.results),
        style = MaterialTheme.typography.bodySmall,
        color = DesignTheme.colors.textSecondary,
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp).testTag("home-reconnect"),
    )
}

/** 离线了多久：不到一小时按分钟，不到两天按小时，再长按天。 */
@Composable
private fun offlineDuration(millis: Long): String {
    val minutes = (millis / 60_000).coerceAtLeast(1)
    return when {
        minutes < 60 -> stringResource(R.string.offline_minutes, minutes.toInt())
        minutes < 48 * 60 -> stringResource(R.string.offline_hours, (minutes / 60).toInt())
        else -> stringResource(R.string.offline_days, (minutes / (24 * 60)).toInt())
    }
}

/** 还没有会话（设计规格第 10 节「空状态」）：标题和一句话，指向底部的输入框；没有记号，也不用黄色。 */
@Composable
private fun EmptySessions() {
    Column(Modifier.fillMaxWidth().padding(top = 40.dp, bottom = 24.dp).testTag("sessions-empty")) {
        Text(
            stringResource(R.string.sessions_empty_title),
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 24.sp),
            fontWeight = FontWeight.SemiBold,
            color = DesignTheme.colors.text,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(R.string.sessions_empty_body),
            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
            color = DesignTheme.colors.textSecondary,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

private const val STALE_ALPHA = 0.6f

/** 输入框展开时盖在首页上的那层页面底色（设计规格第 3 节：60%–78%）。 */
private const val SCRIM_ALPHA = 0.78f
