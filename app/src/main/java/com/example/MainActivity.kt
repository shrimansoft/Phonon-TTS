package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.PhononViewModel
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.ModelsScreen
import com.example.ui.screens.SpeakScreen
import com.example.ui.theme.PhononTheme

private enum class AppDestination(
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val tag: String,
) {
  Speak(R.string.nav_speak, Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq, "nav_speak"),
  Models(R.string.nav_models, Icons.Filled.DownloadForOffline, Icons.Outlined.DownloadForOffline, "nav_models"),
  Library(R.string.nav_library, Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic, "nav_library"),
}

class MainActivity : ComponentActivity() {

  private val viewModel: PhononViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      val uiState by viewModel.uiState.collectAsStateWithLifecycle()
      val systemDark = isSystemInDarkTheme()
      val isDarkTheme = uiState.settings.darkThemeOverride ?: systemDark

      PhononTheme(darkTheme = isDarkTheme) {
        PhononStudioApp(
          viewModel = viewModel,
          isDarkTheme = isDarkTheme,
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhononStudioApp(
  viewModel: PhononViewModel,
  isDarkTheme: Boolean,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }

  var currentDestination by rememberSaveable { mutableStateOf(AppDestination.Speak) }
  var modelsInitialSubTab by rememberSaveable { mutableIntStateOf(0) }

  BackHandler(enabled = currentDestination != AppDestination.Speak) {
    currentDestination = AppDestination.Speak
  }

  LaunchedEffect(uiState.snackbarMessage) {
    val msg = uiState.snackbarMessage
    if (msg != null) {
      snackbarHostState.showSnackbar(msg)
      viewModel.clearSnackbar()
    }
  }

  val shareClip: (com.example.data.model.SavedClip) -> Unit = { clip ->
    viewModel.buildShareIntent(clip)?.let { shareIntent ->
      context.startActivity(Intent.createChooser(shareIntent, "Share Phonon WAV Audio"))
    }
  }

  val openSystemTtsSettings: () -> Unit = {
    runCatching {
      context.startActivity(Intent("com.android.settings.TTS_SETTINGS"))
    }.onFailure {
      viewModel.showMessage("Open Android Settings → System → Text-to-speech output to select Phonon TTS.")
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 600.dp

    Scaffold(
      modifier = Modifier.fillMaxSize(),
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      topBar = {
        TopAppBar(
          title = {
            Column {
              Text(
                text = when (currentDestination) {
                  AppDestination.Speak -> stringResource(R.string.speak_headline)
                  AppDestination.Models -> stringResource(R.string.models_title)
                  AppDestination.Library -> stringResource(R.string.library_title)
                },
                style = MaterialTheme.typography.headlineSmall,
              )
              Text(
                text = when (currentDestination) {
                  AppDestination.Speak -> "xn-ptts · ${uiState.activeModel.shortName} · ${uiState.runtimeBackend}"
                  AppDestination.Models -> stringResource(R.string.models_subtitle)
                  AppDestination.Library -> stringResource(R.string.library_subtitle)
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          },
          actions = {
            IconButton(
              onClick = { viewModel.toggleDarkTheme(isDarkTheme) },
              modifier = Modifier
                .size(48.dp)
                .testTag("toggle_theme_button"),
            ) {
              Icon(
                imageVector = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                contentDescription = stringResource(R.string.cd_toggle_theme),
              )
            }
          },
          colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
          ),
        )
      },
      bottomBar = {
        if (!useRail) {
          NavigationBar(
            windowInsets = WindowInsets.navigationBars,
            containerColor = MaterialTheme.colorScheme.surface,
          ) {
            AppDestination.entries.forEach { dest ->
              val selected = currentDestination == dest
              NavigationBarItem(
                selected = selected,
                onClick = {
                  if (dest == AppDestination.Models) modelsInitialSubTab = 0
                  currentDestination = dest
                },
                icon = {
                  Icon(
                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    contentDescription = stringResource(dest.labelRes),
                  )
                },
                label = {
                  val suffix = if (dest == AppDestination.Library && uiState.savedClips.isNotEmpty()) {
                    " (${uiState.savedClips.size})"
                  } else {
                    ""
                  }
                  Text(stringResource(dest.labelRes) + suffix)
                },
                modifier = Modifier.testTag(dest.tag),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      ) {
        if (useRail) {
          NavigationRail(
            modifier = Modifier.fillMaxHeight(),
            containerColor = MaterialTheme.colorScheme.surface,
          ) {
            Column(
              verticalArrangement = Arrangement.spacedBy(8.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              modifier = Modifier.padding(top = 12.dp),
            ) {
              AppDestination.entries.forEach { dest ->
                val selected = currentDestination == dest
                NavigationRailItem(
                  selected = selected,
                  onClick = {
                    if (dest == AppDestination.Models) modelsInitialSubTab = 0
                    currentDestination = dest
                  },
                  icon = {
                    Icon(
                      imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                      contentDescription = stringResource(dest.labelRes),
                    )
                  },
                  label = { Text(stringResource(dest.labelRes)) },
                  modifier = Modifier.testTag(dest.tag),
                )
              }
            }
          }
        }

        Box(modifier = Modifier.weight(1f)) {
          when (currentDestination) {
            AppDestination.Speak -> SpeakScreen(
              uiState = uiState,
              onTextChange = viewModel::updateTextInput,
              onSpeakClick = viewModel::speakCurrentText,
              onStopClick = viewModel::stopAudio,
              onReplayLastClick = viewModel::replayLastClip,
              onShareClipClick = shareClip,
              onDownloadRecommendedClick = viewModel::requestDownloadModel,
              onCancelDownloadClick = viewModel::cancelModelDownload,
              onSelectVoice = viewModel::selectVoice,
              onSelectLanguage = viewModel::selectLanguage,
              onTemperatureChange = viewModel::updateTemperature,
              onSpeedChange = viewModel::updatePlaybackSpeed,
              onAccelerationModeChange = viewModel::updateAccelerationMode,
              onWarmupChange = viewModel::updateWarmupEnabled,
              onRetryLoadModel = viewModel::retryLoadActiveModel,
              onOpenModelsTab = {
                modelsInitialSubTab = 0
                currentDestination = AppDestination.Models
              },
              onOpenVoicesTab = {
                modelsInitialSubTab = 1
                currentDestination = AppDestination.Models
              },
            )

            AppDestination.Models -> ModelsScreen(
              uiState = uiState,
              initialSubTab = modelsInitialSubTab,
              onRequestDownloadModel = viewModel::requestDownloadModel,
              onCancelModelDownload = viewModel::cancelModelDownload,
              onActivateModel = viewModel::activateModel,
              onDeleteModel = viewModel::deleteModel,
              onSaveHfToken = viewModel::saveHfToken,
              onDismissGatedPrompt = viewModel::dismissGatedModelPrompt,
              onOpenSystemTtsSettings = openSystemTtsSettings,
              onRefreshVoices = viewModel::refreshVoiceCatalog,
              onSelectOrDownloadVoice = viewModel::selectVoice,
              onDeleteVoice = viewModel::deleteVoice,
            )

            AppDestination.Library -> LibraryScreen(
              uiState = uiState,
              onPlayOrStopClip = viewModel::playOrStopClip,
              onShareClip = shareClip,
              onLoadTextToSpeak = { text ->
                viewModel.updateTextInput(text)
                currentDestination = AppDestination.Speak
              },
              onDeleteClip = viewModel::deleteClip,
              onGoToSpeak = { currentDestination = AppDestination.Speak },
            )
          }
        }
      }
    }
  }
}
