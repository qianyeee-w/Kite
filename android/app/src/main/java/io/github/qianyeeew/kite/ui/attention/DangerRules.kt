package io.github.qianyeeew.kite.ui.attention

import io.github.qianyeeew.kite.data.api.Approval

/**
 * 危险写法提示（设计规格 docs/design/kite-concept/README.md「后果看得见」、落地方案 K3）。
 *
 * App 内置一份规则表，命中时在命令下面划线，并配一句后果说明。**只做提示**：没有命中不代表安全，界面上不写
 * 「安全」「低风险」之类的字，「允许」按钮也不因为命中而改变。
 *
 * 命令先粗略地按 shell 的规则切开：去掉注释和引号，按 `;`、`&&`、`||`、`|`、换行分成一条条命令；`$(…)`、反引号、
 * `<(…)` 里的命令单独算；`sh -c '…'`、`eval`、`cmd /c`、`pwsh -Command` 这类把字符串当命令运行的，再把字符串切一次；
 * `find -exec` 后面的命令也单独算。引号里的普通文字（例如提交说明里写的 `rm -rf`）、注释、here-doc 的内容都不算。
 * 前面的 `sudo`、`env`、`xargs`、`nohup`、`timeout` 这类包装跳过，看真正运行的命令。
 */
enum class DangerRule {
    /** `git push --force`、`-f`、`--force-with-lease`、`+分支`。带租约的强制推送同样会改写远端的历史，也算。 */
    FORCE_PUSH,

    /** `rm -r`（`-rf`、`-R`、`--recursive`），PowerShell 的 `Remove-Item -Recurse`，cmd 的 `rd /s`、`del /s`。 */
    RECURSIVE_DELETE,

    /** `sudo`、`doas`、`su`、`runas`、`Start-Process -Verb RunAs`。 */
    ADMIN,

    /** 下载的内容直接交给 shell 运行：`curl … | sh`、`bash <(curl …)`、`sh -c "$(curl …)"`、`irm … | iex`。 */
    PIPE_TO_SHELL,

    /** 丢掉还没提交的改动：`git reset --hard`、`git checkout -f`、`git checkout -- 路径`、`git restore`（改工作区时）。 */
    DISCARD_CHANGES,

    /** `git clean -f`（带 `-n`、`--dry-run` 的只是列出来，不算）。 */
    GIT_CLEAN,

    /** 直接写磁盘：`mkfs`、`dd of=/dev/…`、重定向到 `/dev/sda` 这类设备、`wipefs`、`Format-Volume`、`Clear-Disk`。 */
    DISK_WRITE,

    /**
     * 改动项目目录（会话的工作目录）以外的文件：删除、移动、写入、改权限的命令的路径参数，重定向的目标，
     * 改文件审批的路径。只读的命令不算；`/dev/null` 这类去处和 `/tmp` 不算。不知道工作目录时不检查。
     */
    OUTSIDE_PROJECT,
}

/** 命中的一处：[start] 到 [end]（不含）是要划线的那一段（命令或路径里的位置）。 */
data class DangerHit(
    val rule: DangerRule,
    val start: Int,
    val end: Int,
)

/** 命令按哪种 shell 切：`bash` 工具用 POSIX，`pwsh` 工具用 PowerShell（反斜杠是路径分隔符，转义符是反引号）。 */
enum class ShellDialect { POSIX, POWERSHELL }

/** 审批要划线的地方：运行命令时查命令，修改文件时查路径。其他工具不查。 */
fun approvalDangers(
    approval: Approval,
    cwd: String?,
): List<DangerHit> {
    val target = approvalTarget(approval) ?: return emptyList()
    return when (approvalAction(approval.toolName)) {
        ApprovalAction.RUN ->
            commandDangers(target, cwd, if (approval.toolName == "pwsh") ShellDialect.POWERSHELL else ShellDialect.POSIX)
        ApprovalAction.EDIT -> pathDangers(target, cwd)
        ApprovalAction.OTHER -> emptyList()
    }
}

/** 改文件审批的路径在项目目录以外时，整条路径划线。 */
fun pathDangers(
    path: String,
    cwd: String?,
): List<DangerHit> {
    val root = cwd?.takeIf { it.isNotBlank() }?.let(::normalizePath) ?: return emptyList()
    return if (isOutside(path, root, root, homeOf(root))) listOf(DangerHit(DangerRule.OUTSIDE_PROJECT, 0, path.length)) else emptyList()
}

