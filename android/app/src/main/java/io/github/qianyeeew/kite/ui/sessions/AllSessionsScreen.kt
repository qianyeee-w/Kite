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
import androidx.compose.foundation.lazy.items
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
import io.github.qianyeeew.kite.ui.common.DesignDivider
import io.github.qianyeeew.kite.ui.common.KiteMark
import io.github.qianyeeew.kite.ui.common.SectionBand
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
 * 归到最后一组「没放进项目」。两台电脑上的项目即使同名也分开。组标题是项目名，下面一行是电脑和路径，右边是会话数和「＋」（在这个项目里开新任务），点标题折叠或展开；
 * 一开始只展开第一组。展开的组先列最近 [ALL_GROUP_ROWS] 条，「显示更早的 N 个会话」列出其余的。
 * 展开的组和下面的组之间隔一条色带，折叠的组之间是细线。正在做的会话前面有一个风蓝的小点，在等你的是小风筝。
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
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp),
        ) {
            groups.forEachIndexed { index, group ->
                val expanded = group.key in open
                if (index > 0) {
                    item(key = "sep:${group.key}") {
                        if (expanded || groups[index - 1].key in open) SectionBand(spacing = 12.dp, bleed = 20.dp) else DesignDivider()
                    }
                }
                item(key = "group:${group.key}") {
                    ProjectGroupHeader(
                        group,
                        // 「没放进项目」可能跨几台电脑：都写上
                        hostNames = group.hosts.mapNotNull { state.host(it)?.name },
                        expanded = expanded,
                        onToggle = { opened = if (expanded) open - group.key else open + group.key },
                        onNewTask =
                            group.workspace?.takeIf { online(group.hostId) }?.let { workspace ->
                                { onNewTask(checkNotNull(group.hostId), workspace) }
                            },
                    )
                }
                if (expanded) {
                    val shown = if (group.key in full) group.sessions else group.sessions.take(ALL_GROUP_ROWS)
                    items(shown, key = { "session:${it.key}" }) { entry ->
                        SessionRow(
                            entry,
                            agent = agentLabel(state, entry.hostId, entry.session.agent),
                            unread = entry.key in state.sections.unread,
                            draft = state.host(entry.hostId)?.drafts?.get(entry.session.sessionId),
                            online = online(entry.hostId),
                            now = now,
                        ) { onOpenSession(entry.hostId, entry.session.sessionId) }
                    }
                    val rest = group.sessions.size - shown.size
                    if (rest > 0) {
                        item(key = "earlier:${group.key}") {
                            Column {
                                DesignDivider()
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 44.dp)
                                        .clickable(role = Role.Button) { full = full + group.key }
                                        .padding(horizontal = 2.dp)
                                        .testTag("all-earlier:${group.key}"),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    Text(
                                        stringResource(R.string.all_sessions_earlier, rest),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.text,
                                    )
                                }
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

/** 项目组标题：项目名（17 号 700），下面电脑和路径（等宽 12），右边会话数和展开箭头；再右边「＋」。 */
@Composable
private fun ProjectGroupHeader(
    group: ProjectGroup,
    hostNames: List<String>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onNewTask: (() -> Unit)?,
) {
    val colors = DesignTheme.colors
    val name = group.name ?: stringResource(R.string.home_group_no_project)
    val where = listOfNotNull(hostNames.joinToString("、"), group.path?.let(::displayDirectory)).joinToString(" ")
    Row(Modifier.fillMaxWidth().testTag("all-group:${group.key}"), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = 64.dp)
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(if (expanded) R.string.home_group_collapse else R.string.home_group_expand, name),
                    onClick = onToggle,
                ).padding(horizontal = 2.dp, vertical = 8.dp),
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
                Text(
                    where,
                    style = CodeTextStyles.command.copy(fontSize = 12.sp, lineHeight = 17.sp),
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
            Spacer(Modifier.width(39.dp))
        }
    }
}

/**
 * 所有会话的一行：上面一条细线；会话名（没看过的 700）、时间；第二行正在做的前面一个风蓝小点、在等你的前面一个小风筝，
 * 然后是 agent 加它在做什么或最后的结果。
 */
@Composable
private fun SessionRow(
    entry: HostSession,
    agent: String?,
    unread: Boolean,
    draft: String?,
    online: Boolean,
    now: Long,
    onOpen: () -> Unit,
) {
    val colors = DesignTheme.colors
    val unreadLabel = stringResource(R.string.recent_unread)
    val session = entry.session
    val waiting = session.status == SessionStatus.WAITING || session.attention.isNotEmpty()
    val running = !waiting && online && session.status == SessionStatus.RUNNING
    Column(Modifier.fillMaxWidth().testTag("all:${entry.key}")) {
        DesignDivider()
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onOpen)
                .semantics { if (unread) stateDescription = unreadLabel }
                .padding(horizontal = 2.dp, vertical = 11.dp),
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
