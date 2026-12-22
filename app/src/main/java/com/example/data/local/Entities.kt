package com.example.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.example.data.model.SyncState
import com.example.data.model.VideoType

@Entity(
    tableName = "sites",
    indices = [Index(value = ["url"], unique = true)]
)
data class SiteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val domain: String,
    val title: String,
    val excerpt: String,
    val fullText: String,
    val coverImageUrl: String?,
    val faviconUrl: String?,
    val videoUrl: String?,
    val videoType: String = VideoType.NONE.name,
    val addedAtMillis: Long = System.currentTimeMillis(),
    val isRead: Boolean = false,
    val isLiked: Boolean = false,
    // Cloud-sync backdoor metadata for future Firestore migration
    val remoteId: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val syncState: String = SyncState.LOCAL_ONLY.name
)

@Entity(
    tableName = "topics",
    indices = [Index(value = ["normalizedName"], unique = true)]
)
data class TopicEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val normalizedName: String,
    val colorSeed: Int = 0,
    val isAiGenerated: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val remoteId: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val syncState: String = SyncState.LOCAL_ONLY.name
)

@Entity(tableName = "custom_feeds")
data class CustomFeedEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val iconKey: String = "layers",
    val sortOrder: Int = 0,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val remoteId: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val syncState: String = SyncState.LOCAL_ONLY.name
)

@Entity(tableName = "saved_collections")
data class SavedCollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val remoteId: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val syncState: String = SyncState.LOCAL_ONLY.name
)

@Entity(
    tableName = "site_topic_cross_ref",
    primaryKeys = ["siteId", "topicId"],
    foreignKeys = [
        ForeignKey(
            entity = SiteEntity::class,
            parentColumns = ["id"],
            childColumns = ["siteId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TopicEntity::class,
            parentColumns = ["id"],
            childColumns = ["topicId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("topicId")]
)
data class SiteTopicCrossRef(
    val siteId: Long,
    val topicId: Long
)

@Entity(
    tableName = "site_feed_cross_ref",
    primaryKeys = ["siteId", "feedId"],
    foreignKeys = [
        ForeignKey(
            entity = SiteEntity::class,
            parentColumns = ["id"],
            childColumns = ["siteId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CustomFeedEntity::class,
            parentColumns = ["id"],
            childColumns = ["feedId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("feedId")]
)
data class SiteFeedCrossRef(
    val siteId: Long,
    val feedId: Long
)

@Entity(
    tableName = "site_collection_cross_ref",
    primaryKeys = ["siteId", "collectionId"],
    foreignKeys = [
        ForeignKey(
            entity = SiteEntity::class,
            parentColumns = ["id"],
            childColumns = ["siteId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = SavedCollectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["collectionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("collectionId")]
)
data class SiteCollectionCrossRef(
    val siteId: Long,
    val collectionId: Long,
    val savedAtMillis: Long = System.currentTimeMillis()
)

data class SiteWithRelations(
    @Embedded val site: SiteEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = SiteTopicCrossRef::class,
            parentColumn = "siteId",
            entityColumn = "topicId"
        )
    )
    val topics: List<TopicEntity>,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = SiteFeedCrossRef::class,
            parentColumn = "siteId",
            entityColumn = "feedId"
        )
    )
    val feeds: List<CustomFeedEntity>,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = SiteCollectionCrossRef::class,
            parentColumn = "siteId",
            entityColumn = "collectionId"
        )
    )
    val collections: List<SavedCollectionEntity>
)

@Entity(
    tableName = "articles",
    foreignKeys = [
        ForeignKey(
            entity = SiteEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceSiteId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["url"], unique = true),
        Index(value = ["sourceSiteId"])
    ]
)
data class ArticleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceSiteId: Long,
    val url: String,
    val title: String,
    val excerpt: String,
    val fullText: String,
    val coverImageUrl: String?,
    val videoUrl: String?,
    val videoType: String = VideoType.NONE.name,
    val publishedAtMillis: Long = System.currentTimeMillis(),
    val isRead: Boolean = false,
    val isLiked: Boolean = false,
    // Cloud-sync backdoor metadata
    val remoteId: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val syncState: String = SyncState.LOCAL_ONLY.name,
    val imageUrlsJson: String = "[]",
    val videoUrlsJson: String = "[]",
    val isAiTagged: Boolean = false
)

@Entity(
    tableName = "article_collection_cross_ref",
    primaryKeys = ["articleId", "collectionId"],
    foreignKeys = [
        ForeignKey(
            entity = ArticleEntity::class,
            parentColumns = ["id"],
            childColumns = ["articleId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = SavedCollectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["collectionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("collectionId")]
)
data class ArticleCollectionCrossRef(
    val articleId: Long,
    val collectionId: Long,
    val savedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "article_topic_cross_ref",
    primaryKeys = ["articleId", "topicId"],
    foreignKeys = [
        ForeignKey(
            entity = ArticleEntity::class,
            parentColumns = ["id"],
            childColumns = ["articleId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TopicEntity::class,
            parentColumns = ["id"],
            childColumns = ["topicId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("topicId")]
)
data class ArticleTopicCrossRef(
    val articleId: Long,
    val topicId: Long
)

@Entity(
    tableName = "feed_topic_cross_ref",
    primaryKeys = ["feedId", "topicId"],
    foreignKeys = [
        ForeignKey(
            entity = CustomFeedEntity::class,
            parentColumns = ["id"],
            childColumns = ["feedId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TopicEntity::class,
            parentColumns = ["id"],
            childColumns = ["topicId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("topicId")]
)
data class FeedTopicCrossRef(
    val feedId: Long,
    val topicId: Long
)

