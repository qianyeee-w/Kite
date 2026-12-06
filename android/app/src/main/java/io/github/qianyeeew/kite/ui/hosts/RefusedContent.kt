package io.github.qianyeeew.kite.ui.hosts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.net.Fingerprint
import io.github.qianyeeew.kite.ui.CodeFontFamily
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.common.BlockButton
import io.github.qianyeeew.kite.ui.common.DesignBackBar
import io.github.qianyeeew.kite.ui.common.FINGERPRINT_PREFIX
import io.github.qianyeeew.kite.ui.common.groupFingerprint

/**
 * 已拒绝连接（设计规格第 15 条、画板 `Refused`）：这台电脑出示的证书和配对时记下的不一样。说明发生了什么、可能的原因，
 * 下面是配对时记下的指纹（图案等 P1；这次收到的指纹现在没有记下来，也等 P1）。
 * 只有「重新配对」和「移除这台电脑」，**没有任何继续连接的选项**（安全红线第 2 条）。
 */
@Composable
internal fun RefusedContent(
    name: String,
    fingerprint: Fingerprint?,
    removing: Boolean,
    onBack: () -> Unit,
    onRepair: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = DesignTheme.colors
    Scaffold(
        topBar = { DesignBackBar(onBack, title = name) },
        bottomBar = {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BlockButton(
                    stringResource(R.string.host_repair),
                    onRepair,
                    Modifier.fillMaxWidth().height(54.dp).testTag("refused-repair"),
                    primary = true,
                    tall = true,
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable(enabled = !removing, role = Role.Button, onClick = onRemove)
                        .testTag("refused-remove"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(if (removing) R.string.host_removing else R.string.host_remove_link),
                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = colors.danger,
                    )
                }
            }
        },
        containerColor = colors.page,
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 16.dp)
                .testTag("refused"),
        ) {
            Icon(painterResource(R.drawable.ic_dsh_shield_refused), null, Modifier.size(44.dp), tint = colors.danger)
            Text(
                stringResource(R.string.refused_title),
                style = MaterialTheme.typography.headlineLarge,
                color = colors.text,
                modifier = Modifier.padding(top = 16.dp).semantics { heading() },
            )
            Text(
                stringResource(R.string.refused_body, name),
                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
                color = colors.textSecondary,
                modifier = Modifier.padding(top = 10.dp),
            )
            fingerprint?.let { RecordedFingerprint(it) }
            Text(
                stringResource(R.string.refused_reinstalled),
                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
                color = colors.text,
                modifier = Modifier.padding(top = 24.dp),
            )
        }
    }
}

/** 配对时记下的指纹：白色卡片，等宽字，前 8 位加粗（和电脑配对页一致）。 */
@Composable
private fun RecordedFingerprint(fingerprint: Fingerprint) {
    val colors = DesignTheme.colors
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .padding(top = 24.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel)
            .border(1.dp, colors.panelBorder, shape)
            .padding(14.dp)
            .testTag("refused-fingerprint"),
    ) {
        val grouped = groupFingerprint(fingerprint)
        // 分组后前 8 位是前 9 个字符（中间有一个空格）
        val bold = FINGERPRINT_PREFIX + FINGERPRINT_PREFIX / GROUP - 1
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(grouped.take(bold)) }
                append(grouped.drop(bold))
            },
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = CodeFontFamily, fontSize = 14.sp, lineHeight = 22.sp),
            color = colors.text,
        )
        Text(
            stringResource(R.string.refused_recorded),
            style = MaterialTheme.typography.labelMedium.copy(lineHeight = 18.sp),
            color = colors.textSecondary,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

private const val GROUP = 4
