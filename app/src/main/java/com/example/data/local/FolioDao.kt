package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface FolioDao {

    // ---------- Sites ----------
    @Transaction
    @Query("SELECT * FROM sites ORDER BY addedAtMillis DESC")
    fun observeAllSitesWithRelations(): Flow<List<SiteWithRelations>>

    @Transaction
    @Query("""
        SELECT s.* FROM sites s
        INNER JOIN site_feed_cross_ref sf ON s.id = sf.siteId
        WHERE sf.feedId = :feedId
        ORDER BY s.addedAtMillis DESC
    """)
    fun observeSitesInFeed(feedId: Long): Flow<List<SiteWithRelations>>

    @Transaction
    @Query("""
        SELECT s.* FROM sites s
        INNER JOIN site_topic_cross_ref st ON s.id = st.siteId
        WHERE st.topicId = :topicId
        ORDER BY s.addedAtMillis DESC
    """)
    fun observeSitesForTopic(topicId: Long): Flow<List<SiteWithRelations>>

    @Transaction
    @Query("""
        SELECT s.* FROM sites s
        INNER JOIN site_collection_cross_ref sc ON s.id = sc.siteId
        WHERE sc.collectionId = :collectionId
        ORDER BY sc.savedAtMillis DESC
    """)
    fun observeSitesInCollection(collectionId: Long): Flow<List<SiteWithRelations>>

    @Transaction
    @Query("""
        SELECT DISTINCT s.* FROM sites s
        INNER JOIN site_collection_cross_ref sc ON s.id = sc.siteId
        ORDER BY sc.savedAtMillis DESC
    """)
    fun observeAllSavedSites(): Flow<List<SiteWithRelations>>

    @Transaction
    @Query("SELECT * FROM sites WHERE id = :siteId LIMIT 1")
    fun observeSiteById(siteId: Long): Flow<SiteWithRelations?>

    @Query("SELECT * FROM sites WHERE url = :url LIMIT 1")
    suspend fun getSiteByUrl(url: String): SiteEntity?

    @Query("SELECT * FROM sites WHERE id = :siteId LIMIT 1")
    suspend fun getSiteById(siteId: Long): SiteEntity?

    @Query("SELECT * FROM sites ORDER BY addedAtMillis DESC")
    suspend fun getAllSitesSnapshot(): List<SiteEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSite(site: SiteEntity): Long

    @Update
    suspend fun updateSite(site: SiteEntity)

    @Query("UPDATE sites SET isRead = :isRead, updatedAtMillis = :now WHERE id = :siteId")
    suspend fun setSiteRead(siteId: Long, isRead: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE sites SET isLiked = :isLiked, updatedAtMillis = :now WHERE id = :siteId")
    suspend fun setSiteLiked(siteId: Long, isLiked: Boolean, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM sites WHERE id = :siteId")
    suspend fun deleteSiteById(siteId: Long)

    @Query("SELECT COUNT(*) FROM sites")
    suspend fun countSites(): Int

    // ---------- Topics ----------
    @Query("SELECT * FROM topics ORDER BY name COLLATE NOCASE ASC")
    fun observeAllTopics(): Flow<List<TopicEntity>>

    @Query("SELECT * FROM topics WHERE normalizedName = :normalized LIMIT 1")
    suspend fun getTopicByNormalizedName(normalized: String): TopicEntity?

    @Query("SELECT * FROM topics WHERE id = :topicId LIMIT 1")
    suspend fun getTopicById(topicId: Long): TopicEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTopic(topic: TopicEntity): Long

    @Update
    suspend fun updateTopic(topic: TopicEntity)

    @Query("DELETE FROM topics WHERE id = :topicId")
    suspend fun deleteTopicById(topicId: Long)

    @Query("DELETE FROM site_topic_cross_ref WHERE siteId = :siteId")
    suspend fun clearTopicsForSite(siteId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSiteTopicCrossRef(ref: SiteTopicCrossRef)

    @Query("DELETE FROM site_topic_cross_ref WHERE siteId = :siteId AND topicId = :topicId")
    suspend fun deleteSiteTopicCrossRef(siteId: Long, topicId: Long)

    // ---------- Custom Feeds (Strict Isolation) ----------
    @Query("SELECT * FROM custom_feeds ORDER BY sortOrder ASC, name COLLATE NOCASE ASC")
    fun observeAllCustomFeeds(): Flow<List<CustomFeedEntity>>

    @Query("SELECT * FROM custom_feeds WHERE id = :feedId LIMIT 1")
    suspend fun getCustomFeedById(feedId: Long): CustomFeedEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomFeed(feed: CustomFeedEntity): Long

    @Update
    suspend fun updateCustomFeed(feed: CustomFeedEntity)

    @Query("DELETE FROM custom_feeds WHERE id = :feedId")
    suspend fun deleteCustomFeedById(feedId: Long)

    @Query("DELETE FROM site_feed_cross_ref WHERE siteId = :siteId")
    suspend fun clearFeedsForSite(siteId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSiteFeedCrossRef(ref: SiteFeedCrossRef)

    @Query("DELETE FROM site_feed_cross_ref WHERE siteId = :siteId AND feedId = :feedId")
    suspend fun deleteSiteFeedCrossRef(siteId: Long, feedId: Long)

    @Query("SELECT COUNT(*) FROM site_feed_cross_ref WHERE feedId = :feedId")
    suspend fun countSitesInFeed(feedId: Long): Int

    // ---------- Saved Collections (Instagram-style Lists) ----------
    @Query("SELECT * FROM saved_collections ORDER BY createdAtMillis DESC")
    fun observeAllCollections(): Flow<List<SavedCollectionEntity>>

    @Query("SELECT * FROM saved_collections WHERE id = :collectionId LIMIT 1")
    suspend fun getCollectionById(collectionId: Long): SavedCollectionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCollection(collection: SavedCollectionEntity): Long

    @Update
    suspend fun updateCollection(collection: SavedCollectionEntity)

    @Query("DELETE FROM saved_collections WHERE id = :collectionId")
    suspend fun deleteCollectionById(collectionId: Long)

    @Query("DELETE FROM site_collection_cross_ref WHERE siteId = :siteId")
    suspend fun clearCollectionsForSite(siteId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSiteCollectionCrossRef(ref: SiteCollectionCrossRef)

    @Query("DELETE FROM site_collection_cross_ref WHERE siteId = :siteId AND collectionId = :collectionId")
    suspend fun deleteSiteCollectionCrossRef(siteId: Long, collectionId: Long)

    @Query("SELECT * FROM site_collection_cross_ref")
    fun observeAllCollectionCrossRefs(): Flow<List<SiteCollectionCrossRef>>

    @Query("SELECT * FROM site_feed_cross_ref")
    fun observeAllFeedCrossRefs(): Flow<List<SiteFeedCrossRef>>

    @Query("SELECT * FROM site_topic_cross_ref")
    fun observeAllTopicCrossRefs(): Flow<List<SiteTopicCrossRef>>

    // ---------- Articles (Individual Posts/Videos per Website) ----------
    @Query("SELECT * FROM articles ORDER BY publishedAtMillis DESC")
    fun observeAllArticles(): Flow<List<ArticleEntity>>

    @Query("""
        SELECT DISTINCT a.* FROM articles a
        WHERE a.sourceSiteId IN (
            SELECT sf.siteId FROM site_feed_cross_ref sf WHERE sf.feedId = :feedId
        )
        OR a.id IN (
            SELECT at.articleId FROM article_topic_cross_ref at
            INNER JOIN feed_topic_cross_ref ft ON at.topicId = ft.topicId
            WHERE ft.feedId = :feedId
        )
        ORDER BY a.publishedAtMillis DESC
    """)
    fun observeArticlesInFeed(feedId: Long): Flow<List<ArticleEntity>>

    @Query("""
        SELECT DISTINCT a.* FROM articles a
        INNER JOIN article_topic_cross_ref at ON a.id = at.articleId
        WHERE at.topicId = :topicId
        ORDER BY a.publishedAtMillis DESC
    """)
    fun observeArticlesForTopic(topicId: Long): Flow<List<ArticleEntity>>

    @Query("""
        SELECT a.* FROM articles a
        INNER JOIN article_collection_cross_ref ac ON a.id = ac.articleId
        WHERE ac.collectionId = :collectionId
        ORDER BY ac.savedAtMillis DESC
    """)
    fun observeArticlesInCollection(collectionId: Long): Flow<List<ArticleEntity>>

    @Query("""
        SELECT DISTINCT a.* FROM articles a
        INNER JOIN article_collection_cross_ref ac ON a.id = ac.articleId
        ORDER BY ac.savedAtMillis DESC
    """)
    fun observeAllSavedArticles(): Flow<List<ArticleEntity>>

    @Query("SELECT COUNT(*) FROM articles WHERE sourceSiteId = :siteId")
    suspend fun countArticlesForSite(siteId: Long): Int

    @Query("SELECT * FROM articles WHERE id = :articleId LIMIT 1")
    suspend fun getArticleById(articleId: Long): ArticleEntity?

    @Query("SELECT * FROM articles WHERE url = :url LIMIT 1")
    suspend fun getArticleByUrl(url: String): ArticleEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertArticleIgnore(article: ArticleEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertArticlesIgnore(articles: List<ArticleEntity>): List<Long>

    @Query("UPDATE articles SET isRead = :isRead, updatedAtMillis = :now WHERE id = :articleId")
    suspend fun setArticleRead(articleId: Long, isRead: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE articles SET isLiked = :isLiked, updatedAtMillis = :now WHERE id = :articleId")
    suspend fun setArticleLiked(articleId: Long, isLiked: Boolean, now: Long = System.currentTimeMillis())

    @Query("""
        UPDATE articles SET
            coverImageUrl = :coverImageUrl,
            imageUrlsJson = :imageUrlsJson,
            videoUrl = :videoUrl,
            videoType = :videoType,
            videoUrlsJson = :videoUrlsJson,
            fullText = :fullText,
            excerpt = :excerpt,
            updatedAtMillis = :now
        WHERE id = :articleId
    """)
    suspend fun enrichArticleMedia(
        articleId: Long,
        coverImageUrl: String?,
        imageUrlsJson: String,
        videoUrl: String?,
        videoType: String,
        videoUrlsJson: String,
        fullText: String,
        excerpt: String,
        now: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM articles WHERE id = :articleId")
    suspend fun deleteArticleById(articleId: Long)

    @Query("""
        DELETE FROM articles
        WHERE sourceSiteId = :siteId
          AND (
              excerpt LIKE 'Saved from %'
              OR excerpt LIKE 'From %'
              OR fullText LIKE '%blocked preview scraping%'
              OR url = (SELECT url FROM sites WHERE id = :siteId)
              OR title = (SELECT domain FROM sites WHERE id = :siteId)
          )
    """)
    suspend fun deletePlaceholderArticlesForSite(siteId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertArticleCollectionCrossRef(ref: ArticleCollectionCrossRef)

    @Query("DELETE FROM article_collection_cross_ref WHERE articleId = :articleId AND collectionId = :collectionId")
    suspend fun deleteArticleCollectionCrossRef(articleId: Long, collectionId: Long)

    @Query("SELECT * FROM article_collection_cross_ref")
    fun observeAllArticleCollectionCrossRefs(): Flow<List<ArticleCollectionCrossRef>>

    // ---------- Per-Article Topics & Custom Feed Tag Subscriptions ----------
    @Query("SELECT * FROM article_topic_cross_ref")
    fun observeAllArticleTopicCrossRefs(): Flow<List<ArticleTopicCrossRef>>

    @Query("DELETE FROM article_topic_cross_ref WHERE articleId = :articleId")
    suspend fun clearTopicsForArticle(articleId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertArticleTopicCrossRef(ref: ArticleTopicCrossRef)

    @Query("UPDATE articles SET isAiTagged = :tagged, updatedAtMillis = :now WHERE id = :articleId")
    suspend fun setArticleAiTagged(articleId: Long, tagged: Boolean, now: Long = System.currentTimeMillis())

    @Query("SELECT * FROM articles WHERE isAiTagged = 0 ORDER BY publishedAtMillis DESC LIMIT :limit")
    suspend fun getUntaggedArticlesSnapshot(limit: Int): List<ArticleEntity>

    @Query("SELECT * FROM feed_topic_cross_ref")
    fun observeAllFeedTopicCrossRefs(): Flow<List<FeedTopicCrossRef>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFeedTopicCrossRef(ref: FeedTopicCrossRef)

    @Query("DELETE FROM feed_topic_cross_ref WHERE feedId = :feedId AND topicId = :topicId")
    suspend fun deleteFeedTopicCrossRef(feedId: Long, topicId: Long)
}
