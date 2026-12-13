package com.creativeworkbench.writer.core.backup

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.creativeworkbench.writer.core.ai.AiHistoryStore
import com.creativeworkbench.writer.core.common.Breadcrumbs
import com.creativeworkbench.writer.core.data.Block
import com.creativeworkbench.writer.core.data.ChapterContent
import com.creativeworkbench.writer.core.data.ChapterEntity
import com.creativeworkbench.writer.core.data.ChapterFileStore
import com.creativeworkbench.writer.core.data.ForeshadowingEntity
import com.creativeworkbench.writer.core.data.NoteChangeEntity
import com.creativeworkbench.writer.core.data.NoteEntity
import com.creativeworkbench.writer.core.data.NoteRelationEntity
import com.creativeworkbench.writer.core.data.OutlineNodeEntity
import com.creativeworkbench.writer.core.data.WorkEntity
import com.creativeworkbench.writer.core.data.VolumeEntity
import com.creativeworkbench.writer.core.data.WriteGate
import com.creativeworkbench.writer.core.data.WorkbenchDatabase
import com.creativeworkbench.writer.core.settings.AppSettings
import androidx.room.withTransaction
import com.creativeworkbench.writer.core.ai.AiConfigStore
import com.creativeworkbench.writer.core.settings.CheckReportStore
import com.creativeworkbench.writer.core.settings.FontSizePreset
import com.creativeworkbench.writer.core.settings.SettingsRepository
import com.creativeworkbench.writer.core.settings.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

data class BackupPreview(
    val works: Int,
    val chapters: Int,
    val notes: Int,
    val exportedAt: Long,
    val outline: Int = 0
)

sealed interface ImportResult {
    data class Ok(val preview: BackupPreview) : ImportResult
    data class Error(val message: String) : ImportResult
}

/**
 * 备份与恢复：BackupBundle 是唯一格式。
 * 导入是整包替换，失败不动原数据；导入前先写一份本地备份。
 */
