package com.creativeworkbench.writer.core.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class AiHistoryRecord(
    val id: String,
    val actionId: String,
    val actionName: String,
    val workId: String? = null,
    val chapterId: String? = null,
    val chapterRevision: Long = 0L,
    val contentHash: String = "",
    val model: String = "",
    val contextSummary: String = "",
    val resultKind: String = "text",
    val resultPreview: String = "",
    val resultText: String = "",
    val undoMode: String = "none",
    val undoBlockId: String? = null,
    val undoStart: Int = -1,
    val undoEnd: Int = -1,
    val undoBefore: String = "",
    val undoAfter: String = "",
    val undoIds: List<String> = emptyList(),
    val applied: Boolean = false,
    val createdAtMs: Long = 0L,
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val cacheHitTokens: Int = 0
)

/** AI 历史：本地 JSON，最多 200 条；不落盘完整 prompt。 */
class AiHistoryStore(context: Context) {
    private val file = File(context.filesDir, "workbench/ai-history.json")
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    suspend fun list(): List<AiHistoryRecord> = withContext(Dispatchers.IO) {
        mutex.withLock { read() }
    }

    suspend fun add(record: AiHistoryRecord) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = read().toMutableList()
            current.add(0, record)
            write(current.take(MAX_RECORDS))
        }
    }

    suspend fun replace(id: String, record: AiHistoryRecord) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = read().map { if (it.id == id) record else it }
            write(current)
        }
    }

    suspend fun markApplied(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = read().map { if (it.id == id) it.copy(applied = true) else it }
            write(current)
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        mutex.withLock { write(emptyList()) }
    }

    private fun read(): List<AiHistoryRecord> = runCatching {
        if (!file.exists()) return emptyList()
        json.decodeFromString<List<AiHistoryRecord>>(file.readText())
    }.getOrDefault(emptyList())

    private fun write(records: List<AiHistoryRecord>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        // 先写临时文件并 fsync，再原子替换；旧实现先删旧文件，rename 失败就把 200 条历史整份清掉
        java.io.FileOutputStream(tmp).use { out ->
            out.write(json.encodeToString(records).toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        if (tmp.renameTo(file)) return
        // 个别文件系统不支持覆盖重命名：备份旧的，换入新的，成功后再删备份
        val backup = File(file.parentFile, file.name + ".bak")
        if (file.exists() && !file.renameTo(backup)) {
            runCatching { file.delete() }
        }
        if (!tmp.renameTo(file)) {
            runCatching { backup.renameTo(file) }
            return
        }
        runCatching { backup.delete() }
    }

    private companion object {
        const val MAX_RECORDS = 200
    }
}
