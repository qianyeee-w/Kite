package io.github.qianyeeew.kite.ui.settings

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.AgentInfo
import io.github.qianyeeew.kite.data.settings.SettingsRepository
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.common.BlockButton
import io.github.qianyeeew.kite.ui.common.DesignBackBar
import io.github.qianyeeew.kite.ui.common.DesignDialog
import io.github.qianyeeew.kite.ui.common.DesignDivider
import io.github.qianyeeew.kite.ui.common.DesignSwitch
import io.github.qianyeeew.kite.ui.common.DialogAction
import io.github.qianyeeew.kite.ui.common.PillButton
import io.github.qianyeeew.kite.ui.common.RowChevron
import io.github.qianyeeew.kite.ui.common.RowSecondaryText
import io.github.qianyeeew.kite.ui.common.SectionBand
import io.github.qianyeeew.kite.ui.common.StatusMark
import io.github.qianyeeew.kite.ui.common.StatusMarker
import io.github.qianyeeew.kite.ui.common.TwoLineRow
import io.github.qianyeeew.kite.ui.hosts.HostRow
import io.github.qianyeeew.kite.ui.hosts.PairMethodDialog
import io.github.qianyeeew.kite.ui.hosts.StatusTone
import io.github.qianyeeew.kite.ui.hosts.color
import io.github.qianyeeew.kite.ui.hosts.groupByMachine
import io.github.qianyeeew.kite.ui.hosts.lineStatus
import kotlinx.coroutines.launch

