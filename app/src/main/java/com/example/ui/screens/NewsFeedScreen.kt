package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brightness4
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DynamicFeed
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.height
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.example.core.FeedSortMode
import com.example.core.feedIconFor
import com.example.data.model.CustomFeedItem
import com.example.data.model.FeedArticleItem
import com.example.data.model.TopicItem
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.FeedArticleCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewsFeedScreen(
    activeFeed: CustomFeedItem?,
    articles: List<FeedArticleItem>,
    totalLibraryCount: Int,
    sortMode: FeedSortMode,
    isRefreshing: Boolean,
    isBackgroundSyncing: Boolean = false,
    showSwitcherHint: Boolean,
    activeVideoId: Long?,
    listState: LazyListState,
    onOpenFeedSwitcher: () -> Unit,
    onDismissSwitcherHint: () -> Unit,
    onSortChange: (FeedSortMode) -> Unit,
    onRefresh: () -> Unit,
    onCycleTheme: () -> Unit,
    onAddLinkClick: () -> Unit,
    onLoadSampleLibrary: () -> Unit,
    onPlayVideoClick: (Long) -> Unit,
    onStopVideo: () -> Unit,
    onOpenReader: (FeedArticleItem) -> Unit,
    onTopicClick: (TopicItem) -> Unit,
    onToggleLike: (FeedArticleItem) -> Unit,
    onOpenSaveToList: (FeedArticleItem) -> Unit,
    onOpenManageFeeds: (FeedArticleItem) -> Unit,
    onOpenEditTopics: (FeedArticleItem) -> Unit,
    onToggleRead: (FeedArticleItem) -> Unit,
    onDeleteArticle: (FeedArticleItem) -> Unit,
    onDeleteSourceSite: (FeedArticleItem) -> Unit,
    modifier: Modifier = Modifier
) {
    // Auto-pause inline video when its card scrolls out of the visible viewport
    val visibleIds by remember {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Long }.toSet()
        }
    }
    val scope = rememberCoroutineScope()

    // Always anchor cleanly at the very top when switching feeds or sort modes
    LaunchedEffect(activeFeed?.id, sortMode) {
        listState.scrollToItem(0)
    }

    LaunchedEffect(visibleIds, activeVideoId) {
        if (activeVideoId != null && visibleIds.isNotEmpty() && !visibleIds.contains(activeVideoId)) {
            onStopVideo()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Unified Top Header showing active feed (Main Feed or isolated Custom Feed)
        Surface(
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenFeedSwitcher)
                        .testTag("top_feed_switcher_trigger")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (activeFeed != null) feedIconFor(activeFeed.iconKey)
                            else Icons.Rounded.DynamicFeed,
                            contentDescription = null,
                            tint = if (activeFeed != null) MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = activeFeed?.name ?: "Main Feed",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Switch custom feed",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("refresh_feed_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh articles",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onCycleTheme,
                    modifier = Modifier.testTag("theme_toggle_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Brightness4,
                        contentDescription = "Toggle light or dark theme",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Subtle dismissible tip about long-pressing News Feed button
        AnimatedVisibility(visible = showSwitcherHint) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp)
                    .clickable(onClick = onOpenFeedSwitcher)
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TouchApp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Tip: Long-press News Feed tab to switch custom feeds",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismissSwitcherHint) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss tip",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // Sort / Filter Strip
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(FeedSortMode.entries) { mode ->
                val selected = mode == sortMode
                FilterChip(
                    selected = selected,
                    onClick = { onSortChange(mode) },
                    label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier.testTag("sort_chip_${mode.name.lowercase()}")
                )
            }
            if (activeFeed != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Text(
                            text = "Isolated feed",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        // Subtle flat hairline while checking websites silently in the background (never hovers over cards)
        if (isBackgroundSyncing && !isRefreshing) {
            LinearProgressIndicator(
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }

        // Continuous Reddit / Facebook-Style Scrolling Article Stream
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .weight(1f)
                .clipToBounds()
        ) {
            if (articles.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    if (activeFeed != null) {
                        EditorialEmptyState(
                            title = "${activeFeed.name} is empty",
                            body = "Only articles from websites you explicitly assign to ${activeFeed.name} appear here. Content from other custom feeds will never mix in.",
                            primaryLabel = "Add Website to Feed",
                            onPrimaryClick = onAddLinkClick,
                            secondaryLabel = "Switch to Main Feed",
                            onSecondaryClick = onOpenFeedSwitcher,
                            showIllustration = false
                        )
                    } else if (sortMode != FeedSortMode.FOR_YOU && sortMode != FeedSortMode.LATEST && totalLibraryCount > 0) {
                        EditorialEmptyState(
                            title = "No matching articles",
                            body = "Try switching back to For You to see everything in your News Feed.",
                            primaryLabel = "Show For You",
                            onPrimaryClick = { onSortChange(FeedSortMode.FOR_YOU) },
                            showIllustration = false
                        )
                    } else if (isRefreshing || isBackgroundSyncing) {
                        EditorialEmptyState(
                            title = "Loading articles...",
                            body = "Fetching the latest posts, images, and embedded videos from your added websites.",
                            primaryLabel = "Refresh",
                            onPrimaryClick = onRefresh,
                            showIllustration = false
                        )
                    } else {
                        EditorialEmptyState(
                            title = "Your Folio is ready",
                            body = "Paste any website link and Folio will pull its latest articles, images, and playable videos straight into your scrolling feed.",
                            primaryLabel = "Paste Your First Link",
                            onPrimaryClick = onAddLinkClick,
                            secondaryLabel = "Explore Sample Sites",
                            onSecondaryClick = onLoadSampleLibrary,
                            showIllustration = true
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = 8.dp,
                            bottom = 104.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 640.dp)
                            .testTag("news_feed_list")
                    ) {
                        items(articles, key = { it.id }) { article ->
                            FeedArticleCard(
                                article = article,
                                isVideoActive = activeVideoId == article.id,
                                onPlayVideoClick = { onPlayVideoClick(article.id) },
                                onOpenReader = { onOpenReader(article) },
                                onTopicClick = onTopicClick,
                                onToggleLike = { onToggleLike(article) },
                                onOpenSaveToList = { onOpenSaveToList(article) },
                                onOpenManageFeeds = { onOpenManageFeeds(article) },
                                onOpenEditTopics = { onOpenEditTopics(article) },
                                onToggleRead = { onToggleRead(article) },
                                onDeleteArticle = { onDeleteArticle(article) },
                                onDeleteSourceSite = { onDeleteSourceSite(article) }
                            )
                        }
                        item(key = "feed_end_footer") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "You're all caught up",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Pull down at the top to refresh for new posts",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                                )
                                TextButton(
                                    onClick = { scope.launch { listState.animateScrollToItem(0) } },
                                    modifier = Modifier.testTag("feed_back_to_top_button")
                                ) {
                                    Text("Back to top ↑")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
