package io.github.qianyeeew.kite.ui.sessions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.Workspace
import io.github.qianyeeew.kite.data.live.LinkStatus
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.attention.AttentionCardActions
import io.github.qianyeeew.kite.ui.attention.AttentionUi
import io.github.qianyeeew.kite.ui.attention.HomeTicket
import io.github.qianyeeew.kite.ui.attention.Resolution
import io.github.qianyeeew.kite.ui.chat.LocalImagePreparer
import io.github.qianyeeew.kite.ui.common.ChoiceChevron
import io.github.qianyeeew.kite.ui.common.ChoiceRow
import io.github.qianyeeew.kite.ui.common.Covered
import io.github.qianyeeew.kite.ui.common.DesignDivider
import io.github.qianyeeew.kite.ui.common.InlinePanel
import io.github.qianyeeew.kite.ui.common.KiteMark
import io.github.qianyeeew.kite.ui.common.LocalPanelDismiss
import io.github.qianyeeew.kite.ui.common.PillButton
import io.github.qianyeeew.kite.ui.common.SectionBand
import io.github.qianyeeew.kite.ui.common.SectionHeader
import io.github.qianyeeew.kite.ui.common.dismissPanelOnOutsideTap
import io.github.qianyeeew.kite.ui.common.relativeTime
import io.github.qianyeeew.kite.ui.common.rememberPanelDismiss
import io.github.qianyeeew.kite.ui.common.serverNow
import io.github.qianyeeew.kite.ui.hosts.HostRow
import io.github.qianyeeew.kite.ui.hosts.PairMethodDialog
import io.github.qianyeeew.kite.ui.hosts.color
import io.github.qianyeeew.kite.ui.hosts.menuStatus
import io.github.qianyeeew.kite.ui.hosts.needsAttention
import io.github.qianyeeew.kite.ui.hosts.offersRepair
import io.github.qianyeeew.kite.ui.hosts.offersRetry
import io.github.qianyeeew.kite.ui.hosts.statusDetail
import kotlinx.coroutines.flow.first

/** 页面上的导航操作。 */
class SessionListNavigation(
    /** 不为 null 时显示返回按钮（从别的页面进入一台电脑的会话列表）。首页没有返回。 */
    val onBack: (() -> Unit)?,
    val onOpenSession: (sessionId: String) -> Unit,
    val onOpenAttention: (attentionId: String) -> Unit,
    val onManageHost: () -> Unit,
    /** 不为 null 时菜单中有「添加电脑」（首页）。 */
    val onAddHost: ((manual: Boolean) -> Unit)?,
    val onRepair: (manual: Boolean) -> Unit,
    val onRetry: () -> Unit,
    val onOpenSettings: () -> Unit = {},
    /** 列表最上方的提示（例如后台运行的引导）。 */
    val hint: (@Composable () -> Unit)? = null,
    /** 已配对的电脑，左上角菜单里切换用。 */
    val hosts: List<HostRow> = emptyList(),
    val onSwitchHost: (hostId: String) -> Unit = {},
    /** 电脑菜单里点了有问题的电脑：进它的详情页（设计规格 7.7）。 */
    val onOpenHostDetail: (hostId: String) -> Unit = {},
    /** 新任务已经开始（会话已创建）：把没完成的步骤交给会话页，然后进入会话。 */
    val onTaskStarted: (StartedTask) -> Unit = { onOpenSession(it.sessionId) },
    /** 首页底部的「所有会话」和「还有 N 个结果」。 */
    val onOpenAllSessions: () -> Unit = {},
    /** 票据上改动预览的「看全部」。 */
    val onOpenApprovalChange: (attentionId: String) -> Unit = {},
)

