package com.example.ui.components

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.feedIconFor
import com.example.core.resolveDrawableOrUrl
import com.example.data.model.CustomFeedWithCount
import com.example.data.model.SavedCollectionWithPreview
import com.example.data.model.TopicItem
import com.example.data.model.WebSiteItem

/**
 * Instagram-style "Save to List / Collection" bottom sheet with inline list creation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveToListSheet(
    title: String,
    collectionIds: Set<Long>,
    collections: List<SavedCollectionWithPreview>,
    onToggleCollection: (collectionId: Long, listName: String, included: Boolean) -> Unit,
    onCreateAndSaveCollection: (name: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var newListName by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("save_to_list_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "Save to List",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newListName,
                    onValueChange = { newListName = it },
                    label = { Text("New list name") },
                    placeholder = { Text("e.g. VFX Inspiration") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("new_collection_name_input")
                )
                Button(
                    onClick = {
                        val trimmed = newListName.trim()
                        if (trimmed.isNotBlank()) {
                            onCreateAndSaveCollection(trimmed)
                            newListName = ""
                        }
                    },
                    enabled = newListName.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("create_collection_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Create and save")
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(10.dp))

            if (collections.isEmpty()) {
                Text(
                    text = "Create your first list above to bookmark articles and videos Instagram-style.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    collections.forEach { item ->
                        val isSavedHere = collectionIds.contains(item.collection.id)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSavedHere) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                if (isSavedHere) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onToggleCollection(item.collection.id, item.collection.name, !isSavedHere)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val thumb = resolveDrawableOrUrl(item.previewImageUrls.firstOrNull())
                                    if (thumb != null) {
                                        AsyncImage(
                                            model = thumb,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Bookmark,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.collection.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "${item.siteCount} saved",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = if (isSavedHere) Icons.Rounded.CheckCircle
                                    else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = if (isSavedHere) "Saved" else "Not saved",
                                    tint = if (isSavedHere) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Manage which strictly isolated Custom Feeds contain a specific website.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageFeedsForSiteSheet(
    site: WebSiteItem,
    customFeeds: List<CustomFeedWithCount>,
    onToggleFeed: (feedId: Long, feedName: String, included: Boolean) -> Unit,
    onCreateFeedAndAssign: (name: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var newFeedName by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("manage_feeds_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(text = "Assign Custom Feeds", style = MaterialTheme.typography.headlineSmall)
            Text(
                text = "This link only shows inside the custom feeds you check below.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newFeedName,
                    onValueChange = { newFeedName = it },
                    label = { Text("Create custom feed") },
                    placeholder = { Text("e.g. Cinematography") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        val trimmed = newFeedName.trim()
                        if (trimmed.isNotBlank()) {
                            onCreateFeedAndAssign(trimmed)
                            newFeedName = ""
                        }
                    },
                    enabled = newFeedName.isNotBlank(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Create feed")
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            if (customFeeds.isEmpty()) {
                Text(
                    text = "No custom feeds created yet. Add one above to group websites separately.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 10.dp)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    customFeeds.forEach { item ->
                        val included = site.feedIds.contains(item.feed.id)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (included) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                if (included) MaterialTheme.colorScheme.secondary
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onToggleFeed(item.feed.id, item.feed.name, !included) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = feedIconFor(item.feed.iconKey),
                                    contentDescription = null,
                                    tint = if (included) MaterialTheme.colorScheme.secondary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.feed.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "${item.siteCount} site(s)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = if (included) Icons.Rounded.CheckCircle
                                    else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = if (included) "Included" else "Not included",
                                    tint = if (included) MaterialTheme.colorScheme.secondary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Edit flat multi-topic tags for an individual article (or website) anytime.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditTopicsSheet(
    itemKey: Any,
    title: String,
    subtitle: String,
    initialTopics: List<TopicItem>,
    allTopics: List<TopicItem>,
    onSaveTopics: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedNames by remember(itemKey) { mutableStateOf(initialTopics.map { it.name }) }
    var newTag by remember { mutableStateOf("") }

    val candidates = remember(selectedNames, allTopics) {
        (selectedNames + allTopics.map { it.name }).distinctBy { it.lowercase() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("edit_topics_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.headlineSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2
            )
            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newTag,
                    onValueChange = { newTag = it },
                    label = { Text("Add custom tag") },
                    placeholder = { Text("e.g. Cricket, Lighting, AI") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        val trimmed = newTag.trim()
                        if (trimmed.isNotBlank() && selectedNames.none { it.equals(trimmed, true) }) {
                            selectedNames = selectedNames + trimmed
                            newTag = ""
                        }
                    },
                    enabled = newTag.isNotBlank(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add tag")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                candidates.forEach { name ->
                    val selected = selectedNames.any { it.equals(name, ignoreCase = true) }
                    FilterChip(
                        selected = selected,
                        onClick = {
                            selectedNames = if (selected) {
                                selectedNames.filterNot { it.equals(name, ignoreCase = true) }
                            } else {
                                selectedNames + name
                            }
                        },
                        label = { Text(name) },
                        trailingIcon = if (selected) {
                            { Icon(Icons.Rounded.Close, null, Modifier.size(14.dp)) }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = {
                    onSaveTopics(selectedNames)
                    onDismiss()
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_topics_button")
            ) {
                Text("Save Tags")
            }
        }
    }
}

/**
 * Assign a tag/topic to one or more strictly isolated Custom Feeds.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageFeedsForTopicSheet(
    topic: TopicItem,
    customFeeds: List<CustomFeedWithCount>,
    onToggleFeed: (feedId: Long, feedName: String, included: Boolean) -> Unit,
    onCreateFeedAndAssign: (name: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var newFeedName by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("manage_feeds_for_topic_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(text = "Add \"${topic.name}\" to Feeds", style = MaterialTheme.typography.headlineSmall)
            Text(
                text = "Articles tagged with \"${topic.name}\" will automatically appear inside the checked custom feeds.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newFeedName,
                    onValueChange = { newFeedName = it },
                    label = { Text("Create custom feed") },
                    placeholder = { Text("e.g. ${topic.name}") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        val trimmed = newFeedName.trim()
                        if (trimmed.isNotBlank()) {
                            onCreateFeedAndAssign(trimmed)
                            newFeedName = ""
                        }
                    },
                    enabled = newFeedName.isNotBlank(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Create feed with tag")
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            if (customFeeds.isEmpty()) {
                Text(
                    text = "No custom feeds created yet. Create one above to follow this tag.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 10.dp)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    customFeeds.forEach { item ->
                        val included = item.topicIds.contains(topic.id)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (included) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                if (included) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onToggleFeed(item.feed.id, item.feed.name, !included) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = feedIconFor(item.feed.iconKey),
                                    contentDescription = null,
                                    tint = if (included) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.feed.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "${item.siteCount} site(s) • ${item.topicCount} tag(s)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = if (included) Icons.Rounded.CheckCircle
                                    else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = if (included) "Included" else "Not included",
                                    tint = if (included) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