/** 「电脑与设置」（设计规格 7.8）：电脑列表和提醒设置合成的一页。 */
@Composable
fun ComputersSettingsScreen(
    settings: SettingsRepository,
    hosts: List<HostRow>,
    versionName: String,
    onBack: () -> Unit,
    onOpenHost: (hostId: String) -> Unit,
    onAddHost: (manual: Boolean) -> Unit,
    onPermissionGranted: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val current by settings.settings.collectAsStateWithLifecycle(initialValue = null)
    var status by remember { mutableStateOf(DeviceStatus.of(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { status = DeviceStatus.of(context) }
    val requestPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            status = DeviceStatus.of(context)
            if (granted) onPermissionGranted()
        }
    ComputersSettingsContent(
        hosts = hosts,
        notificationsEnabled = current?.notificationsEnabled,
        status = status,
        versionName = versionName,
        onBack = onBack,
        onOpenHost = onOpenHost,
        onAddHost = onAddHost,
        onNotifications = { enabled -> scope.launch { settings.setNotificationsEnabled(enabled) } },
        taskDoneNotifications = current?.taskDoneNotifications,
        onTaskDone = { enabled -> scope.launch { settings.setTaskDoneNotifications(enabled) } },
        onNotificationSettings = {
            open(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        },
        onRequestPermission = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) requestPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        },
        onBatterySettings = { open(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) },
        onAppSettings = { open(context, appDetails(context)) },
    )
}

/**
 * 纯界面层，便于在真机上覆盖权限被拒绝、电池优化没关等状态。
 * 排版照画板 `Computers`（设计规格第 13 条）：「电脑」一段每台电脑一行，名字、状态（出问题时朱红字写原因），
 * 下面用浅色胶囊写这台电脑上的 agent 和版本；「添加电脑」。一条色带，然后是「提醒」。
 */
@Composable
fun ComputersSettingsContent(
    hosts: List<HostRow>,
    notificationsEnabled: Boolean?,
    status: DeviceStatus,
    versionName: String,
    onBack: () -> Unit,
    onOpenHost: (hostId: String) -> Unit,
    onAddHost: (manual: Boolean) -> Unit,
    onNotifications: (Boolean) -> Unit,
    onNotificationSettings: () -> Unit,
    onRequestPermission: () -> Unit,
    onBatterySettings: () -> Unit,
    onAppSettings: () -> Unit,
    taskDoneNotifications: Boolean? = notificationsEnabled,
    onTaskDone: (Boolean) -> Unit = {},
) {
    val colors = DesignTheme.colors
    var choosingAdd by remember { mutableStateOf(false) }
    var keepAliveGuide by remember { mutableStateOf(false) }
    val title = stringResource(R.string.computers_and_settings)
    Scaffold(topBar = { DesignBackBar(onBack, title = title) }, containerColor = colors.page) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
        ) {
            Caption(stringResource(R.string.computers_section))
            // 同一台电脑上的 DSH 插件和 host 合成一台（protocol.md 6.1「机器标识」）：名字写一次，下面每次配对一行，各自点进去
            groupByMachine(hosts) { it.machine }.forEach { machine ->
                if (machine.members.size == 1) {
                    ComputerRow(machine.members.single()) { onOpenHost(machine.key) }
                } else {
                    MachineName(machine.members.first().name, Modifier.padding(top = 14.dp).testTag("machine:${machine.key}"))
                    machine.members.forEach { host -> ComputerRow(host, showName = false) { onOpenHost(host.hostId) } }
                }
                DesignDivider()
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickableRow { choosingAdd = true }
                    .testTag("computers-add"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(painterResource(R.drawable.ic_dsh_plus), null, Modifier.size(18.dp), tint = colors.link)
                Text(
                    stringResource(R.string.hosts_add),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = colors.link,
                )
            }

            SectionBand(bleed = 20.dp)
            Caption(stringResource(R.string.reminders_section))
            val notifying = notificationsEnabled ?: true
            ReminderSwitch(
                stringResource(R.string.reminder_notify),
                stringResource(R.string.reminder_notify_detail),
                checked = notifying,
                enabled = notificationsEnabled != null,
                onChange = onNotifications,
                tag = "notifications-switch",
            )
            DesignDivider()
            // 「需要我时通知」关掉时不连接电脑，一轮结束也就收不到
            ReminderSwitch(
                stringResource(R.string.reminder_task_done),
                stringResource(R.string.reminder_task_done_detail),
                checked = notifying && (taskDoneNotifications ?: true),
                enabled = notifying && notificationsEnabled != null && taskDoneNotifications != null,
                onChange = onTaskDone,
                tag = "task-done-switch",
            )
            DesignDivider()
            // 还没设置好时用黄色的字写差哪一步（轮到你），点了进现有的引导
            TwoLineRow(
                stringResource(R.string.reminder_keep_alive),
                Modifier.testTag("keep-alive"),
                titleWeight = FontWeight.Normal,
                secondary = {
                    if (status.ignoringBatteryOptimizations) {
                        RowSecondaryText(stringResource(R.string.reminder_keep_alive_ok))
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusMarker(StatusMark.WAITING)
                            Text(
                                stringResource(R.string.reminder_keep_alive_missing),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.waitingText,
                            )
                        }
                    }
                },
                trailing = { RowChevron() },
                onClick = { keepAliveGuide = true },
            )
            DesignDivider()
            if (!status.canNotify) {
                TwoLineRow(
                    stringResource(R.string.reminder_permission),
                    Modifier.testTag("notification-permission"),
                    titleWeight = FontWeight.Normal,
                    secondary = { RowSecondaryText(stringResource(R.string.reminder_permission_missing), color = colors.waitingText) },
                    trailing = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            PillButton(stringResource(R.string.settings_permission_grant), onRequestPermission, primary = true)
                        } else {
                            RowChevron()
                        }
                    },
                    onClick = onNotificationSettings,
                    onClickLabel = stringResource(R.string.settings_permission_open),
                )
                DesignDivider()
            }

            Text(
                "${stringResource(R.string.app_name)} $versionName",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = 28.dp),
            )
        }
    }
    if (choosingAdd) {
        PairMethodDialog(
            title = stringResource(R.string.pair_method_title),
            onChoose = { manual ->
                choosingAdd = false
                onAddHost(manual)
            },
            onDismiss = { choosingAdd = false },
        )
    }
    if (keepAliveGuide) {
        // 现有的引导：关闭电池优化、App 的系统设置（小米等需要在这里允许后台运行）
        DesignDialog(
            onDismiss = { keepAliveGuide = false },
            title = stringResource(R.string.reminder_keep_alive),
            body =
                stringResource(
                    if (status.ignoringBatteryOptimizations) R.string.settings_battery_ok else R.string.settings_battery_needed,
                ),
            dismiss = DialogAction(stringResource(R.string.action_cancel), { keepAliveGuide = false }),
        ) {
            Text(
                stringResource(R.string.settings_vendor_hint),
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                color = colors.textSecondary,
            )
            BlockButton(
                stringResource(R.string.settings_battery_open),
                {
                    keepAliveGuide = false
                    onBatterySettings()
                },
                Modifier.fillMaxWidth(),
                primary = true,
                tall = true,
            )
            BlockButton(
                stringResource(R.string.settings_app_details),
                {
                    keepAliveGuide = false
                    onAppSettings()
                },
                Modifier.fillMaxWidth(),
                tall = true,
            )
        }
    }
}

