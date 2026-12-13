package com.creativeworkbench.writer.ui.editor

/** 快捷词条的存取：prefs 里一个 JSON 字符串数组，不进数据库。 */
object SnippetStore {

    const val MAX = 30

    fun parse(raw: String): List<String> = runCatching {
        val array = org.json.JSONArray(raw.ifBlank { "[]" })
        (0 until array.length()).mapNotNull { index -> array.optString(index).takeIf { it.isNotBlank() } }
    }.getOrDefault(emptyList())

    fun encode(items: List<String>): String {
        val array = org.json.JSONArray()
        items.take(MAX).forEach { array.put(it) }
        return array.toString()
    }
}
