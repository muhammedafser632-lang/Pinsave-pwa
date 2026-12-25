package com.example.data.model

enum class MediaType(val label: String) {
  IMAGE("Image"),
  VIDEO("Video"),
  UNKNOWN("Media"),
}

enum class ThemeMode(val label: String) {
  SYSTEM("System"),
  LIGHT("Light"),
  DARK("Dark"),
}

enum class DownloadStatus(val label: String) {
  IN_PROGRESS("Downloading"),
  COMPLETED("Saved"),
  FAILED("Failed"),
  DUPLICATE("Already Saved"),
}

data class ResolvedMedia(
    val sourceUrl: String,
    val canonicalUrl: String,
    val mediaUrl: String,
    val previewUrl: String?,
    val title: String,
    val fileName: String,
    val mediaType: MediaType,
    val mimeType: String,
    val qualityLabel: String,
    val contentLengthBytes: Long? = null,
    val isDirectMedia: Boolean = false,
    val note: String? = null,
)

sealed class ResolutionResult {
  data class Success(val media: ResolvedMedia) : ResolutionResult()

  data class Unavailable(
      val originalUrl: String,
      val canonicalUrl: String,
      val reasonTitle: String,
      val reasonMessage: String,
      val requiresAuthorizedProvider: Boolean = false,
      val canOpenInPinterest: Boolean = true,
  ) : ResolutionResult()

  data class Error(
      val originalUrl: String,
      val title: String,
      val message: String,
      val canOpenInPinterest: Boolean = false,
  ) : ResolutionResult()
}

sealed class DownloadState {
  data object Idle : DownloadState()

  data class Downloading(
      val fileName: String,
      val progress: Float,
      val downloadedBytes: Long,
      val totalBytes: Long?,
  ) : DownloadState()

  data class Success(
      val fileName: String,
      val contentUri: String,
      val mediaType: MediaType,
      val fileSizeBytes: Long,
      val sourceUrl: String,
  ) : DownloadState()

  data class Duplicate(
      val fileName: String,
      val contentUri: String,
      val mediaType: MediaType,
  ) : DownloadState()

  data class Failure(
      val title: String,
      val message: String,
  ) : DownloadState()
}

data class SharePayload(
    val rawText: String,
    val extractedUrls: List<String>,
    val receivedAtMillis: Long = System.currentTimeMillis(),
)
