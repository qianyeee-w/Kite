package io.github.qianyeeew.kite.ui.hosts

import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.host.AddressKind
import io.github.qianyeeew.kite.data.host.HostAddress
import io.github.qianyeeew.kite.data.live.LinkStatus
import io.github.qianyeeew.kite.data.live.OfflineReason
import io.github.qianyeeew.kite.data.live.PairingReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 电脑菜单的短状态（设计规格 7.7）和「电脑与设置」里的一句状态（7.8）。 */
class HostStatusTextTest {
    private val online = LinkStatus.Online(HostAddress("192.168.1.5", 3190))

    @Test
    fun menuShowsNothingWhenTheComputerIsFine() {
        assertNull(menuStatus(online))
        assertNull(menuStatus(LinkStatus.Stopped))
    }

    @Test
    fun menuShortStatusesFollowTheDesignTable() {
        val cases =
            mapOf(
                LinkStatus.Connecting to StatusText(R.string.host_menu_connecting, StatusTone.NORMAL),
                LinkStatus.Offline(OfflineReason.UNREACHABLE, 1_000) to StatusText(R.string.host_menu_unreachable, StatusTone.NORMAL),
                LinkStatus.FingerprintMismatch() to StatusText(R.string.host_menu_rejected, StatusTone.DANGER),
                LinkStatus.NeedsPairing(PairingReason.TOKEN_REVOKED) to StatusText(R.string.host_menu_needs_pairing, StatusTone.WAITING),
                LinkStatus.DshIncompatible("0.1.0") to StatusText(R.string.host_menu_incompatible, StatusTone.WAITING),
                LinkStatus.AppTooOld(9) to StatusText(R.string.host_menu_app_old, StatusTone.WAITING),
            )
        cases.forEach { (status, expected) -> assertEquals(status.toString(), expected, menuStatus(status)) }
    }

    @Test
    fun lineStatusSaysHowEachComputerIsDoing() {
        // 连上了写走的是哪条路（画板 `Computers`）
        assertEquals(StatusText(R.string.host_line_online_lan, StatusTone.NORMAL), lineStatus(online))
        val relay = LinkStatus.Online(HostAddress("relay.example.com", 443, AddressKind.RELAY))
        assertEquals(StatusText(R.string.host_line_online_relay, StatusTone.NORMAL), lineStatus(relay))
        assertEquals(StatusText(R.string.host_line_rejected, StatusTone.DANGER), lineStatus(LinkStatus.FingerprintMismatch()))
        assertEquals(StatusText(R.string.host_line_incompatible, StatusTone.WAITING), lineStatus(LinkStatus.DshIncompatible(null)))
        assertEquals(StatusText(R.string.host_line_stopped, StatusTone.NORMAL), lineStatus(LinkStatus.Stopped))
    }
}
