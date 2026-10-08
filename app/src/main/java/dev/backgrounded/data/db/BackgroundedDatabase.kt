package dev.backgrounded.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        AlbumEntity::class,
        BackgroundEntity::class,
        BackgroundPairEntity::class,
        BackgroundFramingEntity::class,
        HistoryEntity::class,
        LinkedFolderEntity::class,
        ManagedSourceEntity::class,
        EncryptedAssetEntity::class,
        ScanDocumentEntity::class,
        OperationJournalEntity::class,
        PlaybackCommitEntity::class,
    ],
    version = 14,
    exportSchema = true,
)
abstract class BackgroundedDatabase : RoomDatabase() {
    abstract fun albumDao(): AlbumDao

    abstract fun backgroundDao(): BackgroundDao

    abstract fun pairDao(): BackgroundPairDao

    abstract fun framingDao(): FramingDao

    abstract fun historyDao(): HistoryDao

    abstract fun linkedFolderDao(): LinkedFolderDao

    abstract fun managedSourceDao(): ManagedSourceDao

    abstract fun encryptedAssetDao(): EncryptedAssetDao

    abstract fun hardeningDao(): HardeningDao

    companion object {
        val MIGRATION_13_14 =
            object : Migration(13, 14) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `albums` ADD COLUMN `slideSecondsPerScreen` REAL NOT NULL DEFAULT 108.0")
                    db.execSQL("ALTER TABLE `albums` ADD COLUMN `slideAdvanceOnEnd` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL(
                        "UPDATE `albums` SET `slideSecondsPerScreen` = " +
                            "MAX(1.0, MIN(3600.0, 1080.0 / MAX(0.1, `slideSpeedPxPerSecond`)))",
                    )
                    db.execSQL("ALTER TABLE `background_framings` ADD COLUMN `slideModeOverride` TEXT")
                    db.execSQL("ALTER TABLE `background_framings` ADD COLUMN `slideSecondsPerScreen` REAL")
                    db.execSQL(
                        "ALTER TABLE `background_framings` ADD COLUMN `slideStartFraction` REAL NOT NULL DEFAULT 0.0",
                    )
                    db.execSQL(
                        "ALTER TABLE `background_framings` ADD COLUMN `slideEndFraction` REAL NOT NULL DEFAULT 1.0",
                    )
                    db.execSQL(
                        "ALTER TABLE `background_framings` ADD COLUMN " +
                            "`slideReservedFraction` REAL NOT NULL DEFAULT 0.25",
                    )
                    db.execSQL(
                        "UPDATE `background_framings` SET " +
                            "`slideStartFraction` = MAX(0.0, MIN(0.95, `scrollStartFraction`)), " +
                            "`slideEndFraction` = MIN(1.0, MAX(" +
                            "MAX(0.0, MIN(0.95, `scrollStartFraction`)) + 0.05, " +
                            "`scrollStartFraction` + `scrollSpanFraction`))",
                    )
                }
            }

        val MIGRATION_12_13 =
            object : Migration(12, 13) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `scan_documents` (`folderId` INTEGER NOT NULL, " +
                            "`documentId` TEXT NOT NULL, `size` INTEGER NOT NULL, `modifiedAt` INTEGER NOT " +
                            "NULL, `status` TEXT NOT NULL, PRIMARY KEY(`folderId`, `documentId`))",
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `operation_journal` (`id` TEXT NOT NULL, `kind` TEXT " +
                            "NOT NULL, `stage` TEXT NOT NULL, `assetId` INTEGER, `sourceRef` TEXT NOT NULL, " +
                            "`destinationRef` TEXT NOT NULL, `sha256` TEXT, `wrappedKey` BLOB, `keyNonce` " +
                            "BLOB, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_operation_journal_assetId` " +
                            "ON `operation_journal` (`assetId`)",
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `playback_commit` (`id` INTEGER NOT NULL, `albumId` " +
                            "INTEGER, `pairId` INTEGER, `changedAt` INTEGER NOT NULL, `paused` INTEGER NOT " +
                            "NULL, `unlockCommit` TEXT, PRIMARY KEY(`id`))",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_history_albumId_appliedAt_id` ON `history` " +
                            "(`albumId`, `appliedAt`, `id`)",
                    )
                }
            }

        val MIGRATION_1_2 =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `backgrounds_new` ( " +
                            "`id` INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,  " +
                            "`albumId` INTEGER NOT NULL,  " +
                            "`sourceType` TEXT NOT NULL,  " +
                            "`storageRef` TEXT NOT NULL,  " +
                            "`displayName` TEXT NOT NULL,  " +
                            "`sha256` TEXT,  " +
                            "`width` INTEGER NOT NULL,  " +
                            "`height` INTEGER NOT NULL,  " +
                            "`dimForLock` INTEGER NOT NULL,  " +
                            "`sortIndex` INTEGER NOT NULL,  " +
                            "`addedAt` INTEGER NOT NULL,  " +
                            "FOREIGN KEY(`albumId`) REFERENCES `albums`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                    )
                    db.execSQL(
                        "INSERT INTO `backgrounds_new`  " +
                            "(`id`, `albumId`, `sourceType`, `storageRef`, `displayName`, `sha256`,  " +
                            "`width`, `height`, `dimForLock`, `sortIndex`, `addedAt`)  " +
                            "SELECT `id`, `albumId`, `sourceType`, `storageRef`, `displayName`, `sha256`,  " +
                            "`width`, `height`, `dimForLock`, `sortIndex`, `addedAt` FROM `backgrounds`",
                    )
                    db.execSQL("ALTER TABLE `backgrounds` RENAME TO `backgrounds_old`")
                    db.execSQL("ALTER TABLE `backgrounds_new` RENAME TO `backgrounds`")
                    db.execSQL("DROP INDEX IF EXISTS `index_backgrounds_albumId`")
                    db.execSQL("DROP INDEX IF EXISTS `index_backgrounds_sha256`")
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_backgrounds_albumId`  " +
                            "ON `backgrounds` (`albumId`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_backgrounds_sha256`  " +
                            "ON `backgrounds` (`sha256`)",
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `background_framings` ( " +
                            "`backgroundId` INTEGER NOT NULL,  " +
                            "`target` TEXT NOT NULL,  " +
                            "`fitMode` TEXT NOT NULL,  " +
                            "`cropLeft` REAL NOT NULL,  " +
                            "`cropTop` REAL NOT NULL,  " +
                            "`cropWidth` REAL NOT NULL,  " +
                            "`cropHeight` REAL NOT NULL,  " +
                            "`zoom` REAL NOT NULL,  " +
                            "`panX` REAL NOT NULL,  " +
                            "`panY` REAL NOT NULL,  " +
                            "`rotationDegrees` INTEGER NOT NULL,  " +
                            "`backdrop` TEXT NOT NULL,  " +
                            "`blurIntensity` INTEGER NOT NULL,  " +
                            "`backdropZoom` REAL NOT NULL,  " +
                            "`backdropPanX` REAL NOT NULL,  " +
                            "`backdropPanY` REAL NOT NULL,  " +
                            "`backdropColor` INTEGER NOT NULL,  " +
                            "`scrollMode` TEXT NOT NULL,  " +
                            "`scrollAmountPercent` INTEGER NOT NULL,  " +
                            "`scrollPages` INTEGER NOT NULL,  " +
                            "`scrollStartFraction` REAL NOT NULL,  " +
                            "`scrollSpanFraction` REAL NOT NULL,  " +
                            "PRIMARY KEY(`backgroundId`, `target`),  " +
                            "FOREIGN KEY(`backgroundId`) REFERENCES `backgrounds`(`id`)  " +
                            "ON UPDATE NO ACTION ON DELETE CASCADE )",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_background_framings_backgroundId`  " +
                            "ON `background_framings` (`backgroundId`)",
                    )
                    listOf("INNER", "COVER").forEach { target ->
                        db.execSQL(
                            "INSERT INTO `background_framings`  " +
                                "(`backgroundId`, `target`, `fitMode`, `cropLeft`, `cropTop`, `cropWidth`,  " +
                                "`cropHeight`, `zoom`, `panX`, `panY`, `rotationDegrees`, `backdrop`,  " +
                                "`blurIntensity`, `backdropZoom`, `backdropPanX`, `backdropPanY`,  " +
                                "`backdropColor`, `scrollMode`, `scrollAmountPercent`, `scrollPages`,  " +
                                "`scrollStartFraction`, `scrollSpanFraction`)  " +
                                "SELECT `id`, '$target', `fitMode`, `cropLeft`, `cropTop`, `cropWidth`,  " +
                                "`cropHeight`, `zoom`, `panX`, `panY`, `rotationDegrees`, `backdrop`,  " +
                                "`blurIntensity`, `backdropZoom`, `backdropPanX`, `backdropPanY`,  " +
                                "`backdropColor`, 'AMOUNT',  " +
                                "CAST(ROUND(`parallaxAmount` * 100) AS INTEGER), 3, 0.0, 1.0  " +
                                "FROM `backgrounds_old`",
                        )
                    }
                    db.execSQL("DROP TABLE `backgrounds_old`")
                }
            }

        val MIGRATION_2_3 =
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `background_framings_new` ( " +
                            "`backgroundId` INTEGER NOT NULL,  " +
                            "`target` TEXT NOT NULL,  " +
                            "`surface` TEXT NOT NULL,  " +
                            "`fitMode` TEXT NOT NULL,  " +
                            "`cropLeft` REAL NOT NULL,  " +
                            "`cropTop` REAL NOT NULL,  " +
                            "`cropWidth` REAL NOT NULL,  " +
                            "`cropHeight` REAL NOT NULL,  " +
                            "`zoom` REAL NOT NULL,  " +
                            "`panX` REAL NOT NULL,  " +
                            "`panY` REAL NOT NULL,  " +
                            "`rotationDegrees` INTEGER NOT NULL,  " +
                            "`backdrop` TEXT NOT NULL,  " +
                            "`blurIntensity` INTEGER NOT NULL,  " +
                            "`backdropZoom` REAL NOT NULL,  " +
                            "`backdropPanX` REAL NOT NULL,  " +
                            "`backdropPanY` REAL NOT NULL,  " +
                            "`backdropColor` INTEGER NOT NULL,  " +
                            "`scrollMode` TEXT NOT NULL,  " +
                            "`scrollAmountPercent` INTEGER NOT NULL,  " +
                            "`scrollPages` INTEGER NOT NULL,  " +
                            "`scrollStartFraction` REAL NOT NULL,  " +
                            "`scrollSpanFraction` REAL NOT NULL,  " +
                            "PRIMARY KEY(`backgroundId`, `target`, `surface`),  " +
                            "FOREIGN KEY(`backgroundId`) REFERENCES `backgrounds`(`id`)  " +
                            "ON UPDATE NO ACTION ON DELETE CASCADE )",
                    )
                    listOf("HOME", "LOCK").forEach { surface ->
                        db.execSQL(
                            "INSERT INTO `background_framings_new`  " +
                                "(`backgroundId`, `target`, `surface`, `fitMode`, `cropLeft`, `cropTop`,  " +
                                "`cropWidth`, `cropHeight`, `zoom`, `panX`, `panY`, `rotationDegrees`,  " +
                                "`backdrop`, `blurIntensity`, `backdropZoom`, `backdropPanX`,  " +
                                "`backdropPanY`, `backdropColor`, `scrollMode`, `scrollAmountPercent`,  " +
                                "`scrollPages`, `scrollStartFraction`, `scrollSpanFraction`)  " +
                                "SELECT `backgroundId`, `target`, '$surface', `fitMode`, `cropLeft`,  " +
                                "`cropTop`, `cropWidth`, `cropHeight`, `zoom`, `panX`, `panY`,  " +
                                "`rotationDegrees`, `backdrop`, `blurIntensity`, `backdropZoom`,  " +
                                "`backdropPanX`, `backdropPanY`, `backdropColor`, `scrollMode`,  " +
                                "`scrollAmountPercent`, `scrollPages`, `scrollStartFraction`,  " +
                                "`scrollSpanFraction` FROM `background_framings`",
                        )
                    }
                    db.execSQL("DROP TABLE `background_framings`")
                    db.execSQL("ALTER TABLE `background_framings_new` RENAME TO `background_framings`")
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_background_framings_backgroundId`  " +
                            "ON `background_framings` (`backgroundId`)",
                    )
                }
            }

        val MIGRATION_3_4 =
            object : Migration(3, 4) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE `background_framings` ADD COLUMN `stretchX` REAL NOT NULL DEFAULT 1.0",
                    )
                    db.execSQL(
                        "ALTER TABLE `background_framings` ADD COLUMN `stretchY` REAL NOT NULL DEFAULT 1.0",
                    )
                }
            }

        val MIGRATION_4_5 =
            object : Migration(4, 5) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `background_pairs` ( " +
                            "`id` INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,  " +
                            "`albumId` INTEGER NOT NULL,  " +
                            "`homeBackgroundId` INTEGER NOT NULL,  " +
                            "`lockBackgroundId` INTEGER NOT NULL,  " +
                            "`sortIndex` INTEGER NOT NULL,  " +
                            "`addedAt` INTEGER NOT NULL,  " +
                            "FOREIGN KEY(`albumId`) REFERENCES `albums`(`id`)  " +
                            "ON UPDATE NO ACTION ON DELETE CASCADE,  " +
                            "FOREIGN KEY(`homeBackgroundId`) REFERENCES `backgrounds`(`id`)  " +
                            "ON UPDATE NO ACTION ON DELETE CASCADE,  " +
                            "FOREIGN KEY(`lockBackgroundId`) REFERENCES `backgrounds`(`id`)  " +
                            "ON UPDATE NO ACTION ON DELETE CASCADE )",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_background_pairs_albumId`  " +
                            "ON `background_pairs` (`albumId`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_background_pairs_homeBackgroundId`  " +
                            "ON `background_pairs` (`homeBackgroundId`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_background_pairs_lockBackgroundId`  " +
                            "ON `background_pairs` (`lockBackgroundId`)",
                    )
                    db.execSQL(
                        "INSERT INTO `background_pairs`  " +
                            "(`id`, `albumId`, `homeBackgroundId`, `lockBackgroundId`, `sortIndex`, `addedAt`)  " +
                            "SELECT `id`, `albumId`, `id`, `id`, `sortIndex`, `addedAt` FROM `backgrounds`",
                    )
                }
            }

        val MIGRATION_5_6 =
            object : Migration(5, 6) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `albums` ADD COLUMN `fixedHomeAssetId` INTEGER")
                    db.execSQL("ALTER TABLE `albums` ADD COLUMN `fixedLockAssetId` INTEGER")
                }
            }

        val MIGRATION_6_7 =
            object : Migration(6, 7) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE `background_framings` ADD COLUMN `gyroParallax`  " +
                            "INTEGER NOT NULL DEFAULT 0",
                    )
                    db.execSQL(
                        "ALTER TABLE `background_framings` ADD COLUMN `gyroIntensity`  " +
                            "INTEGER NOT NULL DEFAULT 50",
                    )
                }
            }

        val MIGRATION_7_8 =
            object : Migration(7, 8) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `linked_folders` ( " +
                            "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `albumId` INTEGER NOT NULL,  " +
                            "`treeUri` TEXT NOT NULL, `lastScanAt` INTEGER NOT NULL,  " +
                            "FOREIGN KEY(`albumId`) REFERENCES `albums`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_linked_folders_albumId` ON `linked_folders` (`albumId`)",
                    )
                    db.execSQL(
                        "CREATE UNIQUE INDEX IF NOT EXISTS `index_linked_folders_albumId_treeUri`  " +
                            "ON `linked_folders` (`albumId`, `treeUri`)",
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `managed_sources` ( " +
                            "`assetId` INTEGER NOT NULL PRIMARY KEY, `treeUri` TEXT NOT NULL,  " +
                            "`documentId` TEXT NOT NULL, `originalName` TEXT NOT NULL,  " +
                            "`sha256` TEXT NOT NULL, `moveState` TEXT NOT NULL,  " +
                            "FOREIGN KEY(`assetId`) REFERENCES `backgrounds`(`id`)  " +
                            "ON UPDATE NO ACTION ON DELETE CASCADE)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_managed_sources_treeUri` ON `managed_sources` (`treeUri`)",
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `encrypted_assets` ( " +
                            "`assetId` INTEGER NOT NULL PRIMARY KEY, `formatVersion` INTEGER NOT NULL,  " +
                            "`wrappedKey` BLOB NOT NULL, `keyNonce` BLOB NOT NULL,  " +
                            "FOREIGN KEY(`assetId`) REFERENCES `backgrounds`(`id`)  " +
                            "ON UPDATE NO ACTION ON DELETE CASCADE)",
                    )
                }
            }

        val MIGRATION_8_9 =
            object : Migration(8, 9) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("UPDATE `background_framings` SET `backdrop` = 'COLOR' WHERE `fitMode` = 'FIT'")
                    db.execSQL(
                        "UPDATE `background_framings` SET `backdrop` = 'NONE'  " +
                            "WHERE `fitMode` IN ('FILL', 'STRETCH')",
                    )
                    db.execSQL(
                        "UPDATE `background_framings` SET `fitMode` = 'FIT'  " +
                            "WHERE `fitMode` = 'BACKGROUND_FILL'",
                    )
                }
            }

        val MIGRATION_9_10 =
            object : Migration(9, 10) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `background_framings` ADD COLUMN `mirrorX` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE `background_framings` ADD COLUMN `mirrorY` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE `albums` ADD COLUMN `rotationEnabled` INTEGER NOT NULL DEFAULT 1")
                    db.execSQL("ALTER TABLE `albums` ADD COLUMN `intervalSeconds` INTEGER")
                    db.execSQL("UPDATE `albums` SET `intervalSeconds` = `intervalMinutes` * 60")
                    db.execSQL(
                        "ALTER TABLE `albums` ADD COLUMN `intervalTransition`  " +
                            "TEXT NOT NULL DEFAULT 'CROSSFADE'",
                    )
                    db.execSQL("ALTER TABLE `albums` ADD COLUMN `intervalTransitionMs` INTEGER NOT NULL DEFAULT 800")
                }
            }

        fun crossfadeMigration(legacySettings: () -> Pair<Boolean, Int>): Migration =
            object : Migration(11, 12) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `albums` ADD COLUMN `crossfadeEnabled` INTEGER NOT NULL DEFAULT 1")
                    db.execSQL("ALTER TABLE `albums` ADD COLUMN `crossfadeDurationMs` INTEGER NOT NULL DEFAULT 800")
                    val (enabled, duration) = legacySettings()
                    db.execSQL(
                        "UPDATE `albums` SET `crossfadeEnabled` = ?, `crossfadeDurationMs` = ?",
                        arrayOf(if (enabled) 1 else 0, duration.coerceIn(100, 3000)),
                    )
                }
            }

        val MIGRATION_10_11 =
            object : Migration(10, 11) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `albums` ADD COLUMN `slideMode` TEXT NOT NULL DEFAULT 'OFF'")
                    db.execSQL("ALTER TABLE `albums` ADD COLUMN `slideSpeedPxPerSecond` REAL NOT NULL DEFAULT 10.0")
                }
            }
    }
}