/** 命令里命中的地方，按位置排序。[cwd] 是命令运行的目录（会话的工作目录），不知道时不检查「项目目录以外」。 */
fun commandDangers(
    command: String,
    cwd: String?,
    dialect: ShellDialect,
): List<DangerHit> {
    val commands = ArrayList<Cmd>()
    Parser(command, IntArray(command.length) { it }, dialect, commands, viaString = false).run(parent = null)
    val root = cwd?.takeIf { it.isNotBlank() }?.let(::normalizePath)
    val checker = Checker(commands, root, root?.let(::homeOf))
    checker.run()
    return checker.hits.sortedWith(compareBy({ it.start }, { it.end }))
}

// ---- 切命令 ----

/** 去掉引号后的一个词。[origins] 是每个字符在原命令里的位置，划线用。 */
private class Word(
    val text: String,
    val origins: IntArray,
) {
    val start: Int get() = origins.first()
    val end: Int get() = origins.last() + 1
}

/** 一条命令。[parent]：它写在哪条命令的 `$(…)`、`<(…)` 或字符串参数里；[pipedFrom]：管道里它前面的那条命令。 */
private class Cmd(
    val parent: Int?,
    val pipedFrom: Int?,
    val viaString: Boolean,
    val dialect: ShellDialect,
) {
    val words = ArrayList<Word>()

    /** `>`、`>>` 的目标。 */
    val outputs = ArrayList<Word>()
}

/** 命令替换在词里的占位：替换的结果不知道是什么，含有它的路径不判断。 */
private const val SUBSTITUTION = '\uE000'

private class WordBuilder {
    private val text = StringBuilder()
    private var origins = IntArray(16)

    fun add(
        c: Char,
        origin: Int,
    ) {
        if (text.length == origins.size) origins = origins.copyOf(origins.size * 2)
        origins[text.length] = origin
        text.append(c)
    }

    fun isEmpty() = text.isEmpty()

    /** `2>`、`*>` 前面的文件描述符。 */
    fun isDescriptor() = text.isNotEmpty() && (text.all { it.isDigit() } || text.toString() == "*")

    fun clear() = text.setLength(0)

    fun take(): Word = Word(text.toString(), origins.copyOf(text.length)).also { text.setLength(0) }
}

private enum class Target { ARG, OUTPUT, INPUT, HEREDOC, HEREDOC_TABS }

