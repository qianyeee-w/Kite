package io.github.qianyeeew.kite.ui.sessions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.DirectoryEntry
import io.github.qianyeeew.kite.data.api.DirectoryListing
import io.github.qianyeeew.kite.ui.CodeFontFamily
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.common.DesignBackBar
import io.github.qianyeeew.kite.ui.common.DesignDivider
import io.github.qianyeeew.kite.ui.common.StatusMark
import io.github.qianyeeew.kite.ui.common.StatusMarker

/** 两页上的操作，都交给新任务那台电脑上的 [ProjectFlow]。 */
class ProjectPageActions(
    val onBrowse: (String?) -> Unit = {},
    val onSelect: (String) -> Unit = {},
    val onName: (String) -> Unit = {},
    val onMode: (ProjectMode) -> Unit = {},
    val onSubmit: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)

/**
 * 「用已有的文件夹」（画板 `Folders`）和「新建项目」（画板 `NewProject`）：盖在首页上的整页，只有浏览文件夹需要整页。
 * 返回回到新任务的输入框，写的字还在。登记好以后由首页把项目选进输入框（[HomeViewModel.useProject]）。
 * [projects] 是这台电脑上已经登记的项目，对应的文件夹标「已是项目」。
 */
@Composable
internal fun ProjectPage(
    state: ProjectState,
    hostName: String,
    projects: List<String>,
    actions: ProjectPageActions,
) {
    val colors = DesignTheme.colors
    val create = state.mode == ProjectMode.CREATE
    BackHandler { actions.onDismiss() }
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.page)
            // 整页盖在首页上：点不到下面
            .pointerInput(Unit) {}
            .imePadding()
            .testTag(if (create) "new-project" else "folders"),
    ) {
        DesignBackBar(
            onBack = actions.onDismiss,
            title = stringResource(if (create) R.string.new_task_create_project else R.string.new_task_use_folder),
            subtitle = stringResource(if (create) R.string.new_project_on_host else R.string.folders_on_host, hostName),
        )
        val listing = state.listing
        val busy = state.loading || state.writing
        val blocked = state.error in BLOCKING
        PathBar(listing, trailing = create, enabled = !busy && !blocked && state.registrationPath == null, onBrowse = actions.onBrowse)
        Column(Modifier.weight(1f)) {
            PageNotices(state, actions.onRetry)
            if (create) {
                NewProjectForm(state, projects, enabled = !busy && !blocked, onName = actions.onName)
            } else {
                FolderList(state, projects, enabled = !busy && !blocked, actions)
            }
        }
        BottomBar {
            if (create) {
                CreateButtons(state, actions)
            } else {
                FolderButtons(state, actions)
            }
        }
    }
}

/** 这些错误下什么都不能做，只能回去（重新配对、升级电脑端）。 */
private val BLOCKING = setOf(ProjectError.NEEDS_PAIRING, ProjectError.FINGERPRINT, ProjectError.UPGRADE)

/** 名字的问题写在输入框下面，不在上面的提示里重复。 */
private val NAME_ERRORS = setOf(ProjectError.INVALID, ProjectError.EXISTS)

/** 顶部可点的路径（「~ / code」），下面一条线把「在哪」和「有什么」分开。新建项目时末尾多一个「/」：建在这里面。 */
@Composable
private fun PathBar(
    listing: DirectoryListing?,
    trailing: Boolean,
    enabled: Boolean,
    onBrowse: (String?) -> Unit,
) {
    val colors = DesignTheme.colors
    val scroll = rememberScrollState()
    val parts = listing?.let(::crumbs).orEmpty()
    // 路径长时停在最右边（当前文件夹）
    LaunchedEffect(listing?.path) { scroll.scrollTo(scroll.maxValue) }
    val label = stringResource(if (trailing) R.string.new_project_where_label else R.string.folders_path_label)
    val style = MaterialTheme.typography.bodyMedium.copy(fontFamily = CodeFontFamily, fontSize = 14.sp)
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .horizontalScroll(scroll)
                .padding(start = 14.dp, end = 14.dp, bottom = 6.dp)
                .semantics { contentDescription = label }
                .testTag("project-path"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            parts.forEachIndexed { index, crumb ->
                if (index > 0) Text("/", style = style, color = colors.stepMuted)
                if (index == parts.lastIndex) {
                    Text(
                        crumb.label,
                        style = style.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.text,
                        modifier = Modifier.padding(horizontal = 8.dp).testTag("project-path:current"),
                    )
                } else {
                    Box(
                        Modifier
                            .height(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = enabled, role = Role.Button) { onBrowse(crumb.path) }
                            .padding(horizontal = 8.dp)
                            .testTag("project-path:${crumb.path}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(crumb.label, style = style, color = colors.link)
                    }
                }
            }
            if (trailing && parts.isNotEmpty()) Text("/", style = style, color = colors.stepMuted)
        }
        DesignDivider()
    }
}

