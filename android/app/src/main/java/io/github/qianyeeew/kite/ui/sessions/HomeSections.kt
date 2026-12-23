package io.github.qianyeeew.kite.ui.sessions

import androidx.annotation.StringRes
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.AgentInfo
import io.github.qianyeeew.kite.data.api.Attention
import io.github.qianyeeew.kite.data.api.SessionStatus
import io.github.qianyeeew.kite.data.api.SessionSummary
import io.github.qianyeeew.kite.data.api.TurnResult
import io.github.qianyeeew.kite.data.api.Workspace
import io.github.qianyeeew.kite.ui.chat.fileName
import java.time.Instant
import java.time.ZoneId

/**
 * 一台电脑上的一个会话。首页把所有电脑的会话合在一起排，会话 id 只在一台电脑上唯一，所以总是带着电脑的 id；
 * 点进去、处理事项都用它自己那台电脑的连接。时间已经换成手机的时钟（见 [toPhoneTime]），不同电脑的会话可以直接比。
 */
data class HostSession(
    val hostId: String,
    val session: SessionSummary,
) {
    val key: String get() = sessionKey(hostId, session.sessionId)
}

/** 合并后会话的标识：电脑 id 加会话 id。 */
fun sessionKey(
    hostId: String,
    sessionId: String,
): String = "$hostId/$sessionId"

/** 一台电脑上不属于任何会话的事项（子代理发起的）。 */
data class HostAttention(
    val hostId: String,
    val attention: Attention,
)

/** 「等你」的一张票据（设计规格 docs/design/kite-concept/README.md「首页的排列」）。 */
sealed interface WaitingItem {
    val key: String
    val hostId: String

    /** 从什么时候开始等。等得最久的排在最上面。 */
    val since: Long

    /** 停在审批或提问上的会话。[attention] 是它最早的事项；事项还没到时为 null，票据上只写「等你处理」。 */
    data class Session(
        val entry: HostSession,
        val attention: Attention?,
    ) : WaitingItem {
        val session: SessionSummary get() = entry.session
        override val hostId: String get() = entry.hostId
        override val key: String get() = "waiting:${entry.key}"
        override val since: Long get() = attention?.createdAt ?: session.updatedAt
    }

    /** 不属于任何会话的事项（子代理发起的），标题用事项本身的说明。 */
    data class Orphan(
        override val hostId: String,
        val attention: Attention,
    ) : WaitingItem {
        override val key: String get() = "orphan:$hostId/${attention.attentionId}"
        override val since: Long get() = attention.createdAt
    }
}

/** 票据对应的事项（会话在等、事项还没到时为 null）。 */
val WaitingItem.attention: Attention?
    get() =
        when (this) {
            is WaitingItem.Session -> attention
            is WaitingItem.Orphan -> attention
        }

/** 首页的三段：等你、正在做、最近结果。同一个会话只在一段里出现。 */
data class HomeSections(
    /** 等得最久的在最上面。 */
    val waiting: List<WaitingItem>,
    /** 按开始时间，新开始的在上（不按最近有动静排，免得每跑一步列表就跳一次）。 */
    val running: List<HostSession>,
    /** 按结果出来的时间，新的在上。没看过的、失败的都不挪到前面。 */
    val recent: List<HostSession>,
    /** 没看过结果的会话（[HostSession.key]）：标题加粗，最后的结果用主文字色。 */
    val unread: Set<String> = emptySet(),
)

/** 会话属于哪个项目（分组用）。没有工作目录的会话不属于任何项目。只在一台电脑上唯一。 */
fun projectKey(session: SessionSummary): String? = session.workspaceId ?: session.cwd?.takeIf { it.isNotBlank() }?.let { "cwd:$it" }

/** 会话的项目名：已登记项目的名字，否则是工作目录的最后一段。 */
fun projectNameOf(
    session: SessionSummary,
    workspaces: Map<String, Workspace>,
): String? =
    session.workspaceId?.let { workspaces[it]?.title?.takeIf(String::isNotBlank) }
        ?: session.cwd?.takeIf { it.isNotBlank() }?.let(::fileName)

