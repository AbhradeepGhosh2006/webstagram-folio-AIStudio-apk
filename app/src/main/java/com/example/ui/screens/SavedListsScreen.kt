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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.resolveDrawableOrUrl
import com.example.data.model.FeedArticleItem
import com.example.data.model.SavedCollectionItem
import com.example.data.model.SavedCollectionWithPreview
import com.example.data.model.TopicItem
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.FeedArticleCard

@Composable
fun SavedListsScreen(
    collections: List<SavedCollectionWithPreview>,
    allSavedArticles: List<FeedArticleItem>,
    selectedCollection: SavedCollectionItem?, // null with showAllSaved=true => "All Saved"
    showAllSaved: Boolean,
    articlesInSelectedCollection: List<FeedArticleItem>,
    activeVideoId: Long?,
    onSelectCollection: (SavedCollectionItem?) -> Unit,
    onSelectAllSaved: () -> Unit,
    onExitDetail: () -> Unit,
    onCreateCollection: (String) -> Unit,
    onRenameCollection: (Long, String) -> Unit,
    onDeleteCollection: (Long, String) -> Unit,
    onPlayVideoClick: (Long) -> Unit,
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
    var showCreateDialog by remember { mutableStateOf(false) }
    var renamingCollection by remember { mutableStateOf<SavedCollectionItem?>(null) }

    val inDetail = selectedCollection != null || showAllSaved
    if (inDetail) {
        BackHandler { onExitDetail() }
        val displayedArticles = if (showAllSaved) allSavedArticles else articlesInSelectedCollection
        val headerTitle = if (showAllSaved) "All Saved" else selectedCollection?.name.orEmpty()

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
                IconButton(onClick = onExitDetail) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to saved lists")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = headerTitle,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${displayedArticles.size} saved article(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (selectedCollection != null) {
                    IconButton(onClick = { renamingCollection = selectedCollection }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Rename list")
                    }
                }
            }

            if (displayedArticles.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EditorialEmptyState(
                        title = "Nothing saved here yet",
                        body = "Tap the bookmark icon on any article or video in your News Feed to save it into this list.",
                        primaryLabel = "Back to Lists",
                        onPrimaryClick = onExitDetail,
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
                        items(displayedArticles, key = { it.id }) { article ->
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
                        text = "Saved",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Organize favorite reads & videos into Instagram-style lists",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.testTag("add_collection_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Create new saved list",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (collections.isEmpty() && allSavedArticles.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EditorialEmptyState(
                        title = "No saved lists yet",
                        body = "Create collections like Watch Later, VFX Breakdowns, or Recipes and bookmark any article into them.",
                        primaryLabel = "Create First List",
                        onPrimaryClick = { showCreateDialog = true },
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
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("saved_collections_grid")
                ) {
                    // Always show All Saved collage first
                    item(key = "all_saved") {
                        CollectionCollageCard(
                            title = "All Saved",
                            count = allSavedArticles.size,
                            imageUrls = allSavedArticles.mapNotNull { it.coverImageUrl }.take(4),
                            onClick = onSelectAllSaved,
                            onRename = null,
                            onDelete = null
                        )
                    }

                    items(collections, key = { it.collection.id }) { item ->
                        CollectionCollageCard(
                            title = item.collection.name,
                            count = item.siteCount,
                            imageUrls = item.previewImageUrls,
                            onClick = { onSelectCollection(item.collection) },
                            onRename = { renamingCollection = item.collection },
                            onDelete = { onDeleteCollection(item.collection.id, item.collection.name) }
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CollectionNameDialog(
            title = "New Saved List",
            initialName = "",
            onDismiss = { showCreateDialog = false },
            onSave = { name ->
                onCreateCollection(name)
                showCreateDialog = false
            }
        )
    }

    renamingCollection?.let { col ->
        CollectionNameDialog(
            title = "Rename List",
            initialName = col.name,
            onDismiss = { renamingCollection = null },
            onSave = { name ->
                onRenameCollection(col.id, name)
                if (selectedCollection?.id == col.id) {
                    onSelectCollection(col.copy(name = name))
                }
                renamingCollection = null
            }
        )
    }
}

@Composable
private fun CollectionCollageCard(
    title: String,
    count: Int,
    imageUrls: List<String>,
    onClick: () -> Unit,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?
) {
    var menuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
        ) {
            if (imageUrls.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Bookmark,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(38.dp)
                    )
                }
            } else if (imageUrls.size == 1) {
                AsyncImage(
                    model = resolveDrawableOrUrl(imageUrls[0]),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Instagram-style 2x2 collage
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.weight(1f)) {
                        CollageCell(imageUrls.getOrNull(0), Modifier.weight(1f).fillMaxHeight())
                        Spacer(modifier = Modifier.width(2.dp))
                        CollageCell(imageUrls.getOrNull(1), Modifier.weight(1f).fillMaxHeight())
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(modifier = Modifier.weight(1f)) {
                        CollageCell(imageUrls.getOrNull(2), Modifier.weight(1f).fillMaxHeight())
                        Spacer(modifier = Modifier.width(2.dp))
                        CollageCell(imageUrls.getOrNull(3), Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$count item${if (count == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (onRename != null && onDelete != null) {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "List options",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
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
            }
        }
    }
}

@Composable
private fun CollageCell(raw: String?, modifier: Modifier) {
    val resolved = resolveDrawableOrUrl(raw)
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        if (resolved != null) {
            AsyncImage(
                model = resolved,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun CollectionNameDialog(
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
                label = { Text("List name") },
                placeholder = { Text("e.g. Watch Later, Tutorials") },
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
