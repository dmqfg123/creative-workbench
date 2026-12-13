package com.creativeworkbench.writer.core.data

import kotlinx.coroutines.sync.Mutex

/**
 * 章节写入门闸：自动保存、journal、导入/清空都必须走同一把锁。
 *
 * 1.0.12 的审计发现「导入/清空与自动保存没有共享写锁」：BackupService 直接换章节文件时，
 * 编辑器可能正把旧正文写回去，或者更糟——导入后 revision 恰好相同，旧正文覆盖新导入的整章。
 *
 * [epoch] 是「数据被整包换过」的代际号：导入/清空完成时 +1。
 * 编辑器在打开章节时记下当时的 epoch，保存时带回去比对；代际不一致就拒绝写入并停止自动保存，
 * 因为内存里的正文已经属于「上一套数据」了。
 */
object WriteGate {
    /** 全局唯一：ChapterRepository 的保存/journal 与 BackupService 的导入/清空共用。 */
    val mutex = Mutex()

    @Volatile
    var epoch: Int = 0
        private set

    /** 只在持有 [mutex] 且数据已经换完后调用。 */
    fun bumpEpoch() {
        epoch++
    }

    /** 打开时记下的代际和现在不一致 = 内存里的正文属于上一套数据，任何写入都必须拒绝。 */
    fun isStale(expected: Int): Boolean = epoch != expected
}
