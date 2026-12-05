package io.github.qianyeeew.kite.ui.sessions

import io.github.qianyeeew.kite.data.api.DirectoryEntry
import io.github.qianyeeew.kite.data.api.Workspace

/*
 * 添加项目（设计规格 7.15）用到的路径小工具。路径都由电脑生成（protocol.md「创建／导入项目」）：
 * Linux 绝对路径，或者 Windows 带盘符的完整路径（分隔符通常是 \）。App 只用它们显示、比较和拼出上几层，
 * 拼出来的路径仍然交给电脑检查。
 */

private val DRIVE = Regex("^[A-Za-z]:[\\\\/]")

internal fun isWindowsPath(path: String): Boolean = DRIVE.containsMatchIn(path)

private class SplitPath(
    val root: String,
    val segments: List<String>,
    val separator: Char,
) {
    fun upTo(count: Int): String = root + segments.take(count).joinToString(separator.toString())
}

private fun split(path: String): SplitPath =
    if (isWindowsPath(path)) {
        val separator = path[2]
        SplitPath(path.substring(0, 2) + separator, path.substring(3).split('\\', '/').filter(String::isNotEmpty), separator)
    } else {
        SplitPath("/", path.split('/').filter(String::isNotEmpty), '/')
    }

/** 比较两个路径用的键：统一分隔符，去掉末尾的分隔符；Windows 不区分大小写。 */
internal fun pathKey(path: String): String {
    val parts = split(path)
    val key = parts.root.replace('\\', '/') + parts.segments.joinToString("/")
    return if (isWindowsPath(path)) key.lowercase() else key
}

internal fun samePath(
    a: String,
    b: String,
): Boolean = pathKey(a) == pathKey(b)

/** 上一层；已经是根目录时为 null。 */
internal fun parentPath(path: String): String? {
    val parts = split(path)
    return if (parts.segments.isEmpty()) null else parts.upTo(parts.segments.size - 1)
}

/** 输入的路径里 `~` 开头的按主目录算（`~`、`~/code`、`~\\code`），其余原样交给电脑检查。 */
internal fun expandHome(
    path: String,
    home: String,
): String =
    when {
        path == "~" -> home
        path.startsWith("~/") || path.startsWith("~\\") -> home.trimEnd('/', '\\') + path.substring(1)
        else -> path
    }

/** 文件夹显示的名字：最后一段；根目录是 `/` 或 `C:`。 */
internal fun folderName(path: String): String {
    val parts = split(path)
    return parts.segments.lastOrNull() ?: parts.root.trimEnd('\\', '/').ifEmpty { "/" }
}

/** 面包屑的一段。[label] 为 null 时是主目录（界面上写「主目录」）。 */
data class Crumb(
    val label: String?,
    val path: String,
)

/** 在主目录里面时从「主目录」开始，否则从根目录开始；每一段都能点回那一层。 */
internal fun crumbsOf(
    path: String,
    home: String?,
): List<Crumb> {
    val target = split(path)
    if (home != null) {
        val base = split(home)
        val windows = isWindowsPath(path)
        val inside =
            isWindowsPath(home) == windows &&
                target.root.equals(base.root, ignoreCase = windows) &&
                target.segments.size >= base.segments.size &&
                base.segments.indices.all { target.segments[it].equals(base.segments[it], ignoreCase = windows) }
        if (inside) {
            val skip = base.segments.size
            return listOf(Crumb(null, home)) +
                target.segments.drop(skip).mapIndexed { i, segment -> Crumb(segment, target.upTo(skip + i + 1)) }
        }
    }
    return listOf(Crumb(folderName(target.root), target.root)) +
        target.segments.mapIndexed { i, segment -> Crumb(segment, target.upTo(i + 1)) }
}

/** 已有项目所在的文件夹，项目多的在前。第一个是第一次打开时的位置，前几个是「常用」。 */
internal fun projectFolders(workspaces: List<Workspace>): List<String> =
    workspaces
        .mapNotNull { parentPath(it.path) }
        .groupBy(::pathKey)
        .entries
        .sortedWith(compareByDescending<Map.Entry<String, List<String>>> { it.value.size }.thenBy { it.key })
        .map { it.value.first() }

/** 「常用」：主目录，再加最多 [more] 个已有项目最常在的文件夹。 */
internal fun quickFolders(
    home: String,
    workspaces: List<Workspace>,
    more: Int = 3,
): List<String> = listOf(home) + projectFolders(workspaces).filterNot { samePath(it, home) }.take(more)

/** 新文件夹的名称哪里不对（设计规格 7.15）。 */
enum class NameProblem { TOO_LONG, CHARACTERS, ENDING, RESERVED, EXISTS }

private val CONTROL = Regex("[\\u0000-\\u001f\\u007f-\\u009f]")
private val FORBIDDEN = Regex("[\\\\/<>:\"|?*]")
private val RESERVED_NAME =
    Regex("^(?:con|prn|aux|nul|conin\\$|conout\\$|clock\\$|com[1-9¹²³]|lpt[1-9¹²³])(?:\\.|$)", RegexOption.IGNORE_CASE)

/** 最长 128 个字符（和电脑端一样按 UTF-16 计）。 */
const val FOLDER_NAME_LIMIT = 128

/**
 * 和电脑端 `validateDirectoryName` 相同的规则，再加上和 [existing] 重名（Windows 不分大小写）。
 * 空名称不算问题，由调用方让按钮不能点。电脑端仍然会再检查一次。
 */
internal fun folderNameProblem(
    name: String,
    existing: List<DirectoryEntry>,
    windows: Boolean,
): NameProblem? =
    when {
        name.isEmpty() -> null
        name.length > FOLDER_NAME_LIMIT -> NameProblem.TOO_LONG
        CONTROL.containsMatchIn(name) || FORBIDDEN.containsMatchIn(name) -> NameProblem.CHARACTERS
        name == "." || name == ".." || name.isBlank() || name.endsWith(' ') || name.endsWith('.') -> NameProblem.ENDING
        RESERVED_NAME.containsMatchIn(name) -> NameProblem.RESERVED
        entryNamed(existing, name, windows) != null -> NameProblem.EXISTS
        else -> null
    }

/** 列表里和 [name] 同名的那一项。 */
internal fun entryNamed(
    entries: List<DirectoryEntry>,
    name: String,
    windows: Boolean,
): DirectoryEntry? = entries.firstOrNull { it.name.equals(name, ignoreCase = windows) }