/** 读的时候的圆环，读不出来、做不成的原因（朱红字）和恢复的说法。 */
@Composable
private fun PageNotices(
    state: ProjectState,
    onRetry: () -> Unit,
) {
    val colors = DesignTheme.colors
    val lines =
        buildList {
            when {
                state.uncertainCreation -> add(R.string.project_uncertain)
                state.directoryCreated && state.error != null -> add(R.string.project_partial)
            }
            // 新建项目时名字的问题写在输入框下面
            val nameError = state.mode == ProjectMode.CREATE && !state.listingFailed && state.registrationPath == null
            state.error?.takeUnless { it in NAME_ERRORS && nameError }?.let { add(projectErrorText(it)) }
        }
    if (!state.loading && lines.isEmpty()) return
    Column(
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (state.loading) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusMarker(StatusMark.LOADING)
                Text(stringResource(R.string.project_loading), style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            }
        }
        lines.forEach { line ->
            Text(
                stringResource(line),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, lineHeight = 20.sp),
                color = colors.danger,
                modifier = Modifier.testTag("project-error"),
            )
        }
        if (state.listingFailed && state.error !in BLOCKING) {
            Text(
                stringResource(R.string.folders_retry),
                style = MaterialTheme.typography.labelLarge,
                color = colors.link,
                modifier =
                    Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onRetry)
                        .padding(vertical = 12.dp)
                        .testTag("project-retry"),
            )
        }
    }
}

/**
 * 当前文件夹里的子文件夹，每行点名字是选中（再点一次取消），点右边的箭头是进到里面；已经是项目的标「已是项目」。
 * 隐藏文件夹默认收起。
 */
@Composable
private fun ColumnScope.FolderList(
    state: ProjectState,
    projects: List<String>,
    enabled: Boolean,
    actions: ProjectPageActions,
) {
    val colors = DesignTheme.colors
    val listing = state.listing ?: return
    var showHidden by rememberSaveable(listing.path) { mutableStateOf(false) }
    val hidden = listing.entries.count { it.hidden }
    val shown = listing.entries.filter { showHidden || !it.hidden }
    val choosable = enabled && state.registrationPath == null
    LazyColumn(
        Modifier.weight(1f).selectableGroup().testTag("folders-list"),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (shown.isEmpty() && !state.loading) {
            item(key = "empty") { Hint(stringResource(R.string.folders_empty), Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) }
        }
        items(shown, key = { it.path }) { entry ->
            FolderRow(
                entry,
                selected = entry.path == state.selected,
                project = projects.any { samePath(it, entry.path) },
                enabled = choosable,
                onSelect = { actions.onSelect(entry.path) },
                onEnter = { actions.onBrowse(entry.path) },
            )
        }
        if (hidden > 0) {
            item(key = "hidden") {
                Text(
                    if (showHidden) stringResource(R.string.folders_hide_hidden) else stringResource(R.string.folders_show_hidden, hidden),
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
                    color = colors.textSecondary,
                    modifier =
                        Modifier
                            .padding(top = 6.dp)
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button) { showHidden = !showHidden }
                            .padding(horizontal = 12.dp, vertical = 13.dp)
                            .testTag("folders-hidden"),
                )
            }
        }
        if (listing.truncated) {
            item(
                key = "truncated",
            ) { Hint(stringResource(R.string.folders_truncated), Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) }
        }
        item(key = "help") { Hint(stringResource(R.string.folders_help), Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) }
    }
}

@Composable
private fun Hint(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp, lineHeight = 19.sp),
        color = DesignTheme.colors.textSecondary,
        modifier = modifier,
    )
}