class BackupService(
    private val context: Context,
    private val db: WorkbenchDatabase,
    private val chapterFiles: ChapterFileStore,
    private val historyStore: AiHistoryStore,
    private val settings: SettingsRepository,
    private val aiConfig: AiConfigStore,
    private val checkReports: CheckReportStore
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
        // schemaVersion / apiKey 这类默认值也要显式写出来，方便以后按版本迁移
        encodeDefaults = true
    }

    suspend fun buildBundle(includeApiKey: Boolean = false): BackupBundle = withContext(Dispatchers.IO) {
        val works = db.workDao().observeAll().first()
        val chapters = mutableListOf<ChapterBackup>()
        works.forEach { work ->
            db.chapterDao().listByWork(work.id).forEach { chapter ->
                // 读不出来就中止导出：把坏章节静默存成空正文，等于用「看起来健康」的备份
                // 稀释掉一份还能救的旧备份，恢复后那一章就是空的。
                val blocks = try {
                    // 文件不存在也必须中止：空 blocks 会被写进备份，恢复时把正文覆盖成空章
                    // 主文件 + journal 回放：崩溃/保存冲突后最新正文只在 journal 里
                    val content = chapterFiles.readWithJournal(chapter.id)
                        ?: error("文件不存在")
                    content.blocks
                } catch (error: Exception) {
                    error(
                        "章节「" + chapter.title + "」的正文文件读不出来（" +
                            (error.message ?: "解析失败") + "），已中止备份，没有覆盖任何东西"
                    )
                }
                chapters.add(chapter.toBackup(blocks))
            }
        }
        val notes = db.noteDao().observeAll().first()
        val noteRelations = db.noteRelationDao().all()
        val noteChanges = db.noteChangeDao().all()
        val outline = db.outlineDao().listAll()
        val foreshadowing = db.foreshadowingDao().listAll()
        val history = historyStore.list()
        BackupBundle(
            schemaVersion = SCHEMA_VERSION,
            appVersion = com.creativeworkbench.writer.BuildConfig.VERSION_NAME,
            exportedAt = System.currentTimeMillis(),
            works = works.map { it.toBackup() },
            chapters = chapters,
            volumes = db.volumeDao().listAll().map { VolumeBackup(it.id, it.workId, it.title, it.orderIndex) },
            notes = notes.map { it.toBackup() },
            outline = outline.map { it.toBackup() },
            foreshadowing = foreshadowing.map { it.toBackup() },
            noteRelations = noteRelations.map { NoteRelationBackup(it.id, it.fromId, it.toId, it.label, it.createdAtMs) },
            noteChanges = noteChanges.map { NoteChangeBackup(it.id, it.noteId, it.chapterId, it.mode, it.text, it.createdAtMs) },
            aiHistory = history.map { json.encodeToString(AiHistoryBackup.serializer(), it.toBackup()) },
            settings = settings.settings.value.toMap(),
            apiKey = if (includeApiKey) aiConfig.apiKey().takeIf { it.isNotBlank() } else null
        )
    }

    suspend fun export(uri: Uri, gzip: Boolean = true, includeApiKey: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val bundle = buildBundle(includeApiKey)
            val text = json.encodeToString(BackupBundle.serializer(), bundle)
            // 顺手在 App 私有目录留一份：OEM 的文件选择器经常找不到刚导出的文件
            // （HyperOS 实测：Downloads 提供方不显示未进 MediaStore 文档索引的 .json.gz），
            // 用户要恢复时至少还能走「本机备份 → 恢复」。
            runCatching { writeLocalBackupText(text) }
            val stream = context.contentResolver.openOutputStream(uri)
                ?: error("无法写入文件")
            stream.use { out ->
                if (gzip) {
                    GZIPOutputStream(out).use { gz -> gz.write(text.toByteArray(Charsets.UTF_8)) }
                } else {
                    out.write(text.toByteArray(Charsets.UTF_8))
                }
            }
            text.length
        }
    }

    data class ImportedBackup(
        val bundle: BackupBundle?,
        val error: String?
    )

    /**
     * 备份文件读取上限。正常备份几十 MB 顶天；没有上限时 readBytes() 会把整个文件读进内存，
     * 选错一个几百 MB 的文件或遇到 gzip 炸弹就是 OOM 崩溃。解压后单独再限一次。
     */
    private fun readCapped(input: java.io.InputStream, limit: Long, what: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) {
                throw IllegalStateException(what + "超过 " + (limit / 1024 / 1024) + " MB，已中止（防止内存被撑爆）")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    /** 兼容两种文件：gzip 备份、纯 JSON。 */
    suspend fun readBackupFile(uri: Uri): ImportedBackup = withContext(Dispatchers.IO) {
        val (bundle, error) = readBundle(uri)
        ImportedBackup(bundle, error)
    }

    suspend fun readBundle(uri: Uri): Pair<BackupBundle?, String?> = withContext(Dispatchers.IO) {
        runCatching {
            val input: InputStream = context.contentResolver.openInputStream(uri)
                ?: return@runCatching null to "无法读取文件"
            val bytes = input.use { readCapped(it, 128L * 1024 * 1024, "备份文件") }
            val text = if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
                GZIPInputStream(bytes.inputStream()).use {
                    readCapped(it, 512L * 1024 * 1024, "解压后的备份").toString(Charsets.UTF_8)
                }
            } else {
                bytes.toString(Charsets.UTF_8)
            }
            val bundle = json.decodeFromString(BackupBundle.serializer(), text)
            if (bundle.schemaVersion > SCHEMA_VERSION) {
                null to "备份版本比当前 App 新（" + bundle.schemaVersion + "），请先升级 App"
            } else {
                bundle to null
            }
        }.getOrElse { error -> null to ("文件解析失败：" + (error.message ?: "格式不对")) }
    }

    suspend fun readLocalBackup(file: File): Pair<BackupBundle?, String?> = withContext(Dispatchers.IO) {
        runCatching {
            val text = GZIPInputStream(file.inputStream()).use {
                readCapped(it, 512L * 1024 * 1024, "本地备份解压后").toString(Charsets.UTF_8)
            }
            val bundle = json.decodeFromString(BackupBundle.serializer(), text)
            bundle to null
        }.getOrElse { error -> null to ("本地备份损坏：" + (error.message ?: "")) }
    }

    suspend fun importReplace(bundle: BackupBundle): ImportResult = withContext(Dispatchers.IO) {
        // 导入会整包换掉章节文件与数据库：必须和自动保存/journal 共用一把锁，
        // 否则编辑器在导入期间把旧正文写回去，或导入后 revision 恰好相同、旧正文覆盖整章（1.0.12 审计 P1）。
        WriteGate.mutex.withLock {
            val result = importReplaceLocked(bundle)
            // 代际号 +1：编辑器手里的正文属于上一套数据，保存时会被拒绝（SaveResult.Stale）。
            if (result is ImportResult.Ok) WriteGate.bumpEpoch()
            result
        }
    }

    private suspend fun importReplaceLocked(bundle: BackupBundle): ImportResult {
        return runCatching {
            // 先备份当前数据，失败就中止
            writeLocalBackup()

            // 0) 章节 id 必须是 UUID：它会直接拼进文件名，包里塞个 ../../x 就能写到目录外
            val badIds = bundle.chapters.filter {
                runCatching { UUID.fromString(it.id) }.isFailure
            }
            if (badIds.isNotEmpty()) {
                return ImportResult.Error("备份里有非法章节 id：" + badIds.take(3).joinToString("、") { it.id })
            }

            // 1) 章节正文先写 .import 暂存：这一步失败，数据库还没动，原数据完整
            bundle.chapters.forEach { chapter ->
                chapterFiles.writeImport(
                    ChapterContent(
                        chapterId = chapter.id,
                        revision = chapter.revision,
                        blocks = chapter.blocks.ifEmpty { listOf(Block(UUID.randomUUID().toString(), "")) },
                        updatedAt = chapter.updatedAt
                    )
                )
            }

            // 2) 预检：每一章都得有能解析的 .import。缺一章就整体中止，数据库一个字节都不动。
            val unreadable = bundle.chapters.filterNot { chapterFiles.hasReadableImport(it.id) }
            if (unreadable.isNotEmpty()) {
                chapterFiles.discardImports(bundle.chapters.map { it.id })
                return ImportResult.Error(
                    "备份里有 " + unreadable.size + " 章正文不完整（" + unreadable.take(3).joinToString("、") { it.title } +
                        "），已中止导入，原数据没有被改动"
                )
            }

            // 3) 先把暂存文件换名成正式文件，再提交数据库。
            //    反过来的话，换名失败会留下「DB 有这一章、正文还在 .import」——下次打开会被当成空章。
            val commitFailure = ImportCommitGuard<String>(
                commit = { chapterFiles.commitImport(it) },
                rollback = { chapterFiles.rollbackImport(it) },
                discard = { chapterFiles.discardImports(it) }
            ).commitAll(bundle.chapters.map { it.id })
            if (commitFailure != null) {
                return ImportResult.Error(
                    "章节文件换名失败：" + (commitFailure.message ?: "磁盘错误") +
                        "；已回滚，数据库未改动"
                )
            }

            // 4) 数据库整包替换在一个事务里：任一条失败自动回滚。
            //    事务失败时，文件已经换成新的了 —— 用 commitImport 留下的 .bak 整章回滚。
            val transactionFailure = runCatching {
                db.withTransaction {
                db.noteDao().deleteAll()
                db.noteRelationDao().deleteAll()
                db.noteChangeDao().deleteAll()
                db.outlineDao().deleteAll()
                db.foreshadowingDao().deleteAll()
                db.chapterDao().deleteAll()
                db.volumeDao().deleteAll()
                db.workDao().deleteAll()
                bundle.works.forEach { work ->
                    db.workDao().insert(
                        WorkEntity(
                            id = work.id,
                            title = work.title,
                            wordCount = work.wordCount,
                            chapterCount = work.chapterCount,
                            createdAt = work.createdAt,
                            updatedAt = work.updatedAt,
                            lastOpenedAt = work.lastOpenedAt
                        )
                    )
                }
                // 卷要先于章节插入：章节带 volumeId，先插章节会让卷标题暂时找不到
                val volumeWorkIds = bundle.works.map { it.id }.toSet()
                bundle.volumes.filter { it.workId in volumeWorkIds }.forEach { volume ->
                    db.volumeDao().insert(
                        VolumeEntity(
                            id = volume.id,
                            workId = volume.workId,
                            title = volume.title,
                            orderIndex = volume.orderIndex
                        )
                    )
                }
                bundle.chapters.forEach { chapter ->
                    db.chapterDao().insert(
                        ChapterEntity(
                            id = chapter.id,
                            workId = chapter.workId,
                            parentId = chapter.parentId,
                            title = chapter.title,
                            orderIndex = chapter.orderIndex,
                            wordCount = chapter.wordCount,
                            note = chapter.note,
                            summary = chapter.summary,
                            revision = chapter.revision,
                            updatedAt = chapter.updatedAt,
                            volumeId = chapter.volumeId
                        )
                    )
                }
                bundle.notes.forEach { note ->
                    db.noteDao().insert(
                        NoteEntity(
                            id = note.id,
                            workId = note.workId,
                            kind = note.kind,
                            title = note.title,
                            aliases = note.aliases,
                            content = note.content,
                            tags = note.tags,
                            aiReference = note.aiReference,
                            pinned = note.pinned,
                            createdAtMs = note.createdAtMs,
                            updatedAtMs = note.updatedAtMs,
                            sourceNoteId = note.sourceNoteId,
                            fromChapterId = note.fromChapterId,
                            injection = note.injection,
                            exclusionWords = note.exclusionWords,
                            fieldHidden = note.fieldHidden
                        )
                    )
                }
                // 关系/章节变更：只恢复「两端笔记都在」的关系，避免孤儿
                val noteIds = bundle.notes.map { it.id }.toSet()
                bundle.noteRelations
                    .filter { it.fromId in noteIds && it.toId in noteIds }
                    .forEach { relation ->
                        db.noteRelationDao().insert(
                            NoteRelationEntity(
                                id = relation.id,
                                fromId = relation.fromId,
                                toId = relation.toId,
                                label = relation.label,
                                createdAtMs = relation.createdAtMs
                            )
                        )
                    }
                bundle.noteChanges
                    .filter { it.noteId in noteIds }
                    .forEach { change ->
                        db.noteChangeDao().insert(
                            NoteChangeEntity(
                                id = change.id,
                                noteId = change.noteId,
                                chapterId = change.chapterId,
                                mode = change.mode,
                                text = change.text,
                                createdAtMs = change.createdAtMs
                            )
                        )
                    }
                // 大纲：只恢复「作品还在」的节点，避免旧包里出现挂空作品的孤儿
                val workIds = bundle.works.map { it.id }.toSet()
                bundle.outline.filter { it.workId in workIds }.forEach { node ->
                    db.outlineDao().insert(
                        OutlineNodeEntity(
                            id = node.id,
                            workId = node.workId,
                            chapterId = node.chapterId,
                            title = node.title,
                            content = node.content,
                            orderIndex = node.orderIndex,
                            createdAtMs = node.createdAtMs,
                            updatedAtMs = node.updatedAtMs,
                            level = node.level,
                            targetWords = node.targetWords,
                            beatRole = node.beatRole
                        )
                    )
                }
                bundle.foreshadowing.filter { it.workId in workIds }.forEach { item ->
                    db.foreshadowingDao().insert(
                        ForeshadowingEntity(
                            id = item.id,
                            workId = item.workId,
                            title = item.title,
                            detail = item.detail,
                            plantedChapterId = item.plantedChapterId,
                            dueChapterId = item.dueChapterId,
                            paidChapterId = item.paidChapterId,
                            status = item.status,
                            priority = item.priority,
                            evidenceText = item.evidenceText,
                            evidenceChapterId = item.evidenceChapterId,
                            evidenceRevision = item.evidenceRevision
                        )
                    )
                }
            }
            }.exceptionOrNull()
            if (transactionFailure != null) {
                chapterFiles.rollbackImport(bundle.chapters.map { it.id })
                return ImportResult.Error(
                    "数据库写入失败：" + (transactionFailure.message ?: "未知错误") +
                        "；章节文件已回滚到导入前，原数据未被覆盖"
                )
            }

            // 4.5) 事务成功后才清旧 journal。
            // journal 回放不看 revision，旧记录会把刚恢复的正文一段段改回去（表现为"恢复成功但打开还是老内容"）。
            // 清早了不行：事务失败回滚时 .bak 只恢复主文件，journal 一清，导入前的未落盘编辑就彻底没了。
            bundle.chapters.forEach { chapterFiles.clearJournal(it.id) }

            chapterFiles.deleteOtherThan(bundle.chapters.map { it.id }.toSet())

            // 5) 设置与密钥（密钥只有导出时勾选过才在包里）
            bundle.settings["theme"]?.let { name ->
                runCatching { settings.setTheme(ThemeMode.valueOf(name)) }
            }
            bundle.settings["font_size"]?.let { name ->
                runCatching { settings.setFontSize(FontSizePreset.valueOf(name)) }
            }
            // 导出里有这两个键，恢复时也得写回去，否则换机后静默回默认值
            bundle.settings["allow_cleartext_http"]?.let { settings.setAllowCleartextHttp(it.toBoolean()) }
            bundle.apiKey?.takeIf { it.isNotBlank() }?.let { aiConfig.saveApiKey(it) }
            // 清掉被替换章节的旧检查报告：chapterId 不变，不清的话导入后旧清单会原地复活
            bundle.chapters.forEach { runCatching { checkReports.clear(it.id) } }

            ImportResult.Ok(
                BackupPreview(
                    works = bundle.works.size,
                    chapters = bundle.chapters.size,
                    notes = bundle.notes.size,
                    exportedAt = bundle.exportedAt,
                    outline = bundle.outline.size
                )
            )
        }.getOrElse { error -> ImportResult.Error("导入失败：" + (error.message ?: "未知错误")) }
    }

    /** 每天一份到 Download/雨刮模拟器备份/，不需要用户选目录。 */
    suspend fun writeDailyPublicBackup(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            writeDailyPublicBackupText(json.encodeToString(BackupBundle.serializer(), buildBundle()))
        }
    }

    private fun writeDailyPublicBackupText(text: String): String {
        val bytes = java.io.ByteArrayOutputStream().use { out ->
            GZIPOutputStream(out).use { it.write(text.toByteArray(Charsets.UTF_8)) }
            out.toByteArray()
        }
        val name = "雨刮模拟器备份-" +
            SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(Date()) + ".json.gz"
        PublicBackupStore.write(context, name, bytes).getOrThrow()
        settings.markSafBackup(System.currentTimeMillis())
        return name
    }

    suspend fun autoDailyPublicBackupIfNeeded() = withContext(Dispatchers.IO) {
        val last = settings.settings.value.lastSafBackupAt ?: 0L
        if (last > 0L && isSameDay(last, System.currentTimeMillis())) return@withContext
        runCatching { writeDailyPublicBackup() }
    }

    /**
     * 启动时的自动备份：**整个备份只构建一次**，本机与 Download 两处复用同一份文本。
     * 之前两个 ifNeeded 各构建一次（各读一遍全部章节文件 + 各压一次 gzip），
     * 30 章 29 万字的库上等于白干一倍活。
     */
    suspend fun autoBackupOnStart() = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val needLocal = (settings.settings.value.lastBackupAt ?: 0L).let { it <= 0L || !isSameDay(it, now) }
        val needPublic = (settings.settings.value.lastSafBackupAt ?: 0L).let { it <= 0L || !isSameDay(it, now) }
        if (!needLocal && !needPublic) return@withContext
        runCatching {
            val text = json.encodeToString(BackupBundle.serializer(), buildBundle())
            if (needLocal) {
                val hash = sha256(text)
                val stampFile = File(context.filesDir, "workbench/backups/.last-hash")
                val previous = runCatching { stampFile.readText().trim() }.getOrNull()
                if (previous == hash) {
                    settings.markBackup(now)
                } else {
                    writeLocalBackupText(text)
                    stampFile.parentFile?.mkdirs()
                    runCatching { stampFile.writeText(hash) }
                }
            }
            if (needPublic) {
                runCatching { writeDailyPublicBackupText(text) }
                    .onFailure { Breadcrumbs.record("每日外部备份失败：" + (it.message ?: it.javaClass.simpleName)) }
            }
        }.onFailure { error ->
            // 不打扰用户，但要在崩溃日志里留痕：备份长期失败，用户到恢复那天才会发现
            Breadcrumbs.record("启动备份失败：" + (error.message ?: error.javaClass.simpleName))
        }
    }

    /**
     * 每次启动检查：同一天没备份就写一份；内容哈希和上次一样就跳过，不白写盘。
     * 失败不打扰用户。
     */
    suspend fun autoBackupIfNeeded() = withContext(Dispatchers.IO) {
        val last = settings.settings.value.lastBackupAt ?: 0L
        if (last > 0L && isSameDay(last, System.currentTimeMillis())) return@withContext
        runCatching {
            val text = json.encodeToString(BackupBundle.serializer(), buildBundle())
            val hash = sha256(text)
            val stampFile = File(context.filesDir, "workbench/backups/.last-hash")
            val previous = runCatching { stampFile.readText().trim() }.getOrNull()
            if (previous == hash) {
                settings.markBackup(System.currentTimeMillis())
                return@runCatching
            }
            val file = writeLocalBackupText(text)
            stampFile.parentFile?.mkdirs()
            runCatching { stampFile.writeText(hash) }
            file
        }
    }

    private fun sha256(text: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        return digest.digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    private fun isSameDay(first: Long, second: Long): Boolean {
        val a = java.util.Calendar.getInstance()
        val b = java.util.Calendar.getInstance()
        a.timeInMillis = first
        b.timeInMillis = second
        return a.get(java.util.Calendar.YEAR) == b.get(java.util.Calendar.YEAR) &&
            a.get(java.util.Calendar.DAY_OF_YEAR) == b.get(java.util.Calendar.DAY_OF_YEAR)
    }

    suspend fun writeLocalBackup(): File = withContext(Dispatchers.IO) {
        writeLocalBackupText(json.encodeToString(BackupBundle.serializer(), buildBundle()))
    }

    private fun writeLocalBackupText(text: String): File {
        val dir = File(context.filesDir, "workbench/backups").apply { mkdirs() }
        val name = "auto-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(Date()) + ".json.gz"
        val file = File(dir, name)
        // 先写 .tmp 再改名并 fsync：掉电留下一个截断的 .gz，读取侧会把它当「最新一份」，
        // 反过来把还能解开的三份旧备份挤掉。
        val tmp = File(dir, name + ".tmp")
        FileOutputStream(tmp).use { out ->
            val gz = GZIPOutputStream(out)
            gz.write(text.toByteArray(Charsets.UTF_8))
            gz.finish()
            out.flush()
            out.fd.sync()
        }
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
        dir.listFiles()?.filter { it.name.endsWith(".tmp") }?.forEach { runCatching { it.delete() } }
        // 只留最近 3 份
        dir.listFiles()?.filter { it.name.endsWith(".json.gz") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(3)
            ?.forEach { runCatching { it.delete() } }
        settings.markBackup(System.currentTimeMillis())
        return file
    }

    fun localBackups(): List<File> {
        val dir = File(context.filesDir, "workbench/backups")
        return dir.listFiles()?.filter { it.name.endsWith(".json.gz") }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
    }

    suspend fun exportWork(workId: String, markdown: Boolean, uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val work = db.workDao().byId(workId) ?: error("作品不存在")
            val chapters = db.chapterDao().listByWork(workId)
            val builder = StringBuilder()
            if (markdown) {
                builder.append("# ").append(work.title).append("\n\n")
                chapters.forEach { chapter ->
                    builder.append("## ").append(chapter.title).append("\n\n")
                    runCatching { chapterFiles.readWithJournal(chapter.id) }
                        .getOrNull()
                        ?.blocks
                        ?.forEach { block ->
                            if (block.text.isNotBlank()) builder.append(block.text).append("\n\n")
                        }
                }
            } else {
                builder.append(work.title).append("\n\n")
                chapters.forEach { chapter ->
                    builder.append(chapter.title).append("\n\n")
                    runCatching { chapterFiles.readWithJournal(chapter.id) }
                        .getOrNull()
                        ?.blocks
                        ?.forEach { block ->
                            if (block.text.isNotBlank()) builder.append(block.text).append("\n\n")
                        }
                }
            }
            context.contentResolver.openOutputStream(uri)?.use { out: OutputStream ->
                out.write(builder.toString().toByteArray(Charsets.UTF_8))
            } ?: error("无法写入文件")
            builder.length
        }
    }

    suspend fun clearAll(): Result<Unit> = withContext(Dispatchers.IO) {
        WriteGate.mutex.withLock {
        val result = runCatching {
            writeLocalBackup()
            db.workDao().observeAll().first().forEach { work ->
                // 先删正文文件（.json/.bak/.journal/.json.import 与快照目录）再删 DB 行，
                // 否则「已清空」只是把入口藏起来，正文还躺在 filesDir 里。
                db.chapterDao().listByWork(work.id).forEach { chapter ->
                    chapterFiles.delete(chapter.id)
                    chapterFiles.deleteSnapshots(chapter.id)
                }
                db.workDao().delete(work.id)
            }
            chapterFiles.deleteOtherThan(emptySet())
            // 快照根目录也要整棵删：只删章节文件会留下 snapshots/<id>/ 空目录与残留
            chapterFiles.deleteAllSnapshots()
            db.snapshotDao().deleteAll()
            db.noteDao().deleteAll()
            db.noteRelationDao().deleteAll()
            db.noteChangeDao().deleteAll()
            db.outlineDao().deleteAll()
            // 以前漏了伏笔表：清空后「未回收伏笔」还会从幽灵数据里冒出来
            db.foreshadowingDao().deleteAll()
            historyStore.clear()
            checkReports.clearAll()
        }
        // 清空也要换代：编辑器里的旧正文不能再落进空库/新库
        if (result.isSuccess) WriteGate.bumpEpoch()
        result
        }
    }

    private fun WorkEntity.toBackup() = WorkBackup(
        id, title, wordCount, chapterCount, createdAt, updatedAt, lastOpenedAt
    )

    private fun ChapterEntity.toBackup(blocks: List<Block>) = ChapterBackup(
        id = id,
        workId = workId,
        parentId = parentId,
        title = title,
        orderIndex = orderIndex,
        wordCount = wordCount,
        note = note,
        summary = summary,
        revision = revision,
        updatedAt = updatedAt,
        blocks = blocks,
        volumeId = volumeId
    )

    private fun OutlineNodeEntity.toBackup() = OutlineBackup(
        id = id,
        workId = workId,
        chapterId = chapterId,
        title = title,
        content = content,
        orderIndex = orderIndex,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        level = level,
        targetWords = targetWords,
        beatRole = beatRole
    )

    private fun ForeshadowingEntity.toBackup() = ForeshadowingBackup(
        id = id,
        workId = workId,
        title = title,
        detail = detail,
        plantedChapterId = plantedChapterId,
        dueChapterId = dueChapterId,
        paidChapterId = paidChapterId,
        status = status,
        priority = priority,
        evidenceText = evidenceText,
        evidenceChapterId = evidenceChapterId,
        evidenceRevision = evidenceRevision
    )

    private fun NoteEntity.toBackup() = NoteBackup(
        id = id,
        workId = workId,
        kind = kind,
        title = title,
        aliases = aliases,
        content = content,
        tags = tags,
        aiReference = aiReference,
        pinned = pinned,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        sourceNoteId = sourceNoteId,
        fromChapterId = fromChapterId,
        injection = injection,
        exclusionWords = exclusionWords,
        fieldHidden = fieldHidden
    )

    private fun AppSettings.toMap(): Map<String, String> = mapOf(
        "theme" to theme.name,
        "font_size" to fontSize.name,
        "allow_cleartext_http" to allowCleartextHttp.toString()
    )

    private companion object {
        const val SCHEMA_VERSION = 1
    }
}

@kotlinx.serialization.Serializable
data class AiHistoryBackup(
    val id: String,
    val actionId: String,
    val actionName: String,
    val contextSummary: String,
    val resultPreview: String,
    val applied: Boolean,
    val createdAtMs: Long
)

private fun com.creativeworkbench.writer.core.ai.AiHistoryRecord.toBackup() = AiHistoryBackup(
    id = id,
    actionId = actionId,
    actionName = actionName,
    contextSummary = contextSummary,
    resultPreview = resultPreview,
    applied = applied,
    createdAtMs = createdAtMs
)