package io.github.qianyeeew.kite.ui

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.DirectoryEntry
import io.github.qianyeeew.kite.data.api.DirectoryListing
import io.github.qianyeeew.kite.data.api.Workspace
import io.github.qianyeeew.kite.ui.sessions.AddProjectActions
import io.github.qianyeeew.kite.ui.sessions.AddProjectContent
import io.github.qianyeeew.kite.ui.sessions.NewFolder
import io.github.qianyeeew.kite.ui.sessions.ProjectError
import io.github.qianyeeew.kite.ui.sessions.ProjectNote
import io.github.qianyeeew.kite.ui.sessions.ProjectState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 添加项目（设计规格 7.15）。 */
@RunWith(AndroidJUnit4::class)
class AddProjectUiTest {
    @get:Rule
    val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val code =
        DirectoryListing(
            "/home/me/code",
            "/home/me",
            "/home/me",
            listOf(
                DirectoryEntry(".trash", "/home/me/code/.trash", true),
                DirectoryEntry("blog", "/home/me/code/blog", false),
                DirectoryEntry("scratch", "/home/me/code/scratch", false),
            ),
            false,
        )
    private val registered = listOf(Workspace("w1", "blog", "/home/me/code/blog"))
    private var back: OnBackPressedDispatcher? = null

    private fun text(
        id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private fun render(
        state: ProjectState,
        actions: AddProjectActions = AddProjectActions(),
        onLeave: () -> Unit = {},
        onRepair: (Boolean) -> Unit = {},
    ) {
        compose.setContent {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            KiteTheme {
                AddProjectContent(state, "测试电脑", registered, actions, onLeave, onRepair)
            }
        }
    }

    @Test
    fun foldersBreadcrumbsAndQuickFoldersAllNavigateAndTheButtonNamesTheFolder() {
        val browsed = mutableListOf<String>()
        render(ProjectState(code), AddProjectActions(onBrowse = { browsed += it }))
        compose.onNodeWithText("测试电脑").assertIsDisplayed()
        compose.onNodeWithTag("crumb:0").assertTextContains(text(R.string.project_home))
        compose.onNodeWithTag("project-add").assertTextContains(text(R.string.project_add_named, "code")).assertIsEnabled()
        compose.onNodeWithText(text(R.string.project_registered)).assertIsDisplayed()
        compose.onNodeWithTag("folder:scratch").performClick()
        compose.onNodeWithTag("crumb:0").performClick()
        compose.onNodeWithTag("quick:me").performClick()
        compose.runOnIdle { assertEquals(listOf("/home/me/code/scratch", "/home/me", "/home/me"), browsed) }
    }

    @Test
    fun hiddenFoldersStayOutOfTheWayUntilAsked() {
        render(ProjectState(code))
        compose.onNodeWithTag("folder:.trash").assertDoesNotExist()
        compose.onNodeWithTag("project-hidden-toggle").assertTextContains(text(R.string.project_hidden_more, 1)).performClick()
        compose.onNodeWithTag("folder:.trash").assertIsDisplayed()
    }

    @Test
    fun typedPathGoesThroughTheComputerAndTildeMeansHome() {
        val browsed = mutableListOf<String>()
        render(ProjectState(code), AddProjectActions(onBrowse = { browsed += it }))
        compose.onNodeWithTag("project-type-path").performClick()
        compose.onNodeWithTag("project-path-input").performTextReplacement("~/work")
        compose.onNodeWithText(text(R.string.project_go)).performClick()
        compose.runOnIdle { assertEquals(listOf("/home/me/work"), browsed) }
    }

    @Test
    fun registeredFolderOffersToUseIt() {
        render(ProjectState(code.copy(path = "/home/me/code/blog", entries = emptyList())))
        compose.onNodeWithTag("project-add").assertTextContains(text(R.string.project_use_this))
        compose.onNodeWithText(text(R.string.project_empty)).assertIsDisplayed()
    }

    @Test
    fun newFolderNameIsCheckedWhileTypingAndDuplicatesCanBeOpenedInstead() {
        var state by mutableStateOf(ProjectState(code, newFolder = NewFolder()))
        var created = 0
        var opened = 0
        // 名称经过「视图模型」回到界面，和真实页面一样
        compose.setContent {
            KiteTheme {
                AddProjectContent(
                    state,
                    "测试电脑",
                    registered,
                    AddProjectActions(
                        onName = { state = state.copy(newFolder = NewFolder(it)) },
                        onCreate = { created++ },
                        onOpenExisting = { opened++ },
                    ),
                )
            }
        }
        val name = compose.onNodeWithTag("project-new-name")
        compose.onNodeWithTag("project-create").assertIsNotEnabled()
        // 新建期间主按钮不能点，免得以为点的是新文件夹
        compose.onNodeWithTag("project-add").assertIsNotEnabled()
        name.performTextReplacement("a/b")
        compose.onNodeWithTag("project-name-message").assertTextContains(text(R.string.project_name_characters))
        compose.onNodeWithTag("project-create").assertIsNotEnabled()
        name.performTextReplacement("blog")
        compose.onNodeWithText(text(R.string.project_name_exists, "code", "blog")).assertIsDisplayed()
        compose.onNodeWithTag("project-create").assertIsNotEnabled()
        compose.onNodeWithTag("project-use-existing").performClick()
        name.performTextReplacement("kite-app")
        compose.onNodeWithTag("project-name-message").assertTextContains(text(R.string.project_new_folder_hint, "code"))
        compose.onNodeWithTag("project-create").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(1, opened)
            assertEquals(1, created)
        }
    }

