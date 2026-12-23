package io.github.qianyeeew.kite.ui

import android.graphics.Bitmap
import android.view.View
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.platform.app.InstrumentationRegistry
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.Activity
import io.github.qianyeeew.kite.data.api.ActivityStep
import io.github.qianyeeew.kite.data.api.AgentCapabilities
import io.github.qianyeeew.kite.data.api.AgentInfo
import io.github.qianyeeew.kite.data.api.Approval
import io.github.qianyeeew.kite.data.api.ApprovalDecision
import io.github.qianyeeew.kite.data.api.Attention
import io.github.qianyeeew.kite.data.api.AttentionKind
import io.github.qianyeeew.kite.data.api.LastTurn
import io.github.qianyeeew.kite.data.api.ModelList
import io.github.qianyeeew.kite.data.api.ModelOption
import io.github.qianyeeew.kite.data.api.ModelRef
import io.github.qianyeeew.kite.data.api.PermissionPreset
import io.github.qianyeeew.kite.data.api.PermissionPresetList
import io.github.qianyeeew.kite.data.api.Question
import io.github.qianyeeew.kite.data.api.QuestionOption
import io.github.qianyeeew.kite.data.api.QuestionSet
import io.github.qianyeeew.kite.data.api.SessionStatus
import io.github.qianyeeew.kite.data.api.SessionSummary
import io.github.qianyeeew.kite.data.api.ThinkingLevel
import io.github.qianyeeew.kite.data.api.ThinkingLevelList
import io.github.qianyeeew.kite.data.api.TurnResult
import io.github.qianyeeew.kite.data.api.Workspace
import io.github.qianyeeew.kite.data.host.HostAddress
import io.github.qianyeeew.kite.data.live.LinkStatus
import io.github.qianyeeew.kite.data.live.OfflineReason
import io.github.qianyeeew.kite.ui.attention.AttentionCardActions
import io.github.qianyeeew.kite.ui.attention.HOME_TICKET_COUNTER_TAG
import io.github.qianyeeew.kite.ui.attention.HOME_TICKET_OPEN_TAG
import io.github.qianyeeew.kite.ui.common.COVER_TAG
import io.github.qianyeeew.kite.ui.common.KEYBOARD_PANEL_TAG
import io.github.qianyeeew.kite.ui.common.SECTION_BAND_TAG
import io.github.qianyeeew.kite.ui.common.TAIL_TAG
import io.github.qianyeeew.kite.ui.sessions.AllSessionsContent
import io.github.qianyeeew.kite.ui.sessions.CreateError
import io.github.qianyeeew.kite.ui.sessions.HOME_ALL_SESSIONS_TAG
import io.github.qianyeeew.kite.ui.sessions.HOME_NEXT_TAG
import io.github.qianyeeew.kite.ui.sessions.HOME_WAITING_TAG
import io.github.qianyeeew.kite.ui.sessions.HomeContent
import io.github.qianyeeew.kite.ui.sessions.HomeGrouping
import io.github.qianyeeew.kite.ui.sessions.HomeNavigation
import io.github.qianyeeew.kite.ui.sessions.HomeState
import io.github.qianyeeew.kite.ui.sessions.HostSlice
import io.github.qianyeeew.kite.ui.sessions.NewTaskActions
import io.github.qianyeeew.kite.ui.sessions.NewTaskState
import io.github.qianyeeew.kite.ui.sessions.ProjectMode
import io.github.qianyeeew.kite.ui.sessions.ProjectPick
import io.github.qianyeeew.kite.ui.sessions.ReconnectLine
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File

