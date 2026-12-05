package io.github.qianyeeew.kite.ui.sessions

import io.github.qianyeeew.kite.data.api.DirectoryEntry
import io.github.qianyeeew.kite.data.api.Workspace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectPathsTest {
    @Test
    fun crumbsStartAtHomeInsideItAndAtTheRootOutside() {
        assertEquals(
            listOf(Crumb(null, "/home/me"), Crumb("code", "/home/me/code"), Crumb("kite", "/home/me/code/kite")),
            crumbsOf("/home/me/code/kite", "/home/me"),
        )
        assertEquals(listOf(Crumb(null, "/home/me")), crumbsOf("/home/me", "/home/me"))
        assertEquals(
            listOf(Crumb("/", "/"), Crumb("srv", "/srv"), Crumb("www", "/srv/www")),
            crumbsOf("/srv/www", "/home/me"),
        )
        // 名字只是前缀相同不算在主目录里面
        assertEquals("/", crumbsOf("/home/me2/x", "/home/me").first().label)
    }

    @Test
    fun windowsCrumbsKeepTheComputersSeparatorAndIgnoreCaseForHome() {
        assertEquals(
            listOf(Crumb(null, "C:\\Users\\Me"), Crumb("code", "C:\\Users\\me\\code")),
            crumbsOf("C:\\Users\\me\\code", "C:\\Users\\Me"),
        )
        assertEquals(
            listOf(Crumb("E:", "E:\\"), Crumb("项目", "E:\\项目"), Crumb("app", "E:\\项目\\app")),
            crumbsOf("E:\\项目\\app", "C:\\Users\\Me"),
        )
    }

    @Test
    fun parentsNamesAndKeys() {
        assertEquals("/home/me", parentPath("/home/me/code"))
        assertEquals("/", parentPath("/home"))
        assertNull(parentPath("/"))
        assertEquals("C:\\Users", parentPath("C:\\Users\\me"))
        assertEquals("C:\\", parentPath("C:\\Users"))
        assertNull(parentPath("C:\\"))
        assertEquals("code", folderName("/home/me/code"))
        assertEquals("/", folderName("/"))
        assertEquals("C:", folderName("C:\\"))
        assertTrue(samePath("C:\\Users\\Me", "c:/users/me/"))
        assertFalse(samePath("/home/Me", "/home/me"))
    }

    @Test
    fun startFolderAndQuickFoldersComeFromWhereProjectsLive() {
        val workspaces =
            listOf(
                Workspace("1", "a", "/home/me/work/a"),
                Workspace("2", "b", "/home/me/code/b"),
                Workspace("3", "c", "/home/me/code/c"),
                Workspace("4", "d", "/home/me/d"),
            )
        assertEquals(listOf("/home/me/code", "/home/me", "/home/me/work"), projectFolders(workspaces))
        assertEquals(listOf("/home/me", "/home/me/code", "/home/me/work"), quickFolders("/home/me", workspaces))
        assertEquals(listOf("/home/me", "/home/me/code"), quickFolders("/home/me", workspaces, more = 1))
        assertTrue(projectFolders(emptyList()).isEmpty())
    }

    @Test
    fun tildeMeansHome() {
        assertEquals("/home/me", expandHome("~", "/home/me"))
        assertEquals("/home/me/code", expandHome("~/code", "/home/me"))
        assertEquals("C:\\Users\\me\\code", expandHome("~\\code", "C:\\Users\\me"))
        assertEquals("/srv/~x", expandHome("/srv/~x", "/home/me"))
    }

    @Test
    fun acceptableNamesPass() {
        for (name in listOf("kite", "中文 项目", "a.b", ".config", "x".repeat(FOLDER_NAME_LIMIT), "COM0", "console")) {
            assertNull(name, folderNameProblem(name, emptyList(), windows = false))
        }
        assertNull(folderNameProblem("", emptyList(), windows = false))
    }

    @Test
    fun namesTheComputerWouldRejectAreCaughtWhileTyping() {
        val cases =
            mapOf(
                "x".repeat(FOLDER_NAME_LIMIT + 1) to NameProblem.TOO_LONG,
                "a/b" to NameProblem.CHARACTERS,
                "a\\b" to NameProblem.CHARACTERS,
                "a:b" to NameProblem.CHARACTERS,
                "a*b" to NameProblem.CHARACTERS,
                "a?b" to NameProblem.CHARACTERS,
                "a\"b" to NameProblem.CHARACTERS,
                "a<b>" to NameProblem.CHARACTERS,
                "a|b" to NameProblem.CHARACTERS,
                "a\u0000b" to NameProblem.CHARACTERS,
                "a\nb" to NameProblem.CHARACTERS,
                "a\u007fb" to NameProblem.CHARACTERS,
                "." to NameProblem.ENDING,
                ".." to NameProblem.ENDING,
                "   " to NameProblem.ENDING,
                "name " to NameProblem.ENDING,
                "name." to NameProblem.ENDING,
                "CON" to NameProblem.RESERVED,
                "nul.txt" to NameProblem.RESERVED,
                "com1" to NameProblem.RESERVED,
                "LPT²" to NameProblem.RESERVED,
                "conin$" to NameProblem.RESERVED,
            )
        for ((name, expected) in cases) {
            assertEquals(name, expected, folderNameProblem(name, emptyList(), windows = false))
        }
    }

    @Test
    fun duplicatesFollowTheComputersCaseRules() {
        val entries = listOf(DirectoryEntry("Blog", "/x/Blog", false))
        assertEquals(NameProblem.EXISTS, folderNameProblem("Blog", entries, windows = false))
        assertNull(folderNameProblem("blog", entries, windows = false))
        assertEquals(NameProblem.EXISTS, folderNameProblem("blog", entries, windows = true))
        assertEquals("Blog", entryNamed(entries, "BLOG", windows = true)?.name)
        assertNull(entryNamed(entries, "BLOG", windows = false))
    }
}