/** 一个子文件夹：选中时白底、2dp 墨色描边，图标实心，名字加粗，箭头左边出现一条分隔。 */
@Composable
private fun FolderRow(
    entry: DirectoryEntry,
    selected: Boolean,
    project: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    onEnter: () -> Unit,
) {
    val colors = DesignTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) colors.panel else Color.Transparent)
            .then(if (selected) Modifier.border(2.dp, colors.text, shape) else Modifier)
            .testTag("folder:${entry.name}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = 54.dp)
                .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
                .padding(start = 12.dp, end = 4.dp)
                .testTag("folder-select:${entry.name}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                painterResource(if (selected) R.drawable.ic_dsh_folder_filled else R.drawable.ic_dsh_folder),
                null,
                Modifier.size(20.dp),
                tint = if (selected) colors.text else colors.textSecondary,
            )
            Text(
                entry.name,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 21.sp),
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (project) {
                Text(
                    stringResource(R.string.folders_is_project),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                )
            }
        }
        val split = if (selected) colors.divider else Color.Transparent
        Box(
            Modifier
                .width(48.dp)
                .height(54.dp)
                .drawBehind { drawLine(split, Offset(0f, 0f), Offset(0f, size.height), strokeWidth = 1.dp.toPx()) }
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.folders_enter, entry.name),
                    onClick = onEnter,
                ).testTag("folder-enter:${entry.name}"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_dsh_chevron_right),
                stringResource(R.string.folders_enter, entry.name),
                Modifier.size(16.dp),
                tint = colors.stepMuted,
            )
        }
    }
}

/**
 * 新建项目：白色卡片里写新文件夹的名字（等宽 18 号），下面实时写出「会建在 ~/code/kite-docs」；名字不合法、重名时
 * 在输入框下面用朱红字说明。下面列出这里已经有的文件夹，避免重名。
 */
@Composable
private fun ColumnScope.NewProjectForm(
    state: ProjectState,
    projects: List<String>,
    enabled: Boolean,
    onName: (String) -> Unit,
) {
    val colors = DesignTheme.colors
    val listing = state.listing
    val retrying = state.registrationPath != null
    val problem =
        nameProblem(state.name, listing)
            ?: when (state.error.takeIf { !state.listingFailed }) {
                ProjectError.INVALID -> NameProblem.INVALID
                ProjectError.EXISTS -> NameProblem.EXISTS
                else -> null
            }
    val card = RoundedCornerShape(18.dp)
    val label = stringResource(R.string.new_project_name_label)
    Column(
        Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(card)
                .background(colors.panel)
                .border(1.5.dp, colors.text, card)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium.copy(lineHeight = 18.sp), color = colors.textSecondary)
            Row(
                Modifier.padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(painterResource(R.drawable.ic_dsh_folder_add), null, Modifier.size(22.dp), tint = colors.text)
                BasicTextField(
                    value = if (retrying) folderName(checkNotNull(state.registrationPath)) else state.name,
                    onValueChange = onName,
                    enabled = enabled && !retrying,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = CodeFontFamily, fontSize = 18.sp, color = colors.text),
                    cursorBrush = SolidColor(colors.run),
                    keyboardOptions =
                        KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done,
                        ),
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .semantics { contentDescription = label }
                            .testTag("new-project-name"),
                    decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) { field() } },
                )
            }
            problem?.let {
                Text(
                    when (it) {
                        NameProblem.INVALID -> stringResource(R.string.new_project_invalid)
                        NameProblem.EXISTS -> stringResource(R.string.new_project_exists, state.name)
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, lineHeight = 20.sp),
                    color = colors.danger,
                    modifier = Modifier.padding(top = 6.dp).testTag("new-project-problem"),
                )
            }
            if (listing != null) {
                DesignDivider(Modifier.padding(top = 10.dp))
                val target = state.registrationPath ?: childPath(listing.path, state.name)
                val template = stringResource(R.string.new_project_will_be)
                val before = template.substringBefore("%1\$s")
                val after = template.substringAfter("%1\$s")
                Text(
                    buildAnnotatedString {
                        append(before)
                        withStyle(SpanStyle(fontFamily = CodeFontFamily, fontSize = 12.5.sp, color = colors.text)) {
                            append(shortPath(target, listing.home))
                        }
                        append(after)
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, lineHeight = 20.sp),
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 10.dp).testTag("new-project-where"),
                )
            }
        }
        val existing = listing?.entries.orEmpty().filterNot { it.hidden }
        if (listing != null && existing.isNotEmpty()) {
            Column {
                Text(
                    stringResource(
                        R.string.new_project_existing,
                        folderName(listing.path).let { if (samePath(listing.path, listing.home)) "~" else it },
                    ),
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, lineHeight = 20.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp).semantics { heading() },
                )
                existing.forEach { entry ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .padding(horizontal = 4.dp)
                            .testTag("new-project-existing:${entry.name}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_dsh_folder), null, Modifier.size(18.dp), tint = colors.stepMuted)
                        Text(
                            entry.name,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (projects.any { samePath(it, entry.path) }) {
                            Text(
                                stringResource(R.string.folders_is_project),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary,
                            )
                        }
                    }
                    DesignDivider()
                }
            }
        }
    }
}

