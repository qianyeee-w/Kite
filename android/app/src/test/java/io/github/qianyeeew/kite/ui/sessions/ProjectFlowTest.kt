package io.github.qianyeeew.kite.ui.sessions

import io.github.qianyeeew.kite.data.api.ApiException
import io.github.qianyeeew.kite.data.api.DirectoryEntry
import io.github.qianyeeew.kite.data.api.DirectoryListing
import io.github.qianyeeew.kite.data.api.ErrorCode
import io.github.qianyeeew.kite.data.api.Workspace
import io.github.qianyeeew.kite.data.api.WorkspaceRegistration
import io.github.qianyeeew.kite.data.live.OfflineException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class ProjectFlowTest {
    private val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher())
    private val backend = FakeProjects()
    private var known = listOf<Workspace>()
    private val flow = ProjectFlow(scope, backend) { known }

    private val state get() = flow.state.value!!

    @After
    fun close() = scope.cancel()

    @Test
    fun opensInTheFolderHoldingMostProjectsOtherwiseHome() {
        known = listOf(Workspace("a", "a", "/srv/a"), Workspace("b", "b", "/work/b"), Workspace("c", "c", "/work/c"))
        flow.open()
        assertEquals(listOf<String?>("/work"), backend.reads)
        assertEquals("/work", state.listing?.path)

        known = emptyList()
        flow.dismiss()
        flow.open()
        assertEquals(listOf("/work", null), backend.reads)
    }

    @Test
    fun startFolderThatCannotBeReadFallsBackToHome() {
        known = listOf(Workspace("a", "a", "/gone/a"))
        backend.failing["/gone"] = ApiException.Http(422, ErrorCode.DIRECTORY_UNAVAILABLE, null)
        flow.open()
        assertEquals(listOf("/gone", null), backend.reads)
        assertEquals("/work", state.listing?.path)
        assertNull(state.error)
    }

    @Test
    fun backGestureWalksBackThroughVisitedFoldersThenLetsThePageLeave() {
        flow.open()
        flow.browse("/work/a")
        flow.browse("/work/a/b")
        assertEquals(listOf("/work", "/work/a"), state.history)
        assertTrue(flow.back())
        assertEquals("/work/a", state.listing?.path)
        assertTrue(flow.back())
        assertEquals("/work", state.listing?.path)
        assertFalse(flow.back())
    }

    @Test
    fun failedNavigationStaysInTheShownFolderSoActionsNeverTargetTheFailedPath() {
        flow.open()
        backend.failing["/nowhere"] = ApiException.Http(422, ErrorCode.DIRECTORY_UNAVAILABLE, null)
        flow.browse("/nowhere")
        assertEquals("/work", state.listing?.path)
        assertEquals(ProjectError.UNAVAILABLE, state.error)
        assertTrue(state.history.isEmpty())
        assertEquals("/work", state.target)
        flow.add()
        assertEquals(listOf("/work"), backend.registered)
    }

    @Test
    fun addingRegistersTheShownFolderWithoutCreatingAnything() {
        flow.open()
        flow.browse("/work/existing")
        flow.add()
        assertEquals(listOf("/work/existing"), backend.registered)
        assertTrue(backend.created.isEmpty())
        assertEquals("w1", state.added?.workspaceId)
        flow.add()
        flow.startNewFolder()
        assertEquals(1, backend.registered.size)
        assertNull(state.newFolder)
    }

    @Test
    fun createThenRegistrationFailureRetriesOnlyRegistration() {
        backend.registerError = ApiException.Http(503, ErrorCode.DSH_UNAVAILABLE, null)
        flow.open()
        flow.startNewFolder()
        flow.name("中文项目")
        flow.create()
        assertEquals(ProjectNote.NotAdded("/work/中文项目"), state.note)
        assertNull(state.newFolder)
        assertFalse(state.canStartNewFolder)
        assertEquals("/work/中文项目", state.target)
        // 刚建好的文件夹出现在列表里
        assertTrue(state.listing!!.entries.any { it.name == "中文项目" })

        backend.registerError = null
        flow.add()
        assertEquals(listOf("中文项目"), backend.created)
        assertEquals(listOf("/work/中文项目", "/work/中文项目"), backend.registered)
        assertEquals("w1", state.added?.workspaceId)
    }

    @Test
    fun lostCreationReceiptNeverResendsCreateAndHighlightsTheFolderIfItLanded() {
        backend.createError = ApiException.Network(IOException())
        flow.open()
        flow.startNewFolder()
        flow.name("app")
        flow.create()
        val note = state.note as ProjectNote.Unconfirmed
        assertTrue(note.checked)
        assertEquals("/work/app", note.found?.path)
        assertEquals("/work/app", state.target)
        assertEquals(1, backend.created.size)
        assertTrue(backend.registered.isEmpty())
        // 编辑区已经收起，不能原样再建一次
        flow.create()
        assertEquals(1, backend.created.size)

        backend.createError = null
        flow.add()
        assertEquals(1, backend.created.size)
        assertEquals(listOf("/work/app"), backend.registered)
    }

    @Test
    fun lostCreationReceiptWithoutTheFolderLetsTheUserCreateAgain() {
        backend.createError = ApiException.Http(500, ErrorCode.DIRECTORY_CREATE_FAILED, null)
        backend.createLands = false
        flow.open()
        flow.startNewFolder()
        flow.name("app")
        flow.create()
        val note = state.note as ProjectNote.Unconfirmed
        assertTrue(note.checked)
        assertNull(note.found)
        assertEquals("/work", state.target)
        assertTrue(backend.registered.isEmpty())
        assertTrue(state.canStartNewFolder)
    }

    @Test
    fun repeatedTapsBackAndLeavingWhileWritingDoNotDuplicateRequests() {
        backend.gate = CompletableDeferred()
        flow.open()
        flow.startNewFolder()
        flow.name("app")
        flow.create()
        assertTrue(state.writing)
        flow.create()
        flow.add()
        flow.dismiss()
        assertTrue(flow.back())
        flow.browse("/elsewhere")
        flow.open()
        assertTrue(state.writing)
        backend.gate!!.complete(Unit)
        assertEquals(listOf("app"), backend.created)
        assertEquals(1, backend.registered.size)
        assertEquals(listOf<String?>(null), backend.reads)
    }

    @Test
    fun nameTheComputerRejectsKeepsTheEditorAndNeedsANewName() {
        backend.createError = ApiException.Http(409, ErrorCode.DIRECTORY_EXISTS, null)
        backend.createLands = false
        flow.open()
        flow.startNewFolder()
        flow.name("app")
        flow.create()
        assertEquals(NewFolder("app", ProjectError.EXISTS), state.newFolder)
        assertNull(state.note)
        assertFalse(state.canCreate)
        flow.create()
        assertEquals(1, backend.created.size)
        assertTrue(backend.registered.isEmpty())

        backend.createError = null
        backend.createLands = true
        flow.name("another")
        flow.create()
        assertEquals(listOf("/work/another"), backend.registered)
    }

    @Test
    fun invalidOrDuplicateNamesAreNeverSent() {
        backend.entries["/work"] = listOf(DirectoryEntry("Blog", "/work/Blog", false))
        flow.open()
        flow.startNewFolder()
        for (name in listOf("", "a/b", "a\\b", "..", "name.", "CON", "x".repeat(129), "Blog")) {
            flow.name(name)
            assertFalse(name, state.canCreate)
            flow.create()
        }
        assertTrue(backend.created.isEmpty())
        // Linux 区分大小写：blog 和 Blog 是两个名字
        flow.name("blog")
        assertTrue(state.canCreate)
    }

    @Test
    fun offlineBeforeSendingKeepsTheEditorAndCanBeRetried() {
        backend.createOffline = true
        flow.open()
        flow.startNewFolder()
        flow.name("app")
        flow.create()
        assertEquals(NewFolder("app", ProjectError.OFFLINE), state.newFolder)
        assertNull(state.note)
        backend.createOffline = false
        assertTrue(state.canCreate)
        flow.create()
        assertEquals(listOf("app"), backend.created)
    }

    @Test
    fun addingAnExistingFolderThatFailsCanSimplyBeRetried() {
        backend.registerError = ApiException.Network(IOException())
        flow.open()
        flow.add()
        assertEquals(ProjectNote.AddFailed("/work", ProjectError.OFFLINE), state.note)
        backend.registerError = null
        flow.add()
        assertEquals(listOf("/work", "/work"), backend.registered)
        assertTrue(backend.created.isEmpty())
    }

    @Test
    fun openingTheExistingFolderOfTheSameNameWalksIntoIt() {
        backend.entries["/work"] = listOf(DirectoryEntry("blog", "/work/blog", false))
        flow.open()
        flow.startNewFolder()
        flow.name("blog")
        assertEquals(NameProblem.EXISTS, state.nameProblem)
        flow.openExisting()
        assertEquals("/work/blog", state.listing?.path)
        assertNull(state.newFolder)
        assertEquals("/work/blog", state.target)
    }

    @Test
    fun oldPluginRevocationAndFingerprintBlockThePage() {
        for ((exception, expected) in listOf(
            ApiException.Http(404, ErrorCode.NOT_FOUND, null) to ProjectError.UPGRADE,
            ApiException.Http(401, ErrorCode.TOKEN_INVALID, null) to ProjectError.NEEDS_PAIRING,
            ApiException.FingerprintMismatch(IOException()) to ProjectError.FINGERPRINT,
        )) {
            backend.failing[null] = exception
            flow.open()
            assertEquals(expected, state.error)
            assertTrue(state.error!!.blocksPage)
            assertFalse(state.canAdd)
            assertFalse(state.canStartNewFolder)
            flow.add()
            flow.startNewFolder()
            flow.create()
            assertTrue(backend.registered.isEmpty())
            assertTrue(backend.created.isEmpty())
            flow.dismiss()
        }
    }

    @Test
    fun revokedWhileAddingBlocksThePageInsteadOfOfferingRetry() {
        flow.open()
        backend.registerError = ApiException.Http(401, ErrorCode.TOKEN_INVALID, null)
        flow.add()
        assertEquals(ProjectError.NEEDS_PAIRING, state.error)
        assertFalse(state.canAdd)
        flow.add()
        assertEquals(1, backend.registered.size)
    }

    @Test
    fun offlinePageReloadsTheSameFolderOnRetry() {
        backend.failing[null] = OfflineException()
        flow.open()
        assertEquals(ProjectError.OFFLINE, state.error)
        backend.failing.clear()
        flow.retry()
        assertNull(state.error)
        assertEquals("/work", state.listing?.path)
    }

    @Test
    fun closingWhileLoadingCancelsTheReadAndDoesNotReopen() {
        backend.listGate = CompletableDeferred()
        flow.open()
        flow.dismiss()
        backend.listGate!!.complete(Unit)
        assertNull(flow.state.value)
    }

    @Test
    fun walkingToAnotherFolderClearsNotesAndTheEditor() {
        backend.registerError = ApiException.Http(503, ErrorCode.DSH_UNAVAILABLE, null)
        flow.open()
        flow.startNewFolder()
        flow.name("app")
        flow.create()
        assertTrue(state.note is ProjectNote.NotAdded)
        flow.browse("/work/other")
        assertNull(state.note)
        assertEquals("/work/other", state.target)
        assertTrue(state.canStartNewFolder)
    }

    private class FakeProjects : ProjectBackend {
        val reads = mutableListOf<String?>()
        val created = mutableListOf<String>()
        val registered = mutableListOf<String>()
        val entries = mutableMapOf<String, List<DirectoryEntry>>()
        val failing = mutableMapOf<String?, Exception>()
        var createError: ApiException? = null

        /** 创建出错时文件夹是否其实已经建好（回执丢失）。 */
        var createLands = true
        var createOffline = false
        var registerError: ApiException? = null
        var gate: CompletableDeferred<Unit>? = null
        var listGate: CompletableDeferred<Unit>? = null

        override suspend fun directories(path: String?): DirectoryListing {
            reads += path
            listGate?.await()
            failing[path]?.let { throw it }
            val shown = path ?: "/work"
            return DirectoryListing(shown, "/work", parentPath(shown), entries[shown].orEmpty(), false)
        }

        override suspend fun createDirectory(
            path: String,
            name: String,
        ): String {
            if (createOffline) throw OfflineException()
            created += name
            gate?.await()
            if (createLands) entries[path] = entries[path].orEmpty() + DirectoryEntry(name, "$path/$name", false)
            createError?.let { throw it }
            return "$path/$name"
        }

        override suspend fun registerWorkspace(path: String): WorkspaceRegistration {
            registered += path
            registerError?.let { throw it }
            return WorkspaceRegistration(Workspace("w1", "项目", path), false)
        }
    }
}
