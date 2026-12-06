package io.github.qianyeeew.kite.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.qianyeeew.kite.ui.CodeFontFamily
import io.github.qianyeeew.kite.ui.DesignTheme

/** 确认框下面的一个按钮。[danger] 是移除、删除这类收不回来的操作：朱色。 */
class DialogAction(
    val text: String,
    val onClick: () -> Unit,
    val danger: Boolean = false,
    val enabled: Boolean = true,
    val tag: String? = null,
)

/**
 * 确认和提示框（设计规格第 10 节「各种确认」）：白色面板、圆角 28，标题 20/28 600，说明 15/24 墨二；
 * 按钮在最下面一排，都是 48 高的胶囊：[dismiss]（一般是「取消」）浅底，[confirm] 墨色底（危险时朱色底）。
 * [extra] 是第三个按钮（例如删除这个地址），在按钮上面单独一行，朱色字、不加底。
 * 框里不加分隔线：标题、说明、内容、按钮靠间距分开。
 */
@Composable
fun DesignDialog(
    onDismiss: () -> Unit,
    title: String,
    body: String? = null,
    confirm: DialogAction? = null,
    dismiss: DialogAction? = null,
    extra: DialogAction? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = DesignTheme.colors
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(colors.panel)
                .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 20.dp),
        ) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 28.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text,
                    modifier = Modifier.semantics { heading() },
                )
                body?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
                        color = colors.textSecondary,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
                Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
            }
            // 第三个按钮（例如删除这个地址）单独一行，靠左，朱色字、不加底
            extra?.let { action ->
                Box(
                    Modifier
                        .padding(top = 4.dp)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable(enabled = action.enabled, role = Role.Button, onClick = action.onClick)
                        .then(action.tag?.let { Modifier.testTag(it) } ?: Modifier)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        action.text,
                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = colors.danger,
                    )
                }
            }
            if (confirm != null || dismiss != null) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    dismiss?.let { action -> DialogButton(action, primary = false, Modifier.weight(1f)) }
                    confirm?.let { action -> DialogButton(action, primary = true, Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun DialogButton(
    action: DialogAction,
    primary: Boolean,
    modifier: Modifier,
) {
    val colors = DesignTheme.colors
    if (primary && action.danger) {
        Box(
            modifier
                .height(48.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(colors.danger)
                .clickable(enabled = action.enabled, role = Role.Button, onClick = action.onClick)
                .then(action.tag?.let { Modifier.testTag(it) } ?: Modifier)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                action.text,
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                fontWeight = FontWeight.SemiBold,
                color = colors.panel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    } else {
        BlockButton(
            action.text,
            action.onClick,
            modifier.then(action.tag?.let { Modifier.testTag(it) } ?: Modifier),
            primary = primary,
            enabled = action.enabled,
            tall = true,
        )
    }
}

/**
 * 框里的单行输入：上面一行小字写这是什么，下面是输入的地方（页面底色、圆角 14，聚焦时墨色描边）；
 * [error] 时在下面用朱红字说明，否则写 [supporting]。
 */
@Composable
fun DesignTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    supporting: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    tag: String? = null,
    placeholder: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions(keyboardType = keyboardType, autoCorrectEnabled = false),
    mono: Boolean = false,
) {
    val colors = DesignTheme.colors
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Column(modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium.copy(lineHeight = 18.sp), color = colors.textSecondary)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle =
                MaterialTheme.typography.bodyLarge.copy(
                    color = colors.text,
                    fontFamily = if (mono) CodeFontFamily else MaterialTheme.typography.bodyLarge.fontFamily,
                ),
            cursorBrush = SolidColor(colors.run),
            keyboardOptions = keyboardOptions,
            modifier =
                Modifier
                    .padding(top = 6.dp)
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = label }
                    .then(tag?.let { Modifier.testTag(it) } ?: Modifier),
            decorationBox = { field ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(shape)
                        .background(colors.page)
                        .border(
                            if (focused || error != null) 1.5.dp else 1.dp,
                            when {
                                error != null -> colors.danger
                                focused -> colors.text
                                else -> colors.panelBorder
                            },
                            shape,
                        ).padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty() && placeholder != null) {
                        Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = colors.stepMuted)
                    }
                    field()
                }
            },
        )
        (error ?: supporting)?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, lineHeight = 20.sp),
                color = if (error != null) colors.danger else colors.textSecondary,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}
