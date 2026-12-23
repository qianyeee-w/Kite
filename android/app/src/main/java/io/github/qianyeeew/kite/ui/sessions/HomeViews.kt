package io.github.qianyeeew.kite.ui.sessions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.AgentInfo
import io.github.qianyeeew.kite.data.api.Attention
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.common.CardEdge
import io.github.qianyeeew.kite.ui.common.ProjectChip
import io.github.qianyeeew.kite.ui.common.SectionHeader
import io.github.qianyeeew.kite.ui.common.cardRowDivider
import io.github.qianyeeew.kite.ui.common.cardSegment
import io.github.qianyeeew.kite.ui.common.pressScale
import io.github.qianyeeew.kite.ui.common.sessionTitleText

/*
 * 首页三段里的各种行（设计规格 docs/design/kite-concept/README.md「首页的排列」、画板 `Main`）。
 * 页面怎么排在 HomeScreen.kt 里。
 */

/**
 * 「等你」这一段：小标题，下面是一叠票据，只有最上面一张完整显示（[ticket]），后面还有时票据下面露出一条浅黄，
 * 再下面一行「下一件：…」（[next]）。
 */
@Composable
internal fun WaitingStack(
    total: Int,
    next: String?,
    modifier: Modifier = Modifier,
    ticket: @Composable () -> Unit,
) {
    Column(modifier.fillMaxWidth().testTag(HOME_WAITING_TAG)) {
        SectionHeader(stringResource(R.string.home_section_waiting), Modifier.padding(horizontal = 4.dp), count = total)
        Box(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            if (total > 1) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 18.dp)
                        .fillMaxWidth()
                        .height(30.dp)
                        .background(DesignTheme.colors.kiteStack, RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)),
                )
            }
            Box(Modifier.padding(bottom = if (total > 1) 10.dp else 0.dp)) { ticket() }
        }
        next?.let {
            Text(
                stringResource(R.string.home_ticket_next, it),
                style = MaterialTheme.typography.bodySmall,
                color = DesignTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp).testTag(HOME_NEXT_TAG),
            )
        }
    }
}

/** 票据的标题：会话名；子代理发起的事项没有会话，用事项本身的说明。 */
@Composable
internal fun waitingTitle(item: WaitingItem): String =
    when (item) {
        is WaitingItem.Session -> sessionTitleText(item.session.title)
        is WaitingItem.Orphan -> orphanTitle(item.attention)
    }

/** 子代理发起的事项没有会话名，标题用事项本身的说明。 */
@Composable
private fun orphanTitle(attention: Attention): String =
    attention.approval?.let { it.summary ?: it.reason.ifBlank { it.toolName } }
        ?: attention.question
            ?.questions
            ?.firstOrNull()
            ?.question
        ?: stringResource(R.string.home_waiting)

/** 票据第二行：「Claude Code，在 kite 里，2 分钟前」。不知道的部分不写。 */
@Composable
internal fun ticketMeta(
    agent: String?,
    project: String?,
    time: String,
): String = listOfNotNull(agent, project?.let { stringResource(R.string.home_ticket_in_project, it) }, time).joinToString("，")

/**
 * 会话属于哪个 agent 的名字（agent 做句子的主语：「DSH 运行中」）。会话没写时是电脑的默认 agent（列表里第一个）；
 * 旧插件不报 agent 列表时为 null，不写。
 */
internal fun agentNameOf(
    agents: List<AgentInfo>,
    agent: String?,
): String? = agents.firstOrNull { it.id == agent }?.name ?: agents.firstOrNull()?.name

/**
 * 一次配对的名字：同一台电脑上有几次配对（DSH 插件和 host，protocol.md 6.1「机器标识」）时，
 * 写成「书房台式机上的 Claude Code、Antigravity」才分得清是哪一次；还不知道它接了哪些 agent 时只写电脑名。
 */
@Composable
internal fun pairingName(
    host: HostSlice,
    hosts: List<HostSlice>,
): String =
    if (hosts.count { it.machine == host.machine } > 1 && host.agents.isNotEmpty()) {
        stringResource(R.string.session_place_on_host, host.name, host.agents.joinToString("、") { it.name })
    } else {
        host.name
    }

/**
 * 首页上会话的 agent 名字。同一种 agent 在两台以上电脑上都有、又没有筛选到一台时，写成「台式机上的 Claude Code」，
 * 才分得清是哪台电脑上的（[HomeState.sharedAgents]）。
 */
@Composable
internal fun agentLabel(
    state: HomeState,
    hostId: String,
    agent: String?,
): String? {
    val host = state.host(hostId) ?: return null
    val info = host.agents.firstOrNull { it.id == agent } ?: host.agents.firstOrNull() ?: return null
    return if (state.activeFilter == null && info.id in state.sharedAgents) {
        stringResource(R.string.session_place_on_host, host.name, info.name)
    } else {
        info.name
    }
}