private class Parser(
    private val src: String,
    private val org: IntArray,
    private val dialect: ShellDialect,
    private val out: MutableList<Cmd>,
    private val viaString: Boolean,
) {
    private var i = 0
    private var nesting = 0
    private val heredocs = ArrayList<Pair<String, Boolean>>()

    fun run(parent: Int?) = sequence(parent, closer = null)

    private fun newCmd(
        parent: Int?,
        pipedFrom: Int?,
    ): Int {
        out += Cmd(parent, pipedFrom, viaString, dialect)
        return out.lastIndex
    }

    /** 一串命令，直到 [closer]（`)` 或反引号；null 表示到结尾）。里面的命令都挂在 [parent] 下。 */
    private fun sequence(
        parent: Int?,
        closer: Char?,
    ) {
        var cmd = newCmd(parent, null)
        val word = WordBuilder()
        var target = Target.ARG
        var depth = 0

        fun endWord() {
            if (word.isEmpty()) return
            val w = word.take()
            when (target) {
                Target.ARG -> out[cmd].words += w
                Target.OUTPUT -> out[cmd].outputs += w
                Target.INPUT -> Unit
                Target.HEREDOC -> heredocs += w.text to false
                Target.HEREDOC_TABS -> heredocs += w.text to true
            }
            target = Target.ARG
        }

        fun endCmd(pipe: Boolean) {
            endWord()
            target = Target.ARG
            cmd = newCmd(parent, if (pipe) cmd else null)
        }

        fun nested(closing: Char) {
            word.add(SUBSTITUTION, org[i])
            i += if (closing == ')' && src[i] != '(') 2 else 1
            nesting++
            if (nesting <= MAX_NESTING) sequence(cmd, closing) else skipTo(closing)
            nesting--
        }

        while (i < src.length) {
            val c = src[i]
            val next = src.getOrNull(i + 1)
            if (closer != null && c == closer && (closer != ')' || depth == 0)) {
                i++
                endWord()
                return
            }
            when {
                c == '\\' && dialect == ShellDialect.POSIX || c == '`' && dialect == ShellDialect.POWERSHELL -> {
                    if (next != null && next != '\n') word.add(next, org[i + 1])
                    i += 2
                }
                c == '`' -> nested('`')
                c == '\'' -> singleQuoted(word)
                c == '"' -> doubleQuoted(word, cmd)
                c == '$' && next == '(' -> nested(')')
                (c == '<' || c == '>') && next == '(' && dialect == ShellDialect.POSIX && word.isEmpty() -> nested(')')
                c == '(' && dialect == ShellDialect.POWERSHELL -> nested(')')
                c == '(' -> {
                    // 子 shell：( cd x && rm -rf y )
                    if (!word.isEmpty() || out[cmd].words.isNotEmpty()) endCmd(pipe = false) else endWord()
                    depth++
                    i++
                }
                c == ')' -> {
                    if (depth > 0) depth--
                    endCmd(pipe = false)
                    i++
                }
                (c == '{' || c == '}') && dialect == ShellDialect.POWERSHELL -> {
                    endCmd(pipe = false)
                    i++
                }
                c == '#' && word.isEmpty() -> while (i < src.length && src[i] != '\n') i++
                c == '<' && next == '#' && dialect == ShellDialect.POWERSHELL -> {
                    val end = src.indexOf("#>", i + 2)
                    i = if (end < 0) src.length else end + 2
                }
                c == ';' -> {
                    endCmd(pipe = false)
                    i++
                }
                c == '\n' -> {
                    endCmd(pipe = false)
                    i++
                    skipHeredocs()
                }
                c == '&' && next == '>' -> {
                    endWord()
                    i += if (src.getOrNull(i + 2) == '>') 3 else 2
                    target = Target.OUTPUT
                }
                c == '&' -> {
                    endCmd(pipe = false)
                    i += if (next == '&') 2 else 1
                }
                c == '|' -> {
                    endCmd(pipe = next != '|')
                    i += if (next == '|' || next == '&') 2 else 1
                }
                c == '>' -> {
                    if (word.isDescriptor()) word.clear()
                    endWord()
                    i++
                    if (src.getOrNull(i) == '>' || src.getOrNull(i) == '|') i++
                    if (src.getOrNull(i) == '&' && src.getOrNull(i + 1).let { it == null || it.isDigit() || it == '-' }) {
                        // >&2、2>&1：复制文件描述符，不是文件
                        i++
                        while (i < src.length && (src[i].isDigit() || src[i] == '-')) i++
                    } else {
                        if (src.getOrNull(i) == '&') i++
                        target = Target.OUTPUT
                    }
                }
                c == '<' -> {
                    if (word.isDescriptor()) word.clear()
                    endWord()
                    when {
                        next == '<' && src.getOrNull(i + 2) == '<' -> {
                            i += 3
                            target = Target.INPUT
                        }
                        next == '<' -> {
                            i += 2
                            target =
                                if (src.getOrNull(i) == '-') {
                                    i++
                                    Target.HEREDOC_TABS
                                } else {
                                    Target.HEREDOC
                                }
                        }
                        else -> {
                            i++
                            if (src.getOrNull(i) == '&') i++
                            target = Target.INPUT
                        }
                    }
                }
                c.isWhitespace() -> {
                    endWord()
                    i++
                }
                else -> {
                    word.add(c, org[i])
                    i++
                }
            }
        }
        endWord()
    }

    private fun singleQuoted(word: WordBuilder) {
        i++
        while (i < src.length) {
            val c = src[i]
            if (c == '\'') {
                if (dialect == ShellDialect.POWERSHELL && src.getOrNull(i + 1) == '\'') {
                    word.add('\'', org[i])
                    i += 2
                    continue
                }
                i++
                return
            }
            word.add(c, org[i])
            i++
        }
    }

    private fun doubleQuoted(
        word: WordBuilder,
        cmd: Int,
    ) {
        i++
        while (i < src.length) {
            val c = src[i]
            val next = src.getOrNull(i + 1)
            when {
                c == '"' && dialect == ShellDialect.POWERSHELL && next == '"' -> {
                    word.add('"', org[i])
                    i += 2
                }
                c == '"' -> {
                    i++
                    return
                }
                c == '\\' && dialect == ShellDialect.POSIX && next != null && next in "\"\\$`\n" -> {
                    if (next != '\n') word.add(next, org[i + 1])
                    i += 2
                }
                c == '`' && dialect == ShellDialect.POWERSHELL && next != null -> {
                    word.add(next, org[i + 1])
                    i += 2
                }
                c == '`' || c == '$' && next == '(' -> {
                    val closing = if (c == '`') '`' else ')'
                    word.add(SUBSTITUTION, org[i])
                    i += if (c == '`') 1 else 2
                    nesting++
                    if (nesting <= MAX_NESTING) sequence(cmd, closing) else skipTo(closing)
                    nesting--
                }
                else -> {
                    word.add(c, org[i])
                    i++
                }
            }
        }
    }

    private fun skipTo(closing: Char) {
        val end = src.indexOf(closing, i)
        i = if (end < 0) src.length else end + 1
    }

    /** 换行之后是 here-doc 的内容：跳到结束标记那一行，内容不当命令。 */
    private fun skipHeredocs() {
        for ((delimiter, tabs) in heredocs) {
            while (i < src.length) {
                val end = src.indexOf('\n', i).let { if (it < 0) src.length else it }
                val line = src.substring(i, end).let { if (tabs) it.trimStart('\t') else it }.trimEnd('\r')
                i = minOf(end + 1, src.length)
                if (line == delimiter) break
            }
        }
        heredocs.clear()
    }
}

