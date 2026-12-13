package com.creativeworkbench.writer.core.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.UUID.randomUUID

/**
 * 卷：只用于目录组织与导出的卷标题，不参与正文、不参与 AI 上下文。
 * 手机上点到"卷"是为了 100 章以后还能翻，不是为了做树。
 */
class VolumeRepository(private val db: WorkbenchDatabase) {

    fun observe(workId: String): Flow<List<VolumeEntity>> = db.volumeDao().observeByWork(workId)

    suspend fun list(workId: String): List<VolumeEntity> = withContext(Dispatchers.IO) {
        db.volumeDao().listByWork(workId)
    }

    /** 没有卷时兜底建一个「第一卷」：新建作品、老库迁移后都靠它。 */
    suspend fun ensureDefault(workId: String): VolumeEntity = withContext(Dispatchers.IO) {
        db.volumeDao().listByWork(workId).firstOrNull()
            ?: VolumeEntity(id = "vol-" + workId, workId = workId, title = "第一卷", orderIndex = 0)
                .also { db.volumeDao().insert(it) }
    }

    suspend fun create(workId: String, title: String): VolumeEntity = withContext(Dispatchers.IO) {
        val order = (db.volumeDao().listByWork(workId).maxOfOrNull { it.orderIndex } ?: -1) + 1
        VolumeEntity(
            id = randomUUID().toString(),
            workId = workId,
            title = title.trim().ifEmpty { "新卷" },
            orderIndex = order
        ).also { db.volumeDao().insert(it) }
    }

    suspend fun rename(id: String, title: String) = withContext(Dispatchers.IO) {
        val volume = db.volumeDao().byId(id) ?: return@withContext
        db.volumeDao().insert(volume.copy(title = title.trim().ifEmpty { volume.title }))
    }

    /**
     * 删卷：把该卷的章节挪到剩下的第一本卷（没有就新建「第一卷」），不删任何章节。
     * 「删卷不删书」是铁律——用户删的是分组，不是正文。
     */
    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        val volume = db.volumeDao().byId(id) ?: return@withContext
        val all = db.volumeDao().listByWork(volume.workId)
        val fallback = all.firstOrNull { it.id != id }
            ?: VolumeEntity(id = "vol-" + volume.workId, workId = volume.workId, title = "第一卷", orderIndex = 0)
                .also { db.volumeDao().insert(it) }
        db.chapterDao().listByWork(volume.workId)
            .filter { it.volumeId == id }
            .forEach { db.chapterDao().update(it.copy(volumeId = fallback.id)) }
        db.volumeDao().delete(id)
    }

    /** 章节挪卷：只改分组，不动正文/修订号。 */
    suspend fun moveChapter(chapterId: String, volumeId: String) = withContext(Dispatchers.IO) {
        val chapter = db.chapterDao().byId(chapterId) ?: return@withContext
        db.chapterDao().update(chapter.copy(volumeId = volumeId))
    }
}
