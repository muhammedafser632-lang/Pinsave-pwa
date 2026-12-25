package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.example.data.model.DownloadState
import com.example.data.model.MediaType
import com.example.data.model.ResolutionResult
import com.example.data.model.ResolvedMedia
import com.example.ui.theme.Navy900
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessGreenContainer
import com.example.ui.theme.VideoAccent
import com.example.ui.theme.VideoAccentContainer
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberContainer
import com.example.util.IntentHelpers

/**
 * Crisp geometric PinSave emblem matching the adaptive launcher icon (pin + downward arrow).
 */
@Composable
fun PinSaveLogoBadge(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    containerColor: Color = Navy900,
    symbolColor: Color = Color.White,
) {
  Surface(
      modifier = modifier.size(size),
      shape = RoundedCornerShape(size * 0.28f),
      color = containerColor,
      shadowElevation = 2.dp,
  ) {
    Canvas(modifier = Modifier.fillMaxSize().padding(size * 0.22f)) {
      val w = this.size.width
      val h = this.size.height
      val cx = w / 2f

      // Pin head circle
      drawCircle(
          color = symbolColor,
          radius = w * 0.28f,
          center = Offset(cx, h * 0.34f),
          style = Stroke(width = w * 0.14f),
      )

      // Downward stem + chevron arrow
      val arrowPath =
          Path().apply {
            moveTo(cx, h * 0.56f)
            lineTo(cx, h * 0.90f)
            moveTo(cx - w * 0.24f, h * 0.70f)
            lineTo(cx, h * 0.92f)
            lineTo(cx + w * 0.24f, h * 0.70f)
          }
      drawPath(
          path = arrowPath,
          color = symbolColor,
          style = Stroke(width = w * 0.14f, cap = StrokeCap.Round, join = StrokeJoin.Round),
      )
    }
  }
}

@Composable
fun CategoryPill(
    mediaType: MediaType,
    isActive: Boolean = false,
    count: Int? = null,
    modifier: Modifier = Modifier,
) {
  val icon = if (mediaType == MediaType.VIDEO) Icons.Rounded.Videocam else Icons.Rounded.Image
  val bg =
      when {
        isActive && mediaType == MediaType.VIDEO -> VideoAccentContainer
        isActive -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
      }
  val fg =
      when {
        isActive && mediaType == MediaType.VIDEO -> VideoAccent
        isActive -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
      }

  Surface(
      modifier = modifier,
      shape = RoundedCornerShape(50),
      color = bg,
      border =
          if (isActive) BorderStroke(1.dp, fg.copy(alpha = 0.25f)) else null,
  ) {
    Row(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
          imageVector = icon,
          contentDescription = mediaType.label,
          tint = fg,
          modifier = Modifier.size(16.dp),
      )
      Text(
          text = if (count != null) "${mediaType.label} · $count" else mediaType.label,
          style = MaterialTheme.typography.labelMedium,
          color = fg,
          fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
      )
    }
  }
}

