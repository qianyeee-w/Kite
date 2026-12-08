package io.github.qianyeeew.kite.ui

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.Approval
import io.github.qianyeeew.kite.data.api.ApprovalDecision
import io.github.qianyeeew.kite.data.api.Attention
import io.github.qianyeeew.kite.data.api.AttentionKind
import io.github.qianyeeew.kite.data.api.Message
import io.github.qianyeeew.kite.data.api.MessageRole
import io.github.qianyeeew.kite.data.api.Question
import io.github.qianyeeew.kite.data.api.QuestionOption
import io.github.qianyeeew.kite.data.api.QuestionSet
import io.github.qianyeeew.kite.data.api.SessionStatus
import io.github.qianyeeew.kite.data.api.TextPart
import io.github.qianyeeew.kite.data.api.ToolPart
import io.github.qianyeeew.kite.data.api.ToolStatus
import io.github.qianyeeew.kite.data.attention.AnswerForm
import io.github.qianyeeew.kite.data.attention.QuestionDraft
import io.github.qianyeeew.kite.data.host.HostAddress
import io.github.qianyeeew.kite.data.live.LinkStatus
import io.github.qianyeeew.kite.ui.attention.ALLOW_ALWAYS_CONFIRM_TAG
import io.github.qianyeeew.kite.ui.attention.ALLOW_ALWAYS_TAG
import io.github.qianyeeew.kite.ui.attention.APPROVAL_TARGET_SCROLL_TAG
import io.github.qianyeeew.kite.ui.attention.ATTENTION_COLLAPSED_TAG
import io.github.qianyeeew.kite.ui.attention.ATTENTION_COLLAPSE_TAG
import io.github.qianyeeew.kite.ui.attention.AttentionCard
import io.github.qianyeeew.kite.ui.attention.AttentionCardActions
import io.github.qianyeeew.kite.ui.attention.AttentionPageContent
import io.github.qianyeeew.kite.ui.attention.AttentionPageState
import io.github.qianyeeew.kite.ui.attention.AttentionUi
import io.github.qianyeeew.kite.ui.attention.CHANGE_PREVIEW_TAG
import io.github.qianyeeew.kite.ui.attention.DANGER_HINTS_TAG
import io.github.qianyeeew.kite.ui.attention.PREVIEW_ALL_TAG
import io.github.qianyeeew.kite.ui.attention.Resolution
import io.github.qianyeeew.kite.ui.chat.ChatActions
import io.github.qianyeeew.kite.ui.chat.ChatContent
import io.github.qianyeeew.kite.ui.chat.ChatItem
import io.github.qianyeeew.kite.ui.chat.Picker
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** 审批和提问的卡片（m2-android.md 3.5）。 */
@RunWith(AndroidJUnit4::class)
class AttentionCardUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun approvalOffersOnlyAllowAndRejectForThisRequest() {
        val decisions = mutableListOf<Boolean>()
        val attention =
            Attention(
                "a1",
                "s1",
                AttentionKind.APPROVAL,
                approval = Approval("bash", "需要更高的权限", "运行命令：npm test", JsonObject(mapOf("command" to JsonPrimitive("npm test")))),
                createdAt = 0,
            )
        compose.setContent {
            KiteTheme {
                AttentionCard(
                    attention,
                    AttentionUi(),
                    AttentionCardActions(onDecide = {
                        _,
                        allow,
                        ->
                        decisions += allow != ApprovalDecision.REJECT
                    }),
                    cwd = "~/code/app",
                )
            }
        }
        compose.onNodeWithText(text(R.string.attention_run)).assertExists()
        compose.onNodeWithTag("approval-target").assertTextEquals("npm test")
        compose.onNodeWithText(context.getString(R.string.attention_in_dir, "~/code/app")).assertExists()
        // DSH 的审批只对当前这一个请求有效，没有「以后都允许」（spec-v1、protocol.md 5.3）
        val labels =
            compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().mapNotNull { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
            }
        assertEquals(setOf(text(R.string.attention_reject), text(R.string.attention_allow)), labels.toSet())

