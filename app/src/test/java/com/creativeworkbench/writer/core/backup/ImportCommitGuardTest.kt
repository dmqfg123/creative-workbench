package com.creativeworkbench.writer.core.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 导入换名失败回滚的编排测试（2026-12-13 修复的回归钉子）。
 * 用 lambda 注入 IO 故障，不需要 Context/Room。
 */
class ImportCommitGuardTest {

    @Test
    fun allCommittedReturnsNull() {
        val committed = mutableListOf<String>()
        val guard = ImportCommitGuard<String>(
            commit = { committed.add(it) },
            rollback = { throw AssertionError("不该回滚") },
            discard = { throw AssertionError("不该丢弃暂存") }
        )
        assertNull(guard.commitAll(listOf("a", "b", "c")))
        assertEquals(listOf("a", "b", "c"), committed)
    }

    @Test
    fun failureRollsBackOnlyCommittedAndDiscardsAll() {
        val committed = mutableListOf<String>()
        var rolledBack: List<String>? = null
        var discarded: List<String>? = null
        val items = listOf("a", "b", "c", "d")
        val guard = ImportCommitGuard<String>(
            commit = {
                if (it == "c") error("磁盘错误") // 第三个换名失败
                committed.add(it)
            },
            rollback = { rolledBack = it },
            discard = { discarded = it }
        )
        val failure = guard.commitAll(items)
        assertTrue("要返回失败原因", failure != null && failure.message!!.contains("磁盘错误"))
        // a、b 已经换名，必须回滚；c 失败、d 没开始，不能出现在回滚列表里
        assertEquals(listOf("a", "b"), rolledBack)
        // 暂存文件全部清掉，避免下次导入残留
        assertEquals(items, discarded)
    }

    @Test
    fun failureOnFirstItemRollsBackNothing() {
        var rolledBack: List<String>? = null
        val guard = ImportCommitGuard<String>(
            commit = { error("第一项就失败") },
            rollback = { rolledBack = it },
            discard = { }
        )
        val failure = guard.commitAll(listOf("a", "b"))
        assertTrue(failure != null)
        assertEquals(emptyList<String>(), rolledBack)
    }

    @Test
    fun emptyListIsNoOp() {
        var called = false
        val guard = ImportCommitGuard<String>(
            commit = { called = true },
            rollback = { called = true },
            discard = { called = true }
        )
        assertNull(guard.commitAll(emptyList()))
        assertTrue(!called)
    }
}
