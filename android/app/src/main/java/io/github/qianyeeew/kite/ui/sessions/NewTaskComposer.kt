package io.github.qianyeeew.kite.ui.sessions

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.AgentInfo
import io.github.qianyeeew.kite.data.api.ModelRef
import io.github.qianyeeew.kite.data.api.OutgoingMessage
import io.github.qianyeeew.kite.ui.CodeTextStyles
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.chat.AddImageButton
import io.github.qianyeeew.kite.ui.chat.ComposerImageStrip
import io.github.qianyeeew.kite.ui.chat.noticeText
import io.github.qianyeeew.kite.ui.chat.permissionHint
import io.github.qianyeeew.kite.ui.chat.permissionLabel
import io.github.qianyeeew.kite.ui.chat.thinkingLabel
import io.github.qianyeeew.kite.ui.common.ChoiceChevron
import io.github.qianyeeew.kite.ui.common.ChoiceRow
import io.github.qianyeeew.kite.ui.common.ComposerOption
import io.github.qianyeeew.kite.ui.common.DesignDivider
import io.github.qianyeeew.kite.ui.common.KeyboardPanel
import io.github.qianyeeew.kite.ui.common.LocalPanelDismiss
import io.github.qianyeeew.kite.ui.common.StatusMark
import io.github.qianyeeew.kite.ui.common.StatusMarker
import io.github.qianyeeew.kite.ui.common.onTap
import io.github.qianyeeew.kite.ui.common.panelArea
import io.github.qianyeeew.kite.ui.common.presetTint
import io.github.qianyeeew.kite.ui.common.pressScale
import io.github.qianyeeew.kite.ui.input

/** 新任务输入框上的操作。 */
class NewTaskActions(
    /** 读取模型和审批方式的列表（展开时、在线时就读，输入框里要显示）。 */
    val onExpand: () -> Unit = {},
    /** 选了项目（那一排、「放进哪个项目」）：新任务开在这个项目的电脑上。 */
    val onChooseProject: (hostId: String, ProjectPick) -> Unit = { _, _ -> },
    /** 不再指定这次的项目（回到上一次用的）。 */
    val onClearProject: () -> Unit = {},
    val onChooseModel: (ModelRef) -> Unit = {},
    val onChoosePreset: (String) -> Unit = {},
    val onChooseThinking: (String) -> Unit = {},
    /** 选了 agent（「交给 …」展开的列表，按电脑分组）。 */
    val onChooseAgent: (hostId: String, agent: String) -> Unit = { _, _ -> },
    /** 开始任务；返回 false 表示没有开始。 */
    val onStart: (text: String, project: ProjectPick) -> Boolean = { _, _ -> false },
    /** 任务已经开始（会话已创建）：进入会话。 */
    val onStarted: (StartedTask) -> Unit = {},
    /** 用户选了图片（落地方案 C2）。 */
    val onAddImages: (List<Uri>) -> Unit = {},
    val onRemoveImage: (key: String) -> Unit = {},
    /** 点了不可用的加号：说明原因。 */
    val onImagesUnavailable: () -> Unit = {},
)

/** 输入框下面面板里打开的是哪一种选项。 */
enum class NewTaskMenu { MODEL, PRESET, THINKING }

/**
 * 输入框里的选择（见 TaskChoices.kt）：最上面那一排项目、选中的项目在哪（「书房台式机 ~/code/kite」）、
 * 「交给 …」展开后按电脑分组的 agent，和现在交给哪台电脑上的哪个 agent。
 */
data class NewTaskChoices(
    val chips: List<TaskProject> = emptyList(),
    val selected: TaskProject? = null,
    val where: String = "",
    val agentGroups: List<AgentGroup> = emptyList(),
    val agentHost: String? = null,
    val agent: AgentInfo? = null,
    /** 从项目组的「＋」进来：项目已经定了，最上面只写它的名字和位置，不能换。 */
    val pinned: Boolean = false,
)

