package com.example.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.FeedSortMode
import com.example.core.PreferencesStore
import com.example.core.ThemeMode
import com.example.data.local.FolioDatabase
import com.example.data.model.CustomFeedWithCount
import com.example.data.model.FeedArticleItem
import com.example.data.model.LinkDraft
import com.example.data.model.SavedCollectionWithPreview
import com.example.data.model.TopicItem
import com.example.data.model.TopicWithSites
import com.example.data.model.VideoType
import com.example.data.model.WebSiteItem
import com.example.data.repository.FolioRepository
import com.example.data.repository.LocalRoomFolioRepository
import com.example.service.ExtractedPageMetadata
import com.example.service.FullArticleContent
import com.example.service.GeminiTopicClassifier
import com.example.service.LinkMetadataExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface AddLinkUiState {
    data object Idle : AddLinkUiState
    data class FetchingMetadata(val url: String) : AddLinkUiState
    data class AnalyzingTopics(val draft: LinkDraft) : AddLinkUiState
    data class Ready(
        val draft: LinkDraft,
        val aiWarning: String? = null
    ) : AddLinkUiState
    data class Error(val message: String, val rawUrl: String) : AddLinkUiState
    data class Saved(val title: String) : AddLinkUiState
}

enum class DiscoverFilter(val label: String) {
    ALL("All"),
    VIDEOS("Videos"),
    ARTICLES("Articles"),
    UNASSIGNED("No Feed")
}

enum class DiscoverMode(val label: String) {
    ARTICLES("Articles"),
    WEBSITES("Websites")
}

private const val TAG = "FolioViewModel"

@OptIn(ExperimentalCoroutinesApi::class)
class FolioViewModel(application: Application) : AndroidViewModel(application) {

    // Cloud-ready seam: swap LocalRoomFolioRepository for a Firestore implementation later.
    val repository: FolioRepository = LocalRoomFolioRepository(
        FolioDatabase.getInstance(application).folioDao()
    )

    private val prefs = PreferencesStore(application)
    private val metadataExtractor = LinkMetadataExtractor(application.applicationContext)
    private val topicClassifier = GeminiTopicClassifier()

