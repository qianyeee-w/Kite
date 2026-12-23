package io.github.qianyeeew.kite.ui

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.host.Credentials
import io.github.qianyeeew.kite.data.host.DeviceToken
import io.github.qianyeeew.kite.data.host.Host
import io.github.qianyeeew.kite.data.host.HostAddress
import io.github.qianyeeew.kite.data.live.LinkStatus
import io.github.qianyeeew.kite.data.live.OfflineReason
import io.github.qianyeeew.kite.data.live.PairingReason
import io.github.qianyeeew.kite.data.net.Fingerprint
import io.github.qianyeeew.kite.data.pairing.PairingResult
import io.github.qianyeeew.kite.ui.hosts.HostDetail
import io.github.qianyeeew.kite.ui.hosts.HostDetailContent
import io.github.qianyeeew.kite.ui.pairing.PairingActions
import io.github.qianyeeew.kite.ui.pairing.PairingContent
import io.github.qianyeeew.kite.ui.pairing.PairingStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 界面上的安全要求（m2-android.md 第 4 节）：证书指纹不一致时，界面上**没有**「继续」之类的选项（红线第 2 条），
 * 能点的只有重新开始、重新配对、移除和返回。手动配对时用大号字体显示指纹的前 8 位（protocol.md 2.3）。
 */
