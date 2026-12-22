package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.core.resolveDrawableOrUrl
import com.example.data.model.ArticleVideoItem
import com.example.data.model.FeedArticleItem

data class ArticleMediaEntry(
    val imageUrl: String?,
    val video: ArticleVideoItem? = null
) {
    val isVideo: Boolean get() = video != null
    val isYouTube: Boolean get() = video?.url?.contains("youtube", ignoreCase = true) == true
    val isVimeo: Boolean get() = video?.url?.contains("vimeo", ignoreCase = true) == true
    val displayThumbnail: String? get() = imageUrl ?: video?.thumbnailUrl
}

/**
 * Builds a deduplicated, Facebook-style ordered list combining ALL videos (so YouTube/Vimeo
 * embeds are never hidden behind "+N") followed by all unique attached photos.
 */
fun buildArticleMediaEntries(article: FeedArticleItem): List<ArticleMediaEntry> {
    val result = mutableListOf<ArticleMediaEntry>()
    val videoThumbs = mutableSetOf<String>()

    article.effectiveVideos.forEach { vid ->
        val thumb = vid.thumbnailUrl?.takeIf { it.isNotBlank() }
            ?: article.coverImageUrl?.takeIf { article.effectiveImages.size <= 1 }
        if (thumb != null) videoThumbs.add(thumb.substringBefore('?').lowercase())
        result.add(ArticleMediaEntry(imageUrl = thumb, video = vid))
    }

    article.effectiveImages.forEach { img ->
        val key = img.substringBefore('?').lowercase()
        if (!videoThumbs.contains(key)) {
            result.add(ArticleMediaEntry(imageUrl = img, video = null))
        }
    }

    return result
}

fun formatMediaSummary(entries: List<ArticleMediaEntry>): String {
    val videoCount = entries.count { it.isVideo }
    val photoCount = entries.count { !it.isVideo }
    return buildList {
        if (videoCount > 0) add(if (videoCount == 1) "1 video" else "$videoCount videos")
        if (photoCount > 0) add(if (photoCount == 1) "1 photo" else "$photoCount photos")
    }.joinToString(" · ")
}

/**
 * Full-screen swipeable gallery showing ALL images and playable embedded videos attached to an article.
 */
@Composable
fun MediaGalleryDialog(
    entries: List<ArticleMediaEntry>,
    initialIndex: Int,
    articleTitle: String,
    onDismiss: () -> Unit
) {
    if (entries.isEmpty()) return
    val safeInitial = initialIndex.coerceIn(0, entries.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial) { entries.size }
    var playingPageIndex by remember {
        mutableIntStateOf(if (entries[safeInitial].isVideo) safeInitial else -1)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(onBack = onDismiss)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val entry = entries[page]
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    if (entry.video != null && playingPageIndex == page && pagerState.currentPage == page) {
                        InAppVideoPlayer(
                            videoUrl = entry.video.url,
                            videoType = entry.video.type,
                            isPlaying = true,
                            isFullscreen = false,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                        )
                    } else {
                        val model = resolveDrawableOrUrl(entry.displayThumbnail)
                        if (model != null) {
                            AsyncImage(
                                model = model,
                                contentDescription = articleTitle,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        if (entry.video != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = if (model != null) 0.28f else 0.7f))
                                    .clickable { playingPageIndex = page },
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    shadowElevation = 8.dp,
                                    modifier = Modifier.size(68.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "Play video",
                                            tint = Color.White,
                                            modifier = Modifier.size(38.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Top overlay bar with counter + badge + close button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f)
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("media_gallery_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close gallery",
                            tint = Color.White
                        )
                    }
                }

                val current = entries[pagerState.currentPage]
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (current.isVideo) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Videocam,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = when {
                                        current.isYouTube -> "YouTube"
                                        current.isVimeo -> "Vimeo"
                                        else -> "Video"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White
                                )
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.6f)
                    ) {
                        Text(
                            text = "${pagerState.currentPage + 1} / ${entries.size}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}
