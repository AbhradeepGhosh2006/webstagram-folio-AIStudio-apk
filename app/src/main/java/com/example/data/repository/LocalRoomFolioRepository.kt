package com.example.data.repository

import com.example.data.local.ArticleCollectionCrossRef
import com.example.data.local.ArticleEntity
import com.example.data.local.ArticleTopicCrossRef
import com.example.data.local.CustomFeedEntity
import com.example.data.local.FeedTopicCrossRef
import com.example.data.local.FolioDao
import com.example.data.local.SavedCollectionEntity
import com.example.data.local.SiteCollectionCrossRef
import com.example.data.local.SiteEntity
import com.example.data.local.SiteFeedCrossRef
import com.example.data.local.SiteTopicCrossRef
import com.example.data.local.SiteWithRelations
import com.example.data.local.TopicEntity
import com.example.data.model.ArticleVideoItem
import com.example.data.model.CustomFeedItem
import com.example.data.model.CustomFeedWithCount
import com.example.data.model.FeedArticleItem
import com.example.data.model.LinkDraft
import com.example.data.model.SavedCollectionItem
import com.example.data.model.SavedCollectionWithPreview
import com.example.data.model.SyncState
import com.example.data.model.TopicItem
import com.example.data.model.TopicWithSites
import com.example.data.model.VideoType
import com.example.data.model.WebSiteItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

