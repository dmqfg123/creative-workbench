package com.creativeworkbench.writer.core.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 流式截断判定：连接被掐断时不能当成写完，否则半截正文会进小说。 */
class StreamEndTest {
    @Test
    fun doneMarkerMeansComplete() {
        assertTrue(AiClient().streamEndedCleanly(sawDone = true, finish = null))
    }

    @Test
    fun finishReasonMeansComplete() {
        assertTrue(AiClient().streamEndedCleanly(sawDone = false, finish = "stop"))
    }

    @Test
    fun neitherMeansTruncated() {
        assertFalse(AiClient().streamEndedCleanly(sawDone = false, finish = null))
    }
}
