package io.github.qianyeeew.kite.ui.hosts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.net.Fingerprint
import io.github.qianyeeew.kite.ui.CodeFontFamily
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.common.BlockButton
import io.github.qianyeeew.kite.ui.common.DesignBackBar
import io.github.qianyeeew.kite.ui.common.FingerprintPattern
import io.github.qianyeeew.kite.ui.common.fingerprintPrefix

/**
 * 已拒绝连接（设计规格第 15 条、画板 `Refused`）：这台电脑出示的证书和配对时记下的不一样。说明发生了什么、可能的原因，
 * 并排画出「配对时记下的」[recorded] 和「这次收到的」[received] 两个指纹图案（protocol.md 2.3）。
 * 这次收到的只用来给人看；第二道检查拦下时不知道它，只画配对时记下的。
 * 只有「重新配对」和「移除这台电脑」，**没有任何继续连接的选项**（安全红线第 2 条）。
 */
@Composable
internal fun RefusedContent(
    name: String,
    recorded: Fingerprint?,
    received: Fingerprint?,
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
            if (recorded != null || received != null) {
                Row(Modifier.padding(top = 24.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    // 不知道的那一个留空，另一个仍占一半宽
                    PatternFigure(recorded, R.string.refused_recorded, "refused-fingerprint", Modifier.weight(1f))
                    PatternFigure(received, R.string.refused_received, "refused-received", Modifier.weight(1f))
                }
            }
            Text(
                stringResource(if (received != null) R.string.refused_reinstalled_compare else R.string.refused_reinstalled),
                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
                color = colors.text,
                modifier = Modifier.padding(top = 24.dp),
            )
        }
    }
}

/**
 * 一个指纹图案（画板 `Refused` 的 figure）：面板卡片里是白底的图案，下面是指纹的前 8 位（等宽、加粗，和电脑配对页一样）和说明。
 * [fingerprint] 为 null 时什么都不画，只占位。
 */
@Composable
private fun PatternFigure(
    fingerprint: Fingerprint?,
    label: Int,
    tag: String,
    modifier: Modifier,
) {
    if (fingerprint == null) {
        Box(modifier)
        return
    }
    val colors = DesignTheme.colors
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .clip(shape)
            .background(colors.panel)
            .border(1.dp, colors.panelBorder, shape)
            .padding(10.dp)
            .testTag(tag),
    ) {
        FingerprintPattern(fingerprint, Modifier.fillMaxWidth(), gap = 4.dp, padding = 4.dp, radius = 12.dp)
        Text(
            fingerprintPrefix(fingerprint),
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = CodeFontFamily, fontSize = 14.sp, lineHeight = 20.sp),
            fontWeight = FontWeight.Bold,
            color = colors.text,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp),
        )
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelMedium.copy(lineHeight = 18.sp),
            color = colors.textSecondary,
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}
