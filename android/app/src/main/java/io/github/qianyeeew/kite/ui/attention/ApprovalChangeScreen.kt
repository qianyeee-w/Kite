package io.github.qianyeeew.kite.ui.attention

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.Approval
import io.github.qianyeeew.kite.data.live.HostLiveState
import io.github.qianyeeew.kite.ui.chat.DiffContent
import kotlinx.coroutines.flow.StateFlow

/**
 * 审批改文件时点「看全部」：整屏看要做的改动（还没改）。审批这时还在等，输入框不可用，所以不能长按引用。
 * 审批在别处处理掉以后仍然显示最后一次看到的内容，返回后票据已经收起。
 */
@Composable
fun ApprovalChangeScreen(
    states: StateFlow<Map<String, HostLiveState>>,
    hostId: String,
    attentionId: String,
    onBack: () -> Unit,
) {
    val live by states.collectAsStateWithLifecycle()
    // 处理掉以后事项从状态里消失，继续显示最后一次看到的
    val lastSeen = remember(hostId, attentionId) { arrayOfNulls<Approval>(1) }
    val approval =
        live[hostId]
            ?.attention
            ?.get(attentionId)
            ?.approval
            ?.also { lastSeen[0] = it } ?: lastSeen[0]
    val change = remember(approval) { approval?.let(::approvalChange) }
    DiffContent(
        subtitle = stringResource(R.string.approval_diff_subtitle),
        files = listOfNotNull(change),
        startFile = 0,
        onBack = onBack,
        onQuote = null,
        title = stringResource(R.string.approval_diff_title),
    )
}
