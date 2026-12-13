package com.creativeworkbench.writer.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * DeepSeek 计价口径适配（2026-11 官方人民币价）。价格会变，这组测试钉住当前口径，
 * 换价时至少是有意识地改，而不是悄悄漂移。
 */
class DeepSeekPricingTest {

    @Test
    fun flashPeakRatesMatchOfficial() {
        val (hit, miss, out) = DeepSeekPricing.rates("deepseek-flash", peak = true)
        assertEquals(0.04, hit, 0.0001)
        assertEquals(2.0, miss, 0.0001)
        assertEquals(8.0, out, 0.0001)
    }

    @Test
    fun flashOffPeakIsHalfPrice() {
        val peak = DeepSeekPricing.rates("deepseek-flash", peak = true)
        val off = DeepSeekPricing.rates("deepseek-flash", peak = false)
        assertEquals(peak.first / 2, off.first, 0.0001)
        assertEquals(peak.second / 2, off.second, 0.0001)
        assertEquals(peak.third / 2, off.third, 0.0001)
    }

    @Test
    fun v4ProRatesAreHigher() {
        val (_, miss, out) = DeepSeekPricing.rates("deepseek-v4-pro", peak = true)
        assertEquals(9.0, miss, 0.0001)
        assertEquals(27.0, out, 0.0001)
    }

    @Test
    fun costComputedFromTokensAndRates() {
        // 100 万未命中输入 + 100 万输出，高峰 = 2 + 8 = 10 元
        val usage = AiUsage(cacheMissTokens = 1_000_000, completionTokens = 1_000_000)
        assertEquals(10.0, usage.estimatedCostCny("deepseek-flash", highPeak = true), 0.0001)
        // 缓存命中 100 万 = 0.04 元
        val cached = AiUsage(cacheHitTokens = 1_000_000)
        assertEquals(0.04, cached.estimatedCostCny("deepseek-flash", highPeak = true), 0.0001)
    }

    @Test
    fun peakHoursFollowBeijingWorkday() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"))
        cal.set(2026, 11, 14, 10, 0, 0) // 2026-12-14 周一 10:00 → 高峰
        cal.set(Calendar.MILLISECOND, 0)
        assertTrue(DeepSeekPricing.isPeakNow(cal.timeInMillis))
        cal.set(Calendar.HOUR_OF_DAY, 19) // 19:00 → 空闲
        assertTrue(!DeepSeekPricing.isPeakNow(cal.timeInMillis))
        cal.set(2026, 11, 13, 10, 0, 0) // 2026-12-13 周日 10:00 → 空闲
        assertTrue(!DeepSeekPricing.isPeakNow(cal.timeInMillis))
    }

    @Test
    fun usageAdditionIncludesReasoningTokens() {
        val sum = AiUsage(reasoningTokens = 100) + AiUsage(reasoningTokens = 250)
        assertEquals(350, sum!!.reasoningTokens)
    }
}
