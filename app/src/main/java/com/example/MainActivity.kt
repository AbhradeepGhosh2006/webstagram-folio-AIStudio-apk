package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.DynamicFeed
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.ThemeMode
import com.example.core.configureAppCheck
import com.example.core.extractFirstUrl
import com.example.data.model.FeedArticleItem
import com.example.data.model.SavedCollectionItem
import com.example.data.model.TopicItem
import com.example.data.model.WebSiteItem
import com.example.ui.components.AddLinkSheet
import com.example.ui.components.EditTopicsSheet
import com.example.ui.components.FeedSwitcherSheet
import com.example.ui.components.ManageFeedsForSiteSheet
import com.example.ui.components.ManageFeedsForTopicSheet
import com.example.ui.components.SaveToListSheet
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.NewsFeedScreen
import com.example.ui.screens.ReaderDetailScreen
import com.example.ui.screens.SavedListsScreen
import com.example.ui.screens.TopicsScreen
import com.example.ui.theme.FolioTheme
import com.example.viewmodel.FolioViewModel
import kotlinx.coroutines.launch

enum class FolioTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    NEWS_FEED("News Feed", Icons.Rounded.DynamicFeed, Icons.Outlined.DynamicFeed, "nav_news_feed"),
    DISCOVER("Discover", Icons.Rounded.Explore, Icons.Outlined.Explore, "nav_discover"),
    TOPICS("Topics", Icons.Rounded.Label, Icons.Outlined.Label, "nav_topics"),
    SAVED("Saved", Icons.Rounded.Bookmark, Icons.Outlined.BookmarkBorder, "nav_saved")
}

class MainActivity : ComponentActivity() {

    private var sharedUrlState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        handleShareIntent(intent)

