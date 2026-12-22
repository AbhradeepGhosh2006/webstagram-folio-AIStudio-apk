package com.example.data.repository

import com.example.data.model.ArticleVideoItem
import com.example.data.model.CustomFeedWithCount
import com.example.data.model.FeedArticleItem
import com.example.data.model.LinkDraft
import com.example.data.model.SavedCollectionWithPreview
import com.example.data.model.TopicItem
import com.example.data.model.TopicWithSites
import com.example.data.model.VideoType
import com.example.data.model.WebSiteItem
import kotlinx.coroutines.flow.Flow

data class NewArticlePayload(
    val url: String,
    val title: String,
    val excerpt: String,
    val fullText: String,
    val coverImageUrl: String?,
    val videoUrl: String?,
    val videoType: VideoType,
    val publishedAtMillis: Long,
    val imageUrls: List<String> = emptyList(),
    val videos: List<ArticleVideoItem> = emptyList()
)

/**
 * Cloud-ready repository abstraction ("backdoor" seam).
 *
 * Currently backed by [LocalRoomFolioRepository]. To migrate to Firebase Firestore
 * or any remote backend later, implement this interface against the remote store
 * (optionally wiring [FolioSyncAdapter] for offline-first delta syncing) without
 * modifying any ViewModel or Compose screen.
 */
interface FolioRepository {

    // Sites & Feeds
    fun observeAllSites(): Flow<List<WebSiteItem>>
    fun observeSitesInFeed(feedId: Long): Flow<List<WebSiteItem>>
    fun observeSitesForTopic(topicId: Long): Flow<List<WebSiteItem>>
    fun observeSitesInCollection(collectionId: Long): Flow<List<WebSiteItem>>
    fun observeAllSavedSites(): Flow<List<WebSiteItem>>
    fun observeSiteById(siteId: Long): Flow<WebSiteItem?>

    // Individual Articles (News Feed stream inside Custom Feeds / Main Feed)
    fun observeAllArticles(): Flow<List<FeedArticleItem>>
    fun observeArticlesInFeed(feedId: Long): Flow<List<FeedArticleItem>>
    fun observeArticlesForTopic(topicId: Long): Flow<List<FeedArticleItem>>
    fun observeArticlesInCollection(collectionId: Long): Flow<List<FeedArticleItem>>
    fun observeAllSavedArticles(): Flow<List<FeedArticleItem>>
    suspend fun insertArticlesForSite(siteId: Long, articles: List<NewArticlePayload>): Int
    suspend fun countArticlesForSite(siteId: Long): Int
    suspend fun setArticleRead(articleId: Long, isRead: Boolean)
    suspend fun setArticleLiked(articleId: Long, isLiked: Boolean)
    suspend fun saveFullArticleContent(
        articleId: Long,
        fullText: String,
        excerpt: String,
        imageUrls: List<String>,
        videos: List<ArticleVideoItem>,
        markForRetag: Boolean = false
    )
    suspend fun deleteArticle(articleId: Long)
    suspend fun deletePlaceholderArticlesForSite(siteId: Long)
    suspend fun toggleArticleInCollection(articleId: Long, collectionId: Long, included: Boolean)

    suspend fun saveDraft(draft: LinkDraft): Long
    suspend fun updateSiteContent(
        siteId: Long,
        title: String,
        excerpt: String,
        fullText: String,
        coverImageUrl: String?,
        videoUrl: String?,
        videoTypeName: String
    )
    suspend fun setSiteRead(siteId: Long, isRead: Boolean)
    suspend fun setSiteLiked(siteId: Long, isLiked: Boolean)
    suspend fun deleteSite(siteId: Long)
    suspend fun getSiteByUrl(url: String): WebSiteItem?
    suspend fun getAllSiteUrls(): List<Pair<Long, String>>

    // Flat Multi-Topic Management
    fun observeTopicsWithSites(): Flow<List<TopicWithSites>>
    fun observeAllTopics(): Flow<List<TopicItem>>
    suspend fun createOrGetTopic(name: String, isAiGenerated: Boolean = false): Long
    suspend fun renameTopic(topicId: Long, newName: String)
    suspend fun deleteTopic(topicId: Long)
    suspend fun setTopicsForSite(siteId: Long, topicNames: List<String>, isAiGenerated: Boolean = false)
    suspend fun setTopicsForArticle(articleId: Long, topicNames: List<String>, isAiGenerated: Boolean = false)
    suspend fun markArticleAiTagged(articleId: Long)
    suspend fun getUntaggedArticlesSnapshot(limit: Int = 8): List<FeedArticleItem>

    // Strictly Isolated Custom Feeds (Reddit-style) — support both websites and tags
    fun observeCustomFeedsWithCount(): Flow<List<CustomFeedWithCount>>
    suspend fun createCustomFeed(name: String, description: String = "", iconKey: String = "layers"): Long
    suspend fun updateCustomFeed(feedId: Long, name: String, description: String, iconKey: String)
    suspend fun deleteCustomFeed(feedId: Long)
    suspend fun toggleSiteInFeed(siteId: Long, feedId: Long, included: Boolean)
    suspend fun toggleTopicInFeed(topicId: Long, feedId: Long, included: Boolean)
    suspend fun setFeedsForSite(siteId: Long, feedIds: Set<Long>)

    // Instagram-Style Saved Collections
    fun observeCollectionsWithPreview(): Flow<List<SavedCollectionWithPreview>>
    suspend fun createCollection(name: String): Long
    suspend fun renameCollection(collectionId: Long, newName: String)
    suspend fun deleteCollection(collectionId: Long)
    suspend fun toggleSiteInCollection(siteId: Long, collectionId: Long, included: Boolean)
    suspend fun setCollectionsForSite(siteId: Long, collectionIds: Set<Long>)

    // Optional starter sample data (user-triggered only)
    suspend fun loadSampleLibrary()
    suspend fun hasAnySites(): Boolean
}

/**
 * Extension point for future cloud synchronization (e.g., Firestore).
 * Every Room entity already stores `remoteId`, `updatedAtMillis`, and `syncState`.
 */
interface FolioSyncAdapter {
    suspend fun pushPendingChanges()
    suspend fun pullRemoteChanges(sinceMillis: Long)
}
