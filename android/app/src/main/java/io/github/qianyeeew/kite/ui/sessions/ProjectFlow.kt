package io.github.qianyeeew.kite.ui.sessions

import io.github.qianyeeew.kite.data.api.ApiException
import io.github.qianyeeew.kite.data.api.DirectoryListing
import io.github.qianyeeew.kite.data.api.ErrorCode
import io.github.qianyeeew.kite.data.api.PluginApi
import io.github.qianyeeew.kite.data.api.Workspace
import io.github.qianyeeew.kite.data.api.WorkspaceRegistration
import io.github.qianyeeew.kite.data.api.isTokenInvalid
import io.github.qianyeeew.kite.data.live.OfflineException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException

enum class ProjectMode { CREATE, IMPORT }

enum class ProjectError { OFFLINE, NEEDS_PAIRING, FINGERPRINT, UPGRADE, INVALID, UNAVAILABLE, EXISTS, FAILED }

data class ProjectState(
    val mode: ProjectMode,
    val listing: DirectoryListing? = null,
    val name: String = "",
    val loading: Boolean = false,
    val listingFailed: Boolean = false,
    val writing: Boolean = false,
    val error: ProjectError? = null,
    /** 已知创建成功或准备导入的目录；重试只登记这个路径。 */
    val registrationPath: String? = null,
    val directoryCreated: Boolean = false,
    val uncertainCreation: Boolean = false,
    val workspace: Workspace? = null,
    /** 「用已有的文件夹」里选中的子文件夹；null 是用当前这个文件夹。 */
    val selected: String? = null,
)

interface ProjectBackend {
    suspend fun directories(path: String?): DirectoryListing

    suspend fun createDirectory(
        path: String,
        name: String,
    ): String

    suspend fun registerWorkspace(path: String): WorkspaceRegistration
}

class PluginProjectBackend(
    private val api: () -> PluginApi?,
) : ProjectBackend {
    private fun connected() = api() ?: throw OfflineException()

    override suspend fun directories(path: String?) = connected().directories(path)

    override suspend fun createDirectory(
        path: String,
        name: String,
    ) = connected().createDirectory(path, name)

    override suspend fun registerWorkspace(path: String) = connected().registerWorkspace(path)
}

/**
 * 「用已有的文件夹」和「新建项目」（设计规格第 11、12 条），由首页上那台电脑的部分持有。读操作可取消；写入不因重复点击或关闭而重复执行。
 * 打开时停在上次建好或用了项目的位置（[lastDirectory]，读不到时回到主目录）。
 */
