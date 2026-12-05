package io.github.qianyeeew.kite.ui.sessions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.DirectoryEntry
import io.github.qianyeeew.kite.data.api.DirectoryListing
import io.github.qianyeeew.kite.data.api.Workspace
import io.github.qianyeeew.kite.ui.CodeFontFamily
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.common.BlockButton
import io.github.qianyeeew.kite.ui.common.DesignBackBar
import io.github.qianyeeew.kite.ui.common.DesignDivider
import io.github.qianyeeew.kite.ui.common.PillButton
import io.github.qianyeeew.kite.ui.common.RowChevron
import io.github.qianyeeew.kite.ui.common.StatusMark
import io.github.qianyeeew.kite.ui.common.StatusMarker
import io.github.qianyeeew.kite.ui.hosts.PairMethodDialog
import io.github.qianyeeew.kite.ui.input

/** 页面上的操作，对应 [ProjectFlow] 的方法。拆出来是为了界面测试可以直接给状态。 */
data class AddProjectActions(
    val onBrowse: (String) -> Unit = {},
    /** 系统返回手势；返回 false 时页面离开。 */
    val onBack: () -> Boolean = { false },
    val onRetry: () -> Unit = {},
    val onStartNewFolder: () -> Unit = {},
    val onCancelNewFolder: () -> Unit = {},
    val onName: (String) -> Unit = {},
    val onOpenExisting: () -> Unit = {},
    val onCreate: () -> Unit = {},
    val onAdd: () -> Unit = {},
) {
    companion object {
        fun of(flow: ProjectFlow) =
            AddProjectActions(
                onBrowse = flow::browse,
                onBack = flow::back,
                onRetry = flow::retry,
                onStartNewFolder = flow::startNewFolder,
                onCancelNewFolder = flow::cancelNewFolder,
                onName = flow::name,
                onOpenExisting = flow::openExisting,
                onCreate = flow::create,
                onAdd = flow::add,
            )
    }
}

/**
 * 添加项目（设计规格 7.15）。第一次进来时打开 [flow]；加好以后交给 [onAdded]（回到首页、选上这个项目）。
 *
 * @param workspaces 电脑上已经登记的项目：标「已添加」、算「常用」。
 * @param online 电脑连上了。从不在线变成在线时，连不上的那一页自动重读。
 */
@Composable
fun AddProjectScreen(
    flow: ProjectFlow,
    hostName: String,
    online: Boolean,
    workspaces: List<Workspace>,
    onLeave: () -> Unit,
    onAdded: (Workspace) -> Unit,
    onRepair: (manual: Boolean) -> Unit,
) {
    val current by flow.state.collectAsStateWithLifecycle()
    // 第一次进来时打开；转屏不重来。App 进程被回收后回到这一页时视图模型里没有状态，重新打开
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!opened || flow.state.value == null) flow.open()
        opened = true
    }
    LaunchedEffect(online) {
        if (online && flow.state.value?.error == ProjectError.OFFLINE) flow.retry()
    }
    val added = current?.added
    val onAddedNow by rememberUpdatedState(onAdded)
    LaunchedEffect(added) { added?.let { onAddedNow(it) } }
    // 离开时状态先清空，页面还要淡出一会儿：这时继续显示最后的样子
    val last = remember { LastState() }
    val state = current?.also { last.value = it } ?: last.value ?: ProjectState(loading = true)
    AddProjectContent(
        state = state,
        hostName = hostName,
        workspaces = workspaces,
        actions = remember(flow) { AddProjectActions.of(flow) },
        onLeave = { if (flow.state.value?.writing != true) onLeave() },
        onRepair = onRepair,
    )
}

private class LastState {
    var value: ProjectState? = null
}

