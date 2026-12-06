package io.github.qianyeeew.kite.ui.sessions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.Workspace
import io.github.qianyeeew.kite.ui.CodeTextStyles
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.attention.displayDirectory
import io.github.qianyeeew.kite.ui.common.DesignDivider

/**
 * 「放进哪个项目」（设计规格第 10 条、画板 `NewTaskMore`）：点输入框里的「更多」从下面升起。
 * 最上面是搜索（项目名或路径），下面按电脑分组列出连上的电脑上登记的项目（名字加路径），然后是「不放进项目」；
 * 隔一条色带，最下面是「新建项目」和「用已有的文件夹」（在新任务那台电脑上做；所选 agent 不能浏览文件夹时没有这两项）。
 * 选了一个就收起，这个项目排到那一排的最前面并选中。
 */
@Composable
internal fun MoreProjectsSheet(
    hosts: List<HostSlice>,
    selected: TaskProject?,
    /** 新任务那台电脑：「不放进项目」、新建项目和用已有的文件夹都在它上面。 */
    taskHost: String?,
    directories: Boolean,
    onChoose: (TaskProject) -> Unit,
    onProject: (ProjectMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = DesignTheme.colors
    var query by rememberSaveable { mutableStateOf("") }
    val groups = remember(hosts, query) { projectGroups(hosts, query) }
    val close = stringResource(R.string.new_task_more_close)
    BackHandler(onBack = onDismiss)
    BoxWithConstraints(Modifier.fillMaxSize().testTag("new-task-more-sheet")) {
        val maxSheet = maxHeight * SHEET_FRACTION
        Box(
            Modifier
                .fillMaxSize()
                .background(colors.text.copy(alpha = SCRIM_ALPHA))
                .clickable(interactionSource = null, indication = null, onClickLabel = close, onClick = onDismiss)
                .testTag("new-task-more-scrim"),
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = maxSheet)
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(colors.panel)
                .clickable(interactionSource = null, indication = null) {}
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 18.dp),
        ) {
            Box(
                Modifier
                    .padding(top = 8.dp)
                    .align(Alignment.CenterHorizontally)
                    .size(width = 36.dp, height = 4.dp)
                    .background(colors.spinnerTrack, RoundedCornerShape(2.dp)),
            )
            Row(Modifier.fillMaxWidth().height(52.dp).padding(start = 20.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.new_task_more_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 24.sp),
                    fontWeight = FontWeight.Bold,
                    color = colors.text,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(role = Role.Button, onClick = onDismiss)
                        .semantics { contentDescription = close }
                        .testTag("new-task-more-close"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_dsh_close), null, Modifier.size(20.dp), tint = colors.text)
                }
            }
            SearchField(query, { query = it }, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp))
            LazyColumn(Modifier.weight(1f, fill = false).selectableGroup().testTag("new-task-more-list")) {
                if (groups.isEmpty() && query.isNotBlank()) {
                    item(key = "empty") {
                        Text(
                            stringResource(R.string.new_task_search_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                        )
                    }
                }
                groups.forEachIndexed { index, group ->
                    item(key = "host:${group.hostId}") {
                        Column(Modifier.padding(horizontal = 20.dp)) {
                            if (index > 0) DesignDivider()
                            Text(
                                hosts.firstOrNull { it.hostId == group.hostId }?.let { pairingName(it, hosts) } ?: group.name,
                                style = MaterialTheme.typography.labelMedium.copy(lineHeight = 18.sp),
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
                            )
                        }
                    }
                    items(group.projects, key = { "project:${group.hostId}/${it.workspaceId}" }) { workspace ->
                        val choice = TaskProject(group.hostId, workspace)
                        ProjectOption(workspace, choice == selected, Modifier.testTag("new-task-more:${choice.key}")) { onChoose(choice) }
                    }
                }
                if (taskHost != null) {
                    item(key = "none") {
                        val choice = TaskProject(taskHost, null)
                        val isSelected = choice == selected
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .selectable(selected = isSelected, role = Role.RadioButton) { onChoose(choice) }
                                .padding(horizontal = 20.dp)
                                .testTag("new-task-more:none"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.new_task_no_project),
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                                color = if (isSelected) colors.text else colors.textSecondary,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.weight(1f),
                            )
                            if (isSelected) Icon(painterResource(R.drawable.ic_dsh_check), null, Modifier.size(18.dp), tint = colors.text)
                        }
                    }
                }
            }
            if (directories && taskHost != null) {
                Box(
                    Modifier
                        .padding(top = 4.dp)
                        .fillMaxWidth()
                        .height(8.dp)
                        .background(colors.page),
                )
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp)) {
                    FolderAction(
                        R.drawable.ic_dsh_folder_add,
                        stringResource(R.string.new_task_create_project),
                        stringResource(R.string.new_task_create_project_hint),
                        Modifier.testTag("new-task-create-project"),
                    ) { onProject(ProjectMode.CREATE) }
                    FolderAction(
                        R.drawable.ic_dsh_folder_use,
                        stringResource(R.string.new_task_use_folder),
                        stringResource(R.string.new_task_use_folder_hint),
                        Modifier.testTag("new-task-use-folder"),
                    ) { onProject(ProjectMode.IMPORT) }
                }
            }
        }
    }
}

/** 搜索：浅灰的圆角长条，左边一个放大镜。 */
@Composable
private fun SearchField(
    query: String,
    onQuery: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DesignTheme.colors
    val hint = stringResource(R.string.new_task_search)
    Row(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(colors.page)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(painterResource(R.drawable.ic_dsh_search), null, Modifier.size(18.dp), tint = colors.textSecondary)
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, color = colors.text),
            cursorBrush = SolidColor(colors.run),
            modifier =
                Modifier
                    .weight(1f)
                    .semantics { contentDescription = hint }
                    .testTag("new-task-search"),
            decorationBox = { field ->
                Box {
                    if (query.isEmpty()) {
                        Text(
                            hint,
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                            color = colors.textSecondary,
                            maxLines = 1,
                        )
                    }
                    field()
                }
            },
        )
    }
}

/** 一个项目：名字（选中的 600）和路径（等宽 12），选中的右边一个勾。 */
@Composable
private fun ProjectOption(
    workspace: Workspace,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = DesignTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                workspace.title,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 21.sp),
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                displayDirectory(workspace.path),
                style = CodeTextStyles.command.copy(fontSize = 12.sp, lineHeight = 17.sp),
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) Icon(painterResource(R.drawable.ic_dsh_check), null, Modifier.size(18.dp), tint = colors.text)
    }
}

/** 「新建项目」「用已有的文件夹」：图标、名字（600）和右边一句灰字。 */
@Composable
private fun FolderAction(
    icon: Int,
    label: String,
    hint: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = DesignTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = colors.text)
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
            fontWeight = FontWeight.SemiBold,
            color = colors.text,
            modifier = Modifier.padding(start = 12.dp).weight(1f),
        )
        Text(hint, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary, maxLines = 1)
        Box(Modifier.width(2.dp))
    }
}

/** 单子最高占屏幕的多少。 */
private const val SHEET_FRACTION = 0.86f

/** 单子后面盖的墨色（画板 32%）。 */
private const val SCRIM_ALPHA = 0.32f