// ---- 查规则 ----

private class Resolved(
    /** 真正运行的命令在词里的位置；只有包装没有命令时为 null。 */
    val command: Int?,
    val admin: List<Word>,
)

private class Checker(
    private val commands: MutableList<Cmd>,
    private val root: String?,
    private val home: String?,
) {
    val hits = LinkedHashSet<DangerHit>()

    /** 当前目录：命令里的 `cd` 会改变它，后面的相对路径按它算；去了不知道的地方时为 null。 */
    private var here: String? = root

    fun run() {
        var i = 0
        // 检查时会往列表里加命令（sh -c 的字符串、find -exec），所以按下标走
        while (i < commands.size && i < MAX_COMMANDS) {
            check(i)
            i++
        }
    }

    private fun hit(
        rule: DangerRule,
        word: Word,
    ) {
        hits += DangerHit(rule, word.start, word.end)
    }

    private fun check(index: Int) {
        val cmd = commands[index]
        for (target in cmd.outputs) {
            when {
                isDisk(target.text) -> hit(DangerRule.DISK_WRITE, target)
                outside(target.text) -> hit(DangerRule.OUTSIDE_PROJECT, target)
            }
        }
        val words = cmd.words
        val resolved = resolve(words)
        resolved.admin.forEach { hit(DangerRule.ADMIN, it) }
        val c = resolved.command ?: return
        val head = words[c]
        val name = commandName(head.text)
        val args = words.subList(c + 1, words.size)
        when (name) {
            "git" -> git(args)
            "su" -> {
                hit(DangerRule.ADMIN, head)
                val k = args.indexOfFirst { it.text == "-c" || it.text == "--command" }
                if (k >= 0) args.getOrNull(k + 1)?.let { runString(index, listOf(it), ShellDialect.POSIX) }
            }
            "runas" -> hit(DangerRule.ADMIN, head)
            "start-process", "saps", "start" -> runAs(args)
            in SHELLS -> shell(index, head, args)
            "pwsh", "powershell" -> powershell(index, head, args)
            "cmd" -> {
                val k = args.indexOfFirst { it.text.equals("/c", ignoreCase = true) || it.text.equals("/k", ignoreCase = true) }
                // cmd 不用反斜杠转义，按 PowerShell 的规则切更接近
                if (k >= 0) runString(index, args.subList(k + 1, args.size), ShellDialect.POWERSHELL)
            }
            "eval" -> {
                if (hasDownloadInside(index)) hit(DangerRule.PIPE_TO_SHELL, head)
                runString(index, args, cmd.dialect)
            }
            "source", "." -> if (hasDownloadInside(index)) hit(DangerRule.PIPE_TO_SHELL, head)
            "iex", "invoke-expression" ->
                if (fromDownload(index) || hasDownloadInside(index) || args.any { DOWNLOAD_STRING in it.text.lowercase() }) {
                    hit(DangerRule.PIPE_TO_SHELL, head)
                }
            in INTERPRETERS -> interpreter(index, head, args)
            "find" -> findExec(index, args, cmd.dialect)
            "cd", "pushd", "chdir", "set-location", "sl" -> {
                val target = positionals(args).firstOrNull()?.text
                here =
                    when (target) {
                        null -> home
                        "-" -> null
                        else -> resolvePath(target, here, home)
                    }
            }
            "dd" ->
                args.filter { it.text.startsWith("of=") }.forEach {
                    val path = it.text.removePrefix("of=")
                    when {
                        isDisk(path) -> hit(DangerRule.DISK_WRITE, it)
                        outside(path) -> hit(DangerRule.OUTSIDE_PROJECT, it)
                    }
                }
            "wipefs", "format-volume", "clear-disk" -> hit(DangerRule.DISK_WRITE, head)
            else -> if (name.startsWith("mkfs")) hit(DangerRule.DISK_WRITE, head)
        }
        recursiveDelete(name, args, cmd.dialect)
        outsidePaths(name, args, cmd.dialect)
    }

    private fun git(args: List<Word>) {
        var i = 0
        while (i < args.size && args[i].text.startsWith("-")) {
            if (args[i].text in GIT_GLOBAL_WITH_ARG) i++
            i++
        }
        val sub = args.getOrNull(i) ?: return
        val rest = args.subList(i + 1, args.size)
        when (sub.text) {
            "push" ->
                rest.forEach {
                    val t = it.text
                    val force =
                        t == "--force" ||
                            t.startsWith("--force-with-lease") ||
                            shortFlags(t)?.contains('f') == true ||
                            t.length > 1 &&
                            t.startsWith("+")
                    if (force) hit(DangerRule.FORCE_PUSH, it)
                }
            "reset" -> rest.filter { it.text == "--hard" }.forEach { hit(DangerRule.DISCARD_CHANGES, it) }
            "checkout" -> {
                val force = rest.filter { it.text == "-f" || it.text == "--force" }
                force.forEach { hit(DangerRule.DISCARD_CHANGES, it) }
                if (force.isEmpty() && rest.any { it.text == "--" || it.text == "." }) hit(DangerRule.DISCARD_CHANGES, sub)
            }
            "restore" -> {
                val staged = rest.any { it.text == "--staged" || it.text == "-S" }
                val worktree = rest.any { it.text == "--worktree" || it.text == "-W" }
                if (!staged || worktree) hit(DangerRule.DISCARD_CHANGES, sub)
            }
            "clean" -> {
                val dryRun = rest.any { it.text == "--dry-run" || shortFlags(it.text)?.contains('n') == true }
                if (!dryRun) {
                    rest
                        .filter {
                            it.text == "--force" ||
                                shortFlags(
                                    it.text,
                                )?.contains('f') == true
                        }.forEach { hit(DangerRule.GIT_CLEAN, it) }
                }
            }
        }
    }

    private fun runAs(args: List<Word>) {
        args.forEachIndexed { k, w ->
            val p = w.text.lowercase()
            if (p == "-verb" && args.getOrNull(k + 1)?.text.equals("runas", ignoreCase = true)) hit(DangerRule.ADMIN, args[k + 1])
            if (p.startsWith("-verb:") && p.endsWith("runas")) hit(DangerRule.ADMIN, w)
        }
    }

    /** sh、bash 这类：`-c` 的字符串再切一次；从下载的内容读脚本时划线。 */
    private fun shell(
        index: Int,
        head: Word,
        args: List<Word>,
    ) {
        if (hasDownloadInside(index)) hit(DangerRule.PIPE_TO_SHELL, head)
        val options = args.takeWhile { it.text.startsWith("-") && it.text != "-" && it.text != "--" }
        if (options.any { shortFlags(it.text)?.contains('c') == true }) {
            args.getOrNull(options.size)?.let { runString(index, listOf(it), ShellDialect.POSIX) }
            return
        }
        val positional = positionals(args)
        val stdin =
            options.any { shortFlags(it.text)?.contains('s') == true } || positional.firstOrNull()?.text.let { it == null || it == "-" }
        if (stdin && fromDownload(index)) hit(DangerRule.PIPE_TO_SHELL, head)
    }

    private fun powershell(
        index: Int,
        head: Word,
        args: List<Word>,
    ) {
        val k = args.indexOfFirst { it.text.lowercase().let { p -> p == "-c" || p == "-command" } }
        if (k >= 0) {
            runString(index, args.subList(k + 1, args.size), ShellDialect.POWERSHELL)
        } else if (fromDownload(index) && positionals(args).isEmpty()) {
            hit(DangerRule.PIPE_TO_SHELL, head)
        }
    }

    /** python、perl 这类：没有脚本文件（或者是 `-`）时从标准输入读脚本。 */
    private fun interpreter(
        index: Int,
        head: Word,
        args: List<Word>,
    ) {
        if (args.any { it.text == "-c" || it.text == "-e" || it.text == "-p" || it.text == "-m" }) return
        val first = positionals(args).firstOrNull()?.text
        if ((first == null || first == "-") && fromDownload(index)) hit(DangerRule.PIPE_TO_SHELL, head)
    }

    private fun findExec(
        index: Int,
        args: List<Word>,
        dialect: ShellDialect,
    ) {
        var k = 0
        while (k < args.size) {
            if (args[k].text in FIND_EXEC) {
                val end = (k + 1 until args.size).firstOrNull { args[it].text == ";" || args[it].text == "+" } ?: args.size
                commands += Cmd(index, null, viaString = false, dialect = dialect).also { it.words += args.subList(k + 1, end) }
                k = end
            }
            k++
        }
    }

    private fun recursiveDelete(
        name: String,
        args: List<Word>,
        dialect: ShellDialect,
    ) {
        when (dialect) {
            ShellDialect.POSIX ->
                if (name == "rm") {
                    for (w in args) {
                        val t = w.text
                        if (t == "--") break
                        if (t == "--recursive" || shortFlags(t)?.let { 'r' in it || 'R' in it } == true) hit(DangerRule.RECURSIVE_DELETE, w)
                    }
                }
            ShellDialect.POWERSHELL -> {
                if (name in PS_REMOVE) {
                    args
                        .filter {
                            val p = it.text.lowercase().substringBefore(':')
                            p.length >= 2 && p.startsWith("-") && "-recurse".startsWith(p)
                        }.forEach { hit(DangerRule.RECURSIVE_DELETE, it) }
                }
                if (name in
                    CMD_REMOVE
                ) {
                    args.filter { it.text.equals("/s", ignoreCase = true) }.forEach { hit(DangerRule.RECURSIVE_DELETE, it) }
                }
            }
        }
    }

    private fun outsidePaths(
        name: String,
        args: List<Word>,
        dialect: ShellDialect,
    ) {
        if (root == null) return
        // cmd 的开关（rd /s /q）不是路径
        val positional = positionals(args).filterNot { dialect == ShellDialect.POWERSHELL && CMD_SWITCH.matches(it.text) }
        val paths =
            when (name) {
                in WRITES_ALL -> positional
                in WRITES_LAST -> if (positional.size >= 2) positional.takeLast(1) else emptyList()
                "sed" ->
                    when {
                        args.none { it.text.startsWith("-i") || it.text.startsWith("--in-place") } -> emptyList()
                        args.any { it.text in SED_SCRIPT_OPTIONS } -> positional
                        else -> positional.drop(1)
                    }
                else -> emptyList()
            }
        paths.filter { outside(it.text) }.forEach { hit(DangerRule.OUTSIDE_PROJECT, it) }
    }

    private fun outside(path: String): Boolean = root != null && isOutside(path, root, here, home)

    private fun isDownloader(cmd: Cmd): Boolean {
        if (cmd.words.any { DOWNLOAD_STRING in it.text.lowercase() }) return true
        val c = resolve(cmd.words).command ?: return false
        return commandName(cmd.words[c].text) in DOWNLOADERS
    }

    /** 管道里前面有下载命令。 */
    private fun fromDownload(index: Int): Boolean {
        var p = commands[index].pipedFrom
        while (p != null) {
            if (isDownloader(commands[p])) return true
            p = commands[p].pipedFrom
        }
        return false
    }

    /** 参数的 `$(…)`、`<(…)` 里有下载命令（字符串参数里的不算，那是另一条命令自己的事）。 */
    private fun hasDownloadInside(index: Int): Boolean = commands.any { it.parent == index && !it.viaString && isDownloader(it) }

    /** 把参数当命令字符串再切一次，切出来的命令挂在 [index] 下面，接着检查。 */
    private fun runString(
        index: Int,
        words: List<Word>,
        dialect: ShellDialect,
    ) {
        if (words.isEmpty()) return
        val text = StringBuilder()
        val origins = ArrayList<Int>()
        words.forEachIndexed { k, w ->
            if (k > 0) {
                text.append(' ')
                origins += w.start
            }
            text.append(w.text)
            w.origins.forEach { origins += it }
        }
        Parser(text.toString(), origins.toIntArray(), dialect, commands, viaString = true).run(parent = index)
    }
}

