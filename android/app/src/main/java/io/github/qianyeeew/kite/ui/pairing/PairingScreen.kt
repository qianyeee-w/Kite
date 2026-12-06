package io.github.qianyeeew.kite.ui.pairing

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.net.PairingProbe
import io.github.qianyeeew.kite.data.pairing.PairingResult
import io.github.qianyeeew.kite.ui.CodeFontFamily
import io.github.qianyeeew.kite.ui.CodeTextStyles
import io.github.qianyeeew.kite.ui.DesignTheme
import io.github.qianyeeew.kite.ui.common.BlockButton
import io.github.qianyeeew.kite.ui.common.DesignBackBar
import io.github.qianyeeew.kite.ui.common.DesignTextField
import io.github.qianyeeew.kite.ui.common.FINGERPRINT_PREFIX
import io.github.qianyeeew.kite.ui.common.FingerprintPattern
import io.github.qianyeeew.kite.ui.common.StatusMark
import io.github.qianyeeew.kite.ui.common.StatusMarker
import io.github.qianyeeew.kite.ui.common.fingerprintPrefix
import io.github.qianyeeew.kite.ui.common.groupFingerprint

@Composable
fun PairingScreen(
    viewModel: PairingViewModel,
    replacing: Boolean,
    onClose: () -> Unit,
    /** 配对成功（不是从「重新配对」进来的）：首页切到这台电脑。 */
    onPaired: (hostId: String) -> Unit = {},
) {
    val step by viewModel.step.collectAsStateWithLifecycle()
    LaunchedEffect(step) {
        val done = step as? PairingStep.Done ?: return@LaunchedEffect
        if (!replacing && done.hostId.isNotEmpty()) onPaired(done.hostId)
    }
    PairingContent(
        step = step,
        replacing = replacing,
        actions =
            PairingActions(
                onQrScanned = viewModel::onQrScanned,
                onSwitchToManual = viewModel::switchToManual,
                onFormChange = viewModel::updateForm,
                onSubmitManual = viewModel::submitManual,
                onConfirmFingerprint = viewModel::confirmFingerprint,
                onRejectFingerprint = viewModel::rejectFingerprint,
                onStartOver = viewModel::startOver,
                onClose = onClose,
            ),
    )
}

/** 配对页面上的所有操作。 */
class PairingActions(
    val onQrScanned: (String) -> Unit = {},
    val onSwitchToManual: () -> Unit = {},
    val onFormChange: (host: String, port: String, code: String) -> Unit = { _, _, _ -> },
    val onSubmitManual: () -> Unit = {},
    val onConfirmFingerprint: () -> Unit = {},
    val onRejectFingerprint: () -> Unit = {},
    val onStartOver: () -> Unit = {},
    val onClose: () -> Unit = {},
)

@Composable
fun PairingContent(
    step: PairingStep,
    replacing: Boolean,
    actions: PairingActions,
) {
    // 重新配对时标题写「重新配对」，说明是在替换这台电脑原来的配对
    val title = stringResource(if (replacing) R.string.repair_title else R.string.pair_method_title)
    Scaffold(
        topBar = { DesignBackBar(actions.onClose, title = title) },
        bottomBar = { if (step is PairingStep.ConfirmFingerprint) ConfirmButtons(actions) },
        containerColor = DesignTheme.colors.page,
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (step) {
                is PairingStep.Scan -> ScanStep(step, actions)
                is PairingStep.Manual -> ManualStep(step.form, actions)
                is PairingStep.Probing -> Progress(stringResource(R.string.pair_probing, step.address.toString()))
                is PairingStep.ConfirmFingerprint -> ConfirmStep(step)
                PairingStep.FingerprintRejected ->
                    Outcome(
                        title = stringResource(R.string.pair_rejected_title),
                        body = stringResource(R.string.pair_rejected_body),
                        primary = stringResource(R.string.pair_reenter) to actions.onStartOver,
                        secondary = stringResource(R.string.action_back) to actions.onClose,
                    )
                PairingStep.Pairing -> Progress(stringResource(R.string.pair_in_progress))
                is PairingStep.Done ->
                    Outcome(
                        title = stringResource(if (step.replaced) R.string.pair_done_replaced else R.string.pair_done, step.hostName),
                        body = null,
                        primary = stringResource(R.string.action_done) to actions.onClose,
                    )
                is PairingStep.Failed -> FailedStep(step.result, actions)
            }
        }
    }
}

