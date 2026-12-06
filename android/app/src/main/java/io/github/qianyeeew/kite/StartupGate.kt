package io.github.qianyeeew.kite

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 启动页什么时候可以退场（设计规格「启动页」）：**只等本地数据**读出第一份，不等网络，连不上电脑也先进首页，
 * 在首页说明连接状态。读得太慢、读坏了也最多挡 [maxWaitMillis]，之后由首页自己处理。
 *
 * [ready] 在启动页每画一帧时读一次（`setKeepOnScreenCondition`），所以只是一个标记。
 */
class StartupGate(
    scope: CoroutineScope,
    localData: List<Flow<*>>,
    maxWaitMillis: Long = MAX_WAIT_MILLIS,
) {
    @Volatile
    var ready: Boolean = false
        private set

    init {
        scope.launch {
            try {
                withTimeoutOrNull(maxWaitMillis) {
                    // 读坏了（抛异常）也算读完：首页会按读到的样子显示
                    localData.forEach { data -> data.catch { }.firstOrNull() }
                }
            } finally {
                ready = true
            }
        }
    }

    companion object {
        const val MAX_WAIT_MILLIS = 1_500L
    }
}