/**
 * 会话列表的行（正在做、最近结果、所有会话）里写的 agent 名字：DSH 的不写，直接写它在做什么或结果，
 * 别的 agent 才写（[agentLabel]），免得每一行都以同一个名字开头。票据和会话页里仍写全名。
 */
@Composable
internal fun rowAgentLabel(
    state: HomeState,
    hostId: String,
    agent: String?,
): String? {
    val agents = state.host(hostId)?.agents.orEmpty()
    val id = (agents.firstOrNull { it.id == agent } ?: agents.firstOrNull())?.id
    return if (id == AgentInfo.DSH) null else agentLabel(state, hostId, agent)
}

/** agent 的名字用正文色 600，后面的话用 [color]。 */
@Composable
internal fun agentSentence(
    agent: String?,
    text: String,
    color: Color,
): AnnotatedString {
    val colors = DesignTheme.colors
    return buildAnnotatedString {
        if (agent != null) {
            withStyle(SpanStyle(color = colors.text, fontWeight = FontWeight.SemiBold)) { append(agent) }
            append(" ")
        }
        withStyle(SpanStyle(color = color)) { append(text) }
    }
}

/**
 * 「正在做」的一行：会话名和项目胶囊；下面是这一轮的尾巴（末端是呼吸的蓝点）、「DSH 在运行 go test ./relay/...」
 * 和右边已运行的时间（protocol.md 5.1 activity，落地方案 P3）。旧电脑端没有 activity：只画蓝点，写「DSH 运行中」。
 */
@Composable
internal fun RunningRow(
    entry: HostSession,
    project: String?,
    agent: String?,
    first: Boolean,
    onOpen: () -> Unit,
) {
    val colors = DesignTheme.colors
    val session = entry.session
    Column(Modifier.fillMaxWidth().cardRowDivider(!first, colors.cardDivider).testTag("running:${entry.key}")) {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(start = 16.dp, end = 16.dp, top = 15.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    sessionTitleText(session.title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                project?.let { ProjectChip(it, Modifier.widthIn(max = 160.dp)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActivityTail(session.activity, if (session.activity == null) Modifier.padding(start = 2.dp) else Modifier)
                Text(
                    activitySentence(agent, session.activity),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).testTag("running-step:${entry.key}"),
                )
                session.activity?.startedAt?.let { ElapsedText(it, Modifier.testTag("running-elapsed:${entry.key}")) }
            }
        }
    }
}

/** 「最近结果」小标题和右边的「按项目」「按时间」。 */
@Composable
internal fun RecentHeader(
    grouping: HomeGrouping,
    count: Int,
    onGrouping: (HomeGrouping) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DesignTheme.colors
    Row(modifier.fillMaxWidth().padding(start = 4.dp, end = 2.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        SectionHeader(stringResource(R.string.home_section_recent), Modifier.weight(1f), count = count)
        val label = stringResource(R.string.home_grouping)
        Row(
            Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(colors.fill)
                .padding(2.dp)
                .semantics { contentDescription = label }
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            HomeGrouping.entries.forEach { option ->
                val selected = option == grouping
                Box(
                    Modifier
                        .height(32.dp)
                        .let { if (selected) it.shadow(1.dp, RoundedCornerShape(16.dp)) else it }
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (selected) colors.panel else Color.Transparent)
                        .selectable(selected = selected, role = Role.Tab) { onGrouping(option) }
                        .padding(horizontal = 12.dp)
                        .testTag("home-group:${option.name}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(
                            when (option) {
                                HomeGrouping.PROJECT -> R.string.home_group_by_project
                                HomeGrouping.TIME -> R.string.home_group_by_time
                            },
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) colors.text else colors.textSecondary,
                    )
                }
            }
        }
    }
}

/**
 * 最近结果里一个项目组的标题，也是这一组白卡的顶上一条（换底色）：项目名（15 号 700），后面「今天 N 个结果」，
 * 最右边「＋」（[onNewTask] 为 null 时没有）。项目名放得下就写全；「＋」贴着右边，各组在同一条竖线上。
 * [hostName] 只在几台电脑上有同名的项目时才有（[sharedProjectNames]）：代替「今天 N 个结果」，太长时截断它，不挤项目名。
 */
@Composable
internal fun RecentGroupHeader(
    group: RecentGroup,
    hostName: String?,
    targeted: Boolean,
    onNewTask: (() -> Unit)?,
) {
    val colors = DesignTheme.colors
    val name = group.name ?: stringResource(R.string.home_group_no_project)
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.tint)
            .heightIn(min = 48.dp)
            .padding(start = 16.dp, end = 12.dp)
            .testTag("group:${group.key}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).testTag("group-name:${group.key}"),
            )
            val note = hostName ?: group.today.takeIf { it > 0 }?.let { stringResource(R.string.home_group_today_count, it) }
            note?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = GROUP_NOTE_MAX).testTag("group-note:${group.key}"),
                )
            }
        }
        if (onNewTask != null) {
            PlusRing(
                stringResource(R.string.new_task_in_project_action, name),
                targeted,
                Modifier.offset(x = 5.dp).testTag("group-new-task:${group.key}"),
                onNewTask,
            )
        }
    }
}