@Composable
fun MediaPreviewCard(
    media: ResolvedMedia,
    downloadState: DownloadState,
    onDownloadClick: () -> Unit,
    onOpenFile: (String, String) -> Unit,
    onShareFile: (String, String) -> Unit,
    onOpenSource: () -> Unit,
    modifier: Modifier = Modifier,
) {
  Card(
      modifier = modifier.fillMaxWidth().testTag("media_preview_card"),
      shape = MaterialTheme.shapes.large,
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      // Visual preview header
      Box(
          modifier =
              Modifier.fillMaxWidth()
                  .aspectRatio(16f / 10f)
                  .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                  .background(MaterialTheme.colorScheme.surfaceVariant),
          contentAlignment = Alignment.Center,
      ) {
        if (!media.previewUrl.isNullOrBlank()) {
          SubcomposeAsyncImage(
              model = media.previewUrl,
              contentDescription = "Preview of ${media.title}",
              modifier = Modifier.fillMaxSize(),
              contentScale = ContentScale.Crop,
              loading = {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                  Icon(
                      imageVector =
                          if (media.mediaType == MediaType.VIDEO) Icons.Rounded.Videocam
                          else Icons.Rounded.Image,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                      modifier = Modifier.size(40.dp),
                  )
                }
              },
              error = {
                MediaPlaceholderArtwork(media.mediaType)
              },
          )
        } else {
          MediaPlaceholderArtwork(media.mediaType)
        }

        // Video play overlay badge
        if (media.mediaType == MediaType.VIDEO) {
          Surface(
              shape = CircleShape,
              color = Color.Black.copy(alpha = 0.62f),
              modifier = Modifier.size(52.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                  imageVector = Icons.Rounded.PlayArrow,
                  contentDescription = "Video media",
                  tint = Color.White,
                  modifier = Modifier.size(30.dp),
              )
            }
          }
        }

        // Top-left media type badge
        Surface(
            modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
        ) {
          Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            Icon(
                imageVector =
                    if (media.mediaType == MediaType.VIDEO) Icons.Rounded.Videocam
                    else Icons.Rounded.Image,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = media.mediaType.label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimary,
            )
          }
        }

        // Top-right quality badge
        Surface(
            modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
            shape = RoundedCornerShape(50),
            color = Color.Black.copy(alpha = 0.65f),
        ) {
          Text(
              text = media.qualityLabel,
              style = MaterialTheme.typography.labelSmall,
              color = Color.White,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              maxLines = 1,
          )
        }
      }

      Column(
          modifier = Modifier.fillMaxWidth().padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
              text = media.title,
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
          )
          Text(
              text = media.fileName,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
          )
        }

        if (!media.note.isNullOrBlank()) {
          Row(
              modifier =
                  Modifier.fillMaxWidth()
                      .clip(RoundedCornerShape(10.dp))
                      .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                      .padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = media.note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        // Download status / progress
        when (downloadState) {
          is DownloadState.Downloading -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                    text = "Saving to Downloads/PinSave…",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                val sizeLabel =
                    if (downloadState.totalBytes != null && downloadState.totalBytes > 0) {
                      "${IntentHelpers.formatFileSize(downloadState.downloadedBytes)} / ${IntentHelpers.formatFileSize(downloadState.totalBytes)}"
                    } else {
                      IntentHelpers.formatFileSize(downloadState.downloadedBytes)
                    }
                Text(
                    text = sizeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              if (downloadState.progress >= 0f) {
                LinearProgressIndicator(
                    progress = { downloadState.progress },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                )
              } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                )
              }
            }
          }

          is DownloadState.Success -> {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("download_success_banner"),
                shape = RoundedCornerShape(14.dp),
                color = SuccessGreenContainer,
            ) {
              Column(
                  modifier = Modifier.padding(14.dp),
                  verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                      imageVector = Icons.Rounded.CheckCircle,
                      contentDescription = "Saved",
                      tint = SuccessGreen,
                      modifier = Modifier.size(20.dp),
                  )
                  Column {
                    Text(
                        text = "Saved to Downloads/PinSave",
                        style = MaterialTheme.typography.titleSmall,
                        color = SuccessGreen,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text =
                            "${downloadState.fileName} · ${IntentHelpers.formatFileSize(downloadState.fileSizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = SuccessGreen.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  Button(
                      onClick = { onOpenFile(downloadState.contentUri, media.mimeType) },
                      modifier = Modifier.weight(1f),
                      colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                  ) {
                    Text("Open")
                  }
                  OutlinedButton(
                      onClick = { onShareFile(downloadState.contentUri, media.mimeType) },
                      modifier = Modifier.weight(1f),
                      border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.5f)),
                  ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        tint = SuccessGreen,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Share", color = SuccessGreen)
                  }
                }
              }
            }
          }

          is DownloadState.Duplicate -> {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("duplicate_banner"),
                shape = RoundedCornerShape(14.dp),
                color = WarningAmberContainer,
            ) {
              Column(
                  modifier = Modifier.padding(14.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                    text = "Already downloaded",
                    style = MaterialTheme.typography.titleSmall,
                    color = WarningAmber,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Duplicate prevented: ${downloadState.fileName} is already in your History.",
                    style = MaterialTheme.typography.bodySmall,
                    color = WarningAmber.copy(alpha = 0.9f),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  OutlinedButton(
                      onClick = { onOpenFile(downloadState.contentUri, media.mimeType) },
                      border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.5f)),
                  ) {
                    Text("Open File", color = WarningAmber)
                  }
                  OutlinedButton(
                      onClick = { onShareFile(downloadState.contentUri, media.mimeType) },
                      border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.5f)),
                  ) {
                    Text("Share", color = WarningAmber)
                  }
                }
              }
            }
          }

          is DownloadState.Failure -> {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("download_error_banner"),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
            ) {
              Row(
                  modifier = Modifier.padding(14.dp),
                  verticalAlignment = Alignment.Top,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = "Download error",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(
                      text = downloadState.title,
                      style = MaterialTheme.typography.titleSmall,
                      color = MaterialTheme.colorScheme.onErrorContainer,
                  )
                  Text(
                      text = downloadState.message,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onErrorContainer,
                  )
                }
              }
            }
          }

          DownloadState.Idle -> Unit
        }

        // Action Buttons
        if (downloadState !is DownloadState.Success && downloadState !is DownloadState.Duplicate) {
          Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Button(
                onClick = onDownloadClick,
                enabled = downloadState !is DownloadState.Downloading,
                modifier =
                    Modifier.weight(1f).height(50.dp).testTag("preview_download_button"),
                shape = RoundedCornerShape(14.dp),
            ) {
              Icon(
                  imageVector = Icons.Rounded.Download,
                  contentDescription = null,
                  modifier = Modifier.size(20.dp),
              )
              Spacer(Modifier.width(8.dp))
              Text(
                  text =
                      if (downloadState is DownloadState.Downloading) "Downloading…"
                      else "Save ${media.mediaType.label}",
                  style = MaterialTheme.typography.labelLarge,
              )
            }
            OutlinedButton(
                onClick = onOpenSource,
                modifier = Modifier.height(50.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
              Icon(
                  imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                  contentDescription = "Open source link",
                  modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun MediaPlaceholderArtwork(mediaType: MediaType) {
  Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Icon(
        imageVector =
            if (mediaType == MediaType.VIDEO) Icons.Rounded.Videocam else Icons.Rounded.Image,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.size(44.dp),
    )
    Text(
        text = if (mediaType == MediaType.VIDEO) "Video preview ready" else "Image preview ready",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
fun ResolutionIssueCard(
    result: ResolutionResult,
    onOpenPinterest: (String) -> Unit,
    onCopyLink: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val title: String
  val message: String
  val url: String
  val canOpen: Boolean
  val needsProvider: Boolean

  when (result) {
    is ResolutionResult.Unavailable -> {
      title = result.reasonTitle
      message = result.reasonMessage
      url = result.canonicalUrl.ifBlank { result.originalUrl }
      canOpen = result.canOpenInPinterest
      needsProvider = result.requiresAuthorizedProvider
    }
    is ResolutionResult.Error -> {
      title = result.title
      message = result.message
      url = result.originalUrl
      canOpen = result.canOpenInPinterest
      needsProvider = false
    }
    is ResolutionResult.Success -> return
  }

  Card(
      modifier = modifier.fillMaxWidth().testTag("resolution_issue_card"),
      shape = MaterialTheme.shapes.large,
      colors =
          CardDefaults.cardColors(
              containerColor =
                  if (needsProvider) WarningAmberContainer.copy(alpha = 0.65f)
                  else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f)
          ),
      border =
          BorderStroke(
              1.dp,
              if (needsProvider) WarningAmber.copy(alpha = 0.35f)
              else MaterialTheme.colorScheme.error.copy(alpha = 0.35f),
          ),
  ) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
          verticalAlignment = Alignment.Top,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
            imageVector =
                if (needsProvider) Icons.Outlined.Lock else Icons.Outlined.ErrorOutline,
            contentDescription = title,
            tint = if (needsProvider) WarningAmber else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(22.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
              text = title,
              style = MaterialTheme.typography.titleMedium,
              color = if (needsProvider) WarningAmber else MaterialTheme.colorScheme.onErrorContainer,
          )
          Text(
              text = message,
              style = MaterialTheme.typography.bodyMedium,
              color =
                  if (needsProvider) MaterialTheme.colorScheme.onSurface
                  else MaterialTheme.colorScheme.onErrorContainer,
          )
        }
      }

      Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (canOpen && url.isNotBlank()) {
          Button(
              onClick = { onOpenPinterest(url) },
              modifier = Modifier.weight(1f).testTag("open_pinterest_button"),
              shape = RoundedCornerShape(12.dp),
          ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text("Open Pinterest", maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
        if (url.isNotBlank()) {
          OutlinedButton(
              onClick = { onCopyLink(url) },
              modifier = Modifier.testTag("copy_link_button"),
              shape = RoundedCornerShape(12.dp),
          ) {
            Icon(
                imageVector = Icons.Outlined.ContentCopy,
                contentDescription = "Copy link",
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text("Copy")
          }
        }
        OutlinedButton(
            onClick = onRetry,
            shape = RoundedCornerShape(12.dp),
        ) {
          Icon(
              imageVector = Icons.Outlined.Refresh,
              contentDescription = "Retry",
              modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  }
}
