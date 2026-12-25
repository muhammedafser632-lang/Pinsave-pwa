package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.model.ThemeMode
import com.example.ui.components.PinSaveLogoBadge

@Composable
fun SettingsScreen(
    themeMode: ThemeMode,
    historyCount: Int,
    onThemeModeChanged: (ThemeMode) -> Unit,
    onClearAllHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
  var showClearDialog by remember { mutableStateOf(false) }

  if (showClearDialog) {
    AlertDialog(
        onDismissRequest = { showClearDialog = false },
        title = { Text("Clear download history?") },
        text = {
          Text(
              "All $historyCount history entries will be cleared from PinSave. Your actual saved image and video files inside Downloads/PinSave will not be deleted."
          )
        },
        confirmButton = {
          TextButton(
              onClick = {
                onClearAllHistory()
                showClearDialog = false
              },
              modifier = Modifier.testTag("confirm_clear_history_button"),
          ) {
            Text("Clear History", color = MaterialTheme.colorScheme.error)
          }
        },
        dismissButton = {
          TextButton(onClick = { showClearDialog = false }) { Text("Cancel") }
        },
    )
  }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      item {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
              text = "Settings",
              style = MaterialTheme.typography.headlineMedium,
              color = MaterialTheme.colorScheme.onBackground,
          )
          Text(
              text = "Appearance, storage, and privacy controls",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      // Theme selector card
      item {
        SettingsCard {
          Text(
              text = "Appearance",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
              text = "Choose light, dark, or match your Android system theme.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          val modes = ThemeMode.entries
          SingleChoiceSegmentedButtonRow(
              modifier = Modifier.fillMaxWidth().testTag("theme_selector_row")
          ) {
            modes.forEachIndexed { index, mode ->
              SegmentedButton(
                  selected = themeMode == mode,
                  onClick = { onThemeModeChanged(mode) },
                  shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                  modifier = Modifier.testTag("theme_option_${mode.name.lowercase()}"),
              ) {
                Text(mode.label)
              }
            }
          }
        }
      }

      // Storage folder card
      item {
        SettingsCard {
          SettingsHeaderRow(
              icon = Icons.Outlined.Folder,
              title = "Download Folder",
          )
          Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
              modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
                text = "Internal Storage / ${stringResource(R.string.download_folder_path)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            )
          }
          Text(
              text =
                  "Uses Android MediaStore scoped storage on Android 10+ (no broad storage permission required). Files remain accessible in your Gallery and Files app.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      // Clear history card
      item {
        SettingsCard {
          SettingsHeaderRow(
              icon = Icons.Outlined.DeleteSweep,
              title = "Manage History",
          )
          Text(
              text =
                  if (historyCount == 0) "Your local download history is empty."
                  else "$historyCount saved entries stored locally on this device.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedButton(
              onClick = { showClearDialog = true },
              enabled = historyCount > 0,
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("clear_history_button"),
              shape = RoundedCornerShape(12.dp),
          ) {
            Text(
                text = "Clear Download History",
                color =
                    if (historyCount > 0) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      // Privacy & Security card
      item {
        SettingsCard {
          SettingsHeaderRow(
              icon = Icons.Outlined.Security,
              title = "Privacy & Security",
          )
          Text(
              text = stringResource(R.string.privacy_summary),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
              text =
                  "Safeguards active: HTTPS-only validation, allowlisted Pinterest & public media domains, private/local IP blocking, manual redirect verification, and strict image/video MIME checks.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      // Authorized access disclosure card
      item {
        SettingsCard {
          SettingsHeaderRow(
              icon = Icons.Outlined.Policy,
              title = "Authorized Media Access",
          )
          Text(
              text = stringResource(R.string.authorized_access_notice),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      // About PinSave card
      item {
        SettingsCard {
          SettingsHeaderRow(
              icon = Icons.Outlined.Info,
              title = "About PinSave",
          )
          Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            PinSaveLogoBadge(size = 42.dp)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                  text = "PinSave – Media Downloader",
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                  text = "Version ${BuildConfig.VERSION_NAME} · Free · No Ads · No Cloud Required",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      item { Spacer(Modifier.height(12.dp)) }
    }
  }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
  Card(
      modifier = Modifier.fillMaxWidth(),
      shape = MaterialTheme.shapes.large,
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      content()
    }
  }
}

@Composable
private fun SettingsHeaderRow(icon: ImageVector, title: String) {
  Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(20.dp),
    )
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
  }
}