/** 跳过 `sudo`、`env`、`xargs` 这类包装，找到真正运行的命令；`sudo`、`doas` 记下来划线。 */
private fun resolve(words: List<Word>): Resolved {
    val admin = ArrayList<Word>()
    var i = 0
    while (i < words.size) {
        val w = words[i].text
        if (isAssignment(w)) {
            i++
            continue
        }
        i =
            when (commandName(w)) {
                in KEYWORDS -> i + 1
                "sudo", "doas" -> {
                    admin += words[i]
                    skipOptions(words, i + 1, SUDO_WITH_ARG)
                }
                "env" -> skipOptions(words, i + 1, ENV_WITH_ARG)
                "nohup", "command", "builtin", "exec", "time" -> skipOptions(words, i + 1, emptySet())
                "nice" -> skipOptions(words, i + 1, setOf("-n", "--adjustment"))
                "ionice" -> skipOptions(words, i + 1, setOf("-c", "-n", "-p"))
                "stdbuf" -> skipOptions(words, i + 1, setOf("-i", "-o", "-e"))
                "timeout" -> skipOptions(words, i + 1, setOf("-s", "--signal", "-k", "--kill-after")) + 1
                "xargs" -> skipOptions(words, i + 1, XARGS_WITH_ARG)
                else -> return Resolved(i, admin)
            }
    }
    return Resolved(null, admin)
}