@Composable
fun AddProjectContent(
    state: ProjectState,
    hostName: String,
    workspaces: List<Workspace> = emptyList(),
    actions: AddProjectActions = AddProjectActions(),
    onLeave: () -> Unit = {},
    onRepair: (manual: Boolean) -> Unit = {},
) {
    val colors = DesignTheme.colors
    val listing = state.listing
    var editingPath by rememberSaveable { mutableStateOf(false) }
    var choosingRepair by remember { mutableStateOf(false) }
    // 走到别的文件夹以后收起路径输入行
    var seenPath by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(listing?.path) {
        if (seenPath != null && seenPath != listing?.path) editingPath = false
        seenPath = listing?.path
    }
    // 返回手势：先收起路径输入行和新建的编辑区，再回到上一个文件夹，都没有时离开。写入时不响应
    BackHandler {
        when {
            state.writing -> Unit
            editingPath -> editingPath = false
            !actions.onBack() -> onLeave()
        }
    }
    val registered = remember(workspaces) { workspaces.map { pathKey(it.path) }.toSet() }
    val blocking = state.error?.takeIf { it.blocksPage || listing == null }
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.page)
            .navigationBarsPadding()
            .imePadding()
            .testTag("add-project"),
    ) {
        DesignBackBar(onBack = onLeave, title = stringResource(R.string.project_add), subtitle = hostName)
        if (listing != null) {
            LocationRow(listing, enabled = !state.writing, onBrowse = actions.onBrowse, onTypePath = { editingPath = !editingPath })
            if (editingPath) PathRow(listing.path, listing.home, enabled = !state.writing, onGo = actions.onBrowse)
            pathErrorText(state)?.let {
                Text(
                    stringResource(it),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.danger,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 6.dp).testTag("project-path-error"),
                )
            }
            QuickFolders(quickFolders(listing.home, workspaces), listing, enabled = !state.writing, onBrowse = actions.onBrowse)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                blocking != null -> BlockedPanel(blocking, hostName, actions.onRetry) { choosingRepair = true }
                listing == null ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { StatusMarker(StatusMark.RUNNING) }
                else -> FolderList(state, listing, registered, actions)
            }
        }
        BottomBar(state, registered, blocked = blocking != null, actions)
    }
    if (choosingRepair) {
        PairMethodDialog(
            title = stringResource(R.string.repair_method_title),
            onChoose = { manual ->
                choosingRepair = false
                onRepair(manual)
            },
            onDismiss = { choosingRepair = false },
        )
    }
}

/** 去不了的路径：列表留在原来的文件夹，在这一行下面用红字说。 */
private fun pathErrorText(state: ProjectState): Int? =
    when (state.error) {
        ProjectError.INVALID -> R.string.project_path_invalid
        ProjectError.UNAVAILABLE -> R.string.project_path_unavailable
        ProjectError.FAILED -> R.string.project_read_failed
        else -> null
    }?.takeIf { state.listing != null }

@Composable
private fun folderLabel(
    path: String,
    home: String,
): String = if (samePath(path, home)) stringResource(R.string.project_home) else folderName(path)

/** 面包屑加「输入路径」图标。路径太长时横向滚动，停在最右边。 */
@Composable
private fun LocationRow(
    listing: DirectoryListing,
    enabled: Boolean,
    onBrowse: (String) -> Unit,
    onTypePath: () -> Unit,
) {
    val colors = DesignTheme.colors
    val crumbs = crumbsOf(listing.path, listing.home)
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState(), reverseScrolling = true)
                .testTag("project-crumbs"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            crumbs.forEachIndexed { i, crumb ->
                val last = i == crumbs.lastIndex
                if (i > 0) Text("›", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary.copy(alpha = 0.6f))
                Text(
                    crumb.label ?: stringResource(R.string.project_home),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    fontWeight = if (last) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (last) colors.text else colors.textSecondary,
                    maxLines = 1,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = enabled && !last, role = Role.Button) { onBrowse(crumb.path) }
                            .heightIn(min = 36.dp)
                            .padding(horizontal = 6.dp, vertical = 7.dp)
                            .testTag("crumb:$i"),
                )
            }
        }
        IconButton(onClick = onTypePath, enabled = enabled, modifier = Modifier.testTag("project-type-path")) {
            Icon(
                painterResource(R.drawable.ic_dsh_type),
                stringResource(R.string.project_type_path),
                Modifier.size(20.dp),
                tint = colors.textSecondary,
            )
        }
    }
}

/** 输入路径：等宽字体，打开时填好当前路径。`~` 开头的按主目录算。 */
@Composable
private fun PathRow(
    current: String,
    home: String,
    enabled: Boolean,
    onGo: (String) -> Unit,
) {
    val colors = DesignTheme.colors
    var text by rememberSaveable { mutableStateOf(current) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val label = stringResource(R.string.project_path)
    val go = {
        val target = expandHome(text.trim(), home)
        if (target.isNotEmpty()) onGo(target)
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            enabled = enabled,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = CodeFontFamily, fontSize = 14.sp, color = colors.text),
            cursorBrush = SolidColor(colors.text),
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Go,
                ),
            keyboardActions = KeyboardActions(onGo = { go() }),
            modifier =
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.panel)
                    .border(1.dp, colors.focusBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp)
                    .focusRequester(focus)
                    .semantics { contentDescription = label }
                    .testTag("project-path-input"),
            decorationBox = { field -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) { field() } },
        )
        BlockButton(stringResource(R.string.project_go), go, primary = true, enabled = enabled && text.isNotBlank())
    }
}

