package io.github.qianyeeew.kite.ui.hosts

import io.github.qianyeeew.kite.data.host.Host

// ---------------------------------------------------------------------------
// 同一台电脑上的几次配对（protocol.md 6.1「机器标识」）：DSH 插件和 host 各配对一次，机器标识相同，
// 界面上合成一台电脑显示（一个名字、一行）。只是显示：连接、认证、指纹仍然各自独立。
// ---------------------------------------------------------------------------

/**
 * 每次配对属于哪台电脑：机器标识相同的几次配对合成一台，用其中最先配对的那次的 hostId 作为这台电脑的 key；
 * 没有标识的（旧版本电脑端、还没连上过）各自一台，key 就是自己的 hostId。[hosts] 按配对的顺序。
 */
fun machineKeys(hosts: List<Host>): Map<String, String> {
    val first = HashMap<String, String>()
    return hosts.associate { host ->
        val machine = host.machineId
        host.hostId to if (machine == null) host.hostId else first.getOrPut(machine) { host.hostId }
    }
}

/** 一台电脑和它的几次配对，按配对的顺序。 */
data class MachineGroup<T>(
    val key: String,
    val members: List<T>,
)

/** 按电脑分组，电脑按它最先配对的那次排，组里按配对的顺序。 */
fun <T> groupByMachine(
    items: List<T>,
    machine: (T) -> String,
): List<MachineGroup<T>> = items.groupBy(machine).map { (key, members) -> MachineGroup(key, members) }
