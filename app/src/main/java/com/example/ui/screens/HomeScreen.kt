package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.DownloadState
import com.example.data.model.MediaType
import com.example.data.model.ResolutionResult
import com.example.ui.components.CategoryPill
import com.example.ui.components.MediaPreviewCard
import com.example.ui.components.PinSaveLogoBadge
import com.example.ui.components.ResolutionIssueCard
import com.example.ui.theme.Navy800
import com.example.ui.theme.Navy900
import com.example.ui.theme.Navy950
import com.example.ui.viewmodel.HistoryUiState
import com.example.ui.viewmodel.HomeUiState
import com.example.util.IntentHelpers

@Composable
fun HomeScreen(
    state: HomeUiState,
    historyStats: HistoryUiState,
    onUrlChange: (String) -> Unit,
    onPasteClick: () -> Unit,
    onClearClick: () -> Unit,
    onPreviewClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onSelectSharedUrl: (String) -> Unit,
    onRemoveSharedUrl: (String) -> Unit,
    onOpenFile: (String, String) -> Unit,
    onShareFile: (String, String) -> Unit,
    onOpenPinterest: (String) -> Unit,
    onCopyLink: (String) -> Unit,
    onNavigateToHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val keyboardController = LocalSoftwareKeyboardController.current
  val context = LocalContext.current

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
      // Editorial Brand Header Card
      item {
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .clip(MaterialTheme.shapes.extraLarge)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Navy950, Navy900, Navy800),
                        )
                    )
                    .padding(horizontal = 20.dp, vertical = 22.dp),
        ) {
          Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              PinSaveLogoBadge(
                  size = 48.dp,
                  containerColor = Color.White.copy(alpha = 0.14f),
                  symbolColor = Color.White,
              )
              Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                )
                Text(
                    text = stringResource(R.string.app_tagline),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f),
                )
              }
            }

            Surface(
                shape = RoundedCornerShape(50),
                color = Color.White.copy(alpha = 0.12f),
            ) {
              Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(5.dp),
              ) {
                Icon(
                    imageVector = Icons.Outlined.Security,
                    contentDescription = "Local private app",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = "Local",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
              }
            }
          }
        }
      }

      // Automatically detected shared link banner
      item {
        AnimatedVisibility(visible = state.detectedFromShare) {
          Surface(
              modifier = Modifier.fillMaxWidth().testTag("shared_link_banner"),
              shape = RoundedCornerShape(14.dp),
              color = MaterialTheme.colorScheme.primaryContainer,
              border =
                  BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
          ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                  imageVector = Icons.Outlined.Share,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onPrimaryContainer,
                  modifier = Modifier.size(18.dp),
              )
              Text(
                  text = stringResource(R.string.shared_link_detected),
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
            }
          }
        }
      }

      // Multi-link queue when user shares multiple URLs
      if (state.sharedQueue.size > 1) {
        item {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Shared links (${state.sharedQueue.size})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              items(state.sharedQueue, key = { it }) { queuedUrl ->
                val shortLabel =
                    queuedUrl
                        .removePrefix("https://")
                        .removePrefix("http://")
                        .removePrefix("www.")
                        .take(26)
                InputChip(
                    selected = queuedUrl == state.urlInput,
                    onClick = { onSelectSharedUrl(queuedUrl) },
                    label = {
                      Text(
                          text = shortLabel,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                          style = MaterialTheme.typography.labelSmall,
                      )
                    },
                    trailingIcon = {
                      IconButton(
                          onClick = { onRemoveSharedUrl(queuedUrl) },
                      ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Remove shared link",
                            modifier = Modifier.size(16.dp),
                        )
                      }
                    },
                )
              }
            }
          }
        }
      }

      // Main URL Input & Actions Card
      item {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
          Column(
              modifier = Modifier.fillMaxWidth().padding(18.dp),
              verticalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                  text = "Pinterest Link",
                  style = MaterialTheme.typography.titleMedium,
                  color = MaterialTheme.colorScheme.onSurface,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CategoryPill(
                    mediaType = MediaType.IMAGE,
                    isActive = state.detectedCategory == MediaType.IMAGE,
                )
                CategoryPill(
                    mediaType = MediaType.VIDEO,
                    isActive = state.detectedCategory == MediaType.VIDEO,
                )
              }
            }

            OutlinedTextField(
                value = state.urlInput,
                onValueChange = onUrlChange,
                modifier = Modifier.fillMaxWidth().testTag("url_input_field"),
                placeholder = {
                  Text(
                      text = stringResource(R.string.hint_paste_url),
                      style = MaterialTheme.typography.bodyMedium,
                  )
                },
                leadingIcon = {
                  Icon(
                      imageVector = Icons.Outlined.Link,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                },
                trailingIcon = {
                  if (state.urlInput.isNotEmpty()) {
                    IconButton(
                        onClick = onClearClick,
                        modifier = Modifier.testTag("clear_url_button"),
                    ) {
                      Icon(
                          imageVector = Icons.Outlined.Close,
                          contentDescription = stringResource(R.string.action_clear),
                      )
                    }
                  }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors =
                    OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    ),
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go,
                    ),
                keyboardActions =
                    KeyboardActions(
                        onGo = {
                          keyboardController?.hide()
                          onPreviewClick()
                        }
                    ),
            )

            // Secondary Paste + Clear row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              OutlinedButton(
                  onClick = onPasteClick,
                  modifier = Modifier.weight(1f).height(48.dp).testTag("paste_url_button"),
                  shape = RoundedCornerShape(12.dp),
              ) {
                Icon(
                    imageVector = Icons.Outlined.ContentPaste,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_paste))
              }
              OutlinedButton(
                  onClick = onClearClick,
                  enabled = state.urlInput.isNotEmpty() || state.resolutionResult != null,
                  modifier = Modifier.height(48.dp).testTag("clear_action_button"),
                  shape = RoundedCornerShape(12.dp),
              ) {
                Text(stringResource(R.string.action_clear))
              }
              OutlinedButton(
                  onClick = {
                    keyboardController?.hide()
                    onPreviewClick()
                  },
                  enabled = state.urlInput.isNotBlank() && !state.isResolving,
                  modifier = Modifier.height(48.dp).testTag("preview_fetch_button"),
                  shape = RoundedCornerShape(12.dp),
              ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = stringResource(R.string.action_preview),
                    modifier = Modifier.size(18.dp),
                )
              }
            }

            // Prominent Primary Download Button
            Button(
                onClick = {
                  keyboardController?.hide()
                  onDownloadClick()
                },
                enabled =
                    !state.isResolving &&
                        state.downloadState !is DownloadState.Downloading,
                modifier = Modifier.fillMaxWidth().height(54.dp).testTag("primary_download_button"),
                shape = RoundedCornerShape(14.dp),
            ) {
              if (state.isResolving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.5.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Resolving Link…",
                    style = MaterialTheme.typography.labelLarge,
                )
              } else {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text =
                        if (state.resolutionResult is ResolutionResult.Success) {
                          "Download ${(state.resolutionResult).media.mediaType.label}"
                        } else {
                          stringResource(R.string.action_download)
                        },
                    style = MaterialTheme.typography.labelLarge,
                )
              }
            }

            if (!state.statusMessage.isNullOrBlank()) {
              Text(
                  text = state.statusMessage,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      // Media Preview or Resolution Issue
      when (val result = state.resolutionResult) {
        is ResolutionResult.Success -> {
          item {
            MediaPreviewCard(
                media = result.media,
                downloadState = state.downloadState,
                onDownloadClick = onDownloadClick,
                onOpenFile = onOpenFile,
                onShareFile = onShareFile,
                onOpenSource = { onOpenPinterest(result.media.canonicalUrl) },
            )
          }
        }

        is ResolutionResult.Unavailable,
        is ResolutionResult.Error -> {
          item {
            ResolutionIssueCard(
                result = result,
                onOpenPinterest = onOpenPinterest,
                onCopyLink = onCopyLink,
                onRetry = onPreviewClick,
            )
          }
        }

        null -> Unit
      }

      // Recent summary strip if user has history
      if (historyStats.totalCount > 0) {
        item {
          Card(
              modifier =
                  Modifier.fillMaxWidth()
                      .clip(MaterialTheme.shapes.large)
                      .clickable(onClick = onNavigateToHistory),
              shape = MaterialTheme.shapes.large,
              colors =
                  CardDefaults.cardColors(
                      containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                  ),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
          ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Saved locally",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text =
                        "${historyStats.imageCount} images · ${historyStats.videoCount} videos in Downloads/PinSave",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              TextButton(onClick = onNavigateToHistory) {
                Text("View")
              }
            }
          }
        }
      }

      // Concise Share Instructions Card
      item {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors =
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
          Column(
              modifier = Modifier.fillMaxWidth().padding(18.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
                text = "Save directly from Pinterest",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            InstructionStep(number = "1", text = "Open any public Pin and tap Share.")
            InstructionStep(number = "2", text = "Choose PinSave from the Android Share menu.")
            InstructionStep(
                number = "3",
                text = "Preview the verified media details and tap Download to save to Downloads/PinSave.",
            )
          }
        }
      }

      item { Spacer(Modifier.height(12.dp)) }
    }
  }
}

@Composable
private fun InstructionStep(number: String, text: String) {
  Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(28.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Text(
            text = number,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            fontWeight = FontWeight.Bold,
        )
      }
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}