/** 「常用」：主目录和已有项目最常在的文件夹。当前文件夹那个是主色底。 */
@Composable
private fun QuickFolders(
    folders: List<String>,
    listing: DirectoryListing,
    enabled: Boolean,
    onBrowse: (String) -> Unit,
) {
    val colors = DesignTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.project_quick), style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        folders.forEach { folder ->
            val here = samePath(folder, listing.path)
            Box(
                Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(if (here) colors.accent else colors.fill)
                    .clickable(enabled = enabled && !here, role = Role.Button) { onBrowse(folder) }
                    .padding(horizontal = 12.dp)
                    .testTag("quick:${folderName(folder)}"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    folderLabel(folder, listing.home),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (here) colors.onAccent else colors.text,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun FolderList(
    state: ProjectState,
    listing: DirectoryListing,
    registered: Set<String>,
    actions: AddProjectActions,
) {
    val colors = DesignTheme.colors
    var showHidden by rememberSaveable(listing.path) { mutableStateOf(false) }
    val hiddenCount = listing.entries.count { it.hidden }
    val shown = listing.entries.filter { showHidden || !it.hidden }
    val highlight =
        when (val note = state.note) {
            is ProjectNote.NotAdded -> note.path
            is ProjectNote.Unconfirmed -> note.found?.path
            else -> null
        }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp).testTag("project-folders")) {
        state.newFolder?.let { folder ->
            item(key = "new-folder") { NewFolderEditor(state, folder, listing, actions) }
        }
        item(key = "header") {
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.project_folders_in, folderLabel(listing.path, listing.home)),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (state.loading) {
                    StatusMarker(StatusMark.RUNNING)
                } else {
                    Text("${shown.size}", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
            }
            DesignDivider()
        }
        if (shown.isEmpty()) {
            item(key = "empty") {
                Text(
                    stringResource(R.string.project_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        }
        items(shown, key = { "entry:${it.path}" }) { entry ->
            FolderRow(
                entry,
                added = pathKey(entry.path) in registered,
                highlighted = highlight != null && samePath(highlight, entry.path),
                enabled = !state.writing,
                onClick = { actions.onBrowse(entry.path) },
            )
        }
        if (hiddenCount > 0) {
            item(key = "hidden") {
                FooterLink(
                    if (showHidden) {
                        stringResource(R.string.project_hidden_less)
                    } else {
                        stringResource(R.string.project_hidden_more, hiddenCount)
                    },
                    Modifier.testTag("project-hidden-toggle"),
                ) { showHidden = !showHidden }
            }
        }
        if (listing.truncated) {
            item(key = "truncated") {
                Text(
                    stringResource(R.string.project_truncated),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        }
    }
}

/** 一个文件夹：图标、名字、「已添加」、小箭头，点了走进去。高亮的那一行用淡琥珀底（要你确认）。 */
@Composable
private fun FolderRow(
    entry: DirectoryEntry,
    added: Boolean,
    highlighted: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = DesignTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (highlighted) colors.waitingDot.copy(alpha = HIGHLIGHT_ALPHA) else colors.page)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag("folder:${entry.name}"),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                painterResource(R.drawable.ic_dsh_folder),
                null,
                Modifier.size(20.dp),
                tint = if (entry.hidden) colors.textSecondary else colors.text,
            )
            Text(
                entry.name,
                style = MaterialTheme.typography.bodyMedium,
                color = if (entry.hidden) colors.textSecondary else colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (added) {
                Text(
                    stringResource(R.string.project_registered),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                )
            }
            RowChevron()
        }
        DesignDivider()
    }
}

@Composable
private fun FooterLink(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = DesignTheme.colors.text,
        textDecoration = TextDecoration.Underline,
        modifier =
            modifier
                .padding(vertical = 4.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(vertical = 8.dp),
    )
}

/** 新建文件夹：列表最上面原地展开，边输入边检查名称（设计规格 7.15）。 */
@Composable
private fun NewFolderEditor(
    state: ProjectState,
    folder: NewFolder,
    listing: DirectoryListing,
    actions: AddProjectActions,
) {
    val colors = DesignTheme.colors
    // 输入的字留在界面里（不经过视图模型绕一圈），免得打断输入法
    var text by rememberSaveable { mutableStateOf(folder.name) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val here = folderLabel(listing.path, listing.home)
    val problem = folderNameProblem(text, listing.entries, isWindowsPath(listing.path))
    val creating = state.writing
    val canCreate = state.canCreate && text == folder.name
    val label = stringResource(R.string.project_new_folder_name)
    Column(
        Modifier
            .padding(top = 10.dp, bottom = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.panel)
            .border(1.dp, colors.focusBorder, RoundedCornerShape(20.dp))
            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 12.dp)
            .testTag("project-new-folder"),
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        BasicTextField(
            value = text,
            onValueChange = {
                text = it
                actions.onName(it)
            },
            enabled = !creating,
            singleLine = true,
            textStyle = MaterialTheme.typography.input.copy(color = colors.text),
            cursorBrush = SolidColor(colors.text),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (canCreate) actions.onCreate() }),
            modifier =
                Modifier
                    .padding(top = 6.dp)
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.page)
                    .border(1.dp, colors.panelBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp)
                    .focusRequester(focus)
                    .semantics { contentDescription = label }
                    .testTag("project-new-name"),
            decorationBox = { field -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) { field() } },
        )
        NameMessage(problem, folder.rejected.takeIf { text == folder.name }, here, text, actions.onOpenExisting)
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillButton(stringResource(R.string.action_cancel), actions.onCancelNewFolder, enabled = !creating)
            BarButton(
                stringResource(if (creating) R.string.project_creating else R.string.project_create_and_add),
                onClick = actions.onCreate,
                primary = true,
                enabled = canCreate,
                busy = creating,
                modifier = Modifier.testTag("project-create"),
            )
        }
    }
}

