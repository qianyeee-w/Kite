package io.github.qianyeeew.kite.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.qianyeeew.kite.AppContainer
import io.github.qianyeeew.kite.service.NotificationTarget
import io.github.qianyeeew.kite.service.VisibleSession
import io.github.qianyeeew.kite.ui.attention.ApprovalChangeScreen
import io.github.qianyeeew.kite.ui.attention.AttentionScreen
import io.github.qianyeeew.kite.ui.attention.AttentionViewModel
import io.github.qianyeeew.kite.ui.attention.LiveAttentionResponder
import io.github.qianyeeew.kite.ui.attention.attentionSession
import io.github.qianyeeew.kite.ui.chat.ChatHandoff
import io.github.qianyeeew.kite.ui.chat.ChatScreen
import io.github.qianyeeew.kite.ui.chat.ChatViewModel
import io.github.qianyeeew.kite.ui.chat.DiffScreen
import io.github.qianyeeew.kite.ui.chat.LiveChatBackend
import io.github.qianyeeew.kite.ui.chat.PlanScreen
import io.github.qianyeeew.kite.ui.hosts.HostDetailScreen
import io.github.qianyeeew.kite.ui.hosts.HostDetailViewModel
import io.github.qianyeeew.kite.ui.hosts.HostListViewModel
import io.github.qianyeeew.kite.ui.hosts.NoHostsContent
import io.github.qianyeeew.kite.ui.pairing.PairingScreen
import io.github.qianyeeew.kite.ui.pairing.PairingViewModel
import io.github.qianyeeew.kite.ui.sessions.AllSessionsScreen
import io.github.qianyeeew.kite.ui.sessions.HomeNavigation
import io.github.qianyeeew.kite.ui.sessions.HomeScreen
import io.github.qianyeeew.kite.ui.sessions.HomeViewModel
import io.github.qianyeeew.kite.ui.sessions.HostHomeDeps
import io.github.qianyeeew.kite.ui.sessions.PluginProjectBackend
import io.github.qianyeeew.kite.ui.sessions.PluginSessionCreator
import io.github.qianyeeew.kite.ui.settings.BackgroundHint
import io.github.qianyeeew.kite.ui.settings.ComputersSettingsScreen
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/*
 * 导航路由（m2-android.md 3.7）。路由参数会进入 SavedState，所以只放 id 之类的非秘密信息：
 * 配对码只保存在 PairingViewModel 的内存中。
 */

/** 首页：没有电脑时是配对引导，否则是所有电脑的会话和事项合在一起（顶栏可以筛选到一台）。 */
@Serializable
object HomeRoute

@Serializable
data class SessionRoute(
    val hostId: String,
    val sessionId: String,
)

/** 会话的计划页（设计规格 7.12）：和会话页共用一个视图模型。 */
@Serializable
data class PlanRoute(
    val hostId: String,
    val sessionId: String,
)

/** 看改动：某一轮改过的文件，和会话页共用一个视图模型。 */
@Serializable
data class DiffRoute(
    val hostId: String,
    val sessionId: String,
    val turn: Int,
    val file: Int = 0,
)

/** 审批改文件时的「看全部」：要做的改动（还没改）。 */
@Serializable
data class ApprovalChangeRoute(
    val hostId: String,
    val attentionId: String,
)

/** 所有会话：从首页底部进来，和首页共用一个视图模型（首页筛选到一台电脑时只有那台的）。 */
@Serializable
object AllSessionsRoute

/** 独立的处理页面（子代理发起的事项、从通知进入）。 */
@Serializable
data class AttentionRoute(
    val hostId: String,
    val attentionId: String,
)

/** 电脑与设置（设计规格 7.8）。 */
@Serializable
object SettingsRoute

/** 主机管理。 */
@Serializable
data class HostRoute(
    val hostId: String,
)

@Serializable
data class PairRoute(
    val manual: Boolean,
    /** 不为 null 时是重新配对这台主机。 */
    val replaceHostId: String? = null,
)