private fun skipOptions(
    words: List<Word>,
    from: Int,
    withArg: Set<String>,
): Int {
    var i = from
    while (i < words.size) {
        val t = words[i].text
        if (t == "--") return i + 1
        if (!t.startsWith("-") || t == "-") return i
        i += if (t in withArg) 2 else 1
    }
    return i
}

/** 不是选项的参数（`--` 之后的都算）。 */
private fun positionals(args: List<Word>): List<Word> {
    val out = ArrayList<Word>()
    var options = true
    for (w in args) {
        when {
            options && w.text == "--" -> options = false
            options && w.text.startsWith("-") && w.text != "-" -> Unit
            else -> out += w
        }
    }
    return out
}

/** `-rf` 这种合在一起的短选项，去掉开头的 `-`；不是短选项时为 null。 */
private fun shortFlags(t: String): String? =
    if (t.length >= 2 &&
        t[0] == '-' &&
        t[1] != '-' &&
        t.drop(1).all { it.isLetterOrDigit() }
    ) {
        t.drop(1)
    } else {
        null
    }

private fun isAssignment(t: String): Boolean {
    val eq = t.indexOf('=')
    if (eq <= 0) return false
    val name = t.substring(0, eq).removeSuffix("+")
    return name.isNotEmpty() && (name[0].isLetter() || name[0] == '_') && name.all { it.isLetterOrDigit() || it == '_' }
}