/** 结果出来的时间：最近一轮结束的时间，插件没给时用更新时间。 */
fun resultTime(session: SessionSummary): Long = session.lastTurn?.endedAt ?: session.updatedAt

/**
 * 分段（设计规格「首页的排列」），所有电脑合在一起排：
 * - 等你：停在审批或提问上的会话，加上不属于任何会话的事项，等得最久的在最上面。
 * - 正在做：运行中的会话，按这一轮的开始时间新的在上（[runningStart]）。
 *   没连上的电脑（[offline]）上的会话不知道现在怎么样，放进最近结果，写「结果待确认」（见 [recentLine]）。
 * - 最近结果：其余的会话，按结果出来的时间新的在上。
 *
 * [unread]、[runningSince] 都按 [HostSession.key] 记。[attentionOf] 给出一个会话最早的待处理事项（见 `pendingAttention`）。
 */
fun homeSections(
    sessions: Collection<HostSession>,
    otherAttention: Collection<HostAttention>,
    offline: Set<String> = emptySet(),
    unread: Set<String> = emptySet(),
    runningSince: Map<String, Long> = emptyMap(),
    attentionOf: (HostSession) -> Attention?,
): HomeSections {
    val waitingSessions = sessions.filter { it.session.status == SessionStatus.WAITING || it.session.attention.isNotEmpty() }
    val waitingKeys = waitingSessions.mapTo(HashSet()) { it.key }
    val running =
        sessions
            .filter { it.session.status == SessionStatus.RUNNING && it.key !in waitingKeys && it.hostId !in offline }
            .sortedWith(compareByDescending<HostSession> { runningStart(it, runningSince) }.thenBy { it.key })
    val activeKeys = waitingKeys + running.map { it.key }
    val recent =
        sessions
            .filter { it.key !in activeKeys }
            .sortedWith(compareByDescending<HostSession> { resultTime(it.session) }.thenBy { it.key })
    val waiting =
        (
            waitingSessions.map { WaitingItem.Session(it, attentionOf(it)) } +
                otherAttention.map { WaitingItem.Orphan(it.hostId, it.attention) }
        ).sortedWith(compareBy<WaitingItem> { it.since }.thenBy { it.key })
    val recentKeys = recent.mapTo(HashSet()) { it.key }
    return HomeSections(waiting, running, recent, unread.filterTo(HashSet()) { it in recentKeys })
}

/**
 * 正在做的会话这一轮从什么时候开始（排序用）：会话摘要的 activity 带着开始时间（protocol.md 5.1）时用它，
 * 否则用 [runningSince]，再没有就用更新时间。
 */
fun runningStart(
    entry: HostSession,
    runningSince: Map<String, Long>,
): Long = entry.session.activity?.startedAt ?: runningSince[entry.key] ?: entry.session.updatedAt

/**
 * 正在做的会话从什么时候开始（排序用，会话摘要里没有 activity 时）：用手机第一次看到它在运行时的 `updatedAt` 代替，
 * 之后不再变，免得列表每跑一步就跳一次；不再运行的会话去掉，下次再运行时重新记。按 [HostSession.key] 记。
 */
class RunningSince {
    private var known: Map<String, Long> = emptyMap()

    @Synchronized
    fun update(sessions: Collection<HostSession>): Map<String, Long> {
        val next = HashMap<String, Long>()
        for (entry in sessions) {
            if (entry.session.status == SessionStatus.RUNNING) next[entry.key] = known[entry.key] ?: entry.session.updatedAt
        }
        known = next
        return next
    }
}

/** 最近结果怎么排（首页上「按项目」「按时间」，记在本地设置里，下次打开沿用）。 */
enum class HomeGrouping {
    /** 按项目（默认）：每个项目一组，有新结果的组排到最前。 */
    PROJECT,

    /** 按时间：不分组。 */
    TIME,
    ;

