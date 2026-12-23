package io.github.qianyeeew.kite.ui.sessions

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.SessionStatus
import io.github.qianyeeew.kite.data.api.Workspace
import io.github.qianyeeew.kite.ui.CodeTextStyles
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.attention.displayDirectory
import io.github.qianyeeew.kite.ui.common.CardEdge
import io.github.qianyeeew.kite.ui.common.DesignDivider
import io.github.qianyeeew.kite.ui.common.KiteMark
import io.github.qianyeeew.kite.ui.common.cardRowDivider
import io.github.qianyeeew.kite.ui.common.cardSegment
import io.github.qianyeeew.kite.ui.common.relativeTime
import io.github.qianyeeew.kite.ui.common.sessionTitleText

/** 所有会话（设计规格「所有会话」、画板 `AllSessions`）：和首页共用一个视图模型。 */
@Composable
fun AllSessionsScreen(
    viewModel: HomeViewModel,
    onBack: () -> Unit,
    onOpenSession: (hostId: String, sessionId: String) -> Unit,
    onNewTask: (hostId: String, Workspace) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val current = state?.takeIf { it.hosts.isNotEmpty() } ?: return
    AllSessionsContent(current, onBack, onOpenSession, onNewTask)
}

/**
 * 按项目分组看全部会话（首页筛选到一台电脑时只有那台的）：最近有动静的项目排在前面，不在任何项目里的会话
 * 归到最后一组「没放进项目」。两台电脑上的项目即使同名也分开。组标题是项目名（重名时下面一行写电脑名或路径，[projectNotes]），右边是会话数和「＋」（在这个项目里开新任务），点标题折叠或展开；
 * 一开始只展开第一组。展开的组先列最近 [ALL_GROUP_ROWS] 条，「显示更早的 N 个会话」列出其余的。
 * 每组一张白卡（和首页一样），卡与卡之间留纸色空隙，展开的组前后空得多一些。展开的组标题换成浅底，和下面的会话行分开；
 * 折叠的组只有白底的标题。卡片按行拆成几个 item（[cardSegment]），列表仍然逐行加载。
 * 正在做的会话前面有一个风蓝的小点，在等你的是小风筝。
 */