@Composable
fun SessionListScreen(
    viewModel: SessionListViewModel,
    navigation: SessionListNavigation,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val newTask by viewModel.newTask.state.collectAsStateWithLifecycle()
    val defaultProject by viewModel.defaultProject.collectAsStateWithLifecycle()
    val project by viewModel.projects.state.collectAsStateWithLifecycle()
    val attentionNotice by viewModel.attention.notice.collectAsStateWithLifecycle()
    val preparer = LocalImagePreparer.current
    // 项目名来自电脑上登记的项目：页面可见并且在线时刷新一次
    val online = state?.status is LinkStatus.Online
    LifecycleStartEffect(online) {
        if (online) {
            viewModel.catalog.refresh()
            // 输入框下面常驻模型和审批方式，页面一打开就读
            viewModel.newTask.loadOptions()
        }
        onStopOrDispose {}
    }
    val current = state ?: return
    // 票据上显示过的事项在别处被处理时，提示「已在其他地方处理」。只算最上面那张：后面的只露出标题。
    // 放在界面里做：视图模型的状态没人看时就停
    val shown = current.sections.waiting.take(1)
    LaunchedEffect(shown) {
        viewModel.attention.shown(shown.mapNotNull(::attentionIdOf))
    }
    SessionListContent(
        state = current,
        navigation = navigation,
        newTask = newTask,
        defaultProject = defaultProject,
        newTaskActions =
            NewTaskActions(
                onExpand = {
                    viewModel.newTask.loadOptions()
                    viewModel.catalog.refresh()
                },
                onChooseProject = viewModel.newTask::chooseProject,
                onClearProject = viewModel.newTask::clearProject,
                onChooseModel = viewModel.newTask::chooseModel,
                onChoosePreset = viewModel.newTask::choosePreset,
                onChooseAgent = viewModel.newTask::chooseAgent,
                onStart = viewModel.newTask::start,
                onStarted = {
                    navigation.onTaskStarted(it)
                    viewModel.newTask.consumeStarted()
                },
                onAddImages = { uris -> viewModel.newTask.addImages(uris.map { uri -> suspend { preparer?.prepare(uri) } }) },
                onRemoveImage = viewModel.newTask::removeImage,
                onImagesUnavailable = viewModel.newTask::explainImages,
            ),
        onProject = viewModel.projects::open,
        attentionActions = AttentionCardActions.of(viewModel.attention) { navigation.onOpenApprovalChange(it.attentionId) },
        onGrouping = viewModel::chooseGrouping,
        onDismissReconnect = viewModel::dismissReconnect,
        attentionNotice = attentionNotice,
        onDismissAttentionNotice = viewModel.attention::dismissNotice,
    )
    project?.let { selection ->
        ProjectPickerDialog(
            state = selection,
            hostName = current.hostName,
            onBrowse = viewModel.projects::browse,
            onName = viewModel.projects::name,
            onSubmit = viewModel.projects::submit,
            onDismiss = viewModel.projects::dismiss,
            onStartSession = { selection.workspace?.let(viewModel::useProject) },
        )
    }
}

/**
 * 首页（设计规格 docs/design/kite-concept/README.md「首页的排列」、画板 `Main`）：顶栏是风筝记号、电脑名和「⋯」菜单。
 * 下面三段，顺序固定：
 * - 等你：一叠黄色票据，等得最久的在最上面，可以直接处理；没有事等你时整段不显示。
 * - 正在做：按开始时间，新开始的在上。
 * - 一条色带，然后是最近结果：默认按项目分组（每组最多 2 条，「还有 N 个结果」进所有会话），可以切换成按时间；
 *   项目组标题右边的「＋」在这个项目里开新任务。最底下是「所有会话」。
 * 底部是收起的输入框「新任务」和下面的「模型 · 审批方式」。
 */
