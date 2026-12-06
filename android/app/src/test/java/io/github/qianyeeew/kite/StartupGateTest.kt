package io.github.qianyeeew.kite

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** 启动页只等本地数据（设计规格「启动页」）：读出第一份就退场，读不出来也最多挡一会儿。 */
@OptIn(ExperimentalCoroutinesApi::class)
class StartupGateTest {
    @Test
    fun staysUntilEveryLocalSourceHasBeenRead() =
        runTest {
            val hosts = MutableSharedFlow<List<String>>()
            val settings = MutableSharedFlow<Boolean>()
            val gate = StartupGate(backgroundScope, listOf(hosts, settings))
            runCurrent()
            assertFalse(gate.ready)
            hosts.emit(emptyList())
            runCurrent()
            assertFalse("还有一份没读完", gate.ready)
            settings.emit(true)
            runCurrent()
            assertTrue(gate.ready)
        }

    /** 不等后面的更新：读出第一份（哪怕是空的）就够了，连接状态这类后来才有的东西不在这里等。 */
    @Test
    fun theFirstValueIsEnough() =
        runTest {
            val gate = StartupGate(backgroundScope, listOf(flow { emit(emptyList<String>()) }))
            runCurrent()
            assertTrue(gate.ready)
        }

    @Test
    fun slowStorageHoldsTheSplashForAtMostTheCap() =
        runTest {
            val never = CompletableDeferred<Unit>()
            val gate = StartupGate(backgroundScope, listOf(flow { emit(never.await()) }), maxWaitMillis = 1_500)
            advanceTimeBy(1_499)
            runCurrent()
            assertFalse(gate.ready)
            advanceTimeBy(2)
            runCurrent()
            assertTrue("读得太慢也不一直挡着", gate.ready)
        }

    @Test
    fun aBrokenStoreStillLetsTheAppIn() =
        runTest {
            val broken = flow<List<String>> { throw IOException("坏了") }
            val gate = StartupGate(backgroundScope, listOf(broken))
            runCurrent()
            assertTrue(gate.ready)
        }
}
