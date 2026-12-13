package com.creativeworkbench.writer.core.editor

/**
 * 一键排版（1.4.0）：只动空白与标点，不动文字。
 * 规则保守——宁可少改，也不要把英文句子、小数、缩写改坏。
 */
object Typesetter {

    data class Options(
        val collapseBlank: Boolean = true,
        val indent: Boolean = true,
        val cjkSpacing: Boolean = true,
        val fullWidthPunct: Boolean = true
    )

    private val cjk = Regex("[\\u4E00-\\u9FFF\\u3400-\\u4DBF]")
    private val leadingSpace = Regex("^[ \\u3000]+")

    fun format(text: String, options: Options = Options()): String {
        if (text.isEmpty()) return text
        var lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n').map { it.trimEnd() }
        if (options.collapseBlank) {
            val out = mutableListOf<String>()
            var blank = false
            lines.forEach { line ->
                if (line.isBlank()) {
                    if (!blank && out.isNotEmpty()) out.add("")
                    blank = true
                } else {
                    out.add(line)
                    blank = false
                }
            }
            while (out.isNotEmpty() && out.last().isBlank()) out.removeAt(out.lastIndex)
            lines = out
        }
        return lines.joinToString("\n") { line ->
            if (line.isBlank()) ""
            else polish(line.trimStart(), options)
        }
    }

    private fun polish(line: String, options: Options): String {
        var text = line
        if (options.indent) {
            text = "\u3000\u3000" + text.replaceFirst(leadingSpace, "")
        }
        if (options.cjkSpacing) text = addCjkSpacing(text)
        if (options.fullWidthPunct) text = toFullWidthPunct(text)
        return text
    }

    /** 中英文之间补一个空格；已有空格/标点处不重复加。 */
    private fun addCjkSpacing(text: String): String {
        val out = StringBuilder(text.length + 8)
        for (i in text.indices) {
            val c = text[i]
            out.append(c)
            if (i == text.lastIndex) break
            val next = text[i + 1]
            val cjkToLatin = cjk.matches(c.toString()) && (next.isLetterOrDigit() && next.code < 128)
            val latinToCjk = cjk.matches(next.toString()) && (c.isLetterOrDigit() && c.code < 128)
            if ((cjkToLatin || latinToCjk) && next != ' ') out.append(' ')
        }
        return out.toString()
    }

    /**
     * 半角标点转全角：只在"挨着中文"时转。
     * 这样 "Mr. Smith"、"3.14"、"hello, world" 都不会被改。
     */
    private fun toFullWidthPunct(text: String): String {
        val out = StringBuilder(text.length + 4)
        for (i in text.indices) {
            val c = text[i]
            val prev = if (i > 0) text[i - 1] else ' '
            val next = if (i < text.lastIndex) text[i + 1] else ' '
            val nearCjk = cjk.matches(prev.toString()) || cjk.matches(next.toString())
            if (nearCjk) {
                when (c) {
                    ',' -> { out.append('，'); continue }
                    '.' -> {
                        // 省略号：……；小数/英文缩写不转
                        if (prev == '.' || next == '.') { out.append('.'); continue }
                        if (prev.isDigit() || next.isDigit()) { out.append('.'); continue }
                        out.append('。'); continue
                    }
                    '?' -> { out.append('？'); continue }
                    '!' -> { out.append('！'); continue }
                    ':' -> { out.append('：'); continue }
                    ';' -> { out.append('；'); continue }
                }
            }
            out.append(c)
        }
        return out.toString()
    }

    /** 把连续三个点（挨着中文）收成中文省略号；供界面"只处理省略号"的场景备用。 */
    fun ellipsis(text: String): String = text.replace(Regex("(?<=[\\u4E00-\\u9FFF])\\.{3,}(?=[\\u4E00-\\u9FFF]?)"), "……")
}
