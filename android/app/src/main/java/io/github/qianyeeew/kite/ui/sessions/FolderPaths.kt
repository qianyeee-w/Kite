package io.github.qianyeeew.kite.ui.sessions

import io.github.qianyeeew.kite.data.api.DirectoryListing

/*
 * 「用已有的文件夹」「新建项目」两页用到的路径写法（设计规格第 11、12 条）。路径是电脑上的：
 * Windows 的路径（`E:\code`，也可能写成 `E:/code`）不分大小写，其他的分大小写。
 */

/** 路径栏的一段：显示的字和点了去的路径。最后一段是当前文件夹。 */
data class Crumb(
    val label: String,
    val path: String,
)

/** 新文件夹的名字有什么问题（在输入框下面用朱红字说明，按钮不可点）。 */
enum class NameProblem { INVALID, EXISTS }

private val WINDOWS_ROOT = Regex("^[A-Za-z]:[\\\\/]")
private val CONTROL = Regex("[\\u0000-\\u001f\\u007f-\\u009f]")
private val FORBIDDEN = Regex("[\\\\/<>:\"|?*]")
private val RESERVED = Regex("^(?:con|prn|aux|nul|conin\\$|conout\\$|clock\\$|com[1-9¹²³]|lpt[1-9¹²³])(?:\\.|$)", RegexOption.IGNORE_CASE)
private const val NAME_LIMIT = 128

private fun isWindows(path: String) = WINDOWS_ROOT.containsMatchIn(path)

/** 这个路径用的分隔符：有反斜杠就是反斜杠。 */
private fun separatorOf(path: String): Char = if ('\\' in path) '\\' else '/'

/** 去掉末尾的分隔符；根（`/`、`E:\`）照旧。 */
private fun trimmed(path: String): String {
    val end = path.trimEnd('/', '\\')
    return when {
        end.isEmpty() -> path.take(1)
        isWindows(path) && end.length == 2 -> path.take(3)
        else -> end
    }
}

/** 两个路径是不是同一个文件夹（只比较写法，不解析链接）。 */
fun samePath(
    a: String,
    b: String,
): Boolean {
    val windows = isWindows(a) || isWindows(b)
    val left = trimmed(a)
    val right = trimmed(b)
    return if (windows) left.replace('\\', '/').equals(right.replace('\\', '/'), ignoreCase = true) else left == right
}

/** [path] 在 [parent] 里面（不含它自己）时，返回 [path] 去掉 [parent] 后剩下的部分（以分隔符开头）。 */
private fun below(
    path: String,
    parent: String,
): String? {
    val base = trimmed(parent).trimEnd('/', '\\')
    if (base.isEmpty() || path.length <= base.length) return null
    val head = path.substring(0, base.length)
    val same = if (isWindows(path)) head.replace('\\', '/').equals(base.replace('\\', '/'), ignoreCase = true) else head == base
    val rest = path.substring(base.length)
    return rest.takeIf { same && (it.startsWith('/') || it.startsWith('\\')) && it.trimStart('/', '\\').isNotEmpty() }
}

/** 显示用的路径：在主目录里时写成 `~/code/kite`，否则原样。 */
fun shortPath(
    path: String,
    home: String,
): String =
    when {
        home.isNotEmpty() && samePath(path, home) -> "~"
        else -> below(path, home)?.let { "~$it" } ?: path
    }

/** 在 [parent] 里建一个叫 [name] 的子文件夹，它的完整路径。 */
fun childPath(
    parent: String,
    name: String,
): String {
    val separator = separatorOf(parent)
    return trimmed(parent).trimEnd('/', '\\') + separator + name
}

/** 路径的最后一级（根是它自己）。 */
fun folderName(path: String): String =
    trimmed(path)
        .trimEnd('/', '\\')
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .ifEmpty { trimmed(path) }

/**
 * 路径栏：在主目录里时从「~」开始，否则从根（`/` 或 `E:`）开始，后面每一级一段，点了去那一级。
 */
fun crumbs(listing: DirectoryListing): List<Crumb> {
    val path = listing.path
    val home = listing.home
    if (home.isNotEmpty() && samePath(path, home)) return listOf(Crumb("~", path))
    val separator = separatorOf(path)
    val underHome = home.isNotEmpty() && below(path, home) != null
    val first =
        when {
            underHome -> Crumb("~", home)
            isWindows(path) -> Crumb(path.substring(0, 2), path.substring(0, 2) + separator)
            else -> Crumb("/", "/")
        }
    val rest = if (underHome) checkNotNull(below(path, home)) else path.substring(first.path.length.coerceAtMost(path.length))
    var current = trimmed(first.path).trimEnd('/', '\\')
    return listOf(first) +
        rest.split('/', '\\').filter { it.isNotEmpty() }.map { part ->
            current = current + separator + part
            Crumb(part, current)
        }
}

/**
 * 新文件夹的名字有没有问题，和电脑端的规则一样（两种系统上都能用的一级名字）：不能有分隔符和 `<>:"|?*`、
 * 控制字符，不能以空格或点结尾，不能是 Windows 的保留名，最长 128 个字。这里已经有同名的文件夹时是重名
 * （Windows 上不分大小写）。还没写名字时没有问题，只是不能新建。
 */
fun nameProblem(
    name: String,
    listing: DirectoryListing?,
): NameProblem? {
    if (name.isEmpty()) return null
    val invalid =
        name.length > NAME_LIMIT ||
            name.isBlank() ||
            name == "." ||
            name == ".." ||
            CONTROL.containsMatchIn(name) ||
            FORBIDDEN.containsMatchIn(name) ||
            name.endsWith(' ') ||
            name.endsWith('.') ||
            RESERVED.containsMatchIn(name)
    if (invalid) return NameProblem.INVALID
    val windows = listing?.let { isWindows(it.path) } == true
    return NameProblem.EXISTS.takeIf { listing?.entries.orEmpty().any { it.name.equals(name, ignoreCase = windows) } }
}
