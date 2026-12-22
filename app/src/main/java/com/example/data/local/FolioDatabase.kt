package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SiteEntity::class,
        TopicEntity::class,
        CustomFeedEntity::class,
        SavedCollectionEntity::class,
        SiteTopicCrossRef::class,
        SiteFeedCrossRef::class,
        SiteCollectionCrossRef::class,
        ArticleEntity::class,
        ArticleCollectionCrossRef::class,
        ArticleTopicCrossRef::class,
        FeedTopicCrossRef::class
    ],
    version = 4,
    exportSchema = false
)
abstract class FolioDatabase : RoomDatabase() {
    abstract fun folioDao(): FolioDao

    companion object {
        @Volatile
        private var INSTANCE: FolioDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `articles` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sourceSiteId` INTEGER NOT NULL,
                        `url` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `excerpt` TEXT NOT NULL,
                        `fullText` TEXT NOT NULL,
                        `coverImageUrl` TEXT,
                        `videoUrl` TEXT,
                        `videoType` TEXT NOT NULL,
                        `publishedAtMillis` INTEGER NOT NULL,
                        `isRead` INTEGER NOT NULL,
                        `isLiked` INTEGER NOT NULL,
                        `remoteId` TEXT,
                        `updatedAtMillis` INTEGER NOT NULL,
                        `syncState` TEXT NOT NULL,
                        FOREIGN KEY(`sourceSiteId`) REFERENCES `sites`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_articles_url` ON `articles` (`url`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_articles_sourceSiteId` ON `articles` (`sourceSiteId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `article_collection_cross_ref` (
                        `articleId` INTEGER NOT NULL,
                        `collectionId` INTEGER NOT NULL,
                        `savedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`articleId`, `collectionId`),
                        FOREIGN KEY(`articleId`) REFERENCES `articles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`collectionId`) REFERENCES `saved_collections`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_article_collection_cross_ref_collectionId` ON `article_collection_cross_ref` (`collectionId`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `articles` ADD COLUMN `imageUrlsJson` TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE `articles` ADD COLUMN `videoUrlsJson` TEXT NOT NULL DEFAULT '[]'")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `articles` ADD COLUMN `isAiTagged` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `article_topic_cross_ref` (
                        `articleId` INTEGER NOT NULL,
                        `topicId` INTEGER NOT NULL,
                        PRIMARY KEY(`articleId`, `topicId`),
                        FOREIGN KEY(`articleId`) REFERENCES `articles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_article_topic_cross_ref_topicId` ON `article_topic_cross_ref` (`topicId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `feed_topic_cross_ref` (
                        `feedId` INTEGER NOT NULL,
                        `topicId` INTEGER NOT NULL,
                        PRIMARY KEY(`feedId`, `topicId`),
                        FOREIGN KEY(`feedId`) REFERENCES `custom_feeds`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_feed_topic_cross_ref_topicId` ON `feed_topic_cross_ref` (`topicId`)")
            }
        }

        fun getInstance(context: Context): FolioDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FolioDatabase::class.java,
                    "folio.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
