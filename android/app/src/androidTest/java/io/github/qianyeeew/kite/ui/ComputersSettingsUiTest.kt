package io.github.qianyeeew.kite.ui

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.AgentInfo
import io.github.qianyeeew.kite.data.host.AddressKind
import io.github.qianyeeew.kite.data.host.HostAddress
import io.github.qianyeeew.kite.data.live.LinkStatus
import io.github.qianyeeew.kite.data.live.OfflineReason
import io.github.qianyeeew.kite.ui.hosts.HostRow
import io.github.qianyeeew.kite.ui.hosts.NoHostsContent
import io.github.qianyeeew.kite.ui.settings.ComputersSettingsContent
import io.github.qianyeeew.kite.ui.settings.DeviceStatus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** 「电脑与设置」（设计规格 7.8）和还没有配对电脑时的首页。 */
@RunWith(AndroidJUnit4::class)
class ComputersSettingsUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val address = HostAddress("192.168.1.12", 3290)
    private val relay = HostAddress("relay.example.com", 443, AddressKind.RELAY)

    private val hosts =
        listOf(
            HostRow(
                "first",
                "工作电脑",
                address,
                LinkStatus.Online(address),
                listOf(AgentInfo("dsh", "DeepSeek Harness", "0.2.2"), AgentInfo("claude-code", "Claude Code")),
            ),
            HostRow("second", "开发服务器", null, LinkStatus.Offline(OfflineReason.UNREACHABLE, 1_000)),
            HostRow("third", "实验室服务器", null, LinkStatus.FingerprintMismatch()),
            HostRow("fourth", "家里的电脑", relay, LinkStatus.Online(relay)),
        )

    @Test
    fun computersShowTheirStatusAndOpenTheirPage() {
        var opened = ""
        val pairing = mutableListOf<Boolean>()
        render(onOpenHost = { opened = it }, onAddHost = { pairing += it })
        // 在线时写走的是哪条路；电脑上接的 agent 列在名字下面
        compose.onNodeWithText(text(R.string.host_line_online_lan)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.host_line_online_relay)).assertIsDisplayed()
        compose
            .onNode(hasTestTag("computer-agent:first/dsh") and hasAnyDescendant(hasText("0.2.2")), useUnmergedTree = true)
            .assertIsDisplayed()
        compose.onNodeWithTag("computer-agent:first/claude-code", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("computer-agent:second/dsh", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.host_menu_unreachable)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.host_line_rejected)).assertIsDisplayed()
        compose.onNodeWithTag("computer:third").performClick()
        compose.onNodeWithTag("computers-add").performClick()
        compose.onNodeWithText(text(R.string.pair_method_manual)).performClick()
        compose.runOnIdle {
            assertEquals("third", opened)
            assertEquals(listOf(true), pairing)
        }
        save("computers-settings")
    }

    /** 同一台电脑上的 DSH 插件和 host（protocol.md 6.1「机器标识」）：名字写一次，下面两行各自点进自己的那次配对。 */
    @Test
    fun pairingsOfOneComputerShareOneName() {
        var opened = ""
        render(
            rows =
                listOf(
                    HostRow("desk-dsh", "书房台式机", address, LinkStatus.Online(address), listOf(AgentInfo("dsh", "DSH", "0.2.2"))),
                    HostRow("lab", "实验室", null, LinkStatus.Offline(OfflineReason.UNREACHABLE, 1_000)),
                    HostRow(
                        "desk-host",
                        "书房台式机",
                        null,
                        LinkStatus.Offline(OfflineReason.UNREACHABLE, 1_000),
                        listOf(AgentInfo("claude-code", "Claude Code")),
                        machine = "desk-dsh",
                    ),
                ),
            onOpenHost = { opened = it },
        )
        compose.onAllNodesWithText("书房台式机").assertCountEquals(1)
        compose.onNodeWithTag("machine:desk-dsh").assertIsDisplayed()
        compose.onNodeWithTag("computer-agent:desk-host/claude-code", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("computer:desk-host").performClick()
        compose.runOnIdle { assertEquals("desk-host", opened) }
        compose.onNodeWithTag("computer:desk-dsh").performClick()
        compose.runOnIdle { assertEquals("desk-dsh", opened) }
        save("computers-settings-merged")
    }

    @Test
    fun notificationSwitchKeepAliveGuideAndPermission() {
        var enabled by mutableStateOf(true)
        var requested = 0
        var settingsOpened = 0
        var battery = 0
        render(
            enabled = { enabled },
            status = DeviceStatus(canNotify = false, ignoringBatteryOptimizations = false),
            onNotifications = { enabled = it },
            onRequestPermission = { requested++ },
            onNotificationSettings = { settingsOpened++ },
            onBatterySettings = { battery++ },
        )
        compose
            .onNodeWithTag("notifications-switch")
            .assertIsOn()
            .performClick()
            .assertIsOff()
        // 还没设置好：琥珀色字写差哪一步，点了进现有的引导
        compose.onNodeWithText(text(R.string.reminder_keep_alive_missing)).assertIsDisplayed()
        compose.onNodeWithTag("keep-alive").performClick()
        compose.onNodeWithText(text(R.string.settings_battery_open)).performClick()
        // 系统通知权限没开时同样提示
        compose.onNodeWithText(text(R.string.reminder_permission_missing)).assertIsDisplayed()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            compose.onNodeWithText(text(R.string.settings_permission_grant)).performClick()
        }
        compose.onNodeWithTag("notification-permission").performClick()
        compose.runOnIdle {
            assertEquals(1, battery)
            assertEquals(1, settingsOpened)
            assertEquals(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) 1 else 0, requested)
        }
    }

    /** 「一轮结束时通知」单独一个开关；「需要我时通知」关掉时它也关着、不能点。 */
    @Test
    fun taskDoneSwitchFollowsTheMainSwitch() {
        var enabled by mutableStateOf(true)
        var taskDone by mutableStateOf(true)
        render(
            enabled = { enabled },
            taskDone = { taskDone },
            onNotifications = { enabled = it },
            onTaskDone = { taskDone = it },
        )
        compose
            .onNodeWithTag("task-done-switch")
            .assertIsOn()
            .performClick()
            .assertIsOff()
        compose.onNodeWithTag("notifications-switch").assertIsOn()
        compose.onNodeWithTag("task-done-switch").performClick().assertIsOn()
        compose.onNodeWithTag("notifications-switch").performClick()
        compose.onNodeWithTag("task-done-switch").assertIsOff().assertIsNotEnabled()
        compose.runOnIdle { assertEquals(true, taskDone) }
    }

    @Test
    fun everythingSetUpShowsNoWarnings() {
        render(status = DeviceStatus(canNotify = true, ignoringBatteryOptimizations = true))
        compose.onNodeWithText(text(R.string.reminder_keep_alive_ok)).assertIsDisplayed()
        compose.onNodeWithTag("notification-permission").assertDoesNotExist()
    }

    @Test
    fun noComputersOffersBothPairingMethods() {
        val pairing = mutableListOf<Boolean>()
        compose.setContent { KiteTheme { NoHostsContent("test") { pairing += it } } }
        compose.onNodeWithTag("no-hosts-scan").performClick()
        compose.onNodeWithTag("no-hosts-manual").performClick()
        compose.runOnIdle { assertEquals(listOf(false, true), pairing) }
    }

    private fun render(
        rows: List<HostRow> = hosts,
        enabled: () -> Boolean = { true },
        taskDone: () -> Boolean = { true },
        status: DeviceStatus = DeviceStatus(canNotify = true, ignoringBatteryOptimizations = false),
        onOpenHost: (String) -> Unit = {},
        onAddHost: (Boolean) -> Unit = {},
        onNotifications: (Boolean) -> Unit = {},
        onTaskDone: (Boolean) -> Unit = {},
        onNotificationSettings: () -> Unit = {},
        onRequestPermission: () -> Unit = {},
        onBatterySettings: () -> Unit = {},
    ) {
        compose.setContent {
            KiteTheme {
                ComputersSettingsContent(
                    hosts = rows,
                    notificationsEnabled = enabled(),
                    status = status,
                    versionName = "0.1.0-rc.1",
                    onBack = {},
                    onOpenHost = onOpenHost,
                    onAddHost = onAddHost,
                    onNotifications = onNotifications,
                    onNotificationSettings = onNotificationSettings,
                    onRequestPermission = onRequestPermission,
                    onBatterySettings = onBatterySettings,
                    onAppSettings = {},
                    taskDoneNotifications = taskDone(),
                    onTaskDone = onTaskDone,
                )
            }
        }
    }

    private fun text(id: Int) = context.getString(id)

    private fun save(name: String) {
        compose.waitForIdle()
        val directory = File(context.getExternalFilesDir(null), "visual-verification").apply { mkdirs() }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