    val themeMode: StateFlow<ThemeMode> = prefs.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThemeMode.SYSTEM)

    val activeFeedId: StateFlow<Long?> = prefs.activeFeedId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val sortMode: StateFlow<FeedSortMode> = prefs.feedSortMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FeedSortMode.FOR_YOU)

    val hasSeenSwitcherHint: StateFlow<Boolean> = prefs.hasSeenSwitcherHint
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val customFeeds: StateFlow<List<CustomFeedWithCount>> = repository.observeCustomFeedsWithCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allSites: StateFlow<List<WebSiteItem>> = repository.observeAllSites()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allArticles: StateFlow<List<FeedArticleItem>> = repository.observeAllArticles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val topicsWithSites: StateFlow<List<TopicWithSites>> = repository.observeTopicsWithSites()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allTopics: StateFlow<List<TopicItem>> = repository.observeAllTopics()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val collectionsWithPreview: StateFlow<List<SavedCollectionWithPreview>> =
        repository.observeCollectionsWithPreview()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allSavedArticles: StateFlow<List<FeedArticleItem>> = repository.observeAllSavedArticles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Strictly isolated News Feed article stream:
    // null => Main Feed (all articles from all sites)
    // non-null => ONLY articles whose parent website is explicitly assigned to that custom feed
    private val rawFeedArticles: StateFlow<List<FeedArticleItem>> = activeFeedId
        .flatMapLatest { feedId ->
            if (feedId == null) repository.observeAllArticles()
            else repository.observeArticlesInFeed(feedId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Stable snapshot of article ID order for FOR_YOU mode.
    // Rebuilt ONLY on explicit refresh / feed switch / app reopen / initial load —
    // NEVER on background Room emissions (marking read, liking, or AI tagging),
    // which previously moved items above the anchored scroll position.
    private val _feedShuffleSeed = MutableStateFlow(System.currentTimeMillis())
    private var lastAutoRefreshMillis: Long = 0L
    private var cachedOrderFeedId: Long? = Long.MIN_VALUE
    private var cachedOrderSeed: Long = -1L
    private var cachedOrderIds: List<Long> = emptyList()
    private var lastRefreshTopId: Long? = null

    private fun triggerFreshShuffle(newSeed: Long = System.currentTimeMillis()) {
        lastRefreshTopId = cachedOrderIds.firstOrNull()
        _feedShuffleSeed.value = newSeed
    }

    val feedArticles: StateFlow<List<FeedArticleItem>> = combine(
        activeFeedId, rawFeedArticles, sortMode, _feedShuffleSeed
    ) { feedId, articles, sort, seed ->
        when (sort) {
            FeedSortMode.FOR_YOU -> {
                if (articles.isEmpty()) {
                    cachedOrderFeedId = feedId
                    cachedOrderSeed = seed
                    cachedOrderIds = emptyList()
                    emptyList()
                } else {
                    val needsRebuild = cachedOrderFeedId != feedId ||
                        cachedOrderSeed != seed ||
                        cachedOrderIds.isEmpty()
                    val byId = articles.associateBy { it.id }
                    val orderedIds = if (needsRebuild) {
                        val fresh = mixFreshAndArchive(articles, seed, lastRefreshTopId).map { it.id }
                        cachedOrderFeedId = feedId
                        cachedOrderSeed = seed
                        cachedOrderIds = fresh
                        fresh
                    } else {
                        // Preserve exact order so scrolling up ALWAYS reaches a firm top.
                        // Append newly arrived articles to the bottom until the next refresh.
                        val existing = cachedOrderIds.filter { it in byId }
                        val existingSet = existing.toHashSet()
                        val newcomers = articles.filter { it.id !in existingSet }
                            .sortedByDescending { it.publishedAtMillis }
                            .map { it.id }
                        val merged = existing + newcomers
                        cachedOrderIds = merged
                        merged
                    }
                    orderedIds.mapNotNull { byId[it] }
                }
            }
            FeedSortMode.LATEST -> articles.sortedByDescending { it.publishedAtMillis }
            FeedSortMode.UNREAD -> articles.filter { !it.isRead }.sortedByDescending { it.publishedAtMillis }
            FeedSortMode.VIDEOS -> articles.filter { it.hasVideo }.sortedByDescending { it.publishedAtMillis }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Instagram-style feed pacing:
     * Prioritizes unread articles first, mixes fresh + older archive posts as you scroll,
     * and rotates a different article to position 0 strictly on explicit refresh.
     */
    private fun mixFreshAndArchive(
        articles: List<FeedArticleItem>,
        seed: Long,
        previousTopId: Long?
    ): List<FeedArticleItem> {
        if (articles.size <= 1) return articles
        val rng = kotlin.random.Random(seed)
        val sortedByDate = articles.sortedByDescending { it.publishedAtMillis }
        val splitIndex = (sortedByDate.size * 0.45f).toInt().coerceAtLeast(1)
        val newerSet = sortedByDate.take(splitIndex).map { it.id }.toSet()

        val unreadNewer = sortedByDate.filter { !it.isRead && it.id in newerSet }.shuffled(rng).toMutableList()
        val unreadOlder = sortedByDate.filter { !it.isRead && it.id !in newerSet }.shuffled(rng).toMutableList()
        val readNewer = sortedByDate.filter { it.isRead && it.id in newerSet }.shuffled(rng).toMutableList()
        val readOlder = sortedByDate.filter { it.isRead && it.id !in newerSet }.shuffled(rng).toMutableList()

        val result = ArrayList<FeedArticleItem>(articles.size)

        // Interleave unread recent + unread archive first so every refresh highlights unread gems
        var i = 0
        while (unreadNewer.isNotEmpty() || unreadOlder.isNotEmpty()) {
            if (i % 3 == 2 && unreadOlder.isNotEmpty()) {
                result.add(unreadOlder.removeAt(0))
            } else if (unreadNewer.isNotEmpty()) {
                result.add(unreadNewer.removeAt(0))
            } else if (unreadOlder.isNotEmpty()) {
                result.add(unreadOlder.removeAt(0))
            }
            i++
        }

        // Then interleave read recent + read archive so you still have plenty to read
        var j = 0
        while (readNewer.isNotEmpty() || readOlder.isNotEmpty()) {
            if (j % 2 == 1 && readOlder.isNotEmpty()) {
                result.add(readOlder.removeAt(0))
            } else if (readNewer.isNotEmpty()) {
                result.add(readNewer.removeAt(0))
            } else if (readOlder.isNotEmpty()) {
                result.add(readOlder.removeAt(0))
            }
            j++
        }

        // Rotate a fresh card to position 0 strictly when refreshing from a known previous top
        if (previousTopId != null && result.size >= 2 && result.first().id == previousTopId) {
            val swapIdx = result.indexOfFirst { it.id != previousTopId && !it.isRead }
                .takeIf { it > 0 } ?: 1
            val item = result.removeAt(swapIdx)
            result.add(0, item)
        }
        return result
    }

    // Discover mode, search & filter
    private val _discoverMode = MutableStateFlow(DiscoverMode.ARTICLES)
    val discoverMode: StateFlow<DiscoverMode> = _discoverMode.asStateFlow()

    private val _discoverQuery = MutableStateFlow("")
    val discoverQuery: StateFlow<String> = _discoverQuery.asStateFlow()

    private val _discoverFilter = MutableStateFlow(DiscoverFilter.ALL)
    val discoverFilter: StateFlow<DiscoverFilter> = _discoverFilter.asStateFlow()

    val discoverSites: StateFlow<List<WebSiteItem>> = combine(
        allSites, _discoverQuery, _discoverFilter
    ) { sites, query, filter ->
        val q = query.trim().lowercase()
        sites.filter { site ->
            val matchesFilter = when (filter) {
                DiscoverFilter.ALL -> true
                DiscoverFilter.VIDEOS -> site.hasVideo
                DiscoverFilter.ARTICLES -> !site.hasVideo
                DiscoverFilter.UNASSIGNED -> site.feedIds.isEmpty()
            }
            val matchesQuery = q.isEmpty() ||
                site.title.lowercase().contains(q) ||
                site.domain.lowercase().contains(q) ||
                site.excerpt.lowercase().contains(q) ||
                site.topics.any { it.name.lowercase().contains(q) }
            matchesFilter && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val discoverArticles: StateFlow<List<FeedArticleItem>> = combine(
        allArticles, _discoverQuery, _discoverFilter
    ) { articles, query, filter ->
        val q = query.trim().lowercase()
        articles.filter { article ->
            val matchesFilter = when (filter) {
                DiscoverFilter.ALL -> true
                DiscoverFilter.VIDEOS -> article.hasVideo
                DiscoverFilter.ARTICLES -> !article.hasVideo
                DiscoverFilter.UNASSIGNED -> article.feedIds.isEmpty()
            }
            val matchesQuery = q.isEmpty() ||
                article.title.lowercase().contains(q) ||
                article.sourceDomain.lowercase().contains(q) ||
                article.excerpt.lowercase().contains(q) ||
                article.topics.any { it.name.lowercase().contains(q) }
            matchesFilter && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Active inline video playback tracking (only one video plays at a time)
    private val _activeVideoId = MutableStateFlow<Long?>(null)
    val activeVideoId: StateFlow<Long?> = _activeVideoId.asStateFlow()

    // Separate silent background sync state from the brief manual pull-to-refresh spinner
    // so the hovering refresh circle never lingers over the feed while checking sites.
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()
    private val _isPullRefreshing = MutableStateFlow(false)
    val isPullRefreshing: StateFlow<Boolean> = _isPullRefreshing.asStateFlow()

    // Background per-article AI tagging guard (prevents duplicate concurrent Gemini calls)
    private val _isTaggingArticles = MutableStateFlow(false)
    val isTaggingArticles: StateFlow<Boolean> = _isTaggingArticles.asStateFlow()

    // On-demand full article extraction when opening short RSS teaser posts in Reader
    private val _loadingFullArticleId = MutableStateFlow<Long?>(null)
    val loadingFullArticleId: StateFlow<Long?> = _loadingFullArticleId.asStateFlow()
    private val _browserFallbackArticleId = MutableStateFlow<Long?>(null)
    val browserFallbackArticleId: StateFlow<Long?> = _browserFallbackArticleId.asStateFlow()
    private val _fullArticleError = MutableStateFlow<Pair<Long, String>?>(null)
    val fullArticleError: StateFlow<Pair<Long, String>?> = _fullArticleError.asStateFlow()
    private val attemptedFullFetchIds = mutableSetOf<Long>()
    private val attemptedBrowserFallbackIds = mutableSetOf<Long>()

    // Add Link Sheet state
    private val _addLinkState = MutableStateFlow<AddLinkUiState>(AddLinkUiState.Idle)
    val addLinkState: StateFlow<AddLinkUiState> = _addLinkState.asStateFlow()

    // One-off user feedback messages
    private val _snackbarEvents = MutableSharedFlow<String>()
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    init {
        // Ensure persisted activeFeedId still exists after custom feed deletion
        viewModelScope.launch {
            combine(activeFeedId, customFeeds) { activeId, feeds -> activeId to feeds }
                .collect { (activeId, feeds) ->
                    if (activeId != null && feeds.isNotEmpty() && feeds.none { it.feed.id == activeId }) {
                        prefs.setActiveFeedId(null)
                    }
                }
        }
        // Automatically backfill empty sites and silently refresh the feed on every cold launch (like Instagram)
        autoSyncAndRefreshOnLaunch()
    }

    private suspend fun syncSitesConcurrently(sites: List<Pair<Long, String>>): Int {
        var totalInserted = 0
        sites.chunked(4).forEach { batch ->
            val results = coroutineScope {
                batch.map { (siteId, url) ->
                    async {
                        runCatching {
                            val fetched = metadataExtractor.fetchArticlesForSite(url)
                            siteId to fetched
                        }.getOrNull()
                    }
                }.awaitAll()
            }
            for (entry in results) {
                val (siteId, fetched) = entry ?: continue
                if (fetched.isNotEmpty()) {
                    if (fetched.size >= 2) {
                        repository.deletePlaceholderArticlesForSite(siteId)
                    }
                    totalInserted += repository.insertArticlesForSite(siteId, fetched)
                }
            }
        }
        return totalInserted
    }

    private fun autoSyncAndRefreshOnLaunch() {
        lastAutoRefreshMillis = System.currentTimeMillis()
        viewModelScope.launch {
            try {
                val sites = repository.getAllSiteUrls().take(16)
                if (sites.isEmpty()) return@launch
                _isRefreshing.value = true
                val totalInserted = syncSitesConcurrently(sites)
                if (totalInserted > 0) {
                    triggerFreshShuffle()
                    _snackbarEvents.emit("Loaded $totalInserted new article(s)")
                }
                tagUntaggedArticlesInBackground()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Auto-sync on launch failed", e)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    /**
     * Automatically tags individual articles based strictly on their own title & content
     * via Firebase AI Logic so articles never blindly copy their parent website's tags.
     */
    fun tagUntaggedArticlesInBackground(maxBatches: Int = 3) {
        if (_isTaggingArticles.value) return
        viewModelScope.launch {
            _isTaggingArticles.value = true
            try {
                repeat(maxBatches) {
                    val untagged = repository.getUntaggedArticlesSnapshot(limit = 8)
                    if (untagged.isEmpty()) return@launch
                    val existingNames = allTopics.first().map { it.name }
                    val inputs = untagged.map { art ->
                        GeminiTopicClassifier.ArticleTaggingInput(
                            articleId = art.id,
                            sourceDomain = art.sourceDomain,
                            title = art.title,
                            text = art.fullText.ifBlank { art.excerpt }
                        )
                    }
                    val result = topicClassifier.classifyArticlesBatch(inputs, existingNames)
                    result.onSuccess { tagMap ->
                        for (art in untagged) {
                            val tags = tagMap[art.id]
                            if (!tags.isNullOrEmpty()) {
                                repository.setTopicsForArticle(art.id, tags, isAiGenerated = true)
                            } else {
                                // Still mark processed if model had nothing to tag for this item
                                repository.markArticleAiTagged(art.id)
                            }
                        }
                    }.onFailure { err ->
                        Log.w(TAG, "Article batch tagging failed; will retry on next refresh", err)
                        return@launch
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Unexpected error while tagging articles", e)
            } finally {
                _isTaggingArticles.value = false
            }
        }
    }

    /**
     * Called when the app returns to the foreground after being closed/backgrounded.
     * Automatically reloads articles and reshuffles older gems into the mix like Instagram.
     */
    fun onAppForegrounded() {
        val now = System.currentTimeMillis()
        if (now - lastAutoRefreshMillis < 15_000L) return
        if (_isRefreshing.value) return
        lastAutoRefreshMillis = now
        triggerFreshShuffle(now)
        refreshFeedMetadata(silentWhenNoNew = true, reshuffle = false)
    }

    fun observeArticlesForTopic(topicId: Long): StateFlow<List<FeedArticleItem>> =
        repository.observeArticlesForTopic(topicId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun observeArticlesInCollection(collectionId: Long): StateFlow<List<FeedArticleItem>> =
        repository.observeArticlesInCollection(collectionId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun selectActiveFeed(feedId: Long?) {
        viewModelScope.launch {
            _activeVideoId.value = null
            prefs.setActiveFeedId(feedId)
            prefs.markSwitcherHintSeen()
        }
    }

    fun markSwitcherHintSeen() {
        viewModelScope.launch { prefs.markSwitcherHintSeen() }
    }

    fun setSortMode(mode: FeedSortMode) {
        viewModelScope.launch {
            _activeVideoId.value = null
            prefs.setFeedSortMode(mode)
        }
    }

    fun cycleThemeMode() {
        viewModelScope.launch {
            val next = when (themeMode.value) {
                ThemeMode.SYSTEM -> ThemeMode.DARK
                ThemeMode.DARK -> ThemeMode.LIGHT
                ThemeMode.LIGHT -> ThemeMode.SYSTEM
            }
            prefs.setThemeMode(next)
            _snackbarEvents.emit("Theme: ${next.name.lowercase().replaceFirstChar { it.titlecase() }}")
        }
    }

    fun setDiscoverMode(mode: DiscoverMode) {
        _discoverMode.value = mode
    }

    fun setDiscoverQuery(query: String) {
        _discoverQuery.value = query
    }

    fun setDiscoverFilter(filter: DiscoverFilter) {
        _discoverFilter.value = filter
    }

    fun setActiveVideoId(articleId: Long?) {
        _activeVideoId.value = articleId
    }

    fun refreshFeedMetadata(silentWhenNoNew: Boolean = false, reshuffle: Boolean = true) {
        val now = System.currentTimeMillis()
        lastAutoRefreshMillis = now
        if (reshuffle) {
            triggerFreshShuffle(now)
        }
        // Dismiss the pull-to-refresh circle quickly while actual network checks run in background
        if (!silentWhenNoNew) {
            viewModelScope.launch {
                _isPullRefreshing.value = true
                delay(650L)
                _isPullRefreshing.value = false
            }
        }
        if (_isRefreshing.value) return
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                val sites = repository.getAllSiteUrls().take(16)
                if (sites.isEmpty()) return@launch
                val newArticlesCount = syncSitesConcurrently(sites)
                if (newArticlesCount > 0) {
                    _snackbarEvents.emit("Found $newArticlesCount new article(s)")
                } else if (!silentWhenNoNew) {
                    val msg = if (sortMode.value == FeedSortMode.FOR_YOU) {
                        "Shuffled feed — no newer posts yet"
                    } else {
                        "Your feed is up to date"
                    }
                    _snackbarEvents.emit(msg)
                }
                tagUntaggedArticlesInBackground()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Refresh failed", e)
                if (!silentWhenNoNew) {
                    _snackbarEvents.emit("Couldn't refresh right now. Check connection.")
                }
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    // ---------- Link Ingestion & AI Auto-Tagging ----------
    fun resetAddLink() {
        _addLinkState.value = AddLinkUiState.Idle
    }

    fun analyzeUrl(rawUrl: String) {
        viewModelScope.launch {
            val cleaned = rawUrl.trim()
            if (cleaned.isBlank()) {
                _addLinkState.value = AddLinkUiState.Error("Please paste a website URL first.", rawUrl)
                return@launch
            }
            _addLinkState.value = AddLinkUiState.FetchingMetadata(cleaned)

            val metaResult = metadataExtractor.extract(cleaned)
            val meta = metaResult.getOrElse { err ->
                Log.e(TAG, "Metadata extraction failed for $cleaned", err)
                _addLinkState.value = AddLinkUiState.Error(
                    err.localizedMessage ?: "Could not load this website. You can add it manually below.",
                    cleaned
                )
                return@launch
            }

            // Pre-select current custom feed ONLY if user is currently inside one
            val initialFeeds = activeFeedId.value?.let { setOf(it) } ?: emptySet()
            val baseDraft = LinkDraft(
                url = meta.normalizedUrl,
                domain = meta.domain,
                title = meta.title,
                excerpt = meta.excerpt,
                fullText = meta.fullText,
                coverImageUrl = meta.coverImageUrl,
                faviconUrl = meta.faviconUrl,
                videoUrl = meta.videoUrl,
                videoType = meta.videoType,
                selectedFeedIds = initialFeeds
            )

            _addLinkState.value = AddLinkUiState.AnalyzingTopics(baseDraft)

            val existingTopicNames = allTopics.first().map { it.name }
            val aiResult = topicClassifier.classify(meta, existingTopicNames)

            aiResult.onSuccess { classification ->
                _addLinkState.value = AddLinkUiState.Ready(
                    draft = baseDraft.copy(
                        excerpt = classification.summary,
                        suggestedTopics = classification.topics,
                        selectedTopics = classification.topics,
                        isAiGenerated = true
                    ),
                    aiWarning = meta.extractionNote
                )
            }.onFailure { err ->
                Log.e(TAG, "AI auto-tagging failed", err)
                _addLinkState.value = AddLinkUiState.Ready(
                    draft = baseDraft.copy(isAiGenerated = false),
                    aiWarning = err.localizedMessage
                        ?: meta.extractionNote
                        ?: "Auto-tagging failed. You can retry or add topics manually."
                )
            }
        }
    }

    fun startManualDraft(rawUrl: String) {
        val normalized = runCatching { metadataExtractor.normalizeUrl(rawUrl) }.getOrDefault(rawUrl.trim())
        val domain = runCatching { java.net.URI(normalized).host.orEmpty().removePrefix("www.") }
            .getOrDefault("").ifBlank { "custom-link" }
        val initialFeeds = activeFeedId.value?.let { setOf(it) } ?: emptySet()
        _addLinkState.value = AddLinkUiState.Ready(
            draft = LinkDraft(
                url = normalized,
                domain = domain,
                title = domain,
                excerpt = "",
                fullText = "",
                coverImageUrl = null,
                faviconUrl = null,
                videoUrl = if (normalized.lowercase().endsWith(".mp4")) normalized else null,
                videoType = if (normalized.lowercase().endsWith(".mp4")) VideoType.DIRECT_MEDIA else VideoType.NONE,
                selectedFeedIds = initialFeeds
            ),
            aiWarning = "Manual mode: fill in title and pick or add your topics."
        )
    }

    fun retryAiTagging() {
        val ready = _addLinkState.value as? AddLinkUiState.Ready ?: return
        val draft = ready.draft
        viewModelScope.launch {
            _addLinkState.value = AddLinkUiState.AnalyzingTopics(draft)
            val meta = ExtractedPageMetadata(
                normalizedUrl = draft.url,
                domain = draft.domain,
                title = draft.title,
                excerpt = draft.excerpt,
                fullText = draft.fullText.ifBlank { draft.excerpt },
                coverImageUrl = draft.coverImageUrl,
                faviconUrl = draft.faviconUrl,
                videoUrl = draft.videoUrl,
                videoType = draft.videoType
            )
            val existingTopicNames = allTopics.first().map { it.name }
            topicClassifier.classify(meta, existingTopicNames)
                .onSuccess { classification ->
                    _addLinkState.value = AddLinkUiState.Ready(
                        draft = draft.copy(
                            excerpt = classification.summary,
                            suggestedTopics = classification.topics,
                            selectedTopics = (draft.selectedTopics + classification.topics).distinctBy { it.lowercase() },
                            isAiGenerated = true
                        ),
                        aiWarning = null
                    )
                }
                .onFailure { err ->
                    _addLinkState.value = AddLinkUiState.Ready(
                        draft = draft,
                        aiWarning = err.localizedMessage ?: "AI categorization failed."
                    )
                }
        }
    }

    fun updateDraft(transform: (LinkDraft) -> LinkDraft) {
        val current = _addLinkState.value as? AddLinkUiState.Ready ?: return
        _addLinkState.value = current.copy(draft = transform(current.draft))
    }

    fun saveCurrentDraft() {
        val current = _addLinkState.value as? AddLinkUiState.Ready ?: return
        val draft = current.draft
        viewModelScope.launch {
            try {
                val safeTitle = draft.title.trim().ifBlank { draft.domain }
                val siteId = repository.saveDraft(draft.copy(title = safeTitle))
                _addLinkState.value = AddLinkUiState.Saved(safeTitle)

                // Immediately pull individual articles (with images & videos) for the News Feed
                val fallbackMeta = ExtractedPageMetadata(
                    normalizedUrl = draft.url,
                    domain = draft.domain,
                    title = safeTitle,
                    excerpt = draft.excerpt,
                    fullText = draft.fullText.ifBlank { draft.excerpt },
                    coverImageUrl = draft.coverImageUrl,
                    faviconUrl = draft.faviconUrl,
                    videoUrl = draft.videoUrl,
                    videoType = draft.videoType
                )
                val articles = metadataExtractor.fetchArticlesForSite(draft.url, fallbackMeta)
                val inserted = repository.insertArticlesForSite(siteId, articles)
                _snackbarEvents.emit(
                    if (inserted > 1) "Added \"$safeTitle\" with $inserted articles"
                    else "Added \"$safeTitle\" to Folio"
                )
                tagUntaggedArticlesInBackground()
            } catch (e: Exception) {
                Log.e(TAG, "Failed saving draft", e)
                _addLinkState.value = AddLinkUiState.Error(
                    e.localizedMessage ?: "Failed to save link.",
                    draft.url
                )
            }
        }
    }

    // ---------- Live Page Browser Sync (for bot-protected sites like beforesandafters.com) ----------
    fun importArticlesFromLivePage(
        siteId: Long,
        sourceDomain: String,
        articles: List<com.example.data.repository.NewArticlePayload>
    ) {
        viewModelScope.launch {
            if (articles.isEmpty()) {
                _snackbarEvents.emit("No articles found on this page yet. Wait for it to finish loading and try again.")
                return@launch
            }
            repository.deletePlaceholderArticlesForSite(siteId)
            val inserted = repository.insertArticlesForSite(siteId, articles)
            _snackbarEvents.emit(
                if (inserted > 0) "Synced $inserted article(s) from $sourceDomain"
                else "All ${articles.size} articles from $sourceDomain are already in your feed"
            )
            tagUntaggedArticlesInBackground()
        }
    }

    // ---------- Article Interactions ----------
    fun toggleArticleLike(article: FeedArticleItem) {
        viewModelScope.launch { repository.setArticleLiked(article.id, !article.isLiked) }
    }

    fun toggleArticleRead(article: FeedArticleItem) {
        viewModelScope.launch { repository.setArticleRead(article.id, !article.isRead) }
    }

    fun markArticleAsRead(articleId: Long) {
        viewModelScope.launch { repository.setArticleRead(articleId, true) }
    }

    fun fetchFullArticleIfNeeded(article: FeedArticleItem, force: Boolean = false) {
        if (article.id <= 0L) return
        val looksShortOrTeaser = article.fullText.length < 700 ||
            article.fullText.trim() == article.excerpt.trim() ||
            article.fullText.contains("Open Live Page", ignoreCase = true) ||
            article.fullText.contains("blocked preview scraping", ignoreCase = true) ||
            article.fullText.contains("restricts automated preview", ignoreCase = true)
        if (!force && !looksShortOrTeaser) return
        if (!force && attemptedFullFetchIds.contains(article.id)) return
        if (_loadingFullArticleId.value == article.id || _browserFallbackArticleId.value == article.id) return

        attemptedFullFetchIds.add(article.id)
        if (force) {
            attemptedBrowserFallbackIds.remove(article.id)
        }
        _fullArticleError.value = null
        _browserFallbackArticleId.value = null
        _loadingFullArticleId.value = article.id

        viewModelScope.launch {
            var handedOffToBrowser = false
            try {
                val res = metadataExtractor.fetchFullArticleContent(article.url)
                res.onSuccess { content ->
                    val wasShort = article.fullText.length < 350
                    repository.saveFullArticleContent(
                        articleId = article.id,
                        fullText = content.fullText,
                        excerpt = content.excerpt,
                        imageUrls = content.imageUrls,
                        videos = content.videos,
                        markForRetag = wasShort && content.fullText.length > article.fullText.length + 180
                    )
                    _fullArticleError.value = null
                    if (wasShort && content.fullText.length > article.fullText.length + 180) {
                        tagUntaggedArticlesInBackground(maxBatches = 1)
                    }
                }.onFailure {
                    // Seamlessly hand off to the attached in-app WebView extractor (handles HTTP 403 / Cloudflare)
                    if (force || !attemptedBrowserFallbackIds.contains(article.id)) {
                        attemptedBrowserFallbackIds.add(article.id)
                        _browserFallbackArticleId.value = article.id
                        handedOffToBrowser = true
                    } else {
                        _fullArticleError.value = article.id to FRIENDLY_BLOCKED_MESSAGE
                        if (force) {
                            _snackbarEvents.emit("Couldn't fetch full text — open Live Page tab instead")
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (!handedOffToBrowser && _loadingFullArticleId.value == article.id) {
                    _loadingFullArticleId.value = null
                }
            }
        }
    }

    fun onFullArticleExtractedFromBrowser(
        article: FeedArticleItem,
        content: FullArticleContent,
        fromLivePage: Boolean = false
    ) {
        if (article.id <= 0L) return
        val shouldPersist = if (fromLivePage) {
            article.fullText.length < 700 || content.fullText.length > article.fullText.length + 140
        } else {
            content.fullText.length >= 140
        }
        viewModelScope.launch {
            if (shouldPersist) {
                val wasShort = article.fullText.length < 350
                repository.saveFullArticleContent(
                    articleId = article.id,
                    fullText = content.fullText,
                    excerpt = content.excerpt,
                    imageUrls = content.imageUrls,
                    videos = content.videos,
                    markForRetag = wasShort && content.fullText.length > article.fullText.length + 180
                )
                if (wasShort && content.fullText.length > article.fullText.length + 180) {
                    tagUntaggedArticlesInBackground(maxBatches = 1)
                }
            }
            if (_browserFallbackArticleId.value == article.id) {
                _browserFallbackArticleId.value = null
            }
            if (_loadingFullArticleId.value == article.id) {
                _loadingFullArticleId.value = null
            }
            if (_fullArticleError.value?.first == article.id) {
                _fullArticleError.value = null
            }
        }
    }

    fun onBrowserFallbackFailed(articleId: Long, reason: String) {
        Log.w(TAG, "Browser fallback extraction failed for article $articleId: $reason")
        if (_browserFallbackArticleId.value == articleId) {
            _browserFallbackArticleId.value = null
        }
        if (_loadingFullArticleId.value == articleId) {
            _loadingFullArticleId.value = null
        }
        _fullArticleError.value = articleId to FRIENDLY_BLOCKED_MESSAGE
    }

    fun clearBrowserFallback(articleId: Long?) {
        if (articleId == null || _browserFallbackArticleId.value == articleId) {
            _browserFallbackArticleId.value = null
        }
        if (articleId == null || _loadingFullArticleId.value == articleId) {
            _loadingFullArticleId.value = null
        }
    }

    private val FRIENDLY_BLOCKED_MESSAGE =
        "This site blocks automatic reading. Tap Open Live Page to read it directly."

    fun deleteArticle(article: FeedArticleItem) {
        viewModelScope.launch {
            if (_activeVideoId.value == article.id) _activeVideoId.value = null
            repository.deleteArticle(article.id)
            _snackbarEvents.emit("Removed article")
        }
    }

    fun toggleArticleInCollection(articleId: Long, collectionId: Long, listName: String, included: Boolean) {
        viewModelScope.launch {
            repository.toggleArticleInCollection(articleId, collectionId, included)
            _snackbarEvents.emit(
                if (included) "Saved to \"$listName\"" else "Removed from \"$listName\""
            )
        }
    }

    // ---------- Source Website Actions ----------
    fun deleteSiteById(siteId: Long, sourceDomain: String) {
        viewModelScope.launch {
            _activeVideoId.value = null
            repository.deleteSite(siteId)
            _snackbarEvents.emit("Removed website \"$sourceDomain\" and its articles")
        }
    }

    // ---------- Topics ----------
    fun createTopic(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.createOrGetTopic(name, isAiGenerated = false)
            _snackbarEvents.emit("Topic \"$name\" ready")
        }
    }

    fun renameTopic(topicId: Long, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            repository.renameTopic(topicId, newName)
            _snackbarEvents.emit("Renamed topic to \"$newName\"")
        }
    }

    fun deleteTopic(topicId: Long, name: String) {
        viewModelScope.launch {
            repository.deleteTopic(topicId)
            _snackbarEvents.emit("Deleted topic \"$name\"")
        }
    }

    fun setTopicsForSite(siteId: Long, topicNames: List<String>) {
        viewModelScope.launch {
            repository.setTopicsForSite(siteId, topicNames, isAiGenerated = false)
            _snackbarEvents.emit("Updated source topics")
        }
    }

    fun setTopicsForArticle(articleId: Long, topicNames: List<String>) {
        viewModelScope.launch {
            repository.setTopicsForArticle(articleId, topicNames, isAiGenerated = false)
            _snackbarEvents.emit("Updated article tags")
        }
    }

    // ---------- Custom Feeds (Strictly Isolated) ----------
    fun createCustomFeed(
        name: String,
        description: String,
        iconKey: String,
        switchToIt: Boolean = false,
        assignSiteId: Long? = null,
        assignTopicId: Long? = null
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = repository.createCustomFeed(name, description, iconKey)
            if (assignSiteId != null) {
                repository.toggleSiteInFeed(assignSiteId, id, true)
            }
            if (assignTopicId != null) {
                repository.toggleTopicInFeed(assignTopicId, id, true)
            }
            if (switchToIt) prefs.setActiveFeedId(id)
            _snackbarEvents.emit(
                when {
                    assignSiteId != null -> "Created \"$name\" and added site"
                    assignTopicId != null -> "Created \"$name\" and added tag"
                    else -> "Created feed \"$name\""
                }
            )
        }
    }

    fun updateCustomFeed(feedId: Long, name: String, description: String, iconKey: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.updateCustomFeed(feedId, name, description, iconKey)
            _snackbarEvents.emit("Updated feed \"$name\"")
        }
    }

    fun deleteCustomFeed(feedId: Long, name: String) {
        viewModelScope.launch {
            if (activeFeedId.value == feedId) prefs.setActiveFeedId(null)
            repository.deleteCustomFeed(feedId)
            _snackbarEvents.emit("Deleted feed \"$name\"")
        }
    }

    fun toggleSiteInFeed(siteId: Long, feedId: Long, feedName: String, included: Boolean) {
        viewModelScope.launch {
            repository.toggleSiteInFeed(siteId, feedId, included)
            _snackbarEvents.emit(
                if (included) "Added to \"$feedName\"" else "Removed from \"$feedName\""
            )
        }
    }

    fun toggleTopicInFeed(topicId: Long, topicName: String, feedId: Long, feedName: String, included: Boolean) {
        viewModelScope.launch {
            repository.toggleTopicInFeed(topicId, feedId, included)
            _snackbarEvents.emit(
                if (included) "Added tag \"$topicName\" to \"$feedName\""
                else "Removed tag \"$topicName\" from \"$feedName\""
            )
        }
    }

    // ---------- Saved Collections ----------
    fun createCollection(name: String, alsoSaveArticleId: Long? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = repository.createCollection(name)
            if (alsoSaveArticleId != null) {
                repository.toggleArticleInCollection(alsoSaveArticleId, id, true)
                _snackbarEvents.emit("Saved to new list \"$name\"")
            } else {
                _snackbarEvents.emit("Created list \"$name\"")
            }
        }
    }

    fun renameCollection(collectionId: Long, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            repository.renameCollection(collectionId, newName)
            _snackbarEvents.emit("Renamed list to \"$newName\"")
        }
    }

    fun deleteCollection(collectionId: Long, name: String) {
        viewModelScope.launch {
            repository.deleteCollection(collectionId)
            _snackbarEvents.emit("Deleted list \"$name\"")
        }
    }

    // ---------- Optional Sample Data ----------
    fun loadSampleLibrary() {
        viewModelScope.launch {
            repository.loadSampleLibrary()
            _snackbarEvents.emit("Loaded sample articles, custom feeds & multi-topic tags")
        }
    }
}
