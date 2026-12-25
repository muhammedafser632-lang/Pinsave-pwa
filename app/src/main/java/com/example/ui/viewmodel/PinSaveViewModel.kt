package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.DownloadHistoryRepository
import com.example.data.local.DownloadRecord
import com.example.data.local.ThemePreferencesRepository
import com.example.data.model.DownloadState
import com.example.data.model.MediaType
import com.example.data.model.ResolutionResult
import com.example.data.model.ResolvedMedia
import com.example.data.model.ThemeMode
import com.example.data.network.FileDownloadResult
import com.example.data.network.MediaFileDownloader
import com.example.data.network.MediaResolutionService
import com.example.data.network.UrlValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class HistoryFilter(val label: String) {
  ALL("All"),
  IMAGES("Images"),
  VIDEOS("Videos"),
}

data class HomeUiState(
    val urlInput: String = "",
    val sharedQueue: List<String> = emptyList(),
    val detectedFromShare: Boolean = false,
    val isResolving: Boolean = false,
    val resolutionResult: ResolutionResult? = null,
    val downloadState: DownloadState = DownloadState.Idle,
    val detectedCategory: MediaType? = null,
    val statusMessage: String? = null,
)

data class HistoryUiState(
    val filter: HistoryFilter = HistoryFilter.ALL,
    val records: List<DownloadRecord> = emptyList(),
    val totalCount: Int = 0,
    val imageCount: Int = 0,
    val videoCount: Int = 0,
)

