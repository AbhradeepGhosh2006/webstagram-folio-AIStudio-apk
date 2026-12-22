package com.example.data.model

enum class VideoType {
    NONE,
    DIRECT_MEDIA, // MP4, WebM, HLS (.m3u8) played via native Media3 ExoPlayer
    EMBED_WEB     // YouTube, Vimeo, iframe video played inside sandboxed in-app WebView
}

enum class SyncState {
    LOCAL_ONLY,
    PENDING_UPLOAD,
    SYNCED
}

data class TopicItem(
    val id: Long,
    val name: String,
    val colorSeed: Int,
    val isAiGenerated: Boolean,
    val createdAtMillis: Long,
    val remoteId: String? = null
)

data class TopicWithSites(
    val topic: TopicItem,
    val siteCount: Int,
    val previewImageUrls: List<String>,
    val articleCount: Int = 0
)

data class CustomFeedItem(
    val id: Long,
    val name: String,
    val description: String,
    val iconKey: String,
    val sortOrder: Int,
    val createdAtMillis: Long,
    val remoteId: String? = null
)

data class CustomFeedWithCount(
    val feed: CustomFeedItem,
    val siteCount: Int,
    val topicCount: Int = 0,
    val topicIds: Set<Long> = emptySet()
)

data class SavedCollectionItem(
    val id: Long,
    val name: String,
    val createdAtMillis: Long,
    val remoteId: String? = null
)

data class SavedCollectionWithPreview(
    val collection: SavedCollectionItem,
    val siteCount: Int,
    val previewImageUrls: List<String>
)

data class WebSiteItem(
    val id: Long,
    val url: String,
    val domain: String,
    val title: String,
    val excerpt: String,
    val fullText: String,
    val coverImageUrl: String?,
    val faviconUrl: String?,
    val videoUrl: String?,
    val videoType: VideoType,
    val addedAtMillis: Long,
    val isRead: Boolean,
    val isLiked: Boolean,
    val topics: List<TopicItem> = emptyList(),
    val feedIds: Set<Long> = emptySet(),
    val collectionIds: Set<Long> = emptySet(),
    val remoteId: String? = null,
    val updatedAtMillis: Long = addedAtMillis,
    val syncState: SyncState = SyncState.LOCAL_ONLY
) {
    val hasVideo: Boolean get() = videoType != VideoType.NONE && !videoUrl.isNullOrBlank()
    val isSaved: Boolean get() = collectionIds.isNotEmpty()
}

data class ArticleVideoItem(
    val url: String,
    val type: VideoType,
    val thumbnailUrl: String? = null
)

data class FeedArticleItem(
    val id: Long,
    val sourceSiteId: Long,
    val sourceDomain: String,
    val sourceTitle: String,
    val sourceFaviconUrl: String?,
    val url: String,
    val title: String,
    val excerpt: String,
    val fullText: String,
    val coverImageUrl: String?,
    val videoUrl: String?,
    val videoType: VideoType,
    val publishedAtMillis: Long,
    val isRead: Boolean,
    val isLiked: Boolean,
    val topics: List<TopicItem> = emptyList(),
    val feedIds: Set<Long> = emptySet(),
    val collectionIds: Set<Long> = emptySet(),
    val remoteId: String? = null,
    val updatedAtMillis: Long = publishedAtMillis,
    val syncState: SyncState = SyncState.LOCAL_ONLY,
    val imageUrls: List<String> = emptyList(),
    val videos: List<ArticleVideoItem> = emptyList(),
    val isAiTagged: Boolean = false
) {
    val hasVideo: Boolean get() = videos.isNotEmpty() || (videoType != VideoType.NONE && !videoUrl.isNullOrBlank())
    val isSaved: Boolean get() = collectionIds.isNotEmpty()
    val effectiveImages: List<String>
        get() = imageUrls.ifEmpty { listOfNotNull(coverImageUrl) }
    val effectiveVideos: List<ArticleVideoItem>
        get() = videos.ifEmpty {
            if (videoType != VideoType.NONE && !videoUrl.isNullOrBlank()) {
                listOf(ArticleVideoItem(url = videoUrl, type = videoType, thumbnailUrl = null))
            } else emptyList()
        }
}

data class LinkDraft(
    val url: String,
    val domain: String,
    val title: String,
    val excerpt: String,
    val fullText: String,
    val coverImageUrl: String?,
    val faviconUrl: String?,
    val videoUrl: String?,
    val videoType: VideoType,
    val suggestedTopics: List<String> = emptyList(),
    val selectedTopics: List<String> = emptyList(),
    val selectedFeedIds: Set<Long> = emptySet(),
    val selectedCollectionIds: Set<Long> = emptySet(),
    val isAiGenerated: Boolean = false
)
