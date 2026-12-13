package com.creativeworkbench.writer.core.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "works")
data class WorkEntity(
    @PrimaryKey val id: String,
    val title: String,
    val wordCount: Long = 0L,
    val chapterCount: Int = 0,
    val createdAt: Long,
    val updatedAt: Long,
    val lastOpenedAt: Long
)

@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = WorkEntity::class,
            parentColumns = ["id"],
            childColumns = ["workId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("workId"), Index("workId", "orderIndex")]
)
data class ChapterEntity(
    @PrimaryKey val id: String,
    val workId: String,
    val parentId: String? = null,
    val title: String,
    val orderIndex: Int,
    val wordCount: Long = 0L,
    val note: String = "",
    val summary: String? = null,
    val revision: Long = 0L,
    val updatedAt: Long,
    /** 所属卷（1.4.0 起）。null = 未分卷，老数据迁移后归入「第一卷」。 */
    val volumeId: String? = null
)

/** 卷：目录页的一级分组，不参与正文与注入（只影响组织与导出的卷标题）。 */
@Entity(tableName = "volumes", indices = [Index("workId")])
data class VolumeEntity(
    @PrimaryKey val id: String,
    val workId: String,
    val title: String,
    val orderIndex: Int
)

@Entity(tableName = "notes", indices = [Index("workId"), Index("kind")])
data class NoteEntity(
    @PrimaryKey val id: String,
    val workId: String?,
    val kind: String,
    val title: String,
    val aliases: String = "",
    val content: String = "",
    val tags: String = "",
    val aiReference: Boolean = false,
    val pinned: Boolean = false,
    /** 进 AI 上下文的方式：always 常驻 / auto 命中才进 / never 从不。 */
    @ColumnInfo(defaultValue = "auto")
    val injection: String = "auto",
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val sourceNoteId: String? = null,
    /**
     * 这条设定从哪一章开始生效（null = 全篇生效）。
     * 抄 Novelcrafter 的 Codex Progressions：写在某章里的设定增量，不该在更早的章节里出现。
     */
    val fromChapterId: String? = null,
    /** 提及排除词：逗号分隔，出现这些词不算命中（同名不同义，如"黎明"）。 */
    @ColumnInfo(defaultValue = "''")
    val exclusionWords: String = "",
    /** 字段级 AI 开关：被隐藏的字段名 JSON 数组，如 ["秘密","目标"]。 */
    @ColumnInfo(defaultValue = "''")
    val fieldHidden: String = ""
)

@Entity(tableName = "note_relations", indices = [Index("fromId"), Index("toId")])
data class NoteRelationEntity(
    @PrimaryKey val id: String,
    val fromId: String,
    val toId: String,
    /** 关系标签：盟友/敌对/持有/位于/父子… */
    val label: String = "",
    val createdAtMs: Long
)

/** 设定在某一章起的变化（Novelcrafter 的 Progressions）：只对该章及之后生效。 */
@Entity(tableName = "note_changes", indices = [Index("noteId"), Index("chapterId")])
data class NoteChangeEntity(
    @PrimaryKey val id: String,
    val noteId: String,
    val chapterId: String,
    /** add = 追加一条；replace = 用这条替换基础描述（取当前章之前最近一条）。 */
    val mode: String = "add",
    val text: String,
    val createdAtMs: Long
)

/**
 * 大纲节点：一部作品一条有序列表，可选绑定到某一章。
 * 不用树形父子关系：长篇写作里「卷-章-beat」三层在手机上根本点不动，
 * 扁平有序 + 章节绑定就够 AI 知道「这章该写什么、下一章往哪走」（见 参考/外部调研_笔记与大纲）。
 */
@Entity(tableName = "outline_nodes", indices = [Index("workId"), Index("chapterId")])
data class OutlineNodeEntity(
    @PrimaryKey val id: String,
    val workId: String,
    /** 绑定的章节；空 = 全书级/卷级节点，不绑定具体章。 */
    val chapterId: String? = null,
    val title: String,
    /** 这一段要写什么（剧情要点、冲突、结尾钩子）。 */
    val content: String = "",
    val orderIndex: Int,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    /**
     * 粒度（照 Manuskript「同一实体多粒度」的做法，不为每种粒度建表）：
     * 1=卷 2=章 3=场景 4=beat（空 = beat）。当前只用 beat。
     */
    val level: Int? = null,
    /** 这条预计写多少字；空 = 不设。一个 beat 约 500–800 字（Novelcrafter 口径）。 */
    val targetWords: Int? = null,
    /** setup / turn / reveal / payoff（可空），照 AI_NovelGenerator 的 beatRole。 */
    val beatRole: String? = null
)

/**
 * 伏笔账本（照 long-novel-writer 的 foreshadowing-ledger：伏笔不是标签，是有状态的账本）。
 * 状态：planted（埋了没动）/ reinforced（强化过）/ paid（已回收）/ abandoned（弃用）。
 * 大纲页会提示「未回收 N 条」，AI 生成时把未回收的伏笔带上。
 */
@Entity(tableName = "foreshadowing", indices = [Index("workId"), Index("plantedChapterId")])
data class ForeshadowingEntity(
    @PrimaryKey val id: String,
    val workId: String,
    val title: String,
    val detail: String = "",
    val plantedChapterId: String? = null,
    val dueChapterId: String? = null,
    val paidChapterId: String? = null,
    val status: String = "planted",
    val priority: Int = 1,
    /**
     * 证据锚：埋设时的原文引用（回收/强化时拿来核对，避免记忆漂移）。
     * 必须带 @ColumnInfo(defaultValue)：ALTER TABLE ADD COLUMN 的非空列必须有 SQL 默认值，
     * 而 Room 迁移校验要求实体的 defaultValue 与建表语句一致，否则 5→6 升级直接崩。
     */
    @ColumnInfo(defaultValue = "''")
    val evidenceText: String = "",
    /** 这段引用来自哪一章。 */
    val evidenceChapterId: String? = null,
    /** 取引用时那一章的 revision：章改过就能发现「证据已过期」。 */
    @ColumnInfo(defaultValue = "0")
    val evidenceRevision: Long = 0L
)

@Entity(tableName = "settings")
data class SettingEntity(
    @PrimaryKey val key: String,
    val value: String
)

@Entity(tableName = "snapshots", indices = [Index("chapterId")])
data class SnapshotEntity(
    @PrimaryKey val id: String,
    val chapterId: String,
    val createdAtMs: Long,
    val seq: Int,
    val path: String
)
