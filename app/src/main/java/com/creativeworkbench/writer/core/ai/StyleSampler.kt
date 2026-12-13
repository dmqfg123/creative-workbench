package com.creativeworkbench.writer.core.ai

/**
 * 文风样本：从作者已经写过的正文里挑 2–3 段，随上下文发给模型。
 *
 * 为什么不让人填「文风描述」：Sudowrite 的结论是描述只是「指路的手指」，
 * 真正的句长/标点/用词习惯只有原文能带过去；我们自己的 DeepSeek 实测也表明
 * temperature 调不动文风，只能靠样本 + 约束。
 *
 * 选法是确定性的（同一章多次调用结果一致），否则前缀缓存会被自己打散：
 * 先挑一段叙述、一段对白，再补一段；每段 60–240 字，总长 ≤ 600 字。
 */
object StyleSampler {
    private val dialogueMarks = listOf("「", "」", "“", "”", "\"")
    private val sentenceEnd = Regex("[。！？…]")

    fun pick(paragraphs: List<String>, maxChars: Int = 600, maxCount: Int = 3): List<String> {
        // 长篇的段落常见 250–400 字：直接按 240 字上限过滤会把整本书的样本都滤掉。
        // 实测（ai-eval eval-style.mjs）样本 95 字时文风几乎没影响，489 字/3 段才有效。
        val cleaned = paragraphs
            .map { it.trim() }
            .filter { it.length >= 60 }
            .map { if (it.length > 240) cutAtSentence(it, 240) else it }
            .filter { it.length in 60..260 }
            .distinct()
        if (cleaned.isEmpty()) return emptyList()
        val dialogue = cleaned.filter { p -> dialogueMarks.any { p.contains(it) } }
        val narrative = cleaned.filter { p -> dialogueMarks.none { p.contains(it) } }
        val picked = mutableListOf<String>()
        narrative.firstOrNull()?.let { picked.add(it) }
        dialogue.firstOrNull { it !in picked }?.let { picked.add(it) }
        cleaned.firstOrNull { it !in picked }?.let { picked.add(it) }
        val out = mutableListOf<String>()
        var used = 0
        picked.forEach { paragraph ->
            if (out.size >= maxCount) return@forEach
            val remain = maxChars - used
            if (remain <= 0) return@forEach
            val piece = if (paragraph.length <= remain) paragraph else cutAtSentence(paragraph, remain)
            if (piece.length >= 40) {
                out.add(piece)
                used += piece.length
            }
        }
        return out
    }

    /** 截断只落在完整句末；找不到句末就退回按长度硬切（避免整段被丢掉）。 */
    private fun cutAtSentence(text: String, limit: Int): String {
        val head = text.take(limit)
        val last = sentenceEnd.findAll(head).lastOrNull()?.range?.last ?: return head
        return head.take(last + 1)
    }
}
