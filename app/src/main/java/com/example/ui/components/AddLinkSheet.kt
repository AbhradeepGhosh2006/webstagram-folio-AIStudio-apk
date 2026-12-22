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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.resolveDrawableOrUrl
import com.example.data.model.CustomFeedWithCount
import com.example.data.model.LinkDraft
import com.example.data.model.SavedCollectionWithPreview
import com.example.viewmodel.AddLinkUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddLinkSheet(
    uiState: AddLinkUiState,
    initialUrl: String?,
    customFeeds: List<CustomFeedWithCount>,
    collections: List<SavedCollectionWithPreview>,
    existingTopicNames: List<String>,
    onAnalyzeUrl: (String) -> Unit,
    onStartManual: (String) -> Unit,
    onRetryAi: () -> Unit,
    onUpdateDraft: ((LinkDraft) -> LinkDraft) -> Unit,
    onSaveDraft: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    var urlInput by remember { mutableStateOf(initialUrl.orEmpty()) }
    var customTagInput by remember { mutableStateOf("") }

    LaunchedEffect(initialUrl) {
        if (!initialUrl.isNullOrBlank()) {
            urlInput = initialUrl
            onAnalyzeUrl(initialUrl)
        }
    }

    LaunchedEffect(uiState) {
        if (uiState is AddLinkUiState.Saved) {
            onReset()
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            onReset()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("add_link_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                text = "Add Website Link",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Folio extracts the preview, detects videos, and auto-generates flat topics.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(16.dp))

            when (uiState) {
                is AddLinkUiState.Idle, is AddLinkUiState.Saved -> {
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("Paste any website or video URL") },
                        placeholder = { Text("https://fxguide.com/...") },
                        leadingIcon = { Icon(Icons.Rounded.Link, null) },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    clipboard.getText()?.text?.let { urlInput = it }
                                }
                            ) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste from clipboard")
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_link_url_input")
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = { onAnalyzeUrl(urlInput) },
                        enabled = urlInput.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("analyze_link_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text("Fetch & Auto-Tag")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(
                        onClick = { onStartManual(urlInput.ifBlank { "https://" }) },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text("Or add details manually")
                    }
                }

                is AddLinkUiState.FetchingMetadata -> {
                    LoadingStageCard(
                        title = "Reading website...",
                        subtitle = "Fetching title, excerpt, preview image, and embedded videos."
                    )
                }

                is AddLinkUiState.AnalyzingTopics -> {
                    PreviewMiniCard(draft = uiState.draft)
                    Spacer(modifier = Modifier.height(12.dp))
                    LoadingStageCard(
                        title = "Categorizing with AI...",
                        subtitle = "Checking what this website is mostly about to assign flat topic tags."
                    )
                }

                is AddLinkUiState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = uiState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onStartManual(uiState.rawUrl) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Add Manually")
                        }
                        Button(
                            onClick = { onAnalyzeUrl(uiState.rawUrl) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Try Again")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(
                        onClick = onReset,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text("Change URL")
                    }
                }

                is AddLinkUiState.Ready -> {
                    val draft = uiState.draft
                    PreviewMiniCard(draft = draft)

                    if (!uiState.aiWarning.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = uiState.aiWarning,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = onRetryAi) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Retry AI categorization",
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedTextField(
                        value = draft.title,
                        onValueChange = { updated -> onUpdateDraft { it.copy(title = updated) } },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = draft.excerpt,
                        onValueChange = { updated -> onUpdateDraft { it.copy(excerpt = updated) } },
                        label = { Text("Feed preview excerpt") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (draft.isAiGenerated) "Auto-Generated Topics" else "Topics",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))

                    // Combined selectable topic chips (selected + AI suggested + existing user topics)
                    val allCandidateTags = remember(draft.selectedTopics, draft.suggestedTopics, existingTopicNames) {
                        (draft.selectedTopics + draft.suggestedTopics + existingTopicNames.take(12))
                            .filter { it.isNotBlank() }
                            .distinctBy { it.lowercase() }
                    }

                    if (allCandidateTags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            allCandidateTags.forEach { tag ->
                                val selected = draft.selectedTopics.any { it.equals(tag, ignoreCase = true) }
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        onUpdateDraft { current ->
                                            val updated = if (selected) {
                                                current.selectedTopics.filterNot { it.equals(tag, ignoreCase = true) }
                                            } else {
                                                current.selectedTopics + tag
                                            }
                                            current.copy(selectedTopics = updated)
                                        }
                                    },
                                    label = { Text(tag) },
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
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = customTagInput,
                            onValueChange = { customTagInput = it },
                            label = { Text("Add custom topic") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val trimmed = customTagInput.trim()
                                if (trimmed.isNotBlank()) {
                                    onUpdateDraft { current ->
                                        val already = current.selectedTopics.any { it.equals(trimmed, true) }
                                        if (already) current else current.copy(selectedTopics = current.selectedTopics + trimmed)
                                    }
                                    customTagInput = ""
                                }
                            },
                            enabled = customTagInput.isNotBlank(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Add topic")
                        }
                    }

                    if (customFeeds.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Layers,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Add to Custom Feeds (isolated)",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            customFeeds.forEach { item ->
                                val selected = draft.selectedFeedIds.contains(item.feed.id)
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        onUpdateDraft { current ->
                                            val updated = if (selected) current.selectedFeedIds - item.feed.id
                                            else current.selectedFeedIds + item.feed.id
                                            current.copy(selectedFeedIds = updated)
                                        }
                                    },
                                    label = { Text(item.feed.name) }
                                )
                            }
                        }
                    }

                    if (collections.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bookmark,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Save to Lists",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            collections.forEach { item ->
                                val selected = draft.selectedCollectionIds.contains(item.collection.id)
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        onUpdateDraft { current ->
                                            val updated = if (selected) current.selectedCollectionIds - item.collection.id
                                            else current.selectedCollectionIds + item.collection.id
                                            current.copy(selectedCollectionIds = updated)
                                        }
                                    },
                                    label = { Text(item.collection.name) }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onReset,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(50.dp)
                                .weight(0.38f)
                        ) {
                            Text("Back")
                        }
                        Button(
                            onClick = onSaveDraft,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(50.dp)
                                .weight(0.62f)
                                .testTag("save_draft_to_folio_button")
                        ) {
                            Text("Save to Folio")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewMiniCard(draft: LinkDraft) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val resolvedCover = resolveDrawableOrUrl(draft.coverImageUrl)
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (resolvedCover != null) {
                    AsyncImage(
                        model = resolvedCover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = if (draft.videoUrl != null) Icons.Rounded.Videocam else Icons.Rounded.Link,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = draft.domain,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = draft.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (draft.videoUrl != null) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Native in-app video detected",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun LoadingStageCard(title: String, subtitle: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 3.dp,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
