package com.creativeworkbench.writer.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiIssueParserTest {
    @Test
    fun parsesFencedJson() {
        val raw = """```json
{"issues":[{"blockId":"b1","excerpt":"他笑了","severity":"medium","message":"与前文矛盾"}]}
```"""
        val issues = AiIssueParser.parse(raw)
        assertEquals(1, issues?.size)
        assertEquals("b1", issues?.first()?.blockId)
        assertEquals("medium", issues?.first()?.severity)
        assertEquals(IssueStatus.Open, issues?.first()?.status)
    }

    @Test
    fun parsesPlainJsonWithExtraProse() {
        val raw = """检查结果如下：{"issues":[{"blockId":"b2","message":"错别字"}]} 以上。"""
        val issues = AiIssueParser.parse(raw)
        assertEquals(1, issues?.size)
        assertEquals("错别字", issues?.first()?.message)
    }

    @Test
    fun returnsNullForNonJson() {
        assertNull(AiIssueParser.parse("模型没有按 JSON 返回"))
    }

    @Test
    fun returnsNullWhenObjectHasNoIssuesArray() {
        // 回了个别的 JSON：不能当成「没问题」，面板要提示重跑
        assertNull(AiIssueParser.parse("""{"summary":"看起来不错"}"""))
    }

    @Test
    fun emptyIssuesIsValid() {
        val issues = AiIssueParser.parse("""{"issues":[]}""")
        assertEquals(0, issues?.size)
    }

    @Test
    fun keepsSuggestionAndCategory() {
        val raw = """{"issues":[{"blockId":"b5","excerpt":"他关了电脑","category":"矛盾",
            "severity":"high","message":"b1 已改用手机","suggestion":"他关了手机"}]}"""
        val issue = AiIssueParser.parse(raw)!!.first()
        assertEquals("矛盾", issue.category)
        assertEquals("high", issue.severity)
        assertEquals("他关了手机", issue.suggestion)
        assertEquals(2, issue.severityRank)
        assertEquals("严重", issue.severityLabel)
    }

    @Test
    fun extractsSuggestionFromMessageWhenMissing() {
        val raw = """{"issues":[{"blockId":"b5","excerpt":"他关了电脑","message":"与前文不一致，应为“关了手机”。"}]}"""
        assertEquals("关了手机", AiIssueParser.parse(raw)!!.first().suggestion)
    }

    @Test
    fun cleansMarkerOutOfExcerpt() {
        val raw = """{"issues":[{"excerpt":"[[b3]]他推开门","message":"多余标记"}]}"""
        val issue = AiIssueParser.parse(raw)!!.first()
        assertEquals("他推开门", issue.excerpt)
        // excerpt 里带标记时，blockId 从标记反推（0 起：b3 = 第 4 段）
        assertEquals("b3", issue.blockId)
    }

    @Test
    fun dedupesAndSortsBySeverity() {
        val raw = """{"issues":[
            {"blockId":"b1","excerpt":"甲","severity":"low","message":"轻"},
            {"blockId":"b1","excerpt":"甲","severity":"low","message":"轻"},
            {"blockId":"b2","excerpt":"乙","severity":"high","message":"重"}]}"""
        val issues = AiIssueParser.parse(raw)!!
        assertEquals(2, issues.size)
        assertEquals("high", issues.first().severity)
        assertTrue(issues.first().severityRank > issues.last().severityRank)
    }

    @Test
    fun chineseSeverityIsNormalized() {
        val raw = """{"issues":[{"excerpt":"甲","severity":"严重","message":"x"}]}"""
        assertEquals("high", AiIssueParser.parse(raw)!!.first().severity)
    }

    @Test
    fun blankJournalEntriesAreDropped() {
        val raw = """{"issues":[{"blockId":"","excerpt":"","message":""}]}"""
        assertFalse(AiIssueParser.parse(raw)!!.isNotEmpty())
    }
}
