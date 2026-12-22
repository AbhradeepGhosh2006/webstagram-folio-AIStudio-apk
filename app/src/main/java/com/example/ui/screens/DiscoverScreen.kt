package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.resolveDrawableOrUrl
import com.example.core.topicColor
import com.example.data.model.CustomFeedWithCount
import com.example.data.model.FeedArticleItem
import com.example.data.model.TopicItem
import com.example.data.model.WebSiteItem
import com.example.ui.components.EditorialEmptyState
import com.example.viewmodel.DiscoverFilter
import com.example.viewmodel.DiscoverMode

/**
 * Instagram-style Discover page showing ALL articles OR ALL websites added across the library,
 * irrespective of custom feed assignments.
 */
@Composable
fun DiscoverScreen(
    mode: DiscoverMode,
    articles: List<FeedArticleItem>,
    sites: List<WebSiteItem>,
    customFeeds: List<CustomFeedWithCount> = emptyList(),
    allTopics: List<TopicItem> = emptyList(),
    query: String,
    filter: DiscoverFilter,
    onModeChange: (DiscoverMode) -> Unit,
    onQueryChange: (String) -> Unit,
    onFilterChange: (DiscoverFilter) -> Unit,
    onArticleClick: (FeedArticleItem) -> Unit,
    onSiteClick: (WebSiteItem) -> Unit,
    onAddLinkClick: () -> Unit,
    onLoadSampleLibrary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isEmpty = if (mode == DiscoverMode.ARTICLES) articles.isEmpty() else sites.isEmpty()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(
                text = "Discover",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "Browse every article and website regardless of custom feed",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))

            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("discover_mode_toggle")
            ) {
                DiscoverMode.entries.forEachIndexed { index, item ->
                    SegmentedButton(
                        selected = mode == item,
                        onClick = { onModeChange(item) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = DiscoverMode.entries.size
                        ),
                        modifier = Modifier.testTag("discover_mode_${item.name.lowercase()}")
                    ) {
                        Text(item.label)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text("Search titles, domains, or article tags...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotBlank()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("discover_search_input")
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(DiscoverFilter.entries) { item ->
                FilterChip(
                    selected = item == filter,
                    onClick = { onFilterChange(item) },
                    label = { Text(item.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
        }

        // Quick searchable article tag suggestions
        val matchingTags = if (query.isBlank()) {
            allTopics.take(12)
        } else {
            val q = query.trim().lowercase()
            allTopics.filter { it.name.lowercase().contains(q) }.take(12)
        }
        if (matchingTags.isNotEmpty() && mode == DiscoverMode.ARTICLES) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(matchingTags, key = { "tag_${it.id}" }) { tag ->
                    val isTagActive = query.equals(tag.name, ignoreCase = true)
                    val accent = topicColor(tag.colorSeed)
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (isTagActive) accent.copy(alpha = 0.25f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                onQueryChange(if (isTagActive) "" else tag.name)
                            }
                            .testTag("discover_tag_chip_${tag.name.lowercase()}")
                    ) {
                        Text(
                            text = "#${tag.name}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (isTagActive) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isTagActive) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (isEmpty) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                EditorialEmptyState(
                    title = if (query.isNotBlank() || filter != DiscoverFilter.ALL) "Nothing matches yet"
                    else "Explore your full web library",
                    body = if (query.isNotBlank() || filter != DiscoverFilter.ALL)
                        "Try clearing your search or switching filters."
                    else "Every article and website you add shows up here in a visual grid.",
                    primaryLabel = if (query.isNotBlank() || filter != DiscoverFilter.ALL) "Reset Filters"
                    else "Add Website Link",
                    onPrimaryClick = {
                        if (query.isNotBlank() || filter != DiscoverFilter.ALL) {
                            onQueryChange("")
                            onFilterChange(DiscoverFilter.ALL)
                        } else onAddLinkClick()
                    },
                    secondaryLabel = if (query.isBlank() && filter == DiscoverFilter.ALL) "Explore Sample Sites" else null,
                    onSecondaryClick = if (query.isBlank() && filter == DiscoverFilter.ALL) onLoadSampleLibrary else null,
                    showIllustration = false
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 164.dp),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = 6.dp,
                    bottom = 104.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
                    .testTag("discover_grid")
            ) {
                if (mode == DiscoverMode.ARTICLES) {
                    items(articles, key = { "art_${it.id}" }) { article ->
                        DiscoverTile(
                            title = article.title,
                            domain = article.sourceDomain,
                            topicBadge = article.topics.firstOrNull()?.name ?: article.sourceDomain,
                            coverImageUrl = article.coverImageUrl,
                            hasVideo = article.hasVideo,
                            isSaved = article.isSaved,
                            testTag = "discover_article_tile_${article.id}",
                            onClick = { onArticleClick(article) }
                        )
                    }
                } else {
                    val feedNamesById = customFeeds.associate { it.feed.id to it.feed.name }
                    items(sites, key = { "site_${it.id}" }) { site ->
                        val assignedNames = site.feedIds.mapNotNull { feedNamesById[it] }
                        val feedBadge = when {
                            assignedNames.isEmpty() -> "Main Feed"
                            assignedNames.size == 1 -> assignedNames.first()
                            else -> "${assignedNames.first()} +${assignedNames.size - 1}"
                        }
                        DiscoverTile(
                            title = site.title,
                            domain = site.domain,
                            topicBadge = feedBadge,
                            coverImageUrl = site.coverImageUrl,
                            hasVideo = site.hasVideo,
                            isSaved = site.isSaved,
                            testTag = "discover_site_tile_${site.id}",
                            onClick = { onSiteClick(site) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverTile(
    title: String,
    domain: String,
    topicBadge: String,
    coverImageUrl: String?,
    hasVideo: Boolean,
    isSaved: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val accent = topicColor(kotlin.math.abs(domain.hashCode()))
    val resolvedCover = resolveDrawableOrUrl(coverImageUrl)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.86f)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        if (resolvedCover != null) {
            AsyncImage(
                model = resolvedCover,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(accent.copy(alpha = 0.85f), accent.copy(alpha = 0.38f))
                        )
                    )
            )
        }

        // Legibility scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.15f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.82f)
                        )
                    )
                )
        )

        // Top badges (Video / Saved)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isSaved) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Bookmark,
                            contentDescription = "Saved",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
            if (hasVideo) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Has playable video",
                            tint = Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }

        // Bottom caption
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color.Black.copy(alpha = 0.5f)
            ) {
                Text(
                    text = topicBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = domain,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
