package com.creativeworkbench.writer.core.data

/**
 * 字段级 AI 开关（1.4.0）：把「标签：内容」形式的设定正文拆成字段，
 * 被隐藏的字段在注入时丢掉。
 *
 * 不是表单设计器：没有标记的行归到"无标签"里整体保留；只有匹配
 * `1-8 个非标点字符 + 冒号` 的行才当字段标签。
 */
object NoteFields {

    private val labelPattern = Regex("^([^：:，。！？\\s]{1,8})[：:](.*)$")

    /** 解析成 (标签, 内容) 列表；无标签的连续行归到标签 ""。 */
    fun parse(content: String): List<Pair<String, String>> {
        if (content.isBlank()) return emptyList()
        val out = mutableListOf<Pair<String, String>>()
        val loose = StringBuilder()
        fun flushLoose() {
            val text = loose.toString().trim()
            if (text.isNotEmpty()) out.add("" to text)
            loose.clear()
        }
        content.lines().forEach { line ->
            val match = labelPattern.matchEntire(line.trim())
            if (match != null) {
                flushLoose()
                out.add(match.groupValues[1] to match.groupValues[2].trim())
            } else {
                loose.appendLine(line)
            }
        }
        flushLoose()
        return out
    }

    /** 所有字段标签（不含空标签），用于界面列开关。 */
    fun labels(content: String): List<String> = parse(content).map { it.first }.filter { it.isNotEmpty() }.distinct()

    /** 按隐藏集合渲染：隐藏字段整段丢掉，其它原样拼回。 */
    fun render(content: String, hidden: Set<String>): String {
        if (hidden.isEmpty()) return content
        val fields = parse(content)
        if (fields.isEmpty()) return content
        return fields.filter { it.first.isEmpty() || it.first !in hidden }
            .joinToString("\n") { (label, value) ->
                if (label.isEmpty()) value else label + "：" + value
            }
            .trim()
    }

    /** 界面用：把 "[]" 这样的 JSON 解析成集合；坏数据一律当空。 */
    fun parseHidden(raw: String): Set<String> =
        runCatching {
            val array = org.json.JSONArray(raw.ifBlank { "[]" })
            (0 until array.length()).mapNotNull { array.optString(it).takeIf { s -> s.isNotBlank() } }.toSet()
        }.getOrDefault(emptySet())

    fun encodeHidden(hidden: Set<String>): String {
        val array = org.json.JSONArray()
        hidden.forEach { array.put(it) }
        return array.toString()
    }
}