/** 名称下面的一行：平时说会建在哪，有问题时用红字说哪里不对。 */
@Composable
private fun NameMessage(
    problem: NameProblem?,
    rejected: ProjectError?,
    here: String,
    name: String,
    onOpenExisting: () -> Unit,
) {
    val colors = DesignTheme.colors
    val style = MaterialTheme.typography.bodySmall
    val modifier = Modifier.padding(top = 6.dp).testTag("project-name-message")
    if (problem == NameProblem.EXISTS) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.project_name_exists, here, name),
                style = style,
                color = colors.danger,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                stringResource(R.string.project_use_existing),
                style = style,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                textDecoration = TextDecoration.Underline,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(role = Role.Button, onClick = onOpenExisting)
                        .padding(horizontal = 2.dp, vertical = 4.dp)
                        .testTag("project-use-existing"),
            )
        }
        return
    }
    val error =
        when (problem) {
            NameProblem.TOO_LONG -> stringResource(R.string.project_name_too_long, FOLDER_NAME_LIMIT)
            NameProblem.CHARACTERS -> stringResource(R.string.project_name_characters)
            NameProblem.ENDING -> stringResource(R.string.project_name_ending)
            NameProblem.RESERVED -> stringResource(R.string.project_name_reserved)
            NameProblem.EXISTS, null ->
                when (rejected) {
                    ProjectError.EXISTS -> stringResource(R.string.project_rejected_exists)
                    ProjectError.INVALID -> stringResource(R.string.project_rejected_invalid)
                    ProjectError.UNAVAILABLE -> stringResource(R.string.project_rejected_unavailable)
                    ProjectError.OFFLINE -> stringResource(R.string.project_rejected_offline)
                    ProjectError.FAILED -> stringResource(R.string.project_reason_failed)
                    else -> null
                }
        }
    Text(
        error ?: stringResource(R.string.project_new_folder_hint, here),
        style = style,
        color = if (error != null) colors.danger else colors.textSecondary,
        modifier = modifier,
    )
}

/** 连不上时：列表换成一句话和一个按钮。指纹不对只有「重新配对」，没有继续的选项。 */
@Composable
private fun BlockedPanel(
    error: ProjectError,
    hostName: String,
    onRetry: () -> Unit,
    onRepair: () -> Unit,
) {
    val colors = DesignTheme.colors
    val (title, detail) =
        when (error) {
            ProjectError.OFFLINE -> R.string.project_offline_title to stringResource(R.string.project_offline_detail, hostName)
            ProjectError.NEEDS_PAIRING -> R.string.project_needs_pairing_title to stringResource(R.string.project_needs_pairing_detail)
            ProjectError.FINGERPRINT -> R.string.project_fingerprint_title to stringResource(R.string.project_fingerprint_detail)
            ProjectError.UPGRADE -> R.string.project_upgrade_title to stringResource(R.string.project_upgrade_detail)
            ProjectError.INVALID -> R.string.project_load_failed_title to stringResource(R.string.project_path_invalid)
            ProjectError.UNAVAILABLE -> R.string.project_load_failed_title to stringResource(R.string.project_path_unavailable)
            ProjectError.EXISTS, ProjectError.FAILED -> R.string.project_load_failed_title to stringResource(R.string.project_read_failed)
        }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 48.dp)
            .testTag("project-blocked"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 17.sp),
            color = colors.text,
            textAlign = TextAlign.Center,
        )
        Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, textAlign = TextAlign.Center)
        when (error) {
            ProjectError.NEEDS_PAIRING, ProjectError.FINGERPRINT ->
                PillButton(stringResource(R.string.host_repair), onRepair, Modifier.padding(top = 8.dp), primary = true)
            ProjectError.UPGRADE -> Unit
            else -> PillButton(stringResource(R.string.action_retry), onRetry, Modifier.padding(top = 8.dp))
        }
    }
}

