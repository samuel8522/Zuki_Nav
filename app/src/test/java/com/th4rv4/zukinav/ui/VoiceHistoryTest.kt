package com.th4rv4.zukinav.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VoiceHistoryTest {
    private fun tempDir(): File =
        File(System.getProperty("java.io.tmpdir"), "vh-test-" + System.nanoTime()).apply { mkdirs() }

    @Test
    fun `clip names validate and parse timestamps`() {
        val name = VoiceHistory.clipFileName(1735224000000L, "ab12cd")
        assertEquals("ptt-1735224000000-ab12cd.webm", name)
        assertTrue(VoiceHistory.validName(name))
        assertEquals(1735224000000L, VoiceHistory.clipTs(name))
        assertFalse(VoiceHistory.validName("ptt-123-ab12cd.webm"))
        assertFalse(VoiceHistory.validName("ptt-1735224000000-ZZZZZZ.webm"))
        assertFalse(VoiceHistory.validName("../ptt-1735224000000-ab12cd.webm"))
        assertFalse(VoiceHistory.validName("ptt-1735224000000-ab12cd.mp3"))
        assertEquals(0L, VoiceHistory.clipTs("garbage.webm"))
    }

    @Test
    fun `prune keeps the newest max clips`() {
        val dir = tempDir()
        try {
            repeat(55) { i -> File(dir, "ptt-${1700000000000L + i}-aaaaaa.webm").writeText("x") }
            assertEquals(5, VoiceHistory.prune(dir, 50))
            val left = dir.listFiles()!!.map { VoiceHistory.clipTs(it.name) }.sorted()
            assertEquals(50, left.size)
            assertEquals(1700000000005L, left.first())
            assertEquals(1700000000054L, left.last())
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun `prune only counts clip files`() {
        val dir = tempDir()
        try {
            File(dir, "notes.txt").writeText("keep me")
            repeat(3) { i -> File(dir, "ptt-${1700000000000L + i}-aaaaaa.webm").writeText("x") }
            assertEquals(1, VoiceHistory.prune(dir, 2))
            assertEquals(2, dir.listFiles()!!.count { it.name.endsWith(".webm") })
            assertTrue(File(dir, "notes.txt").exists())
        } finally { dir.deleteRecursively() }
    }
}
