package com.myop.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

private val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tracks ADD COLUMN uploaded INTEGER NOT NULL DEFAULT 0")
    }
}

private val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tracks ADD COLUMN coverPath TEXT")
    }
}

private val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tracks ADD COLUMN metadataDirty INTEGER NOT NULL DEFAULT 0")
    }
}

private val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tracks ADD COLUMN ext TEXT NOT NULL DEFAULT 'mp3'")
        db.execSQL("ALTER TABLE tracks ADD COLUMN cached INTEGER NOT NULL DEFAULT 1")
    }
}

private val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tracks ADD COLUMN coverPush INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE tracks ADD COLUMN coverKind INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE tracks ADD COLUMN coverStamp INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE tracks ADD COLUMN coverSynced INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "UPDATE tracks SET coverPush = 2 WHERE uploaded = 1 AND coverPath GLOB " +
                "'*_[0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9]_1024.jpg'",
        )
        db.execSQL(
            "UPDATE tracks SET coverPush = 1 WHERE uploaded = 1 AND coverPush = 0 " +
                "AND coverPath IS NOT NULL AND coverPath != ''",
        )
    }
}

private val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `playlists` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `tracks` TEXT NOT NULL, " +
                "`updatedAt` INTEGER NOT NULL, `dirty` INTEGER NOT NULL, `deleted` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
    }
}

private val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `images` (`kind` TEXT NOT NULL, `key` TEXT NOT NULL, `path` TEXT NOT NULL, " +
                "`stamp` INTEGER NOT NULL, `dirty` INTEGER NOT NULL, PRIMARY KEY(`kind`, `key`))",
        )
    }
}

private val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE `tracks_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `path` TEXT NOT NULL, " +
                "`sha256` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, " +
                "`genre` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, " +
                "`importedAt` INTEGER NOT NULL, `coverPath` TEXT, `ext` TEXT NOT NULL)",
        )
        db.execSQL(
            "INSERT INTO `tracks_new` SELECT id, path, sha256, title, artist, album, genre, durationMs, sizeBytes, " +
                "importedAt, coverPath, ext FROM tracks",
        )
        db.execSQL("DROP TABLE tracks")
        db.execSQL("ALTER TABLE `tracks_new` RENAME TO `tracks`")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_tracks_sha256` ON `tracks` (`sha256`)")

        db.execSQL(
            "CREATE TABLE `playlists_new` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `tracks` TEXT NOT NULL, " +
                "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL("INSERT INTO `playlists_new` SELECT id, name, tracks, updatedAt FROM playlists WHERE deleted = 0")
        db.execSQL("DROP TABLE playlists")
        db.execSQL("ALTER TABLE `playlists_new` RENAME TO `playlists`")

        db.execSQL(
            "CREATE TABLE `images_new` (`kind` TEXT NOT NULL, `key` TEXT NOT NULL, `path` TEXT NOT NULL, " +
                "PRIMARY KEY(`kind`, `key`))",
        )
        db.execSQL(
            "INSERT INTO `images_new` SELECT kind, `key`, path FROM images " +
                "WHERE kind != 'playlist' OR `key` IN (SELECT id FROM playlists)",
        )
        db.execSQL("DROP TABLE images")
        db.execSQL("ALTER TABLE `images_new` RENAME TO `images`")
    }
}

@Database(entities = [TrackEntity::class, PlaylistEntity::class, ImageEntity::class], version = 10, exportSchema = false)
abstract class MyopDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao

    abstract fun playlistDao(): PlaylistDao
    abstract fun imageDao(): ImageDao

    companion object {
        @Volatile
        private var instance: MyopDatabase? = null

        fun get(context: Context): MyopDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MyopDatabase::class.java,
                    "myop.db",
                )
                    .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build().also { instance = it }
            }
    }
}
