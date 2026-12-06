package io.github.qianyeeew.kite.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.qianyeeew.kite.ui.common.DesignDialog
import io.github.qianyeeew.kite.ui.common.DesignTextField
import io.github.qianyeeew.kite.ui.common.DialogAction
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 各种确认共用的框（设计规格第 10 节）：标题、说明、三种按钮和输入框。 */
@RunWith(AndroidJUnit4::class)
class DesignDialogUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun buttonsDoWhatTheySay() {
        val clicks = mutableListOf<String>()
        compose.setContent {
            KiteTheme {
                DesignDialog(
                    onDismiss = { clicks += "outside" },
                    title = "删除「书房台式机」？",
                    body = "手机上的配对信息会删掉。",
                    confirm = DialogAction("删除", { clicks += "confirm" }, danger = true, tag = "confirm"),
                    dismiss = DialogAction("取消", { clicks += "dismiss" }),
                    extra = DialogAction("删除这个地址", { clicks += "extra" }, danger = true),
                )
            }
        }
        compose.onNodeWithText("删除「书房台式机」？").assertIsDisplayed()
        compose.onNodeWithText("手机上的配对信息会删掉。").assertIsDisplayed()
        compose.onNodeWithTag("confirm").performClick()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("删除这个地址").performClick()
        compose.runOnIdle { assertEquals(listOf("confirm", "dismiss", "extra"), clicks) }
    }

    @Test
    fun disabledActionCannotBeClicked() {
        var clicked = 0
        compose.setContent {
            KiteTheme {
                DesignDialog(
                    onDismiss = {},
                    title = "标题",
                    confirm = DialogAction("保存", { clicked++ }, enabled = false, tag = "save"),
                )
            }
        }
        compose.onNodeWithTag("save").assertIsNotEnabled().performClick()
        compose.runOnIdle { assertEquals(0, clicked) }
    }

    /** 输入框：没写时显示示例；有错时朱红字写原因，代替下面的说明。 */
    @Test
    fun textFieldShowsPlaceholderAndError() {
        var text by mutableStateOf("")
        var error by mutableStateOf<String?>(null)
        compose.setContent {
            KiteTheme {
                DesignTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = "电脑地址",
                    placeholder = "例如 192.168.1.5",
                    supporting = "局域网里的地址",
                    error = error,
                    tag = "field",
                )
            }
        }
        compose.onNodeWithText("例如 192.168.1.5").assertIsDisplayed()
        compose.onNodeWithText("局域网里的地址").assertIsDisplayed()
        compose.onNodeWithTag("field").performTextInput("10.0")
        compose.onNodeWithText("例如 192.168.1.5").assertDoesNotExist()
        error = "地址格式不对"
        compose.onNodeWithText("地址格式不对").assertIsDisplayed()
        compose.onNodeWithText("局域网里的地址").assertDoesNotExist()
        compose.runOnIdle { assertEquals("10.0", text) }
    }
}
