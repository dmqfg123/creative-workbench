package com.creativeworkbench.writer.core.settings

import com.creativeworkbench.writer.core.ai.AiIssue
import com.creativeworkbench.writer.core.ai.IssueStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 检查结果落盘：状态、建议、matched 标记都要原样回来（关面板/换章/重启靠它）。 */
class CheckReportCodecTest {
    @Test
    fun roundTripKeepsEverything() {
        val issues = listOf(
            AiIssue(
                blockId = "b5",
                excerpt = "我干脆关了电脑",
                severity = "high",
                message = "与 b1 的动作冲突",
                suggestion = "关了手机",
                advice = "把电脑改成手机",
                category = "矛盾",
                status = IssueStatus.Fixed,
                matched = false
            ),
            AiIssue(blockId = "b7", excerpt = "马眼", severity = "low", message = "用词不统一")
        )
        val back = CheckReportCodec.decode(CheckReportCodec.encode(issues))
        assertEquals(2, back.size)
        assertEquals("b5", back[0].blockId)
        assertEquals("关了手机", back[0].suggestion)
        assertEquals("把电脑改成手机", back[0].advice)
        assertEquals("矛盾", back[0].category)
        assertEquals(IssueStatus.Fixed, back[0].status)
        assertFalse(back[0].matched)
        assertEquals(IssueStatus.Open, back[1].status)
        assertTrue(back[1].matched)
    }

    @Test
    fun emptyReportRoundTrips() {
        assertEquals(0, CheckReportCodec.decode(CheckReportCodec.encode(emptyList())).size)
    }

    @Test
    fun unknownStatusFallsBackToOpen() {
        val raw = """[{"blockId":"b1","excerpt":"x","message":"m","status":"WEIRD"}]"""
        assertEquals(IssueStatus.Open, CheckReportCodec.decode(raw).first().status)
    }
}