@Composable
fun SessionListContent(
    state: SessionListState,
    navigation: SessionListNavigation,
    newTask: NewTaskState = NewTaskState(),
    defaultProject: ProjectPick = ProjectPick.None,
    newTaskActions: NewTaskActions = NewTaskActions(),
    onProject: (ProjectMode) -> Unit = {},
    attentionActions: AttentionCardActions = AttentionCardActions(),
    onGrouping: (HomeGrouping) -> Unit = {},
    onDismissReconnect: () -> Unit = {},
    attentionNotice: Resolution? = null,
    onDismissAttentionNotice: () -> Unit = {},
) {
    var choosingRepair by remember { mutableStateOf(false) }
    // 电脑列表（设计规格 6.10）
    var panel by remember { mutableStateOf<HomePanel?>(null) }
    // 从收起的输入框下面直接点了模型或审批方式：展开时先打开面板，不弹键盘
    var startMenu by remember { mutableStateOf<NewTaskMenu?>(null) }
    // 新任务：写过的字在收起后保留（设计规格 7.6）
    var taskText by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(newTask.started) {
        newTask.started?.let {
            taskText = ""
            expanded = false
            newTaskActions.onStarted(it)
        }
    }
    BackHandler(enabled = expanded) { expanded = false }
    // 点过某个项目的加号、还没开始写：返回键先取消这次的项目
    val target = newTask.project
    BackHandler(enabled = !expanded && target != null) { newTaskActions.onClearProject() }
    val hint = newTaskHint(target)
    BackHandler(enabled = panel != null) { panel = null }
    val listState = rememberLazyListState()
    // 电脑列表在列表最上面：列表滑下去了也要让它看得见
    LaunchedEffect(panel) { if (panel == HomePanel.HOSTS) listState.animateScrollToItem(0) }
    // 重连提示：用户滑动列表后消失（进入会话后由 ReadTracker 去掉）
    val reconnecting = state.reconnect != null
    LaunchedEffect(reconnecting, listState) {
        if (reconnecting) {
            snapshotFlow { listState.isScrollInProgress }.first { it }
            onDismissReconnect()
        }
    }
    val uncover = { panel = null }
    val online = state.status is LinkStatus.Online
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
            ) {
                HomeMoreMenu(onProject, navigation.onOpenSettings)
            }
        },
        bottomBar = {
            if (!expanded) {
                Covered(panel != null, uncover) {
                    Column(Modifier.fillMaxWidth().background(colors.page).navigationBarsPadding()) {
                        NewTaskBar(taskText, hint, targeted = target is ProjectPick.Existing, enabled = online) {
                            startMenu = null
                            expanded = true
                            newTaskActions.onExpand()
                        }
                        NewTaskOptions(newTask, open = null, enabled = online, onOpen = { menu ->
                            startMenu = menu
                            expanded = true
                            newTaskActions.onExpand()
                        })
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = colors.page,
    ) { padding ->
        val sections = state.sections
        val now = serverNow(System.currentTimeMillis(), state.clockOffsetMillis)
        val workspaces = remember(state.workspaces) { state.workspaces.associateBy { it.workspaceId } }
        val stale = Modifier.alpha(if (online) 1f else STALE_ALPHA)
        // 面板展开时，除了面板和触发它的那一行，其余内容都盖一层页面底色，点了收起
        val covered = panel != null
        LazyColumn(
            Modifier.padding(padding).fillMaxSize().testTag("home-list"),
            state = listState,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 16.dp),
        ) {
            item(key = "host-panel") {
                HostPanel(state, navigation, visible = panel == HomePanel.HOSTS, onDone = uncover)
            }
            navigation.hint?.let { hint ->
                item(key = "hint") { Covered(covered, uncover, Modifier.padding(top = 10.dp, bottom = 2.dp)) { hint() } }
            }
            if (!online) {
                item(key = "status") {
                    Covered(covered, uncover, Modifier.padding(top = 10.dp)) {
                        StatusBanner(
                            state.status,
                            hasSessions = state.sessions.isNotEmpty(),
                            navigation,
                            onRepair = { choosingRepair = true },
                        )
                    }
                }
            }
            state.reconnect?.let { line ->
                item(key = "reconnect") { Covered(covered, uncover, Modifier.padding(top = 10.dp)) { ReconnectNotice(line) } }
            }
            sections.waiting.firstOrNull()?.let { top ->
                item(key = "waiting") {
                    Covered(covered, uncover, Modifier.padding(top = 6.dp)) {
                        WaitingStack(
                            total = sections.waiting.size,
                            next = sections.waiting.getOrNull(1)?.let { waitingTitle(it) },
                            modifier = stale,
                        ) {
                            WaitingTicket(top, state, workspaces, now, online, attentionActions, navigation, sections.waiting.size)
                        }
                    }
                }
            }
            if (sections.running.isNotEmpty()) {
                item(key = "running-heading") {
                    Covered(covered, uncover, Modifier.padding(top = if (sections.waiting.isEmpty()) 6.dp else 24.dp)) {
                        SectionHeader(
                            stringResource(R.string.home_section_running),
                            Modifier.padding(start = 2.dp, end = 2.dp, bottom = 2.dp),
                        )
                    }
                }
                items(sections.running, key = { "running:${it.sessionId}" }) { session ->
                    Covered(covered, uncover) {
                        RunningRow(session, projectNameOf(session, workspaces), agentNameOf(state.agents, session.agent)) {
                            navigation.onOpenSession(session.sessionId)
                        }
                    }
                }
            }
            if (sections.recent.isNotEmpty()) {
                // 上面是还在进行的事，下面是做完的事，中间隔一条通栏的色带
                val active = sections.waiting.isNotEmpty() || sections.running.isNotEmpty()
                if (active) item(key = "band") { Covered(covered, uncover) { SectionBand(bleed = 20.dp) } }
                item(key = "recent-heading") {
                    Covered(
                        covered,
                        uncover,
                        Modifier.padding(top = if (active) 0.dp else 6.dp),
                    ) { RecentHeader(state.grouping, onGrouping) }
                }
                val byTime = state.grouping == HomeGrouping.TIME
                val limit = homeRowLimit(state.grouping)
                recentGroups(sections.recent, state.grouping, state.workspaces, now).forEach { group ->
                    if (!byTime) {
                        item(key = "group:${group.key}") {
                            Covered(covered, uncover) {
                                RecentGroupHeader(
                                    group,
                                    targeted = (target as? ProjectPick.Existing)?.workspace?.workspaceId == group.workspace?.workspaceId,
                                    onNewTask =
                                        group.workspace?.takeIf { online }?.let { workspace ->
                                            {
                                                // 点「＋」：输入框提示「在 <项目> 工作区新建任务」，不弹键盘；点输入框再开始写
                                                newTaskActions.onChooseProject(ProjectPick.Existing(workspace))
                                                newTaskActions.onExpand()
                                            }
                                        },
                                )
                            }
                        }
                    }
                    items(group.sessions.take(limit), key = { "recent:${it.sessionId}" }) { session ->
                        Covered(covered, uncover) {
                            ResultRow(
                                session,
                                agent = agentNameOf(state.agents, session.agent),
                                // 按项目分组时组名就是项目，按时间时每行带项目胶囊
                                project = if (byTime) projectNameOf(session, workspaces) else null,
                                unread = session.sessionId in sections.unread,
                                draft = state.drafts[session.sessionId],
                                online = online,
                                time = relativeTime(resultTime(session), now),
                                modifier = stale,
                            ) { navigation.onOpenSession(session.sessionId) }
                        }
                    }
                    val more = group.sessions.size - limit
                    if (more > 0) {
                        item(key = "more:${group.key}") {
                            Covered(covered, uncover) {
                                MoreResults(more, Modifier.testTag("group-more:${group.key}"), navigation.onOpenAllSessions)
                            }
                        }
                    }
                }
            }
            if (state.sessions.isNotEmpty()) {
                item(key = "all-sessions") {
                    Covered(covered, uncover, Modifier.padding(top = 14.dp)) { AllSessionsEntry(onClick = navigation.onOpenAllSessions) }
                }
            }
            if (state.sessions.isEmpty() && state.otherAttention.isEmpty() && online) {
                item(key = "empty") { Covered(covered, uncover) { EmptySessions() } }
            }
        }
    }
    if (expanded) {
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
                    project = target ?: defaultProject,
                    hint = hint,
                    online = online,
                    actions = newTaskActions,
                    startMenu = startMenu,
                    agents = state.agents,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .imePadding(),
                )
            }
        }
    }
    if (choosingRepair) {
        PairMethodDialog(
            title = stringResource(R.string.repair_method_title),
            onChoose = { manual ->
                choosingRepair = false
                navigation.onRepair(manual)
            },
            onDismiss = { choosingRepair = false },
        )
    }
}

