package com.creativeworkbench.writer.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StyleSamplerTest {
    private val narrative = "雨停了。她站在巷口，看着积水里的天光一点点暗下去，手里的伞还滴着水，滴在鞋面上，凉得她缩了一下脚。".repeat(2)
    private val dialogue = "“你回来啦。”母亲从灶台边抬头，围裙上沾着面，声音却被抽油烟机盖住了一半，“锅里给你留了汤，先喝一口再上楼。”".repeat(2)

    @Test
    fun prefersNarrativeAndDialogue() {
        val picked = StyleSampler.pick(listOf(narrative, dialogue))
        assertTrue(picked.isNotEmpty())
        assertTrue(picked.size <= 3)
        assertTrue(picked.any { it.contains("“") })
    }

    @Test
    fun skipsShortParagraphsAndCapsLength() {
        val picked = StyleSampler.pick(listOf("太短", narrative, dialogue))
        assertTrue(picked.none { it == "太短" })
        assertTrue(picked.joinToString("").length <= 600)
    }

    @Test
    fun longParagraphsAreTrimmedNotDropped() {
        val long = narrative.repeat(6)
        val picked = StyleSampler.pick(listOf(long, dialogue.repeat(6)))
        assertTrue(picked.isNotEmpty())
        assertTrue(picked.all { it.length <= 260 })
        assertTrue(picked.joinToString("").length <= 600)
    }

    @Test
    fun deterministic() {
        assertEquals(StyleSampler.pick(listOf(narrative, dialogue)), StyleSampler.pick(listOf(narrative, dialogue)))
    }
}
