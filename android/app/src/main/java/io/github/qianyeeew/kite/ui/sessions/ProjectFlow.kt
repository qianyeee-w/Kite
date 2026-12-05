package io.github.qianyeeew.kite.ui.sessions

import io.github.qianyeeew.kite.data.api.ApiException
import io.github.qianyeeew.kite.data.api.DirectoryEntry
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

enum class ProjectError { OFFLINE, NEEDS_PAIRING, FINGERPRINT, UPGRADE, INVALID, UNAVAILABLE, EXISTS, FAILED }

/** 连接上的问题：整页换成一句话和一个按钮，两个操作按钮都不能点（设计规格 7.15「连不上时」）。 */
val ProjectError.blocksPage: Boolean
    get() =
        this == ProjectError.OFFLINE ||
            this == ProjectError.NEEDS_PAIRING ||
            this == ProjectError.FINGERPRINT ||
            this == ProjectError.UPGRADE

/** 新建文件夹的编辑区。[rejected] 是电脑拒绝这个名称的原因，改名后清掉。 */
data class NewFolder(
    val name: String = "",
    val rejected: ProjectError? = null,
)

/** 写入之后要用户决定下一步的情况（设计规格 7.15「出错时」）。走到别的文件夹后清掉。 */
sealed interface ProjectNote {
    /** 文件夹已经建好，但没加成项目：重试只添加 [path]，不再建。 */
    data class NotAdded(
        val path: String,
    ) : ProjectNote

    /**
     * 没收到创建的回复，不知道建没建好。不重发创建，只读地重读这个文件夹：
     * [checked] 之后 [found] 是列表里同名的那一项，由用户确认添加。
     */
    data class Unconfirmed(
        val name: String,
        val checked: Boolean = false,
        val found: DirectoryEntry? = null,
    ) : ProjectNote

    /** 添加已有的文件夹没成功。再点添加就是重试（重复登记返回已有项目）。 */
    data class AddFailed(
        val path: String,
        val error: ProjectError,
    ) : ProjectNote
}

data class ProjectState(
    /** 正在看的文件夹。新建和添加都只针对它，或者它下面列出来的一项。 */
    val listing: DirectoryListing? = null,
    val loading: Boolean = false,
    /** 最近一次读文件夹没成功的原因；添加时遇到的连接问题也放在这里。 */
    val error: ProjectError? = null,
    /** 走过的文件夹，系统返回手势一层层退回去。 */
    val history: List<String> = emptyList(),
    val newFolder: NewFolder? = null,
    val writing: Boolean = false,
    val note: ProjectNote? = null,
    /** 已经加成项目：页面回到首页，在新任务里选上它。 */
    val added: Workspace? = null,
) {
    /** 能新建或添加：文件夹读好了，没有在读、在写，也没有连接问题。 */
    val ready: Boolean
        get() = listing != null && !loading && !writing && error?.blocksPage != true && added == null

    /** 主按钮会添加的文件夹：重试时是建好的那个，没收到回复而列表里有同名的时是它，否则是当前文件夹。 */
    val target: String?
        get() =
            when (val n = note) {
                is ProjectNote.NotAdded -> n.path
                is ProjectNote.AddFailed -> n.path
                is ProjectNote.Unconfirmed -> n.found?.path ?: listing?.path
                null -> listing?.path
            }

    val canAdd: Boolean
        get() = ready && newFolder == null && target != null

    val canStartNewFolder: Boolean
        get() = ready && newFolder == null && note !is ProjectNote.NotAdded

    /** 编辑区里的名称哪里不对；空名称为 null。 */
    val nameProblem: NameProblem?
        get() {
            val folder = newFolder ?: return null
            val current = listing ?: return null
            return folderNameProblem(folder.name, current.entries, isWindowsPath(current.path))
        }

    val canCreate: Boolean
        get() =
            ready &&
                newFolder != null &&
                newFolder.name.isNotEmpty() &&
                nameProblem == null &&
                newFolder.rejected != ProjectError.EXISTS &&
                newFolder.rejected != ProjectError.INVALID
}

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
 * 添加项目（设计规格 7.15），由首页的 ViewModel 持有。读文件夹可以取消、可以重试；
 * 写入（建文件夹、登记）不因重复点击、返回或离开而重复执行，没收到回复时**不重发创建**。
 *
 * @param workspaces 电脑上已经登记的项目，用来决定第一次打开时的位置。
 */
