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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import io.github.qianyeeew.kite.R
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
import io.github.qianyeeew.kite.data.api.TurnResult
import io.github.qianyeeew.kite.data.api.Workspace
import io.github.qianyeeew.kite.data.host.HostAddress
import io.github.qianyeeew.kite.data.live.LinkStatus
import io.github.qianyeeew.kite.ui.attention.AttentionCardActions
import io.github.qianyeeew.kite.ui.attention.HOME_TICKET_COUNTER_TAG
import io.github.qianyeeew.kite.ui.attention.HOME_TICKET_OPEN_TAG
import io.github.qianyeeew.kite.ui.common.COVER_TAG
import io.github.qianyeeew.kite.ui.common.KEYBOARD_PANEL_TAG
import io.github.qianyeeew.kite.ui.common.SECTION_BAND_TAG
import io.github.qianyeeew.kite.ui.hosts.HostRow
import io.github.qianyeeew.kite.ui.sessions.AllSessionsContent
import io.github.qianyeeew.kite.ui.sessions.CreateError
import io.github.qianyeeew.kite.ui.sessions.HOME_ALL_SESSIONS_TAG
import io.github.qianyeeew.kite.ui.sessions.HOME_NEXT_TAG
import io.github.qianyeeew.kite.ui.sessions.HOME_WAITING_TAG
import io.github.qianyeeew.kite.ui.sessions.HomeGrouping
import io.github.qianyeeew.kite.ui.sessions.NewTaskActions
import io.github.qianyeeew.kite.ui.sessions.NewTaskState
import io.github.qianyeeew.kite.ui.sessions.ProjectMode
import io.github.qianyeeew.kite.ui.sessions.ProjectPick
import io.github.qianyeeew.kite.ui.sessions.ReconnectLine
import io.github.qianyeeew.kite.ui.sessions.SessionListContent
import io.github.qianyeeew.kite.ui.sessions.SessionListNavigation
import io.github.qianyeeew.kite.ui.sessions.SessionListState
import io.github.qianyeeew.kite.ui.sessions.homeSections
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File