/** 首页上原地展开的面板（设计规格 6.10）。 */
private enum class HomePanel { HOSTS, }

/**
 * 顶栏：电脑名（17 号 600）和一个小箭头，点了在顶栏下面展开电脑列表（设计规格 7.7）。
 * 只配对了一台电脑时不展开只有一行的列表：点电脑名直接进「电脑与设置」，小箭头朝右。
 */
@Composable
private fun HomeTopBar(
    state: SessionListState,
    navigation: SessionListNavigation,
    open: Boolean,
    onToggle: () -> Unit,
    more: @Composable () -> Unit,
) {
    val colors = DesignTheme.colors
    val single = navigation.hosts.size <= 1
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.page)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = if (navigation.onBack != null) 4.dp else 12.dp, end = 16.dp, top = 8.dp)
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        navigation.onBack?.let { back ->
            IconButton(onClick = back) {
                Icon(
                    painterResource(R.drawable.ic_dsh_chevron_left),
                    stringResource(R.string.action_back),
                    Modifier.size(20.dp),
                    tint = colors.text,
                )
            }
        }
        // 电脑名占满左边剩下的宽度（太长时截断），「⋯」贴在最右边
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
                    state.hostName,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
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
        more()
    }
}

/**
 * 顶栏右边的「⋯」：新建项目、导入已有项目，电脑与设置。最近结果的排法在「最近结果」右边切换。
 */
