package io.github.qianyeeew.kite.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.api.DirectoryEntry
import io.github.qianyeeew.kite.data.api.DirectoryListing
import io.github.qianyeeew.kite.ui.sessions.ProjectError
import io.github.qianyeeew.kite.ui.sessions.ProjectMode
import io.github.qianyeeew.kite.ui.sessions.ProjectPage
import io.github.qianyeeew.kite.ui.sessions.ProjectPageActions
import io.github.qianyeeew.kite.ui.sessions.ProjectState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 「用已有的文件夹」和「新建项目」两页（画板 `Folders`、`NewProject`）。 */
@RunWith(AndroidJUnit4::class)
class ProjectPagesUiTest {
    @get:Rule
    val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val listing =
        DirectoryListing(
            "/home/me/code",
            "/home/me",
            "/home/me",
            listOf(
                DirectoryEntry(".cache", "/home/me/code/.cache", true),
                DirectoryEntry("kite", "/home/me/code/kite", false),
                DirectoryEntry("notes-app", "/home/me/code/notes-app", false),
            ),
            false,
        )

    private fun render(
        initial: ProjectState,
        actions: (update: (ProjectState) -> Unit) -> ProjectPageActions = { ProjectPageActions() },
    ) {
        var state by mutableStateOf(initial)
        val pageActions = actions { state = it }
        compose.setContent {
            KiteTheme { ProjectPage(state, "书房台式机", projects = listOf("/home/me/code/kite"), actions = pageActions) }
        }
    }

    /** 点名字是选中，点箭头进到里面；已经是项目的标「已是项目」；隐藏文件夹默认收起；底部写选中的路径和「用 notes-app」。 */
    @Test
    fun foldersSelectByNameAndEnterByArrow() {
        val browsed = mutableListOf<String?>()
        var submitted = 0
        var current = ProjectState(ProjectMode.IMPORT, listing)
        render(current) { update ->
            ProjectPageActions(
                onBrowse = { browsed += it },
                onSelect = { path ->
                    current = current.copy(selected = if (current.selected == path) null else path)
                    update(current)
                },
                onSubmit = { submitted++ },
            )
        }
        compose.onNodeWithText(context.getString(R.string.folders_on_host, "书房台式机")).assertExists()
        compose.onNodeWithTag("project-path:/home/me").assertTextEquals("~")
        compose.onNodeWithTag("project-path:current", useUnmergedTree = true).assertTextEquals("code")
        compose.onNodeWithTag("folder:.cache").assertDoesNotExist()
        compose.onNodeWithTag("folder-select:kite").assertTextContains(context.getString(R.string.folders_is_project), substring = true)
        // 没选时用当前的文件夹
        compose.onNodeWithTag("folders-target", useUnmergedTree = true).assertTextEquals("~/code")
        compose.onNodeWithTag("folders-use").assertTextContains(context.getString(R.string.folders_use, "code"))
        compose.onNodeWithTag("folder-select:notes-app").performClick()
        compose.onNodeWithTag("folder-select:notes-app").assertIsSelected()
        compose.onNodeWithTag("folders-target", useUnmergedTree = true).assertTextEquals("~/code/notes-app")
        compose.onNodeWithTag("folders-use").assertTextContains(context.getString(R.string.folders_use, "notes-app")).performClick()
        compose.onNodeWithTag("folder-enter:kite").performClick()
        compose.onNodeWithTag("project-path:/home/me").performClick()
        compose.onNodeWithTag("folders-hidden").performClick()
        compose.onNodeWithTag("folder:.cache").assertExists()
        compose.runOnIdle {
            assertEquals(1, submitted)
            assertEquals(listOf<String?>("/home/me/code/kite", "/home/me"), browsed)
        }
    }

    /** 「在这里新建」进新建项目，「换个位置」回到浏览。 */
    @Test
    fun switchingBetweenTheTwoPages() {
        val modes = mutableListOf<ProjectMode>()
        var current = ProjectState(ProjectMode.IMPORT, listing)
        render(current) { update ->
            ProjectPageActions(onMode = { mode ->
                modes += mode
                current = current.copy(mode = mode)
                update(current)
            })
        }
        compose.onNodeWithTag("folders-create-here").performClick()
        compose.onNodeWithTag("new-project").assertExists()
        compose.onNodeWithText(context.getString(R.string.new_project_on_host, "书房台式机")).assertExists()
        compose.onNodeWithTag("new-project-elsewhere").performClick()
        compose.onNodeWithTag("folders").assertExists()
        compose.runOnIdle { assertEquals(listOf(ProjectMode.CREATE, ProjectMode.IMPORT), modes) }
    }