/** 新任务输入框的占位文字：点过某个项目时是「在 kite 里交给 agent 一件新事」，否则是「交给 agent 一件新事」。 */
@Composable
internal fun newTaskHint(target: ProjectPick?): String =
    when (target) {
        is ProjectPick.Existing -> stringResource(R.string.new_task_in_project, target.workspace.title)
        else -> stringResource(R.string.home_new_task)
    }

/**
 * 收起时（画板 `Main` 底部）：一条白色的长条，写着占位文字（写过的字留着），右边是墨色的圆和加号。点了原地展开。
 * [targeted]：选过项目又收起了，描边变成墨色，提示这次要放进那个项目。
 */
@Composable
internal fun NewTaskBar(
    text: String,
    hint: String,
    targeted: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = DesignTheme.colors
    val shape = RoundedCornerShape(28.dp)
    // 浮在内容上面：不再是一条贴底的灰栏，靠阴影和描边从纸上浮起来（深色下阴影看不出，靠描边）
    Column(Modifier.fillMaxWidth().background(colors.page)) {
        Row(
            Modifier
                .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 14.dp)
                .fillMaxWidth()
                .height(56.dp)
                .shadow(12.dp, shape, ambientColor = colors.floatShadow, spotColor = colors.floatShadow)
                .clip(shape)
                .background(colors.panel, shape)
                .border(if (targeted) 1.5.dp else 1.dp, if (targeted) colors.text else colors.panelBorder, shape)
                .clickable(enabled = enabled, onClickLabel = hint, role = Role.Button, onClick = onClick)
                .alpha(if (enabled) 1f else DISABLED)
                .padding(start = 20.dp, end = 8.dp)
                .testTag("home-new-session"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text.ifBlank { hint },
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                color = if (text.isBlank()) colors.textSecondary else colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).testTag("home-new-session-text"),
            )
            Box(Modifier.size(40.dp).background(colors.text, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_dsh_plus), null, Modifier.size(18.dp), tint = colors.panel)
            }
        }
    }
}

