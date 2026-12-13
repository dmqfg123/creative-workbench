package com.creativeworkbench.writer.core.ai

import com.creativeworkbench.writer.core.data.Block
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 检查问题定位：以前只认 blockId，模型回 b5 而段落 id 是 UUID → 点了等于没跳。
 * 这里锁死四级行为：逐字 → 去标点 → 锚点 → 失败（不静默）。
 */
class IssueLocatorTest {
    private val blocks = listOf(
        Block("id-0", "第一段：他推开门，雨还在下。"),
        Block("id-1", "第二段：他干脆关了电脑，躺到床上。"),
        Block("id-2", "第三段：窗外很安静。")
    )

    @Test
    fun exactMatchWithMarkerBlockId() {
        val found = IssueLocator.locate(blocks, "b1", "关了电脑")
        assertNotNull(found)
        assertEquals(1, found!!.blockIndex)
        assertTrue(found.exact)
        assertEquals("关了电脑", blocks[1].text.substring(found.start, found.end))
    }

    @Test
    fun wrongBlockIdStillFindsExcerpt() {
        // 模型把段号抄错，但原文片段是对的：仍然要跳到真正的段落
        val found = IssueLocator.locate(blocks, "b0", "关了电脑")
        assertEquals(1, found!!.blockIndex)
    }

    @Test
    fun uuidBlockIdWorks() {
        val found = IssueLocator.locate(blocks, "id-2", "窗外很安静")
        assertEquals(2, found!!.blockIndex)
    }

    @Test
    fun punctuationDriftIsMatchedLoosely() {
        // 模型把「，」去掉、把句子连起来抄
        val found = IssueLocator.locate(blocks, "b1", "他干脆关了电脑躺到床上")
        assertNotNull(found)
        assertEquals(1, found!!.blockIndex)
        assertFalse("标点不一致时不算逐字命中", found.exact)
    }

    @Test
    fun trailingEllipsisIsStripped() {
        val found = IssueLocator.locate(blocks, "b1", "第二段：他干脆关了电脑……")
        assertNotNull(found)
        assertTrue(blocks[1].text.substring(found!!.start, found.end).startsWith("第二段"))
    }

    @Test
    fun markerInsideExcerptIsStripped() {
        val found = IssueLocator.locate(blocks, "", "[[b2]]窗外很安静。")
        assertEquals(2, found!!.blockIndex)
    }

    @Test
    fun middleChangedFallsBackToAnchor() {
        // 中间改了字：逐字/去标点都失败，靠开头几个字落到那一句
        val found = IssueLocator.locate(blocks, "b2", "第三段窗外特别安静啊")
        assertNotNull(found)
        assertEquals(2, found!!.blockIndex)
        assertFalse(found.exact)
    }

    @Test
    fun changedFirstCharFallsBackToTailAnchor() {
        // 模型抄片段时顺手把错别字改对了（座→坐），开头对不上，靠句尾几个字仍然落到那一段
        val found = IssueLocator.locate(blocks, "b2", "第三段窗外特别安静啊")
        assertNotNull(found)
        assertEquals(2, found!!.blockIndex)
        val found2 = IssueLocator.locate(
            listOf(Block("x", "她座在窗边，看着站台上的灯一盏一盏往后退。")),
            "x",
            "她坐在窗边，看着站台上的灯一盏一盏往后退"
        )
        assertNotNull(found2)
        assertEquals(0, found2!!.blockIndex)
        assertFalse(found2.exact)
    }

    @Test
    fun paraphraseFallsBackToSimilarity() {
        // 模型没逐字抄、而是改写了：靠字二元组相似度落到那一句
        val paraphrase = listOf(Block("y", "你手一扯，裤子的布料弹回来，绷出一大团轮廓。"))
        val found = IssueLocator.locate(paraphrase, "b0", "你一扯裤子，布料弹回来绷出一大团轮廓")
        assertNotNull(found)
        assertEquals(0, found!!.blockIndex)
        assertFalse(found.exact)
    }

    @Test
    fun unrelatedTextDoesNotFuzzyMatch() {
        assertNull(IssueLocator.locate(blocks, "b1", "完全无关的另一段文字内容在这里"))
    }

    @Test
    fun fuzzyCanBeDisabledForHotPaths() {
        assertNull(IssueLocator.locate(blocks, "b1", "你一扯裤子布料弹回来绷出一大团轮廓", fuzzy = false))
        assertNotNull(IssueLocator.locate(blocks, "b1", "关了电脑", fuzzy = false))
    }

    @Test
    fun missingExcerptReturnsNull() {
        assertNull(IssueLocator.locate(blocks, "b1", "这句正文里根本没有"))
    }

    @Test
    fun globalOffsetCountsSeparators() {
        val found = IssueLocator.locate(blocks, "b1", "关了电脑")!!
        val global = IssueLocator.globalOffset(blocks, found.blockIndex, found.start)
        val expected = blocks[0].text.length + 1 + blocks[1].text.indexOf("关了电脑")
        assertEquals(expected, global)
    }

    @Test
    fun blockIndexResolvesAllIdForms() {
        assertEquals(0, IssueLocator.indexOfBlock(blocks, "b0"))
        assertEquals(2, IssueLocator.indexOfBlock(blocks, "[[b2]]"))
        assertEquals(1, IssueLocator.indexOfBlock(blocks, "id-1"))
        assertEquals(-1, IssueLocator.indexOfBlock(blocks, "b9"))
        assertEquals(-1, IssueLocator.indexOfBlock(blocks, ""))
    }
}
