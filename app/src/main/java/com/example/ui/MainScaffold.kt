package com.example.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.ui.navigation.Routes
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.viewmodel.PinSaveViewModel
import com.example.util.IntentHelpers
import kotlinx.coroutines.launch

private data class NavDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val Destinations =
    listOf(
        NavDestination(
            route = Routes.ROUTE_HOME,
            label = "Home",
            selectedIcon = Icons.Rounded.Home,
            unselectedIcon = Icons.Outlined.Home,
            testTag = "nav_home_item",
        ),
        NavDestination(
            route = Routes.ROUTE_HISTORY,
            label = "History",
            selectedIcon = Icons.Rounded.History,
            unselectedIcon = Icons.Outlined.History,
            testTag = "nav_history_item",
        ),
        NavDestination(
            route = Routes.ROUTE_SETTINGS,
            label = "Settings",
            selectedIcon = Icons.Rounded.Settings,
            unselectedIcon = Icons.Outlined.Settings,
            testTag = "nav_settings_item",
        ),
    )

@Composable
fun MainScaffold(viewModel: PinSaveViewModel) {
  val navController = rememberNavController()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = navBackStackEntry?.destination?.route ?: Routes.ROUTE_HOME
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val context = LocalContext.current

  val homeState by viewModel.homeState.collectAsStateWithLifecycle()
  val historyState by viewModel.historyState.collectAsStateWithLifecycle()
  val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
  val navigateToHomeEvent by viewModel.navigateToHomeEvent.collectAsStateWithLifecycle()

  // Bring user directly to Home when a new Android Share link arrives while app is already open
  LaunchedEffect(navigateToHomeEvent) {
    if (navigateToHomeEvent > 0 && currentRoute != Routes.ROUTE_HOME) {
      navController.navigate(Routes.ROUTE_HOME) {
        popUpTo(Routes.ROUTE_HOME) { inclusive = false }
        launchSingleTop = true
      }
    }
  }

  fun showMessage(msg: String) {
    scope.launch { snackbarHostState.showSnackbar(msg) }
  }

  fun navigateTo(route: String) {
    navController.navigate(route) {
      popUpTo(Routes.ROUTE_HOME) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 600.dp

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
          if (!useRail) {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                windowInsets = WindowInsets.navigationBars,
            ) {
              Destinations.forEach { dest ->
                val selected = currentRoute == dest.route
                NavigationBarItem(
                    selected = selected,
                    onClick = { navigateTo(dest.route) },
                    icon = {
                      Icon(
                          imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                          contentDescription = dest.label,
                      )
                    },
                    label = { Text(dest.label) },
                    modifier = Modifier.testTag(dest.testTag),
                )
              }
            }
          }
        },
    ) { innerPadding ->
      Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        if (useRail) {
          NavigationRail(
              containerColor = MaterialTheme.colorScheme.surface,
          ) {
            Destinations.forEach { dest ->
              val selected = currentRoute == dest.route
              NavigationRailItem(
                  selected = selected,
                  onClick = { navigateTo(dest.route) },
                  icon = {
                    Icon(
                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                        contentDescription = dest.label,
                    )
                  },
                  label = { Text(dest.label) },
                  modifier = Modifier.testTag(dest.testTag),
              )
            }
          }
        }

        NavHost(
            navController = navController,
            startDestination = Routes.ROUTE_HOME,
            modifier = Modifier.weight(1f).fillMaxSize(),
        ) {
          composable(Routes.ROUTE_HOME) {
            HomeScreen(
                state = homeState,
                historyStats = historyState,
                onUrlChange = viewModel::onUrlInputChanged,
                onPasteClick = {
                  val clipText = IntentHelpers.readClipboardText(context)
                  viewModel.onPasteUrl(clipText)
                },
                onClearClick = viewModel::onClearUrl,
                onPreviewClick = { viewModel.resolveCurrentUrl(autoTriggered = false) },
                onDownloadClick = viewModel::onDownloadOrResolveClicked,
                onSelectSharedUrl = viewModel::onSelectSharedUrl,
                onRemoveSharedUrl = viewModel::onRemoveSharedUrl,
                onOpenFile = { uri, mime ->
                  if (!IntentHelpers.openMediaFile(context, uri, mime)) {
                    showMessage("No compatible app found to open this file.")
                  }
                },
                onShareFile = { uri, mime ->
                  if (!IntentHelpers.shareMediaFile(
                          context,
                          uri,
                          mime,
                          context.getString(R.string.share_file_chooser),
                      )
                  ) {
                    showMessage("Unable to share this file.")
                  }
                },
                onOpenPinterest = { url ->
                  if (!IntentHelpers.openExternalHttpsUrl(context, url)) {
                    showMessage("Could not open this link in a browser or Pinterest.")
                  }
                },
                onCopyLink = { url ->
                  IntentHelpers.copyToClipboard(context, "Pinterest link", url)
                  showMessage("Link copied to clipboard.")
                },
                onNavigateToHistory = { navigateTo(Routes.ROUTE_HISTORY) },
            )
          }

          composable(Routes.ROUTE_HISTORY) {
            HistoryScreen(
                state = historyState,
                onFilterSelected = viewModel::onHistoryFilterSelected,
                onOpenFile = { record ->
                  if (!IntentHelpers.openMediaFile(context, record.contentUri, record.mimeType)) {
                    showMessage("File could not be opened. It may have been moved or deleted.")
                  }
                },
                onShareFile = { record ->
                  if (!IntentHelpers.shareMediaFile(
                          context,
                          record.contentUri,
                          record.mimeType,
                          context.getString(R.string.share_file_chooser),
                      )
                  ) {
                    showMessage("Unable to share this file.")
                  }
                },
                onDeleteItem = { id ->
                  viewModel.onDeleteHistoryItem(id)
                  showMessage("Removed from history.")
                },
            )
          }

          composable(Routes.ROUTE_SETTINGS) {
            SettingsScreen(
                themeMode = themeMode,
                historyCount = historyState.totalCount,
                onThemeModeChanged = viewModel::onThemeModeChanged,
                onClearAllHistory = {
                  viewModel.onClearAllHistory()
                  showMessage("Download history cleared.")
                },
            )
          }
        }
      }
    }
  }
}