/**
 * 展开的新任务（设计规格第 9 条、画板 `NewTask`）：一张白色、墨色描边的卡片。
 * - 上半部分换底色：「放进项目」和选中的项目在哪台电脑、哪个路径；下面是最近用过的项目（选中的墨色底加勾）和「更多」。
 * - 下半部分：「交给 Claude Code」，点了在原地展开按电脑分组的 agent（没连上的变灰）；任务内容、加上的图片；
 *   最下面一行是加图片、模型、审批方式、思考强度（agent 有这项能力时）和发送键。
 * 点了模型、审批方式或思考强度，键盘收起，原来键盘的位置换成选项面板。占位文字只在没有焦点时显示。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NewTaskComposer(
    text: String,
    onText: (String) -> Unit,
    state: NewTaskState,
    choices: NewTaskChoices,
    hint: String,
    online: Boolean,
    actions: NewTaskActions,
    modifier: Modifier = Modifier,
    /** 「更多」：升起「放进哪个项目」。 */
    onMore: () -> Unit = {},
) {
    val colors = DesignTheme.colors
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var menu by remember { mutableStateOf<NewTaskMenu?>(null) }
    // 收起的动画期间还要画最后一次打开的选项
    var lastMenu by remember { mutableStateOf(NewTaskMenu.MODEL) }
    var agentsOpen by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val imeVisible = WindowInsets.isImeVisible
    // 打开面板前正在打字：选完回到键盘
    var backToKeyboard by remember { mutableStateOf(false) }
    val toggle = { which: NewTaskMenu ->
        agentsOpen = false
        if (menu == which) {
            menu = null
        } else {
            if (menu == null) backToKeyboard = imeVisible
            keyboard?.hide()
            menu = which
            lastMenu = which
        }
    }
    val choose = { action: () -> Unit ->
        menu = null
        action()
        if (backToKeyboard) {
            focus.requestFocus()
            keyboard?.show()
        }
        backToKeyboard = false
    }
    // 返回键先收起面板和 agent 列表，再按一次才收起输入框（这两个后注册，比首页收起输入框的那个先拿到返回键）
    BackHandler(enabled = menu != null) { menu = null }
    BackHandler(enabled = agentsOpen) { agentsOpen = false }
    val models = state.models
    val model = state.model ?: models?.default
    val presets = state.presets
    val preset = state.preset ?: presets?.default
    val levels = state.thinkingLevels
    val level = state.thinkingLevel ?: levels?.default
    val project = choices.selected?.pick() ?: ProjectPick.None
    val description = stringResource(R.string.home_new_task)
    val pickImages =
        rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(OutgoingMessage.MAX_IMAGES)) { uris ->
            if (uris.isNotEmpty()) actions.onAddImages(uris)
        }
    val card = RoundedCornerShape(24.dp)
    Column(modifier.fillMaxWidth().panelArea(LocalPanelDismiss.current).testTag("new-task")) {
        Column(
            Modifier
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 10.dp)
                .fillMaxWidth()
                .shadow(14.dp, card, ambientColor = colors.shadow, spotColor = colors.shadow)
                .clip(card)
                .background(colors.panel, card)
                .border(1.5.dp, colors.text, card),
        ) {
            if (choices.pinned) {
                PinnedProject(choices)
            } else {
                ProjectRow(
                    choices,
                    enabled = !state.starting,
                    onChoose = { actions.onChooseProject(it.hostId, it.pick()) },
                    onMore = {
                        menu = null
                        agentsOpen = false
                        onMore()
                    },
                )
            }
            DesignDivider()
            Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp)) {
                AgentLine(choices.agent?.name, agentsOpen, enabled = !state.starting && choices.agentGroups.isNotEmpty()) {
                    menu = null
                    if (!agentsOpen) keyboard?.hide()
                    agentsOpen = !agentsOpen
                }
                if (agentsOpen) {
                    AgentList(choices, enabled = !state.starting) { hostId, agent ->
                        agentsOpen = false
                        actions.onChooseAgent(hostId, agent)
                    }
                }
                BasicTextField(
                    value = text,
                    onValueChange = onText,
                    enabled = !state.starting,
                    textStyle = MaterialTheme.typography.input.copy(color = colors.text),
                    cursorBrush = SolidColor(colors.run),
                    minLines = 1,
                    maxLines = 8,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 10.dp)
                            .focusRequester(focus)
                            .onFocusChanged { focused = it.isFocused }
                            .onTap {
                                // 点输入框：键盘回来，面板和 agent 列表让位
                                menu = null
                                agentsOpen = false
                                backToKeyboard = false
                                if (focused) keyboard?.show()
                            }.testTag("new-task-input")
                            .semantics { contentDescription = description },
                    decorationBox = { field ->
                        Box {
                            // 占位文字只在没有焦点时显示：点了输入框就消失，直接写
                            if (text.isEmpty() && !focused) {
                                Text(
                                    hint,
                                    style = MaterialTheme.typography.input,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("new-task-hint"),
                                )
                            }
                            field()
                        }
                    },
                )
                ComposerImageStrip(
                    state.images,
                    state.preparingImages,
                    actions.onRemoveImage,
                    Modifier.padding(start = 10.dp, bottom = 10.dp),
                )
                state.imageNotice?.let { notice ->
                    Text(
                        stringResource(noticeText(notice)),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 8.dp).testTag("new-task-image-notice"),
                    )
                }
                state.error?.let { error ->
                    Text(
                        stringResource(
                            when (error) {
                                CreateError.OFFLINE -> R.string.new_session_offline
                                CreateError.DSH_UNAVAILABLE -> R.string.new_session_dsh_unavailable
                                CreateError.NEEDS_PAIRING -> R.string.new_session_needs_pairing
                                CreateError.FAILED -> R.string.new_session_failed
                            },
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.danger,
                        modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 8.dp).testTag("new-task-error"),
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    AddImageButton(
                        available = online && !state.starting && state.imageSupport.canAdd && state.imageSlots > 0,
                        onAdd = { pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        onUnavailable = { if (state.imageSlots > 0 && !state.starting) actions.onImagesUnavailable() },
                    )
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        NewTaskOptions(state, menu, onOpen = toggle)
                    }
                    StartKey(
                        enabled =
                            online && (text.isNotBlank() || state.images.isNotEmpty()) && !state.starting && state.preparingImages == 0,
                        starting = state.starting,
                        label = choices.agent?.name?.let { stringResource(R.string.new_task_start_with, it) },
                    ) { actions.onStart(text, project) }
                }
            }
        }
        val shown = menu ?: lastMenu
        KeyboardPanel(
            open = menu != null,
            title =
                stringResource(
                    when (shown) {
                        NewTaskMenu.MODEL -> R.string.panel_models
                        NewTaskMenu.PRESET -> R.string.panel_permissions
                        NewTaskMenu.THINKING -> R.string.panel_thinking
                    },
                ),
            // 点输入区外面：只收起面板，输入框留着
            onDismiss = {
                menu = null
                backToKeyboard = false
            },
        ) {
            val rowPadding = PaddingValues(horizontal = 12.dp)
            when (shown) {
                NewTaskMenu.MODEL ->
                    models?.models?.forEach { option ->
                        val ref = ModelRef(option.provider, option.model)
                        ChoiceRow(
                            option.name,
                            { choose { actions.onChooseModel(ref) } },
                            Modifier.testTag("new-task-model:${option.provider}/${option.model}"),
                            subtitle = option.providerName,
                            selected = ref == model,
                            contentPadding = rowPadding,
                        )
                    }
                NewTaskMenu.PRESET ->
                    presets?.presets?.forEach { option ->
                        val known = permissionHint(option.id)
                        ChoiceRow(
                            if (known != null) permissionLabel(option.id) else option.name,
                            { choose { actions.onChoosePreset(option.id) } },
                            Modifier.testTag("new-task-preset:${option.id}"),
                            subtitle = known,
                            selected = option.id == preset,
                            leadingIcon = R.drawable.ic_dsh_shield,
                            leadingTint = presetTint(option.id),
                            contentPadding = rowPadding,
                        )
                    }
                NewTaskMenu.THINKING ->
                    levels?.levels?.forEach { option ->
                        ChoiceRow(
                            thinkingLabel(option.id, fallback = option.name),
                            { choose { actions.onChooseThinking(option.id) } },
                            Modifier.testTag("new-task-thinking:${option.id}"),
                            selected = option.id == level,
                            contentPadding = rowPadding,
                        )
                    }
            }
        }
    }
}

