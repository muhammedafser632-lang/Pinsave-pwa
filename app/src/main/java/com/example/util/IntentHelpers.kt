package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.network.UrlValidator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object IntentHelpers {

  fun extractSharedTextFromIntent(intent: Intent?): String? {
    if (intent == null) return null
    val action = intent.action ?: return null
    if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return null

    val parts = mutableListOf<String>()

    intent.getStringExtra(Intent.EXTRA_TEXT)?.let { if (it.isNotBlank()) parts.add(it) }
    intent.getStringExtra(Intent.EXTRA_SUBJECT)?.let { if (it.isNotBlank()) parts.add(it) }

    if (action == Intent.ACTION_SEND_MULTIPLE) {
      intent.getStringArrayListExtra(Intent.EXTRA_TEXT)?.forEach { item ->
        if (!item.isNullOrBlank()) parts.add(item)
      }
    }

    intent.clipData?.let { clipData ->
      for (i in 0 until clipData.itemCount) {
        val text = clipData.getItemAt(i).text?.toString()
        if (!text.isNullOrBlank()) parts.add(text)
      }
    }

    return if (parts.isEmpty()) null else parts.distinct().joinToString("\n")
  }

  fun readClipboardText(context: Context): String? {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return null
    val clip = manager.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()?.trim()?.takeIf { it.isNotBlank() }
  }

  fun copyToClipboard(context: Context, label: String, text: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    manager.setPrimaryClip(ClipData.newPlainText(label, text))
  }

  fun openExternalHttpsUrl(context: Context, url: String): Boolean {
    if (!UrlValidator.isSafeExternalHttpsUrl(url)) return false
    return runCatching {
      val intent =
          Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
      context.startActivity(intent)
    }.isSuccess
  }

  fun openMediaFile(context: Context, contentUri: String, mimeType: String): Boolean {
    val uri = runCatching { Uri.parse(contentUri) }.getOrNull() ?: return false
    if (uri.scheme != "content") return false
    return runCatching {
      val intent =
          Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
      context.startActivity(intent)
    }.isSuccess
  }

  fun shareMediaFile(
      context: Context,
      contentUri: String,
      mimeType: String,
      chooserTitle: String,
  ): Boolean {
    val uri = runCatching { Uri.parse(contentUri) }.getOrNull() ?: return false
    if (uri.scheme != "content") return false
    return runCatching {
      val shareIntent =
          Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
      val chooser =
          Intent.createChooser(shareIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
      context.startActivity(chooser)
    }.isSuccess
  }

  fun formatFileSize(bytes: Long): String {
    return when {
      bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
      bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
      bytes > 0L -> "$bytes B"
      else -> "0 B"
    }
  }

  fun formatTimestamp(millis: Long): String {
    val formatter = SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault())
    return formatter.format(Date(millis))
  }
}