@Composable
fun AllSessionsContent(
    state: HomeState,
    onBack: () -> Unit,
    onOpenSession: (hostId: String, sessionId: String) -> Unit,
    onNewTask: (hostId: String, Workspace) -> Unit,
) {
    val colors = DesignTheme.colors
    val groups = remember(state.sessions, state.workspaces) { allSessionGroups(state.sessions, state.workspaces) }
    val notes = remember(groups, state.hosts) { projectNotes(groups) { state.host(it)?.machine ?: it } }
    // 展开的组；null 是还没动过，只展开第一组
    var opened by rememberSaveable { mutableStateOf<List<String>?>(null) }
    val open = opened ?: listOfNotNull(groups.firstOrNull()?.key)
    // 点过「显示更早的」的组
    var full by rememberSaveable { mutableStateOf(listOf<String>()) }
    val online = { hostId: String? -> state.host(hostId)?.online == true }
    val now = System.currentTimeMillis()
    val place =
        when {
            state.machines.size <= 1 ->
                state.hosts
                    .firstOrNull()
                    ?.name
                    .orEmpty()
            else -> state.host(state.activeFilter)?.name ?: stringResource(R.string.home_all_computers)
        }
    Scaffold(
        topBar = { AllSessionsTopBar(place, onBack) },
        containerColor = colors.page,
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize().testTag("all-sessions-list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        ) {
            groups.forEachIndexed { index, group ->
                val expanded = group.key in open
                val shown =
                    when {
                        !expanded -> emptyList()
                        group.key in full -> group.sessions
                        else -> group.sessions.take(ALL_GROUP_ROWS)
                    }
                val rest = if (expanded) group.sessions.size - shown.size else 0
                // 标题、会话行、「显示更早的」各是卡片的一段
                val parts = 1 + shown.size + (if (rest > 0) 1 else 0)
                val gap =
                    when {
                        index == 0 -> 0.dp
                        expanded || groups[index - 1].key in open -> 20.dp
                        else -> 8.dp
                    }
                item(key = "group:${group.key}") {
                    ProjectGroupHeader(
                        group,
                        modifier =
                            Modifier
                                .padding(top = gap)
                                .cardSegment(CardEdge.of(0, parts), colors.panel, colors.panelBorder),
                        note = notes[group.key]?.let { noteText(it, group, state) },
                        expanded = expanded,
                        onToggle = { opened = if (expanded) open - group.key else open + group.key },
                        onNewTask =
                            group.workspace?.takeIf { online(group.hostId) }?.let { workspace ->
                                { onNewTask(checkNotNull(group.hostId), workspace) }
                            },
                    )
                }
                if (expanded) {
                    itemsIndexed(shown, key = { _, it -> "session:${it.key}" }) { row, entry ->
                        SessionRow(
                            entry,
                            agent = rowAgentLabel(state, entry.hostId, entry.session.agent),
                            unread = entry.key in state.sections.unread,
                            draft = state.host(entry.hostId)?.drafts?.get(entry.session.sessionId),
                            online = online(entry.hostId),
                            now = now,
                            modifier = Modifier.cardSegment(CardEdge.of(1 + row, parts), colors.panel, colors.panelBorder),
                        ) { onOpenSession(entry.hostId, entry.session.sessionId) }
                    }
                    if (rest > 0) {
                        item(key = "earlier:${group.key}") {
                            Box(
                                Modifier
                                    .cardSegment(CardEdge.BOTTOM, colors.panel, colors.panelBorder)
                                    .fillMaxWidth()
                                    .cardRowDivider(true, colors.cardDivider)
                                    .heightIn(min = 44.dp)
                                    .clickable(role = Role.Button) { full = full + group.key }
                                    .padding(horizontal = 16.dp)
                                    .testTag("all-earlier:${group.key}"),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text(
                                    stringResource(R.string.all_sessions_earlier, rest),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.link,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 顶栏：返回、「所有会话」，下面一行「全部电脑，按项目」（只看一台时是那台的名字）；底下一条细线。 */
@Composable
private fun AllSessionsTopBar(
    place: String,
    onBack: () -> Unit,
) {
    val colors = DesignTheme.colors
    Column(Modifier.fillMaxWidth().background(colors.page).windowInsetsPadding(WindowInsets.statusBars)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(start = 4.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    painterResource(R.drawable.ic_dsh_chevron_left),
                    stringResource(R.string.action_back),
                    Modifier.size(20.dp),
                    tint = colors.text,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.home_all_sessions),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.text,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.all_sessions_subtitle, place),
                    style = MaterialTheme.typography.labelMedium.copy(lineHeight = 17.sp),
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        DesignDivider()
    }
}

/** 重名的项目组标题下面那一行：电脑名（或哪一次配对）、路径，只写分得清要用的。 */
@Composable
private fun noteText(
    note: ProjectNote,
    group: ProjectGroup,
    state: HomeState,
): String? {
    val host = state.host(group.hostId)
    val computer =
        when {
            host == null -> null
            note.pairing -> pairingName(host, state.hosts)
            note.computer -> host.name
            else -> null
        }
    val path = group.path?.takeIf { note.path }?.let(::displayDirectory)
    return listOfNotNull(computer, path).joinToString(" ").ifEmpty { null }
}

/**
 * 项目组标题：项目名（17 号 700），重名时下面写电脑名或路径（[note]，等宽 12），右边会话数和展开箭头；再右边「＋」。
 * 展开时是浅底（和下面白底的会话行分开），折叠时和卡片一样白。
 */
@Composable
private fun ProjectGroupHeader(
    group: ProjectGroup,
    note: String?,
    expanded: Boolean,
    onToggle: () -> Unit,
    onNewTask: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = DesignTheme.colors
    val name = group.name ?: stringResource(R.string.home_group_no_project)
    Row(
        modifier
            .fillMaxWidth()
            .background(if (expanded) colors.tint else colors.panel)
            .padding(end = 8.dp)
            .testTag("all-group:${group.key}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = 56.dp)
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(if (expanded) R.string.home_group_collapse else R.string.home_group_expand, name),
                    onClick = onToggle,
                ).padding(start = 16.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                note?.let {
                    Text(
                        it,
                        style = CodeTextStyles.command.copy(fontSize = 12.sp, lineHeight = 17.sp),
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("all-group-note:${group.key}"),
                    )
                }
            }
            Text(
                stringResource(R.string.all_sessions_count, group.sessions.size),
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary,
                maxLines = 1,
            )
            Icon(
                painterResource(R.drawable.ic_dsh_chevron_down),
                null,
                Modifier.size(14.dp).rotate(if (expanded) 180f else 0f),
                tint = colors.textSecondary,
            )
        }
        if (onNewTask != null) {
            PlusRing(
                stringResource(R.string.new_task_in_project_action, name),
                targeted = false,
                Modifier.offset(x = 5.dp).testTag("all-new-task:${group.key}"),
                onNewTask,
            )
        } else {
            Spacer(Modifier.width(PLUS_RING_SIZE))
        }
    }
}

/**
 * 所有会话的一行（白卡里）：上面一条卡内细线；会话名（没看过的 700）、时间；第二行正在做的前面一个风蓝小点、在等你的前面一个小风筝，
 * 然后是它在做什么或最后的结果，不是 DSH 的前面写 agent 名字（[rowAgentLabel]）。
 */
@Composable
private fun SessionRow(
    entry: HostSession,
    agent: String?,
    unread: Boolean,
    draft: String?,
    online: Boolean,
    now: Long,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
) {
    val colors = DesignTheme.colors
    val unreadLabel = stringResource(R.string.recent_unread)
    val session = entry.session
    val waiting = session.status == SessionStatus.WAITING || session.attention.isNotEmpty()
    val running = !waiting && online && session.status == SessionStatus.RUNNING
    Column(modifier.fillMaxWidth().cardRowDivider(true, colors.cardDivider).testTag("all:${entry.key}")) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onOpen)
                .semantics { if (unread) stateDescription = unreadLabel }
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    sessionTitleText(session.title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = if (unread) FontWeight.Bold else FontWeight.Medium),
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                val startedAt = session.activity?.startedAt
                if (running && startedAt != null) {
                    // 正在做的写已经跑了多久，和首页一样
                    ElapsedText(startedAt)
                } else {
                    Text(
                        relativeTime(if (waiting || running) session.updatedAt else resultTime(session), now),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary,
                        maxLines = 1,
                    )
                }
            }
            val text =
                when {
                    waiting -> agentSentence(agent, stringResource(R.string.home_waiting), colors.waitingText)
                    running -> activitySentence(agent, session.activity)
                    else -> resultText(recentLine(session, online, draft), agent, unread)
                }
            if (text != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    when {
                        waiting -> KiteMark(height = 12.dp)
                        running -> LiveDot(stringResource(R.string.home_section_running))
                    }
                    Text(text, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** 展开的组先列几条。 */
const val ALL_GROUP_ROWS = 4
