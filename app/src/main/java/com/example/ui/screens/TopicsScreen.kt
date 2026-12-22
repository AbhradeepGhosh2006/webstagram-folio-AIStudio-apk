package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.data.model.FeedArticleItem
import com.example.data.model.TopicItem
import com.example.data.model.TopicWithSites
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.FeedArticleCard

@Composable
fun TopicsScreen(
    topics: List<TopicWithSites>,
    selectedTopic: TopicItem?,
    articlesInSelectedTopic: List<FeedArticleItem>,
    activeVideoId: Long?,
    onSelectTopic: (TopicItem?) -> Unit,
    onCreateTopic: (String) -> Unit,
    onRenameTopic: (Long, String) -> Unit,
    onDeleteTopic: (Long, String) -> Unit,
    onPlayVideoClick: (Long) -> Unit,
    onOpenReader: (FeedArticleItem) -> Unit,
    onToggleLike: (FeedArticleItem) -> Unit,
    onOpenSaveToList: (FeedArticleItem) -> Unit,
    onOpenManageFeeds: (FeedArticleItem) -> Unit,
    onOpenEditTopics: (FeedArticleItem) -> Unit,
    onToggleRead: (FeedArticleItem) -> Unit,
    onDeleteArticle: (FeedArticleItem) -> Unit,
    onDeleteSourceSite: (FeedArticleItem) -> Unit,
    onAddLinkClick: () -> Unit,
    onOpenManageFeedsForTopic: (TopicItem) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var renamingTopic by remember { mutableStateOf<TopicItem?>(null) }
    var topicSearchQuery by remember { mutableStateOf("") }

    if (selectedTopic != null) {
        BackHandler { onSelectTopic(null) }

        val siteCountForTopic = remember(selectedTopic.id, topics) {
            topics.firstOrNull { it.topic.id == selectedTopic.id }?.siteCount ?: 0
        }

        Column(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { onSelectTopic(null) }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to topics")
                }
                val accent = topicColor(selectedTopic.colorSeed)
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(accent)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selectedTopic.name,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${articlesInSelectedTopic.size} article(s) across $siteCountForTopic website(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { onOpenManageFeedsForTopic(selectedTopic) },
                    modifier = Modifier.testTag("topic_add_to_feed_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = "Add tag to custom feed",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = { renamingTopic = selectedTopic }) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Rename topic")
                }
            }

            if (articlesInSelectedTopic.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EditorialEmptyState(
                        title = "No articles under ${selectedTopic.name}",
                        body = "When you add links covering ${selectedTopic.name}—or assign this tag manually—their articles will appear here automatically.",
                        primaryLabel = "Add Website Link",
                        onPrimaryClick = onAddLinkClick,
                        showIllustration = false
                    )
                }
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = 6.dp,
                            bottom = 104.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 640.dp)
                    ) {
                        items(articlesInSelectedTopic, key = { it.id }) { article ->
                            FeedArticleCard(
                                article = article,
                                isVideoActive = activeVideoId == article.id,
                                onPlayVideoClick = { onPlayVideoClick(article.id) },
                                onOpenReader = { onOpenReader(article) },
                                onTopicClick = { clicked -> onSelectTopic(clicked) },
                                onToggleLike = { onToggleLike(article) },
                                onOpenSaveToList = { onOpenSaveToList(article) },
                                onOpenManageFeeds = { onOpenManageFeeds(article) },
                                onOpenEditTopics = { onOpenEditTopics(article) },
                                onToggleRead = { onToggleRead(article) },
                                onDeleteArticle = { onDeleteArticle(article) },
                                onDeleteSourceSite = { onDeleteSourceSite(article) }
                            )
                        }
                    }
                }
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Topics",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Search tags or add any tag straight into a custom feed",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.testTag("add_topic_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Create custom topic",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (topics.isNotEmpty()) {
                OutlinedTextField(
                    value = topicSearchQuery,
                    onValueChange = { topicSearchQuery = it },
                    placeholder = { Text("Search article tags...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (topicSearchQuery.isNotBlank()) {
                            IconButton(onClick = { topicSearchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear tag search")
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
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .testTag("topics_search_input")
                )
            }

            val filteredTopics = remember(topics, topicSearchQuery) {
                val q = topicSearchQuery.trim().lowercase()
                if (q.isEmpty()) topics
                else topics.filter { it.topic.name.lowercase().contains(q) }
            }

            if (topics.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EditorialEmptyState(
                        title = "Topics build themselves",
                        body = "Paste links and Folio automatically tags each individual article based on what is written inside it.",
                        primaryLabel = "Create Custom Topic",
                        onPrimaryClick = { showCreateDialog = true },
                        secondaryLabel = "Add Website Link",
                        onSecondaryClick = onAddLinkClick,
                        showIllustration = false
                    )
                }
            } else if (filteredTopics.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EditorialEmptyState(
                        title = "No tags match \"$topicSearchQuery\"",
                        body = "Try a different search term or create this tag manually.",
                        primaryLabel = "Create \"${topicSearchQuery.trim()}\"",
                        onPrimaryClick = {
                            onCreateTopic(topicSearchQuery.trim())
                            topicSearchQuery = ""
                        },
                        secondaryLabel = "Clear Search",
                        onSecondaryClick = { topicSearchQuery = "" },
                        showIllustration = false
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 164.dp),
                    contentPadding = PaddingValues(
                        start = 14.dp,
                        end = 14.dp,
                        top = 6.dp,
                        bottom = 104.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("topics_grid")
                ) {
                    items(filteredTopics, key = { it.topic.id }) { item ->
                        TopicCard(
                            item = item,
                            onClick = { onSelectTopic(item.topic) },
                            onAddToFeed = { onOpenManageFeedsForTopic(item.topic) },
                            onRename = { renamingTopic = item.topic },
                            onDelete = { onDeleteTopic(item.topic.id, item.topic.name) }
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        TopicNameDialog(
            title = "New Topic",
            initialName = "",
            onDismiss = { showCreateDialog = false },
            onSave = { name ->
                onCreateTopic(name)
                showCreateDialog = false
            }
        )
    }

    renamingTopic?.let { topic ->
        TopicNameDialog(
            title = "Rename Topic",
            initialName = topic.name,
            onDismiss = { renamingTopic = null },
            onSave = { name ->
                onRenameTopic(topic.id, name)
                if (selectedTopic?.id == topic.id) {
                    onSelectTopic(topic.copy(name = name))
                }
                renamingTopic = null
            }
        )
    }
}

@Composable
private fun TopicCard(
    item: TopicWithSites,
    onClick: () -> Unit,
    onAddToFeed: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = topicColor(item.topic.colorSeed)
    var menuOpen by remember { mutableStateOf(false) }
    val preview = resolveDrawableOrUrl(item.previewImageUrls.firstOrNull())

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .height(142.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("topic_card_${item.topic.name.lowercase()}")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (preview != null) {
                AsyncImage(
                    model = preview,
                    contentDescription = item.topic.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.25f),
                                    accent.copy(alpha = 0.72f),
                                    Color.Black.copy(alpha = 0.85f)
                                )
                            )
                        )
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(accent.copy(alpha = 0.82f), accent.copy(alpha = 0.45f))
                            )
                        )
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(2.dp)
            ) {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Topic options",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Add to custom feed") },
                        leadingIcon = { Icon(Icons.Rounded.Layers, null) },
                        onClick = {
                            menuOpen = false
                            onAddToFeed()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                        onClick = {
                            menuOpen = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error)
                        },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        }
                    )
                }
            }

            Icon(
                imageVector = if (item.topic.isAiGenerated) Icons.Rounded.AutoAwesome else Icons.Rounded.Label,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(14.dp)
                    .size(18.dp)
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(14.dp)
            ) {
                Text(
                    text = item.topic.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val countLabel = if (item.articleCount > 0) {
                    "${item.articleCount} article${if (item.articleCount == 1) "" else "s"}"
                } else {
                    "${item.siteCount} website${if (item.siteCount == 1) "" else "s"}"
                }
                Text(
                    text = countLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
private fun TopicNameDialog(
    title: String,
    initialName: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Topic name") },
                placeholder = { Text("e.g. VFX, Travel, Cooking") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim()) },
                enabled = name.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
