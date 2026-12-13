package com.creativeworkbench.writer.core.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * 笔记只有一张表，六种 kind 都是它的视图。
 * 设定类（character / world）必须带 workId；素材类可以只有当前作品。
 */
class NoteRepository(private val db: WorkbenchDatabase) {
    fun observeAll(): Flow<List<NoteEntity>> = db.noteDao().observeAll()

    suspend fun byId(id: String): NoteEntity? = withContext(Dispatchers.IO) { db.noteDao().byId(id) }

    suspend fun count(): Int = withContext(Dispatchers.IO) { db.noteDao().count() }

    suspend fun upsert(note: NoteEntity) = withContext(Dispatchers.IO) { db.noteDao().insert(note) }

    suspend fun setPinned(id: String, pinned: Boolean) = withContext(Dispatchers.IO) {
        db.noteDao().setPinned(id, pinned, System.currentTimeMillis())
    }

    suspend fun setAiReference(id: String, value: Boolean) = withContext(Dispatchers.IO) {
        db.noteDao().setAiReference(id, value, System.currentTimeMillis())
    }

    /** 注入三档：always / auto / never。 */
    suspend fun setInjection(id: String, value: String) = withContext(Dispatchers.IO) {
        db.noteDao().setInjection(id, value, System.currentTimeMillis())
    }

    suspend fun relationsFor(noteId: String): List<NoteRelationEntity> = withContext(Dispatchers.IO) {
        db.noteRelationDao().forNote(noteId)
    }

    suspend fun allRelations(): List<NoteRelationEntity> = withContext(Dispatchers.IO) {
        db.noteRelationDao().all()
    }

    suspend fun upsertRelation(relation: NoteRelationEntity) = withContext(Dispatchers.IO) {
        db.noteRelationDao().insert(relation)
    }

    suspend fun deleteRelation(id: String) = withContext(Dispatchers.IO) {
        db.noteRelationDao().delete(id)
    }

    suspend fun changesFor(noteId: String): List<NoteChangeEntity> = withContext(Dispatchers.IO) {
        db.noteChangeDao().forNote(noteId)
    }

    suspend fun allChanges(): List<NoteChangeEntity> = withContext(Dispatchers.IO) {
        db.noteChangeDao().all()
    }

    suspend fun upsertChange(change: NoteChangeEntity) = withContext(Dispatchers.IO) {
        db.noteChangeDao().insert(change)
    }

    suspend fun deleteChange(id: String) = withContext(Dispatchers.IO) {
        db.noteChangeDao().delete(id)
    }

    suspend fun deleteChangesForChapter(chapterId: String) = withContext(Dispatchers.IO) {
        db.noteChangeDao().deleteForChapter(chapterId)
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        db.noteRelationDao().deleteForNote(id)
        db.noteChangeDao().deleteForNote(id)
        db.noteDao().delete(id)
    }

    /** 批量删除（笔记多选/按日期整组删）。一次 SQL，不做 N 次单删。 */
    suspend fun deleteAll(ids: Collection<String>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        ids.forEach { id ->
            db.noteRelationDao().deleteForNote(id)
            db.noteChangeDao().deleteForNote(id)
        }
        ids.chunked(400).forEach { db.noteDao().deleteByIds(it) }
    }

    /** 一次性取全部笔记（AI 装配上下文用，不走 Flow）。 */
    suspend fun allOnce(): List<NoteEntity> = withContext(Dispatchers.IO) { db.noteDao().listAll() }

    suspend fun replaceAll(notes: List<NoteEntity>) = withContext(Dispatchers.IO) {
        db.noteDao().deleteAll()
        db.noteRelationDao().deleteAll()
        db.noteChangeDao().deleteAll()
        notes.forEach { db.noteDao().insert(it) }
    }
}

object NoteKind {
    const val CHARACTER = "character"
    const val WORLD = "world"
    const val LOCATION = "location"
    const val ITEM = "item"
    const val ORGANIZATION = "org"
    const val IDEA = "idea"
    const val FRAGMENT = "fragment"
    const val DIALOGUE = "dialogue"
    const val MEMO = "memo"

    val all = listOf(CHARACTER, WORLD, LOCATION, ITEM, ORGANIZATION, IDEA, FRAGMENT, DIALOGUE, MEMO)
    val setting = listOf(CHARACTER, WORLD, LOCATION, ITEM, ORGANIZATION)
    val material = listOf(IDEA, FRAGMENT, DIALOGUE)
    val quick = listOf(MEMO, IDEA, FRAGMENT, DIALOGUE)

    fun label(kind: String): String = when (kind) {
        CHARACTER -> "人物"
        WORLD -> "世界观"
        LOCATION -> "地点"
        ITEM -> "物品"
        ORGANIZATION -> "组织"
        IDEA -> "灵感"
        FRAGMENT -> "片段"
        DIALOGUE -> "对白"
        MEMO -> "备忘"
        else -> kind
    }

    /** 设定类必须挂在作品上；其它类型可以为空（跨作品可见）。 */
    fun requiresWork(kind: String): Boolean = setting.contains(kind)
}
