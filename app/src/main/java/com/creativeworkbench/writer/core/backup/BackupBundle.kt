package com.creativeworkbench.writer.core.backup

import com.creativeworkbench.writer.core.data.Block
import kotlinx.serialization.Serializable

@Serializable
data class BackupBundle(
    val schemaVersion: Int = 1,
    val appVersion: String,
    val exportedAt: Long,
    val works: List<WorkBackup> = emptyList(),
    val chapters: List<ChapterBackup> = emptyList(),
    /** 卷（1.4.0 起）。旧包无此字段 → 空，导入后按「第一卷」兜底。 */
    val volumes: List<VolumeBackup> = emptyList(),
    val notes: List<NoteBackup> = emptyList(),
    /** 大纲节点。0.13.3 起进备份：之前导出的旧包没有这个字段，恢复后大纲为空（不报错）。 */
    val outline: List<OutlineBackup> = emptyList(),
    /** 伏笔账本（0.14.0 起）。旧包无此字段，恢复后为空。 */
    val foreshadowing: List<ForeshadowingBackup> = emptyList(),
    /** 设定关系（1.1.0 起）。旧包无此字段 → 空。 */
    val noteRelations: List<NoteRelationBackup> = emptyList(),
    /** 设定章节变更（Progressions，1.1.0 起）。旧包无此字段 → 空。 */
    val noteChanges: List<NoteChangeBackup> = emptyList(),
    val aiHistory: List<String> = emptyList(),
    val settings: Map<String, String> = emptyMap(),
    /** 只有用户在导出时显式勾选「包含 API 密钥」才有值；默认不许带。 */
    val apiKey: String? = null
)

@Serializable
data class WorkBackup(
    val id: String,
    val title: String,
    val wordCount: Long,
    val chapterCount: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val lastOpenedAt: Long
)

@Serializable
data class ChapterBackup(
    val id: String,
    val workId: String,
    val parentId: String? = null,
    val title: String,
    val orderIndex: Int,
    val wordCount: Long,
    val note: String,
    val summary: String? = null,
    val revision: Long,
    val updatedAt: Long,
    val blocks: List<Block> = emptyList(),
    /** 所属卷（1.4.0 起）。旧包无此字段 → null。 */
    val volumeId: String? = null
)

@Serializable
data class VolumeBackup(
    val id: String,
    val workId: String,
    val title: String,
    val orderIndex: Int
)

@Serializable
data class NoteBackup(
    val id: String,
    val workId: String?,
    val kind: String,
    val title: String,
    val aliases: String,
    val content: String,
    val tags: String,
    val aiReference: Boolean,
    val pinned: Boolean,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val sourceNoteId: String? = null,
    val fromChapterId: String? = null,
    val injection: String = "auto",
    /** 提及排除词（1.4.0 起）。旧包无此字段 → 空。 */
    val exclusionWords: String = "",
    /** 字段级 AI 开关（1.4.0 起）。旧包无此字段 → 空。 */
    val fieldHidden: String = ""
)

@Serializable
data class NoteRelationBackup(
    val id: String,
    val fromId: String,
    val toId: String,
    val label: String = "",
    val createdAtMs: Long
)

@Serializable
data class NoteChangeBackup(
    val id: String,
    val noteId: String,
    val chapterId: String,
    val mode: String = "add",
    val text: String,
    val createdAtMs: Long
)

@Serializable
data class OutlineBackup(
    val id: String,
    val workId: String,
    val chapterId: String? = null,
    val title: String,
    val content: String = "",
    val orderIndex: Int,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val level: Int? = null,
    val targetWords: Int? = null,
    val beatRole: String? = null
)

@Serializable
data class ForeshadowingBackup(
    val id: String,
    val workId: String,
    val title: String,
    val detail: String = "",
    val plantedChapterId: String? = null,
    val dueChapterId: String? = null,
    val paidChapterId: String? = null,
    val status: String = "planted",
    val priority: Int = 1,
    /** 证据锚（1.2 起）。旧包无此字段 → 空证据、不过期判断。 */
    val evidenceText: String = "",
    val evidenceChapterId: String? = null,
    val evidenceRevision: Long = 0L
)

