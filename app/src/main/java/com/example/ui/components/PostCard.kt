package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PublicOff
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.formatRelativeTime
import com.example.core.isArchiveArticle
import com.example.core.resolveDrawableOrUrl
import com.example.core.shareLink
import com.example.core.topicColor
import com.example.data.model.FeedArticleItem
import com.example.data.model.TopicItem

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FeedArticleCard(
    article: FeedArticleItem,
    isVideoActive: Boolean,
    onPlayVideoClick: () -> Unit,
    onOpenReader: () -> Unit,
    onTopicClick: (TopicItem) -> Unit,
    onToggleLike: () -> Unit,
    onOpenSaveToList: () -> Unit,
    onOpenManageFeeds: () -> Unit,
    onOpenEditTopics: () -> Unit,
    onToggleRead: () -> Unit,
    onDeleteArticle: () -> Unit,
    onDeleteSourceSite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isTextExpanded by remember(article.id) { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var galleryStartIndex by remember(article.id) { mutableIntStateOf(-1) }
    val mediaEntries = remember(article.id, article.imageUrls, article.videos, article.coverImageUrl, article.videoUrl) {
        buildArticleMediaEntries(article)
    }
    val showArchiveTag = remember(article.publishedAtMillis) {
        isArchiveArticle(article.publishedAtMillis)
    }

    val likeTint by animateColorAsState(
        targetValue = if (article.isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "likeTint"
    )
    val bookmarkTint by animateColorAsState(
        targetValue = if (article.isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "bookmarkTint"
    )

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("article_card_${article.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
        ) {
            // 1. Source Header (Reddit/Facebook style: website domain + publish time)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SourceAvatar(domain = article.sourceDomain, faviconUrl = article.sourceFaviconUrl)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = article.sourceDomain,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (article.hasVideo) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Videocam,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "Video",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = formatRelativeTime(article.publishedAtMillis),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (showArchiveTag) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                            ) {
                                Text(
                                    text = "Archive",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                        if (article.isRead) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Read",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Read",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("article_more_button_${article.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "More options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Open full article") },
                            leadingIcon = { Icon(Icons.Rounded.OpenInFull, null) },
                            onClick = {
                                menuExpanded = false
                                onOpenReader()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Manage source custom feeds") },
                            leadingIcon = { Icon(Icons.Rounded.Layers, null) },
                            onClick = {
                                menuExpanded = false
                                onOpenManageFeeds()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit article tags") },
                            leadingIcon = { Icon(Icons.Rounded.Label, null) },
                            onClick = {
                                menuExpanded = false
                                onOpenEditTopics()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (article.isRead) "Mark unread" else "Mark as read") },
                            leadingIcon = { Icon(Icons.Rounded.CheckCircle, null) },
                            onClick = {
                                menuExpanded = false
                                onToggleRead()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Share article link") },
                            leadingIcon = { Icon(Icons.Outlined.Share, null) },
                            onClick = {
                                menuExpanded = false
                                shareLink(context, article.title, article.url)
                            }
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Remove article") },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
                            onClick = {
                                menuExpanded = false
                                onDeleteArticle()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text("Remove ${article.sourceDomain}", color = MaterialTheme.colorScheme.error)
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.PublicOff,
                                    null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDeleteSourceSite()
                            }
                        )
                    }
                }
            }

            // 2. Article Title & Clickable Facebook-style Expanding Text
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isTextExpanded = !isTextExpanded }
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .testTag("article_writing_area_${article.id}")
            ) {
                Text(
                    text = article.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                val displayedText = if (isTextExpanded && article.fullText.isNotBlank()) article.fullText else article.excerpt
                if (displayedText.isNotBlank()) {
                    Text(
                        text = displayedText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                        maxLines = if (isTextExpanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isTextExpanded) "Show less" else "See more",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        if (isTextExpanded) {
                            Text(
                                text = "Open full reader →",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable { onOpenReader() }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 3. Facebook-style Multi-Media Collage (shows ALL photos + embedded YouTube/Vimeo videos)
            if (article.hasVideo && isVideoActive && !article.videoUrl.isNullOrBlank()) {
                InAppVideoPlayer(
                    videoUrl = article.videoUrl,
                    videoType = article.videoType,
                    isPlaying = true,
                    onToggleFullscreen = onOpenReader,
                    modifier = Modifier.fillMaxWidth()
                )
                if (mediaEntries.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { galleryStartIndex = 0 }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = formatMediaSummary(mediaEntries),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "View all media →",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            } else if (mediaEntries.isNotEmpty()) {
                FacebookMediaCollage(
                    entries = mediaEntries,
                    articleTitle = article.title,
                    articleId = article.id,
                    onTileClick = { index ->
                        val entry = mediaEntries[index]
                        if (entry.isVideo && index == 0) {
                            onPlayVideoClick()
                        } else {
                            galleryStartIndex = index
                        }
                    }
                )
                if (mediaEntries.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = formatMediaSummary(mediaEntries),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 4. Flat Multi-Topic Pills (inherited from source website)
            if (article.topics.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    article.topics.forEach { topic ->
                        val accent = topicColor(topic.colorSeed)
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = accent.copy(alpha = 0.13f),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable { onTopicClick(topic) }
                        ) {
                            Text(
                                text = topic.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = accent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                thickness = 1.dp,
                modifier = Modifier.padding(horizontal = 14.dp)
            )

            // 5. Instagram / Facebook Action Bar (48dp touch targets)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onToggleLike,
                    modifier = Modifier.testTag("article_like_button_${article.id}")
                ) {
                    Icon(
                        imageVector = if (article.isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = if (article.isLiked) "Unlike" else "Like",
                        tint = likeTint,
                        modifier = Modifier.size(22.dp)
                    )
                }
                IconButton(
                    onClick = onOpenManageFeeds,
                    modifier = Modifier.testTag("article_feeds_button_${article.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = "Manage source custom feeds",
                        tint = if (article.feedIds.isNotEmpty()) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                if (article.feedIds.isNotEmpty()) {
                    Text(
                        text = "${article.feedIds.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(end = 4.dp)
                    )
                }
                IconButton(
                    onClick = { shareLink(context, article.title, article.url) },
                    modifier = Modifier.testTag("article_share_button_${article.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = "Share article link",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "Read",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenReader() }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
                IconButton(
                    onClick = onOpenSaveToList,
                    modifier = Modifier.testTag("article_bookmark_button_${article.id}")
                ) {
                    Icon(
                        imageVector = if (article.isSaved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = if (article.isSaved) "Saved to list" else "Save article to list",
                        tint = bookmarkTint,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }

    if (galleryStartIndex >= 0 && mediaEntries.isNotEmpty()) {
        MediaGalleryDialog(
            entries = mediaEntries,
            initialIndex = galleryStartIndex,
            articleTitle = article.title,
            onDismiss = { galleryStartIndex = -1 }
        )
    }
}

@Composable
private fun FacebookMediaCollage(
    entries: List<ArticleMediaEntry>,
    articleTitle: String,
    articleId: Long,
    onTileClick: (Int) -> Unit
) {
    val gap = 2.dp
    when (entries.size) {
        1 -> {
            MediaCollageTile(
                entry = entries[0],
                contentDescription = articleTitle,
                playTag = "article_play_overlay_$articleId",
                isHero = true,
                onClick = { onTileClick(0) },
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            )
        }
        2 -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                horizontalArrangement = Arrangement.spacedBy(gap)
            ) {
                MediaCollageTile(
                    entry = entries[0],
                    contentDescription = "$articleTitle (1 of 2)",
                    playTag = "article_play_overlay_$articleId",
                    isHero = true,
                    onClick = { onTileClick(0) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                )
                MediaCollageTile(
                    entry = entries[1],
                    contentDescription = "$articleTitle (2 of 2)",
                    isHero = false,
                    onClick = { onTileClick(1) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                )
            }
        }
        3 -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(gap)
            ) {
                MediaCollageTile(
                    entry = entries[0],
                    contentDescription = "$articleTitle (1 of 3)",
                    playTag = "article_play_overlay_$articleId",
                    isHero = true,
                    onClick = { onTileClick(0) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    MediaCollageTile(
                        entry = entries[1],
                        contentDescription = "$articleTitle (2 of 3)",
                        isHero = false,
                        onClick = { onTileClick(1) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                    )
                    MediaCollageTile(
                        entry = entries[2],
                        contentDescription = "$articleTitle (3 of 3)",
                        isHero = false,
                        onClick = { onTileClick(2) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                    )
                }
            }
        }
        else -> {
            val extraCount = entries.size - 4
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(gap)
            ) {
                MediaCollageTile(
                    entry = entries[0],
                    contentDescription = "$articleTitle (1 of ${entries.size})",
                    playTag = "article_play_overlay_$articleId",
                    isHero = true,
                    onClick = { onTileClick(0) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    for (i in 1..3) {
                        MediaCollageTile(
                            entry = entries[i],
                            contentDescription = "$articleTitle (${i + 1} of ${entries.size})",
                            isHero = false,
                            overflowCount = if (i == 3 && extraCount > 0) extraCount else 0,
                            onClick = { onTileClick(i) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaCollageTile(
    entry: ArticleMediaEntry,
    contentDescription: String,
    isHero: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    playTag: String? = null,
    overflowCount: Int = 0
) {
    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
    ) {
        val resolvedModel = resolveDrawableOrUrl(entry.displayThumbnail)
        if (resolvedModel != null) {
            AsyncImage(
                model = resolvedModel,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.surfaceContainerHighest,
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            )
                        )
                    )
            )
        }

        if (entry.isVideo && overflowCount == 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .size(if (isHero) 58.dp else 40.dp)
                        .then(if (playTag != null) Modifier.testTag(playTag) else Modifier)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Play video natively in Folio",
                            tint = Color.White,
                            modifier = Modifier.size(if (isHero) 32.dp else 22.dp)
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.68f),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = when {
                            entry.isYouTube -> "YouTube"
                            entry.isVimeo -> "Vimeo"
                            else -> "Video"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }
        }

        if (overflowCount > 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.58f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "+$overflowCount",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
        }
    }
}

@Composable
fun SourceAvatar(
    domain: String,
    faviconUrl: String?,
    modifier: Modifier = Modifier
) {
    val initial = domain.firstOrNull()?.uppercaseChar()?.toString() ?: "W"
    val bgColor = topicColor(kotlin.math.abs(domain.hashCode()))
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(bgColor.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.labelLarge,
            color = bgColor
        )
        if (!faviconUrl.isNullOrBlank()) {
            AsyncImage(
                model = faviconUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        }
    }
}