class ProjectFlow(
    private val scope: CoroutineScope,
    private val backend: ProjectBackend,
    private val workspaces: () -> List<Workspace> = { emptyList() },
) {
    private val mutableState = MutableStateFlow<ProjectState?>(null)
    val state = mutableState.asStateFlow()
    private var readJob: Job? = null

    /** 一次读文件夹。[path] 为 null 是主目录；[push] 时成功后把原来的文件夹记进 [ProjectState.history]。 */
    private data class Read(
        val path: String?,
        val push: Boolean,
        /** 起点读不出来时改从主目录开始。 */
        val fallBackHome: Boolean = false,
        /** 后台刷新：失败了不提示，保留原来的列表。 */
        val quiet: Boolean = false,
    )

    private var lastRead: Read? = null

    /** 打开页面：从已有项目最常在的文件夹开始，没有时从主目录开始。正在写入时保持原样。 */
    fun open() {
        if (mutableState.value?.writing == true) return
        readJob?.cancel()
        mutableState.value = ProjectState()
        val start = projectFolders(workspaces()).firstOrNull()
        read(Read(start, push = false, fallBackHome = start != null))
    }

    /** 离开页面。正在写入时不能离开。 */
    fun dismiss() {
        if (mutableState.value?.writing == true) return
        readJob?.cancel()
        lastRead = null
        mutableState.value = null
    }

    /** 走进 [path]（列表里的一项、面包屑、常用或输入的路径）。 */
    fun browse(path: String) {
        val current = mutableState.value ?: return
        if (current.writing || current.added != null) return
        val here = current.listing
        if (here != null && samePath(here.path, path) && !current.loading && current.error == null) return
        read(Read(path, push = true))
    }

    /** 系统返回手势：先收起编辑区，再回到上一个文件夹。没有可退的返回 false，由页面离开。写入时吞掉手势。 */
    fun back(): Boolean {
        val current = mutableState.value ?: return false
        if (current.writing) return true
        if (current.newFolder != null) {
            mutableState.value = current.copy(newFolder = null)
            return true
        }
        val previous = current.history.lastOrNull() ?: return false
        mutableState.value = current.copy(history = current.history.dropLast(1))
        read(Read(previous, push = false))
        return true
    }

    /** 「重试」：再读一次上次没读成的位置。 */
    fun retry() {
        val current = mutableState.value ?: return
        if (current.writing || current.loading) return
        read(lastRead ?: Read(current.listing?.path, push = false))
    }

    fun startNewFolder() {
        val current = mutableState.value ?: return
        if (!current.canStartNewFolder) return
        mutableState.value = current.copy(newFolder = NewFolder(), note = null)
    }

    fun cancelNewFolder() {
        val current = mutableState.value ?: return
        if (current.writing) return
        mutableState.value = current.copy(newFolder = null)
    }

    fun name(value: String) {
        val current = mutableState.value ?: return
        if (current.writing || current.newFolder == null) return
        mutableState.value = current.copy(newFolder = NewFolder(value))
    }

    /** 「改为添加它」：重名时走进那个已有的文件夹。 */
    fun openExisting() {
        val current = mutableState.value ?: return
        val listing = current.listing ?: return
        val name = current.newFolder?.name ?: return
        entryNamed(listing.entries, name, isWindowsPath(listing.path))?.let { browse(it.path) }
    }

    /** 「建好并添加」：在当前文件夹里建一个，建好接着登记。 */
    fun create() {
        val current = mutableState.value ?: return
        if (!current.canCreate) return
        val listing = current.listing ?: return
        val folder = current.newFolder ?: return
        readJob?.cancel()
        mutableState.value = current.copy(writing = true, note = null)
        scope.launch {
            val path =
                try {
                    backend.createDirectory(listing.path, folder.name)
                } catch (e: ApiException) {
                    val error = projectError(e)
                    if (definitelyRejected(e)) {
                        mutableState.value =
                            if (error.blocksPage) {
                                current.copy(error = error)
                            } else {
                                current.copy(newFolder = folder.copy(rejected = error))
                            }
                    } else {
                        // 可能已经建好了：不重发，只读地重读这个文件夹，由用户确认
                        mutableState.value = current.copy(newFolder = null, note = ProjectNote.Unconfirmed(folder.name))
                        read(Read(listing.path, push = false))
                    }
                    return@launch
                } catch (_: OfflineException) {
                    // 请求没有发出去
                    mutableState.value = current.copy(newFolder = folder.copy(rejected = ProjectError.OFFLINE))
                    return@launch
                }
            register(current.copy(newFolder = null), path, created = true)
        }
    }

    /** 主按钮：添加 [ProjectState.target]。重试建好但没加成的文件夹时也走这里，只登记、不再建。 */
    fun add() {
        val current = mutableState.value ?: return
        if (!current.canAdd) return
        val path = current.target ?: return
        val created = current.note is ProjectNote.NotAdded
        // 只可能是刚建好后的后台刷新；写入期间不让它改状态
        readJob?.cancel()
        mutableState.value = current.copy(writing = true)
        scope.launch { register(current.copy(note = if (created) current.note else null), path, created) }
    }

    private suspend fun register(
        base: ProjectState,
        path: String,
        created: Boolean,
    ) {
        mutableState.value = base.copy(writing = true)
        val error =
            try {
                val result = backend.registerWorkspace(path)
                mutableState.value = base.copy(added = result.workspace)
                return
            } catch (e: ApiException) {
                projectError(e)
            } catch (_: OfflineException) {
                ProjectError.OFFLINE
            }
        val note = if (created) ProjectNote.NotAdded(path) else ProjectNote.AddFailed(path, error)
        val pageError = error.takeIf { it.blocksPage && it != ProjectError.OFFLINE }
        mutableState.value = base.copy(note = note, error = pageError ?: base.error)
        // 刚建好的文件夹要出现在列表里，好让用户看到它被高亮
        if (created && pageError == null) base.listing?.let { read(Read(it.path, push = false, quiet = true)) }
    }

    private fun read(request: Read) {
        val current = mutableState.value ?: return
        readJob?.cancel()
        if (!request.quiet) lastRead = request
        mutableState.value = current.copy(loading = !request.quiet, error = if (request.quiet) current.error else null)
        readJob =
            scope.launch {
                val error =
                    try {
                        arrived(request, backend.directories(request.path))
                        return@launch
                    } catch (e: ApiException) {
                        projectError(e)
                    } catch (_: OfflineException) {
                        ProjectError.OFFLINE
                    }
                val before = mutableState.value ?: return@launch
                when {
                    request.quiet -> Unit
                    request.fallBackHome && !error.blocksPage -> read(Read(null, push = false))
                    else -> mutableState.value = before.copy(loading = false, error = error)
                }
            }
    }

    private fun arrived(
        request: Read,
        listing: DirectoryListing,
    ) {
        val before = mutableState.value ?: return
        val previous = before.listing
        val moved = previous == null || !samePath(previous.path, listing.path)
        val history =
            if (request.push && moved && previous != null) (before.history + previous.path).takeLast(HISTORY_LIMIT) else before.history
        val note =
            when (val n = before.note) {
                null -> null
                is ProjectNote.Unconfirmed ->
                    if (moved) null else n.copy(checked = true, found = entryNamed(listing.entries, n.name, isWindowsPath(listing.path)))
                else -> if (moved) null else n
            }
        mutableState.value =
            before.copy(
                listing = listing,
                loading = false,
                error = if (request.quiet) before.error else null,
                history = history,
                note = note,
                newFolder = if (moved) null else before.newFolder,
            )
    }

    private companion object {
        const val HISTORY_LIMIT = 100
    }
}

/** 只有明确的拒绝才能断定没有建；网络中断、无法解析、服务端异常都可能已经建好。 */
private fun definitelyRejected(e: ApiException): Boolean =
    e is ApiException.FingerprintMismatch ||
        e is ApiException.Http &&
        e.code in
        setOf(
            ErrorCode.DIRECTORY_INVALID,
            ErrorCode.DIRECTORY_EXISTS,
            ErrorCode.DIRECTORY_UNAVAILABLE,
            ErrorCode.TOKEN_INVALID,
            ErrorCode.NOT_FOUND,
            ErrorCode.DSH_INCOMPATIBLE,
        )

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