@Composable
private fun HomeMoreMenu(
    onProject: (ProjectMode) -> Unit,
    onSettings: () -> Unit,
) {
    val colors = DesignTheme.colors
    var open by remember { mutableStateOf(false) }
    val close = { action: () -> Unit ->
        open = false
        action()
    }
    Box {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(colors.fill)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.home_more)) { open = true }
                .testTag("home-more"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_dsh_more), stringResource(R.string.home_more), Modifier.size(20.dp), tint = colors.text)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(20.dp),
            containerColor = colors.panel,
            tonalElevation = 0.dp,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, colors.panelBorder),
            modifier = Modifier.widthIn(min = 220.dp).testTag("home-more-menu"),
        ) {
            MenuRow(stringResource(R.string.project_create), R.drawable.ic_dsh_folder, tag = "home-project-create") {
                close { onProject(ProjectMode.CREATE) }
            }
            MenuRow(stringResource(R.string.project_import), R.drawable.ic_dsh_folder, tag = "home-project-import") {
                close { onProject(ProjectMode.IMPORT) }
            }
            MenuRow(
                stringResource(R.string.computers_and_settings),
                R.drawable.ic_dsh_chevron_right,
                tag = "home-computers-settings-menu",
            ) {
                close(onSettings)
            }
        }
    }
}

/** 「⋯」菜单里的一行：左边一个图标的位置（没有图标时空着，文字对齐），圆角按下底块。 */
@Composable
private fun MenuRow(
    label: String,
    icon: Int?,
    selected: Boolean = false,
    tag: String,
    onClick: () -> Unit,
) {
    val colors = DesignTheme.colors
    Row(
        Modifier
            .padding(horizontal = 6.dp)
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.fill else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
            if (icon != null) Icon(painterResource(icon), null, Modifier.size(16.dp), tint = colors.text)
        }
        Text(
            label,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal),
            color = colors.text,
        )
    }
}

/**
 * 电脑列表（设计规格 7.7），每行高 48：当前电脑加粗带勾；其他正常的电脑点了切换过去；有问题的电脑右边一个短状态，
 * 点了不切换，进它的详情页；分隔线下面是「电脑与设置」。
 */