/** 项目组标题里项目名后面那句最宽多少：电脑名再长也不挤项目名。 */
private val GROUP_NOTE_MAX = 120.dp

/** 「＋」占的宽高；没有「＋」的组标题按它留空，右边的字才对得齐。 */
internal val PLUS_RING_SIZE = 44.dp

/** 项目组标题右边的「＋」：44 的点击区，里面一个 30 的细圈，按下时圈缩小。[targeted]：新任务要放进这个项目，圈里垫一层浅填充。 */
@Composable
internal fun PlusRing(
    label: String,
    targeted: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = DesignTheme.colors
    val source = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(PLUS_RING_SIZE)
            .clip(CircleShape)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .pressScale(source)
                .size(30.dp)
                .background(if (targeted) colors.fill else Color.Transparent, CircleShape)
                .border(1.5.dp, colors.spinnerTrack, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_dsh_plus), null, Modifier.size(14.dp), tint = colors.text)
        }
    }
}

/**
 * 最近结果的一行：会话名（没看过的 700，看过的 500）、右边结果出来的时间；按时间排时会话名后面跟项目胶囊（[project]）。
 * 第二行是 agent 加最后的结果（[recentLine]）：没看过的用正文色，失败用朱红字写原因，有草稿时写草稿。
 */
@Composable
internal fun ResultRow(
    entry: HostSession,
    agent: String?,
    project: String?,
    unread: Boolean,
    draft: String?,
    online: Boolean,
    time: String,
    modifier: Modifier = Modifier,
    first: Boolean = false,
    onOpen: () -> Unit,
) {
    val colors = DesignTheme.colors
    val unreadLabel = stringResource(R.string.recent_unread)
    val session = entry.session
    Column(modifier.fillMaxWidth().cardRowDivider(!first, colors.cardDivider).testTag("recent:${entry.key}")) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onOpen)
                .semantics { if (unread) stateDescription = unreadLabel }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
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
                project?.let { ProjectChip(it, Modifier.widthIn(max = 120.dp)) }
                Text(time, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary, maxLines = 1)
            }
            resultText(recentLine(session, online, draft), agent, unread)?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("recent-line:${entry.key}"),
                )
            }
        }
    }
}

/** 第二行的文字。草稿是用户自己的事，不加 agent 的名字；没有结果时不写这一行。 */
@Composable
internal fun resultText(
    line: RecentLine,
    agent: String?,
    unread: Boolean,
): AnnotatedString? {
    val colors = DesignTheme.colors
    val plain = if (unread) colors.text else colors.textSecondary
    return when (line) {
        is RecentLine.Draft -> AnnotatedString(stringResource(R.string.recent_draft, line.text), SpanStyle(color = colors.text))
        is RecentLine.Reply -> agentSentence(agent, line.text, plain)
        is RecentLine.Status -> agentSentence(agent, stringResource(line.text), plain)
        is RecentLine.Failed ->
            agentSentence(
                agent,
                line.reason?.let { stringResource(R.string.turn_failed_reason, it) } ?: stringResource(R.string.turn_failed),
                colors.danger,
            )
        RecentLine.None -> null
    }
}

/** 「还有 N 个结果」：进所有会话。 */
@Composable
internal fun MoreResults(
    count: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .fillMaxWidth()
            .cardRowDivider(true, DesignTheme.colors.cardDivider)
            .heightIn(min = 44.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            stringResource(R.string.home_group_more, count),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = DesignTheme.colors.link,
        )
    }
}

/** 首页最底下的「所有会话」：52 高的一张小白卡，右边一个小箭头。 */
@Composable
internal fun AllSessionsEntry(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = DesignTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .cardSegment(CardEdge.SINGLE, colors.panel, colors.panelBorder, radius = 16.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp)
            .testTag(HOME_ALL_SESSIONS_TAG),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.home_all_sessions),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.text,
            modifier = Modifier.weight(1f),
        )
        Icon(painterResource(R.drawable.ic_dsh_chevron_right), null, Modifier.size(16.dp), tint = colors.textSecondary)
    }
}

/** 所有会话里正在做的会话前面的风蓝小点（不呼吸：这里是历史列表，不抢眼）。 */
@Composable
internal fun LiveDot(description: String) {
    Box(
        Modifier
            .size(7.dp)
            .background(DesignTheme.colors.run, CircleShape)
            .clearAndSetSemantics { contentDescription = description },
    )
}

/** 「等你」这一段、「下一件」、首页底部的「所有会话」（界面测试用） */
const val HOME_WAITING_TAG = "home-waiting"
const val HOME_NEXT_TAG = "home-next"
const val HOME_ALL_SESSIONS_TAG = "home-all-sessions"