    @Test
    fun createdButNotAddedOffersOnlyToRetryAdding() {
        var adds = 0
        val listing = code.copy(entries = code.entries + DirectoryEntry("kite-app", "/home/me/code/kite-app", false))
        render(
            ProjectState(listing, note = ProjectNote.NotAdded("/home/me/code/kite-app")),
            AddProjectActions(onAdd = { adds++ }),
        )
        compose.onNodeWithTag("project-note").assertTextContains(text(R.string.project_not_added, "kite-app"))
        compose.onNodeWithTag("project-new-folder-button").assertIsNotEnabled()
        compose.onNodeWithTag("project-add").assertTextContains(text(R.string.project_retry_add, "kite-app")).performClick()
        compose.runOnIdle { assertEquals(1, adds) }
    }

    @Test
    fun unconfirmedCreationAsksTheUserToConfirmTheFoundFolder() {
        val found = DirectoryEntry("app", "/home/me/code/app", false)
        render(
            ProjectState(code.copy(entries = code.entries + found), note = ProjectNote.Unconfirmed("app", checked = true, found = found)),
        )
        compose.onNodeWithTag("project-note").assertTextContains(text(R.string.project_unconfirmed_found, "app"))
        compose.onNodeWithTag("project-add").assertTextContains(text(R.string.project_add_named, "app"))
    }

    @Test
    fun fingerprintMismatchOnlyOffersRepairing() {
        var repaired = 0
        render(ProjectState(error = ProjectError.FINGERPRINT), onRepair = { repaired++ })
        compose.onNodeWithText(text(R.string.project_fingerprint_detail)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.action_retry)).assertDoesNotExist()
        compose.onNodeWithTag("project-add").assertIsNotEnabled()
        compose.onNodeWithTag("project-new-folder-button").assertIsNotEnabled()
        compose.onNodeWithText(text(R.string.host_repair)).performClick()
        compose.onNodeWithText(text(R.string.pair_method_scan)).performClick()
        compose.runOnIdle { assertEquals(1, repaired) }
    }

    @Test
    fun offlinePageCanRetry() {
        var retries = 0
        render(ProjectState(code, error = ProjectError.OFFLINE), AddProjectActions(onRetry = { retries++ }))
        compose.onNodeWithText(text(R.string.project_offline_title)).assertIsDisplayed()
        compose.onNodeWithTag("project-add").assertIsNotEnabled()
        compose.onNodeWithText(text(R.string.action_retry)).performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test
    fun backGestureGoesUpAFolderFirstButTheArrowLeaves() {
        var backs = 0
        var leaves = 0
        render(
            ProjectState(code),
            AddProjectActions(onBack = { ++backs == 1 }),
            onLeave = { leaves++ },
        )
        compose.runOnIdle { back!!.onBackPressed() }
        compose.runOnIdle { assertEquals(0, leaves) }
        compose.runOnIdle { back!!.onBackPressed() }
        compose.runOnIdle { assertEquals(1, leaves) }
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        compose.runOnIdle {
            assertEquals(2, backs)
            assertEquals(2, leaves)
        }
    }

    @Test
    fun backGestureIsIgnoredWhileWriting() {
        var backs = 0
        var leaves = 0
        render(ProjectState(code, writing = true), AddProjectActions(onBack = { backs++ > 0 }), onLeave = { leaves++ })
        compose.runOnIdle { back!!.onBackPressed() }
        compose.runOnIdle {
            assertEquals(0, backs)
            assertEquals(0, leaves)
        }
        compose.onNodeWithTag("project-add").assertTextContains(text(R.string.project_adding))
    }
}
