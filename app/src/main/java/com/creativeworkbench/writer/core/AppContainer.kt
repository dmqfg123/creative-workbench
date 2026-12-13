package com.creativeworkbench.writer.core

import android.content.Context
import com.creativeworkbench.writer.core.ai.AiConfigStore
import com.creativeworkbench.writer.core.ai.AiHistoryStore
import com.creativeworkbench.writer.core.backup.BackupService
import com.creativeworkbench.writer.core.data.ChapterFileStore
import com.creativeworkbench.writer.core.data.ChapterRepository
import com.creativeworkbench.writer.core.data.NoteRepository
import com.creativeworkbench.writer.core.data.VolumeRepository
import com.creativeworkbench.writer.core.data.ForeshadowingRepository
import com.creativeworkbench.writer.core.data.OutlineRepository
import com.creativeworkbench.writer.core.data.WorkbenchDatabase
import com.creativeworkbench.writer.core.settings.CheckReportStore
import com.creativeworkbench.writer.core.settings.EditorPositionStore
import com.creativeworkbench.writer.core.settings.SettingsRepository

class AppContainer(context: Context) {
    val database: WorkbenchDatabase = WorkbenchDatabase.create(context)
    val chapterFiles: ChapterFileStore = ChapterFileStore(context)
    val chapters: ChapterRepository = ChapterRepository(database, chapterFiles)
    val notes: NoteRepository = NoteRepository(database)
    val outline: OutlineRepository = OutlineRepository(database)
    val foreshadowing: ForeshadowingRepository = ForeshadowingRepository(database)
    val volumes: VolumeRepository = VolumeRepository(database)
    val aiConfig: AiConfigStore = AiConfigStore(context)
    val aiHistory: AiHistoryStore = AiHistoryStore(context)
    val settings: SettingsRepository = SettingsRepository(context)
    val positions: EditorPositionStore = EditorPositionStore(context)
    /** 最近一次「检查」的结果：按章落盘，关面板/换章/杀进程都还在。 */
    val checkReports: CheckReportStore = CheckReportStore(context)
    val backup: BackupService = BackupService(context, database, chapterFiles, aiHistory, settings, aiConfig, checkReports)
}