/** 从项目组的「＋」进来时的卡片上半部分：一行字，项目名和它在哪，不能点。 */
@Composable
private fun PinnedProject(choices: NewTaskChoices) {
    val colors = DesignTheme.colors
    Row(
        Modifier.fillMaxWidth().background(colors.tint).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            choices.selected?.workspace?.title ?: stringResource(R.string.new_task_no_project),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // 名字先量，剩下的宽度都给位置
            modifier = Modifier.widthIn(max = PINNED_NAME_MAX).testTag("new-task-pinned"),
        )
        ProjectWhere(choices.where, Modifier.weight(1f))
    }
}

/** 项目名最多多宽：名字再长也给位置留一段。 */
private val PINNED_NAME_MAX = 200.dp

/** 项目在哪台电脑、哪个路径，靠右写。 */
@Composable
private fun ProjectWhere(
    where: String,
    modifier: Modifier = Modifier,
) {
    Text(
        where,
        style = CodeTextStyles.command.copy(fontSize = 12.sp, lineHeight = 17.sp),
        color = DesignTheme.colors.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.End,
        modifier = modifier.testTag("new-task-where"),
    )
}

/** 卡片上半部分：「放进项目」、选中的项目在哪；最近用过的项目和「更多」。 */
@Composable
private fun ProjectRow(
    choices: NewTaskChoices,
    enabled: Boolean,
    onChoose: (TaskProject) -> Unit,
    onMore: () -> Unit,
) {
    val colors = DesignTheme.colors
    Column(Modifier.fillMaxWidth().background(colors.tint).padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.new_task_project_label),
                style = MaterialTheme.typography.labelMedium.copy(lineHeight = 17.sp),
                fontWeight = FontWeight.SemiBold,
                color = colors.textSecondary,
                maxLines = 1,
            )
            ProjectWhere(choices.where, Modifier.weight(1f).padding(start = 10.dp))
        }
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            choices.chips.forEach { chip ->
                ProjectChoice(
                    chip.workspace?.title ?: stringResource(R.string.new_task_no_project),
                    selected = chip == choices.selected,
                    enabled = enabled,
                    modifier = Modifier.testTag("new-task-project:${chip.key}"),
                ) { onChoose(chip) }
            }
            MoreChoice(enabled, onMore)
        }
    }
}

