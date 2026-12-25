package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.example.data.local.DownloadRecord
import com.example.data.model.MediaType
import com.example.ui.theme.VideoAccent
import com.example.ui.theme.VideoAccentContainer
import com.example.ui.viewmodel.HistoryFilter
import com.example.ui.viewmodel.HistoryUiState
import com.example.util.IntentHelpers

@Composable
fun HistoryScreen(
    state: HistoryUiState,
    onFilterSelected: (HistoryFilter) -> Unit,
    onOpenFile: (DownloadRecord) -> Unit,
    onShareFile: (DownloadRecord) -> Unit,
    onDeleteItem: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
  var pendingDelete by remember { mutableStateOf<DownloadRecord?>(null) }

  pendingDelete?.let { record ->
    AlertDialog(
        onDismissRequest = { pendingDelete = null },
        title = { Text("Remove from history?") },
        text = {
          Text(
              "\"${record.fileName}\" will be removed from PinSave history. The downloaded file in Downloads/PinSave stays on your device."
          )
        },
        confirmButton = {
          TextButton(
              onClick = {
                onDeleteItem(record.id)
                pendingDelete = null
              },
              modifier = Modifier.testTag("confirm_delete_history_button"),
          ) {
            Text("Remove", color = MaterialTheme.colorScheme.error)
          }
        },
        dismissButton = {
          TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
        },
    )
  }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
              text = "Download History",
              style = MaterialTheme.typography.headlineMedium,
              color = MaterialTheme.colorScheme.onBackground,
          )
          Text(
              text = "Files saved locally in Downloads/PinSave",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      item {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(
              selected = state.filter == HistoryFilter.ALL,
              onClick = { onFilterSelected(HistoryFilter.ALL) },
              label = { Text("All (${state.totalCount})") },
              modifier = Modifier.testTag("filter_all_chip"),
          )
          FilterChip(
              selected = state.filter == HistoryFilter.IMAGES,
              onClick = { onFilterSelected(HistoryFilter.IMAGES) },
              label = { Text("Images (${state.imageCount})") },
              leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Image,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
              },
              modifier = Modifier.testTag("filter_images_chip"),
          )
          FilterChip(
              selected = state.filter == HistoryFilter.VIDEOS,
              onClick = { onFilterSelected(HistoryFilter.VIDEOS) },
              label = { Text("Videos (${state.videoCount})") },
              leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Videocam,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
              },
              modifier = Modifier.testTag("filter_videos_chip"),
          )
        }
      }

      if (state.records.isEmpty()) {
        item {
          EmptyHistoryCard(filter = state.filter)
        }
      } else {
        items(state.records, key = { it.id }) { record ->
          HistoryItemCard(
              record = record,
              onOpen = { onOpenFile(record) },
              onShare = { onShareFile(record) },
              onDelete = { pendingDelete = record },
          )
        }
      }

      item { Spacer(Modifier.height(12.dp)) }
    }
  }
}

@Composable
private fun HistoryItemCard(
    record: DownloadRecord,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
  val isVideo = record.mediaType == MediaType.VIDEO.name

  Card(
      modifier = Modifier.fillMaxWidth().testTag("history_item_${record.id}"),
      shape = MaterialTheme.shapes.large,
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
      Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
      ) {
        // Thumbnail box
        Box(
            modifier =
                Modifier.size(68.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
          if (!isVideo) {
            SubcomposeAsyncImage(
                model = record.contentUri,
                contentDescription = record.fileName,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                error = {
                  Icon(
                      imageVector = Icons.Rounded.Image,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(26.dp),
                  )
                },
            )
          } else {
            Icon(
                imageVector = Icons.Rounded.Videocam,
                contentDescription = "Video file",
                tint = VideoAccent,
                modifier = Modifier.size(28.dp),
            )
          }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color =
                    if (isVideo) VideoAccentContainer
                    else MaterialTheme.colorScheme.primaryContainer,
            ) {
              Text(
                  text = if (isVideo) "VIDEO" else "IMAGE",
                  style = MaterialTheme.typography.labelSmall,
                  color =
                      if (isVideo) VideoAccent
                      else MaterialTheme.colorScheme.onPrimaryContainer,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
            Text(
                text = IntentHelpers.formatFileSize(record.fileSizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          Text(
              text = record.fileName,
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
          )

          Text(
              text = IntentHelpers.formatTimestamp(record.downloadedAtMillis),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
          )
        }
      }

      Spacer(Modifier.height(10.dp))

      Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
          verticalAlignment = Alignment.CenterVertically,
      ) {
        TextButton(
            onClick = onOpen,
            modifier = Modifier.testTag("history_open_${record.id}"),
        ) {
          Icon(
              imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
          )
          Spacer(Modifier.width(4.dp))
          Text("Open")
        }
        IconButton(
            onClick = onShare,
            modifier = Modifier.testTag("history_share_${record.id}"),
        ) {
          Icon(
              imageVector = Icons.Outlined.Share,
              contentDescription = "Share ${record.fileName}",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(
            onClick = onDelete,
            modifier = Modifier.testTag("history_delete_${record.id}"),
        ) {
          Icon(
              imageVector = Icons.Outlined.Delete,
              contentDescription = "Delete history entry ${record.fileName}",
              tint = MaterialTheme.colorScheme.error,
          )
        }
      }
    }
  }
}

@Composable
private fun EmptyHistoryCard(filter: HistoryFilter) {
  Card(
      modifier = Modifier.fillMaxWidth().testTag("empty_history_card"),
      shape = MaterialTheme.shapes.large,
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
  ) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Surface(
          shape = RoundedCornerShape(18.dp),
          color = MaterialTheme.colorScheme.surfaceVariant,
          modifier = Modifier.size(56.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
              imageVector = Icons.Outlined.History,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(28.dp),
          )
        }
      }
      Text(
          text =
              when (filter) {
                HistoryFilter.ALL -> "No downloads yet"
                HistoryFilter.IMAGES -> "No saved images yet"
                HistoryFilter.VIDEOS -> "No saved videos yet"
              },
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
          text = "Share a Pinterest link to PinSave or paste a public media URL on Home to save it here.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