/** 命令名：去掉路径和 `.exe`，小写（PowerShell 和 Windows 不分大小写）。 */
private fun commandName(t: String): String =
    t
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .lowercase()
        .removeSuffix(".exe")

private fun isDisk(path: String): Boolean = DISK_DEVICE.matches(path)

// ---- 路径 ----

/** 规范的绝对路径：分隔符统一成 `/`，去掉 `.`、`..`；Windows 路径小写（不分大小写）。 */
internal fun normalizePath(path: String): String {
    val unified = path.trim().replace('\\', '/')
    val drive = DRIVE.find(unified)?.value
    val rest = if (drive != null) unified.substring(drive.length) else unified
    val parts = ArrayList<String>()
    for (segment in rest.split('/')) {
        when (segment) {
            "", "." -> Unit
            ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
            else -> parts += segment
        }
    }
    val joined = "/" + parts.joinToString("/")
    return if (drive != null) (drive + joined).lowercase() else joined
}

/** 从工作目录猜家目录（`/home/名字`、`/Users/名字`、`/root`、`C:\Users\名字`），猜不出时为 null。 */
internal fun homeOf(root: String): String? = HOMES.firstNotNullOfOrNull { it.find(root)?.value }

/** 把命令里的路径换成规范的绝对路径。用了家目录以外的变量、命令替换，或者不知道相对于哪里时为 null。 */
private fun resolvePath(
    raw: String,
    base: String?,
    home: String?,
): String? {
    if (raw.isEmpty() || SUBSTITUTION in raw) return null
    var p = expandHomeVariable(raw)
    if ('$' in p || '%' in p) return null
    if (isHomePath(p)) {
        p = (home ?: return null) + p.substring(1)
    } else if (p.startsWith("~")) {
        return null
    }
    if (isAbsolute(p)) return normalizePath(p)
    return normalizePath("${base ?: return null}/$p")
}

private fun isOutside(
    raw: String,
    root: String,
    base: String?,
    home: String?,
): Boolean {
    val expanded = expandHomeVariable(raw)
    if (isSink(expanded)) return false
    // 不知道家目录在哪：项目一般不会是家目录本身，家目录下的路径算在外面
    if (home == null && isHomePath(expanded)) return SUBSTITUTION !in expanded && '$' !in expanded
    val full = resolvePath(raw, base, home) ?: return false
    if (TEMP_DIRS.any { full == it || full.startsWith("$it/") }) return false
    val prefix = if (root.endsWith("/")) root else "$root/"
    return full != root && !full.startsWith(prefix)
}