/** 项目那一排的一项：选中的墨色底、白字、前面一个勾；没选中的白底细圈。 */
@Composable
private fun ProjectChoice(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = DesignTheme.colors
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier
            .height(40.dp)
            .clip(shape)
            .background(if (selected) colors.text else colors.panel, shape)
            .let { if (selected) it else it.border(1.5.dp, colors.spinnerTrack, shape) }
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (selected) Icon(painterResource(R.drawable.ic_dsh_check), null, Modifier.size(14.dp), tint = colors.panel)
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) colors.panel else colors.text,
            maxLines = 1,
        )
    }
}

/** 那一排最后的「更多」：升起「放进哪个项目」。 */
@Composable
private fun MoreChoice(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = DesignTheme.colors
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier
            .height(40.dp)
            .clip(shape)
            .background(colors.panel, shape)
            .border(1.5.dp, colors.spinnerTrack, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(start = 12.dp, end = 10.dp)
            .testTag("new-task-more"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(stringResource(R.string.home_more), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp), color = colors.text)
        Icon(painterResource(R.drawable.ic_dsh_chevron_right), null, Modifier.size(12.dp), tint = colors.text)
    }
}

/** 「交给 Claude Code」：agent 的名字 600，后面一个小箭头，点了在下面展开 agent 列表。 */
@Composable
private fun AgentLine(
    agent: String?,
    open: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    val colors = DesignTheme.colors
    Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.new_task_give_to),
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
            color = colors.textSecondary,
        )
        Row(
            Modifier
                .padding(start = 2.dp)
                .heightIn(min = 36.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(
                    enabled = enabled,
                    onClickLabel = stringResource(R.string.new_task_choose_agent),
                    role = Role.Button,
                    onClick = onToggle,
                ).padding(horizontal = 6.dp)
                .testTag("new-task-agent"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                agent ?: stringResource(R.string.new_task_any_agent),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            ChoiceChevron(open, Modifier.size(12.dp), tint = colors.text)
        }
    }
}

/** 「交给 …」展开后：按电脑分组的 agent。没连上的电脑整组变灰、不能选；选中的那个后面一个勾。 */
@Composable
private fun AgentList(
    choices: NewTaskChoices,
    enabled: Boolean,
    onChoose: (hostId: String, agent: String) -> Unit,
) {
    val colors = DesignTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 4.dp)
            .selectableGroup()
            .testTag("new-task-agents"),
    ) {
        choices.agentGroups.forEach { group ->
            // 同一台电脑的下一组不再写电脑名；连不上时仍然写一句
            if (!group.sameMachine || !group.online) {
                Row(
                    Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!group.sameMachine) {
                        Text(
                            group.name,
                            style = MaterialTheme.typography.labelMedium.copy(lineHeight = 18.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp),
                        )
                    }
                    if (!group.online) {
                        Text(
                            stringResource(R.string.new_task_agent_unreachable),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary,
                        )
                    }
                }
            }
            group.agents.forEach { agent ->
                val selected = group.hostId == choices.agentHost && agent.id == choices.agent?.id
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .selectable(selected = selected, enabled = enabled && group.online, role = Role.RadioButton) {
                            onChoose(group.hostId, agent.id)
                        }.alpha(if (group.online) 1f else DISABLED)
                        .padding(horizontal = 10.dp)
                        .testTag("new-task-agent:${group.hostId}/${agent.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        agent.name,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) Icon(painterResource(R.drawable.ic_dsh_check), null, Modifier.size(16.dp), tint = colors.text)
                }
            }
        }
    }
}

