package com.creativeworkbench.writer.core.ai

import com.creativeworkbench.writer.core.data.Block

/**
 * 「检查」问题的定位。
 *
 * 为什么不能只信模型给的 blockId：它看到的正文带 [[bN]] 标记，回来的 id 可能是 b5、UUID，
 * 也可能干脆抄错段；而 excerpt 是它逐字抄的原话。成熟实现（Grammarly / LanguageTool / 火龙果）
 * 都是「按原文片段定位，段号只当提示」。这里做三级匹配，越往后越宽松：
 *
 * 1. **逐字**：原样 indexOf（绝大多数情况）。
 * 2. **归一化**：去掉空白与标点再找，再把下标映射回原文——模型爱把「，」写成「,」、
 *    把引号换成英文引号、或者把长句用省略号截断。
 * 3. **锚点**：取片段开头几个字去找（模型把中间改了几个字时还能落到那一句）。
 *
 * 找不到就返回 null，界面按 blockId 落到段首并明说「这句原文对不上」，绝不静默无反应。
 */
object IssueLocator {
    data class Found(
        val blockIndex: Int,
        /** 段内偏移（含）。 */
        val start: Int,
        /** 段内偏移（不含）。 */
        val end: Int,
        /** 逐字命中（false = 归一化/锚点命中，位置正确但原文有出入）。 */
        val exact: Boolean
    )

    fun locate(blocks: List<Block>, issue: AiIssue, fuzzy: Boolean = true): Found? =
        locate(blocks, issue.blockId, issue.excerpt, fuzzy)

    fun locate(blocks: List<Block>, blockId: String, rawExcerpt: String, fuzzy: Boolean = true): Found? {
        if (blocks.isEmpty()) return null
        val excerpt = ExcerptSanitizer.core(rawExcerpt)
        if (excerpt.isBlank()) return null
        val preferred = indexOfBlock(blocks, blockId)
        val order = searchOrder(blocks.size, preferred)

        // 1. 逐字
        for (i in order) {
            val text = blocks[i].text
            val at = text.indexOf(excerpt)
            if (at >= 0) return Found(i, at, at + excerpt.length, exact = true)
        }
        // 2. 忽略空白与标点
        val needle = normalize(excerpt).text
        if (needle.isNotEmpty()) {
            for (i in order) {
                val hay = Normalized.of(blocks[i].text)
                val at = hay.text.indexOf(needle)
                if (at >= 0) {
                    val start = hay.originalIndex(at)
                    val end = hay.originalIndex(at + needle.length - 1) + 1
                    return Found(i, start, end.coerceAtMost(blocks[i].text.length), exact = false)
                }
            }
        }
        // 3. 锚点：先取开头几个字，再取结尾几个字
        //    （模型抄错一个字时，开头就对不上；句尾通常是干净的）
        val anchorLen = minOf(10, maxOf(4, needle.length / 3))
        if (needle.length > anchorLen) {
            for (anchor in listOf(needle.take(anchorLen), needle.takeLast(anchorLen))) {
                for (i in order) {
                    val hay = Normalized.of(blocks[i].text)
                    val at = hay.text.indexOf(anchor)
                    if (at >= 0) {
                        val start = hay.originalIndex(at)
                        val end = hay.originalIndex(at + anchor.length - 1) + 1
                        return Found(i, start, end.coerceAtMost(blocks[i].text.length), exact = false)
                    }
                }
            }
        }
        // 4. 相似度：模型把片段改写了（不是逐字抄）时，找最像的那一小窗口。
        //    只给「点定位/入库校验」用；每次按键的自动收敛走不到这里（见 reconcileCheckIssues）。
        if (fuzzy) return fuzzyLocate(blocks, order, needle)
        return null
    }

    /**
     * 相似度定位：按字二元组（bigram）的 Dice 系数滑窗找最像的一段。
     * 阈值 0.55 —— 低于这个就不是「同一句话」了，宁可说「对不上」也不乱跳。
     */
    private fun fuzzyLocate(blocks: List<Block>, order: List<Int>, needle: String): Found? {
        if (needle.length < 6) return null
        val width = needle.length.coerceIn(6, 30)
        val needlePart = needle.take(width)
        val needleBigrams = bigrams(needlePart)
        if (needleBigrams.isEmpty()) return null
        var best: Found? = null
        var bestScore = 0.0
        order.forEach { index ->
            val hay = Normalized.of(blocks[index].text)
            if (hay.text.length < 4) return@forEach
            val span = minOf(width, hay.text.length)
            var start = 0
            while (start + span <= hay.text.length) {
                val score = dice(needleBigrams, bigrams(hay.text.substring(start, start + span)))
                if (score > bestScore) {
                    bestScore = score
                    best = Found(
                        blockIndex = index,
                        start = hay.originalIndex(start),
                        end = (hay.originalIndex(start + span - 1) + 1).coerceAtMost(blocks[index].text.length),
                        exact = false
                    )
                }
                start++
            }
        }
        return if (bestScore >= 0.55) best else null
    }

    private fun bigrams(text: String): Set<String> {
        if (text.length < 2) return emptySet()
        val set = HashSet<String>(text.length)
        for (i in 0 until text.length - 1) set.add(text.substring(i, i + 2))
        return set
    }

    private fun dice(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var common = 0
        a.forEach { if (it in b) common++ }
        return 2.0 * common / (a.size + b.size)
    }

    /** 偏好段优先，其余按顺序（模型给错段时还能在全文里找到）。 */
    private fun searchOrder(size: Int, preferred: Int): List<Int> {
        if (preferred !in 0 until size) return (0 until size).toList()
        return listOf(preferred) + (0 until size).filter { it != preferred }
    }

    /** blockId 兼容三种：真实 UUID、"bN"（正文里的标记，0 起）、"[[bN]]"。 */
    fun indexOfBlock(blocks: List<Block>, blockId: String): Int {
        if (blockId.isBlank()) return -1
        blocks.indexOfFirst { it.id == blockId }.let { if (it >= 0) return it }
        val match = Regex("^\\[\\[(b\\d+)]]$|^(b\\d+)$").find(blockId.trim()) ?: return -1
        val name = match.groupValues[1].ifBlank { match.groupValues[2] }
            .removePrefix("b").removePrefix("B")
        val index = name.toIntOrNull() ?: return -1
        return if (index in blocks.indices) index else -1
    }

    /** 段内偏移 → 全章字符偏移（段间以 \n 连接）。 */
    fun globalOffset(blocks: List<Block>, blockIndex: Int, local: Int): Int {
        if (blockIndex !in blocks.indices) return 0
        val base = blocks.take(blockIndex).sumOf { it.text.length + 1 }
        return base + local.coerceIn(0, blocks[blockIndex].text.length)
    }

    /** 只保留「字/数字」：中文标点、英文标点、空白全部忽略；同时记住每个字在原文里的下标。 */
    data class Normalized(val text: String, private val map: IntArray) {
        fun originalIndex(normalizedIndex: Int): Int {
            if (map.isEmpty()) return 0
            return map[normalizedIndex.coerceIn(0, map.size - 1)]
        }

        companion object {
            fun of(raw: String): Normalized {
                val builder = StringBuilder(raw.length)
                val map = IntArray(raw.length)
                var size = 0
                raw.forEachIndexed { index, char ->
                    if (char.isLetterOrDigit()) {
                        builder.append(char.lowercaseChar())
                        map[size++] = index
                    }
                }
                return Normalized(builder.toString(), map.copyOf(size))
            }
        }
    }

    private fun normalize(raw: String): Normalized = Normalized.of(raw)
}
