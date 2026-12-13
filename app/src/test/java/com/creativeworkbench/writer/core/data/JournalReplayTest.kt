package com.creativeworkbench.writer.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * journal 回放：崩溃恢复唯一的正确性保障。
 * 以前的实现只按 id 覆盖文本，删除的段会复活、新段会被甩到章末；这组用例就是钉住这两个坑。
 */
class JournalReplayTest {

    private val base = listOf(Block("a", "第一段"), Block("b", "第二段"), Block("c", "第三段"))

    private fun layout(seq: Long, vararg ids: String) =
        JournalRecord(seq = seq, kind = JournalRecord.KIND_LAYOUT, order = ids.toList())

    private fun block(seq: Long, id: String, text: String) =
        JournalRecord(seq = seq, kind = JournalRecord.KIND_BLOCK, blockId = id, text = text)

    @Test
    fun deletedBlockStaysDeleted() {
        // 删掉 b：layout 里没有 b
        val records = listOf(layout(1, "a", "c"), block(2, "a", "第一段"), block(3, "c", "第三段"))
        val result = JournalReplay.apply(base, records)
        assertEquals(listOf("a", "c"), result.map { it.id })
        assertEquals("已删的段不能被 journal 复活", 2, result.size)
    }

    @Test
    fun insertedBlockKeepsItsPosition() {
        // 在 a 之后插入 x
        val records = listOf(
            layout(1, "a", "x", "b", "c"),
            block(2, "x", "新插的段")
        )
        val result = JournalReplay.apply(base, records)
        assertEquals(listOf("a", "x", "b", "c"), result.map { it.id })
        assertEquals("新插的段", result[1].text)
    }

    @Test
    fun laterLayoutWins() {
        val records = listOf(
            layout(1, "a", "b", "c"),
            layout(2, "c", "b", "a"),
            block(3, "a", "改过的第一段")
        )
        val result = JournalReplay.apply(base, records)
        assertEquals(listOf("c", "b", "a"), result.map { it.id })
        assertEquals("改过的第一段", result[2].text)
    }

    @Test
    fun textUpdatesApplyWithoutTouchingOrder() {
        val records = listOf(block(1, "b", "第二段（改）"))
        val result = JournalReplay.apply(base, records)
        assertEquals(listOf("a", "b", "c"), result.map { it.id })
        assertEquals("第二段（改）", result[1].text)
    }

    @Test
    fun legacyJournalWithoutLayoutStillReadable() {
        // 老格式：没有 layout，只有 block 记录；新 id 只能追加到末尾
        val records = listOf(block(1, "b", "第二段（改）"), block(2, "d", "旧 journal 里的新段"))
        val result = JournalReplay.apply(base, records)
        assertEquals(listOf("a", "b", "c", "d"), result.map { it.id })
        assertEquals("第二段（改）", result[1].text)
    }

    @Test
    fun emptyRecordsReturnBaseUntouched() {
        assertEquals(base, JournalReplay.apply(base, emptyList()))
    }

    @Test
    fun layoutDroppingEverythingFallsBackToSingleEmptyBlock() {
        val result = JournalReplay.apply(base, listOf(layout(1)))
        assertEquals(1, result.size)
        assertEquals("", result[0].text)
    }

    @Test
    fun aiMarkerSurvivesReplay() {
        // 崩溃恢复后 AI 段落色条不能凭空消失（2026-12-13 修复）
        val aiBase = listOf(Block("a", "AI 写的", true), Block("b", "手写的"))
        val records = listOf(
            block(1, "a", "AI 写的（改过）").copy(ai = true),
            layout(2, "a", "c"),
            block(3, "c", "新 AI 段").copy(ai = true)
        )
        val result = JournalReplay.apply(aiBase, records)
        assertEquals(listOf("a", "c"), result.map { it.id })
        assertTrue("已有段的 ai 标记要保留", result[0].ai)
        assertTrue("新增段的 ai 标记要保留", result[1].ai)
    }

    @Test
    fun legacyRecordWithoutAiFieldDefaultsToFalse() {
        val result = JournalReplay.apply(
            listOf(Block("a", "原文", true)),
            listOf(block(1, "a", "新文本"))
        )
        assertFalse("旧 journal 没有 ai 字段，回放按 false 处理", result[0].ai)
    }
}