class ProjectFlow(
    private val scope: CoroutineScope,
    private val backend: ProjectBackend,
    private val lastDirectory: () -> String? = { null },
    private val saveLastDirectory: suspend (String) -> Unit = {},
) {
    private val mutableState = MutableStateFlow<ProjectState?>(null)
    val state = mutableState.asStateFlow()
    private var readJob: Job? = null

    /** 最近一次要读的文件夹，读失败时「再试一次」用。 */
    private var requested: String? = null

    fun open(mode: ProjectMode) {
        if (mutableState.value != null) return
        mutableState.value = ProjectState(mode)
        browse(lastDirectory(), fallBackHome = true)
    }

    /**
     * 两页之间切换：「在这里新建」「换个位置」。都在当前文件夹，重新读一遍（创建结果不确定时，用户在浏览里刷新后自己选已有的文件夹）。
     */
    fun switchMode(mode: ProjectMode) {
        val current = mutableState.value ?: return
        if (current.writing || current.mode == mode) return
        mutableState.value = current.copy(mode = mode)
        browse(current.listing?.path ?: requested)
    }

    /** 点了文件夹的名字：选中它，再点一次取消。登记失败等待重试时不能换。 */
    fun select(path: String) {
        val current = mutableState.value ?: return
        if (current.writing || current.loading || current.registrationPath != null || current.mode != ProjectMode.IMPORT) return
        mutableState.value = current.copy(selected = if (current.selected == path) null else path)
    }

    /** 文件夹没读出来：再读一次。 */
    fun retry() = browse(requested)

    fun dismiss() {
        if (mutableState.value?.writing == true) return
        readJob?.cancel()
        mutableState.value = null
    }

    fun name(value: String) {
        val current = mutableState.value ?: return
        if (!current.writing) {
            mutableState.value =
                current.copy(
                    name = value,
                    error =
                        if (!current.listingFailed &&
                            current.error in setOf(ProjectError.INVALID, ProjectError.EXISTS)
                        ) {
                            null
                        } else {
                            current.error
                        },
                )
        }
    }

    fun browse(path: String?) = browse(path, fallBackHome = false)

    /** [fallBackHome]：上次的位置读不出来（例如已经删了）时改读主目录，不报错。 */
    private fun browse(
        path: String?,
        fallBackHome: Boolean,
    ) {
        val current = mutableState.value ?: return
        if (current.writing) return
        readJob?.cancel()
        requested = path
        val next =
            current.copy(
                loading = true,
                listingFailed = false,
                error = null,
                registrationPath = null,
                directoryCreated = false,
                uncertainCreation = false,
                selected = null,
            )
        mutableState.value = next
        readJob =
            scope.launch {
                val failure =
                    try {
                        mutableState.value = next.copy(listing = backend.directories(path), loading = false)
                        null
                    } catch (e: ApiException) {
                        projectError(e)
                    } catch (_: OfflineException) {
                        ProjectError.OFFLINE
                    }
                if (failure == null) return@launch
                if (fallBackHome && path != null && failure in setOf(ProjectError.UNAVAILABLE, ProjectError.INVALID)) {
                    browse(null, fallBackHome = false)
                } else {
                    mutableState.value = next.copy(loading = false, listingFailed = true, error = failure)
                }
            }
    }

    fun submit() {
        val current = mutableState.value ?: return
        val listing = current.listing ?: return
        if (current.loading || current.listingFailed || current.writing || current.workspace != null || current.uncertainCreation) return
        if (current.error != null && current.registrationPath == null) return
        val naming = current.mode == ProjectMode.CREATE && current.registrationPath == null
        if (naming && (current.name.isBlank() || nameProblem(current.name, listing) != null)) return
        mutableState.value = current.copy(writing = true, error = null)
        scope.launch {
            var path = current.registrationPath
            var created = current.directoryCreated
            var creating = false
            try {
                if (path == null) {
                    if (current.mode == ProjectMode.CREATE) {
                        creating = true
                        path = backend.createDirectory(listing.path, current.name)
                        creating = false
                        created = true
                    } else {
                        path = current.selected ?: listing.path
                    }
                }
                mutableState.value = current.copy(writing = true, registrationPath = path, directoryCreated = created)
                val result = backend.registerWorkspace(path)
                mutableState.value = current.copy(workspace = result.workspace, registrationPath = path, directoryCreated = created)
                // 下次从这里开始浏览。记不下来不影响这次
                try {
                    saveLastDirectory(listing.path)
                } catch (_: IOException) {
                }
            } catch (e: ApiException) {
                // 只有明确的拒绝才能判断没有创建；网络／无法解析／服务端异常均可能已落盘。
                val definitelyRejected =
                    e is ApiException.Http &&
                        e.code in
                        setOf(
                            ErrorCode.DIRECTORY_INVALID,
                            ErrorCode.DIRECTORY_EXISTS,
                            ErrorCode.DIRECTORY_UNAVAILABLE,
                            ErrorCode.TOKEN_INVALID,
                            ErrorCode.NOT_FOUND,
                            ErrorCode.DSH_INCOMPATIBLE,
                        ) ||
                        e is ApiException.FingerprintMismatch
                mutableState.value =
                    current.copy(
                        error = projectError(e),
                        registrationPath = path,
                        directoryCreated = created,
                        uncertainCreation = creating && !definitelyRejected,
                    )
            } catch (_: OfflineException) {
                mutableState.value = current.copy(error = ProjectError.OFFLINE, registrationPath = path, directoryCreated = created)
            }
        }
    }
}

private fun projectError(e: ApiException): ProjectError =
    when {
        e.isTokenInvalid -> ProjectError.NEEDS_PAIRING
        e is ApiException.FingerprintMismatch -> ProjectError.FINGERPRINT
        e is ApiException.Network -> ProjectError.OFFLINE
        e is ApiException.Http ->
            when (e.code) {
                ErrorCode.NOT_FOUND, ErrorCode.METHOD_NOT_ALLOWED -> ProjectError.UPGRADE
                ErrorCode.DIRECTORY_INVALID, ErrorCode.BAD_REQUEST -> ProjectError.INVALID
                ErrorCode.DIRECTORY_UNAVAILABLE -> ProjectError.UNAVAILABLE
                ErrorCode.DIRECTORY_EXISTS -> ProjectError.EXISTS
                else -> ProjectError.FAILED
            }
        else -> ProjectError.FAILED
    }
