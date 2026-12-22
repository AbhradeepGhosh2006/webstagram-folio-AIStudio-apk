package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.formatArticleDate
import com.example.core.formatRelativeTime
import com.example.core.resolveDrawableOrUrl
import com.example.core.shareLink
import com.example.core.topicColor
import com.example.data.model.FeedArticleItem
import com.example.data.model.TopicItem
import com.example.service.FullArticleContent
import com.example.ui.components.AttachedFullArticleExtractorWebView
import com.example.ui.components.InAppArticleWebView
import com.example.ui.components.InAppVideoPlayer
import com.example.ui.components.MediaGalleryDialog
import com.example.ui.components.buildArticleMediaEntries

/**
 * Full Article Reader & Native In-App Video Player destination.
 * Users watch the exact article's embedded video natively or switch between clean Reader view
 * and Live Page WebView right inside Folio without ever leaving for Chrome.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderDetailScreen(
    article: FeedArticleItem,
    onBack: () -> Unit,
    onOpenSaveToList: () -> Unit,
    onOpenManageFeeds: () -> Unit,
    onOpenEditTopics: () -> Unit,
    onTopicClick: (TopicItem) -> Unit,
    onToggleRead: () -> Unit,
    onSyncArticles: (List<com.example.data.repository.NewArticlePayload>) -> Unit = {},
    isLoadingFullText: Boolean = false,
    fullTextError: String? = null,
    useBrowserFallback: Boolean = false,
    onBrowserArticleExtracted: (FullArticleContent) -> Unit = {},
    onBrowserFallbackFailed: (String) -> Unit = {},
    onLivePageArticleExtracted: (FullArticleContent) -> Unit = {},
    onReloadFullArticle: () -> Unit = {}
) {
    val context = LocalContext.current
    val isBlockedPlaceholder = remember(article.id) {
        article.fullText.contains("blocked preview scraping", ignoreCase = true) ||
            article.fullText.contains("restricts automated preview", ignoreCase = true) ||
            article.excerpt.startsWith("Saved from ")
    }
    var selectedTab by remember(article.id, article.url) {
        mutableIntStateOf(if (isBlockedPlaceholder) 1 else 0)
    } // 0 = Reader & Video, 1 = Live Page
    var fullscreenVideoIndex by remember(article.id) { mutableIntStateOf(-1) }
    var galleryStartIndex by remember(article.id) { mutableIntStateOf(-1) }
    val allVideos = remember(article.id, article.videos, article.videoUrl) { article.effectiveVideos }
    val mediaEntries = remember(article.id, article.imageUrls, article.videos, article.coverImageUrl, article.videoUrl) {
        buildArticleMediaEntries(article)
    }
    val photoEntries = remember(mediaEntries) { mediaEntries.filter { !it.isVideo } }

    BackHandler {
        if (fullscreenVideoIndex >= 0) fullscreenVideoIndex = -1 else onBack()
    }

    if (fullscreenVideoIndex in allVideos.indices) {
        val activeVid = allVideos[fullscreenVideoIndex]
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(androidx.compose.ui.graphics.Color.Black)
        ) {
            InAppVideoPlayer(
                videoUrl = activeVid.url,
                videoType = activeVid.type,
                isPlaying = true,
                isFullscreen = true,
                onToggleFullscreen = { fullscreenVideoIndex = -1 },
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
        // Top Bar
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("reader_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = article.sourceDomain,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = formatArticleDate(article.publishedAtMillis),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onToggleRead) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = if (article.isRead) "Mark unread" else "Mark read",
                        tint = if (article.isRead) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onOpenManageFeeds) {
                    Icon(
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = "Manage source custom feeds",
                        tint = if (article.feedIds.isNotEmpty()) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onOpenSaveToList) {
                    Icon(
                        imageVector = if (article.isSaved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = "Save article to list",
                        tint = if (article.isSaved) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { shareLink(context, article.title, article.url) }) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share article link")
                }
            }
        }

        // Clean tab switch: Reader & Native Video vs Live In-App Webpage
        SecondaryTabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Reader & Video") },
                icon = { Icon(Icons.Rounded.MenuBook, null, Modifier.size(18.dp)) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Live Page") },
                icon = { Icon(Icons.Rounded.Language, null, Modifier.size(18.dp)) }
            )
        }

        if (selectedTab == 0) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                // ALL embedded videos (YouTube / Vimeo / direct MP4)
                if (allVideos.isNotEmpty()) {
                    allVideos.forEachIndexed { idx, vid ->
                        if (allVideos.size > 1) {
                            val label = when {
                                vid.url.contains("youtube", true) -> "YouTube Video ${idx + 1}"
                                vid.url.contains("vimeo", true) -> "Vimeo Video ${idx + 1}"
                                else -> "Video ${idx + 1}"
                            }
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                            )
                        }
                        InAppVideoPlayer(
                            videoUrl = vid.url,
                            videoType = vid.type,
                            isPlaying = idx == 0,
                            isFullscreen = false,
                            onToggleFullscreen = { fullscreenVideoIndex = idx },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (idx < allVideos.lastIndex) {
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                    }
                } else {
                    val resolvedCover = resolveDrawableOrUrl(article.coverImageUrl)
                    if (resolvedCover != null) {
                        AsyncImage(
                            model = resolvedCover,
                            contentDescription = article.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clickable { galleryStartIndex = 0 }
                        )
                    }
                }

                // Swipeable photo gallery strip for ALL attached images
                val galleryImages = if (allVideos.isNotEmpty()) photoEntries else photoEntries.drop(1)
                if (galleryImages.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = if (galleryImages.size == 1) "Attached Photo" else "Attached Photos (${galleryImages.size})",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                    )
                    LazyRow(
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(galleryImages) { _, entry ->
                            val targetIdx = mediaEntries.indexOf(entry).coerceAtLeast(0)
                            val model = resolveDrawableOrUrl(entry.displayThumbnail)
                            if (model != null) {
                                AsyncImage(
                                    model = model,
                                    contentDescription = article.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(width = 220.dp, height = 140.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .clickable { galleryStartIndex = targetIdx }
                                )
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Text(
                        text = article.title,
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    // Interactive flat topic tags + quick edit trigger
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        article.topics.forEach { topic ->
                            val accent = topicColor(topic.colorSeed)
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = accent.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        onBack()
                                        onTopicClick(topic)
                                    }
                            ) {
                                Text(
                                    text = topic.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accent,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable(onClick = onOpenEditTopics)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Label, null, Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Edit tags", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))
                    if (isLoadingFullText) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(50))
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (useBrowserFallback) {
                                "Loading full article via browser…"
                            } else {
                                "Fetching full article from ${article.sourceDomain}…"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    Text(
                        text = article.fullText.ifBlank { article.excerpt },
                        style = MaterialTheme.typography.bodyLarge.copy(
                            lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.15f
                        ),
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.92f)
                    )
                    if (!isLoadingFullText && article.fullText.length < 700) {
                        val friendlyMessage = remember(fullTextError) {
                            when {
                                fullTextError.isNullOrBlank() ->
                                    "Showing article summary. Load the full story or switch to Live Page."
                                fullTextError.contains("403") ||
                                    fullTextError.contains("HTTP 40", ignoreCase = true) ||
                                    fullTextError.contains("BROWSER_FALLBACK", ignoreCase = true) ->
                                    "This site blocks automatic reading. Tap Open Live Page to read it directly."
                                else -> fullTextError
                            }
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = friendlyMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = onReloadFullArticle,
                                        modifier = Modifier.testTag("reader_load_full_article_button")
                                    ) {
                                        Text(if (fullTextError != null) "Retry" else "Load Full Text")
                                    }
                                    TextButton(
                                        onClick = { selectedTab = 1 },
                                        colors = ButtonDefaults.textButtonColors(
                                            contentColor = MaterialTheme.colorScheme.primary
                                        ),
                                        modifier = Modifier.testTag("reader_open_live_page_button")
                                    ) {
                                        Text("Open Live Page →")
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        } else {
            InAppArticleWebView(
                url = article.url,
                domain = article.sourceDomain,
                onSyncArticles = onSyncArticles,
                onAutoExtractFullArticle = onLivePageArticleExtracted,
                modifier = Modifier.fillMaxSize()
            )
        }
        }

        // Attached crash-hardened browser extractor fallback for HTTP 403 / Cloudflare sites
        if (selectedTab == 0 && useBrowserFallback) {
            AttachedFullArticleExtractorWebView(
                url = article.url,
                onExtracted = onBrowserArticleExtracted,
                onFailed = onBrowserFallbackFailed,
                modifier = Modifier.align(Alignment.BottomStart)
            )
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