/** 首页（设计规格「首页的排列」）：等你、正在做、最近结果三段，所有电脑合在一起，所有会话，电脑筛选、新任务。 */
class HomeLayoutUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val online = LinkStatus.Online(HostAddress("192.168.1.12", 3290))
    private var back: OnBackPressedDispatcher? = null
    private var view: View? = null

    private val shell =
        Attention(
            "a-shell",
            "waiting",
            AttentionKind.APPROVAL,
            approval = Approval("bash", "r", input = JsonObject(mapOf("command" to JsonPrimitive("./gradlew test")))),
            createdAt = 0,
        )
    private val ask =
        Attention(
            "a-ask",
            "asking",
            AttentionKind.QUESTION,
            question =
                QuestionSet(
                    listOf(
                        Question(
                            "q1",
                            "要保留旧笔记原来的时间戳吗？",
                            options = listOf(QuestionOption("保留原时间"), QuestionOption("用导入时间"), QuestionOption("先不导入")),
                        ),
                    ),
                ),
            createdAt = 1,
        )
    private val sessions =
        listOf(
            SessionSummary("waiting", workspaceId = "p1", title = "检查连接恢复逻辑", status = SessionStatus.WAITING, updatedAt = 5),
            SessionSummary("asking", workspaceId = "p1", title = "导入旧笔记", status = SessionStatus.WAITING, updatedAt = 4),
            SessionSummary("working", workspaceId = "p1", title = "优化通知展示", status = SessionStatus.RUNNING, updatedAt = 3),
            SessionSummary(
                "recent",
                workspaceId = "p1",
                title = "## 解释 Markdown 渲染流程",
                updatedAt = 2,
                lastTurn = LastTurn(TurnResult.COMPLETED, 2),
                lastReply = "Markdown 先解析成语法树，再逐块渲染。",
            ),
            SessionSummary(
                "tools",
                workspaceId = "p2",
                title = "清理临时目录",
                updatedAt = 1,
                lastTurn = LastTurn(TurnResult.FAILED, 1, "rate limited"),
            ),
        )
    private val workspaces = listOf(Workspace("p1", "Kite", "E:/Project/Kite"), Workspace("p2", "工具脚本", "E:/tools"))

    @Test fun homeHasThreeSectionsInOrder() {
        render()
        compose.onNodeWithText(text(R.string.home_section_waiting)).assertIsDisplayed()
        // 等得最久的在最上面：审批先到，提问排在后面，只露出「下一件」
        compose.onNodeWithText(text(R.string.attention_run)).assertIsDisplayed()
        compose.onNodeWithText("./gradlew test").assertIsDisplayed()
        // 「1 / N」在可点的标题里面，合并的语义树上找不到它
        compose.onNodeWithTag(HOME_TICKET_COUNTER_TAG, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag(HOME_NEXT_TAG).assertTextEquals(context.getString(R.string.home_ticket_next, "导入旧笔记"))
        compose.onNodeWithText("要保留旧笔记原来的时间戳吗？").assertDoesNotExist()
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("running:first/working"))
        compose.onNodeWithText(text(R.string.home_section_running)).assertIsDisplayed()
        compose.onNodeWithTag("running:first/working").assertIsDisplayed()
        // 正在做的会话不在最近结果里重复出现
        compose.onNodeWithTag("recent:first/working").assertDoesNotExist()
        // 正在做和最近结果各是一张白卡，中间是纸色空隙，不再有色带
        compose.onAllNodesWithTag(SECTION_BAND_TAG, useUnmergedTree = true).assertCountEquals(0)
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("recent:first/tools"))
        compose.onNodeWithText(text(R.string.home_section_recent)).assertIsDisplayed()
        compose.onNodeWithText("工具脚本").assertIsDisplayed()
        // M3 T5：会话标题开头的 Markdown 标记不显示
        compose.onNodeWithText("解释 Markdown 渲染流程").assertIsDisplayed()
        compose.onNodeWithText("## 解释 Markdown 渲染流程").assertDoesNotExist()
        save("home")
    }

    /**
     * 正在做的一行（protocol.md 5.1 activity，落地方案 P3）：这一轮的尾巴、「DSH 在运行 go test ./relay/...」和已运行的时间；
     * 旧电脑端没有 activity 时只有蓝点和「运行中」，不写时间。
     */
    @Test fun runningRowShowsTheStepAndElapsedTime() {
        val startedAt = System.currentTimeMillis() - 12 * 60_000L
        val activity =
            Activity(startedAt, ActivityStep("run", "go test ./relay/..."), listOf("think", "read", "run", "edit", "failed", "run"))
        val list =
            sessions.map { if (it.sessionId == "working") it.copy(activity = activity) else it } +
                SessionSummary("old", workspaceId = "p2", title = "旧电脑端上的任务", status = SessionStatus.RUNNING, updatedAt = 3)
        render(list = list)
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("running:first/working"))
        compose
            .onNodeWithTag("running-step:first/working", useUnmergedTree = true)
            .assertTextContains("${text(R.string.activity_run)} go test ./relay/...", substring = true)
        compose
            .onNodeWithTag("running-elapsed:first/working", useUnmergedTree = true)
            .assertTextEquals(context.getString(R.string.elapsed_minutes, 12))
        compose.onNode(hasTestTag(TAIL_TAG) and hasAnyAncestor(hasTestTag("running:first/working")), useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("running:first/old"))
        compose
            .onNodeWithTag("running-step:first/old", useUnmergedTree = true)
            .assertTextContains(text(R.string.home_running), substring = true)
        compose.onNodeWithTag("running-elapsed:first/old", useUnmergedTree = true).assertDoesNotExist()
        compose
            .onNode(
                hasTestTag(TAIL_TAG) and hasAnyAncestor(hasTestTag("running:first/old")),
                useUnmergedTree = true,
            ).assertDoesNotExist()
        save("home-running-activity")
    }

    /** 没有事等你时，「等你」整段不显示，首页从「正在做」开始。 */
    @Test fun nothingWaitingHidesTheWholeSection() {
        render(list = sessions.filter { it.status != SessionStatus.WAITING }, attention = emptyMap())
        compose.onNodeWithTag(HOME_WAITING_TAG).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.home_section_waiting)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.home_section_running)).assertIsDisplayed()
        save("home-nothing-waiting")
    }

    /** 最近结果的第二行是最后的结果（落地方案 B1）：最后一句回复，失败是红字加原因。 */
    @Test fun recentRowsShowTheLastResult() {
        render()
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("recent:first/tools"))
        compose.onNodeWithText("Markdown 先解析成语法树，再逐块渲染。").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.turn_failed_reason, "rate limited")).assertIsDisplayed()
    }

    /** 断线前还在运行的会话：回到最近结果，写「结果待确认」，「正在做」不显示。 */
    @Test fun offlineRunningSessionIsUnconfirmed() {
        render(offline = true)
        compose.onNodeWithText(text(R.string.home_section_running)).assertDoesNotExist()
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("recent:first/working"))
        compose.onNodeWithText(text(R.string.turn_unconfirmed)).assertIsDisplayed()
    }

    /** 票据上直接允许和拒绝，复用会话页的提交逻辑。 */
    @Test fun approvalCanBeAnsweredFromTheTicket() {
        val decisions = mutableListOf<Boolean>()
        render(actions = AttentionCardActions(onDecide = { _, allow -> decisions += allow != ApprovalDecision.REJECT }))
        compose.onNodeWithText(text(R.string.attention_reject)).performClick()
        compose.onNodeWithText(text(R.string.attention_allow)).performClick()
        compose.runOnIdle { assertEquals(listOf(false, true), decisions) }
    }

    /** 危险写法在首页票据上同样划线并写一句后果，按钮不变。 */
    @Test fun dangerousCommandsAreMarkedOnTheHomeTicket() {
        val push =
            shell.copy(
                approval = Approval("bash", "r", input = JsonObject(mapOf("command" to JsonPrimitive("git push --force origin main")))),
            )
        render(attention = mapOf("waiting" to push))
        compose.onNodeWithTag("danger-force_push", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.attention_allow)).assertIsDisplayed()
        save("home-danger")
    }

    /** 单选提问的选项是一排胶囊：点选项直接回答，点「其他回答」或会话名进会话。 */
    @Test fun questionOptionsAnswerDirectlyAndOtherOpensTheSession() {
        val picked = mutableListOf<String>()
        val opened = mutableListOf<String>()
        render(
            attention = mapOf("asking" to ask),
            actions = AttentionCardActions(onAnswerOption = { _, _, label -> picked += label }),
            onSession = { opened += it },
        )
        compose.onNodeWithText("要保留旧笔记原来的时间戳吗？").assertIsDisplayed()
        compose.onNodeWithText("先不导入").assertIsDisplayed()
        compose.onNodeWithText("用导入时间").performClick()
        compose.onNodeWithText(text(R.string.home_other_answer)).performClick()
        compose.onNodeWithTag(HOME_TICKET_OPEN_TAG).performClick()
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("running:first/working"))
        compose.onNodeWithText("优化通知展示").performClick()
        compose.runOnIdle {
            assertEquals(listOf("用导入时间"), picked)
            assertEquals(listOf("asking", "asking", "working"), opened)
        }
        save("home-question")
    }

    /** 「最近结果」右边切换按项目、按时间，当前的一项是选中的。 */
    @Test fun groupingIsChosenNextToTheRecentHeading() {
        var chosen: HomeGrouping? = null
        render(onGrouping = { chosen = it })
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("home-group:TIME"))
        compose.onNodeWithTag("home-group:PROJECT").assertIsSelected()
        compose.onNodeWithTag("home-group:TIME").performClick()
        compose.runOnIdle { assertEquals(HomeGrouping.TIME, chosen) }
    }

    /** 默认按项目分组：组名就是项目，行里不写项目名；每组最多 2 条，「还有 N 个结果」进所有会话。 */
    @Test fun eachProjectShowsTwoResultsAndTheRestAreInAllSessions() {
        var all = 0
        val more =
            (1..3).map {
                SessionSummary(
                    "more-$it",
                    workspaceId = "p1",
                    title = "第 $it 个",
                    updatedAt = 0,
                    lastTurn = LastTurn(TurnResult.COMPLETED, 0),
                )
            }
        render(list = sessions + more, onAllSessions = { all++ })
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("group-more:project:first/p1"))
        compose.onNodeWithTag("group-more:project:first/p1").assertTextEquals(context.getString(R.string.home_group_more, 2)).performClick()
        compose.onNodeWithTag("recent:first/more-3").assertDoesNotExist()
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag(HOME_ALL_SESSIONS_TAG))
        compose.onNodeWithTag(HOME_ALL_SESSIONS_TAG).performClick()
        compose.runOnIdle { assertEquals(2, all) }
        save("home-more-results")
    }

    /** 按时间时不分组，行里带项目胶囊。 */
    @Test fun byTimeShowsTheProjectInTheRow() {
        render(grouping = HomeGrouping.TIME)
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("recent:first/tools"))
        compose.onNodeWithText("工具脚本").assertIsDisplayed()
        compose.onNodeWithTag("group:project:first/p2").assertDoesNotExist()
    }

    /** 所有会话：按项目分组，第一组展开，其余折叠；正在做的前面有小点；「显示更早的」列出其余的；「＋」在这个项目里开新任务。 */
    @Test fun allSessionsGroupsByProjectAndFolds() {
        val opened = mutableListOf<String>()
        val started = mutableListOf<Pair<String, Workspace>>()
        val many =
            (1..6).map {
                SessionSummary("old-$it", workspaceId = "p2", title = "旧任务 $it", updatedAt = -it.toLong())
            }
        renderAll(
            list = sessions + many,
            onSession = { _, id -> opened += id },
            onNewTask = { host, workspace -> started += host to workspace },
        )
        // 最近有动静的是 p1（waiting 的 updatedAt 最大），展开；p2 折叠
        compose.onNodeWithTag("all:first/waiting").assertIsDisplayed()
        compose.onNodeWithTag("all:first/working").assertIsDisplayed()
        compose.onNodeWithTag("all:first/tools").assertDoesNotExist()
        save("all-sessions")
        compose.onNodeWithTag("all-sessions-list").performScrollToNode(hasTestTag("all-group:project:first/p2"))
        compose.onNodeWithText("工具脚本").performClick()
        compose.onNodeWithTag("all-sessions-list").performScrollToNode(hasTestTag("all-earlier:project:first/p2"))
        compose.onNodeWithTag("all-earlier:project:first/p2").performClick()
        compose.onNodeWithTag("all-sessions-list").performScrollToNode(hasTestTag("all:first/old-6"))
        compose.onNodeWithTag("all:first/old-6").performClick()
        compose.onNodeWithTag("all-sessions-list").performScrollToNode(hasTestTag("all-new-task:project:first/p2"))
        compose.onNodeWithTag("all-new-task:project:first/p2").performClick()
        compose.runOnIdle {
            assertEquals(listOf("old-6"), opened)
            assertEquals(listOf("first" to workspaces[1]), started)
        }
    }

    /** 会话列表里 DSH 的行不写 agent 名字，直接写结果；别的 agent 的行才写。 */
    @Test fun onlyAgentsOtherThanDshAreNamedInTheRows() {
        val dsh = AgentInfo(AgentInfo.DSH, "DeepSeek Harness")

        fun done(
            id: String,
            agent: String?,
        ) = SessionSummary(id, workspaceId = "p1", title = id, updatedAt = 0, lastTurn = LastTurn(TurnResult.STOPPED, 0), agent = agent)
        val list = listOf(done("by-dsh", dsh.id), done("by-default", null), done("by-claude", claude.id))
        render(list = list, attention = emptyMap(), agents = listOf(dsh, claude), grouping = HomeGrouping.TIME)
        val stopped = text(R.string.turn_stopped)
        listOf("by-dsh" to stopped, "by-default" to stopped, "by-claude" to "Claude Code $stopped").forEach { (id, line) ->
            compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("recent:first/$id"))
            compose.onNodeWithTag("recent-line:first/$id", useUnmergedTree = true).assertTextEquals(line)
        }
        save("home-agent-names")
    }

    /** 所有会话：项目名不重复时标题下面不写电脑名和路径；两台电脑上有同名的项目时写电脑名。 */
    @Test fun allSessionsNameTheComputerOnlyForRepeatedProjects() {
        val list = listOf(SessionSummary("a", workspaceId = "p1", updatedAt = 2), SessionSummary("b", workspaceId = "p2", updatedAt = 1))
        val second = HostSlice("second", "笔记本", online, sessions = list.take(1), workspaces = workspaces)
        renderAll(list, others = listOf(second))
        compose.onNodeWithTag("all-group-note:project:first/p1", useUnmergedTree = true).assertTextEquals("开发电脑")
        compose.onNodeWithTag("all-group-note:project:second/p1", useUnmergedTree = true).assertTextEquals("笔记本")
        compose.onNodeWithTag("all-group:project:first/p2").assertIsDisplayed()
        compose.onNodeWithTag("all-group-note:project:first/p2", useUnmergedTree = true).assertDoesNotExist()
        save("all-sessions-repeated")
    }

    /** 所有会话：没有「＋」的组（不在任何项目里的）也留出「＋」的位置，会话数和别的组右对齐。 */
    @Test fun allSessionsCountsLineUpWithAndWithoutThePlus() {
        renderAll(
            list =
                listOf(
                    SessionSummary("in-project", workspaceId = "p1", title = "项目里的", updatedAt = 2),
                    SessionSummary("loose", title = "没放进项目的", updatedAt = 1),
                ),
        )
        compose.onAllNodes(hasTestTag("all-new-task:project:first/p1")).assertCountEquals(1)
        val counts =
            compose
                .onAllNodesWithText(context.getString(R.string.all_sessions_count, 1), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .map { it.boundsInRoot.right }
        assertEquals(2, counts.size)
        assertEquals(counts[0], counts[1], 1f)
    }

    /** 多台电脑时顶栏写「全部电脑」，点了可以只看一台，也可以回到全部电脑（落地方案 K5）。 */
    @Test fun hostMenuFiltersComputers() {
        val filters = mutableListOf<String?>()
        render(onFilter = { filters += it })
        compose.onNodeWithText(text(R.string.home_all_computers)).assertIsDisplayed()
        compose.onNodeWithTag("home-host").performClick()
        compose.onNodeWithTag("home-host:second").performClick()
        compose.onNodeWithTag("home-host").performClick()
        compose.onNodeWithTag("home-host:all").performClick()
        compose.runOnIdle { assertEquals(listOf("second", null), filters) }
    }

    /** 筛选到一台：顶栏写它的名字，只显示它的会话。 */
    @Test fun aFilteredHomeShowsOneComputer() {
        render(filter = "second", others = listOf(laptop()))
        compose.onNodeWithTag("home-host").assertTextContains("笔记本", substring = true)
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("running:second/note"))
        compose.onNodeWithTag("running:first/working").assertDoesNotExist()
        compose.onNodeWithTag(HOME_WAITING_TAG).assertDoesNotExist()
    }

    /**
     * 两台电脑合在一起：会话都在，同一种 agent 在两台上都有时写「笔记本上的 Claude Code」；票据用它自己那台电脑处理，
     * 点进去也是那台（落地方案 K5）。
     */
    @Test fun everyComputerIsOnTheHomeAndTicketsUseTheirOwnComputer() {
        val decided = mutableListOf<String>()
        val opened = mutableListOf<String>()
        val second = laptop(waiting = true)
        render(
            list = sessions.filter { it.status != SessionStatus.WAITING },
            attention = emptyMap(),
            agents = listOf(claude),
            others = listOf(second),
            hostActions = { host -> AttentionCardActions(onDecide = { _, _ -> decided += host }) },
            onSessionOnHost = { host, id -> opened += "$host/$id" },
        )
        compose.onNodeWithTag("waiting:second/note-wait").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.attention_allow)).performClick()
        compose.onNodeWithTag(HOME_TICKET_OPEN_TAG).performClick()
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("running:second/note"))
        val agent = context.getString(R.string.session_place_on_host, "笔记本", "Claude Code")
        compose
            .onNode(hasAnyAncestor(hasTestTag("running:second/note")) and hasText(agent, substring = true), useUnmergedTree = true)
            .assertIsDisplayed()
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("running:first/working"))
        compose.runOnIdle {
            assertEquals(listOf("second"), decided)
            assertEquals(listOf("second/note-wait"), opened)
        }
        save("home-two-computers")
    }

    /** 一台电脑连不上、另一台连着：首页上不占地方，只在顶栏加个小点；电脑列表里写着「连不上」，它的会话还在。 */
    @Test fun anUnreachableComputerOnlyAddsADotWhileAnotherIsOnline() {
        render(
            list = sessions.filter { it.status != SessionStatus.WAITING },
            attention = emptyMap(),
            others = listOf(laptop(status = LinkStatus.Offline(OfflineReason.UNREACHABLE, 1_000))),
        )
        compose.onNodeWithTag("home-status:second").assertDoesNotExist()
        compose.onNodeWithTag("home-offline-dot", useUnmergedTree = true).assertIsDisplayed()
        save("home-offline-dot")
        compose.onNodeWithTag("home-host").performClick()
        compose.onNodeWithTag("home-host:second").assertTextContains(text(R.string.host_menu_unreachable))
        compose.runOnIdle { back!!.onBackPressed() }
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("recent:second/note"))
    }

    /** 一台电脑的证书不匹配：别的电脑连着也要写。最上面写它的名字和状态，它的会话照上次的内容显示；另一台照常能开新任务。 */
    @Test fun anOfflineComputerIsNamedAndDoesNotBlockTheOthers() {
        render(others = listOf(laptop(status = LinkStatus.FingerprintMismatch())))
        compose.onNodeWithTag("home-status:second").assertIsDisplayed()
        compose.onNodeWithTag("home-status:first").assertDoesNotExist()
        compose.onNodeWithText("笔记本").assertIsDisplayed()
        compose.onNodeWithTag("home-new-session").assertIsEnabled()
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("recent:second/note"))
    }

    /** 电脑列表在顶栏下面原地展开，其余内容盖一层底色：点被盖住的内容只是收起，不会打开它（设计规格 6.10）。 */
    @Test fun hostListExpandsInPlaceAndTheRestOnlyCollapsesIt() {
        val opened = mutableListOf<String>()
        render(onSession = { opened += it })
        compose.onNodeWithTag("home-host").performClick()
        compose.onNodeWithTag("home-host-panel").assertIsDisplayed()
        compose.onNodeWithTag("home-host:all").assertIsSelected()
        save("host-panel")
        compose.onAllNodesWithTag(COVER_TAG)[0].performClick()
        compose.onNodeWithTag("home-host-panel").assertDoesNotExist()
        compose.onAllNodesWithTag(COVER_TAG).assertCountEquals(0)
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("running:first/working"))
        compose.onNodeWithText("优化通知展示").performClick()
        compose.runOnIdle { assertEquals(listOf("working"), opened) }
    }

    /** 返回键先收起电脑列表。 */
    @Test fun backCollapsesTheHostList() {
        render()
        compose.onNodeWithTag("home-host").performClick()
        compose.runOnIdle { back!!.onBackPressed() }
        compose.onNodeWithTag("home-host-panel").assertDoesNotExist()
    }

    /** 只配对了一台电脑：点电脑名直接进「电脑与设置」，不展开只有一行的列表（设计规格 7.7）。 */
    @Test fun singleComputerOpensSettingsDirectly() {
        var settings = 0
        render(onSettings = { settings++ }, others = emptyList())
        compose.onNodeWithTag("home-host").assertTextContains("开发电脑", substring = true)
        compose.onNodeWithTag("home-host-settings", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("home-host").performClick()
        compose.onNodeWithTag("home-host-panel").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, settings) }
    }

    /**
     * 新任务的模型、审批方式在输入框下面：点了打开选项面板（只列这一种），写的字不变；
     * 点输入框面板让位；返回键先收起面板，再按一次才收起输入框。
     */
    @Test fun newTaskChoicesOpenInThePanelBelow() {
        val chosen = mutableListOf<String>()
        render(
            newTask = {
                NewTaskState(
                    models =
                        ModelList(
                            ModelRef("p", "m1"),
                            listOf(ModelOption("p", "来源", "m1", "模型一"), ModelOption("p", "来源", "m2", "模型二")),
                        ),
                    presets =
                        PermissionPresetList(
                            "workspace-write",
                            listOf(PermissionPreset("read-only", "r"), PermissionPreset("workspace-write", "w")),
                        ),
                )
            },
            newTaskActions =
                NewTaskActions(
                    onChooseModel = { chosen += it.model },
                    onChoosePreset = { chosen += it },
                ),
        )
        compose.onNodeWithTag("home-new-session").performClick()
        compose.onNodeWithTag("new-task-input").performTextInput("给通知加按钮")
        // 键盘在的时候这一行收起：先收起键盘
        compose.hideKeyboard(view!!)
        compose.onNodeWithTag("new-task-preset").performClick()
        compose.onNodeWithTag(KEYBOARD_PANEL_TAG).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.design_permission_workspace_hint)).assertIsDisplayed()
        // 只列审批方式
        compose.onNodeWithText("模型二").assertDoesNotExist()
        save("new-task-preset")
        // 换成模型：还是同一块面板
        compose.onNodeWithTag("new-task-model").performClick()
        compose.onAllNodesWithTag(KEYBOARD_PANEL_TAG).assertCountEquals(1)
        compose.onNodeWithText("模型二").performClick()
        compose.onNodeWithTag(KEYBOARD_PANEL_TAG).assertDoesNotExist()
        compose.onNodeWithTag("new-task-input").assertTextContains("给通知加按钮")
        // 点输入框：面板让位
        compose.onNodeWithTag("new-task-model").performClick()
        compose.onNodeWithTag("new-task-input").performClick()
        compose.onNodeWithTag(KEYBOARD_PANEL_TAG).assertDoesNotExist()
        // 返回键：先收起面板，再收起输入框（点输入框时键盘回来了，先收起它）
        compose.hideKeyboard(view!!)
        compose.onNodeWithTag("new-task-model").performClick()
        compose.runOnIdle { back!!.onBackPressed() }
        compose.onNodeWithTag(KEYBOARD_PANEL_TAG).assertDoesNotExist()
        compose.onNodeWithTag("new-task").assertIsDisplayed()
        compose.runOnIdle { back!!.onBackPressed() }
        compose.onNodeWithTag("new-task").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("m2"), chosen) }
    }

    /** 收起的输入框下面不再有模型和审批方式（都在展开后的输入框里）；顶栏右边的显示器图标进「电脑与设置」。 */
    @Test fun collapsedBarIsJustTheInputAndTheTopBarOpensSettings() {
        var settings = 0
        render(
            newTask = {
                NewTaskState(
                    presets = PermissionPresetList("read-only", listOf(PermissionPreset("read-only", "r"))),
                    models = ModelList(ModelRef("p", "m1"), listOf(ModelOption("p", "来源", "m1", "模型一"))),
                )
            },
            onSettings = { settings++ },
        )
        compose.onNodeWithTag("new-task-preset").assertDoesNotExist()
        compose.onNodeWithTag("new-task-model").assertDoesNotExist()
        compose.onNodeWithTag("home-settings").performClick()
        compose.runOnIdle { assertEquals(1, settings) }
    }

    /** 落地方案 B2：没看过的结果标题加粗、标为「未读」，但不挪到前面。 */
    @Test fun unreadResultsAreMarkedButNotMoved() {
        render(unread = setOf("tools"))
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("recent:first/tools"))
        compose
            .onNode(
                hasAnyAncestor(hasTestTag("recent:first/tools")) and
                    SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.recent_unread)),
            ).assertExists()
        compose
            .onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.recent_unread)))
            .assertCountEquals(1)
        save("unread")
    }

    /** 落地方案 B3：有没发出去的草稿时，最近列表第二行是「草稿：…」。 */
    @Test fun draftShowsInTheRecentRow() {
        render(drafts = mapOf("tools" to "再清一遍日志"))
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("recent:first/tools"))
        compose
            .onNodeWithTag(
                "recent-line:first/tools",
                useUnmergedTree = true,
            ).assertTextEquals(context.getString(R.string.recent_draft, "再清一遍日志"))
    }

    /** 重连提示在最上面，几台电脑时写是哪台；用户滑动列表后消失（设计规格 7.1）。 */
    @Test fun reconnectNoticeShowsAndScrollingDismissesIt() {
        var dismissed = 0
        render(reconnect = ReconnectLine(offlineMillis = 2 * 3_600_000L, results = 2), onDismissReconnect = { dismissed++ })
        compose.onNodeWithTag("home-reconnect").assertTextContains(context.getString(R.string.home_reconnected_on, "开发电脑", "2 小时", 2))
        save("reconnect")
        compose.runOnIdle { assertEquals(0, dismissed) }
        compose.onNodeWithTag("home-list").performTouchInput { swipeUp() }
        compose.runOnIdle { assertEquals(1, dismissed) }
    }

    /** 有问题的电脑在列表里带短状态，点了也是只看它（处理办法写在首页最上面）；最后一行「电脑与设置」（设计规格 7.7）。 */
    @Test fun hostMenuMarksProblemComputers() {
        val filters = mutableListOf<String?>()
        var settings = 0
        render(
            others = listOf(laptop(), HostSlice("third", "实验室服务器", LinkStatus.FingerprintMismatch())),
            onFilter = { filters += it },
            onSettings = { settings++ },
        )
        compose.onNodeWithTag("home-host").performClick()
        compose.onNodeWithText(text(R.string.host_menu_rejected)).assertIsDisplayed()
        compose.onNodeWithTag("home-host:third").performClick()
        compose.onNodeWithTag("home-host").performClick()
        compose.onNodeWithTag("home-computers-settings").performClick()
        compose.runOnIdle {
            assertEquals(listOf<String?>("third"), filters)
            assertEquals(1, settings)
        }
    }

    /** 点底部输入框原地展开；点外面收起，已经写的字保留（设计规格 7.6）。 */
    @Test fun newTaskExpandsInPlaceAndKeepsTheTextWhenCollapsed() {
        var expanded = 0
        render(newTaskActions = NewTaskActions(onExpand = { expanded++ }))
        compose.onNodeWithTag("new-task").assertDoesNotExist()
        compose.onNodeWithTag("home-new-session").performClick()
        compose.onNodeWithTag("new-task").assertIsDisplayed()
        compose.onNodeWithTag("new-task-input").performTextInput("给通知加按钮")
        save("new-task")
        compose.onNodeWithTag("new-task-scrim").performClick()
        compose.onNodeWithTag("new-task").assertDoesNotExist()
        compose.onNodeWithText("给通知加按钮").assertIsDisplayed()
        compose.onNodeWithTag("home-new-session").performClick()
        compose.onNodeWithTag("new-task-input").assertTextContains("给通知加按钮")
        compose.runOnIdle { assertEquals(2, expanded) }
    }

    /**
     * 点项目组名右边的加号：输入框直接展开，项目已经定了，只写它的名字和位置、不能选，写好后建在这个项目里。
     * 返回键先收起，底部提示「在 <项目> 工作区新建任务」；再按一次取消这次的项目，之后从底部打开又能选项目。
     */
    @Test fun plusOnAProjectGroupTargetsThatProject() {
        val started = mutableListOf<Pair<String, ProjectPick>>()
        var expanded = 0
        var task by mutableStateOf(NewTaskState())
        render(
            newTask = { task },
            onTargetProject = { _, workspace -> task = task.copy(project = ProjectPick.Existing(workspace)) },
            newTaskActions =
                NewTaskActions(
                    onExpand = { expanded++ },
                    onChooseProject = { _, pick -> task = task.copy(project = pick) },
                    onClearProject = { task = task.copy(project = null) },
                    onStart = { text, pick ->
                        started += text to pick
                        true
                    },
                ),
        )
        barText().assertTextEquals(text(R.string.home_new_task))
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("group:project:first/p2"))
        compose.onNodeWithTag("group-new-task:project:first/p2").performClick()
        compose.onNodeWithTag("new-task").assertIsDisplayed()
        assertPinned("工具脚本", "开发电脑 E:/tools")
        compose.onNodeWithTag("new-task-input").assertIsFocused()
        save("new-task-target")
        // 返回键先收起，项目还留着；再按一次取消
        compose.runOnIdle { back!!.onBackPressed() }
        compose.onNodeWithTag("new-task").assertDoesNotExist()
        barText().assertTextEquals(context.getString(R.string.new_task_in_project, "工具脚本"))
        compose.onNodeWithTag("home-new-session").performClick()
        assertPinned("工具脚本", "开发电脑 E:/tools")
        compose.runOnIdle { back!!.onBackPressed() }
        compose.runOnIdle { back!!.onBackPressed() }
        barText().assertTextEquals(text(R.string.home_new_task))
        compose.onNodeWithTag("home-new-session").performClick()
        compose.onNodeWithTag("new-task-pinned").assertDoesNotExist()
        // 取消以后自己选的项目不算定下的，还能换
        compose.onNodeWithTag("new-task-project:first/p2").performClick()
        compose.onNodeWithTag("new-task-project:first/p1").assertIsDisplayed()
        compose.onNodeWithTag("new-task-more").assertExists()
        compose.runOnIdle { back!!.onBackPressed() }
        compose.runOnIdle { back!!.onBackPressed() }
        compose.onNodeWithTag("group-new-task:project:first/p2").performClick()
        compose.runOnIdle { assertEquals(4, expanded) }
        compose.onNodeWithTag("new-task-hint").assertDoesNotExist()
        compose.onNodeWithTag("new-task-start").assertIsNotEnabled()
        compose.onNodeWithTag("new-task-input").performTextInput("清理脚本")
        compose.onNodeWithTag("new-task-start").performClick()
        compose.runOnIdle { assertEquals(listOf("清理脚本" to ProjectPick.Existing(workspaces[1])), started) }
    }

    /** 从「所有会话」点加号回来：输入框展开一次，收起后不会自己再展开。 */
    @Test fun aRequestFromAllSessionsOpensTheNewTaskOnce() {
        var request by mutableStateOf(true)
        render(
            openNewTask = { request },
            onNewTaskOpened = { request = false },
            newTask = { NewTaskState(project = ProjectPick.Existing(workspaces[1])) },
        )
        compose.onNodeWithTag("new-task").assertIsDisplayed()
        assertPinned("工具脚本", "开发电脑 E:/tools")
        compose.runOnIdle { assertEquals(false, request) }
        compose.onNodeWithTag("new-task-scrim").performClick()
        compose.onNodeWithTag("new-task").assertDoesNotExist()
    }

    /** 从「＋」进来时只能交给项目所在电脑上的 agent：选别的电脑上的会换掉项目。 */
    @Test fun aPinnedProjectOnlyOffersTheAgentsOnItsComputer() {
        var task by mutableStateOf(NewTaskState())
        render(
            agents = listOf(claude, AgentInfo("codex", "Codex")),
            others = listOf(laptop()),
            newTask = { task },
            onTargetProject = { _, workspace -> task = task.copy(project = ProjectPick.Existing(workspace)) },
        )
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("group:project:first/p2"))
        compose.onNodeWithTag("group-new-task:project:first/p2").performClick()
        compose.onNodeWithTag("new-task-agent").performClick()
        compose.onNodeWithTag("new-task-agent:first/codex").assertIsDisplayed()
        compose.onNodeWithTag("new-task-agent:second/claude-code").assertDoesNotExist()
    }

    /** 各组的「＋」在同一条竖线上，和项目名长短、有没有「今天 N 个结果」无关；电脑名再长，不同名的项目也不写它。 */
    @Test fun plusButtonsLineUpAndComputerNamesOnlyMarkSharedProjects() {
        val long = "DESKTOP-6P76P1G-WITH-A-VERY-LONG-NAME"
        val now = System.currentTimeMillis()

        fun ended(
            id: String,
            workspace: String,
            at: Long,
        ) = SessionSummary(id, workspaceId = workspace, title = id, updatedAt = at, lastTurn = LastTurn(TurnResult.COMPLETED, at))
        val other =
            HostSlice(
                "second",
                long,
                online,
                sessions = listOf(ended("same", "q1", now), ended("only", "q2", 1)),
                workspaces = listOf(Workspace("q1", "工具脚本", "D:/tools"), Workspace("q2", "club_manage", "D:/club")),
            )
        render(list = listOf(ended("tools", "p2", 3), ended("kite", "p1", 2)), attention = emptyMap(), others = listOf(other))
        val keys = listOf("second/q1", "first/p2", "first/p1", "second/q2").map { "project:$it" }
        val lefts =
            keys.map { key ->
                compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("group:$key"))
                compose
                    .onNodeWithTag("group-new-task:$key")
                    .fetchSemanticsNode()
                    .boundsInRoot.left
            }
        assertEquals(lefts.toString(), 1, lefts.distinct().size)
        // 两台电脑上都有「工具脚本」：写电脑名，太长时截断它，项目名写全
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("group:${keys[0]}"))
        compose.onNodeWithTag("group-note:${keys[0]}").assertTextEquals(long)
        val layout = mutableListOf<TextLayoutResult>()
        compose
            .onNodeWithTag("group-name:${keys[0]}")
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action!!(layout)
        assertEquals(false, layout.single().isLineEllipsized(0))
        // 只有一台电脑上有的项目不写电脑名
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("group:${keys[3]}"))
        compose.onNodeWithTag("group-note:${keys[3]}").assertDoesNotExist()
        save("home-shared-projects")
    }

    /** 没点加号：用上一次的项目。 */
    @Test fun startWithoutPlusUsesTheLastProject() {
        val started = mutableListOf<ProjectPick>()
        render(
            newTaskActions =
                NewTaskActions(
                    onStart = { _, pick ->
                        started += pick
                        true
                    },
                ),
        )
        compose.onNodeWithTag("home-new-session").performClick()
        compose.onNodeWithTag("new-task-input").performTextInput("看一下日志")
        compose.onNodeWithTag("new-task-start").performClick()
        compose.runOnIdle { assertEquals(listOf<ProjectPick>(ProjectPick.Existing(workspaces[0])), started) }
    }

    /**
     * 输入框最上面是最近用过的项目（画板 `NewTask`），按项目里最近有动静的会话排，默认选中的那个在里面；
     * 右边写电脑名和路径。点另一个项目就放进它。
     */
    @Test fun recentProjectsSitOnTopOfTheComposer() {
        val picks = mutableListOf<Pair<String, ProjectPick>>()
        render(newTaskActions = NewTaskActions(onChooseProject = { hostId, pick -> picks += hostId to pick }))
        compose.onNodeWithTag("home-new-session").performClick()
        compose.onNodeWithTag("new-task-project:first/p1").assertIsSelected()
        compose.onNodeWithTag("new-task-project:first/p2").assertIsNotSelected()
        compose.onNodeWithTag("new-task-where", useUnmergedTree = true).assertTextEquals("开发电脑 E:/Project/Kite")
        save("new-task-projects")
        compose.onNodeWithTag("new-task-project:first/p2").performClick()
        compose.runOnIdle { assertEquals(listOf("first" to ProjectPick.Existing(workspaces[1])), picks) }
    }

    /**
     * 「交给 …」原地展开 agent 列表，按电脑分组；没连上的电脑整组变灰、不能选。选了另一台电脑上的 agent，
     * 新任务就开在那台电脑上（由视图模型换）。
     */
    @Test fun agentListGroupsAgentsByComputer() {
        val chosen = mutableListOf<Pair<String, String>>()
        val codex = AgentInfo("codex", "Codex")
        render(
            agents = listOf(claude),
            others = listOf(laptop(), HostSlice("third", "实验室服务器", LinkStatus.Stopped, agents = listOf(codex))),
            newTaskActions = NewTaskActions(onChooseAgent = { hostId, agent -> chosen += hostId to agent }),
        )
        compose.onNodeWithTag("home-new-session").performClick()
        compose.onNodeWithTag("new-task-agent").assertTextContains("Claude Code", substring = true)
        compose.onNodeWithTag("new-task-agents").assertDoesNotExist()
        compose.onNodeWithTag("new-task-agent").performClick()
        compose.onNodeWithTag("new-task-agents").assertIsDisplayed()
        compose.onNodeWithTag("new-task-agent:first/claude-code").assertIsSelected()
        compose.onNodeWithTag("new-task-agent:third/codex").assertIsNotEnabled()
        save("new-task-agents")
        // 返回键先收起列表，输入框还在
        compose.runOnIdle { back!!.onBackPressed() }
        compose.onNodeWithTag("new-task-agents").assertDoesNotExist()
        compose.onNodeWithTag("new-task").assertIsDisplayed()
        compose.onNodeWithTag("new-task-agent").performClick()
        compose.onNodeWithTag("new-task-agent:second/claude-code").performClick()
        compose.onNodeWithTag("new-task-agents").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("second" to "claude-code"), chosen) }
    }

    /**
     * 「更多」升起「放进哪个项目」（画板 `NewTaskMore`）：连上的电脑按组列出项目，可以搜；选了另一台电脑上的项目就放进它。
     * 下面是新建项目和用已有的文件夹，进现有的创建／导入流程。
     */
    @Test fun moreSheetListsProjectsOfEveryComputer() {
        val picks = mutableListOf<Pair<String, ProjectPick>>()
        val modes = mutableListOf<ProjectMode>()
        val notes = Workspace("w9", "周报", "/home/me/notes")
        render(
            agents = listOf(claude.copy(capabilities = AgentCapabilities(workspaces = true, directories = true))),
            others = listOf(laptop().copy(workspaces = listOf(notes))),
            newTaskActions = NewTaskActions(onChooseProject = { hostId, pick -> picks += hostId to pick }),
            onProject = { modes += it },
        )
        compose.onNodeWithTag("home-new-session").performClick()
        compose.onNodeWithTag("new-task-more").performClick()
        compose.onNodeWithTag("new-task-more-sheet").assertIsDisplayed()
        compose.onNodeWithTag("new-task-more:first/p1").assertIsSelected()
        compose.onNodeWithTag("new-task-more:second/w9").assertIsDisplayed()
        save("new-task-more")
        // 搜路径
        compose.onNodeWithTag("new-task-search").performTextInput("notes")
        compose.onNodeWithTag("new-task-more:first/p1").assertDoesNotExist()
        compose.onNodeWithTag("new-task-more:second/w9").performClick()
        compose.onNodeWithTag("new-task-more-sheet").assertDoesNotExist()
        compose.onNodeWithTag("new-task").assertIsDisplayed()
        compose.onNodeWithTag("new-task-more").performClick()
        compose.onNodeWithTag("new-task-use-folder").performClick()
        compose.onNodeWithTag("new-task-more").performClick()
        compose.onNodeWithTag("new-task-create-project").performClick()
        // 返回键只收起单子
        compose.onNodeWithTag("new-task-more").performClick()
        compose.runOnIdle { back!!.onBackPressed() }
        compose.onNodeWithTag("new-task-more-sheet").assertDoesNotExist()
        compose.onNodeWithTag("new-task").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(listOf("second" to ProjectPick.Existing(notes)), picks)
            assertEquals(listOf(ProjectMode.IMPORT, ProjectMode.CREATE), modes)
        }
    }

    /** agent 不能浏览电脑上的目录时，单子里没有新建项目和用已有的文件夹。 */
    @Test fun moreSheetHidesFoldersWithoutDirectoryAccess() {
        render(agents = listOf(claude))
        compose.onNodeWithTag("home-new-session").performClick()
        compose.onNodeWithTag("new-task-more").performClick()
        compose.onNodeWithTag("new-task-more:none").assertIsDisplayed()
        compose.onNodeWithTag("new-task-create-project").assertDoesNotExist()
        compose.onNodeWithTag("new-task-use-folder").assertDoesNotExist()
    }

    /** agent 支持思考强度时，模型和审批方式旁边多一个思考强度。 */
    @Test fun thinkingLevelIsOfferedWhenTheAgentSupportsIt() {
        val levels = mutableListOf<String>()
        render(
            newTask = {
                NewTaskState(
                    agentThinking = true,
                    thinkingLevels = ThinkingLevelList("medium", listOf(ThinkingLevel("medium", "Medium"), ThinkingLevel("high", "High"))),
                )
            },
            newTaskActions = NewTaskActions(onChooseThinking = { levels += it }),
        )
        compose.onNodeWithTag("home-new-session").performClick()
        compose.hideKeyboard(view!!)
        compose.onNodeWithTag("new-task-thinking").performClick()
        compose.onNodeWithTag("new-task-thinking:high").performClick()
        compose.runOnIdle { assertEquals(listOf("high"), levels) }
    }

    /** 会话没能创建：留在首页，提示原因，写的字还在。 */
    @Test fun createFailureIsShownInTheComposer() {
        render(newTask = { NewTaskState(error = CreateError.OFFLINE) })
        compose.onNodeWithTag("home-new-session").performClick()
        compose.onNodeWithTag("new-task-error").assertIsDisplayed()
    }

    /** 只有一台电脑、又没连上：最上面写原因，不能开新任务，上次的会话还在。 */
    @Test fun disconnectedHostCannotCreateSessionButRetainsCachedConversations() {
        render(offline = true, others = emptyList())
        compose.onNodeWithTag("home-new-session").assertIsNotEnabled()
        compose.onNodeWithTag("home-status:first").assertIsDisplayed()
        compose.onNodeWithText("检查连接恢复逻辑").assertIsDisplayed()
        compose.onNodeWithTag("home-list").performScrollToNode(hasText("清理临时目录"))
    }

    /** 项目已经定了：写着它的名字和位置，没有可选的项目和「更多」。 */
    private fun assertPinned(
        name: String,
        where: String,
    ) {
        compose.onNodeWithTag("new-task-pinned").assertTextEquals(name)
        compose.onNodeWithTag("new-task-where").assertTextEquals(where)
        compose.onNodeWithTag("new-task-project:first/p1").assertDoesNotExist()
        compose.onNodeWithTag("new-task-project:first/p2").assertDoesNotExist()
        compose.onNodeWithTag("new-task-more").assertDoesNotExist()
    }

    /** 收起的新任务输入框里的文字。它被合并进了整条输入框的按钮语义，要在未合并的树里找。 */
    private fun barText() = compose.onNodeWithTag("home-new-session-text", useUnmergedTree = true)

    private val claude = AgentInfo("claude-code", "Claude Code")

    /** 第二台电脑「笔记本」：一个正在做的会话，[waiting] 时再加一个停在审批上的。 */
    private fun laptop(
        status: LinkStatus = online,
        waiting: Boolean = false,
    ): HostSlice {
        val running = SessionSummary("note", title = "整理周报", status = SessionStatus.RUNNING, updatedAt = 6)
        val wait = SessionSummary("note-wait", title = "发布周报", status = SessionStatus.WAITING, updatedAt = 7)
        return HostSlice(
            "second",
            "笔记本",
            status,
            sessions = if (waiting) listOf(running, wait) else listOf(running),
            pending = if (waiting) mapOf("note-wait" to shell.copy(attentionId = "a-note", sessionId = "note-wait")) else emptyMap(),
            agents = listOf(claude),
        )
    }

    private fun render(
        offline: Boolean = false,
        list: List<SessionSummary> = sessions,
        attention: Map<String, Attention> = mapOf("waiting" to shell, "asking" to ask),
        onAllSessions: () -> Unit = {},
        grouping: HomeGrouping = HomeGrouping.PROJECT,
        actions: AttentionCardActions = AttentionCardActions(),
        hostActions: ((String) -> AttentionCardActions)? = null,
        onSession: (String) -> Unit = {},
        onSessionOnHost: ((String, String) -> Unit)? = null,
        onFilter: (String?) -> Unit = {},
        filter: String? = null,
        onGrouping: (HomeGrouping) -> Unit = {},
        newTask: () -> NewTaskState = { NewTaskState() },
        newTaskProject: () -> ProjectPick = { ProjectPick.Existing(workspaces[0]) },
        newTaskActions: NewTaskActions = NewTaskActions(),
        onTargetProject: (String, Workspace) -> Unit = { _, _ -> },
        openNewTask: () -> Boolean = { false },
        onNewTaskOpened: () -> Unit = {},
        onProject: (ProjectMode) -> Unit = {},
        onSettings: () -> Unit = {},
        agents: List<AgentInfo> = emptyList(),
        // 其他电脑；默认还有一台连上了、没有会话的
        others: List<HostSlice> = listOf(HostSlice("second", "笔记本", online)),
        unread: Set<String> = emptySet(),
        reconnect: ReconnectLine? = null,
        onDismissReconnect: () -> Unit = {},
        drafts: Map<String, String> = emptyMap(),
    ) {
        val first =
            HostSlice(
                "first",
                "开发电脑",
                if (offline) LinkStatus.Stopped else online,
                sessions = list,
                pending = attention,
                agents = agents,
                workspaces = workspaces,
                unread = unread,
                drafts = drafts,
                reconnect = reconnect,
            )
        val state = HomeState(listOf(first) + others, filter = filter, grouping = grouping, taskHost = "first")
        compose.setContent {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            view = LocalView.current
            KiteTheme {
                HomeContent(
                    state = state,
                    newTask = newTask(),
                    defaultProject = newTaskProject(),
                    newTaskActions = newTaskActions,
                    onProject = onProject,
                    navigation =
                        HomeNavigation(
                            onOpenSession = onSessionOnHost ?: { _, id -> onSession(id) },
                            onOpenAttention = { _, _ -> },
                            onRepair = { _, _ -> },
                            onRetry = {},
                            onOpenSettings = onSettings,
                            onOpenAllSessions = onAllSessions,
                        ),
                    attentionActions = hostActions ?: { actions },
                    onGrouping = onGrouping,
                    onFilter = onFilter,
                    onTargetProject = onTargetProject,
                    openNewTask = openNewTask(),
                    onNewTaskOpened = onNewTaskOpened,
                    onDismissReconnect = onDismissReconnect,
                )
            }
        }
    }

    private fun renderAll(
        list: List<SessionSummary>,
        others: List<HostSlice> = emptyList(),
        onSession: (String, String) -> Unit = { _, _ -> },
        onNewTask: (String, Workspace) -> Unit = { _, _ -> },
    ) {
        val state = HomeState(listOf(HostSlice("first", "开发电脑", online, sessions = list, workspaces = workspaces)) + others)
        compose.setContent {
            KiteTheme { AllSessionsContent(state, onBack = {}, onOpenSession = onSession, onNewTask = onNewTask) }
        }
    }

    private fun text(id: Int) = context.getString(id)

    private fun save(name: String) {
        compose.waitForIdle()
        val directory = File(context.getExternalFilesDir(null), "visual-verification").apply { mkdirs() }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
