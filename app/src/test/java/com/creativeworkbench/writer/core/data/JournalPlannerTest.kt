package com.creativeworkbench.writer.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalPlannerTest {
    private fun b(id: String, text: String) = Block(id, text)

    @Test
    fun onlyChangedBlocksAreWritten() {
        val blocks = listOf(b("a", "一"), b("b", "二"), b("c", "三"))
        val last = mapOf("a" to "一", "b" to "旧二", "c" to "三")
        assertEquals(listOf(b("b", "二")), JournalPlanner.changed(blocks, last))
    }

    @Test
    fun unchangedChapterWritesNothing() {
        val blocks = listOf(b("a", "一"))
        assertTrue(JournalPlanner.changed(blocks, mapOf("a" to "一")).isEmpty())
    }

    @Test
    fun orderChangeIsDetected() {
        val blocks = listOf(b("b", "二"), b("a", "一"))
        assertTrue(JournalPlanner.layoutChanged(blocks, listOf("a", "b")))
        assertFalse(JournalPlanner.layoutChanged(blocks, listOf("b", "a")))
        assertTrue(JournalPlanner.layoutChanged(blocks, null))
    }

    @Test
    fun capIsAtLeastOneMegabyte() {
        assertEquals(1_000_000L, JournalPlanner.capFor(0))
        assertEquals(1_000_000L, JournalPlanner.capFor(300_000))
    }

    @Test
    fun capGrowsWithLargeChapter() {
        // 5 万字章约 150KB，3 倍 = 450KB，仍低于 1MB；300KB 主文件才越过 1MB 线
        assertEquals(1_000_000L, JournalPlanner.capFor(150_000))
        assertEquals(1_200_000L, JournalPlanner.capFor(400_000))
    }

    @Test
    fun rewriteTriggersOnlyOverCap() {
        assertFalse(JournalPlanner.needsRewrite(1_000_000L, 0))
        assertTrue(JournalPlanner.needsRewrite(1_000_001L, 0))
        // 大章按 3 倍算：主文件 400KB 时，1.1MB 还没到线，1.3MB 超线
        assertFalse(JournalPlanner.needsRewrite(1_100_000L, 400_000))
        assertTrue(JournalPlanner.needsRewrite(1_300_000L, 400_000))
    }

    @Test
    fun newBlockIsWritten() {
        val blocks = listOf(b("a", "一"), b("new", "新段"))
        assertEquals(listOf(b("new", "新段")), JournalPlanner.changed(blocks, mapOf("a" to "一")))
        assertTrue(JournalPlanner.layoutChanged(blocks, listOf("a")))
    }
}
