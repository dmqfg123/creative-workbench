package com.creativeworkbench.writer.core.ai

import org.json.JSONObject

/** 一条检查问题的处理状态。列表里的「已处理」不删除，留着让用户知道改过什么。 */
enum class IssueStatus {
    Open,
    /** 原文片段已经不在正文里了（用户改掉了，或替换建议已经采纳）。 */
    Fixed,
    Ignored
}

/**
 * 一条检查问题。
 *
 * 为什么带 [matched]：模型抄的 excerpt 偶尔在标点/空格上走样，进列表时逐条验证过一次；
 * matched=false 的条目不能因为「找不到原文」就被自动当成已处理（那正是用户抱怨的「结果自己消失了」）。
 */
data class AiIssue(
    val blockId: String = "",
    val excerpt: String = "",
    val severity: String = "low",
    val message: String = "",
    /** 建议改成的文字；空 = 这类问题没法直接替换（逻辑矛盾、前后不一致）。 */
    val suggestion: String = "",
    /** 没法直接替换时「怎么改」的一句话（例如：把伞收起来，或删掉这句）。 */
    val advice: String = "",
    /** 问题类型：矛盾 / 设定 / 时间线 / 错别字 / 标点 / 重复 / 其他。 */
    val category: String = "",
    val status: IssueStatus = IssueStatus.Open,
    /** 进列表时验证过：excerpt 能在正文里找到（逐字或去标点后一致）。 */
    val matched: Boolean = true
) {
    val isOpen: Boolean get() = status == IssueStatus.Open
    val severityRank: Int get() = when (severity.trim().lowercase()) {
        "high", "严重", "高" -> 2
        "medium", "中" -> 1
        else -> 0
    }
    val severityLabel: String get() = when (severityRank) {
        2 -> "严重"
        1 -> "中等"
        else -> "轻微"
    }
    /** 列表/落盘用的稳定 key。 */
    val key: String get() = blockId + "|" + excerpt + "|" + message
}

/**
 * 从问题说明里抽「建议改成什么」：
 * 覆盖「应为“X”」「应改为「X」」「建议改成：X」「写成 X」这几种模型常见写法。
 * 用途：模型偷懒没填 suggestion 时，列表里仍然有可点的「替换」，而不是只有一句解释。
 */
internal fun hintFromMessage(message: String): String {
    val patterns = listOf(
        Regex("应为[：:]?\\s*[“\"「『]([^”\"」』]{1,60})[”\"」』]"),
        Regex("(?:应|建议)?(?:改)?(?:为|成)[：:]?\\s*[“\"「『]([^”\"」』]{1,60})[”\"」』]"),
        Regex("建议改成[：:]?\\s*[“\"「『]([^”\"」』]{1,60})[”\"」』]"),
        Regex("应写作[：:]?\\s*[“\"「『]([^”\"」』]{1,60})[”\"」』]")
    )
    patterns.forEach { pattern ->
        val match = pattern.find(message) ?: return@forEach
        val value = match.groupValues[1].trim()
        if (value.isNotEmpty()) return value
    }
    return ""
}

object AiIssueParser {
    /**
     * 模型经常带代码围栏、尾逗号或前后解释：先做容错提取，再解析。
     * 返回 null = 这段文字根本不是约定的 JSON（面板据此提示「重新检查」，绝不把原始 JSON 摊给用户看）。
     */
    fun parse(raw: String): List<AiIssue>? {
        val cleaned = JsonSalvage.extractObject(raw) ?: return null
        return runCatching {
            val root = JSONObject(cleaned)
            val array = root.optJSONArray("issues") ?: return null
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val rawExcerpt = item.optString("excerpt")
                val message = item.optString("message")
                val suggestion = item.optString("suggestion").ifBlank { hintFromMessage(message) }
                val advice = item.optString("advice").trim()
                val excerpt = ExcerptSanitizer.core(rawExcerpt)
                // blockId 没填时，从原文片段里的 [[bN]] 反推（模型有时把标记抄进 excerpt）
                val blockId = item.optString("blockId").ifBlank {
                    Regex("\\[\\[(b\\d+)]]").find(rawExcerpt)?.groupValues?.get(1).orEmpty()
                }.trim()
                AiIssue(
                    blockId = blockId,
                    excerpt = excerpt,
                    severity = normalizeSeverity(item.optString("severity")),
                    message = message.trim(),
                    suggestion = suggestion.take(200),
                    advice = advice.take(160),
                    category = item.optString("category").trim().take(8)
                )
            }
                .filter { it.message.isNotBlank() || it.excerpt.isNotBlank() }
                .distinctBy { it.excerpt + "|" + it.message }
                .sortedByDescending { it.severityRank }
        }.getOrNull()
    }

    private fun normalizeSeverity(raw: String): String = when (raw.trim().lowercase()) {
        "high", "严重", "高", "critical" -> "high"
        "medium", "中", "中等", "moderate" -> "medium"
        else -> "low"
    }
}

/**
 * 原文片段的清洗：模型抄来的 excerpt 常常带 [[bN]] 标记、书名号、省略号、换行。
 * 清洗只用于**定位和展示**，不改正文。
 */
object ExcerptSanitizer {
    private val marker = Regex("\\[\\[b\\d+]]")

    fun core(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace(marker, "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('"', '\'', '“', '”', '‘', '’', '「', '」', '『', '』', '(', ')', '（', '）')
            .trimStart('…', '.', '。', '，', '、', ' ', '\n')
            .trimEnd('…', '.', ' ', '\n')
            .trim()
    }
}
