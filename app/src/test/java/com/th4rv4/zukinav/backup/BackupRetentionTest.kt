package com.th4rv4.zukinav.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRetentionTest {

    private fun f(id: String, name: String, modified: Long = 0) = Backup.FolderFile(id, name, modified)

    @Test fun uniqueNameNeverReusesExisting() {
        val base = "ZukiNav-2026-12-26_19-59-03.zip"
        assertEquals(base, Backup.uniqueName(base, emptySet()))
        assertEquals("ZukiNav-2026-12-26_19-59-03-2.zip", Backup.uniqueName(base, setOf(base)))
        assertEquals(
            "ZukiNav-2026-12-26_19-59-03-3.zip",
            Backup.uniqueName(base, setOf(base, "ZukiNav-2026-12-26_19-59-03-2.zip")),
        )
    }

    @Test fun keepsFiftyDeletesOldestFirstOnlyAppFiles() {
        val seq = (0..52).map { i -> f("id$i", "ZukiNav-2026-12-26_10-%02d-%02d.zip".format(i / 60, i % 60), i.toLong()) }
        val others = listOf(f("x1", "notes.txt"), f("x2", "ZukiNav-manual.zip"), f("x3", "photo.jpg"))
        val prune = Backup.filesToPrune(seq + others)
        assertEquals(listOf("id0", "id1", "id2"), prune.map { it.documentId })
        assertTrue(Backup.filesToPrune(seq.take(50) + others).isEmpty())
    }

    @Test fun oldMinuteNamesCountAndProtectedFileSurvives() {
        val files = (0..50).map { i -> f("id$i", "ZukiNav-2026-12-26_09-%02d.zip".format(i % 60), i.toLong()) }
        // 51 files, keep 50 -> oldest one, unless it is the just-written file.
        assertEquals(listOf("id0"), Backup.filesToPrune(files).map { it.documentId })
        assertTrue(Backup.filesToPrune(files, protectId = "id0").isEmpty())
    }
}