    companion object {
        /** 旧版本存的「按日期」当成按时间，「按状态」和不认识的当成按项目。 */
        fun of(name: String?): HomeGrouping =
            when (name) {
                TIME.name, "DATE" -> TIME
                else -> PROJECT
            }
    }
}

/** 最近结果的一组（按时间时只有一组）。 */
data class RecentGroup(
    val key: String,
    /** 项目在哪台电脑上。「没放进项目」那一组（可能有几台电脑的会话）和按时间时为 null。 */
    val hostId: String?,
    /** 项目名。「没放进项目」那一组和按时间时为 null。 */
    val name: String?,
    /** 组标题右边的「＋」在这个项目里开新任务；没有登记的项目（只有工作目录）不能开，为 null。 */
    val workspace: Workspace?,
    /** 这一组的全部结果，新的在上。首页上只显示前几条。 */
    val sessions: List<HostSession>,
    /** 今天出的结果数（组标题上的「今天 N 个结果」）。 */
    val today: Int,
) {
    val noProject: Boolean get() = key == NO_PROJECT_GROUP
}

/**
 * 把最近结果分组：
 * - 按项目：每台电脑上的每个项目一组（两台电脑上同名的项目是两组）。哪个项目有新结果，哪组排到最前
 *   （按组里最新的结果排，所以新结果出现时只有它所在的组挪上来，其他组的顺序不变）；组内沿用 [recent] 的顺序。
 *   不在任何项目里的会话（不分电脑）放在最后一组「没放进项目」。
 * - 按时间：一组，沿用 [recent] 的顺序。
 * [workspaces] 按电脑给出各自登记的项目。「今天」按 [now]（手机的时钟）所在的那一天算。空的组不出现。
 */
fun recentGroups(
    recent: List<HostSession>,
    grouping: HomeGrouping,
    workspaces: Map<String, List<Workspace>>,
    now: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): List<RecentGroup> {
    if (recent.isEmpty()) return emptyList()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val countToday = { list: List<HostSession> ->
        list.count { Instant.ofEpochMilli(resultTime(it.session)).atZone(zone).toLocalDate() == today }
    }
    if (grouping == HomeGrouping.TIME) return listOf(RecentGroup(TIME_GROUP, null, null, null, recent, countToday(recent)))
    val known = workspaces.mapValues { (_, list) -> list.associateBy { it.workspaceId } }
    val (named, none) = recent.groupBy { groupKey(it) }.entries.partition { it.key != null }
    return named
        .sortedWith(
            compareByDescending<Map.Entry<String?, List<HostSession>>> { (_, list) -> list.maxOf { resultTime(it.session) } }
                .thenBy { it.key },
        ).map { (key, list) ->
            val first = list.first()
            val projects = known[first.hostId].orEmpty()
            RecentGroup(
                key = "project:$key",
                hostId = first.hostId,
                name = projectNameOf(first.session, projects) ?: key,
                workspace = first.session.workspaceId?.let(projects::get),
                sessions = list,
                today = countToday(list),
            )
        } + none.map { (_, list) -> RecentGroup(NO_PROJECT_GROUP, null, null, null, list, countToday(list)) }
}

/**
 * 在两台以上电脑上都有的项目名：只有这些组的标题要写电脑名，其他的项目名自己就分得清。
 * [machineOf] 把一次配对换成它所在的电脑：同一台电脑上的 DSH 插件和 host 算一台。
 */
fun sharedProjectNames(
    groups: List<RecentGroup>,
    machineOf: (hostId: String) -> String,
): Set<String> =
    groups
        .mapNotNull { group -> group.name?.let { name -> group.hostId?.let { name to machineOf(it) } } }
        .distinct()
        .groupingBy { (name, _) -> name }
        .eachCount()
        .filterValues { it > 1 }
        .keys

/** 项目组的标识：电脑加项目；不在项目里时为 null。 */
private fun groupKey(entry: HostSession): String? = projectKey(entry.session)?.let { "${entry.hostId}/$it" }

