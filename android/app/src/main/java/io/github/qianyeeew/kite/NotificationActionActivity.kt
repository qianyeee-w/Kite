package io.github.qianyeeew.kite

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.res.stringResource
import io.github.qianyeeew.kite.data.api.ApprovalDecision
import io.github.qianyeeew.kite.service.ActionRequest
import io.github.qianyeeew.kite.service.NotificationActionGate
import io.github.qianyeeew.kite.service.NotificationActionRunner
import io.github.qianyeeew.kite.service.Notifier
import io.github.qianyeeew.kite.service.TakenAction
import io.github.qianyeeew.kite.ui.KiteTheme
import io.github.qianyeeew.kite.ui.common.DesignDialog
import io.github.qianyeeew.kite.ui.common.DialogAction

/**
 * 通知里审批按钮的入口（ADR 0018）。不对外开放、透明，只有「以后都允许」的确认框会显示出来。
 *
 * 1. 取出 Intent 里的令牌（一次有效）。用过的什么都不做；不认识的（伪造的、进程重启前的）不提交，只打开 Kite。
 * 2. 第二道解锁检查（[NotificationActionGate]）：还锁着就请用户解锁，取消或失败都不发请求，通知原样换上新按钮。
 *    为了在安卓 8–11 的锁屏上也能请求解锁，这个 Activity 设了 showWhenLocked；解锁之前它什么也不显示。
 * 3. 「以后都允许」先确认；其余的直接交给 [NotificationActionRunner] 核对、提交。
 */
class NotificationActionActivity : ComponentActivity() {
    private val runner: NotificationActionRunner get() = (application as KiteApp).container.notificationActions

    /** 取出来还没有提交、也没有放弃的事。Activity 被关掉时（按了 Home、取消确认）把按钮还给通知。 */
    private var pending: ActionRequest? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        val token = intent?.data?.takeIf { it.scheme == Notifier.ACTION_SCHEME }?.schemeSpecificPart
        val taken = runner.take(token)
        if (taken is TakenAction.Used) {
            finish()
            return
        }
        pending = (taken as? TakenAction.Fresh)?.request
        val keyguard = getSystemService(KeyguardManager::class.java)
        NotificationActionGate(
            isLocked = { keyguard.isKeyguardLocked },
            requestUnlock = { onResult ->
                keyguard.requestDismissKeyguard(
                    this,
                    object : KeyguardManager.KeyguardDismissCallback() {
                        override fun onDismissSucceeded() = onResult(true)

                        override fun onDismissCancelled() = onResult(false)

                        override fun onDismissError() = onResult(false)
                    },
                )
            },
        ).pass(proceed = { proceed(taken) }, refuse = ::finish)
    }

    private fun proceed(taken: TakenAction) {
        when (taken) {
            is TakenAction.Fresh ->
                if (taken.request.decision == ApprovalDecision.ALLOW_ALWAYS) {
                    confirmAllowAlways(taken.request)
                } else {
                    submit(taken.request)
                }
            TakenAction.Unknown -> {
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                finish()
            }
            TakenAction.Used -> finish()
        }
    }

    /** 「以后都允许」会写进 agent 在电脑上的允许规则：和会话里一样先确认一次。 */
    private fun confirmAllowAlways(request: ActionRequest) {
        setContent {
            KiteTheme {
                DesignDialog(
                    onDismiss = ::finish,
                    title = stringResource(R.string.attention_allow_always_title),
                    body = stringResource(R.string.attention_allow_always_body),
                    confirm = DialogAction(stringResource(R.string.attention_allow_always_confirm), { submit(request) }),
                    dismiss = DialogAction(stringResource(R.string.action_cancel), ::finish),
                )
            }
        }
    }

    private fun submit(request: ActionRequest) {
        pending = null
        runner.submit(request)
        finish()
    }

    override fun onDestroy() {
        pending?.let(runner::restore)
        pending = null
        super.onDestroy()
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
    }
}