/** 一段的小标题：13/20 600，次要文字色。 */
@Composable
private fun Caption(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, lineHeight = 20.sp),
        fontWeight = FontWeight.SemiBold,
        color = DesignTheme.colors.textSecondary,
        modifier = modifier.padding(bottom = 2.dp).semantics { heading() },
    )
}

/**
 * 一台电脑：名字 17/24 600，下面一句状态（出问题时朱红字加粗写原因），再下面是这台电脑上的 agent，
 * 浅色胶囊里写名字（600）和版本。右上角一个小箭头，点了进这台电脑。
 */
@Composable
private fun ComputerRow(
    host: HostRow,
    showName: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = DesignTheme.colors
    val line = lineStatus(host.status)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = if (showName) 14.dp else 10.dp)
            .testTag("computer:${host.hostId}"),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (showName) MachineName(host.name)
            Text(
                stringResource(line.text),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, lineHeight = 19.sp),
                fontWeight = if (line.tone == StatusTone.NORMAL) FontWeight.Normal else FontWeight.SemiBold,
                color = line.tone.color(),
                modifier = Modifier.testTag("computer-status:${host.hostId}"),
            )
            if (host.agents.isNotEmpty()) {
                FlowRow(
                    Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    host.agents.forEach { agent -> AgentChip(agent, Modifier.testTag("computer-agent:${host.hostId}/${agent.id}")) }
                }
            }
        }
        Icon(
            painterResource(R.drawable.ic_dsh_chevron_right),
            null,
            Modifier.padding(top = 4.dp).size(16.dp),
            tint = colors.stepMuted,
        )
    }
}

/** 电脑名：17/24 600。 */
@Composable
private fun MachineName(
    name: String,
    modifier: Modifier = Modifier,
) {
    Text(
        name,
        style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 24.sp),
        fontWeight = FontWeight.SemiBold,
        color = DesignTheme.colors.text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** agent 的胶囊：高 28，浅填充底，名字 600 加版本。 */
@Composable
private fun AgentChip(
    agent: AgentInfo,
    modifier: Modifier = Modifier,
) {
    val colors = DesignTheme.colors
    Row(
        modifier
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.fill)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val style = MaterialTheme.typography.labelMedium.copy(lineHeight = 18.sp)
        Text(agent.name, style = style, fontWeight = FontWeight.SemiBold, color = colors.text, maxLines = 1)
        agent.version?.takeIf { it.isNotBlank() }?.let { Text(it, style = style, color = colors.textSecondary, maxLines = 1) }
    }
}

/** 提醒的一行开关：说明在下面一行，开关在右边。 */
@Composable
private fun ReminderSwitch(
    title: String,
    detail: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
    tag: String,
) {
    TwoLineRow(
        title,
        titleWeight = FontWeight.Normal,
        secondary = { RowSecondaryText(detail) },
        trailing = {
            DesignSwitch(
                checked = checked,
                onCheckedChange = onChange,
                label = title,
                enabled = enabled,
                modifier = Modifier.testTag(tag),
            )
        },
    )
}

@Composable
private fun Modifier.clickableRow(onClick: () -> Unit): Modifier = then(Modifier.clickable(role = Role.Button, onClick = onClick))