/** 首页（设计规格「首页的排列」）：等你、正在做、最近结果三段，所有会话，「⋯」菜单、电脑切换、新任务。 */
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
        compose.onNodeWithTag(HOME_TICKET_COUNTER_TAG).assertIsDisplayed()
        compose.onNodeWithTag(HOME_NEXT_TAG).assertTextEquals(context.getString(R.string.home_ticket_next, "导入旧笔记"))
        compose.onNodeWithText("要保留旧笔记原来的时间戳吗？").assertDoesNotExist()
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("running:working"))
        compose.onNodeWithText(text(R.string.home_section_running)).assertIsDisplayed()
        compose.onNodeWithTag("running:working").assertIsDisplayed()
        // 正在做的会话不在最近结果里重复出现
        compose.onNodeWithTag("recent:working").assertDoesNotExist()
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag(SECTION_BAND_TAG))
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("recent:tools"))
        compose.onNodeWithText(text(R.string.home_section_recent)).assertIsDisplayed()
        compose.onNodeWithText("工具脚本").assertIsDisplayed()
        // M3 T5：会话标题开头的 Markdown 标记不显示
        compose.onNodeWithText("解释 Markdown 渲染流程").assertIsDisplayed()
        compose.onNodeWithText("## 解释 Markdown 渲染流程").assertDoesNotExist()
        save("home")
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
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("recent:tools"))
        compose.onNodeWithText("Markdown 先解析成语法树，再逐块渲染。").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.turn_failed_reason, "rate limited")).assertIsDisplayed()
    }

    /** 断线前还在运行的会话：回到最近结果，写「结果待确认」，「正在做」不显示。 */
    @Test fun offlineRunningSessionIsUnconfirmed() {
        render(offline = true)
        compose.onNodeWithText(text(R.string.home_section_running)).assertDoesNotExist()
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("recent:working"))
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
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("running:working"))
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
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("group-more:project:p1"))
        compose.onNodeWithTag("group-more:project:p1").assertTextEquals(context.getString(R.string.home_group_more, 2)).performClick()
        compose.onNodeWithTag("recent:more-3").assertDoesNotExist()
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag(HOME_ALL_SESSIONS_TAG))
        compose.onNodeWithTag(HOME_ALL_SESSIONS_TAG).performClick()
        compose.runOnIdle { assertEquals(2, all) }
        save("home-more-results")
    }

    /** 按时间时不分组，行里带项目胶囊。 */
    @Test fun byTimeShowsTheProjectInTheRow() {
        render(grouping = HomeGrouping.TIME)
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("recent:tools"))
        compose.onNodeWithText("工具脚本").assertIsDisplayed()
        compose.onNodeWithTag("group:project:p2").assertDoesNotExist()
    }

    /** 所有会话：按项目分组，第一组展开，其余折叠；正在做的前面有小点；「显示更早的」列出其余的；「＋」在这个项目里开新任务。 */
    @Test fun allSessionsGroupsByProjectAndFolds() {
        val opened = mutableListOf<String>()
        val started = mutableListOf<Workspace>()
        val many =
            (1..6).map {
                SessionSummary("old-$it", workspaceId = "p2", title = "旧任务 $it", updatedAt = -it.toLong())
            }
        renderAll(list = sessions + many, onSession = { opened += it }, onNewTask = { started += it })
        // 最近有动静的是 p1（waiting 的 updatedAt 最大），展开；p2 折叠
        compose.onNodeWithTag("all:waiting").assertIsDisplayed()
        compose.onNodeWithTag("all:working").assertIsDisplayed()
        compose.onNodeWithTag("all:tools").assertDoesNotExist()
        save("all-sessions")
        compose.onNodeWithTag("all-sessions-list").performScrollToNode(hasTestTag("all-group:project:p2"))
        compose.onNodeWithText("工具脚本").performClick()
        compose.onNodeWithTag("all-sessions-list").performScrollToNode(hasTestTag("all-earlier:project:p2"))
        compose.onNodeWithTag("all-earlier:project:p2").performClick()
        compose.onNodeWithTag("all-sessions-list").performScrollToNode(hasTestTag("all:old-6"))
        compose.onNodeWithTag("all:old-6").performClick()
        compose.onNodeWithTag("all-sessions-list").performScrollToNode(hasTestTag("all-new-task:project:p2"))
        compose.onNodeWithTag("all-new-task:project:p2").performClick()
        compose.runOnIdle {
            assertEquals(listOf("old-6"), opened)
            assertEquals(listOf(workspaces[1]), started)
        }
    }

    /** 多台电脑时从左上角的菜单切换（用户确认：首页直接显示上次用的那台）。 */
    @Test fun hostMenuSwitchesComputer() {
        var switched = ""
        render(onSwitch = { switched = it })
        compose.onNodeWithTag("home-host").performClick()
        compose.onNodeWithTag("home-host:second").performClick()
        compose.runOnIdle { assertEquals("second", switched) }
    }

    /** 电脑列表在顶栏下面原地展开，其余内容盖一层底色：点被盖住的内容只是收起，不会打开它（设计规格 6.10）。 */
    @Test fun hostListExpandsInPlaceAndTheRestOnlyCollapsesIt() {
        val opened = mutableListOf<String>()
        render(onSession = { opened += it })
        compose.onNodeWithTag("home-host").performClick()
        compose.onNodeWithTag("home-host-panel").assertIsDisplayed()
        compose.onNodeWithTag("home-host:first").assertIsSelected()
        save("host-panel")
        compose.onAllNodesWithTag(COVER_TAG)[0].performClick()
        compose.onNodeWithTag("home-host-panel").assertDoesNotExist()
        compose.onAllNodesWithTag(COVER_TAG).assertCountEquals(0)
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("running:working"))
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
        render(onSettings = { settings++ }, hosts = listOf(HostRow("first", "开发电脑", null, online)))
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

    /** 收起的输入框下面也有模型和审批方式：点了直接打开面板，不先进入输入。 */
    @Test fun optionsUnderTheCollapsedBarOpenThePanel() {
        render(
            newTask = {
                NewTaskState(
                    presets = PermissionPresetList("read-only", listOf(PermissionPreset("read-only", "r"))),
                    models = ModelList(ModelRef("p", "m1"), listOf(ModelOption("p", "来源", "m1", "模型一"))),
                )
            },
        )
        compose.onNodeWithTag("new-task").assertDoesNotExist()
        compose.onNodeWithTag("new-task-preset").performClick()
        compose.onNodeWithTag("new-task").assertIsDisplayed()
        compose.onNodeWithTag(KEYBOARD_PANEL_TAG).assertIsDisplayed()
        // 没点输入框：占位文字还在
        compose.onNodeWithTag("new-task-hint", useUnmergedTree = true).assertIsDisplayed()
    }

    /** 落地方案 B2：没看过的结果标题加粗、标为「未读」，但不挪到前面。 */
    @Test fun unreadResultsAreMarkedButNotMoved() {
        render(unread = setOf("tools"))
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("recent:tools"))
        compose
            .onNode(
                hasAnyAncestor(hasTestTag("recent:tools")) and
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
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("recent:tools"))
        compose
            .onNodeWithTag(
                "recent-line:tools",
                useUnmergedTree = true,
            ).assertTextEquals(context.getString(R.string.recent_draft, "再清一遍日志"))
    }

    /** 重连提示在卡片下面；用户滑动列表后消失（设计规格 7.1）。 */
    @Test fun reconnectNoticeShowsAndScrollingDismissesIt() {
        var dismissed = 0
        render(reconnect = ReconnectLine(offlineMillis = 2 * 3_600_000L, results = 2), onDismissReconnect = { dismissed++ })
        compose.onNodeWithTag("home-reconnect").assertTextContains(context.getString(R.string.home_reconnected, "2 小时", 2))
        save("reconnect")
        compose.runOnIdle { assertEquals(0, dismissed) }
        compose.onNodeWithTag("home-list").performTouchInput { swipeUp() }
        compose.runOnIdle { assertEquals(1, dismissed) }
    }

    /** 有问题的电脑在菜单里带短状态，点了不切换，进它的详情页；最后一行「电脑与设置」（设计规格 7.7）。 */
    @Test fun hostMenuSendsProblemComputersToTheirPage() {
        var switched = ""
        var detail = ""
        var settings = 0
        render(onSwitch = { switched = it }, onHostDetail = { detail = it }, onSettings = { settings++ })
        compose.onNodeWithTag("home-host").performClick()
        compose.onNodeWithText(text(R.string.host_menu_rejected)).assertIsDisplayed()
        compose.onNodeWithTag("home-host:third").performClick()
        compose.onNodeWithTag("home-host").performClick()
        compose.onNodeWithTag("home-computers-settings").performClick()
        compose.runOnIdle {
            assertEquals("", switched)
            assertEquals("third", detail)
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
     * 点项目组名右边的加号：输入框提示「在 <项目> 工作区新建任务」；点输入框提示消失，写好后建在这个项目里。
     * 没点加号时用上一次的项目；返回键取消这次的项目。
     */
    @Test fun plusOnAProjectGroupTargetsThatProject() {
        val started = mutableListOf<Pair<String, ProjectPick>>()
        var task by mutableStateOf(NewTaskState())
        render(
            newTask = { task },
            newTaskActions =
                NewTaskActions(
                    onChooseProject = { task = task.copy(project = it) },
                    onClearProject = { task = task.copy(project = null) },
                    onStart = { text, pick ->
                        started += text to pick
                        true
                    },
                ),
        )
        barText().assertTextEquals(text(R.string.home_new_task))
        compose.onNodeWithTag("home-list").performScrollToNode(hasTestTag("group:project:p2"))
        compose.onNodeWithTag("group-new-task:project:p2").performClick()
        barText().assertTextEquals(context.getString(R.string.new_task_in_project, "工具脚本"))
        // 返回键取消，再点一次加号
        compose.runOnIdle { back!!.onBackPressed() }
        barText().assertTextEquals(text(R.string.home_new_task))
        compose.onNodeWithTag("group-new-task:project:p2").performClick()
        save("new-task-target")
        compose.onNodeWithTag("home-new-session").performClick()
        compose.onNodeWithTag("new-task-input").performClick()
        compose.onNodeWithTag("new-task-hint").assertDoesNotExist()
        compose.onNodeWithTag("new-task-start").assertIsNotEnabled()
        compose.onNodeWithTag("new-task-input").performTextInput("清理脚本")
        compose.onNodeWithTag("new-task-start").performClick()
        compose.runOnIdle { assertEquals(listOf("清理脚本" to ProjectPick.Existing(workspaces[1])), started) }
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

    /** 「⋯」里的新建项目和导入已有项目进入现有的创建／导入流程。 */
    @Test fun moreMenuOffersCreateAndImport() {
        val modes = mutableListOf<ProjectMode>()
        render(onProject = { modes += it })
        compose.onNodeWithTag("home-more").performClick()
        compose.onNodeWithTag("home-project-import").performClick()
        compose.onNodeWithTag("home-more").performClick()
        compose.onNodeWithTag("home-project-create").performClick()
        compose.runOnIdle { assertEquals(listOf(ProjectMode.IMPORT, ProjectMode.CREATE), modes) }
    }

    /** 会话没能创建：留在首页，提示原因，写的字还在。 */
    @Test fun createFailureIsShownInTheComposer() {
        render(newTask = { NewTaskState(error = CreateError.OFFLINE) })
        compose.onNodeWithTag("home-new-session").performClick()
        compose.onNodeWithTag("new-task-error").assertIsDisplayed()
    }

    @Test fun disconnectedHostCannotCreateSessionButRetainsCachedConversations() {
        render(offline = true)
        compose.onNodeWithTag("home-new-session").assertIsNotEnabled()
        compose.onNodeWithTag("home-status").assertIsDisplayed()
        compose.onNodeWithText("检查连接恢复逻辑").assertIsDisplayed()
        compose.onNodeWithTag("home-list").performScrollToNode(hasText("清理临时目录"))
    }

    /** 收起的新任务输入框里的文字。它被合并进了整条输入框的按钮语义，要在未合并的树里找。 */
    private fun barText() = compose.onNodeWithTag("home-new-session-text", useUnmergedTree = true)

    private fun render(
        offline: Boolean = false,
        list: List<SessionSummary> = sessions,
        attention: Map<String, Attention> = mapOf("waiting" to shell, "asking" to ask),
        onAllSessions: () -> Unit = {},
        grouping: HomeGrouping = HomeGrouping.PROJECT,
        actions: AttentionCardActions = AttentionCardActions(),
        onSession: (String) -> Unit = {},
        onSwitch: (String) -> Unit = {},
        onGrouping: (HomeGrouping) -> Unit = {},
        newTask: () -> NewTaskState = { NewTaskState() },
        newTaskProject: () -> ProjectPick = { ProjectPick.Existing(workspaces[0]) },
        newTaskActions: NewTaskActions = NewTaskActions(),
        onProject: (ProjectMode) -> Unit = {},
        onHostDetail: (String) -> Unit = {},
        onSettings: () -> Unit = {},
        hosts: List<HostRow> =
            listOf(
                HostRow("first", "开发电脑", null, online),
                HostRow("second", "笔记本", null, LinkStatus.Stopped),
                HostRow("third", "实验室服务器", null, LinkStatus.FingerprintMismatch),
            ),
        unread: Set<String> = emptySet(),
        reconnect: ReconnectLine? = null,
        onDismissReconnect: () -> Unit = {},
        drafts: Map<String, String> = emptyMap(),
    ) {
        val state =
            SessionListState(
                hostName = "开发电脑",
                status = if (offline) LinkStatus.Stopped else online,
                sessions = list,
                sections =
                    homeSections(list, emptyList(), online = !offline, unread = unread) {
                        attention[it.sessionId]
                    },
                workspaces = workspaces,
                grouping = grouping,
                hostId = "first",
                reconnect = reconnect,
                drafts = drafts,
            )
        compose.setContent {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            view = LocalView.current
            KiteTheme {
                SessionListContent(
                    state = state,
                    newTask = newTask(),
                    defaultProject = newTaskProject(),
                    newTaskActions = newTaskActions,
                    onProject = onProject,
                    navigation =
                        SessionListNavigation(
                            onBack = null,
                            onOpenSession = onSession,
                            onOpenAttention = {},
                            onManageHost = {},
                            onAddHost = {},
                            onRepair = {},
                            onRetry = {},
                            onOpenSettings = onSettings,
                            hosts = hosts,
                            onSwitchHost = onSwitch,
                            onOpenHostDetail = onHostDetail,
                            onOpenAllSessions = onAllSessions,
                        ),
                    attentionActions = actions,
                    onGrouping = onGrouping,
                    onDismissReconnect = onDismissReconnect,
                )
            }
        }
    }

    private fun renderAll(
        list: List<SessionSummary>,
        onSession: (String) -> Unit = {},
        onNewTask: (Workspace) -> Unit = {},
    ) {
        val state =
            SessionListState(
                hostName = "开发电脑",
                status = online,
                sessions = list,
                sections = homeSections(list, emptyList()) { null },
                workspaces = workspaces,
                hostId = "first",
            )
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
