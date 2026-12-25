package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.MainScaffold
import com.example.ui.theme.PinSaveTheme
import com.example.ui.viewmodel.PinSaveViewModel
import com.example.util.IntentHelpers

class MainActivity : ComponentActivity() {

  private val viewModel: PinSaveViewModel by viewModels {
    val app = application as PinSaveApp
    PinSaveViewModel.Factory(
        mediaResolver = app.mediaResolver,
        mediaDownloader = app.mediaDownloader,
        historyRepository = app.historyRepository,
        themePreferences = app.themePreferences,
    )
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    // Only ingest the launch ACTION_SEND intent on fresh creation so rotation won't overwrite edits
    if (savedInstanceState == null) {
      handleShareIntent(intent)
    }

    setContent {
      val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
      PinSaveTheme(themeMode = themeMode) {
        MainScaffold(viewModel = viewModel)
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleShareIntent(intent)
  }

  private fun handleShareIntent(intent: Intent?) {
    val sharedText = IntentHelpers.extractSharedTextFromIntent(intent)
    if (!sharedText.isNullOrBlank()) {
      viewModel.onSharedTextReceived(sharedText)
    }
  }
}