        compose.onNodeWithText(text(R.string.attention_reject)).performClick()
        compose.onNodeWithText(text(R.string.attention_allow)).performClick()
        assertEquals(listOf(false, true), decisions)
    }

    /** host 的 agent 提供「以后都允许」（protocol.md 5.3）：点了先确认一次，确认后才回答（用户的决定）；取消不回答。 */
    @Test
    fun allowAlwaysIsOfferedOnlyWhenTheAgentDoesAndAsksForConfirmation() {
        val decisions = mutableListOf<ApprovalDecision>()
        val attention =
            Attention(
                "a2",
                "s1",
                AttentionKind.APPROVAL,
                approval =
                    Approval(
                        "bash",
                        "要运行一条命令",
                        "运行命令：rm -rf build",
                        JsonObject(mapOf("command" to JsonPrimitive("rm -rf build"))),
                        choices = listOf("allow", "allow-always", "reject"),
                    ),
                createdAt = 0,
            )
        compose.setContent {
            KiteTheme { AttentionCard(attention, AttentionUi(), AttentionCardActions(onDecide = { _, d -> decisions += d })) }
        }
        compose.onNodeWithTag(ALLOW_ALWAYS_TAG).performClick()
        compose.onNodeWithText(text(R.string.attention_allow_always_title)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.action_cancel)).performClick()
        compose.runOnIdle { assertEquals(emptyList<ApprovalDecision>(), decisions) }
        compose.onNodeWithTag(ALLOW_ALWAYS_TAG).performClick()
        compose.onNodeWithTag(ALLOW_ALWAYS_CONFIRM_TAG).performClick()
        compose.runOnIdle { assertEquals(listOf(ApprovalDecision.ALLOW_ALWAYS), decisions) }
    }

    @Test
    fun singleAndMultipleChoiceQuestions() {
        val single = Question("q1", "用哪种方案？", "选择", listOf(QuestionOption("方案A", "快"), QuestionOption("方案B")))
        val multi = Question("q2", "要哪些功能？", options = listOf(QuestionOption("甲"), QuestionOption("乙")), multiSelect = true)
        val attention = Attention("a2", "s1", AttentionKind.QUESTION, question = QuestionSet(listOf(single, multi)), createdAt = 0)
        var drafts by mutableStateOf(mapOf<String, QuestionDraft>())
        var submitted = 0
        compose.setContent {
            KiteTheme {
                AttentionCard(
                    attention,
                    AttentionUi(drafts = drafts),
                    AttentionCardActions(
                        onToggle = { _, q, label ->
                            val question = if (q == "q1") single else multi
                            drafts = drafts + (q to AnswerForm.toggle(question, drafts[q] ?: QuestionDraft(), label))
                        },
                        onSubmit = { submitted++ },
                    ),
                )
            }
        }
        // 多个问题时每题前面写第几题，问题的小标题照旧
        compose.onNodeWithTag("question-position-q1", useUnmergedTree = true).assertTextEquals("1 / 2")
        compose.onNodeWithTag("question-position-q2", useUnmergedTree = true).assertTextEquals("2 / 2")
        compose.onNodeWithText("选择").assertExists()
        compose.onNodeWithText("方案A").performClick()
        compose.onNodeWithText("方案B").performClick()
        compose.onNodeWithText("甲").performClick()
        compose.onNodeWithText("乙").performClick()
        assertEquals(listOf("方案B"), drafts["q1"]?.selected)
        assertEquals(listOf("甲", "乙"), drafts["q2"]?.selected)
        compose.onNodeWithTag("attention-answer").performClick()
        assertEquals(1, submitted)
        // 多个问题时每题下面有自己写的输入框
        assertEquals(2, compose.onAllNodesWithContentDescription(text(R.string.attention_custom_hint)).fetchSemanticsNodes().size)
        // 选中状态体现在无障碍信息中（单选是 selected，多选是 toggle）
        compose.onNodeWithText("方案B", useUnmergedTree = false).assertIsSelected()
        compose.onNodeWithText("甲").assertIsOn()
        compose.onNodeWithText("乙").performClick()
        compose.onNodeWithText("乙").assertIsOff()
    }

    @Test
    fun standalonePageShowsTheRightState() {
        val attention = Attention("a1", "sub-1", AttentionKind.APPROVAL, approval = Approval("bash", "需要运行 ls", "运行命令：ls"), createdAt = 0)
        var state by mutableStateOf(AttentionPageState(link = online, attention = attention, pending = true))
        var opened: String? = null
        compose.setContent {
            KiteTheme { AttentionPageContent(state, AttentionCardActions(), onBack = {}, onOpenSession = { opened = it }) }
        }
        // 插件没找到对应的工具调用（没有 input）时显示审批的 reason
        compose.onNodeWithText("需要运行 ls").assertExists()
        // 子代理的事项不在会话列表中：没有「打开会话」
        compose.onNodeWithText(text(R.string.attention_open_session)).assertDoesNotExist()

        state = state.copy(pending = false, ui = AttentionUi(resolution = Resolution.ELSEWHERE))
        compose.onNodeWithText(text(R.string.attention_done_elsewhere)).assertExists()
        compose.onNodeWithText(text(R.string.attention_allow)).assertDoesNotExist()

        state = AttentionPageState(link = online, attention = attention.copy(sessionId = "s1"), pending = false, sessionKnown = true)
        compose.onNodeWithText(text(R.string.attention_done_elsewhere)).assertExists()
        compose.onNodeWithText(text(R.string.attention_open_session)).performClick()
        assertEquals("s1", opened)

        state = AttentionPageState(link = online)
        compose.onNodeWithText(text(R.string.attention_not_found)).assertExists()
        state = AttentionPageState(link = LinkStatus.Connecting)
        compose.onNodeWithText(text(R.string.attention_waiting_connection)).assertExists()
    }

    /** 只有一个问题而且是单选：点选项就是回答，没有「回答」按钮（设计规格 7.5）。 */
    @Test
    fun singleChoiceAnswersOnTap() {
        val attention =
            Attention(
                "a3",
                "s1",
                AttentionKind.QUESTION,
                question =
                    QuestionSet(
                        listOf(Question("q1", "要保留时间戳吗？", options = listOf(QuestionOption("保留原时间", "推荐"), QuestionOption("用导入时间")))),
                    ),
                createdAt = 0,
            )
        val picked = mutableListOf<String>()
        compose.setContent {
            KiteTheme {
                AttentionCard(attention, AttentionUi(), AttentionCardActions(onAnswerOption = { _, _, label -> picked += label }))
            }
        }
        compose.onNodeWithText(text(R.string.attention_decide)).assertExists()
        compose.onNodeWithTag("attention-answer").assertDoesNotExist()
        compose.onNodeWithContentDescription(text(R.string.attention_custom_hint)).assertDoesNotExist()
        compose.onNodeWithText("用导入时间").performClick()
        assertEquals(listOf("用导入时间"), picked)
    }

    /** 多选：点选项只是勾选，按「回答」才提交。 */
    @Test
    fun multiSelectNeedsConfirmation() {
        val handlerAnswers = mutableListOf<String>()
        val attention =
            Attention(
                "a4",
                "s1",
                AttentionKind.QUESTION,
                question =
                    QuestionSet(
                        listOf(Question("q1", "改哪些？", options = listOf(QuestionOption("通知"), QuestionOption("文案")), multiSelect = true)),
                    ),
                createdAt = 0,
            )
        var toggled = 0
        compose.setContent {
            KiteTheme {
                AttentionCard(
                    attention,
                    AttentionUi(),
                    AttentionCardActions(
                        onToggle = { _, _, _ -> toggled++ },
                        onAnswerOption = { _, _, label -> handlerAnswers += label },
                        onSubmit = { handlerAnswers += "submit" },
                    ),
                )
            }
        }
        // 只有一个问题时不写第几题
        compose.onNodeWithTag("question-position-q1", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("通知").performClick()
        assertEquals(1, toggled)
        assertEquals(emptyList<String>(), handlerAnswers)
        compose.onNodeWithTag("attention-answer").performClick()
        assertEquals(listOf("submit"), handlerAnswers)
    }

    /** 很长的命令在卡片里滚动，「拒绝」「允许」不被挤出屏幕（用户真机走查：要先往下翻才看得到按钮）。 */
    @Test
    fun longCommandScrollsAndKeepsTheButtonsInView() {
        val command = (1..60).joinToString("\n") { "Write-Output \"第 $it 行\"" }
        val attention =
            Attention(
                "a6",
                "visual-test",
                AttentionKind.APPROVAL,
                approval = Approval("pwsh", "r", input = JsonObject(mapOf("command" to JsonPrimitive(command)))),
                createdAt = 0,
            )
        val state = onlineChatState(SessionStatus.WAITING).copy(attention = listOf(attention))
        compose.setContent { KiteTheme { ChatContent(state, null, Picker.Closed, ChatActions()) } }
        compose.onNodeWithText(text(R.string.attention_allow)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.attention_reject)).assertIsDisplayed()
        // 命令这一块有上限，最后几行要在里面滑下去才看得到
        // boundsInRoot 会被滚动区域裁剪，要比较布局尺寸
        val scroll = compose.onNodeWithTag(APPROVAL_TARGET_SCROLL_TAG).fetchSemanticsNode().size
        val target = compose.onNodeWithTag("approval-target").fetchSemanticsNode().size
        assertTrue(target.height > scroll.height)
        compose.onNodeWithTag(APPROVAL_TARGET_SCROLL_TAG).performTouchInput { swipeUp() }
        compose.onNodeWithText(text(R.string.attention_allow)).assertIsDisplayed()
    }

    /** 审批在等时输入框不能写，只留停止；在别处处理掉、面板收起后输入框恢复。 */
    @Test
    fun approvalBlocksTheInputAndPanelCollapsesWhenHandledElsewhere() {
        val attention =
            Attention(
                "a5",
                "visual-test",
                AttentionKind.APPROVAL,
                approval =
                    Approval(
                        "bash",
                        "r",
                        input =
                            JsonObject(
                                mapOf(
                                    "command" to JsonPrimitive("ls"),
                                ),
                            ),
                    ),
                createdAt = 0,
            )
        var state by mutableStateOf(onlineChatState(SessionStatus.WAITING).copy(attention = listOf(attention)))
        compose.setContent { KiteTheme { ChatContent(state, null, Picker.Closed, ChatActions()) } }
        compose.onNodeWithTag("attention-panel").assertIsDisplayed()
        // 会话里正在跑的那一行换成小风筝和「等你决定」
        compose.onNodeWithTag("waiting-line").assertExists()
        compose.onNodeWithText(text(R.string.chat_waiting_decision)).assertExists()
        compose.onNodeWithTag("chat-input").assertIsNotEnabled()
        compose.onNodeWithText(text(R.string.chat_input_hint_approval)).assertIsDisplayed()
        compose.onNodeWithTag("chat-stop").assertIsEnabled()
        // 视图模型去掉已经结束的事项（在别处处理掉）
        compose.runOnIdle { state = onlineChatState(SessionStatus.RUNNING) }
        compose.onNodeWithTag("attention-panel").assertDoesNotExist()
        compose.onNodeWithTag("chat-input").assertIsEnabled()
    }

    /** 会话页审批弹窗可以暂时收起翻阅前面的过程（不取消审批），再从折叠条、「等你决定」或输入框展开；新事项到来自动展开。 */
    @Test
    fun approvalPanelFoldsToInspectStepsAndReopensForDecision() {
        val first =
            Attention(
                "a-fold-1",
                "visual-test",
                AttentionKind.APPROVAL,
                approval =
                    Approval(
                        "pwsh",
                        "r",
                        input = JsonObject(mapOf("command" to JsonPrimitive("cd 'E:\\Project\\backend'\nmvn -o -B package"))),
                    ),
                createdAt = 0,
            )
        val second =
            first.copy(
                attentionId = "a-fold-2",
                approval = Approval("bash", "r", input = JsonObject(mapOf("command" to JsonPrimitive("npm test")))),
            )
        val history =
            listOf(
                ChatItem.Entry("u1", Message("u1", MessageRole.USER, listOf(TextPart("组装部署包")), 0)),
                ChatItem.Entry(
                    "m1",
                    Message(
                        "m1",
                        MessageRole.ASSISTANT,
                        listOf(
                            ToolPart(
                                "t1",
                                "read",
                                status = ToolStatus.DONE,
                                input = JsonObject(mapOf("file_path" to JsonPrimitive("pom.xml"))),
                                output = "<project/>",
                            ),
                            TextPart("离线仓库已能用，现在组装部署包。"),
                        ),
                        1,
                    ),
                ),
            )
        val decisions = mutableListOf<ApprovalDecision>()
        var state by mutableStateOf(onlineChatState(SessionStatus.WAITING).copy(items = history, attention = listOf(first)))
        compose.setContent {
            KiteTheme {
                ChatContent(
                    state,
                    null,
                    Picker.Closed,
                    ChatActions(),
                    attentionActions = AttentionCardActions(onDecide = { _, d -> decisions += d }),
                )
            }
        }
        compose.onNodeWithTag("attention-panel").assertIsDisplayed()
        compose.onNodeWithTag(ATTENTION_COLLAPSE_TAG).performClick()

        // 收起后大弹窗和允许／拒绝都不在，换成单行黄条，也不会发出任何拒绝／取消请求
        compose.onNodeWithTag("attention-panel").assertDoesNotExist()
        compose.onNodeWithTag(ATTENTION_COLLAPSED_TAG).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.attention_allow)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.attention_reject)).assertDoesNotExist()
        assertEquals(emptyList<ApprovalDecision>(), decisions)

        // 收起期间可以展开查看前面的步骤
        compose.onNodeWithTag("steps-summary").performClick()
        compose.onNodeWithTag("steps-list").assertIsDisplayed()

        // 点折叠条重新展开，点允许照常提交
        compose.onNodeWithTag(ATTENTION_COLLAPSED_TAG).performClick()
        compose.onNodeWithTag("attention-panel").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.attention_allow)).performClick()
        assertEquals(listOf(ApprovalDecision.ALLOW), decisions)

        // 点「等你决定」或被拦住的输入框也能把收起的弹窗展开
        compose.onNodeWithTag(ATTENTION_COLLAPSE_TAG).performClick()
        compose.onNodeWithTag("waiting-line").performClick()
        compose.onNodeWithTag("attention-panel").assertIsDisplayed()

        compose.onNodeWithTag(ATTENTION_COLLAPSE_TAG).performClick()
        compose.onNodeWithTag("chat-input").performClick()
        compose.onNodeWithTag("attention-panel").assertIsDisplayed()

        // 收起期间换成了新事项，自动重新展开
        compose.onNodeWithTag(ATTENTION_COLLAPSE_TAG).performClick()
        compose.onNodeWithTag(ATTENTION_COLLAPSED_TAG).assertIsDisplayed()
        compose.runOnIdle { state = state.copy(attention = listOf(second)) }
        compose.onNodeWithTag("attention-panel").assertIsDisplayed()
    }

    /**
     * 危险写法提示（落地方案 K3）：命中时划线并写一句后果，按钮和普通命令一样；没有命中时什么都不显示，
     * 也不出现「安全」「低风险」之类的字。
     */
    @Test
    fun dangerHintsAppearOnlyWhenARuleMatchesAndNeverChangeTheButtons() {
        var command by mutableStateOf("git push --force origin release")
        val decisions = mutableListOf<ApprovalDecision>()
        compose.setContent {
            KiteTheme {
                AttentionCard(
                    Attention(
                        "a7",
                        "s1",
                        AttentionKind.APPROVAL,
                        approval = Approval("bash", input = JsonObject(mapOf("command" to JsonPrimitive(command)))),
                        createdAt = 0,
                    ),
                    AttentionUi(),
                    AttentionCardActions(onDecide = { _, d -> decisions += d }),
                    cwd = "/home/me/code/kite",
                )
            }
        }
        compose.onNodeWithTag(DANGER_HINTS_TAG).assertIsDisplayed()
        compose.onNodeWithTag("danger-force_push").assertIsDisplayed()
        compose.onNode(hasText(context.getString(R.string.danger_force_push, "--force"))).assertExists()
        compose.onNodeWithText(text(R.string.attention_allow)).performClick()
        compose.runOnIdle { assertEquals(listOf(ApprovalDecision.ALLOW), decisions) }

        compose.runOnIdle { command = "npm test" }
        compose.onNodeWithTag(DANGER_HINTS_TAG).assertDoesNotExist()
        listOf("安全", "低风险").forEach {
            assertEquals(0, compose.onAllNodes(hasText(it, substring = true)).fetchSemanticsNodes().size)
        }
        compose.onNodeWithText(text(R.string.attention_allow)).assertIsEnabled()
    }

    /** 审批写文件：标题右边写几行，最多预览 4 行，「还有 N 行」和「看全部」。 */
    @Test
    fun editApprovalPreviewsTheChange() {
        val content = (1..19).joinToString("\n") { "第 $it 行" }
        val opened = mutableListOf<String>()
        compose.setContent {
            KiteTheme {
                AttentionCard(
                    Attention(
                        "a8",
                        "s1",
                        AttentionKind.APPROVAL,
                        approval =
                            Approval(
                                "write",
                                input =
                                    JsonObject(
                                        mapOf("file_path" to JsonPrimitive("host/README.md"), "content" to JsonPrimitive(content)),
                                    ),
                            ),
                        createdAt = 0,
                    ),
                    AttentionUi(),
                    AttentionCardActions(onOpenChange = { opened += it.attentionId }),
                )
            }
        }
        compose.onNodeWithText(text(R.string.attention_edit)).assertExists()
        compose.onNodeWithText(context.getString(R.string.attention_write_lines, 19)).assertExists()
        compose.onNodeWithTag("approval-target").assertTextEquals("host/README.md")
        compose.onNodeWithTag(CHANGE_PREVIEW_TAG).assertIsDisplayed()
        compose.onNodeWithText("第 4 行").assertExists()
        compose.onNodeWithText("第 5 行").assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.attention_preview_more, 15)).assertExists()
        compose.onNodeWithTag(PREVIEW_ALL_TAG).performClick()
        assertEquals(listOf("a8"), opened)
    }

    /** 只有一个问题时，输入框里写的就是答案。 */
    @Test
    fun singleQuestionTakesTheAnswerFromTheInput() {
        val attention =
            Attention(
                "a6",
                "visual-test",
                AttentionKind.QUESTION,
                question = QuestionSet(listOf(Question("q1", "叫什么名字？", options = listOf(QuestionOption("甲"))))),
                createdAt = 0,
            )
        val answered = mutableListOf<Pair<String, String>>()
        val sent = mutableListOf<String>()
        compose.setContent {
            KiteTheme {
                ChatContent(
                    onlineChatState(SessionStatus.WAITING).copy(attention = listOf(attention)),
                    null,
                    Picker.Closed,
                    ChatActions(onSend = {
                        sent += it
                        true
                    }),
                    attentionActions =
                        AttentionCardActions(onAnswerWithCustom = { _, q, t ->
                            answered += q to t
                            true
                        }),
                )
            }
        }
        compose.onNodeWithText(text(R.string.chat_input_hint_answer)).assertIsDisplayed()
        compose.onNodeWithTag("chat-input").performTextInput("乙")
        compose.onNodeWithTag("chat-send").performClick()
        compose.runOnIdle {
            assertEquals(listOf("q1" to "乙"), answered)
            assertEquals(emptyList<String>(), sent)
        }
    }

    /** 给人看的样张：会话页底部的审批和提问面板。 */
    @Test
    fun saveAttentionScreenshots() {
        val approval =
            Attention(
                "p1",
                "visual-test",
                AttentionKind.APPROVAL,
                approval =
                    Approval(
                        "bash",
                        "r",
                        input =
                            JsonObject(
                                mapOf(
                                    "command" to JsonPrimitive("./gradlew test"),
                                ),
                            ),
                    ),
                createdAt = 0,
            )
        val question =
            Attention(
                "p2",
                "visual-test",
                AttentionKind.QUESTION,
                question =
                    QuestionSet(
                        listOf(
                            Question(
                                "q1",
                                "要保留旧笔记原来的时间戳吗？",
                                options = listOf(QuestionOption("保留原时间", "排序和导入前一致"), QuestionOption("用导入时间"), QuestionOption("先不导入")),
                            ),
                        ),
                    ),
                createdAt = 0,
            )
        val base = onlineChatState(SessionStatus.WAITING)
        var state by mutableStateOf(base.copy(attention = listOf(approval), session = base.session?.copy(cwd = "~/code/kite/android")))
        compose.setContent { KiteTheme { ChatContent(state, null, Picker.Closed, ChatActions()) } }
        save("attention-approval")
        state = base.copy(attention = listOf(question))
        save("attention-question")
    }

    private fun save(name: String) {
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val directory = File(context.getExternalFilesDir(null), "visual-verification").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val online = LinkStatus.Online(HostAddress("192.168.1.5", 3190))

    private fun text(id: Int): String = context.getString(id)
}