/** 首页每个项目组最多几条，再多写「还有 N 个结果」进所有会话。 */
const val HOME_GROUP_ROWS = 2

/** 按时间时首页最多几条。 */
const val HOME_TIME_ROWS = 6

/** 首页上一组显示几条：按项目 [HOME_GROUP_ROWS] 条，按时间 [HOME_TIME_ROWS] 条。 */
fun homeRowLimit(grouping: HomeGrouping): Int = if (grouping == HomeGrouping.TIME) HOME_TIME_ROWS else HOME_GROUP_ROWS

private const val NO_PROJECT_GROUP = "project:none"
private const val TIME_GROUP = "time"

/** 所有会话里的一个项目组。 */
data class ProjectGroup(
    val key: String,
    /** 项目在哪台电脑上；「没放进项目」那一组为 null。 */
    val hostId: String?,
    /** 项目名；「没放进项目」那一组为 null。 */
    val name: String?,
    val workspace: Workspace?,
    /** 项目的路径（同一台电脑上有同名的项目时写在组标题下面，见 [projectNotes]）。 */
    val path: String?,
    /** 最近有动静的在上。 */
    val sessions: List<HostSession>,
)

/** 所有会话里重名的项目组标题下面要写什么才分得清。 */
data class ProjectNote(
    /** 别的电脑上也有同名的项目：写电脑名。 */
    val computer: Boolean,
    /** 同一台电脑的另一次配对（DSH 插件和 host）上有同名、同路径的项目：写是哪一次配对。 */
    val pairing: Boolean,
    /** 同一台电脑上有同名、不同路径的项目：写路径。 */
    val path: Boolean,
)

/** 哪些组重名、各要写什么（键是组的 key）；不重名的组不在里面，标题只写项目名。[machineOf] 同 [sharedProjectNames]。 */
fun projectNotes(
    groups: List<ProjectGroup>,
    machineOf: (hostId: String) -> String,
): Map<String, ProjectNote> =
    groups
        .filter { it.name != null && it.hostId != null }
        .groupBy { it.name }
        .values
        .filter { it.size > 1 }
        .flatten()
        .let { named ->
            named.associate { group ->
                val machine = machineOf(checkNotNull(group.hostId))
                val (here, elsewhere) =
                    named
                        .filter { it.name == group.name && it.key != group.key }
                        .partition { machineOf(checkNotNull(it.hostId)) == machine }
                group.key to
                    ProjectNote(
                        computer = elsewhere.isNotEmpty(),
                        pairing = here.any { it.path == group.path },
                        path = here.any { it.path != group.path },
                    )
            }
        }

/**
 * 所有会话按项目分组（设计规格「所有会话」）：每台电脑上的每个项目一组，最近有动静的项目排在前面，组内按更新时间新的在上；
 * 不在任何项目里的会话（不分电脑）归到最后一组「没放进项目」。正在做、等你的会话也在里面。
 */
fun allSessionGroups(
    sessions: Collection<HostSession>,
    workspaces: Map<String, List<Workspace>>,
): List<ProjectGroup> {
    val known = workspaces.mapValues { (_, list) -> list.associateBy { it.workspaceId } }
    val sorted = sessions.sortedWith(compareByDescending<HostSession> { it.session.updatedAt }.thenBy { it.key })
    val (named, none) = sorted.groupBy { groupKey(it) }.entries.partition { it.key != null }
    // groupBy 保留第一次出现的顺序：组的顺序就是组里最新的会话的顺序
    return named.map { (key, list) ->
        val first = list.first()
        val projects = known[first.hostId].orEmpty()
        val workspace = first.session.workspaceId?.let(projects::get)
        ProjectGroup(
            key = "project:$key",
            hostId = first.hostId,
            name = projectNameOf(first.session, projects) ?: key,
            workspace = workspace,
            path = workspace?.path ?: first.session.cwd,
            sessions = list,
        )
    } + none.map { (_, list) -> ProjectGroup(NO_PROJECT_GROUP, null, null, null, null, list) }
}