class PinSaveViewModel(
    private val mediaResolver: MediaResolutionService,
    private val mediaDownloader: MediaFileDownloader,
    private val historyRepository: DownloadHistoryRepository,
    private val themePreferences: ThemePreferencesRepository,
) : ViewModel() {

  private val _homeState = MutableStateFlow(HomeUiState())
  val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

  private val _historyFilter = MutableStateFlow(HistoryFilter.ALL)

  private val _navigateToHomeEvent = MutableStateFlow(0)
  val navigateToHomeEvent: StateFlow<Int> = _navigateToHomeEvent.asStateFlow()

  val themeMode: StateFlow<ThemeMode> =
      themePreferences.themeMode.stateIn(
          scope = viewModelScope,
          started = SharingStarted.WhileSubscribed(5000),
          initialValue = ThemeMode.SYSTEM,
      )

  val historyState: StateFlow<HistoryUiState> =
      combine(historyRepository.allDownloads, _historyFilter) { all, filter ->
            val filtered =
                when (filter) {
                  HistoryFilter.ALL -> all
                  HistoryFilter.IMAGES -> all.filter { it.mediaType == MediaType.IMAGE.name }
                  HistoryFilter.VIDEOS -> all.filter { it.mediaType == MediaType.VIDEO.name }
                }
            HistoryUiState(
                filter = filter,
                records = filtered,
                totalCount = all.size,
                imageCount = all.count { it.mediaType == MediaType.IMAGE.name },
                videoCount = all.count { it.mediaType == MediaType.VIDEO.name },
            )
          }
          .stateIn(
              scope = viewModelScope,
              started = SharingStarted.WhileSubscribed(5000),
              initialValue = HistoryUiState(),
          )

  /**
   * Handles incoming Android ACTION_SEND / ACTION_SEND_MULTIPLE text safely.
   * Preserves multiple links in a queue without dropping any URL during startup.
   */
  fun onSharedTextReceived(rawText: String?) {
    val urls = UrlValidator.extractUrls(rawText)
    if (urls.isEmpty()) {
      if (!rawText.isNullOrBlank()) {
        _homeState.update {
          it.copy(
              detectedFromShare = true,
              statusMessage = "Shared text did not contain a valid HTTP/HTTPS link.",
          )
        }
        _navigateToHomeEvent.update { it + 1 }
      }
      return
    }

    val primary = urls.first()
    val mergedQueue = (urls + _homeState.value.sharedQueue).distinct().take(12)
    _homeState.update {
      it.copy(
          urlInput = primary,
          sharedQueue = mergedQueue,
          detectedFromShare = true,
          resolutionResult = null,
          downloadState = DownloadState.Idle,
          detectedCategory = inferQuickCategory(primary),
          statusMessage =
              if (urls.size > 1) "${urls.size} links received from Share menu" else null,
      )
    }
    _navigateToHomeEvent.update { it + 1 }
    resolveCurrentUrl(autoTriggered = true)
  }

  fun onSelectSharedUrl(url: String) {
    _homeState.update {
      it.copy(
          urlInput = url,
          detectedFromShare = true,
          resolutionResult = null,
          downloadState = DownloadState.Idle,
          detectedCategory = inferQuickCategory(url),
          statusMessage = null,
      )
    }
    resolveCurrentUrl(autoTriggered = true)
  }

  fun onRemoveSharedUrl(url: String) {
    _homeState.update { current ->
      val updatedQueue = current.sharedQueue.filterNot { it == url }
      current.copy(
          sharedQueue = updatedQueue,
          detectedFromShare = if (updatedQueue.isEmpty()) false else current.detectedFromShare,
      )
    }
  }

  fun onUrlInputChanged(value: String) {
    _homeState.update {
      it.copy(
          urlInput = value,
          detectedFromShare = false,
          resolutionResult = if (value.trim() == it.urlInput.trim()) it.resolutionResult else null,
          downloadState = DownloadState.Idle,
          detectedCategory = inferQuickCategory(value),
          statusMessage = null,
      )
    }
  }

  fun onPasteUrl(clipboardText: String?) {
    val urls = UrlValidator.extractUrls(clipboardText)
    val chosen = urls.firstOrNull() ?: clipboardText?.trim().orEmpty()
    if (chosen.isBlank()) {
      _homeState.update { it.copy(statusMessage = "Clipboard is empty.") }
      return
    }
    _homeState.update {
      it.copy(
          urlInput = chosen,
          sharedQueue = if (urls.size > 1) urls else it.sharedQueue,
          detectedFromShare = false,
          resolutionResult = null,
          downloadState = DownloadState.Idle,
          detectedCategory = inferQuickCategory(chosen),
          statusMessage = null,
      )
    }
    resolveCurrentUrl(autoTriggered = true)
  }

  fun onClearUrl() {
    _homeState.update {
      it.copy(
          urlInput = "",
          detectedFromShare = false,
          resolutionResult = null,
          downloadState = DownloadState.Idle,
          detectedCategory = null,
          statusMessage = null,
      )
    }
  }

  fun onDownloadOrResolveClicked() {
    val current = _homeState.value
    val resolved = (current.resolutionResult as? ResolutionResult.Success)?.media
    if (resolved != null && resolved.sourceUrl == current.urlInput.trim()) {
      startDownload(resolved)
    } else {
      resolveAndOptionallyDownload(downloadImmediately = true)
    }
  }

  fun resolveCurrentUrl(autoTriggered: Boolean = false) {
    resolveAndOptionallyDownload(downloadImmediately = false, autoTriggered = autoTriggered)
  }

  private fun resolveAndOptionallyDownload(
      downloadImmediately: Boolean,
      autoTriggered: Boolean = false,
  ) {
    val url = _homeState.value.urlInput.trim()
    if (url.isBlank()) {
      _homeState.update {
        it.copy(
            resolutionResult =
                ResolutionResult.Error(
                    originalUrl = "",
                    title = "URL Required",
                    message = "Paste a Pinterest link or share directly from the Pinterest app.",
                ),
            statusMessage = null,
        )
      }
      return
    }

    if (_homeState.value.isResolving) return

    viewModelScope.launch {
      _homeState.update {
        it.copy(
            isResolving = true,
            downloadState = DownloadState.Idle,
            statusMessage = if (autoTriggered) "Checking shared link…" else null,
        )
      }
      val result = mediaResolver.resolve(url)
      val detectedType =
          when (result) {
            is ResolutionResult.Success -> result.media.mediaType
            else -> inferQuickCategory(url)
          }

      _homeState.update {
        it.copy(
            isResolving = false,
            resolutionResult = result,
            detectedCategory = detectedType,
            statusMessage = null,
        )
      }

      if (downloadImmediately && result is ResolutionResult.Success) {
        startDownload(result.media)
      }
    }
  }

  fun startDownload(media: ResolvedMedia) {
    if (_homeState.value.downloadState is DownloadState.Downloading) return

    viewModelScope.launch {
      // Prevent duplicate downloads
      val existing = historyRepository.findDuplicate(media.mediaUrl, media.sourceUrl)
      if (existing != null) {
        _homeState.update {
          it.copy(
              downloadState =
                  DownloadState.Duplicate(
                      fileName = existing.fileName,
                      contentUri = existing.contentUri,
                      mediaType =
                          if (existing.mediaType == MediaType.VIDEO.name) MediaType.VIDEO
                          else MediaType.IMAGE,
                  )
          )
        }
        return@launch
      }

      _homeState.update {
        it.copy(
            downloadState =
                DownloadState.Downloading(
                    fileName = media.fileName,
                    progress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = media.contentLengthBytes,
                )
        )
      }

      val result =
          mediaDownloader.download(media) { downloaded, total ->
            val progress =
                if (total != null && total > 0L) {
                  (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                } else {
                  -1f
                }
            _homeState.update {
              it.copy(
                  downloadState =
                      DownloadState.Downloading(
                          fileName = media.fileName,
                          progress = progress,
                          downloadedBytes = downloaded,
                          totalBytes = total,
                      )
              )
            }
          }

      when (result) {
        is FileDownloadResult.Success -> {
          val saved = result.saved
          historyRepository.recordDownload(
              DownloadRecord(
                  sourceUrl = media.sourceUrl,
                  mediaUrl = media.mediaUrl,
                  fileName = saved.fileName,
                  title = media.title,
                  mediaType = media.mediaType.name,
                  mimeType = saved.mimeType,
                  qualityLabel = media.qualityLabel,
                  fileSizeBytes = saved.fileSizeBytes,
                  contentUri = saved.contentUri,
              )
          )
          _homeState.update {
            it.copy(
                downloadState =
                    DownloadState.Success(
                        fileName = saved.fileName,
                        contentUri = saved.contentUri,
                        mediaType = media.mediaType,
                        fileSizeBytes = saved.fileSizeBytes,
                        sourceUrl = media.sourceUrl,
                    )
            )
          }
        }

        is FileDownloadResult.Failure -> {
          _homeState.update {
            it.copy(
                downloadState =
                    DownloadState.Failure(
                        title = result.title,
                        message = result.message,
                    )
            )
          }
        }
      }
    }
  }

  fun onHistoryFilterSelected(filter: HistoryFilter) {
    _historyFilter.value = filter
  }

  fun onDeleteHistoryItem(id: Long) {
    viewModelScope.launch { historyRepository.deleteById(id) }
  }

  fun onClearAllHistory() {
    viewModelScope.launch { historyRepository.clearAll() }
  }

  fun onThemeModeChanged(mode: ThemeMode) {
    viewModelScope.launch { themePreferences.setThemeMode(mode) }
  }

  fun clearStatusMessage() {
    _homeState.update { it.copy(statusMessage = null) }
  }

  private fun inferQuickCategory(url: String): MediaType? {
    val lower = url.lowercase()
    return when {
      lower.contains(".mp4") ||
          lower.contains(".webm") ||
          lower.contains(".mov") ||
          lower.contains("v.pinimg.com") ||
          lower.contains("v1.pinimg.com") -> MediaType.VIDEO
      lower.contains(".jpg") ||
          lower.contains(".jpeg") ||
          lower.contains(".png") ||
          lower.contains(".webp") ||
          lower.contains(".gif") ||
          lower.contains("i.pinimg.com") -> MediaType.IMAGE
      else -> null
    }
  }

  class Factory(
      private val mediaResolver: MediaResolutionService,
      private val mediaDownloader: MediaFileDownloader,
      private val historyRepository: DownloadHistoryRepository,
      private val themePreferences: ThemePreferencesRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return PinSaveViewModel(
          mediaResolver = mediaResolver,
          mediaDownloader = mediaDownloader,
          historyRepository = historyRepository,
          themePreferences = themePreferences,
      ) as T
    }
  }
}