    /** 写名字时实时写出会建在哪；重名、名字不合法时在输入框下面用朱红字说明，按钮不可点。 */
    @Test
    fun newProjectChecksTheNameAsYouType() {
        var current = ProjectState(ProjectMode.CREATE, listing)
        var submitted = 0
        render(current) { update ->
            ProjectPageActions(
                onName = {
                    current = current.copy(name = it)
                    update(current)
                },
                onSubmit = { submitted++ },
            )
        }
        compose.onNodeWithTag("new-project-create").assertIsNotEnabled()
        compose.onNodeWithTag("new-project-existing:notes-app").assertExists()
        compose.onNodeWithTag("new-project-name").performTextInput("kite")
        compose.onNodeWithTag("new-project-problem").assertTextEquals(context.getString(R.string.new_project_exists, "kite"))
        compose.onNodeWithTag("new-project-create").assertIsNotEnabled()
        compose.onNodeWithTag("new-project-name").performTextReplacement("a/b")
        compose.onNodeWithTag("new-project-problem").assertTextEquals(context.getString(R.string.new_project_invalid))
        compose.onNodeWithTag("new-project-name").performTextReplacement("kite-docs")
        compose.onNodeWithTag("new-project-problem").assertDoesNotExist()
        compose.onNodeWithTag("new-project-where").assertTextEquals(context.getString(R.string.new_project_will_be, "~/code/kite-docs"))
        compose.onNodeWithTag("new-project-create").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, submitted) }
    }

    /** 创建结果不确定：不能再建，说明怎么办。 */
    @Test
    fun uncertainCreationBlocksAnotherWrite() {
        render(ProjectState(ProjectMode.CREATE, listing, "app", uncertainCreation = true, error = ProjectError.OFFLINE))
        compose.onNodeWithTag("new-project-create").assertIsNotEnabled()
        compose.onNodeWithText(context.getString(R.string.project_uncertain)).assertExists()
        compose.onNodeWithTag("new-project-elsewhere").assertIsEnabled()
    }

    /** 文件夹建好了、登记失败：按钮只重试登记，名字不能再改。 */
    @Test
    fun knownPartialSuccessOffersOnlyRegistrationRetry() {
        var retries = 0
        render(
            ProjectState(
                ProjectMode.CREATE,
                listing,
                "new",
                registrationPath = "/home/me/code/new",
                directoryCreated = true,
                error = ProjectError.FAILED,
            ),
        ) { ProjectPageActions(onSubmit = { retries++ }) }
        compose.onNodeWithText(context.getString(R.string.project_partial)).assertExists()
        compose.onNodeWithTag("new-project-name").assertIsNotEnabled()
        compose.onNodeWithTag("new-project-create").assertTextContains(context.getString(R.string.project_retry_register)).performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    /** 文件夹没读出来：写原因，可以再试一次；不能在上一个文件夹里误用。 */
    @Test
    fun failedListingOffersRetryAndBlocksUse() {
        var retries = 0
        render(ProjectState(ProjectMode.IMPORT, listing, listingFailed = true, error = ProjectError.UNAVAILABLE)) {
            ProjectPageActions(onRetry = { retries++ })
        }
        compose.onNodeWithText(context.getString(R.string.project_unavailable)).assertExists()
        compose.onNodeWithTag("folders-use").assertIsNotEnabled()
        compose.onNodeWithTag("project-retry").performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    /** 电脑端太旧：说明要升级，什么都不能做。 */
    @Test
    fun oldComputerExplainsUpgrade() {
        render(ProjectState(ProjectMode.IMPORT, listing, listingFailed = true, error = ProjectError.UPGRADE))
        compose.onNodeWithText(context.getString(R.string.project_upgrade)).assertExists()
        compose.onNodeWithTag("project-retry").assertDoesNotExist()
        compose.onNodeWithTag("folders-use").assertIsNotEnabled()
        compose.onNodeWithTag("folders-create-here").assertIsNotEnabled()
    }
}
