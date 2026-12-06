package io.github.qianyeeew.kite.ui.hosts

import io.github.qianyeeew.kite.data.api.AgentInfo
import io.github.qianyeeew.kite.data.host.Host
import io.github.qianyeeew.kite.data.host.HostAddress
import io.github.qianyeeew.kite.data.live.LinkStatus
import io.github.qianyeeew.kite.data.live.OfflineReason
import io.github.qianyeeew.kite.ui.sessions.HomeState
import io.github.qianyeeew.kite.ui.sessions.HostSlice
import io.github.qianyeeew.kite.ui.sessions.agentGroups
import io.github.qianyeeew.kite.ui.sessions.taskHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 同一台电脑上的 DSH 插件和 host 合成一台显示（protocol.md 6.1「机器标识」）：
 * 同一个标识合并、没有标识不合并、标识相同但一台离线时仍然合并。
 */
class MachinesTest {
    private val address = HostAddress("192.168.1.12", 3190)
    private val online = LinkStatus.Online(address)
    private val offline = LinkStatus.Offline(OfflineReason.UNREACHABLE, 1_000)
    private val dsh = AgentInfo("dsh", "DSH")
    private val claude = AgentInfo("claude-code", "Claude Code")

    private fun host(
        id: String,
        machineId: String?,
    ) = Host(id, id, listOf(address), null, "d_$id", null, machineId)

    @Test
    fun sameMachineIdMergesUnderTheFirstPairing() {
        val keys = machineKeys(listOf(host("desk-dsh", A), host("lab", B), host("desk-host", A), host("pi", null), host("old", null)))
        assertEquals(mapOf("desk-dsh" to "desk-dsh", "lab" to "lab", "desk-host" to "desk-dsh", "pi" to "pi", "old" to "old"), keys)
    }

    @Test
    fun groupsKeepPairingOrder() {
        val keys = machineKeys(listOf(host("desk-dsh", A), host("lab", B), host("desk-host", A)))
        val groups = groupByMachine(listOf("desk-dsh", "lab", "desk-host")) { keys.getValue(it) }
        assertEquals(listOf(MachineGroup("desk-dsh", listOf("desk-dsh", "desk-host")), MachineGroup("lab", listOf("lab"))), groups)
    }

    /** 首页：合成一台；一台离线时仍在同一台下，筛选到这台电脑时两次配对都显示，新任务开在在线的那次上。 */
    @Test
    fun homeTreatsBothPairingsAsOneComputerEvenWhenOneIsOffline() {
        val hosts =
            listOf(
                HostSlice("desk-dsh", "书房台式机", offline, agents = listOf(dsh), machine = "desk-dsh"),
                HostSlice("lab", "实验室", online, agents = listOf(claude)),
                HostSlice("desk-host", "书房台式机", online, agents = listOf(claude), machine = "desk-dsh"),
            )
        val state = HomeState(hosts, filter = "desk-dsh")
        assertEquals(listOf("desk-dsh", "lab"), state.machines.map { it.key })
        assertTrue(state.manyMachines)
        assertEquals("desk-dsh", state.activeFilter)
        assertEquals(listOf("desk-dsh", "desk-host"), state.shown.map { it.hostId })
        assertEquals(2, state.pairingsOnMachine("desk-host"))
        assertEquals(1, state.pairingsOnMachine("lab"))
        // Claude Code 在两台电脑上都有（书房台式机的 host 和实验室）：要写电脑名
        assertEquals(setOf("claude-code"), state.sharedAgents)

        val machines = hosts.associate { it.hostId to it.machine }
        val ids = hosts.map { it.hostId }
        assertEquals(
            "desk-host",
            taskHost(ids, setOf("lab", "desk-host"), chosen = null, filter = "desk-dsh", last = null, machines = machines),
        )
        // 筛选到这台电脑时，上次用的是别的电脑也不去那里
        assertEquals(
            "desk-host",
            taskHost(ids, setOf("lab", "desk-host"), chosen = null, filter = "desk-dsh", last = "lab", machines = machines),
        )
        // 上次用的那次连不上：换成这台电脑上在线的；连得上时还用它
        assertEquals(
            "desk-host",
            taskHost(ids, setOf("lab", "desk-host"), chosen = null, filter = "desk-dsh", last = "desk-dsh", machines = machines),
        )
        assertEquals(
            "desk-dsh",
            taskHost(ids, setOf("desk-dsh", "desk-host"), chosen = null, filter = "desk-dsh", last = "desk-dsh", machines = machines),
        )
    }

    @Test
    fun withoutMachineIdsNothingMerges() {
        val hosts = listOf(HostSlice("a", "书房台式机", online), HostSlice("b", "书房台式机", online))
        val state = HomeState(hosts)
        assertEquals(2, state.machines.size)
        assertEquals(1, state.pairingsOnMachine("a"))
        assertEquals(listOf(false, false), agentGroups(hosts.map { it.copy(agents = listOf(dsh)) }).map { it.sameMachine })
    }

    /** 选 agent：同一台电脑的几次配对排在一起，后面的不再写电脑名。 */
    @Test
    fun agentGroupsOfOneComputerStayTogether() {
        val groups =
            agentGroups(
                listOf(
                    HostSlice("desk-dsh", "书房台式机", online, agents = listOf(dsh), machine = "desk-dsh"),
                    HostSlice("lab", "实验室", online, agents = listOf(claude)),
                    HostSlice("desk-host", "书房台式机", offline, agents = listOf(claude), machine = "desk-dsh"),
                ),
            )
        assertEquals(listOf("desk-dsh", "desk-host", "lab"), groups.map { it.hostId })
        assertEquals(listOf(false, true, false), groups.map { it.sameMachine })
        assertFalse(groups[1].online)
    }

    private companion object {
        const val A = "Ab3_-xYz0123456789AbCd"
        const val B = "Zz9_-xYz0123456789AbCd"
    }
}
