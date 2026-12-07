package io.github.qianyeeew.kite.service

import android.content.Context
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 把通知按钮接到连接和通知上（ADR 0018）。进程里只有一份（`AppContainer.notificationActions`），只在主线程上调用。
 *
 * 提交放在 App 的作用域里跑，不跟着 [io.github.qianyeeew.kite.NotificationActionActivity] 结束。按钮打开 Activity 时
 * 通知栏会收起，所以没有生效的结果除了写回通知，还用 Toast 说一句。
 */
class NotificationActionRunner(
    private val context: Context,
    /** 主线程的作用域。 */
    private val scope: CoroutineScope,
    private val notifier: Notifier,
    private val tokens: ActionTokens,
    private val submitter: NotificationActionSubmitter,
) {
    /** 按钮的令牌对应的事；取出后作废（一次有效）。 */
    fun take(token: String?): TakenAction = tokens.take(token)

    /** 解锁（「以后都允许」还要确认）以后：核对、提交，把结果写回通知。不重试。 */
    fun submit(request: ActionRequest) {
        notifier.showSubmitting(request)
        scope.launch {
            val outcome =
                try {
                    submitter.submit(request)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    ActionOutcome.FAILED
                }
            notifier.showOutcome(request, outcome)
            notifier.outcomeText(request.hostId, outcome)?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
        }
    }

    /** 没有提交（取消了解锁或确认）：通知还在就原样换上新按钮，用户可以再点。 */
    fun restore(request: ActionRequest) = notifier.repost(request.hostId, request.attentionId)
}
