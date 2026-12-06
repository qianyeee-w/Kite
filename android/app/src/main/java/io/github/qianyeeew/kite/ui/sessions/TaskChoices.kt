package io.github.qianyeeew.kite.ui.sessions

import io.github.qianyeeew.kite.data.api.AgentInfo
import io.github.qianyeeew.kite.data.api.Workspace
import io.github.qianyeeew.kite.ui.hosts.groupByMachine

/*
 * 新任务输入框里的选择（设计规格 docs/design/kite-concept/README.md 第 9、10 条，画板 `NewTask`、`NewTaskMore`）：
 * 放进哪台电脑上的哪个项目、交给哪个 agent。几台电脑合在一起选，选了另一台电脑上的项目或 agent，新任务就开在那台电脑上。
 */

/** 新任务放进哪台电脑上的哪个项目；[workspace] 为 null 是那台电脑上的「不放进项目」。 */
data class TaskProject(
    val hostId: String,
    val workspace: Workspace?,
) {
    /** 界面测试和列表用的标识。 */
    val key: String get() = "$hostId/${workspace?.workspaceId ?: NO_PROJECT_KEY}"

    fun pick(): ProjectPick = workspace?.let { ProjectPick.Existing(it) } ?: ProjectPick.None
}

/** 新任务那台电脑（[hostId]）上显示的项目（用户选的或默认的）。 */
fun taskProject(
    hostId: String?,
    pick: ProjectPick,
): TaskProject? = hostId?.let { TaskProject(it, (pick as? ProjectPick.Existing)?.workspace) }

/**
 * 输入框最上面那一排的候选：最近用过的项目，按项目里最近有动静的会话排（会话摘要里没有开始时间，用更新时间，
 * 已经换成手机的时钟）。只算连上的电脑上登记过的项目：没连上的电脑开不了任务。
 * 不够 [count] 个时，用新任务那台电脑（[taskHost]）上登记的其他项目补上。
 */
fun recentProjects(
    hosts: List<HostSlice>,
    taskHost: String?,
    count: Int = RECENT_PROJECTS,
): List<TaskProject> {
    val online = hosts.filter { it.online }
    val used =
        online
            .flatMap { host ->
                val known = host.workspaces.associateBy { it.workspaceId }
                host.sessions.mapNotNull { session ->
                    session.workspaceId?.let(known::get)?.let { TaskProject(host.hostId, it) to session.updatedAt }
                }
            }.groupBy({ it.first }, { it.second })
            .entries
            .sortedWith(compareByDescending<Map.Entry<TaskProject, List<Long>>> { it.value.max() }.thenBy { it.key.key })
            .map { it.key }
    val fill =
        online
            .firstOrNull { it.hostId == taskHost }
            ?.let { host -> host.workspaces.map { TaskProject(host.hostId, it) } }
            .orEmpty()
    return (used + fill).distinct().take(count)
}

/** 那一排实际显示的项目：选中的不在最近的几个里时（从「更多」里选的），排到最前面。 */
fun projectChips(
    recent: List<TaskProject>,
    selected: TaskProject?,
    count: Int = RECENT_PROJECTS,
): List<TaskProject> {
    val top = recent.take(count)
    return if (selected == null || selected in top) top else (listOf(selected) + recent).distinct().take(count)
}

/** 「交给 …」展开后的一组：一台电脑和它接的 agent。没连上的电脑整组变灰，不能选。 */
data class AgentGroup(
    val hostId: String,
    val name: String,
    val online: Boolean,
    val agents: List<AgentInfo>,
    /** 和上一组是同一台电脑（DSH 插件和 host，protocol.md 6.1「机器标识」）：不再写一遍电脑名。 */
    val sameMachine: Boolean = false,
)

/**
 * 按电脑分组的 agent，按配对的顺序；同一台电脑上的几次配对排在一起。
 * 还没连上过（不知道接了哪些 agent）的不出现。
 */
fun agentGroups(hosts: List<HostSlice>): List<AgentGroup> =
    groupByMachine(hosts.filter { it.agents.isNotEmpty() }) { it.machine }.flatMap { machine ->
        machine.members.mapIndexed { index, host -> AgentGroup(host.hostId, host.name, host.online, host.agents, sameMachine = index > 0) }
    }

/** 「放进哪个项目」里的一组：一台连上的电脑和它登记的项目。 */
data class ProjectGroupChoice(
    val hostId: String,
    val name: String,
    val projects: List<Workspace>,
)

/**
 * 「放进哪个项目」的列表：连上的电脑按配对的顺序，各自登记的项目按名字排。[query] 不为空时只留名字或路径里有它的
 * （不分大小写），一个都没有的电脑不出现。
 */
fun projectGroups(
    hosts: List<HostSlice>,
    query: String = "",
): List<ProjectGroupChoice> {
    val needle = query.trim()
    return hosts
        .filter { it.online }
        .map { host ->
            val projects =
                host.workspaces
                    .filter {
                        needle.isEmpty() ||
                            it.title.contains(needle, ignoreCase = true) ||
                            it.path.contains(needle, ignoreCase = true)
                    }.sortedBy { it.title.lowercase() }
            ProjectGroupChoice(host.hostId, host.name, projects)
        }.filter { it.projects.isNotEmpty() }
}

/** 输入框最上面最多几个项目。 */
const val RECENT_PROJECTS = 3

private const val NO_PROJECT_KEY = "none"