class LocalRoomFolioRepository(
    private val dao: FolioDao
) : FolioRepository {

    override fun observeAllSites(): Flow<List<WebSiteItem>> =
        dao.observeAllSitesWithRelations().map { list -> list.map { it.toDomain() } }

    override fun observeSitesInFeed(feedId: Long): Flow<List<WebSiteItem>> =
        dao.observeSitesInFeed(feedId).map { list -> list.map { it.toDomain() } }

    override fun observeSitesForTopic(topicId: Long): Flow<List<WebSiteItem>> =
        dao.observeSitesForTopic(topicId).map { list -> list.map { it.toDomain() } }

    override fun observeSitesInCollection(collectionId: Long): Flow<List<WebSiteItem>> =
        dao.observeSitesInCollection(collectionId).map { list -> list.map { it.toDomain() } }

    override fun observeAllSavedSites(): Flow<List<WebSiteItem>> =
        dao.observeAllSavedSites().map { list -> list.map { it.toDomain() } }

    override fun observeSiteById(siteId: Long): Flow<WebSiteItem?> =
        dao.observeSiteById(siteId).map { it?.toDomain() }

    // ---------- Individual Articles ----------
    private fun mapArticlesFlow(articlesFlow: Flow<List<ArticleEntity>>): Flow<List<FeedArticleItem>> =
        combine(
            articlesFlow,
            dao.observeAllSitesWithRelations(),
            dao.observeAllArticleCollectionCrossRefs(),
            dao.observeAllArticleTopicCrossRefs(),
            dao.observeAllTopics()
        ) { articles, sitesWithRelations, articleCollectionRefs, articleTopicRefs, allTopicEntities ->
            val siteMap = sitesWithRelations.associateBy { it.site.id }
            val savedByArticle = articleCollectionRefs.groupBy({ it.articleId }, { it.collectionId })
            val topicEntityMap = allTopicEntities.associateBy { it.id }
            val topicIdsByArticle = articleTopicRefs.groupBy({ it.articleId }, { it.topicId })
            articles.mapNotNull { art ->
                val parent = siteMap[art.sourceSiteId] ?: return@mapNotNull null
                val parsedImages = decodeStringListJson(art.imageUrlsJson)
                val coverUrl = art.coverImageUrl ?: parsedImages.firstOrNull() ?: parent.site.coverImageUrl
                val mergedImages = if (parsedImages.isNotEmpty()) {
                    parsedImages
                } else {
                    listOfNotNull(coverUrl)
                }
                val parsedVideos = decodeVideosJson(art.videoUrlsJson)
                val legacyVideoType = runCatching { VideoType.valueOf(art.videoType) }.getOrDefault(VideoType.NONE)
                val mergedVideos = if (parsedVideos.isNotEmpty()) {
                    parsedVideos
                } else if (legacyVideoType != VideoType.NONE && !art.videoUrl.isNullOrBlank()) {
                    listOf(ArticleVideoItem(url = art.videoUrl, type = legacyVideoType, thumbnailUrl = null))
                } else {
                    emptyList()
                }
                val primaryVideo = mergedVideos.firstOrNull()
                // Strict per-article tags: never blindly inherit the parent website's tags
                val ownTopics = topicIdsByArticle[art.id].orEmpty()
                    .mapNotNull { topicEntityMap[it]?.toDomain() }
                    .sortedBy { it.name.lowercase() }
                FeedArticleItem(
                    id = art.id,
                    sourceSiteId = art.sourceSiteId,
                    sourceDomain = parent.site.domain,
                    sourceTitle = parent.site.title,
                    sourceFaviconUrl = parent.site.faviconUrl,
                    url = art.url,
                    title = art.title,
                    excerpt = art.excerpt,
                    fullText = art.fullText,
                    coverImageUrl = coverUrl,
                    videoUrl = primaryVideo?.url ?: art.videoUrl,
                    videoType = primaryVideo?.type ?: legacyVideoType,
                    publishedAtMillis = art.publishedAtMillis,
                    isRead = art.isRead,
                    isLiked = art.isLiked,
                    topics = ownTopics,
                    feedIds = parent.feeds.map { it.id }.toSet(),
                    collectionIds = savedByArticle[art.id].orEmpty().toSet(),
                    remoteId = art.remoteId,
                    updatedAtMillis = art.updatedAtMillis,
                    syncState = runCatching { SyncState.valueOf(art.syncState) }.getOrDefault(SyncState.LOCAL_ONLY),
                    imageUrls = mergedImages,
                    videos = mergedVideos,
                    isAiTagged = art.isAiTagged
                )
            }
        }

    override fun observeAllArticles(): Flow<List<FeedArticleItem>> =
        mapArticlesFlow(dao.observeAllArticles())

    override fun observeArticlesInFeed(feedId: Long): Flow<List<FeedArticleItem>> =
        mapArticlesFlow(dao.observeArticlesInFeed(feedId))

    override fun observeArticlesForTopic(topicId: Long): Flow<List<FeedArticleItem>> =
        mapArticlesFlow(dao.observeArticlesForTopic(topicId))

    override fun observeArticlesInCollection(collectionId: Long): Flow<List<FeedArticleItem>> =
        mapArticlesFlow(dao.observeArticlesInCollection(collectionId))

    override fun observeAllSavedArticles(): Flow<List<FeedArticleItem>> =
        mapArticlesFlow(dao.observeAllSavedArticles())

    override suspend fun insertArticlesForSite(siteId: Long, articles: List<NewArticlePayload>): Int {
        if (articles.isEmpty()) return 0
        var insertedCount = 0
        val now = System.currentTimeMillis()
        for (payload in articles) {
            val normalizedImages = payload.imageUrls
                .ifEmpty { listOfNotNull(payload.coverImageUrl) }
                .distinct()
            val normalizedVideos = payload.videos.ifEmpty {
                if (payload.videoType != VideoType.NONE && !payload.videoUrl.isNullOrBlank()) {
                    listOf(ArticleVideoItem(url = payload.videoUrl, type = payload.videoType, thumbnailUrl = null))
                } else emptyList()
            }.distinctBy { it.url }

            val primaryCover = payload.coverImageUrl ?: normalizedImages.firstOrNull()
            val primaryVideo = normalizedVideos.firstOrNull()
            val imagesJson = encodeStringListJson(normalizedImages)
            val videosJson = encodeVideosJson(normalizedVideos)

            val existing = dao.getArticleByUrl(payload.url)
            if (existing == null) {
                val id = dao.insertArticleIgnore(
                    ArticleEntity(
                        sourceSiteId = siteId,
                        url = payload.url,
                        title = payload.title,
                        excerpt = payload.excerpt,
                        fullText = payload.fullText,
                        coverImageUrl = primaryCover,
                        videoUrl = primaryVideo?.url ?: payload.videoUrl,
                        videoType = (primaryVideo?.type ?: payload.videoType).name,
                        publishedAtMillis = payload.publishedAtMillis,
                        imageUrlsJson = imagesJson,
                        videoUrlsJson = videosJson
                    )
                )
                if (id != -1L) insertedCount++
            } else {
                // Enrich existing article when fresh fetch discovers more images, videos, or richer text
                val existingImages = decodeStringListJson(existing.imageUrlsJson)
                    .ifEmpty { listOfNotNull(existing.coverImageUrl) }
                val existingVideos = decodeVideosJson(existing.videoUrlsJson).ifEmpty {
                    val vt = runCatching { VideoType.valueOf(existing.videoType) }.getOrDefault(VideoType.NONE)
                    if (vt != VideoType.NONE && !existing.videoUrl.isNullOrBlank()) {
                        listOf(ArticleVideoItem(existing.videoUrl, vt, null))
                    } else emptyList()
                }
                val mergedImages = (existingImages + normalizedImages).distinct().take(12)
                val mergedVideos = (existingVideos + normalizedVideos).distinctBy { it.url }.take(8)
                val hasMoreImages = mergedImages.size > existingImages.size
                val hasMoreVideos = mergedVideos.size > existingVideos.size
                val hasRicherText = payload.fullText.length > existing.fullText.length + 40
                val missingCover = existing.coverImageUrl.isNullOrBlank() && !primaryCover.isNullOrBlank()
                if (hasMoreImages || hasMoreVideos || hasRicherText || missingCover) {
                    val updatedCover = existing.coverImageUrl?.takeIf { it.isNotBlank() } ?: primaryCover
                    val updatedPrimaryVideo = mergedVideos.firstOrNull()
                    dao.enrichArticleMedia(
                        articleId = existing.id,
                        coverImageUrl = updatedCover,
                        imageUrlsJson = encodeStringListJson(mergedImages),
                        videoUrl = updatedPrimaryVideo?.url ?: existing.videoUrl,
                        videoType = (updatedPrimaryVideo?.type ?: runCatching { VideoType.valueOf(existing.videoType) }.getOrDefault(VideoType.NONE)).name,
                        videoUrlsJson = encodeVideosJson(mergedVideos),
                        fullText = if (hasRicherText) payload.fullText else existing.fullText,
                        excerpt = if (payload.excerpt.length > existing.excerpt.length) payload.excerpt else existing.excerpt,
                        now = now
                    )
                }
            }
        }
        return insertedCount
    }

    override suspend fun countArticlesForSite(siteId: Long): Int =
        dao.countArticlesForSite(siteId)

    override suspend fun setArticleRead(articleId: Long, isRead: Boolean) {
        dao.setArticleRead(articleId, isRead)
    }

    override suspend fun setArticleLiked(articleId: Long, isLiked: Boolean) {
        dao.setArticleLiked(articleId, isLiked)
    }

    override suspend fun saveFullArticleContent(
        articleId: Long,
        fullText: String,
        excerpt: String,
        imageUrls: List<String>,
        videos: List<ArticleVideoItem>,
        markForRetag: Boolean
    ) {
        val existing = dao.getArticleById(articleId) ?: return
        val existingImages = decodeStringListJson(existing.imageUrlsJson)
            .ifEmpty { listOfNotNull(existing.coverImageUrl) }
        val existingVideos = decodeVideosJson(existing.videoUrlsJson).ifEmpty {
            val vt = runCatching { VideoType.valueOf(existing.videoType) }.getOrDefault(VideoType.NONE)
            if (vt != VideoType.NONE && !existing.videoUrl.isNullOrBlank()) {
                listOf(ArticleVideoItem(existing.videoUrl, vt, null))
            } else emptyList()
        }
        val mergedImages = (existingImages + imageUrls).distinct().take(12)
        val mergedVideos = (existingVideos + videos).distinctBy { it.url }.take(8)
        val updatedCover = existing.coverImageUrl?.takeIf { it.isNotBlank() } ?: mergedImages.firstOrNull()
        val primaryVideo = mergedVideos.firstOrNull()
        val bestText = if (fullText.length > existing.fullText.length) fullText else existing.fullText
        val bestExcerpt = if (existing.excerpt.startsWith("From ") || existing.excerpt.startsWith("Saved from ") || existing.excerpt.length < 40) {
            excerpt.ifBlank { existing.excerpt }
        } else {
            existing.excerpt
        }
        dao.enrichArticleMedia(
            articleId = articleId,
            coverImageUrl = updatedCover,
            imageUrlsJson = encodeStringListJson(mergedImages),
            videoUrl = primaryVideo?.url ?: existing.videoUrl,
            videoType = (primaryVideo?.type ?: runCatching { VideoType.valueOf(existing.videoType) }.getOrDefault(VideoType.NONE)).name,
            videoUrlsJson = encodeVideosJson(mergedVideos),
            fullText = bestText,
            excerpt = bestExcerpt
        )
        if (markForRetag) {
            dao.setArticleAiTagged(articleId, false)
        }
    }

    override suspend fun deleteArticle(articleId: Long) {
        dao.deleteArticleById(articleId)
    }

    override suspend fun deletePlaceholderArticlesForSite(siteId: Long) {
        dao.deletePlaceholderArticlesForSite(siteId)
    }

    override suspend fun toggleArticleInCollection(articleId: Long, collectionId: Long, included: Boolean) {
        if (included) {
            dao.insertArticleCollectionCrossRef(
                ArticleCollectionCrossRef(articleId = articleId, collectionId = collectionId)
            )
        } else {
            dao.deleteArticleCollectionCrossRef(articleId = articleId, collectionId = collectionId)
        }
    }

    override suspend fun saveDraft(draft: LinkDraft): Long {
        val now = System.currentTimeMillis()
        val existing = dao.getSiteByUrl(draft.url)
        val siteId = if (existing != null) {
            dao.updateSite(
                existing.copy(
                    title = draft.title,
                    excerpt = draft.excerpt,
                    fullText = draft.fullText,
                    coverImageUrl = draft.coverImageUrl ?: existing.coverImageUrl,
                    faviconUrl = draft.faviconUrl ?: existing.faviconUrl,
                    videoUrl = draft.videoUrl ?: existing.videoUrl,
                    videoType = draft.videoType.name,
                    updatedAtMillis = now
                )
            )
            existing.id
        } else {
            dao.insertSite(
                SiteEntity(
                    url = draft.url,
                    domain = draft.domain,
                    title = draft.title,
                    excerpt = draft.excerpt,
                    fullText = draft.fullText,
                    coverImageUrl = draft.coverImageUrl,
                    faviconUrl = draft.faviconUrl,
                    videoUrl = draft.videoUrl,
                    videoType = draft.videoType.name,
                    addedAtMillis = now,
                    updatedAtMillis = now
                )
            )
        }

        setTopicsForSite(siteId, draft.selectedTopics, isAiGenerated = draft.isAiGenerated)
        setFeedsForSite(siteId, draft.selectedFeedIds)
        setCollectionsForSite(siteId, draft.selectedCollectionIds)
        return siteId
    }

    override suspend fun updateSiteContent(
        siteId: Long,
        title: String,
        excerpt: String,
        fullText: String,
        coverImageUrl: String?,
        videoUrl: String?,
        videoTypeName: String
    ) {
        val existing = dao.getSiteById(siteId) ?: return
        dao.updateSite(
            existing.copy(
                title = title,
                excerpt = excerpt,
                fullText = fullText,
                coverImageUrl = coverImageUrl ?: existing.coverImageUrl,
                videoUrl = videoUrl ?: existing.videoUrl,
                videoType = if (videoUrl != null) videoTypeName else existing.videoType,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    override suspend fun setSiteRead(siteId: Long, isRead: Boolean) {
        dao.setSiteRead(siteId, isRead)
    }

    override suspend fun setSiteLiked(siteId: Long, isLiked: Boolean) {
        dao.setSiteLiked(siteId, isLiked)
    }

    override suspend fun deleteSite(siteId: Long) {
        dao.deleteSiteById(siteId)
    }

    override suspend fun getSiteByUrl(url: String): WebSiteItem? {
        val entity = dao.getSiteByUrl(url) ?: return null
        return WebSiteItem(
            id = entity.id,
            url = entity.url,
            domain = entity.domain,
            title = entity.title,
            excerpt = entity.excerpt,
            fullText = entity.fullText,
            coverImageUrl = entity.coverImageUrl,
            faviconUrl = entity.faviconUrl,
            videoUrl = entity.videoUrl,
            videoType = runCatching { VideoType.valueOf(entity.videoType) }.getOrDefault(VideoType.NONE),
            addedAtMillis = entity.addedAtMillis,
            isRead = entity.isRead,
            isLiked = entity.isLiked
        )
    }

    override suspend fun getAllSiteUrls(): List<Pair<Long, String>> =
        dao.getAllSitesSnapshot().map { it.id to it.url }

    override fun observeTopicsWithSites(): Flow<List<TopicWithSites>> =
        combine(
            dao.observeAllTopics(),
            dao.observeAllArticles(),
            dao.observeAllArticleTopicCrossRefs(),
            dao.observeAllSitesWithRelations(),
            dao.observeAllTopicCrossRefs()
        ) { topics, articles, articleTopicRefs, sites, siteTopicRefs ->
            val articleById = articles.associateBy { it.id }
            val siteById = sites.associateBy { it.site.id }
            val articleIdsByTopic = articleTopicRefs.groupBy({ it.topicId }, { it.articleId })
            val siteIdsByTopic = siteTopicRefs.groupBy({ it.topicId }, { it.siteId })
            topics.map { topicEntity ->
                val linkedArticles = articleIdsByTopic[topicEntity.id].orEmpty()
                    .mapNotNull { articleById[it] }
                    .sortedByDescending { it.publishedAtMillis }
                val linkedSites = siteIdsByTopic[topicEntity.id].orEmpty()
                    .mapNotNull { siteById[it] }
                    .sortedByDescending { it.site.addedAtMillis }
                val distinctArticleSites = linkedArticles.map { it.sourceSiteId }.toSet().size
                val previewImages = linkedArticles.mapNotNull { it.coverImageUrl }
                    .ifEmpty { linkedSites.mapNotNull { it.site.coverImageUrl } }
                    .distinct()
                    .take(4)
                TopicWithSites(
                    topic = topicEntity.toDomain(),
                    siteCount = maxOf(distinctArticleSites, linkedSites.size),
                    previewImageUrls = previewImages,
                    articleCount = linkedArticles.size
                )
            }.sortedWith(
                compareByDescending<TopicWithSites> { it.articleCount }
                    .thenByDescending { it.siteCount }
                    .thenBy { it.topic.name.lowercase() }
            )
        }

    override fun observeAllTopics(): Flow<List<TopicItem>> =
        dao.observeAllTopics().map { list -> list.map { it.toDomain() } }

    override suspend fun createOrGetTopic(name: String, isAiGenerated: Boolean): Long {
        val clean = cleanTopicName(name)
        val normalized = clean.lowercase()
        val existing = dao.getTopicByNormalizedName(normalized)
        if (existing != null) return existing.id

        val inserted = dao.insertTopic(
            TopicEntity(
                name = clean,
                normalizedName = normalized,
                colorSeed = abs(normalized.hashCode()) % 8,
                isAiGenerated = isAiGenerated
            )
        )
        return if (inserted != -1L) inserted else dao.getTopicByNormalizedName(normalized)!!.id
    }

    override suspend fun renameTopic(topicId: Long, newName: String) {
        val existing = dao.getTopicById(topicId) ?: return
        val clean = cleanTopicName(newName)
        if (clean.isBlank()) return
        val normalized = clean.lowercase()
        val collision = dao.getTopicByNormalizedName(normalized)
        if (collision != null && collision.id != topicId) return
        dao.updateTopic(
            existing.copy(
                name = clean,
                normalizedName = normalized,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    override suspend fun deleteTopic(topicId: Long) {
        dao.deleteTopicById(topicId)
    }

    override suspend fun setTopicsForSite(siteId: Long, topicNames: List<String>, isAiGenerated: Boolean) {
        dao.clearTopicsForSite(siteId)
        val distinctNames = topicNames
            .map { cleanTopicName(it) }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
        for (name in distinctNames) {
            val topicId = createOrGetTopic(name, isAiGenerated = isAiGenerated)
            dao.insertSiteTopicCrossRef(SiteTopicCrossRef(siteId = siteId, topicId = topicId))
        }
    }

    override suspend fun setTopicsForArticle(articleId: Long, topicNames: List<String>, isAiGenerated: Boolean) {
        dao.clearTopicsForArticle(articleId)
        val distinctNames = topicNames
            .map { cleanTopicName(it) }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
        for (name in distinctNames) {
            val topicId = createOrGetTopic(name, isAiGenerated = isAiGenerated)
            dao.insertArticleTopicCrossRef(ArticleTopicCrossRef(articleId = articleId, topicId = topicId))
        }
        dao.setArticleAiTagged(articleId, true)
    }

    override suspend fun markArticleAiTagged(articleId: Long) {
        dao.setArticleAiTagged(articleId, true)
    }

    override suspend fun getUntaggedArticlesSnapshot(limit: Int): List<FeedArticleItem> {
        val raw = dao.getUntaggedArticlesSnapshot(limit)
        if (raw.isEmpty()) return emptyList()
        val sitesById = dao.getAllSitesSnapshot().associateBy { it.id }
        return raw.mapNotNull { art ->
            val parent = sitesById[art.sourceSiteId] ?: return@mapNotNull null
            FeedArticleItem(
                id = art.id,
                sourceSiteId = art.sourceSiteId,
                sourceDomain = parent.domain,
                sourceTitle = parent.title,
                sourceFaviconUrl = parent.faviconUrl,
                url = art.url,
                title = art.title,
                excerpt = art.excerpt,
                fullText = art.fullText,
                coverImageUrl = art.coverImageUrl,
                videoUrl = art.videoUrl,
                videoType = runCatching { VideoType.valueOf(art.videoType) }.getOrDefault(VideoType.NONE),
                publishedAtMillis = art.publishedAtMillis,
                isRead = art.isRead,
                isLiked = art.isLiked,
                isAiTagged = art.isAiTagged
            )
        }
    }

    override fun observeCustomFeedsWithCount(): Flow<List<CustomFeedWithCount>> =
        combine(
            dao.observeAllCustomFeeds(),
            dao.observeAllFeedCrossRefs(),
            dao.observeAllFeedTopicCrossRefs()
        ) { feeds, siteRefs, topicRefs ->
            val siteCounts = siteRefs.groupingBy { it.feedId }.eachCount()
            val topicsByFeed = topicRefs.groupBy({ it.feedId }, { it.topicId })
            feeds.map { feed ->
                val feedTopics = topicsByFeed[feed.id].orEmpty().toSet()
                CustomFeedWithCount(
                    feed = feed.toDomain(),
                    siteCount = siteCounts[feed.id] ?: 0,
                    topicCount = feedTopics.size,
                    topicIds = feedTopics
                )
            }
        }

    override suspend fun createCustomFeed(name: String, description: String, iconKey: String): Long {
        return dao.insertCustomFeed(
            CustomFeedEntity(
                name = name.trim(),
                description = description.trim(),
                iconKey = iconKey,
                sortOrder = (System.currentTimeMillis() / 1000L).toInt()
            )
        )
    }

    override suspend fun updateCustomFeed(feedId: Long, name: String, description: String, iconKey: String) {
        val existing = dao.getCustomFeedById(feedId) ?: return
        dao.updateCustomFeed(
            existing.copy(
                name = name.trim(),
                description = description.trim(),
                iconKey = iconKey,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    override suspend fun deleteCustomFeed(feedId: Long) {
        dao.deleteCustomFeedById(feedId)
    }

    override suspend fun toggleSiteInFeed(siteId: Long, feedId: Long, included: Boolean) {
        if (included) {
            dao.insertSiteFeedCrossRef(SiteFeedCrossRef(siteId = siteId, feedId = feedId))
        } else {
            dao.deleteSiteFeedCrossRef(siteId = siteId, feedId = feedId)
        }
    }

    override suspend fun toggleTopicInFeed(topicId: Long, feedId: Long, included: Boolean) {
        if (included) {
            dao.insertFeedTopicCrossRef(FeedTopicCrossRef(feedId = feedId, topicId = topicId))
        } else {
            dao.deleteFeedTopicCrossRef(feedId = feedId, topicId = topicId)
        }
    }

    override suspend fun setFeedsForSite(siteId: Long, feedIds: Set<Long>) {
        dao.clearFeedsForSite(siteId)
        for (feedId in feedIds) {
            dao.insertSiteFeedCrossRef(SiteFeedCrossRef(siteId = siteId, feedId = feedId))
        }
    }

    override fun observeCollectionsWithPreview(): Flow<List<SavedCollectionWithPreview>> =
        combine(
            dao.observeAllCollections(),
            dao.observeAllArticles(),
            dao.observeAllArticleCollectionCrossRefs()
        ) { collections, articles, articleRefs ->
            val articleById = articles.associateBy { it.id }
            val refsByCollection = articleRefs.groupBy { it.collectionId }
            collections.map { collection ->
                val ordered = refsByCollection[collection.id].orEmpty()
                    .sortedByDescending { it.savedAtMillis }
                    .mapNotNull { articleById[it.articleId] }
                SavedCollectionWithPreview(
                    collection = collection.toDomain(),
                    siteCount = ordered.size,
                    previewImageUrls = ordered.mapNotNull { it.coverImageUrl }.take(4)
                )
            }
        }

    override suspend fun createCollection(name: String): Long =
        dao.insertCollection(SavedCollectionEntity(name = name.trim()))

    override suspend fun renameCollection(collectionId: Long, newName: String) {
        val existing = dao.getCollectionById(collectionId) ?: return
        dao.updateCollection(
            existing.copy(
                name = newName.trim(),
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    override suspend fun deleteCollection(collectionId: Long) {
        dao.deleteCollectionById(collectionId)
    }

    override suspend fun toggleSiteInCollection(siteId: Long, collectionId: Long, included: Boolean) {
        if (included) {
            dao.insertSiteCollectionCrossRef(
                SiteCollectionCrossRef(siteId = siteId, collectionId = collectionId)
            )
        } else {
            dao.deleteSiteCollectionCrossRef(siteId = siteId, collectionId = collectionId)
        }
    }

    override suspend fun setCollectionsForSite(siteId: Long, collectionIds: Set<Long>) {
        dao.clearCollectionsForSite(siteId)
        for (collectionId in collectionIds) {
            dao.insertSiteCollectionCrossRef(
                SiteCollectionCrossRef(siteId = siteId, collectionId = collectionId)
            )
        }
    }

    override suspend fun hasAnySites(): Boolean = dao.countSites() > 0

    override suspend fun loadSampleLibrary() {
        val now = System.currentTimeMillis()
        val vfxFeedId = createCustomFeed(
            name = "VFX Websites",
            description = "Compositing, CG breakdowns, and real-time shader deep dives.",
            iconKey = "movie_filter"
        )
        val cookingFeedId = createCustomFeed(
            name = "Weekend Kitchen",
            description = "Handmade pasta, slow sauces, and technique-first recipes.",
            iconKey = "restaurant"
        )

        val watchLaterId = createCollection("Watch Later")
        val inspoId = createCollection("Visual Inspiration")

        // Website 1: fxguide.com (covers BOTH Filmmaking and VFX)
        val site1Id = saveDraft(
            LinkDraft(
                url = "https://www.fxguide.com",
                domain = "fxguide.com",
                title = "fxguide — VFX & Filmmaking Breakdowns",
                excerpt = "In-depth visual effects breakdowns, compositing deep dives, and behind-the-scenes interviews.",
                fullText = "fxguide covers feature film VFX, virtual production, and modern cinematography workflows.",
                coverImageUrl = "drawable://img_sample_vfx_1797878471852",
                faviconUrl = null,
                videoUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4",
                videoType = VideoType.DIRECT_MEDIA,
                suggestedTopics = listOf("Filmmaking", "VFX", "Cinematography"),
                selectedTopics = listOf("Filmmaking", "VFX", "Cinematography"),
                selectedFeedIds = setOf(vfxFeedId),
                isAiGenerated = true
            )
        )
        val fxArticles = listOf(
            NewArticlePayload(
                url = "https://www.fxguide.com/featured/neon-alley-breakdown",
                title = "Inside the Rain-Soaked Cyber Street VFX Breakdown",
                excerpt = "How a 14-artist compositing unit blended practical wet-down plates with procedural Houdini atmosphere and real-time neon reflections to sell an entire futuristic block in camera.",
                fullText = "How a 14-artist compositing unit blended practical wet-down plates with procedural Houdini atmosphere and real-time neon reflections to sell an entire futuristic block in camera.\n\nInstead of building the full city street from scratch, the filmmaking crew shot two practical foreground storefronts under controlled rain towers. LIDAR scans were captured on set so the VFX supervisors could drop wireframe extensions seamlessly behind the hero vehicle.\n\nLighting passes used spectral HDRI probes taken every thirty minutes to keep puddle reflections locked to the shifting tungsten and cyan practical tubes.",
                coverImageUrl = "drawable://img_sample_vfx_1797878471852",
                videoUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4",
                videoType = VideoType.DIRECT_MEDIA,
                publishedAtMillis = now - 3_600_000L * 2,
                imageUrls = listOf(
                    "drawable://img_sample_vfx_1797878471852",
                    "drawable://img_sample_film_1797878472944"
                ),
                videos = listOf(
                    ArticleVideoItem(
                        url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4",
                        type = VideoType.DIRECT_MEDIA,
                        thumbnailUrl = "drawable://img_sample_vfx_1797878471852"
                    )
                )
            ),
            NewArticlePayload(
                url = "https://www.fxguide.com/featured/realtime-crowd-sims",
                title = "Scaling Real-Time Crowd Sims With USD & GPU Instancing",
                excerpt = "A practical look at how studio supervisors cut overnight simulation queues by moving 40,000 animated extras into GPU-instanced USD caches for interactive lighting reviews.",
                fullText = "A practical look at how studio supervisors cut overnight simulation queues by moving 40,000 animated extras into GPU-instanced USD caches for interactive lighting reviews.\n\nDirectors can now walk virtual sets and adjust lens blocking while seeing live motion timing instead of waiting 12 hours for flipbooks.",
                coverImageUrl = "drawable://img_sample_vfx_1797878471852",
                videoUrl = null,
                videoType = VideoType.NONE,
                publishedAtMillis = now - 86_400_000L * 24,
                imageUrls = listOf(
                    "drawable://img_sample_vfx_1797878471852",
                    "drawable://img_sample_film_1797878472944",
                    "drawable://img_sample_cooking_1797878472572"
                )
            )
        )
        insertArticlesForSite(site1Id, fxArticles)

        // Website 2: ascmag.com (Filmmaking + Cinematography ONLY — NOT VFX!)
        val site2Id = saveDraft(
            LinkDraft(
                url = "https://ascmag.com",
                domain = "ascmag.com",
                title = "American Cinematographer",
                excerpt = "Lighting setups, lens tests, and camera movement essays from working cinematographers.",
                fullText = "American Cinematographer explores the art and craft of visual storytelling on set.",
                coverImageUrl = "drawable://img_sample_film_1797878472944",
                faviconUrl = null,
                videoUrl = null,
                videoType = VideoType.NONE,
                suggestedTopics = listOf("Filmmaking", "Cinematography"),
                selectedTopics = listOf("Filmmaking", "Cinematography"),
                selectedFeedIds = emptySet(),
                isAiGenerated = true
            )
        )
        insertArticlesForSite(
            site2Id,
            listOf(
                NewArticlePayload(
                    url = "https://ascmag.com/articles/anamorphic-dolly-lighting",
                    title = "Blocking Anamorphic Dolly Moves in Tight Tungsten Rooms",
                    excerpt = "Why veteran directors of photography still reach for curved track and a single bounced 2K fresnel when staging intimate dialogue scenes with moody teal-and-amber contrast.",
                    fullText = "Why veteran directors of photography still reach for curved track and a single bounced 2K fresnel when staging intimate dialogue scenes with moody teal-and-amber contrast.\n\nPairing a 65mm anamorphic prime at T2.8 kept the background soft enough to hide small-room edges while retaining crisp eyelights across every emotional turn.",
                    coverImageUrl = "drawable://img_sample_film_1797878472944",
                    videoUrl = null,
                    videoType = VideoType.NONE,
                    publishedAtMillis = now - 3_600_000L * 5
                ),
                NewArticlePayload(
                    url = "https://ascmag.com/articles/negative-fill-night-exteriors",
                    title = "Shaping Sodium-Vapor Night Exteriors With Negative Fill",
                    excerpt = "How giant 20x20 solids keep rain-slicked streets feeling grounded and three-dimensional instead of washed out by ambient skylight.",
                    fullText = "How giant 20x20 solids keep rain-slicked streets feeling grounded and three-dimensional instead of washed out by ambient skylight.\n\nCarving contrast away from camera lets practical window glows carry the entire frame naturally.",
                    coverImageUrl = "drawable://img_sample_film_1797878472944",
                    videoUrl = null,
                    videoType = VideoType.NONE,
                    publishedAtMillis = now - 3_600_000L * 40
                )
            )
        )

        // Website 3: seriouseats.com (isolated to Weekend Kitchen custom feed!)
        val site3Id = saveDraft(
            LinkDraft(
                url = "https://www.seriouseats.com",
                domain = "seriouseats.com",
                title = "Serious Eats — Technique-First Cooking",
                excerpt = "Tested recipes, dough science, and rich weeknight sauces.",
                fullText = "Serious Eats breaks down why cooking techniques work so you can adapt any recipe with confidence.",
                coverImageUrl = "drawable://img_sample_cooking_1797878472572",
                faviconUrl = null,
                videoUrl = null,
                videoType = VideoType.NONE,
                suggestedTopics = listOf("Cooking", "Recipes"),
                selectedTopics = listOf("Cooking", "Recipes"),
                selectedFeedIds = setOf(cookingFeedId),
                isAiGenerated = true
            )
        )
        insertArticlesForSite(
            site3Id,
            listOf(
                NewArticlePayload(
                    url = "https://www.seriouseats.com/fresh-tagliatelle-tomato-basil",
                    title = "Silky Fresh Tagliatelle & Slow-Simmered Tomato Basil Sauce",
                    excerpt = "The tiny hydration tweak and starchy pasta-water emulsion technique that makes homemade egg ribbons coat evenly in bright San Marzano tomato sauce.",
                    fullText = "Using a 60% yolk-to-whole-egg ratio gives tagliatelle a rich amber hue and enough structure to stand up to vigorous tossing in the skillet.\n\nFinish the pasta directly in the sauce with a splash of hot cooking water and grated Parmigiano-Reggiano until glossy ribbons cling effortlessly.",
                    coverImageUrl = "drawable://img_sample_cooking_1797878472572",
                    videoUrl = null,
                    videoType = VideoType.NONE,
                    publishedAtMillis = now - 3_600_000L * 12
                )
            )
        )

        // Tag each sample article strictly by its own content (distinct from its parent website!)
        dao.getArticleByUrl("https://www.fxguide.com/featured/neon-alley-breakdown")?.let { art ->
            setTopicsForArticle(art.id, listOf("VFX", "Compositing", "Lighting"), isAiGenerated = true)
            dao.insertArticleCollectionCrossRef(ArticleCollectionCrossRef(art.id, watchLaterId))
            dao.insertArticleCollectionCrossRef(ArticleCollectionCrossRef(art.id, inspoId))
        }
        dao.getArticleByUrl("https://www.fxguide.com/featured/realtime-crowd-sims")?.let { art ->
            setTopicsForArticle(art.id, listOf("Simulation", "USD", "GPU"), isAiGenerated = true)
        }
        dao.getArticleByUrl("https://ascmag.com/articles/anamorphic-dolly-lighting")?.let { art ->
            setTopicsForArticle(art.id, listOf("Cinematography", "Lighting", "Anamorphic"), isAiGenerated = true)
            dao.insertArticleCollectionCrossRef(ArticleCollectionCrossRef(art.id, inspoId))
        }
        dao.getArticleByUrl("https://ascmag.com/articles/negative-fill-night-exteriors")?.let { art ->
            setTopicsForArticle(art.id, listOf("Cinematography", "Night Shoot"), isAiGenerated = true)
        }
        dao.getArticleByUrl("https://www.seriouseats.com/fresh-tagliatelle-tomato-basil")?.let { art ->
            setTopicsForArticle(art.id, listOf("Pasta", "Italian", "Recipes"), isAiGenerated = true)
        }
    }

    private fun cleanTopicName(raw: String): String {
        return raw.trim()
            .replace(Regex("\\s+"), " ")
            .removePrefix("#")
            .take(28)
            .split(" ")
            .joinToString(" ") { word ->
                if (word.length <= 3 && word.uppercase() == word) word
                else word.replaceFirstChar { it.titlecase() }
            }
    }

    private fun SiteWithRelations.toDomain(): WebSiteItem = WebSiteItem(
        id = site.id,
        url = site.url,
        domain = site.domain,
        title = site.title,
        excerpt = site.excerpt,
        fullText = site.fullText,
        coverImageUrl = site.coverImageUrl,
        faviconUrl = site.faviconUrl,
        videoUrl = site.videoUrl,
        videoType = runCatching { VideoType.valueOf(site.videoType) }.getOrDefault(VideoType.NONE),
        addedAtMillis = site.addedAtMillis,
        isRead = site.isRead,
        isLiked = site.isLiked,
        topics = topics.map { it.toDomain() }.sortedBy { it.name.lowercase() },
        feedIds = feeds.map { it.id }.toSet(),
        collectionIds = collections.map { it.id }.toSet(),
        remoteId = site.remoteId,
        updatedAtMillis = site.updatedAtMillis,
        syncState = runCatching { SyncState.valueOf(site.syncState) }.getOrDefault(SyncState.LOCAL_ONLY)
    )

    private fun TopicEntity.toDomain(): TopicItem = TopicItem(
        id = id,
        name = name,
        colorSeed = colorSeed,
        isAiGenerated = isAiGenerated,
        createdAtMillis = createdAtMillis,
        remoteId = remoteId
    )

    private fun CustomFeedEntity.toDomain(): CustomFeedItem = CustomFeedItem(
        id = id,
        name = name,
        description = description,
        iconKey = iconKey,
        sortOrder = sortOrder,
        createdAtMillis = createdAtMillis,
        remoteId = remoteId
    )

    private fun SavedCollectionEntity.toDomain(): SavedCollectionItem = SavedCollectionItem(
        id = id,
        name = name,
        createdAtMillis = createdAtMillis,
        remoteId = remoteId
    )

    private fun encodeStringListJson(items: List<String>): String {
        val arr = JSONArray()
        items.forEach { if (it.isNotBlank()) arr.put(it) }
        return arr.toString()
    }

    private fun decodeStringListJson(json: String?): List<String> {
        if (json.isNullOrBlank() || json == "[]") return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i).trim()
                    if (value.isNotBlank()) add(value)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeVideosJson(videos: List<ArticleVideoItem>): String {
        val arr = JSONArray()
        videos.forEach { v ->
            val obj = JSONObject()
            obj.put("url", v.url)
            obj.put("type", v.type.name)
            if (!v.thumbnailUrl.isNullOrBlank()) obj.put("thumb", v.thumbnailUrl)
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodeVideosJson(json: String?): List<ArticleVideoItem> {
        if (json.isNullOrBlank() || json == "[]") return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val url = obj.optString("url").trim()
                    if (url.isBlank()) continue
                    val type = runCatching { VideoType.valueOf(obj.optString("type")) }
                        .getOrDefault(VideoType.EMBED_WEB)
                    val thumb = obj.optString("thumb").takeIf { it.isNotBlank() }
                    add(ArticleVideoItem(url = url, type = type, thumbnailUrl = thumb))
                }
            }
        }.getOrDefault(emptyList())
    }
}