@RunWith(AndroidJUnit4::class)
class PairingSecurityUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val fingerprint = Fingerprint.parse("Oaj69GfnJH_P-CmHX0B6Vxe-YBlVHoveBj7rSEae14M")!!
    private val address = HostAddress("192.168.1.5", 3190)
    private val received = Fingerprint.parse("yZ-GwTDlrm7Jzce_f7LoWNslYqgUhAuhzIqX9BSgHhk")!!

    /**
     * 证书指纹不对时整页换成「已拒绝连接」（画板 `Refused`）：说明原因，并排画出配对时记下的和这次收到的指纹图案，
     * 没有「继续」之类的字样。
     */
    @Test
    fun hostWithMismatchedFingerprintShowsTheRefusedPage() {
        showHost(LinkStatus.FingerprintMismatch(received))
        assertNoBypassWording()
        compose.onNodeWithTag("refused").assertExists()
        compose.onNodeWithText(text(R.string.refused_title)).assertExists()
        compose.onNodeWithText(context.getString(R.string.refused_body, "MY-PC")).assertExists()
        compose.onNodeWithTag("refused-fingerprint", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("refused-received", useUnmergedTree = true).assertExists()
        compose.onAllNodesWithContentDescription(text(R.string.fingerprint_pattern)).assertCountEquals(2)
        compose.onNodeWithText("Oaj69Gfn").assertExists()
        compose.onNodeWithText(received.value.take(8)).assertExists()
        compose.onNodeWithText(text(R.string.refused_reinstalled_compare)).assertExists()
        // 正常的电脑详情（状态卡片、改名、改地址）不出现
        compose.onNodeWithTag("status-card").assertDoesNotExist()
        compose.onNodeWithTag("host-rename").assertDoesNotExist()
        // 「重新配对」先选方式，「移除这台电脑」先确认
        compose.onNodeWithTag("refused-repair").performClick()
        // 弹窗标题和页面上的按钮都叫「重新配对」，按标签排除按钮
        compose.onNode(hasText(text(R.string.repair_method_title)) and !hasTestTag("refused-repair")).assertExists()
    }

    /** 已拒绝连接页上没有继续连接的入口（红线第 2 条）：能点的只有返回、重新配对、移除这台电脑。 */
    @Test
    fun refusedPageHasNoWayToConnect() {
        var repaired = 0
        showHost(LinkStatus.FingerprintMismatch(), onRepair = { repaired++ })
        compose.onAllNodesWithText(text(R.string.host_retry)).assertCountEquals(0)
        compose.onAllNodesWithText(text(R.string.host_repair)).assertCountEquals(1)
        assertEquals(
            setOf(text(R.string.action_back), text(R.string.host_repair), text(R.string.host_remove_link)),
            clickableLabels().toSet(),
        )
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val directory = java.io.File(context.getExternalFilesDir(null), "visual-verification").apply { mkdirs() }
        java.io
            .File(
                directory,
                "host-refused.png",
            ).outputStream()
            .use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        compose.onNodeWithTag("refused-remove").performClick()
        compose.onNodeWithText(context.getString(R.string.host_remove_title, "MY-PC")).assertExists()
        compose.runOnIdle { assertEquals(0, repaired) }
    }

    /** 第二道检查拦下时不知道这次收到的是什么：只画配对时记下的。 */
    @Test
    fun refusedPageWithoutTheReceivedFingerprintShowsOnlyTheRecordedOne() {
        showHost(LinkStatus.FingerprintMismatch())
        compose.onAllNodesWithContentDescription(text(R.string.fingerprint_pattern)).assertCountEquals(1)
        compose.onNodeWithTag("refused-received", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.refused_reinstalled)).assertExists()
    }

    @Test
    fun otherStatusesOfferTheRightAction() {
        showHost(LinkStatus.NeedsPairing(PairingReason.TOKEN_REVOKED))
        assertEquals(listOf(text(R.string.host_repair)), clickableLabels(hasAnyAncestor(hasTestTag("status-card"))))
    }

    @Test
    fun offlineHostOffersRetry() {
        showHost(LinkStatus.Offline(OfflineReason.UNREACHABLE, 1_000))
        assertEquals(listOf(text(R.string.host_retry)), clickableLabels(hasAnyAncestor(hasTestTag("status-card"))))
    }

    @Test
    fun pairingRejectedByFingerprintOffersOnlyStartingOver() {
        showPairing(PairingStep.Failed(PairingResult.FingerprintMismatch))
        assertNoBypassWording()
        assertEquals(
            setOf(text(R.string.pair_start_over), text(R.string.action_back)),
            clickableLabels().toSet(),
        )
    }

    @Test
    fun userRejectedFingerprintOffersOnlyReenteringOrLeaving() {
        showPairing(PairingStep.FingerprintRejected)
        assertNoBypassWording()
        assertEquals(setOf(text(R.string.pair_reenter), text(R.string.action_back)), clickableLabels().toSet())
    }

    @Test
    fun confirmationShowsFirstEightCharactersAndBothChoicesWork() {
        var confirmed = 0
        var rejected = 0
        showPairing(
            PairingStep.ConfirmFingerprint(address, fingerprint),
            PairingActions(onConfirmFingerprint = { confirmed++ }, onRejectFingerprint = { rejected++ }),
        )
        compose.onNodeWithTag("fingerprint-pattern").assertExists()
        compose.onNodeWithContentDescription(text(R.string.fingerprint_pattern)).assertExists()
        compose.onNodeWithTag("fingerprint-prefix").assertExists()
        val prefix =
            compose
                .onNodeWithTag("fingerprint-prefix")
                .fetchSemanticsNode()
                .config
                .getOrNull(SemanticsProperties.Text)
                ?.joinToString()
        assertEquals("Oaj69Gfn", prefix)

        // 下面小字是完整指纹（四个一组）
        compose.onNodeWithTag("fingerprint-full").assertTextContains("Oaj6 9Gfn JH_P", substring = true)
        compose.onNodeWithText(text(R.string.pair_method_title)).assertExists()
        // 只有返回、「不一样，取消」和「一样，配对」
        assertEquals(
            setOf(text(R.string.action_back), text(R.string.pair_confirm_mismatch), text(R.string.pair_confirm_match)),
            clickableLabels().toSet(),
        )
        assertNoBypassWording()

        compose.onNodeWithTag("fingerprint-mismatch").performClick()
        compose.onNodeWithTag("fingerprint-match").performClick()
        assertEquals(1, rejected)
        assertEquals(1, confirmed)
    }

    /** 重新配对时顶栏写「重新配对」。 */
    @Test
    fun repairingSaysSoInTheTopBar() {
        compose.setContent {
            KiteTheme { PairingContent(PairingStep.ConfirmFingerprint(address, fingerprint), replacing = true, actions = PairingActions()) }
        }
        compose.onNodeWithText(text(R.string.repair_title)).assertExists()
        compose.onNodeWithText(text(R.string.pair_method_title)).assertDoesNotExist()
    }

    private fun showHost(
        status: LinkStatus,
        onRepair: (Boolean) -> Unit = {},
    ) {
        val host =
            Host(
                hostId = "h1",
                name = "MY-PC",
                addresses = listOf(address),
                lastGoodAddress = address,
                deviceId = "d_1",
                credentials = Credentials(fingerprint, DeviceToken.parse("tok3n_SECRET-abcdefghijklmnopqrstuvwxyz0120")!!),
            )
        compose.setContent {
            KiteTheme {
                HostDetailContent(
                    detail = HostDetail(host, status),
                    removing = false,
                    onBack = {},
                    onRename = { true },
                    onSaveAddress = { _, _ -> null },
                    onRemoveAddress = {},
                    onRetry = {},
                    onRepair = onRepair,
                    onRemove = {},
                )
            }
        }
    }

    private fun showPairing(
        step: PairingStep,
        actions: PairingActions = PairingActions(),
    ) {
        compose.setContent { KiteTheme { PairingContent(step, replacing = false, actions = actions) } }
    }

    /** 整个界面上没有任何「继续」「仍然」「忽略」「信任」之类的字样。 */
    private fun assertNoBypassWording() {
        val all =
            compose
                .onAllNodes(SemanticsMatcher("任何节点") { true }, useUnmergedTree = true)
                .fetchSemanticsNodes()
                .flatMap { node ->
                    node.config
                        .getOrNull(SemanticsProperties.Text)
                        .orEmpty()
                        .map { it.text } +
                        node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                }
        assertTrue("界面上没有任何文字，测试本身有问题", all.isNotEmpty())
        for (word in listOf("继续", "仍然", "忽略", "信任")) {
            assertTrue("界面上出现了「$word」：$all", all.none { word in it })
        }
    }

    /** 能点击的元素的文字（按钮的文字或图标的说明）。 */
    private fun clickableLabels(scope: SemanticsMatcher? = null): List<String> {
        val matcher = if (scope == null) hasClickAction() else hasClickAction() and scope
        return compose.onAllNodes(matcher).fetchSemanticsNodes().map { node ->
            node.config
                .getOrNull(SemanticsProperties.Text)
                ?.joinToString { it.text }
                ?: node.config
                    .getOrNull(SemanticsProperties.ContentDescription)
                    .orEmpty()
                    .joinToString()
        }
    }

    private fun text(id: Int): String = context.getString(id)
}
