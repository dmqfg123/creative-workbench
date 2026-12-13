package com.creativeworkbench.writer.core.editor

import org.junit.Assert.assertEquals
import org.junit.Test

class TypesetterTest {

    private val all = Typesetter.Options()
    private val indent = "\u3000\u3000"

    @Test
    fun collapseRepeatedBlankLines() {
        assertEquals(indent + "甲\n\n" + indent + "乙", Typesetter.format("甲\n\n\n\n乙", all))
    }

    @Test
    fun indentEveryNonEmptyLine() {
        assertEquals(indent + "甲\n\n" + indent + "乙", Typesetter.format("甲\n\n乙", all))
    }

    @Test
    fun stripExistingLeadingSpacesBeforeIndent() {
        assertEquals(indent + "甲", Typesetter.format("    甲", all))
    }

    @Test
    fun addSpaceBetweenChineseAndLatin() {
        assertEquals(indent + "他用 iPhone 拍照", Typesetter.format("他用iPhone拍照", all))
    }

    @Test
    fun addSpaceBetweenLatinAndChinese() {
        assertEquals(indent + "iPhone 很好用", Typesetter.format("iPhone很好用", all))
    }

    @Test
    fun keepExistingSpaces() {
        assertEquals(indent + "他 用 iPhone", Typesetter.format("他 用 iPhone", all))
    }

    @Test
    fun convertCommaNearChinese() {
        assertEquals(indent + "他说，好", Typesetter.format("他说,好", all))
    }

    @Test
    fun keepEnglishPunctuation() {
        assertEquals(indent + "hello, world", Typesetter.format("hello, world", all))
    }

    @Test
    fun keepDecimalPoint() {
        assertEquals(indent + "他拿了 3.14 元", Typesetter.format("他拿了3.14元", all))
    }

    @Test
    fun keepAbbreviationDot() {
        assertEquals(indent + "Mr. Smith 来了", Typesetter.format("Mr. Smith来了", all))
    }

    @Test
    fun convertQuestionAndExclamationNearChinese() {
        assertEquals(indent + "真的吗？好！", Typesetter.format("真的吗?好!", all))
    }

    @Test
    fun idempotent() {
        val once = Typesetter.format("他说,好\n\n\n他笑.", all)
        assertEquals(once, Typesetter.format(once, all))
    }

    @Test
    fun emptyStaysEmpty() {
        assertEquals("", Typesetter.format("", all))
    }
}
