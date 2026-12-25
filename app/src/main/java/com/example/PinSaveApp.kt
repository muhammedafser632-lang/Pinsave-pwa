package com.example

import android.app.Application
import com.example.data.local.DownloadHistoryRepository
import com.example.data.local.PinSaveDatabase
import com.example.data.local.ThemePreferencesRepository
import com.example.data.network.MediaFileDownloader
import com.example.data.network.MediaResolutionService
import com.example.data.network.MediaStoreDownloader
import com.example.data.network.PinterestMediaResolver
import com.example.data.network.SafeHttpClientFactory

class PinSaveApp : Application() {

  val httpClient by lazy { SafeHttpClientFactory.create() }
  val database by lazy { PinSaveDatabase.getInstance(this) }
  val historyRepository by lazy { DownloadHistoryRepository(database.downloadHistoryDao()) }
  val themePreferences by lazy { ThemePreferencesRepository(this) }
  val mediaResolver: MediaResolutionService by lazy { PinterestMediaResolver(httpClient) }
  val mediaDownloader: MediaFileDownloader by lazy { MediaStoreDownloader(this, httpClient) }
}