@Composable
fun AppNavigation(
    container: AppContainer,
    versionName: String,
) {
    val nav = rememberNavController()
    // 点了通知：打开对应的处理页面或会话（MainActivity 把令牌换成页面后放在这里）
    val target by container.pendingTarget.collectAsStateWithLifecycle()
    LaunchedEffect(target) {
        when (val t = target) {
            // 事项所在的会话在列表里时打开会话，面板就在底部（设计规格 7.4、用户确认）；
            // 子代理发起、或者还没连上时找不到会话，用独立的处理页
            is NotificationTarget.AttentionPage -> {
                val sessionId = attentionSession(container.connections.states.value[t.hostId], t.attentionId)
                if (sessionId != null) {
                    nav.navigate(SessionRoute(t.hostId, sessionId)) { launchSingleTop = true }
                } else {
                    nav.navigate(AttentionRoute(t.hostId, t.attentionId)) { launchSingleTop = true }
                }
            }
            is NotificationTarget.SessionPage -> nav.navigate(SessionRoute(t.hostId, t.sessionId)) { launchSingleTop = true }
            null -> return@LaunchedEffect
        }
        container.pendingTarget.value = null
    }
    val hint: @Composable () -> Unit = { BackgroundHint(container.settings) { nav.navigate(SettingsRoute) } }
    NavHost(nav, startDestination = HomeRoute) {
        composable<HomeRoute> {
            val hosts = viewModel { HostListViewModel(container.hosts.hosts, container.connections.states) }
            val rows by hosts.rows.collectAsStateWithLifecycle()
            val list = rows ?: return@composable
            if (list.isEmpty()) {
                NoHostsContent(versionName, onPair = { manual -> nav.navigate(PairRoute(manual)) })
                return@composable
            }
            HomeScreen(
                viewModel = homeViewModel(container, checkNotNull(LocalViewModelStoreOwner.current)),
                navigation =
                    HomeNavigation(
                        onOpenSession = { hostId, sessionId -> nav.navigate(SessionRoute(hostId, sessionId)) },
                        onOpenAttention = { hostId, attentionId -> nav.navigate(AttentionRoute(hostId, attentionId)) },
                        onRepair = { hostId, manual -> nav.navigate(PairRoute(manual, hostId)) },
                        onRetry = { container.connections.retry(it) },
                        onOpenSettings = { nav.navigate(SettingsRoute) },
                        hint = hint,
                        onTaskStarted = { hostId, started ->
                            started.handoff?.let { container.handoffs.put(hostId, started.sessionId, it) }
                            nav.navigate(SessionRoute(hostId, started.sessionId))
                        },
                        onOpenAllSessions = { nav.navigate(AllSessionsRoute) },
                        onOpenApprovalChange = { hostId, attentionId -> nav.navigate(ApprovalChangeRoute(hostId, attentionId)) },
                    ),
            )
        }
        composable<SessionRoute> { entry ->
            val route = entry.toRoute<SessionRoute>()
            // 正在看这个会话：通知规则不为它发通知，并撤回它的「任务完成」通知
            LifecycleStartEffect(route) {
                val release = container.holdVisible(VisibleSession(route.hostId, route.sessionId))
                onStopOrDispose { release() }
            }
            ChatScreen(
                viewModel = viewModel { chatViewModel(container, route.hostId, route.sessionId) },
                onBack = { nav.popBackStack() },
                onOpenPlan = { nav.navigate(PlanRoute(route.hostId, route.sessionId)) },
                onOpenChanges = { turn, file -> nav.navigate(DiffRoute(route.hostId, route.sessionId, turn, file)) },
                onOpenApprovalChange = { nav.navigate(ApprovalChangeRoute(route.hostId, it)) },
                // 另开的对话：叠在原会话上面（返回回到原会话，用户确认），那条消息的文字放进它的输入框
                onForked = { done ->
                    container.handoffs.put(route.hostId, done.sessionId, ChatHandoff.Forked(done.text, done.workspaceAttached))
                    nav.navigate(SessionRoute(route.hostId, done.sessionId))
                },
            )
        }
        composable<PlanRoute> { entry ->
            val route = entry.toRoute<PlanRoute>()
            LifecycleStartEffect(route) {
                val release = container.holdVisible(VisibleSession(route.hostId, route.sessionId))
                onStopOrDispose { release() }
            }
            // 计划页从会话页进入，用会话页的那一个视图模型（计划和待处理事项都在里面）
            val parent = remember(entry) { nav.getBackStackEntry(SessionRoute(route.hostId, route.sessionId)) }
            PlanScreen(
                viewModel = viewModel(viewModelStoreOwner = parent) { chatViewModel(container, route.hostId, route.sessionId) },
                onBack = { nav.popBackStack() },
            )
        }
        composable<DiffRoute> { entry ->
            val route = entry.toRoute<DiffRoute>()
            LifecycleStartEffect(route) {
                val release = container.holdVisible(VisibleSession(route.hostId, route.sessionId))
                onStopOrDispose { release() }
            }
            // 从会话页进入，用会话页的那一个视图模型：改动从会话记录里算，引用的一行放回它的输入框
            val parent = remember(entry) { nav.getBackStackEntry(SessionRoute(route.hostId, route.sessionId)) }
            DiffScreen(
                viewModel = viewModel(viewModelStoreOwner = parent) { chatViewModel(container, route.hostId, route.sessionId) },
                turn = route.turn,
                startFile = route.file,
                onBack = { nav.popBackStack() },
            )
        }
        composable<AttentionRoute> { entry ->
            val route = entry.toRoute<AttentionRoute>()
            AttentionScreen(
                viewModel =
                    viewModel {
                        AttentionViewModel(
                            hostId = route.hostId,
                            attentionId = route.attentionId,
                            states = container.connections.states,
                            responder = LiveAttentionResponder(container.connections, route.hostId),
                            resolvedEvents = container.connections.resolvedEvents(route.hostId),
                        )
                    },
                onBack = { nav.popBackStack() },
                onOpenSession = { nav.navigate(SessionRoute(route.hostId, it)) },
                onOpenChange = { nav.navigate(ApprovalChangeRoute(route.hostId, it)) },
            )
        }
        composable<ApprovalChangeRoute> { entry ->
            val route = entry.toRoute<ApprovalChangeRoute>()
            ApprovalChangeScreen(container.connections.states, route.hostId, route.attentionId, onBack = { nav.popBackStack() })
        }
        composable<AllSessionsRoute> { entry ->
            // 首页一直在返回栈的最底下：用它的视图模型，和首页看到的是同一份状态
            val home = remember(entry) { nav.getBackStackEntry<HomeRoute>() }
            val viewModel = homeViewModel(container, home)
            AllSessionsScreen(
                viewModel,
                onBack = { nav.popBackStack() },
                onOpenSession = { hostId, sessionId -> nav.navigate(SessionRoute(hostId, sessionId)) },
                onNewTask = { hostId, workspace ->
                    // 回到首页，新任务开在这个项目所在的电脑上，输入框提示「在 <项目> 工作区新建任务」
                    viewModel.targetProject(hostId, workspace)
                    nav.popBackStack()
                },
            )
        }
        composable<SettingsRoute> {
            val hosts = viewModel { HostListViewModel(container.hosts.hosts, container.connections.states) }
            val rows by hosts.rows.collectAsStateWithLifecycle()
            ComputersSettingsScreen(
                settings = container.settings,
                hosts = rows.orEmpty(),
                versionName = versionName,
                onBack = { nav.popBackStack() },
                onOpenHost = { nav.navigate(HostRoute(it)) },
                onAddHost = { manual -> nav.navigate(PairRoute(manual)) },
                onPermissionGranted = container.linkController::refresh,
            )
        }
        composable<HostRoute> { entry ->
            val hostId = entry.toRoute<HostRoute>().hostId
            HostDetailScreen(
                viewModel =
                    viewModel {
                        HostDetailViewModel(
                            hostId = hostId,
                            hosts = container.hosts.hosts,
                            states = container.connections.states,
                            repository = container.hosts,
                            pairer = container.pairing,
                            retry = { container.connections.retry(it) },
                        )
                    },
                onBack = { nav.popBackStack() },
                onRepair = { manual -> nav.navigate(PairRoute(manual, hostId)) },
            )
        }
        composable<PairRoute> { entry ->
            val route = entry.toRoute<PairRoute>()
            val scope = rememberCoroutineScope()
            PairingScreen(
                viewModel = viewModel { PairingViewModel(route.manual, route.replaceHostId, container.pairing) },
                replacing = route.replaceHostId != null,
                onClose = { nav.popBackStack() },
                // 新配对的电脑：新任务默认开在这台（刚配对完通常就是要用它）
                onPaired = { hostId -> scope.launch { container.settings.setLastHost(hostId) } },
            )
        }
    }
}