        setContent {
            val viewModel: FolioViewModel = viewModel()
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            FolioTheme(darkTheme = darkTheme) {
                FolioApp(
                    viewModel = viewModel,
                    sharedUrl = sharedUrlState.value,
                    onConsumeSharedUrl = { sharedUrlState.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            sharedUrlState.value = extractFirstUrl(sharedText) ?: sharedText?.trim()
        }
    }
}

@Composable
private fun FolioApp(
    viewModel: FolioViewModel,
    sharedUrl: String?,
    onConsumeSharedUrl: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val feedListState = rememberLazyListState()
    val lifecycleOwner = LocalLifecycleOwner.current
    var topToastMessage by remember { mutableStateOf<String?>(null) }

    // Auto-reload & reshuffle feed whenever user closes and reopens the app (like Instagram)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                viewModel.onAppForegrounded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val activeFeedId by viewModel.activeFeedId.collectAsStateWithLifecycle()
    val customFeeds by viewModel.customFeeds.collectAsStateWithLifecycle()
    val feedArticles by viewModel.feedArticles.collectAsStateWithLifecycle()
    val allArticles by viewModel.allArticles.collectAsStateWithLifecycle()
    val allSites by viewModel.allSites.collectAsStateWithLifecycle()
    val discoverMode by viewModel.discoverMode.collectAsStateWithLifecycle()
    val discoverArticles by viewModel.discoverArticles.collectAsStateWithLifecycle()
    val discoverSites by viewModel.discoverSites.collectAsStateWithLifecycle()
    val discoverQuery by viewModel.discoverQuery.collectAsStateWithLifecycle()
    val discoverFilter by viewModel.discoverFilter.collectAsStateWithLifecycle()
    val topicsWithSites by viewModel.topicsWithSites.collectAsStateWithLifecycle()
    val allTopics by viewModel.allTopics.collectAsStateWithLifecycle()
    val collectionsWithPreview by viewModel.collectionsWithPreview.collectAsStateWithLifecycle()
    val allSavedArticles by viewModel.allSavedArticles.collectAsStateWithLifecycle()
    val sortMode by viewModel.sortMode.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val isPullRefreshing by viewModel.isPullRefreshing.collectAsStateWithLifecycle()
    val hasSeenSwitcherHint by viewModel.hasSeenSwitcherHint.collectAsStateWithLifecycle()
    val activeVideoId by viewModel.activeVideoId.collectAsStateWithLifecycle()
    val addLinkState by viewModel.addLinkState.collectAsStateWithLifecycle()
    val loadingFullArticleId by viewModel.loadingFullArticleId.collectAsStateWithLifecycle()
    val browserFallbackArticleId by viewModel.browserFallbackArticleId.collectAsStateWithLifecycle()
    val fullArticleError by viewModel.fullArticleError.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(FolioTab.NEWS_FEED) }
    var selectedTopic by remember { mutableStateOf<TopicItem?>(null) }
    var selectedCollection by remember { mutableStateOf<SavedCollectionItem?>(null) }
    var showAllSaved by remember { mutableStateOf(false) }

    // Modals & sheets
    var showFeedSwitcherSheet by remember { mutableStateOf(false) }
    var showAddLinkSheet by remember { mutableStateOf(false) }
    var pendingAddUrl by remember { mutableStateOf<String?>(null) }
    var saveToListArticleId by remember { mutableStateOf<Long?>(null) }
    var manageFeedsSiteId by remember { mutableStateOf<Long?>(null) }
    var manageFeedsTopic by remember { mutableStateOf<TopicItem?>(null) }
    var editTopicsArticleId by remember { mutableStateOf<Long?>(null) }
    var readerArticleId by remember { mutableStateOf<Long?>(null) }
    var readerFallbackArticle by remember { mutableStateOf<FeedArticleItem?>(null) }

    val activeFeed = remember(activeFeedId, customFeeds) {
        activeFeedId?.let { id -> customFeeds.firstOrNull { it.feed.id == id }?.feed }
    }
    val articleCountsBySite = remember(allArticles) {
        allArticles.groupingBy { it.sourceSiteId }.eachCount()
    }

    val saveToListArticle = remember(saveToListArticleId, allArticles) {
        saveToListArticleId?.let { id -> allArticles.firstOrNull { it.id == id } }
    }
    val manageFeedsSite = remember(manageFeedsSiteId, allSites) {
        manageFeedsSiteId?.let { id -> allSites.firstOrNull { it.id == id } }
    }
    val editTopicsArticle = remember(editTopicsArticleId, allArticles) {
        editTopicsArticleId?.let { id -> allArticles.firstOrNull { it.id == id } }
    }
    val readerArticle = remember(readerArticleId, allArticles, readerFallbackArticle) {
        readerArticleId?.let { id -> allArticles.firstOrNull { it.id == id } } ?: readerFallbackArticle
    }

    // Topic & Collection filtered article lists
    val articlesInSelectedTopicFlow = remember(selectedTopic?.id) {
        selectedTopic?.let { viewModel.observeArticlesForTopic(it.id) }
    }
    val articlesInSelectedTopic = articlesInSelectedTopicFlow?.collectAsStateWithLifecycle()?.value.orEmpty()

    val articlesInSelectedCollectionFlow = remember(selectedCollection?.id) {
        selectedCollection?.let { viewModel.observeArticlesInCollection(it.id) }
    }
    val articlesInSelectedCollection = articlesInSelectedCollectionFlow?.collectAsStateWithLifecycle()?.value.orEmpty()

    // Incoming Share Intent launches Add Link Sheet directly
    LaunchedEffect(sharedUrl) {
        if (!sharedUrl.isNullOrBlank()) {
            pendingAddUrl = sharedUrl
            showAddLinkSheet = true
            onConsumeSharedUrl()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { message ->
            topToastMessage = message
        }
    }

    LaunchedEffect(topToastMessage) {
        if (topToastMessage != null) {
            kotlinx.coroutines.delay(2600L)
            topToastMessage = null
        }
    }

    val openArticleReader: (FeedArticleItem) -> Unit = { article ->
        viewModel.setActiveVideoId(null)
        if (article.id > 0) {
            viewModel.markArticleAsRead(article.id)
            viewModel.fetchFullArticleIfNeeded(article)
            readerFallbackArticle = null
            readerArticleId = article.id
        } else {
            readerArticleId = null
            readerFallbackArticle = article
        }
    }

    val openSiteReader: (WebSiteItem) -> Unit = { site ->
        viewModel.setActiveVideoId(null)
        val latestFromSite = allArticles.firstOrNull { it.sourceSiteId == site.id }
        if (latestFromSite != null) {
            openArticleReader(latestFromSite)
        } else {
            readerArticleId = null
            readerFallbackArticle = FeedArticleItem(
                id = -site.id,
                sourceSiteId = site.id,
                sourceDomain = site.domain,
                sourceTitle = site.title,
                sourceFaviconUrl = site.faviconUrl,
                url = site.url,
                title = site.title,
                excerpt = site.excerpt,
                fullText = site.fullText,
                coverImageUrl = site.coverImageUrl,
                videoUrl = site.videoUrl,
                videoType = site.videoType,
                publishedAtMillis = site.addedAtMillis,
                isRead = site.isRead,
                isLiked = site.isLiked,
                topics = site.topics,
                feedIds = site.feedIds,
                collectionIds = site.collectionIds
            )
        }
    }

    val navigateToTopic: (TopicItem) -> Unit = { topic ->
        viewModel.setActiveVideoId(null)
        selectedTopic = topic
        currentTab = FolioTab.TOPICS
    }

    val onTabTap: (FolioTab) -> Unit = { tab ->
        viewModel.setActiveVideoId(null)
        if (tab == FolioTab.NEWS_FEED && currentTab == FolioTab.NEWS_FEED) {
            scope.launch { feedListState.animateScrollToItem(0) }
        }
        currentTab = tab
    }

    val onNewsFeedLongPress: () -> Unit = {
        viewModel.markSwitcherHintSeen()
        showFeedSwitcherSheet = true
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isExpanded = maxWidth >= 700.dp

            Scaffold(
                floatingActionButton = {
                    FloatingActionButton(
                        onClick = {
                            pendingAddUrl = null
                            viewModel.resetAddLink()
                            showAddLinkSheet = true
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.testTag("add_link_fab")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Add website link",
                            modifier = Modifier.size(26.dp)
                        )
                    }
                },
                bottomBar = {
                    if (!isExpanded) {
                        FolioBottomBar(
                            currentTab = currentTab,
                            hasCustomFeedActive = activeFeed != null,
                            onTabClick = onTabTap,
                            onNewsFeedLongPress = onNewsFeedLongPress
                        )
                    }
                },
                contentWindowInsets = WindowInsets.statusBars
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (isExpanded) {
                        FolioNavRail(
                            currentTab = currentTab,
                            hasCustomFeedActive = activeFeed != null,
                            onTabClick = onTabTap,
                            onNewsFeedLongPress = onNewsFeedLongPress
                        )
                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        when (currentTab) {
                            FolioTab.NEWS_FEED -> {
                                NewsFeedScreen(
                                    activeFeed = activeFeed,
                                    articles = feedArticles,
                                    totalLibraryCount = allArticles.size,
                                    sortMode = sortMode,
                                    isRefreshing = isPullRefreshing,
                                    isBackgroundSyncing = isRefreshing,
                                    showSwitcherHint = !hasSeenSwitcherHint && allSites.isNotEmpty(),
                                    activeVideoId = activeVideoId,
                                    listState = feedListState,
                                    onOpenFeedSwitcher = onNewsFeedLongPress,
                                    onDismissSwitcherHint = { viewModel.markSwitcherHintSeen() },
                                    onSortChange = { viewModel.setSortMode(it) },
                                    onRefresh = {
                                        viewModel.refreshFeedMetadata()
                                        scope.launch { feedListState.animateScrollToItem(0) }
                                    },
                                    onCycleTheme = { viewModel.cycleThemeMode() },
                                    onAddLinkClick = {
                                        pendingAddUrl = null
                                        viewModel.resetAddLink()
                                        showAddLinkSheet = true
                                    },
                                    onLoadSampleLibrary = { viewModel.loadSampleLibrary() },
                                    onPlayVideoClick = { articleId -> viewModel.setActiveVideoId(articleId) },
                                    onStopVideo = { viewModel.setActiveVideoId(null) },
                                    onOpenReader = openArticleReader,
                                    onTopicClick = navigateToTopic,
                                    onToggleLike = { viewModel.toggleArticleLike(it) },
                                    onOpenSaveToList = { saveToListArticleId = it.id },
                                    onOpenManageFeeds = { manageFeedsSiteId = it.sourceSiteId },
                                    onOpenEditTopics = { if (it.id > 0) editTopicsArticleId = it.id },
                                    onToggleRead = { viewModel.toggleArticleRead(it) },
                                    onDeleteArticle = { viewModel.deleteArticle(it) },
                                    onDeleteSourceSite = { viewModel.deleteSiteById(it.sourceSiteId, it.sourceDomain) }
                                )
                            }

                            FolioTab.DISCOVER -> {
                                DiscoverScreen(
                                    mode = discoverMode,
                                    articles = discoverArticles,
                                    sites = discoverSites,
                                    customFeeds = customFeeds,
                                    allTopics = allTopics,
                                    query = discoverQuery,
                                    filter = discoverFilter,
                                    onModeChange = { viewModel.setDiscoverMode(it) },
                                    onQueryChange = { viewModel.setDiscoverQuery(it) },
                                    onFilterChange = { viewModel.setDiscoverFilter(it) },
                                    onArticleClick = openArticleReader,
                                    onSiteClick = openSiteReader,
                                    onAddLinkClick = {
                                        pendingAddUrl = null
                                        viewModel.resetAddLink()
                                        showAddLinkSheet = true
                                    },
                                    onLoadSampleLibrary = { viewModel.loadSampleLibrary() }
                                )
                            }

                            FolioTab.TOPICS -> {
                                TopicsScreen(
                                    topics = topicsWithSites,
                                    selectedTopic = selectedTopic,
                                    articlesInSelectedTopic = articlesInSelectedTopic,
                                    activeVideoId = activeVideoId,
                                    onSelectTopic = {
                                        viewModel.setActiveVideoId(null)
                                        selectedTopic = it
                                    },
                                    onCreateTopic = { viewModel.createTopic(it) },
                                    onRenameTopic = { id, name -> viewModel.renameTopic(id, name) },
                                    onDeleteTopic = { id, name -> viewModel.deleteTopic(id, name) },
                                    onPlayVideoClick = { viewModel.setActiveVideoId(it) },
                                    onOpenReader = openArticleReader,
                                    onToggleLike = { viewModel.toggleArticleLike(it) },
                                    onOpenSaveToList = { saveToListArticleId = it.id },
                                    onOpenManageFeeds = { manageFeedsSiteId = it.sourceSiteId },
                                    onOpenEditTopics = { if (it.id > 0) editTopicsArticleId = it.id },
                                    onToggleRead = { viewModel.toggleArticleRead(it) },
                                    onDeleteArticle = { viewModel.deleteArticle(it) },
                                    onDeleteSourceSite = { viewModel.deleteSiteById(it.sourceSiteId, it.sourceDomain) },
                                    onAddLinkClick = {
                                        pendingAddUrl = null
                                        viewModel.resetAddLink()
                                        showAddLinkSheet = true
                                    },
                                    onOpenManageFeedsForTopic = { topic -> manageFeedsTopic = topic }
                                )
                            }

                            FolioTab.SAVED -> {
                                SavedListsScreen(
                                    collections = collectionsWithPreview,
                                    allSavedArticles = allSavedArticles,
                                    selectedCollection = selectedCollection,
                                    showAllSaved = showAllSaved,
                                    articlesInSelectedCollection = articlesInSelectedCollection,
                                    activeVideoId = activeVideoId,
                                    onSelectCollection = { col ->
                                        viewModel.setActiveVideoId(null)
                                        showAllSaved = false
                                        selectedCollection = col
                                    },
                                    onSelectAllSaved = {
                                        viewModel.setActiveVideoId(null)
                                        selectedCollection = null
                                        showAllSaved = true
                                    },
                                    onExitDetail = {
                                        viewModel.setActiveVideoId(null)
                                        selectedCollection = null
                                        showAllSaved = false
                                    },
                                    onCreateCollection = { viewModel.createCollection(it) },
                                    onRenameCollection = { id, name -> viewModel.renameCollection(id, name) },
                                    onDeleteCollection = { id, name -> viewModel.deleteCollection(id, name) },
                                    onPlayVideoClick = { viewModel.setActiveVideoId(it) },
                                    onOpenReader = openArticleReader,
                                    onTopicClick = navigateToTopic,
                                    onToggleLike = { viewModel.toggleArticleLike(it) },
                                    onOpenSaveToList = { saveToListArticleId = it.id },
                                    onOpenManageFeeds = { manageFeedsSiteId = it.sourceSiteId },
                                    onOpenEditTopics = { if (it.id > 0) editTopicsArticleId = it.id },
                                    onToggleRead = { viewModel.toggleArticleRead(it) },
                                    onDeleteArticle = { viewModel.deleteArticle(it) },
                                    onDeleteSourceSite = { viewModel.deleteSiteById(it.sourceSiteId, it.sourceDomain) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Full Article Reader & Native In-App Video Player Overlay
        AnimatedVisibility(
            visible = readerArticle != null,
            enter = slideInVertically(initialOffsetY = { it / 6 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 6 }) + fadeOut()
        ) {
            readerArticle?.let { article ->
                ReaderDetailScreen(
                    article = article,
                    onBack = {
                        viewModel.clearBrowserFallback(article.id)
                        readerArticleId = null
                        readerFallbackArticle = null
                    },
                    onOpenSaveToList = {
                        if (article.id > 0) saveToListArticleId = article.id
                    },
                    onOpenManageFeeds = { manageFeedsSiteId = article.sourceSiteId },
                    onOpenEditTopics = { if (article.id > 0) editTopicsArticleId = article.id },
                    onTopicClick = navigateToTopic,
                    onToggleRead = {
                        if (article.id > 0) viewModel.toggleArticleRead(article)
                    },
                    onSyncArticles = { synced ->
                        viewModel.importArticlesFromLivePage(article.sourceSiteId, article.sourceDomain, synced)
                    },
                    isLoadingFullText = loadingFullArticleId == article.id,
                    fullTextError = fullArticleError?.takeIf { it.first == article.id }?.second,
                    useBrowserFallback = browserFallbackArticleId == article.id,
                    onBrowserArticleExtracted = { content ->
                        viewModel.onFullArticleExtractedFromBrowser(article, content, fromLivePage = false)
                    },
                    onBrowserFallbackFailed = { reason ->
                        viewModel.onBrowserFallbackFailed(article.id, reason)
                    },
                    onLivePageArticleExtracted = { content ->
                        viewModel.onFullArticleExtractedFromBrowser(article, content, fromLivePage = true)
                    },
                    onReloadFullArticle = {
                        viewModel.fetchFullArticleIfNeeded(article, force = true)
                    }
                )
            }
        }

        // Sleek top-anchored status toast (never covers middle of screen, cards, or FAB)
        AnimatedVisibility(
            visible = topToastMessage != null,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 8.dp, start = 20.dp, end = 20.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                shadowElevation = 6.dp
            ) {
                Text(
                    text = topToastMessage.orEmpty(),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
        }
    }

    // Long-Press Custom Feed Switcher Sheet
    if (showFeedSwitcherSheet) {
        FeedSwitcherSheet(
            activeFeedId = activeFeedId,
            totalSitesCount = allSites.size,
            customFeeds = customFeeds,
            allSites = allSites,
            allTopics = allTopics,
            articleCountsBySite = articleCountsBySite,
            onSelectFeed = { feedId ->
                viewModel.selectActiveFeed(feedId)
                currentTab = FolioTab.NEWS_FEED
            },
            onCreateFeed = { name, desc, iconKey, switchTo ->
                viewModel.createCustomFeed(name, desc, iconKey, switchTo)
                if (switchTo) currentTab = FolioTab.NEWS_FEED
            },
            onUpdateFeed = { id, name, desc, iconKey ->
                viewModel.updateCustomFeed(id, name, desc, iconKey)
            },
            onDeleteFeed = { id, name ->
                viewModel.deleteCustomFeed(id, name)
            },
            onToggleSiteInFeed = { siteId, feedId, feedName, included ->
                viewModel.toggleSiteInFeed(siteId, feedId, feedName, included)
            },
            onToggleTopicInFeed = { topicId, topicName, feedId, feedName, included ->
                viewModel.toggleTopicInFeed(topicId, topicName, feedId, feedName, included)
            },
            onDismiss = { showFeedSwitcherSheet = false }
        )
    }

    if (showAddLinkSheet) {
        AddLinkSheet(
            uiState = addLinkState,
            initialUrl = pendingAddUrl,
            customFeeds = customFeeds,
            collections = collectionsWithPreview,
            existingTopicNames = allTopics.map { it.name },
            onAnalyzeUrl = { viewModel.analyzeUrl(it) },
            onStartManual = { viewModel.startManualDraft(it) },
            onRetryAi = { viewModel.retryAiTagging() },
            onUpdateDraft = { viewModel.updateDraft(it) },
            onSaveDraft = { viewModel.saveCurrentDraft() },
            onReset = {
                pendingAddUrl = null
                viewModel.resetAddLink()
            },
            onDismiss = {
                pendingAddUrl = null
                showAddLinkSheet = false
            }
        )
    }

    saveToListArticle?.let { article ->
        SaveToListSheet(
            title = article.title,
            collectionIds = article.collectionIds,
            collections = collectionsWithPreview,
            onToggleCollection = { colId, colName, included ->
                viewModel.toggleArticleInCollection(article.id, colId, colName, included)
            },
            onCreateAndSaveCollection = { name ->
                viewModel.createCollection(name, alsoSaveArticleId = article.id)
            },
            onDismiss = { saveToListArticleId = null }
        )
    }

    manageFeedsSite?.let { site ->
        ManageFeedsForSiteSheet(
            site = site,
            customFeeds = customFeeds,
            onToggleFeed = { feedId, feedName, included ->
                viewModel.toggleSiteInFeed(site.id, feedId, feedName, included)
            },
            onCreateFeedAndAssign = { name ->
                viewModel.createCustomFeed(name, "", "layers", switchToIt = false, assignSiteId = site.id)
            },
            onDismiss = { manageFeedsSiteId = null }
        )
    }

    manageFeedsTopic?.let { topic ->
        ManageFeedsForTopicSheet(
            topic = topic,
            customFeeds = customFeeds,
            onToggleFeed = { feedId, feedName, included ->
                viewModel.toggleTopicInFeed(topic.id, topic.name, feedId, feedName, included)
            },
            onCreateFeedAndAssign = { name ->
                viewModel.createCustomFeed(name, "", "label", switchToIt = false, assignTopicId = topic.id)
            },
            onDismiss = { manageFeedsTopic = null }
        )
    }

    editTopicsArticle?.let { article ->
        EditTopicsSheet(
            itemKey = "article_${article.id}",
            title = "Edit Article Tags",
            subtitle = article.title,
            initialTopics = article.topics,
            allTopics = allTopics,
            onSaveTopics = { tags ->
                viewModel.setTopicsForArticle(article.id, tags)
            },
            onDismiss = { editTopicsArticleId = null }
        )
    }
}

/**
 * Custom bottom navigation bar preserving 48dp+ touch targets, full navigation-bar insets,
 * and native long-press gesture on the News Feed tab to reveal Custom Feeds.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolioBottomBar(
    currentTab: FolioTab,
    hasCustomFeedActive: Boolean,
    onTabClick: (FolioTab) -> Unit,
    onNewsFeedLongPress: () -> Unit
) {
    val haptic = LocalHapticFeedback.current

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .height(68.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                FolioTab.entries.forEach { tab ->
                    val selected = tab == currentTab
                    val interactionSource = remember { MutableInteractionSource() }
                    val isFeedTab = tab == FolioTab.NEWS_FEED

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(14.dp))
                            .combinedClickable(
                                interactionSource = interactionSource,
                                indication = ripple(bounded = true),
                                onClick = { onTabClick(tab) },
                                onLongClick = if (isFeedTab) {
                                    {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onNewsFeedLongPress()
                                    }
                                } else null
                            )
                            .testTag(tab.tag),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (selected) {
                                        if (isFeedTab && hasCustomFeedActive) MaterialTheme.colorScheme.secondaryContainer
                                        else MaterialTheme.colorScheme.primaryContainer
                                    } else androidx.compose.ui.graphics.Color.Transparent
                                )
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label,
                                    tint = if (selected) {
                                        if (isFeedTab && hasCustomFeedActive) MaterialTheme.colorScheme.onSecondaryContainer
                                        else MaterialTheme.colorScheme.onPrimaryContainer
                                    } else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                                if (isFeedTab) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowUp,
                                        contentDescription = "Long press for custom feeds",
                                        tint = if (selected) {
                                            if (hasCustomFeedActive) MaterialTheme.colorScheme.onSecondaryContainer
                                            else MaterialTheme.colorScheme.onPrimaryContainer
                                        } else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolioNavRail(
    currentTab: FolioTab,
    hasCustomFeedActive: Boolean,
    onTabClick: (FolioTab) -> Unit,
    onNewsFeedLongPress: () -> Unit
) {
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = Modifier
            .width(84.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FolioTab.entries.forEach { tab ->
            val selected = tab == currentTab
            val isFeedTab = tab == FolioTab.NEWS_FEED
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .combinedClickable(
                        onClick = { onTabClick(tab) },
                        onLongClick = if (isFeedTab) {
                            {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onNewsFeedLongPress()
                            }
                        } else null
                    )
                    .padding(vertical = 8.dp)
                    .testTag("${tab.tag}_rail"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (selected) {
                                if (isFeedTab && hasCustomFeedActive) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.primaryContainer
                            } else androidx.compose.ui.graphics.Color.Transparent
                        )
                        .padding(horizontal = 14.dp, vertical = 5.dp)
                ) {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = tab.label,
                        tint = if (selected) {
                            if (isFeedTab && hasCustomFeedActive) MaterialTheme.colorScheme.onSecondaryContainer
                            else MaterialTheme.colorScheme.onPrimaryContainer
                        } else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}
