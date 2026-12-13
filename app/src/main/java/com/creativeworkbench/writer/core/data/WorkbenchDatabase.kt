package com.creativeworkbench.writer.core.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        WorkEntity::class,
        ChapterEntity::class,
        NoteEntity::class,
        NoteRelationEntity::class,
        NoteChangeEntity::class,
        OutlineNodeEntity::class,
        ForeshadowingEntity::class,
        VolumeEntity::class,
        SettingEntity::class,
        SnapshotEntity::class
    ],
    version = 7,
    exportSchema = true
)
abstract class WorkbenchDatabase : RoomDatabase() {
    abstract fun workDao(): WorkDao
    abstract fun chapterDao(): ChapterDao
    abstract fun volumeDao(): VolumeDao
    abstract fun noteDao(): NoteDao
    abstract fun noteRelationDao(): NoteRelationDao
    abstract fun noteChangeDao(): NoteChangeDao
    abstract fun outlineDao(): OutlineDao
    abstract fun foreshadowingDao(): ForeshadowingDao
    abstract fun settingDao(): SettingDao
    abstract fun snapshotDao(): SnapshotDao

    companion object {
        fun create(context: Context): WorkbenchDatabase =
            // 不再使用 fallbackToDestructiveMigration：schema 升级必须显式写 Migration，
            // 否则宁可启动失败，也不能静默清库。v1 的 schema 已导出到 app/schemas/。
            Room.databaseBuilder(context.applicationContext, WorkbenchDatabase::class.java, "workbench.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                .build()

        /**
         * v2：新增大纲表。纯新增，不动既有列，老库升级不丢数据。
         * 建表语句与 Room 为 OutlineNodeEntity 生成的 SQL 逐字一致（含列顺序），
         * 否则 Room 打开时会报 schema 校验失败。
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `outline_nodes` (" +
                        "`id` TEXT NOT NULL, " +
                        "`workId` TEXT NOT NULL, " +
                        "`chapterId` TEXT, " +
                        "`title` TEXT NOT NULL, " +
                        "`content` TEXT NOT NULL, " +
                        "`orderIndex` INTEGER NOT NULL, " +
                        "`createdAtMs` INTEGER NOT NULL, " +
                        "`updatedAtMs` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_outline_nodes_workId` ON `outline_nodes` (`workId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_outline_nodes_chapterId` ON `outline_nodes` (`chapterId`)")
            }
        }

        /**
         * v3：大纲节点加粒度/目标字数/beat 角色（照 Manuskript 的多粒度字段），
         * 新增伏笔账本表（照 long-novel-writer 的 foreshadowing-ledger），
         * 笔记加「从哪一章开始生效」（抄 Novelcrafter 的 Codex Progressions）。
         * 新列全部可空：SQLite 的 ADD COLUMN 对 NOT NULL 要带默认值，
         * 与 Room 的 schema 校验容易打架，可空最省事。
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `outline_nodes` ADD COLUMN `level` INTEGER")
                db.execSQL("ALTER TABLE `outline_nodes` ADD COLUMN `targetWords` INTEGER")
                db.execSQL("ALTER TABLE `outline_nodes` ADD COLUMN `beatRole` TEXT")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `fromChapterId` TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `foreshadowing` (" +
                        "`id` TEXT NOT NULL, " +
                        "`workId` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`detail` TEXT NOT NULL, " +
                        "`plantedChapterId` TEXT, " +
                        "`dueChapterId` TEXT, " +
                        "`paidChapterId` TEXT, " +
                        "`status` TEXT NOT NULL, " +
                        "`priority` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_foreshadowing_workId` ON `foreshadowing` (`workId`)")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_foreshadowing_plantedChapterId` " +
                        "ON `foreshadowing` (`plantedChapterId`)"
                )
            }
        }

        /**
         * v4：模块体系删除（设定笔记并入内核，可关模块与 AI 动作包一起下线）。
         * 只删 modules 表；笔记数据本来就在 notes 表里，不迁移、不丢。
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `modules`")
            }
        }

        /**
         * v5：设定 2.0 —— 注入三档 + 关系表 + 章节变更（Progressions）。
         * notes 加 injection（默认 auto，旧 pinned=1 的迁移成 always）；
         * 两张新表只增，不动旧数据。
         */
        /**
         * v7：卷 + 提及排除词 + 字段级 AI 开关。
         * 三处都是纯新增；建表/加列语句与 Room 期望的 schema 逐字一致（含 DEFAULT），
         * 否则迁移校验会失败（1.2.0 的教训：@ColumnInfo(defaultValue) 必须与 SQL 默认值对齐）。
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `volumes` (" +
                        "`id` TEXT NOT NULL, `workId` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                        "`orderIndex` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_volumes_workId` ON `volumes` (`workId`)")
                db.execSQL("ALTER TABLE `chapters` ADD COLUMN `volumeId` TEXT")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `exclusionWords` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `fieldHidden` TEXT NOT NULL DEFAULT ''")
                // 老数据：每部作品建「第一卷」，所有章节归进去
                db.execSQL(
                    "INSERT OR IGNORE INTO `volumes` (`id`, `workId`, `title`, `orderIndex`) " +
                        "SELECT 'vol-' || `id`, `id`, '第一卷', 0 FROM `works`"
                )
                db.execSQL("UPDATE `chapters` SET `volumeId` = 'vol-' || `workId` WHERE `volumeId` IS NULL")
            }
        }

        /**
         * v6：伏笔证据锚 —— 原文引用 + 章节 + 取引用时的章节 revision。
         * 三列都只增，旧数据默认空/0（空证据不显示、不判过期）。
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `foreshadowing` ADD COLUMN `evidenceText` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `foreshadowing` ADD COLUMN `evidenceChapterId` TEXT")
                db.execSQL("ALTER TABLE `foreshadowing` ADD COLUMN `evidenceRevision` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `injection` TEXT NOT NULL DEFAULT 'auto'")
                db.execSQL("UPDATE `notes` SET `injection` = 'always' WHERE `pinned` = 1")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `note_relations` (" +
                        "`id` TEXT NOT NULL, `fromId` TEXT NOT NULL, `toId` TEXT NOT NULL, " +
                        "`label` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_note_relations_fromId` ON `note_relations` (`fromId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_note_relations_toId` ON `note_relations` (`toId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `note_changes` (" +
                        "`id` TEXT NOT NULL, `noteId` TEXT NOT NULL, `chapterId` TEXT NOT NULL, " +
                        "`mode` TEXT NOT NULL, `text` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_note_changes_noteId` ON `note_changes` (`noteId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_note_changes_chapterId` ON `note_changes` (`chapterId`)")
            }
        }
    }
}