@Composable
private fun HostPanel(
    state: SessionListState,
    navigation: SessionListNavigation,
    visible: Boolean,
    onDone: () -> Unit,
) {
    InlinePanel(visible, Modifier.testTag("home-host-panel")) {
        navigation.hosts.forEach { host ->
            val current = host.hostId == state.hostId
            val problem = if (current) null else menuStatus(host.status)
            ChoiceRow(
                host.name,
                {
                    onDone()
                    when {
                        current -> Unit
                        problem != null -> navigation.onOpenHostDetail(host.hostId)
                        else -> navigation.onSwitchHost(host.hostId)
                    }
                },
                Modifier.testTag("home-host:${host.hostId}"),
                selected = current,
                trailing = problem?.let { stringResource(it.text) },
                trailingColor = problem?.tone?.color() ?: Color.Unspecified,
            )
        }
        if (navigation.hosts.isNotEmpty()) DesignDivider(Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        ChoiceRow(
            stringResource(R.string.computers_and_settings),
            {
                onDone()
                navigation.onOpenSettings()
            },
            Modifier.testTag("home-computers-settings"),
            trailingIcon = R.drawable.ic_dsh_chevron_right,
        )
    }
}

/** 不在线时显示连接状态和对应的操作。状态正常时不显示（设计原则 2）。 */
@Composable
private fun StatusBanner(
    status: LinkStatus,
    hasSessions: Boolean,
    navigation: SessionListNavigation,
    onRepair: () -> Unit,
) {
    val colors = DesignTheme.colors
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag("home-status"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            statusDetail(status),
            style = MaterialTheme.typography.bodySmall,
            color = if (status.needsAttention) colors.danger else colors.textSecondary,
        )
        if (hasSessions) {
            Text(stringResource(R.string.sessions_stale), style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        }
        if (status.offersRepair) {
            PillButton(stringResource(R.string.host_repair), onRepair, primary = true)
        } else if (status.offersRetry) {
            PillButton(stringResource(R.string.host_retry), navigation.onRetry)
        }
    }
}

/** 「等你」最上面的那张票据：会话的标题、agent、项目和等了多久；子代理发起的事项用事项本身的说明，点了进处理页。 */
@Composable
private fun WaitingTicket(
    item: WaitingItem,
    state: SessionListState,
    workspaces: Map<String, Workspace>,
    now: Long,
    online: Boolean,
    actions: AttentionCardActions,
    navigation: SessionListNavigation,
    total: Int,
) {
    val attention = item.attention
    val session = (item as? WaitingItem.Session)?.session
    HomeTicket(
        title = waitingTitle(item),
        meta =
            ticketMeta(
                agentNameOf(state.agents, session?.agent),
                session?.let { projectNameOf(it, workspaces) },
                relativeTime(item.since, now),
            ),
        attention = attention,
        ui = attention?.let { state.attentionUi[it.attentionId] } ?: AttentionUi(),
        actions = actions,
        onOpen = {
            when (item) {
                is WaitingItem.Session -> navigation.onOpenSession(item.session.sessionId)
                is WaitingItem.Orphan -> navigation.onOpenAttention(item.attention.attentionId)
            }
        },
        modifier = Modifier.testTag(item.key),
        total = total,
        cwd = session?.cwd,
        enabled = online,
    )
}

/** 重连提示（设计规格 7.1）：卡片下面一行灰字。 */
@Composable
private fun ReconnectNotice(line: ReconnectLine) {
    Text(
        stringResource(R.string.home_reconnected, offlineDuration(line.offlineMillis), line.results),
        style = MaterialTheme.typography.bodySmall,
        color = DesignTheme.colors.textSecondary,
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).testTag("home-reconnect"),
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

@Composable
private fun EmptySessions() {
    Column(Modifier.fillMaxWidth().padding(vertical = 48.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.sessions_empty_title), style = MaterialTheme.typography.titleMedium, color = DesignTheme.colors.text)
        Text(
            stringResource(R.string.sessions_empty_body),
            style = MaterialTheme.typography.bodySmall,
            color = DesignTheme.colors.textSecondary,
        )
    }
}

private const val STALE_ALPHA = 0.6f

/** 输入框展开时盖在首页上的那层页面底色（设计规格第 3 节：60%–78%）。 */
private const val SCRIM_ALPHA = 0.78f