@Composable
private fun ScanStep(
    step: PairingStep.Scan,
    actions: PairingActions,
) {
    val context = LocalContext.current

    fun hasCamera() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(hasCamera()) }
    var asked by remember { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(false) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            granted = ok
            asked = true
        }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }
    // 从系统设置回来时重新检查权限
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = hasCamera() }

    val colors = DesignTheme.colors
    when {
        granted && !unavailable ->
            Viewfinder {
                QrScanner(
                    onText = actions.onQrScanned,
                    onUnavailable = { unavailable = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        unavailable -> PairText(stringResource(R.string.pair_camera_unavailable), danger = true)
        !asked -> PairText(stringResource(R.string.pair_camera_needed))
        else -> {
            PairText(stringResource(R.string.pair_camera_denied), danger = true)
            BlockButton(
                stringResource(R.string.pair_camera_grant),
                { launcher.launch(Manifest.permission.CAMERA) },
                Modifier.fillMaxWidth(),
                primary = true,
                tall = true,
            )
            BlockButton(
                stringResource(R.string.pair_camera_settings),
                {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                    )
                },
                Modifier.fillMaxWidth(),
                tall = true,
            )
        }
    }
    PairText(stringResource(R.string.pair_scan_hint))
    if (step.invalidQr) PairText(stringResource(R.string.pair_scan_invalid), danger = true)
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = actions.onSwitchToManual)
            .testTag("scan-switch-manual"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(R.string.pair_scan_switch_manual),
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
            fontWeight = FontWeight.SemiBold,
            color = colors.text,
        )
    }
}

/** 配对页上的一段说明：15/24；出错时朱红字。 */
@Composable
private fun PairText(
    text: String,
    danger: Boolean = false,
) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
        color = if (danger) DesignTheme.colors.danger else DesignTheme.colors.textSecondary,
    )
}

/** 扫码的取景框（设计规格 7.10）：深色底、圆角 28、高 350，四角各一个白色的角标。 */
@Composable
private fun Viewfinder(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(350.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0xFF161B2E)),
    ) {
        content()
        Canvas(Modifier.fillMaxSize()) {
            val inset = 64.dp.toPx()
            val arm = 36.dp.toPx()
            val stroke = 2.dp.toPx()
            val r = 12.dp.toPx()
            val corners =
                listOf(
                    Offset(inset, inset) to Offset(1f, 1f),
                    Offset(size.width - inset, inset) to Offset(-1f, 1f),
                    Offset(inset, size.height - inset) to Offset(1f, -1f),
                    Offset(size.width - inset, size.height - inset) to Offset(-1f, -1f),
                )
            for ((corner, dir) in corners) {
                val path =
                    Path().apply {
                        moveTo(corner.x, corner.y + dir.y * arm)
                        lineTo(corner.x, corner.y + dir.y * r)
                        quadraticTo(corner.x, corner.y, corner.x + dir.x * r, corner.y)
                        lineTo(corner.x + dir.x * arm, corner.y)
                    }
                drawPath(path, Color.White, style = Stroke(stroke))
            }
        }
    }
}

@Composable
private fun ManualStep(
    form: ManualForm,
    actions: PairingActions,
) {
    PairText(stringResource(R.string.pair_manual_hint))
    DesignTextField(
        value = form.host,
        onValueChange = { actions.onFormChange(it, form.port, form.code) },
        label = stringResource(R.string.pair_manual_host),
        placeholder = stringResource(R.string.pair_manual_host_example),
        error = if (form.hostInvalid) stringResource(R.string.pair_manual_host_invalid) else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
        mono = true,
        tag = "manual-host",
    )
    DesignTextField(
        value = form.port,
        onValueChange = { actions.onFormChange(form.host, it, form.code) },
        label = stringResource(R.string.pair_manual_port),
        error = if (form.portInvalid) stringResource(R.string.pair_manual_port_invalid) else null,
        keyboardType = KeyboardType.Number,
        mono = true,
        tag = "manual-port",
    )
    DesignTextField(
        value = form.code,
        onValueChange = { actions.onFormChange(form.host, form.port, it) },
        label = stringResource(R.string.pair_manual_code),
        placeholder = stringResource(R.string.pair_manual_code_example),
        error = if (form.codeInvalid) stringResource(R.string.pair_manual_code_invalid) else null,
        // 密码类型的键盘不会记住输入的内容（配对码是一次性的秘密）；文字照常显示，方便核对
        keyboardOptions =
            KeyboardOptions(
                keyboardType = KeyboardType.Password,
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
            ),
        mono = true,
        tag = "manual-code",
    )
    form.probeError?.let { error ->
        PairText(
            stringResource(
                when (error) {
                    PairingProbe.Result.Timeout -> R.string.pair_probe_timeout
                    PairingProbe.Result.NotTls -> R.string.pair_probe_not_tls
                    else -> R.string.pair_probe_unreachable
                },
            ),
            danger = true,
        )
    }
    BlockButton(
        stringResource(R.string.pair_manual_next),
        actions.onSubmitManual,
        Modifier.fillMaxWidth().height(54.dp),
        primary = true,
        tall = true,
    )
}

/**
 * 核对指纹（画板 `Pairing`）：白色卡片里大号等宽字显示前 8 位（protocol.md 2.3），下面小字是完整指纹，前 8 位同样加粗，
 * 和电脑配对页上的写法一样。图案等 P1。
 */
