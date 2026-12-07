package io.github.qianyeeew.kite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * 对外开放的组件（security.md「App 端的通知」、ADR 0018）：只有桌面入口 MainActivity 对外开放。
 * 通知里审批按钮的入口、前台服务都不对外开放，别的 App 构造不了能提交审批的 Intent。直接检查源码中的 manifest。
 */
class ExportedComponentsTest {
    private val androidNs = "http://schemas.android.com/apk/res/android"

    private val components: List<Element> by lazy {
        val file = File("src/main/AndroidManifest.xml")
        assertTrue("找不到 ${file.absolutePath}", file.isFile)
        val root =
            DocumentBuilderFactory
                .newInstance()
                .apply { isNamespaceAware = true }
                .newDocumentBuilder()
                .parse(file)
                .documentElement
        listOf("activity", "activity-alias", "service", "receiver", "provider").flatMap { tag ->
            val nodes = root.getElementsByTagName(tag)
            (0 until nodes.length).map { nodes.item(it) as Element }
        }
    }

    private fun named(name: String) = components.single { it.getAttributeNS(androidNs, "name") == name }

    @Test
    fun onlyTheLauncherIsExported() {
        val exported = components.filter { it.getAttributeNS(androidNs, "exported") == "true" }.map { it.getAttributeNS(androidNs, "name") }
        assertEquals(listOf(".MainActivity"), exported)
    }

    @Test
    fun theNotificationActionEntryIsNotExported() {
        // 【反向】伪造的入口：别的 App 启动不了它（每个组件都必须明写 exported，不靠默认值）
        val entry = named(".NotificationActionActivity")
        assertEquals("false", entry.getAttributeNS(androidNs, "exported"))
        assertEquals("没有 intent-filter", 0, entry.getElementsByTagName("intent-filter").length)
        assertEquals("false", named(".service.LinkService").getAttributeNS(androidNs, "exported"))
        for (component in components) {
            assertTrue(
                component.getAttributeNS(androidNs, "name"),
                component.hasAttributeNS(androidNs, "exported"),
            )
        }
    }
}
