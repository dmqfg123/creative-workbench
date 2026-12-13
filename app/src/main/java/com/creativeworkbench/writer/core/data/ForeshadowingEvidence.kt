package com.creativeworkbench.writer.core.data

/**
 * 伏笔证据锚的判定。抽成纯函数是为了能单测：
 * 规则本身很简单，但「什么时候算过期」写错会把用户吓到（每条都提示复核 = 没提示）。
 */
object ForeshadowingEvidence {

    /** 空证据（老数据、或没填）不参与过期判断。 */
    fun hasEvidence(text: String?): Boolean = !text.isNullOrBlank()

    /**
     * 证据是否过期：取引用时记下这一章的 revision，和现在不一致就说明章被改过。
     * 没证据、没记版本（revision <= 0）时不算过期——老数据不该满屏提示。
     */
    fun isStale(evidenceText: String?, evidenceRevision: Long, currentRevision: Long?): Boolean {
        if (!hasEvidence(evidenceText)) return false
        if (evidenceRevision <= 0L) return false
        return currentRevision != null && currentRevision != evidenceRevision
    }
}