/**
 * 首页的视图模型（所有会话也用这一个，[owner] 传首页的返回栈项）。每台电脑的接口和本地记录分开（[HostHomeDeps]），
 * 电脑加进来时建好，移除时停下。
 */
@Composable
private fun homeViewModel(
    container: AppContainer,
    owner: ViewModelStoreOwner,
): HomeViewModel =
    viewModel(viewModelStoreOwner = owner, key = "home") {
        HomeViewModel(
            hosts = container.hosts.hosts,
            states = container.connections.states,
            depsOf = { hostId -> homeDeps(container, hostId) },
            grouping = container.settings.homeGrouping,
            saveGrouping = { container.settings.setHomeGrouping(it.name) },
            lastHost = container.settings.settings.map { it.lastHostId },
            saveLastHost = { container.settings.setLastHost(it) },
        )
    }

/** 首页上一台电脑用的接口和本地记录，都用这台电脑自己的连接。 */
private fun homeDeps(
    container: AppContainer,
    hostId: String,
) = HostHomeDeps(
    creator = PluginSessionCreator { container.connections.api(hostId) },
    projectBackend = PluginProjectBackend { container.connections.api(hostId) },
    responder = LiveAttentionResponder(container.connections, hostId),
    resolvedEvents = container.connections.resolvedEvents(hostId),
    lastProject = container.settings.lastProject(hostId),
    saveLastProject = { container.settings.setLastProject(hostId, it) },
    lastAgent = container.settings.lastAgent(hostId),
    saveLastAgent = { container.settings.setLastAgent(hostId, it) },
    lastDirectory = container.settings.lastDirectory(hostId),
    saveLastDirectory = { container.settings.setLastDirectory(hostId, it) },
    seen = container.reads.records.map { it[hostId] },
    reconnect = container.reads.reconnects.map { it[hostId] },
    dismissReconnect = { container.reads.dismiss(hostId) },
    drafts = container.drafts.drafts(hostId),
)

/** 会话页的视图模型（计划页也用会话页的这一个）。 */
private fun chatViewModel(
    container: AppContainer,
    hostId: String,
    sessionId: String,
) = ChatViewModel(
    hostId = hostId,
    sessionId = sessionId,
    states = container.connections.states,
    backend = LiveChatBackend(container.connections, hostId, sessionId),
    responder = LiveAttentionResponder(container.connections, hostId),
    resolvedEvents = container.connections.resolvedEvents(hostId),
    hostName = container.hosts.hosts.map { list -> list.firstOrNull { it.hostId == hostId }?.name },
    handoff = container.handoffs.take(hostId, sessionId),
    storedDraft = container.drafts.drafts(hostId).map { it[sessionId] },
    saveDraft = { container.saveDraft(hostId, sessionId, it) },
)
