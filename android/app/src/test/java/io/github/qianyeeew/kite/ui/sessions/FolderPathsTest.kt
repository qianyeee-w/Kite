package io.github.qianyeeew.kite.ui.sessions

import io.github.qianyeeew.kite.data.api.DirectoryEntry
import io.github.qianyeeew.kite.data.api.DirectoryListing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 「用已有的文件夹」「新建项目」的路径写法和名字检查（设计规格第 11、12 条）。 */
class FolderPathsTest {
    private fun listing(
        path: String,
        home: String,
        vararg names: String,
    ) = DirectoryListing(path, home, null, names.map { DirectoryEntry(it, "$path/$it", it.startsWith(".")) }, false)

    @Test
    fun crumbsStartAtHomeWhenInsideIt() {
        assertEquals(
            listOf(Crumb("~", "/home/me"), Crumb("code", "/home/me/code"), Crumb("kite", "/home/me/code/kite")),
            crumbs(listing("/home/me/code/kite", "/home/me")),
        )
        assertEquals(listOf(Crumb("~", "/home/me/")), crumbs(listing("/home/me/", "/home/me")))
        // 名字只是以主目录开头的文件夹不算在里面
        assertEquals(
            listOf(Crumb("/", "/"), Crumb("home", "/home"), Crumb("meme", "/home/meme")),
            crumbs(listing("/home/meme", "/home/me")),
        )
    }

    @Test
    fun crumbsOutsideHomeStartAtTheRoot() {
        assertEquals(listOf(Crumb("/", "/"), Crumb("srv", "/srv"), Crumb("data", "/srv/data")), crumbs(listing("/srv/data", "/home/me")))
        assertEquals(listOf(Crumb("/", "/")), crumbs(listing("/", "/home/me")))
        assertEquals(
            listOf(Crumb("E:", "E:\\"), Crumb("code", "E:\\code"), Crumb("kite", "E:\\code\\kite")),
            crumbs(listing("E:\\code\\kite", "C:\\Users\\me")),
        )
        assertEquals(listOf(Crumb("E:", "E:/"), Crumb("项目", "E:/项目")), crumbs(listing("E:/项目", "C:/Users/test")))
        // Windows 的主目录不分大小写
        assertEquals(
            listOf(Crumb("~", "C:\\Users\\Me"), Crumb("code", "C:\\Users\\Me\\code")),
            crumbs(listing("c:\\users\\me\\code", "C:\\Users\\Me")),
        )
    }

    @Test
    fun pathsInsideHomeAreShortened() {
        assertEquals("~/code/notes-app", shortPath("/home/me/code/notes-app", "/home/me"))
        assertEquals("~", shortPath("/home/me", "/home/me"))
        assertEquals("~\\code", shortPath("C:\\Users\\me\\code", "C:\\Users\\me"))
        assertEquals("/srv/data", shortPath("/srv/data", "/home/me"))
        assertEquals("/home/meme", shortPath("/home/meme", "/home/me"))
    }

    @Test
    fun childPathUsesTheComputersSeparator() {
        assertEquals("/home/me/code/kite-docs", childPath("/home/me/code", "kite-docs"))
        assertEquals("/kite-docs", childPath("/", "kite-docs"))
        assertEquals("E:\\code\\kite-docs", childPath("E:\\code\\", "kite-docs"))
        assertEquals("E:\\kite-docs", childPath("E:\\", "kite-docs"))
        assertEquals("E:/项目/新", childPath("E:/项目", "新"))
    }

    @Test
    fun samePathIgnoresTrailingSeparatorsAndWindowsCase() {
        assertTrue(samePath("/home/me/code/", "/home/me/code"))
        assertFalse(samePath("/home/me/Code", "/home/me/code"))
        assertTrue(samePath("E:\\Code\\Kite", "e:/code/kite/"))
        assertEquals("notes-app", folderName("/home/me/code/notes-app/"))
        assertEquals("kite", folderName("E:\\code\\kite"))
        assertEquals("/", folderName("/"))
    }

    @Test
    fun namesFollowTheComputersRules() {
        val here = listing("/home/me/code", "/home/me", "kite", ".git")
        assertNull("还没写", nameProblem("", here))
        assertNull(nameProblem("kite-docs", here))
        assertNull(nameProblem("中文 项目", here))
        listOf(
            "a/b",
            "a\\b",
            "a:b",
            "what?",
            "a*b",
            "a\"b",
            "<x>",
            "a|b",
            "trailing ",
            "trailing.",
            ".",
            "..",
            "   ",
            "con",
            "NUL.txt",
            "lpt1",
            "tab\there",
        ).forEach { assertEquals(it, NameProblem.INVALID, nameProblem(it, here)) }
        assertEquals(NameProblem.INVALID, nameProblem("x".repeat(129), here))
        assertNull(nameProblem("x".repeat(128), here))
        assertEquals(NameProblem.EXISTS, nameProblem("kite", here))
        assertEquals(NameProblem.EXISTS, nameProblem(".git", here))
        // Linux 上分大小写，Windows 上不分
        assertNull(nameProblem("Kite", here))
        assertEquals(NameProblem.EXISTS, nameProblem("Kite", listing("E:\\code", "C:\\Users\\me", "kite")))
    }
}
