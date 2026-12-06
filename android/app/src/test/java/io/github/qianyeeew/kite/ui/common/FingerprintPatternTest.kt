package io.github.qianyeeew.kite.ui.common

import io.github.qianyeeew.kite.data.net.Fingerprint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import kotlin.random.Random

/**
 * 指纹图案（protocol.md 2.3）：和电脑配对页共用 docs/vectors/fingerprint-pattern.json。
 * 两边任何一边的算法变了，都会有一边的测试失败。
 */
class FingerprintPatternTest {
    @Test
    fun matchesTheSharedVectors() {
        val vectors = vectors()
        assertTrue("测试向量至少 5 组", vectors.size >= 5)
        for ((fingerprint, cells) in vectors) {
            assertEquals(fingerprint, cells, encode(fingerprintPattern(Fingerprint.parse(fingerprint)!!)))
        }
    }

    @Test
    fun isMirroredLeftToRight() {
        val mirror = listOf(0, 1, 3, 2)
        val random = Random(7)
        repeat(200) {
            val rows = fingerprintPattern(fingerprintOf(random.nextBytes(32)))
            assertEquals(5, rows.size)
            for (row in rows) {
                assertEquals(5, row.size)
                for (c in 0..1) {
                    assertEquals(row[c].color, row[4 - c].color)
                    assertEquals(mirror[row[c].shape], row[4 - c].shape)
                }
            }
        }
    }

    @Test
    fun usesOnlyTheFirstEightBytes() {
        val base = encode(fingerprintPattern(fingerprintOf(ByteArray(32))))
        val tail = ByteArray(32).also { it.fill(-1, 8) }
        assertEquals(base, encode(fingerprintPattern(fingerprintOf(tail))))
        for (i in 0 until 8) {
            val changed = ByteArray(32).also { it[i] = 0x11 }
            assertNotEquals("字节 $i", base, encode(fingerprintPattern(fingerprintOf(changed))))
        }
    }

    @Test
    fun colorsAreFixed() {
        assertEquals(listOf(0xFF161B2E, 0xFFFFC83D, 0xFF2E5BFF, 0xFFCDD2DC), PatternColors.map { it.value.toLong() ushr 32 })
    }

    private fun encode(rows: List<List<PatternCell>>): List<String> =
        rows.map { row -> row.joinToString("") { (it.shape * 4 + it.color).toString(16) } }

    private fun fingerprintOf(bytes: ByteArray): Fingerprint =
        Fingerprint.parse(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes))!!

    /** 格式固定，用正则读取，避免为测试引入 JSON 库（和 plugin-certs 的 fingerprints.json 一样）。 */
    private fun vectors(): List<Pair<String, List<String>>> {
        val json =
            checkNotNull(javaClass.classLoader?.getResourceAsStream("fingerprint-pattern.json")) { "缺少测试向量" }
                .use { it.readBytes().decodeToString() }
        return Regex("\"fingerprint\"\\s*:\\s*\"([A-Za-z0-9_-]{43})\"\\s*,\\s*\"cells\"\\s*:\\s*\\[([^\\]]*)]")
            .findAll(json)
            .map { match ->
                match.groupValues[1] to Regex("\"([0-9a-f]{5})\"").findAll(match.groupValues[2]).map { it.groupValues[1] }.toList()
            }.toList()
    }
}
