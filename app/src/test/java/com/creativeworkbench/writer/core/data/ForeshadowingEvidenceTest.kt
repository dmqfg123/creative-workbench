package com.creativeworkbench.writer.core.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForeshadowingEvidenceTest {

    @Test
    fun emptyEvidenceNeverStale() {
        assertFalse(ForeshadowingEvidence.hasEvidence(""))
        assertFalse(ForeshadowingEvidence.isStale("", 0L, 9L))
        assertFalse(ForeshadowingEvidence.isStale("  ", 3L, 9L))
    }

    @Test
    fun oldDataWithoutRevisionIsNotStale() {
        // 1.2 之前埋的伏笔没有 revision，不要满屏提示复核
        assertFalse(ForeshadowingEvidence.isStale("他说过那句话", 0L, 7L))
    }

    @Test
    fun sameRevisionIsFresh() {
        assertTrue(ForeshadowingEvidence.hasEvidence("钟楼那扇窗"))
        assertFalse(ForeshadowingEvidence.isStale("钟楼那扇窗", 5L, 5L))
    }

    @Test
    fun chapterEditedAfterCaptureIsStale() {
        assertTrue(ForeshadowingEvidence.isStale("钟楼那扇窗", 5L, 6L))
    }
}
