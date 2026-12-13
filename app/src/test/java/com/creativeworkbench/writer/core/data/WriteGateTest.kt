package com.creativeworkbench.writer.core.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 数据代际：导入/清空之后，编辑器手里那章属于上一套数据，任何写入都必须被拒。
 * 真机上没法同时打开编辑器和导入界面，所以这条规则只能在这里守住。
 */
class WriteGateTest {

    @Test
    fun sameEpochIsNotStale() {
        val current = WriteGate.epoch
        assertFalse(WriteGate.isStale(current))
    }

    @Test
    fun bumpMakesOldEpochStale() {
        val old = WriteGate.epoch
        WriteGate.bumpEpoch()
        assertTrue(WriteGate.isStale(old))
        assertFalse(WriteGate.isStale(WriteGate.epoch))
    }
}
