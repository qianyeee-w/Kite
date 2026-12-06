package io.github.qianyeeew.kite.ui.hosts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.common.BlockButton
import io.github.qianyeeew.kite.ui.common.DesignDialog
import io.github.qianyeeew.kite.ui.common.DialogAction

/**
 * 还没配对电脑时的首页（设计规格第 10 节「空状态」，没有画板，按第 3 到 6 节的规则做）：上面是墨色的风筝和线（不用黄色：
 * 黄色只表示轮到你）、页面标题和一句话说明；要点的都在屏幕下半部分：「扫码配对」，下面「扫不了码？手动输入」。
 */
@Composable
fun NoHostsContent(
    versionName: String,
    onPair: (manual: Boolean) -> Unit,
) {
    val colors = DesignTheme.colors
    Scaffold(
        bottomBar = {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BlockButton(
                    stringResource(R.string.pair_method_scan),
                    { onPair(false) },
                    Modifier.fillMaxWidth().height(54.dp).testTag("no-hosts-scan"),
                    primary = true,
                    tall = true,
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable(role = Role.Button) { onPair(true) }
                        .testTag("no-hosts-manual"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.pair_scan_switch_manual),
                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text,
                    )
                }
                Text(
                    stringResource(R.string.hosts_version, versionName),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
        containerColor = colors.page,
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 48.dp, bottom = 24.dp),
        ) {
            // 启动页那只风筝（停稳的那一帧），染成墨色；骨架和风筝同色，只剩剪影
            Icon(painterResource(R.drawable.splash_kite), null, Modifier.size(112.dp).offset(x = (-20).dp), tint = colors.text)
            Text(
                stringResource(R.string.no_hosts_title),
                style = MaterialTheme.typography.headlineLarge,
                color = colors.text,
                modifier = Modifier.padding(top = 8.dp).semantics { heading() },
            )
            Text(
                stringResource(R.string.no_hosts_body),
                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
                color = colors.textSecondary,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

/** 选择扫码还是手动输入。 */
@Composable
fun PairMethodDialog(
    title: String,
    onChoose: (manual: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    DesignDialog(
        onDismiss = onDismiss,
        title = title,
        dismiss = DialogAction(stringResource(R.string.action_cancel), onDismiss),
    ) {
        BlockButton(stringResource(R.string.pair_method_scan), { onChoose(false) }, Modifier.fillMaxWidth(), primary = true, tall = true)
        BlockButton(stringResource(R.string.pair_method_manual), { onChoose(true) }, Modifier.fillMaxWidth(), tall = true)
    }
}
