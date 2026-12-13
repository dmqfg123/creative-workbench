package com.creativeworkbench.writer.core.settings

import android.content.Context
import com.creativeworkbench.writer.core.ai.AiIssue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.creativeworkbench.writer.core.ai.IssueStatus
import org.json.JSONArray
import org.json.JSONObject

/** 某一章最近一次「检查」的结果。 */
data class CheckReport(
    val chapterId: String,
    val issues: List<AiIssue>,
    val createdAtMs: Long
) {
    val openCount: Int get() = issues.count { it.status == IssueStatus.Open }
    val fixedCount: Int get() = issues.count { it.status == IssueStatus.Fixed }
}

/**
 * 检查结果按章落盘。
 *
 * 为什么不放 Room：这是「界面状态 + 一次调用的产物」，不该进表、进迁移、进备份；
 * 但**必须活过**关面板、换章、杀进程——用户为这次检查花了钱，回头看不到就是事故。
 *
 * 也抄了 Grammarly 的「问题清单是常驻的」：不随跳转消失，改到哪条哪条自己收敛。
 * 用 prefs 存 JSON：一章最多十几条，几十 KB，读写都在毫秒级。
 */
class CheckReportStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("check_reports", Context.MODE_PRIVATE)

    /**
     * 用 commit 而不是 apply：检查结果是花过钱的，进程被杀时 apply 的异步落盘会丢。
     * 放 IO 线程，避免主线程卡几毫秒。
     */
    suspend fun save(chapterId: String, issues: List<AiIssue>, atMs: Long = System.currentTimeMillis()): CheckReport =
        withContext(Dispatchers.IO) {
            prefs.edit()
                .putString(chapterId, CheckReportCodec.encode(issues))
                .putLong(chapterId + ":at", atMs)
                .commit()
            CheckReport(chapterId, issues, atMs)
        }

    fun load(chapterId: String): CheckReport? {
        val raw = prefs.getString(chapterId, null)?.takeIf { it.isNotBlank() } ?: return null
        val at = prefs.getLong(chapterId + ":at", 0L)
        val issues = runCatching { CheckReportCodec.decode(raw) }.getOrNull() ?: return null
        return CheckReport(chapterId, issues, at)
    }

    suspend fun clear(chapterId: String) = withContext(Dispatchers.IO) {
        prefs.edit().remove(chapterId).remove(chapterId + ":at").commit()
    }

    /** 清空/导入整包时用：报告按 chapterId 存，换库后旧报告会原地复活。 */
    suspend fun clearAll() = withContext(Dispatchers.IO) {
        prefs.edit().clear().commit()
        Unit
    }
}

/** JSON 编解码单独拎出来：不依赖 Android，单测能直接跑。 */
internal object CheckReportCodec {
    fun encode(issues: List<AiIssue>): String {
        val array = JSONArray()
        issues.forEach { issue ->
            array.put(
                JSONObject().apply {
                    put("blockId", issue.blockId)
                    put("excerpt", issue.excerpt)
                    put("severity", issue.severity)
                    put("message", issue.message)
                    put("suggestion", issue.suggestion)
                    put("advice", issue.advice)
                    put("category", issue.category)
                    put("status", issue.status.name)
                    put("matched", issue.matched)
                }
            )
        }
        return array.toString()
    }

    fun decode(raw: String): List<AiIssue> {
        val array = JSONArray(raw)
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            AiIssue(
                blockId = item.optString("blockId"),
                excerpt = item.optString("excerpt"),
                severity = item.optString("severity", "low"),
                message = item.optString("message"),
                suggestion = item.optString("suggestion"),
                advice = item.optString("advice"),
                category = item.optString("category"),
                status = runCatching {
                    IssueStatus.valueOf(item.optString("status", IssueStatus.Open.name))
                }.getOrDefault(IssueStatus.Open),
                matched = item.optBoolean("matched", true)
            )
        }
    }
}