@Composable
private fun ConfirmStep(step: PairingStep.ConfirmFingerprint) {
    val colors = DesignTheme.colors
    Column(Modifier.padding(horizontal = 4.dp)) {
        Text(
            stringResource(R.string.pair_confirm_title),
            style = MaterialTheme.typography.headlineLarge,
            color = colors.text,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(R.string.pair_confirm_body),
            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
            color = colors.textSecondary,
            modifier = Modifier.padding(top = 10.dp),
        )
        val shape = RoundedCornerShape(28.dp)
        Column(
            Modifier
                .padding(top = 28.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(colors.panel)
                .border(1.dp, colors.panelBorder, shape)
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 图案在白底上（深色时是卡片里的一块白），和电脑配对页上的一模一样（protocol.md 2.3）
            FingerprintPattern(
                step.fingerprint,
                Modifier.widthIn(max = 236.dp).fillMaxWidth().testTag("fingerprint-pattern"),
                padding = 8.dp,
            )
            Text(
                fingerprintPrefix(step.fingerprint),
                style =
                    MaterialTheme.typography.headlineLarge.copy(
                        fontFamily = CodeFontFamily,
                        fontSize = 28.sp,
                        lineHeight = 36.sp,
                        letterSpacing = 0.08.em,
                    ),
                fontWeight = FontWeight.Bold,
                color = colors.text,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 16.dp).fillMaxWidth().testTag("fingerprint-prefix"),
            )
            val grouped = groupFingerprint(step.fingerprint)
            // 分组后前 8 位是前 9 个字符（中间有一个空格）
            val bold = FINGERPRINT_PREFIX + 1
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = colors.text)) { append(grouped.take(bold)) }
                    append(grouped.drop(bold))
                },
                style = CodeTextStyles.inline.copy(fontSize = 13.sp, lineHeight = 22.sp),
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp).fillMaxWidth().testTag("fingerprint-full"),
            )
        }
        Text(
            stringResource(R.string.pair_confirm_full),
            style = MaterialTheme.typography.labelMedium.copy(lineHeight = 18.sp),
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 14.dp).fillMaxWidth(),
        )
        Text(
            stringResource(R.string.pair_confirm_address, step.address.toString()),
            style = MaterialTheme.typography.labelMedium.copy(lineHeight = 18.sp),
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 2.dp).fillMaxWidth(),
        )
    }
}

/** 核对指纹页底部：只有「不一样，取消」和「一样，配对」两个选择，没有别的路（红线第 2 条）。 */
@Composable
private fun ConfirmButtons(actions: PairingActions) {
    val colors = DesignTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 26.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .weight(1f)
                .height(54.dp)
                .clip(shape)
                .border(1.5.dp, colors.text, shape)
                .clickable(role = Role.Button, onClick = actions.onRejectFingerprint)
                .testTag("fingerprint-mismatch"),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(R.string.pair_confirm_mismatch),
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
            )
        }
        BlockButton(
            stringResource(R.string.pair_confirm_match),
            actions.onConfirmFingerprint,
            Modifier.weight(1.2f).height(54.dp).testTag("fingerprint-match"),
            primary = true,
            tall = true,
        )
    }
}

@Composable
private fun FailedStep(
    result: PairingResult,
    actions: PairingActions,
) {
    val body =
        when (result) {
            PairingResult.CodeInvalid -> stringResource(R.string.pair_failed_code)
            is PairingResult.Locked ->
                result.retryAfterSeconds?.let { stringResource(R.string.pair_failed_locked, it.toInt()) }
                    ?: stringResource(R.string.pair_failed_locked_unknown)
            PairingResult.DeviceLimit -> stringResource(R.string.pair_failed_device_limit)
            PairingResult.FingerprintMismatch -> stringResource(R.string.pair_failed_fingerprint)
            PairingResult.Unreachable -> stringResource(R.string.pair_failed_unreachable)
            is PairingResult.AppTooOld -> stringResource(R.string.pair_failed_app_too_old, result.protocol)
            PairingResult.Failed, is PairingResult.Paired -> stringResource(R.string.pair_failed_other)
        }
    // 指纹不一致时只能从头开始（重新扫码或重新输入地址），没有任何继续连接的选项（红线第 2 条）
    val again =
        when (result) {
            PairingResult.FingerprintMismatch -> stringResource(R.string.pair_start_over)
            else -> stringResource(R.string.action_retry)
        }
    Outcome(
        title = stringResource(R.string.pair_failed_title),
        body = body,
        primary = again to actions.onStartOver,
        secondary = stringResource(R.string.action_back) to actions.onClose,
    )
}

@Composable
private fun Outcome(
    title: String,
    body: String?,
    primary: Pair<String, () -> Unit>,
    secondary: Pair<String, () -> Unit>? = null,
) {
    Text(
        title,
        style = MaterialTheme.typography.headlineLarge,
        color = DesignTheme.colors.text,
        modifier = Modifier.semantics { heading() },
    )
    body?.let { Text(it, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp), color = DesignTheme.colors.textSecondary) }
    BlockButton(primary.first, primary.second, Modifier.fillMaxWidth().padding(top = 8.dp).height(54.dp), primary = true, tall = true)
    secondary?.let { (label, onClick) ->
        BlockButton(label, onClick, Modifier.fillMaxWidth().height(54.dp), tall = true)
    }
}

/** 正在连接、正在配对：中性的细圆环加一句话（不用信号色）。 */
@Composable
private fun Progress(text: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusMarker(StatusMark.LOADING)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = DesignTheme.colors.textSecondary)
    }
}
