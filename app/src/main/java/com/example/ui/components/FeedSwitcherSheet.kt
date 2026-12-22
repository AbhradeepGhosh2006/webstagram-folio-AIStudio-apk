package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DynamicFeed
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.FeedIconOptions
import com.example.core.feedIconFor
import com.example.core.topicColor
import com.example.data.model.CustomFeedItem
import com.example.data.model.CustomFeedWithCount
import com.example.data.model.TopicItem
import com.example.data.model.WebSiteItem

/**
 * Reddit-style isolated Custom Feed Switcher revealed when long-pressing the News Feed tab
 * (or tapping the active feed header dropdown).
 * Includes expandable site & tag membership lists so users can see & manage which websites
 * and article tags belong to each custom feed and to the Main Feed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedSwitcherSheet(
    activeFeedId: Long?,
    totalSitesCount: Int,
    customFeeds: List<CustomFeedWithCount>,
    allSites: List<WebSiteItem> = emptyList(),
    allTopics: List<TopicItem> = emptyList(),
    articleCountsBySite: Map<Long, Int> = emptyMap(),
    onSelectFeed: (Long?) -> Unit,
    onCreateFeed: (name: String, description: String, iconKey: String, switchToIt: Boolean) -> Unit,
    onUpdateFeed: (feedId: Long, name: String, description: String, iconKey: String) -> Unit,
    onDeleteFeed: (feedId: Long, name: String) -> Unit,
    onToggleSiteInFeed: (siteId: Long, feedId: Long, feedName: String, included: Boolean) -> Unit = { _, _, _, _ -> },
    onToggleTopicInFeed: (topicId: Long, topicName: String, feedId: Long, feedName: String, included: Boolean) -> Unit = { _, _, _, _, _ -> },
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingFeed by remember { mutableStateOf<CustomFeedItem?>(null) }
    var expandedFeedKey by remember { mutableStateOf<String?>(null) } // "main" or feedId string

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("feed_switcher_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Switch News Feed",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Custom feeds stay strictly isolated from each other.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    IconButton(
                        onClick = { showCreateDialog = true },
                        modifier = Modifier.testTag("create_custom_feed_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Create custom feed",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Main Feed (All Sites)
            FeedOptionRow(
                title = "Main Feed (All Sites)",
                subtitle = "Every website you have added across your library",
                count = totalSitesCount,
                icon = Icons.Rounded.DynamicFeed,
                isSelected = activeFeedId == null,
                isExpanded = expandedFeedKey == "main",
                onToggleExpand = if (allSites.isNotEmpty()) {
                    { expandedFeedKey = if (expandedFeedKey == "main") null else "main" }
                } else null,
                assignedSites = allSites,
                availableSitesToAdd = emptyList(),
                articleCountsBySite = articleCountsBySite,
                onRemoveSite = null,
                onAddSite = null,
                onClick = {
                    onSelectFeed(null)
                    onDismiss()
                },
                onEdit = null,
                onDelete = null,
                modifier = Modifier.testTag("feed_option_main")
            )

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CUSTOM FEEDS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.testTag("new_custom_feed_text_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New Feed")
                }
            }

            if (customFeeds.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "No custom feeds yet",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Create feeds like \"VFX Websites\" or \"Cooking\" to keep specific sites completely separated.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(customFeeds, key = { it.feed.id }) { item ->
                        val key = item.feed.id.toString()
                        val assigned = allSites.filter { it.feedIds.contains(item.feed.id) }
                        val others = allSites.filter { !it.feedIds.contains(item.feed.id) }
                        val assignedTopics = allTopics.filter { item.topicIds.contains(it.id) }
                        val otherTopics = allTopics.filter { !item.topicIds.contains(it.id) }
                        val feedSubtitle = buildString {
                            if (item.feed.description.isNotBlank()) {
                                append(item.feed.description)
                            } else {
                                append("${item.siteCount} site${if (item.siteCount == 1) "" else "s"}")
                                if (item.topicCount > 0) {
                                    append(" • ${item.topicCount} tag${if (item.topicCount == 1) "" else "s"}")
                                }
                            }
                        }
                        FeedOptionRow(
                            title = item.feed.name,
                            subtitle = feedSubtitle,
                            count = item.siteCount + item.topicCount,
                            icon = feedIconFor(item.feed.iconKey),
                            isSelected = activeFeedId == item.feed.id,
                            isExpanded = expandedFeedKey == key,
                            onToggleExpand = if (allSites.isNotEmpty() || allTopics.isNotEmpty()) {
                                { expandedFeedKey = if (expandedFeedKey == key) null else key }
                            } else null,
                            assignedSites = assigned,
                            availableSitesToAdd = others,
                            assignedTopics = assignedTopics,
                            availableTopicsToAdd = otherTopics,
                            articleCountsBySite = articleCountsBySite,
                            onRemoveSite = { site ->
                                onToggleSiteInFeed(site.id, item.feed.id, item.feed.name, false)
                            },
                            onAddSite = { site ->
                                onToggleSiteInFeed(site.id, item.feed.id, item.feed.name, true)
                            },
                            onRemoveTopic = { topic ->
                                onToggleTopicInFeed(topic.id, topic.name, item.feed.id, item.feed.name, false)
                            },
                            onAddTopic = { topic ->
                                onToggleTopicInFeed(topic.id, topic.name, item.feed.id, item.feed.name, true)
                            },
                            onClick = {
                                onSelectFeed(item.feed.id)
                                onDismiss()
                            },
                            onEdit = { editingFeed = item.feed },
                            onDelete = { onDeleteFeed(item.feed.id, item.feed.name) },
                            modifier = Modifier.testTag("feed_option_${item.feed.id}")
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateEditFeedDialog(
            initialFeed = null,
            onDismiss = { showCreateDialog = false },
            onSave = { name, desc, iconKey ->
                onCreateFeed(name, desc, iconKey, true)
                showCreateDialog = false
                onDismiss()
            }
        )
    }

    editingFeed?.let { feed ->
        CreateEditFeedDialog(
            initialFeed = feed,
            onDismiss = { editingFeed = null },
            onSave = { name, desc, iconKey ->
                onUpdateFeed(feed.id, name, desc, iconKey)
                editingFeed = null
            }
        )
    }
}

@Composable
private fun FeedOptionRow(
    title: String,
    subtitle: String,
    count: Int,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isSelected: Boolean,
    isExpanded: Boolean,
    onToggleExpand: (() -> Unit)?,
    assignedSites: List<WebSiteItem>,
    availableSitesToAdd: List<WebSiteItem>,
    assignedTopics: List<TopicItem> = emptyList(),
    availableTopicsToAdd: List<TopicItem> = emptyList(),
    articleCountsBySite: Map<Long, Int>,
    onRemoveSite: ((WebSiteItem) -> Unit)?,
    onAddSite: ((WebSiteItem) -> Unit)?,
    onRemoveTopic: ((TopicItem) -> Unit)? = null,
    onAddTopic: ((TopicItem) -> Unit)? = null,
    onClick: () -> Unit,
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClick)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isSelected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = if (onToggleExpand != null) {
                        Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onToggleExpand)
                    } else Modifier
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "$count",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (onToggleExpand != null) {
                            Icon(
                                imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (isExpanded) "Hide websites" else "Show websites in feed",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                if (onEdit != null) {
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit feed",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete feed",
                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (isSelected && onEdit == null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected feed",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            if (isExpanded) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (assignedSites.isEmpty()) "No websites added yet"
                        else "Websites in this feed (${assignedSites.size})",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    assignedSites.forEach { site ->
                        val artCount = articleCountsBySite[site.id] ?: 0
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SourceAvatar(
                                domain = site.domain,
                                faviconUrl = site.faviconUrl,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = site.domain,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$artCount article${if (artCount == 1) "" else "s"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (onRemoveSite != null) {
                                IconButton(
                                    onClick = { onRemoveSite(site) },
                                    modifier = Modifier.testTag("remove_site_${site.id}_from_feed")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Remove ${site.domain} from feed",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (onAddSite != null && availableSitesToAdd.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Add website to $title",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(availableSitesToAdd, key = { "add_${it.id}" }) { site ->
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .clickable { onAddSite(site) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = site.domain,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (onAddTopic != null || assignedTopics.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (assignedTopics.isEmpty()) "No article tags added yet"
                            else "Tags in this feed (${assignedTopics.size})",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (assignedTopics.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(assignedTopics, key = { "ftag_${it.id}" }) { topic ->
                                    val accent = topicColor(topic.colorSeed)
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = accent.copy(alpha = 0.16f),
                                        modifier = if (onRemoveTopic != null) {
                                            Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(50))
                                                .clickable { onRemoveTopic(topic) }
                                        } else Modifier
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = "#${topic.name}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = accent
                                            )
                                            if (onRemoveTopic != null) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Remove ${topic.name} tag from feed",
                                                    tint = accent,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (onAddTopic != null && availableTopicsToAdd.isNotEmpty()) {
                            Text(
                                text = "Add tag to $title",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(availableTopicsToAdd, key = { "add_tag_${it.id}" }) { topic ->
                                    val accent = topicColor(topic.colorSeed)
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(50))
                                            .clickable { onAddTopic(topic) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = null,
                                                tint = accent,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = "#${topic.name}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CreateEditFeedDialog(
    initialFeed: CustomFeedItem?,
    onDismiss: () -> Unit,
    onSave: (name: String, description: String, iconKey: String) -> Unit
) {
    var name by remember { mutableStateOf(initialFeed?.name.orEmpty()) }
    var description by remember { mutableStateOf(initialFeed?.description.orEmpty()) }
    var selectedIcon by remember { mutableStateOf(initialFeed?.iconKey ?: "layers") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialFeed == null) "New Custom Feed" else "Edit Custom Feed",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Feed name") },
                    placeholder = { Text("e.g. VFX Websites") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_feed_name_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    placeholder = { Text("What sites belong here?") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Icon",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(FeedIconOptions, key = { it.first }) { (key, icon) ->
                        val active = selectedIcon == key
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .clickable { selectedIcon = key },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = key,
                                tint = if (active) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim(), description.trim(), selectedIcon) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("save_custom_feed_button")
            ) {
                Text(if (initialFeed == null) "Create" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