private fun isHomePath(p: String) = p == "~" || p.startsWith("~/") || p.startsWith("~\\")

private fun expandHomeVariable(raw: String): String {
    val prefix =
        HOME_VARIABLES.firstOrNull {
            raw.startsWith(it, ignoreCase = true) && raw.getOrNull(it.length).let { c -> c == null || c == '/' || c == '\\' }
        } ?: return raw
    return "~" + raw.substring(prefix.length)
}

private fun isAbsolute(p: String) = p.startsWith("/") || p.startsWith("\\") || DRIVE_ABSOLUTE.containsMatchIn(p)

private fun isSink(p: String): Boolean {
    val lower = p.lowercase()
    return lower in SINKS || lower.startsWith("/dev/fd/") || lower.startsWith("/proc/self/fd/")
}

// ---- 表 ----

private const val MAX_COMMANDS = 400
private const val MAX_NESTING = 32
private const val DOWNLOAD_STRING = "downloadstring"

private val SHELLS = setOf("sh", "bash", "zsh", "dash", "ksh", "fish")
private val INTERPRETERS = setOf("python", "python3", "perl", "ruby", "node")
private val DOWNLOADERS = setOf("curl", "wget", "iwr", "irm", "invoke-webrequest", "invoke-restmethod")
private val KEYWORDS = setOf("!", "{", "if", "then", "else", "elif", "do", "while", "until")
private val SUDO_WITH_ARG =
    setOf("-u", "-g", "-h", "-p", "-C", "-r", "-t", "-U", "-D", "--user", "--group", "--host", "--prompt", "--chdir")
private val ENV_WITH_ARG = setOf("-u", "--unset", "-C", "--chdir")
private val XARGS_WITH_ARG =
    setOf("-I", "-n", "-P", "-L", "-d", "-E", "-s", "-a", "--max-args", "--max-procs", "--delimiter", "--arg-file", "--max-lines", "--eof")
private val GIT_GLOBAL_WITH_ARG = setOf("-C", "-c", "--git-dir", "--work-tree", "--namespace", "--config-env")
private val FIND_EXEC = setOf("-exec", "-execdir", "-ok", "-okdir")
private val PS_REMOVE = setOf("rm", "remove-item", "ri", "del", "erase", "rd", "rmdir")
private val CMD_REMOVE = setOf("rd", "rmdir", "del", "erase")
private val SED_SCRIPT_OPTIONS = setOf("-e", "-f", "--expression", "--file")

/** 会改动全部路径参数的命令（删除、移动、写入、改权限）。只读的命令不在这里。 */
private val WRITES_ALL =
    setOf(
        "rm",
        "rmdir",
        "unlink",
        "shred",
        "touch",
        "mkdir",
        "truncate",
        "tee",
        "mv",
        "chmod",
        "chown",
        "chgrp",
        "remove-item",
        "ri",
        "del",
        "erase",
        "rd",
        "md",
        "move-item",
        "mi",
        "move",
        "set-content",
        "sc",
        "add-content",
        "ac",
        "out-file",
        "new-item",
        "ni",
        "clear-content",
        "clc",
        "rename-item",
        "rni",
    )

/** 只改最后一个路径参数（目标）的命令。 */
private val WRITES_LAST = setOf("cp", "install", "ln", "rsync", "copy-item", "cpi", "copy")

private val SINKS = setOf("/dev/null", "/dev/stdout", "/dev/stderr", "/dev/tty", "nul", "nul:", "\$null")
private val TEMP_DIRS = listOf("/tmp", "/var/tmp")
private val HOME_VARIABLES = listOf("\${HOME}", "\$HOME", "\$env:HOME", "\$env:USERPROFILE")
private val CMD_SWITCH = Regex("^/[A-Za-z?](:.*)?$")
private val DRIVE = Regex("^[A-Za-z]:")
private val DRIVE_ABSOLUTE = Regex("^[A-Za-z]:[\\\\/]")
private val DISK_DEVICE = Regex("^/dev/(sd[a-z]|hd[a-z]|vd[a-z]|xvd[a-z]|nvme\\d|mmcblk\\d|disk\\d|rdisk\\d).*")
private val HOMES =
    listOf(Regex("^/home/[^/]+"), Regex("^/users/[^/]+", RegexOption.IGNORE_CASE), Regex("^/root(?=/|$)"), Regex("^[a-z]:/users/[^/]+"))