/** 同一种 agent（按 id）出现在两台以上电脑上：这些 agent 的名字后面要写电脑名，才分得清。 */
fun sharedAgents(agents: Map<String, List<AgentInfo>>): Set<String> =
    agents.values
        .flatMap { list -> list.map { it.id }.distinct() }
        .groupingBy { it }
        .eachCount()
        .filterValues { it > 1 }
        .keys

/**
 * 新任务开在哪次配对上：点过项目组的「＋」就是那个项目的（[chosen]）。筛选到一台电脑时（[filter] 是电脑的 key，
 * 见 [io.github.qianyeeew.kite.ui.hosts.machineKeys]）只在这台电脑的几次配对里选；否则在全部里选。
 * 先选上次开任务的那次（[last]），它不在线时换成第一个在线的；都没有时是第一个。
 */
fun taskHost(
    hostIds: List<String>,
    online: Set<String>,
    chosen: String?,
    filter: String?,
    last: String?,
    machines: Map<String, String> = emptyMap(),
): String? {
    chosen?.takeIf { it in hostIds }?.let { return it }
    val machineOf = { id: String -> machines[id] ?: id }
    val candidates = filter?.let { key -> hostIds.filter { machineOf(it) == key } }?.takeIf { it.isNotEmpty() } ?: hostIds
    return last?.takeIf { it in candidates && it in online }
        ?: candidates.firstOrNull { it in online }
        ?: last?.takeIf { it in candidates }
        ?: candidates.firstOrNull()
}

/** 最近列表每行第二行左边：这个会话最后的结果（设计规格 7.1 的表）。 */
sealed interface RecentLine {
    /** 正常结束：DSH 最后一句话的开头。 */
    data class Reply(
        val text: String,
    ) : RecentLine

    /** 一句状态：已停止、已中断、结果待确认，或者正常结束但没有回复文字时的「本轮结束」。 */
    data class Status(
        @param:StringRes val text: Int,
    ) : RecentLine

    /** 红色「失败」，后面跟原因（拿得到时）。 */
    data class Failed(
        val reason: String?,
    ) : RecentLine

    /** 有没发出去的草稿（落地方案 B3）：主文字色「草稿」，后面跟草稿开头。 */
    data class Draft(
        val text: String,
    ) : RecentLine

    /** 没有轮次数据（旧插件、还没运行过）：只显示项目名。 */
    data object None : RecentLine
}

/**
 * 最近列表一行的第二行。有草稿时先显示草稿（这是用户自己还没做完的事）。没连上电脑而会话断线前还在运行，
 * 是「结果待确认」（落地方案 B1：由 App 判断，重新连上、拿到新状态之后就换成真实结果）。
 */
fun recentLine(
    session: SessionSummary,
    online: Boolean,
    draft: String? = null,
): RecentLine {
    draft
        ?.replace(WHITESPACE, " ")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.let { return RecentLine.Draft(it) }
    if (!online && session.status == SessionStatus.RUNNING) return RecentLine.Status(R.string.turn_unconfirmed)
    val reply =
        session.lastReply
            ?.replace(WHITESPACE, " ")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    return when (session.lastTurn?.result) {
        TurnResult.FAILED ->
            RecentLine.Failed(
                session.lastTurn.error
                    ?.replace(WHITESPACE, " ")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() },
            )
        TurnResult.STOPPED -> RecentLine.Status(R.string.turn_stopped)
        TurnResult.INTERRUPTED -> RecentLine.Status(R.string.turn_interrupted)
        null -> reply?.let { RecentLine.Reply(it) } ?: RecentLine.None
        TurnResult.COMPLETED, TurnResult.OTHER, TurnResult.UNKNOWN ->
            reply?.let { RecentLine.Reply(it) }
                ?: RecentLine.Status(R.string.turn_ended)
    }
}

private val WHITESPACE = Regex("\\s+")