/** 卡片最下面一行里的模型、审批方式、思考强度（agent 有这项能力时）。还没读到列表时显示默认值，不能点。 */
@Composable
private fun RowScope.NewTaskOptions(
    state: NewTaskState,
    open: NewTaskMenu?,
    onOpen: (NewTaskMenu) -> Unit,
) {
    val colors = DesignTheme.colors
    val models = state.models
    val model = state.model ?: models?.default
    val preset = state.preset ?: state.presets?.default
    val modelName =
        model?.let { ref ->
            models?.models?.firstOrNull { it.provider == ref.provider && it.model == ref.model }?.name ?: ref.model
        } ?: stringResource(R.string.design_choose_model)
    val presetName = permissionLabel(preset)
    ComposerOption(
        modelName,
        stringResource(R.string.design_model_value, modelName),
        R.drawable.ic_dsh_bolt,
        if (open == NewTaskMenu.MODEL) colors.text else colors.textSecondary,
        enabled = models != null && !state.starting,
        open = open == NewTaskMenu.MODEL,
        onClick = { onOpen(NewTaskMenu.MODEL) },
        modifier = Modifier.weight(1f, fill = false).testTag("new-task-model"),
    )
    ComposerOption(
        presetName,
        stringResource(R.string.design_permission_value, presetName),
        R.drawable.ic_dsh_shield,
        presetTint(preset),
        enabled = state.presets != null && !state.starting,
        open = open == NewTaskMenu.PRESET,
        onClick = { onOpen(NewTaskMenu.PRESET) },
        modifier = Modifier.weight(1f, fill = false).testTag("new-task-preset"),
    )
    if (state.agentThinking) {
        val level = thinkingLabel(state.thinkingLevel ?: state.thinkingLevels?.default)
        ComposerOption(
            level,
            stringResource(R.string.design_thinking_value, level),
            R.drawable.ic_dsh_bolt,
            if (open == NewTaskMenu.THINKING) colors.text else colors.textSecondary,
            enabled = state.thinkingLevels != null && !state.starting,
            open = open == NewTaskMenu.THINKING,
            onClick = { onOpen(NewTaskMenu.THINKING) },
            modifier = Modifier.weight(1f, fill = false).testTag("new-task-thinking"),
        )
    }
}

/** 发送键：有字时墨色实心圆和向上的箭头；开始中换成转圈标记。按下时缩小。读屏念「交给 Claude Code」。 */
@Composable
private fun StartKey(
    enabled: Boolean,
    starting: Boolean,
    label: String?,
    onClick: () -> Unit,
) {
    val colors = DesignTheme.colors
    val description = label ?: stringResource(R.string.new_task_start)
    val press = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(48.dp)
            .pressScale(press)
            .clickable(interactionSource = press, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .testTag("new-task-start"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(44.dp).background(if (enabled || starting) colors.text else colors.fill, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (starting) {
                StatusMarker(StatusMark.LOADING)
            } else {
                Icon(
                    painterResource(R.drawable.ic_dsh_arrow_up),
                    null,
                    Modifier.size(18.dp),
                    tint = if (enabled) colors.panel else colors.textSecondary,
                )
            }
        }
    }
}

private const val DISABLED = 0.45f
