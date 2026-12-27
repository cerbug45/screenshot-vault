package com.baris.screenshotvault.core.database

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v6 -> v7: what images say and look like, albums that fill themselves, relations, products, trips, reminders and the
 * private vault. Only creates empty tables and adds one empty column; no existing value is touched.
 */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `visual_analysis` ADD COLUMN `labels` TEXT")
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `image_print` (`screenshotId` INTEGER NOT NULL, `version` " +
            "INTEGER NOT NULL, `state` TEXT NOT NULL, `hash` INTEGER, `crops` TEXT, `color` INTEGER, " +
            "`sharpness` REAL, PRIMARY KEY(`screenshotId`), FOREIGN KEY(`screenshotId`) REFERENCES " +
            "`screenshot`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `document` (`screenshotId` INTEGER NOT NULL, `version` INTEGER " +
            "NOT NULL, `type` TEXT NOT NULL, `confidence` REAL NOT NULL, `merchant` TEXT, `day` INTEGER, " +
            "`minute` INTEGER, `endDay` INTEGER, `totalMinor` INTEGER, `currency` TEXT, `taxMinor` " +
            "INTEGER, `reference` TEXT, `place` TEXT, `items` TEXT, `spending` TEXT, `isEdited` INTEGER " +
            "NOT NULL DEFAULT 0, PRIMARY KEY(`screenshotId`), FOREIGN KEY(`screenshotId`) REFERENCES " +
            "`screenshot`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_document_type` ON `document` (`type`)",
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_document_day` ON `document` (`day`)",
        )
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `sensitive_finding` (`screenshotId` INTEGER NOT NULL, `kind` " +
            "TEXT NOT NULL, `count` INTEGER NOT NULL, PRIMARY KEY(`screenshotId`, `kind`), FOREIGN " +
            "KEY(`screenshotId`) REFERENCES `screenshot`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_sensitive_finding_kind` ON `sensitive_finding` (`kind`)",
        )
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `smart_album` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`name` TEXT NOT NULL, `rules` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
        )
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `relation` (`firstId` INTEGER NOT NULL, `secondId` INTEGER NOT " +
            "NULL, `kind` TEXT NOT NULL, `score` REAL NOT NULL, `source` TEXT NOT NULL, `isRemoved` " +
            "INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`firstId`, `secondId`), FOREIGN KEY(`firstId`) " +
            "REFERENCES `screenshot`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN " +
            "KEY(`secondId`) REFERENCES `screenshot`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_relation_secondId` ON `relation` (`secondId`)",
        )
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `product` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`name` TEXT NOT NULL, `brand` TEXT, `model` TEXT, `screenshotId` INTEGER, `day` INTEGER, " +
            "`priceMinor` INTEGER, `currency` TEXT, `warrantyMonths` INTEGER, `targetMinor` INTEGER, " +
            "`createdAt` INTEGER NOT NULL, FOREIGN KEY(`screenshotId`) REFERENCES `screenshot`(`id`) ON " +
            "UPDATE NO ACTION ON DELETE SET NULL )",
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_product_screenshotId` ON `product` (`screenshotId`)",
        )
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `price_entry` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`productId` INTEGER NOT NULL, `day` INTEGER NOT NULL, `amountMinor` INTEGER NOT NULL, " +
            "`currency` TEXT NOT NULL, `screenshotId` INTEGER, FOREIGN KEY(`productId`) REFERENCES " +
            "`product`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`screenshotId`) " +
            "REFERENCES `screenshot`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )",
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_price_entry_productId` ON `price_entry` (`productId`)",
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_price_entry_screenshotId` ON `price_entry` " +
            "(`screenshotId`)",
        )
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `trip` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` " +
            "TEXT NOT NULL, `startDay` INTEGER NOT NULL, `endDay` INTEGER NOT NULL, `isEdited` INTEGER " +
            "NOT NULL DEFAULT 0)",
        )
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `trip_item` (`tripId` INTEGER NOT NULL, `screenshotId` INTEGER " +
            "NOT NULL, `source` TEXT NOT NULL, `isRemoved` INTEGER NOT NULL DEFAULT 0, PRIMARY " +
            "KEY(`tripId`, `screenshotId`), FOREIGN KEY(`tripId`) REFERENCES `trip`(`id`) ON UPDATE NO " +
            "ACTION ON DELETE CASCADE , FOREIGN KEY(`screenshotId`) REFERENCES `screenshot`(`id`) ON " +
            "UPDATE NO ACTION ON DELETE CASCADE )",
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_trip_item_screenshotId` ON `trip_item` (`screenshotId`)",
        )
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `reminder` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`title` TEXT NOT NULL, `dueAt` INTEGER NOT NULL, `repeatRule` TEXT NOT NULL, `screenshotId` " +
            "INTEGER, `productId` INTEGER, `doneAt` INTEGER, `createdAt` INTEGER NOT NULL, FOREIGN " +
            "KEY(`screenshotId`) REFERENCES `screenshot`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL , " +
            "FOREIGN KEY(`productId`) REFERENCES `product`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )",
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_reminder_dueAt` ON `reminder` (`dueAt`)",
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_reminder_screenshotId` ON `reminder` (`screenshotId`)",
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_reminder_productId` ON `reminder` (`productId`)",
        )
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `dismissal` (`key` TEXT NOT NULL, PRIMARY KEY(`key`))",
        )
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `vault_item` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`payload` BLOB NOT NULL, `createdAt` INTEGER NOT NULL)",
        )
    }
}