/** 底部操作栏：白底，上面一条线。 */
@Composable
private fun BottomBar(content: @Composable ColumnScope.() -> Unit) {
    val colors = DesignTheme.colors
    Column(Modifier.fillMaxWidth().background(colors.panel)) {
        DesignDivider()
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

/** 「用已有的文件夹」的底部：选中的（没选时是当前的）文件夹的完整路径，「在这里新建」和「用 notes-app」。 */
@Composable
private fun FolderButtons(
    state: ProjectState,
    actions: ProjectPageActions,
) {
    val colors = DesignTheme.colors
    val listing = state.listing
    val target = state.registrationPath ?: state.selected ?: listing?.path
    val ready = listing != null && !state.loading && !state.listingFailed && state.error !in BLOCKING
    if (target != null && listing != null) {
        Text(
            shortPath(target, listing.home),
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = CodeFontFamily, fontSize = 12.5.sp, lineHeight = 18.sp),
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
            modifier = Modifier.padding(horizontal = 4.dp).testTag("folders-target"),
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PageButton(
            stringResource(R.string.folders_create_here),
            enabled = ready && !state.writing,
            modifier = Modifier.weight(1f).testTag("folders-create-here"),
        ) { actions.onMode(ProjectMode.CREATE) }
        PageButton(
            when {
                state.writing -> stringResource(R.string.project_saving)
                state.registrationPath != null -> stringResource(R.string.project_retry_register)
                else -> stringResource(R.string.folders_use, folderName(target.orEmpty()))
            },
            primary = true,
            enabled = ready && !state.writing && target != null,
            modifier = Modifier.weight(1.4f).testTag("folders-use"),
            onClick = actions.onSubmit,
        )
    }
}

/** 新建项目的底部：「换个位置」回到浏览，「新建并用它」。 */
@Composable
private fun CreateButtons(
    state: ProjectState,
    actions: ProjectPageActions,
) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    val listing = state.listing
    val retrying = state.registrationPath != null
    val ready = listing != null && !state.loading && !state.listingFailed && state.error !in BLOCKING
    val named = state.name.isNotBlank() && nameProblem(state.name, listing) == null && state.error == null
    PageButton(
        stringResource(R.string.new_project_elsewhere),
        outlined = true,
        enabled = !state.writing,
        modifier = Modifier.weight(1f).testTag("new-project-elsewhere"),
    ) { actions.onMode(ProjectMode.IMPORT) }
    PageButton(
        when {
            state.writing -> stringResource(R.string.project_saving)
            retrying -> stringResource(R.string.project_retry_register)
            else -> stringResource(R.string.new_project_create)
        },
        primary = true,
        enabled = ready && !state.writing && !state.uncertainCreation && (retrying || named),
        modifier = Modifier.weight(1.4f).testTag("new-project-create"),
        onClick = actions.onSubmit,
    )
}

/** 底部的大按钮，高 52，全圆角：主操作墨色底白字；次要的是浅填充底，或者墨色描边（「换个位置」）。 */
@Composable
private fun PageButton(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    outlined: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = DesignTheme.colors
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier
            .height(52.dp)
            .clip(shape)
            .background(
                when {
                    primary -> colors.text
                    outlined -> Color.Transparent
                    else -> colors.fill
                },
            ).then(if (outlined) Modifier.border(1.5.dp, colors.text, shape) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
            fontWeight = FontWeight.SemiBold,
            color = if (primary) colors.panel else colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val DISABLED_ALPHA = 0.4f

private fun projectErrorText(error: ProjectError): Int =
    when (error) {
        ProjectError.OFFLINE -> R.string.new_session_offline
        ProjectError.NEEDS_PAIRING -> R.string.new_session_needs_pairing
        ProjectError.FINGERPRINT -> R.string.project_fingerprint
        ProjectError.UPGRADE -> R.string.project_upgrade
        ProjectError.INVALID -> R.string.project_invalid
        ProjectError.UNAVAILABLE -> R.string.project_unavailable
        ProjectError.EXISTS -> R.string.project_exists
        ProjectError.FAILED -> R.string.project_failed
    }
