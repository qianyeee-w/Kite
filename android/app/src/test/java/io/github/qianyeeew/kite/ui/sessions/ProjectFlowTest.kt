package io.github.qianyeeew.kite.ui.sessions

import io.github.qianyeeew.kite.data.api.ApiException
import io.github.qianyeeew.kite.data.api.DirectoryEntry
import io.github.qianyeeew.kite.data.api.DirectoryListing
import io.github.qianyeeew.kite.data.api.ErrorCode
import io.github.qianyeeew.kite.data.api.Workspace
import io.github.qianyeeew.kite.data.api.WorkspaceRegistration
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
    private val flow = ProjectFlow(scope, backend)

    @After
    fun close() = scope.cancel()

    @Test
    fun importRegistersChosenDirectoryWithoutMkdirAndWaitsForStartSession() {
        flow.open(ProjectMode.IMPORT)
        flow.browse("/work/existing")
        flow.submit()
        assertEquals(listOf("/work/existing"), backend.registered)
        assertEquals(0, backend.created.size)
        assertEquals(
            "w1",
            flow.state.value
                ?.workspace
                ?.workspaceId,
        )
        flow.submit()
        assertEquals(1, backend.registered.size)
    }

    @Test
    fun createThenRegistrationFailureRetriesOnlyRegistration() {
        backend.registerError = ApiException.Http(503, ErrorCode.DSH_UNAVAILABLE, null)
        flow.open(ProjectMode.CREATE)
        flow.name("中文项目")
        flow.submit()
        assertTrue(flow.state.value!!.directoryCreated)
        assertEquals("/work/中文项目", flow.state.value?.registrationPath)
        backend.registerError = null
        flow.submit()
        assertEquals(listOf("中文项目"), backend.created)
        assertEquals(listOf("/work/中文项目", "/work/中文项目"), backend.registered)
        assertEquals(
            "w1",
            flow.state.value
                ?.workspace
                ?.workspaceId,
        )
    }

    @Test
    fun lostCreationReceiptNeverAutomaticallyRepeatsMkdirOrRegisters() {
        backend.createError = ApiException.Network(IOException())
        flow.open(ProjectMode.CREATE)
        flow.name("app")
        flow.submit()
        assertTrue(flow.state.value!!.uncertainCreation)
        flow.submit()
        assertEquals(1, backend.created.size)
        assertEquals(0, backend.registered.size)
        flow.browse("/work")
        assertFalse(flow.state.value!!.uncertainCreation)
    }

    @Test
    fun duplicateClicksAndDismissWhileWritingDoNotDuplicateRequests() {
        backend.gate = CompletableDeferred()
        flow.open(ProjectMode.CREATE)
        flow.name("app")
        flow.submit()
        assertTrue(flow.state.value!!.writing)
        flow.submit()
        flow.dismiss()
        flow.browse("/elsewhere")
        assertTrue(flow.state.value!!.writing)
        backend.gate!!.complete(Unit)
        assertEquals(listOf("app"), backend.created)
        assertEquals(1, backend.registered.size)
    }

    @Test
    fun existingDirectoryIsNotSilentlyImportedAndNameCanBeCorrected() {
        backend.createError = ApiException.Http(409, ErrorCode.DIRECTORY_EXISTS, null)
        flow.open(ProjectMode.CREATE)
        flow.name("app")
        flow.submit()
        assertEquals(ProjectError.EXISTS, flow.state.value?.error)
        assertFalse(flow.state.value!!.uncertainCreation)
        assertEquals(0, backend.registered.size)
        flow.name("another")
        backend.createError = null
        flow.submit()
        assertEquals(listOf("/work/another"), backend.registered)
    }

    @Test
    fun oldPluginRevocationAndFingerprintErrorsAreExplicit() {
        for ((exception, expected) in listOf(
            ApiException.Http(404, ErrorCode.NOT_FOUND, null) to ProjectError.UPGRADE,
            ApiException.Http(401, ErrorCode.TOKEN_INVALID, null) to ProjectError.NEEDS_PAIRING,
            ApiException.FingerprintMismatch(IOException()) to ProjectError.FINGERPRINT,
        )) {
            backend.listError = exception
            flow.open(ProjectMode.IMPORT)
            assertEquals(expected, flow.state.value?.error)
            flow.submit()
            assertTrue(backend.registered.isEmpty())
            flow.dismiss()
        }
    }

    @Test
    fun closingWhileLoadingCancelsReadAndDoesNotReopenTheDialog() {
        backend.listGate = CompletableDeferred()
        flow.open(ProjectMode.IMPORT)
        flow.dismiss()
        backend.listGate!!.complete(Unit)
        assertNull(flow.state.value)
    }

    @Test
    fun failedNavigationCannotAccidentallyCreateInThePreviousDirectory() {
        flow.open(ProjectMode.CREATE)
        backend.listError = ApiException.Http(400, ErrorCode.DIRECTORY_INVALID, null)
        flow.browse("relative")
        flow.name("new-name")
        flow.submit()
        assertTrue(flow.state.value!!.listingFailed)
        assertEquals(ProjectError.INVALID, flow.state.value?.error)
        assertTrue(backend.created.isEmpty())
    }

    /** 「用已有的文件夹」里选中一个子文件夹就登记它；再点一次取消，用当前的文件夹。进到别的文件夹时选择清掉。 */
    @Test
    fun importUsesTheSelectedFolderAndSelectingAgainClearsIt() {
        flow.open(ProjectMode.IMPORT)
        flow.select("/work/notes-app")
        assertEquals("/work/notes-app", flow.state.value?.selected)
        flow.select("/work/notes-app")
        assertNull(flow.state.value?.selected)
        flow.select("/work/kite")
        flow.browse("/work/kite")
        assertNull("进到里面后选择清掉", flow.state.value?.selected)
        flow.browse("/work")
        flow.select("/work/notes-app")
        flow.submit()
        assertEquals(listOf("/work/notes-app"), backend.registered)
        // 新建项目那一页不能选
        val other = ProjectFlow(scope, backend)
        other.open(ProjectMode.CREATE)
        other.select("/work/notes-app")
        assertNull(other.state.value?.selected)
    }

    /** 「在这里新建」「换个位置」：在同一个文件夹，重新读一遍，写的名字留着。创建结果不确定时换到浏览就能刷新、自己选。 */
    @Test
    fun switchingPagesRereadsTheSameFolderAndKeepsTheName() {
        flow.open(ProjectMode.IMPORT)
        flow.browse("/work/code")
        flow.switchMode(ProjectMode.CREATE)
        assertEquals(ProjectMode.CREATE, flow.state.value?.mode)
        assertEquals(listOf<String?>(null, "/work/code", "/work/code"), backend.listed)
        flow.name("kite-docs")
        backend.createError = ApiException.Network(IOException("lost"))
        flow.submit()
        assertTrue(flow.state.value!!.uncertainCreation)
        flow.switchMode(ProjectMode.IMPORT)
        val state = flow.state.value!!
        assertEquals(ProjectMode.IMPORT, state.mode)
        assertFalse(state.uncertainCreation)
        assertEquals("kite-docs", state.name)
        assertEquals("/work/code", backend.listed.last())
        assertEquals(listOf("kite-docs"), backend.created)
    }

    /** 打开时停在上次用过的位置；那个文件夹已经没有了，就从主目录开始，不报错。 */
    @Test
    fun opensAtTheLastFolderAndFallsBackHomeWhenItIsGone() {
        var last: String? = "/work/code"
        val saved = mutableListOf<String>()
        val remembering = ProjectFlow(scope, backend, { last }, { saved += it })
        remembering.open(ProjectMode.IMPORT)
        assertEquals(
            "/work/code",
            remembering.state.value
                ?.listing
                ?.path,
        )
        remembering.select("/work/code/app")
        remembering.submit()
        assertEquals(listOf("/work/code"), saved)
        remembering.dismiss()

        last = "/work/gone"
        backend.missing += "/work/gone"
        remembering.open(ProjectMode.IMPORT)
        val state = remembering.state.value!!
        assertEquals("/work", state.listing?.path)
        assertFalse(state.listingFailed)
        assertNull(state.error)
        // 自己点进一个读不出来的文件夹：照常报错，可以再试一次
        remembering.browse("/work/gone")
        assertTrue(remembering.state.value!!.listingFailed)
        backend.missing.clear()
        remembering.retry()
        assertEquals(
            "/work/gone",
            remembering.state.value
                ?.listing
                ?.path,
        )
    }

    /** 名字不合法、重名时不发给电脑（按钮也不可点）。 */
    @Test
    fun invalidOrDuplicateNamesAreNeverSent() {
        backend.entries = listOf(DirectoryEntry("kite", "/work/kite", false))
        flow.open(ProjectMode.CREATE)
        flow.name("a/b")
        flow.submit()
        flow.name("kite")
        flow.submit()
        flow.name("   ")
        flow.submit()
        assertTrue(backend.created.isEmpty())
        flow.name("kite-docs")
        flow.submit()
        assertEquals(listOf("kite-docs"), backend.created)
    }

    private class FakeProjects : ProjectBackend {
        val created = mutableListOf<String>()
        val registered = mutableListOf<String>()
        val listed = mutableListOf<String?>()
        val missing = mutableSetOf<String>()
        var entries = emptyList<DirectoryEntry>()
        var listError: ApiException? = null
        var createError: ApiException? = null
        var registerError: ApiException? = null
        var gate: CompletableDeferred<Unit>? = null
        var listGate: CompletableDeferred<Unit>? = null

        override suspend fun directories(path: String?): DirectoryListing {
            listed += path
            listGate?.await()
            listError?.let { throw it }
            if (path in missing) throw ApiException.Http(422, ErrorCode.DIRECTORY_UNAVAILABLE, null)
            return DirectoryListing(path ?: "/work", "/work", "/", entries, false)
        }

        override suspend fun createDirectory(
            path: String,
            name: String,
        ): String {
            created += name
            gate?.await()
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
