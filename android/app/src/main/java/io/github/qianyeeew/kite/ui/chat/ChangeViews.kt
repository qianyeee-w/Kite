package io.github.qianyeeew.kite.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.ui.CodeTextStyles
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.common.DesignBackBar
import io.github.qianyeeew.kite.ui.common.DesignDivider
import io.github.qianyeeew.kite.ui.common.sessionTitleText

/** 改动卡片上最多列几个文件，再多的写「还有 N 个文件」。 */
const val CHANGE_CARD_FILES = 5

/**
 * 改动卡片（设计规格 docs/design/kite-concept/README.md 第 7 节第 4 条）：一轮结束时列出改了哪些文件和增删行数，
 * 点卡片或「看改动」进看改动，点某个文件直接看那个文件。行数算不出来时只列文件名。
 */
@Composable
fun ChangeCard(
    block: ChatBlock.Changes,
    onOpen: (fileIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DesignTheme.colors
    val shape = RoundedCornerShape(16.dp)
    val open = stringResource(R.string.chat_changes_open)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel)
            .border(1.dp, colors.panelBorder, shape)
            .testTag("change-card"),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(colors.tint)
                .heightIn(min = 44.dp)
                .clickable(role = Role.Button, onClickLabel = open) { onOpen(0) }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.chat_changes_title, block.files.size),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                modifier = Modifier.weight(1f),
            )
            Text(open, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = colors.link)
        }
        block.files.take(CHANGE_CARD_FILES).forEachIndexed { index, file ->
            DesignDivider(color = colors.cardDivider)
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .clickable(role = Role.Button, onClickLabel = open) { onOpen(index) }
                    .padding(horizontal = 14.dp)
                    .testTag("change-file"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    file.name,
                    style = CodeTextStyles.command.copy(fontSize = 13.sp),
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                ChangeCounts(file)
            }
        }
        val more = block.files.size - CHANGE_CARD_FILES
        if (more > 0) {
            DesignDivider(color = colors.cardDivider)
            Text(
                stringResource(R.string.chat_changes_more, more),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 40.dp)
                        .clickable(role = Role.Button, onClickLabel = open) { onOpen(CHANGE_CARD_FILES) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

/** 「+12 −3」：新增绿色、删除朱色，都是等宽粗体。算不出来时什么都不写。 */
@Composable
private fun ChangeCounts(
    file: FileChange,
    selected: Boolean = false,
) {
    val colors = DesignTheme.colors
    val added = file.added ?: return
    val removed = file.removed ?: return
    val style = CodeTextStyles.command.copy(fontWeight = FontWeight.SemiBold)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (added > 0 || removed == 0) {
            Text(stringResource(R.string.chat_step_added, added), style = style, color = if (selected) colors.panel else colors.addedText)
        }
        if (removed > 0) {
            Text(stringResource(R.string.chat_step_removed, removed), style = style, color = if (selected) colors.panel else colors.danger)
        }
    }
}

/**
 * 引用改动里的一行，放进输入框的文字：「引用 backoff.js 里的这一行：」，下一行是 `> ` 加那一行的内容。
 * 只引用内容，不写行号：修改的参数里只有改动前后的片段，没有它在文件里的行号。
 */
fun quoteText(
    lead: String,
    line: String,
): String = "$lead\n> ${line.trim()}\n"

/** 看改动：会话页里点改动卡片进来，和会话页共用一个视图模型。长按一行引用它，回到会话页接着说。 */
@Composable
fun DiffScreen(
    viewModel: ChatViewModel,
    turn: Int,
    startFile: Int,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val files =
        remember(state.items, state.turns) {
            chatBlocks(state.items, state.turns)
                .filterIsInstance<ChatBlock.Changes>()
                .firstOrNull { it.turn == turn }
                ?.files
                .orEmpty()
        }
    DiffContent(
        subtitle = sessionTitleText(state.session?.title),
        files = files,
        startFile = startFile,
        onBack = onBack,
        onQuote = { text ->
            viewModel.insertQuote(text)
            onBack()
        },
    )
}

/**
 * 看改动的内容：顶部按文件切换（选中的是墨色底），下面白底上是整屏的改动对比，长行折行。
 * 一个文件改了几次就分几段，每段上面写「第 N 处改动」。长按一行（不是空行）引用它；[onQuote] 为 null 时不能引用
 * （审批时输入框不可用）。
 */
@Composable
fun DiffContent(
    subtitle: String?,
    files: List<FileChange>,
    startFile: Int,
    onBack: () -> Unit,
    onQuote: ((String) -> Unit)?,
    title: String = stringResource(R.string.diff_title),
) {
    val colors = DesignTheme.colors
    var selected by rememberSaveable { mutableIntStateOf(startFile.coerceIn(0, maxOf(0, files.lastIndex))) }
    Scaffold(
        topBar = { DesignBackBar(onBack, title, subtitle) },
        containerColor = colors.page,
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            val file = files.getOrNull(selected)
            if (file == null) {
                Text(
                    stringResource(R.string.diff_missing),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(20.dp),
                )
                return@Column
            }
            if (files.size > 1) {
                LazyRow(
                    contentPadding =
                        PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 4.dp,
                            bottom = 12.dp,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("diff-files"),
                ) {
                    itemsIndexed(files) { index, f -> FileChip(f, index == selected) { selected = index } }
                }
            }
            DesignDivider()
            val lead = stringResource(R.string.diff_quote, file.name)
            LazyColumn(Modifier.fillMaxSize().background(colors.panel).testTag("diff-lines")) {
                item(key = "path") {
                    Column {
                        Text(
                            file.path,
                            style = CodeTextStyles.diff.copy(lineHeight = 18.sp),
                            color = colors.textSecondary,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp),
                        )
                        DesignDivider()
                    }
                }
                if (file.hunks.isEmpty()) {
                    item(key = "no-content") {
                        Text(
                            stringResource(R.string.diff_no_content),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
                file.hunks.forEachIndexed { h, hunk ->
                    if (file.hunks.size > 1) {
                        item(key = "hunk:$h") {
                            Text(
                                stringResource(R.string.diff_hunk, h + 1),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary,
                                modifier = Modifier.fillMaxWidth().background(colors.tint).padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        }
                    }
                    itemsIndexed(hunk.lines, key = { i, _ -> "line:$h:$i" }) { _, line ->
                        DiffRow(line, onQuote = onQuote?.let { quote -> { quote(quoteText(lead, line.text)) } })
                    }
                    if (hunk.clipped) {
                        item(key = "clipped:$h") {
                            Text(
                                stringResource(R.string.chat_tool_truncated),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                item(key = "end") { Box(Modifier.height(24.dp)) }
            }
        }
    }
}

/** 顶部的文件按钮：文件名（等宽）加增删行数；选中的墨色底、白字。 */
@Composable
private fun FileChip(
    file: FileChange,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = DesignTheme.colors
    Row(
        Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) colors.text else colors.fill)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            file.name,
            style = CodeTextStyles.command.copy(fontSize = 13.sp),
            color = if (selected) colors.panel else colors.text,
            maxLines = 1,
        )
        ChangeCounts(file, selected)
    }
}

/** 改动对比的一行：行首 `+`、`−` 或空，新增和删除整行换底色，不只靠颜色区分。长行折行。 */
@Composable
private fun DiffRow(
    line: DiffLine,
    onQuote: (() -> Unit)?,
) {
    val colors = DesignTheme.colors
    val haptic = LocalHapticFeedback.current
    val (sign, signColor, background) =
        when (line.kind) {
            DiffKind.ADDED -> Triple("+", colors.addedText, colors.diffAdded)
            DiffKind.REMOVED -> Triple("−", colors.danger, colors.diffRemoved)
            DiffKind.CONTEXT -> Triple("", colors.textSecondary, colors.panel)
        }
    val label =
        when (line.kind) {
            DiffKind.ADDED -> stringResource(R.string.chat_diff_added)
            DiffKind.REMOVED -> stringResource(R.string.chat_diff_removed)
            DiffKind.CONTEXT -> null
        }
    val quoteLabel = stringResource(R.string.diff_quote_action)
    Row(
        Modifier
            .fillMaxWidth()
            .background(background)
            .let {
                if (onQuote == null) {
                    it
                } else if (line.text.isBlank()) {
                    // 空行没有可引用的字。它自己要接住触摸：行高不到 48，否则会算到上下可点的行头上，引用了旁边那一行
                    it.pointerInput(Unit) {}
                } else {
                    it.combinedClickable(
                        onLongClickLabel = quoteLabel,
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onQuote()
                        },
                        onClick = {},
                    )
                }
            }.semantics(mergeDescendants = true) { if (label != null) contentDescription = "$label ${line.text}" }
            .padding(start = 16.dp, end = 12.dp)
            .testTag("diff-row"),
    ) {
        Text(
            sign,
            style = CodeTextStyles.diff.copy(lineHeight = 21.sp),
            color = signColor,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(16.dp),
        )
        Text(
            line.text,
            style = CodeTextStyles.diff.copy(fontSize = 12.5.sp, lineHeight = 21.sp),
            color = if (line.kind == DiffKind.CONTEXT) colors.textSecondary else colors.text,
        )
    }
}
