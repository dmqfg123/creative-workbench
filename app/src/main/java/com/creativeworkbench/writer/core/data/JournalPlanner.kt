package com.creativeworkbench.writer.core.data

/**
 * journal 增量计划：只把「和上次写进 journal 时不一样」的段写进去。
 *
 * 1.0.x 每次停顿都把整章每段重写一遍：5 万字章 + 冲突态下不停打字，
 * journal 能涨到几十 MB，而且每次都是主线程外的整章遍历 + CRC。
 * 回放语义不变（layout 行管顺序，block 行管文本），只是不再重复写没变的段。
 */
object JournalPlanner {

    fun changed(blocks: List<Block>, lastText: Map<String, String>): List<Block> =
        blocks.filter { lastText[it.id] != it.text }

    /** 顺序（含删除/新增段）变了就必须补一条 layout，回放才知道谁在第几位。 */
    fun layoutChanged(blocks: List<Block>, lastOrder: List<String>?): Boolean =
        lastOrder == null || blocks.map { it.id } != lastOrder

    /**
     * journal 允许的大小：至少 1MB，且不小于主文件的 3 倍。
     * 抽成纯函数是为了能单测阈值——真机跑不到 1MB，只能靠这里保证边界。
     */
    fun capFor(contentLength: Long): Long = maxOf(1_000_000L, contentLength * 3)

    /** 超上限就必须整份重写：只增不减的 journal 会让打开变慢，也把磁盘占满。 */
    fun needsRewrite(journalLength: Long, contentLength: Long): Boolean =
        journalLength > capFor(contentLength)
}