/** 底栏：「新建文件夹」和写明会加哪个的主按钮；需要时上面一行琥珀色说明。 */
@Composable
private fun BottomBar(
    state: ProjectState,
    registered: Set<String>,
    blocked: Boolean,
    actions: AddProjectActions,
) {
    val colors = DesignTheme.colors
    val listing = state.listing
    Column(Modifier.fillMaxWidth().background(colors.page)) {
        DesignDivider()
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            noteText(state, listing)?.let { NoteLine(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                BarButton(
                    stringResource(R.string.project_new_folder),
                    onClick = actions.onStartNewFolder,
                    icon = R.drawable.ic_dsh_plus,
                    enabled = state.canStartNewFolder && !blocked,
                    modifier = Modifier.testTag("project-new-folder-button"),
                )
                val target = state.target
                val adding = state.writing && state.newFolder == null
                val label =
                    when {
                        adding -> stringResource(R.string.project_adding)
                        target == null || listing == null -> stringResource(R.string.project_add)
                        state.note is ProjectNote.NotAdded -> stringResource(R.string.project_retry_add, folderName(target))
                        samePath(target, listing.path) && pathKey(target) in registered -> stringResource(R.string.project_use_this)
                        else -> stringResource(R.string.project_add_named, folderLabel(target, listing.home))
                    }
                BarButton(
                    label,
                    onClick = actions.onAdd,
                    primary = true,
                    enabled = state.canAdd && !blocked,
                    busy = adding,
                    modifier = Modifier.weight(1f).testTag("project-add"),
                )
            }
        }
    }
}

@Composable
private fun noteText(
    state: ProjectState,
    listing: DirectoryListing?,
): String? =
    when (val note = state.note) {
        null -> null
        is ProjectNote.NotAdded -> stringResource(R.string.project_not_added, folderName(note.path))
        is ProjectNote.Unconfirmed ->
            when {
                !note.checked -> stringResource(R.string.project_unconfirmed_checking)
                note.found != null -> stringResource(R.string.project_unconfirmed_found, note.found.name)
                else -> stringResource(R.string.project_unconfirmed_missing, note.name)
            }
        is ProjectNote.AddFailed ->
            stringResource(
                R.string.project_add_failed,
                listing?.let { folderLabel(note.path, it.home) } ?: folderName(note.path),
                stringResource(
                    when (note.error) {
                        ProjectError.OFFLINE -> R.string.project_reason_offline
                        ProjectError.UNAVAILABLE -> R.string.project_reason_unavailable
                        ProjectError.INVALID -> R.string.project_reason_invalid
                        else -> R.string.project_reason_failed
                    },
                ),
            )
    }

/** 要你决定下一步的说明：琥珀色字，前面一个琥珀点。 */
@Composable
private fun NoteLine(text: String) {
    Row(Modifier.testTag("project-note"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatusMarker(StatusMark.WAITING, Modifier.padding(top = 6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = DesignTheme.colors.waitingText)
    }
}

/** 底栏和编辑区的按钮：高 44、全圆角；主按钮是主色底，进行中前面转圈。 */
@Composable
private fun BarButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    busy: Boolean = false,
    icon: Int? = null,
) {
    val colors = DesignTheme.colors
    val content = if (primary) colors.onAccent else colors.text
    Row(
        modifier
            .height(44.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(if (primary) colors.accent else colors.fill)
            .clickable(enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .alpha(if (enabled || busy) 1f else DISABLED_ALPHA)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        if (busy) {
            BusySpinner(content)
        } else if (icon != null) {
            Icon(painterResource(icon), null, Modifier.size(16.dp), tint = content)
        }
        Text(
            text,
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp),
            fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Normal,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 主按钮里的转圈：按钮上的字色，转一圈 0.9 秒。 */
@Composable
private fun BusySpinner(color: Color) {
    CircularProgressIndicator(
        modifier = Modifier.size(14.dp),
        color = color,
        trackColor = color.copy(alpha = 0.35f),
        strokeWidth = 2.dp,
    )
}

private const val DISABLED_ALPHA = 0.38f
private const val HIGHLIGHT_ALPHA = 0.14f
