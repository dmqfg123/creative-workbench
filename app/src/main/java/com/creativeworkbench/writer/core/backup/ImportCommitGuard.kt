package com.creativeworkbench.writer.core.backup

/**
 * 导入时「批量换名 + 失败回滚」的编排，抽成纯逻辑以便单测注入 IO 故障。
 *
 * 背景：备份导入先把每章正文从 .import 换名成正式文件，再提交 DB 事务。
 * 换名是逐章做的，中途失败时前 k-1 章已换成新正文、DB 还是旧的——
 * 不回滚就是「半导入」，下次打开按 revision 会把新文件当准，旧正文只剩 .bak。
 */
internal class ImportCommitGuard<T>(
    private val commit: (T) -> Unit,
    private val rollback: (List<T>) -> Unit,
    private val discard: (List<T>) -> Unit
) {
    /**
     * 逐项提交；任一项失败就把已提交的项回滚、丢弃全部暂存，返回失败。
     * @return null 表示全部成功；非 null 是失败原因。
     */
    fun commitAll(items: List<T>): Throwable? {
        val committed = ArrayList<T>()
        val failure = runCatching {
            items.forEach { item ->
                commit(item)
                committed.add(item)
            }
        }.exceptionOrNull()
        if (failure != null) {
            rollback(committed)      // 只回滚已经换名的，没换的不动
            discard(items)           // 暂存文件全部清掉，下次不会残留
        }
        return failure
    }
}
