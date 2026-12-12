package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.PhononCatalog
import com.example.data.model.EngineStatus
import com.example.data.model.ModelDownloadState
import com.example.data.model.PhononModelSpec
import com.example.data.model.PhononVoiceSpec
import com.example.data.model.SavedClip
import com.example.ui.PhononUiState
import com.example.ui.components.AcousticWaveformDeck
import com.example.ui.components.formatBytes
import java.util.Locale

@Composable
fun SpeakScreen(
  uiState: PhononUiState,
  onTextChange: (String) -> Unit,
  onSpeakClick: () -> Unit,
  onStopClick: () -> Unit,
  onReplayLastClick: () -> Unit,
  onShareClipClick: (SavedClip) -> Unit,
  onDownloadRecommendedClick: (PhononModelSpec) -> Unit,
  onCancelDownloadClick: (PhononModelSpec) -> Unit,
  onSelectVoice: (PhononVoiceSpec) -> Unit,
  onSelectLanguage: (String) -> Unit,
  onTemperatureChange: (Float) -> Unit,
  onSpeedChange: (Float) -> Unit,
  onAccelerationModeChange: (String) -> Unit,
  onWarmupChange: (Boolean) -> Unit,
  onRetryLoadModel: () -> Unit,
  onOpenModelsTab: () -> Unit,
  onOpenVoicesTab: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var showTuning by rememberSaveable { mutableStateOf(false) }
  val clipboard = LocalClipboardManager.current

  val activeModel = uiState.activeModel
  val recommendedModel = PhononCatalog.models.first()
  val recommendedState = uiState.modelStates[recommendedModel.id] ?: ModelDownloadState.NotDownloaded

  val isSynthesizing = uiState.engineStatus is EngineStatus.Synthesizing
  val isLoadingEngine = uiState.engineStatus is EngineStatus.LoadingModel ||
    uiState.engineStatus is EngineStatus.LoadingRuntime
  val isPlayingLast = uiState.playingClipId != null && uiState.playingClipId == uiState.lastClip?.id
  val isBusyAudio = isSynthesizing || isPlayingLast

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(
      modifier = Modifier.widthIn(max = 680.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // First-run quick model setup card when no model is downloaded yet
      if (!uiState.hasAnyDownloadedModel) {
        QuickModelOnboardingCard(
          recommendedModel = recommendedModel,
          downloadState = recommendedState,
          onDownloadClick = { onDownloadRecommendedClick(recommendedModel) },
          onCancelClick = { onCancelDownloadClick(recommendedModel) },
          onBrowseAllClick = onOpenModelsTab,
        )
      }

      // Live acoustic waveform & DSP metrics deck
      AcousticWaveformDeck(
        waveformBars = uiState.waveformBars,
        engineStatus = uiState.engineStatus,
        metrics = uiState.metrics,
        activeModelShortName = activeModel.shortName,
        activeVoiceName = uiState.activeVoice.name,
        runtimeBackend = uiState.runtimeBackend,
        isPlayingClip = uiState.playingClipId != null,
      )

      // Actionable error banner with retry if runtime/model failed
      if (uiState.engineStatus is EngineStatus.Error) {
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.errorContainer,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = uiState.engineStatus.message,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.weight(1f),
            )
            TextButton(
              onClick = onRetryLoadModel,
              modifier = Modifier.testTag("retry_engine_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text("Retry")
            }
          }
        }
      }

      // Language selector strip (visible when active model supports multiple languages)
      if (activeModel.supportedLanguages.size > 1) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "LANG",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          activeModel.supportedLanguages.forEach { lang ->
            val selected = uiState.settings.selectedLang.equals(lang, ignoreCase = true)
            FilterChip(
              selected = selected,
              onClick = { onSelectLanguage(lang) },
              label = { Text(lang, style = MaterialTheme.typography.labelMedium) },
              modifier = Modifier.testTag("lang_chip_${lang.lowercase()}"),
            )
          }
        }
      }

      // Voice quick selector strip
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.RecordVoiceOver,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
              tint = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = "VOICE",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          TextButton(
            onClick = onOpenModelsTab,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            modifier = Modifier.testTag("switch_model_link"),
          ) {
            Text(
              text = "Model: ${activeModel.shortName} (${uiState.downloadedModels.size}/${PhononCatalog.models.size})",
              style = MaterialTheme.typography.labelMedium,
            )
          }
        }

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          uiState.downloadedVoices.forEach { voice ->
            val selected = voice.id == uiState.activeVoice.id
            FilterChip(
              selected = selected,
              onClick = { onSelectVoice(voice) },
              label = {
                Text(
                  text = voice.name.substringBefore(" ("),
                  style = MaterialTheme.typography.labelLarge,
                )
              },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
              ),
              modifier = Modifier.testTag("voice_chip_${voice.id}"),
            )
          }
          SuggestionChip(
            onClick = onOpenVoicesTab,
            icon = {
              Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
            },
            label = { Text("More Voices") },
            modifier = Modifier.testTag("browse_voices_chip"),
          )
        }
      }

      // Script composer card
      Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Column(modifier = Modifier.padding(14.dp)) {
          OutlinedTextField(
            value = uiState.textInput,
            onValueChange = onTextChange,
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 136.dp)
              .testTag("tts_text_input"),
            placeholder = {
              Text(
                text = stringResource(R.string.text_input_placeholder),
                style = MaterialTheme.typography.bodyLarge,
              )
            },
            textStyle = MaterialTheme.typography.bodyLarge,
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
              unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
              focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
              unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
            shape = MaterialTheme.shapes.medium,
          )

          Spacer(modifier = Modifier.height(10.dp))

          // Utility toolbar row
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            val wordCount = uiState.textInput.trim()
              .takeIf { it.isNotEmpty() }
              ?.split(Regex("\\s+"))
              ?.size ?: 0
            Text(
              text = "$wordCount words · ${uiState.textInput.length} chars",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              IconButton(
                onClick = {
                  clipboard.getText()?.text?.let { pasted ->
                    if (pasted.isNotBlank()) onTextChange(pasted)
                  }
                },
                modifier = Modifier.testTag("paste_text_button"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.ContentPaste,
                  contentDescription = stringResource(R.string.action_paste),
                  modifier = Modifier.size(20.dp),
                )
              }
              if (uiState.textInput.isNotEmpty()) {
                IconButton(
                  onClick = { onTextChange("") },
                  modifier = Modifier.testTag("clear_text_button"),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Clear,
                    contentDescription = stringResource(R.string.action_clear),
                    modifier = Modifier.size(20.dp),
                  )
                }
              }
              FilledTonalIconButton(
                onClick = { showTuning = !showTuning },
                modifier = Modifier.testTag("toggle_tuning_button"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Tune,
                  contentDescription = stringResource(R.string.cd_toggle_tuning),
                  tint = if (showTuning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }

          // Sample quick phrases matching active language
          val samples = PhononCatalog.quickPromptsByLang[uiState.settings.selectedLang]
            ?: PhononCatalog.quickPromptsByLang["en"].orEmpty()
          Spacer(modifier = Modifier.height(8.dp))
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            samples.forEachIndexed { idx, (label, prompt) ->
              SuggestionChip(
                onClick = { onTextChange(prompt) },
                label = { Text(label, style = MaterialTheme.typography.bodySmall) },
                modifier = Modifier.testTag("sample_phrase_$idx"),
              )
            }
          }

          // Expandable acoustic & speed tuning drawer
          AnimatedVisibility(visible = showTuning) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              ) {
                Column(
                  modifier = Modifier.padding(14.dp),
                  verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  // 50%–200% playback speed slider
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Text(
                      text = "SPEAKING SPEED (50–200%)",
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                      text = "${(uiState.settings.playbackSpeed * 100).toInt()}% (${String.format(Locale.US, "%.2fx", uiState.settings.playbackSpeed)})",
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.primary,
                    )
                  }
                  Slider(
                    value = uiState.settings.playbackSpeed,
                    onValueChange = onSpeedChange,
                    valueRange = 0.50f..2.00f,
                    colors = SliderDefaults.colors(
                      thumbColor = MaterialTheme.colorScheme.primary,
                      activeTrackColor = MaterialTheme.colorScheme.primary,
                    ),
                    modifier = Modifier.testTag("speed_slider"),
                  )

                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Text(
                      text = "EXPRESSIVENESS (TEMP)",
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                      text = String.format(Locale.US, "%.2f", uiState.settings.temperature),
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.secondary,
                    )
                  }
                  Slider(
                    value = uiState.settings.temperature,
                    onValueChange = onTemperatureChange,
                    valueRange = 0.10f..0.90f,
                    colors = SliderDefaults.colors(
                      thumbColor = MaterialTheme.colorScheme.secondary,
                      activeTrackColor = MaterialTheme.colorScheme.secondary,
                    ),
                    modifier = Modifier.testTag("temperature_slider"),
                  )

                  // Phone acceleration backend selector
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Outlined.Bolt,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(16.dp),
                    )
                    Text(
                      text = "ACCELERATION BACKEND",
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }

                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    listOf(
                      "auto" to "Auto (Fastest)",
                      "webgpu" to "WebGPU",
                      "cpu" to "CPU SIMD",
                    ).forEach { (modeKey, modeLabel) ->
                      FilterChip(
                        selected = uiState.settings.accelerationMode == modeKey,
                        onClick = { onAccelerationModeChange(modeKey) },
                        label = { Text(modeLabel, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("accel_$modeKey"),
                      )
                    }
                  }

                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = "Pre-warm Engine on Load",
                        style = MaterialTheme.typography.titleSmall,
                      )
                      Text(
                        text = "Compiles shaders/SIMD ahead of time for faster first word",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    Switch(
                      checked = uiState.settings.warmupEnabled,
                      onCheckedChange = onWarmupChange,
                      modifier = Modifier.testTag("warmup_switch"),
                    )
                  }
                }
              }
            }
          }
        }
      }

      // Primary transport controls
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val canSpeak = uiState.isActiveModelDownloaded &&
          uiState.textInput.isNotBlank() &&
          !isLoadingEngine

        Button(
          onClick = {
            if (isBusyAudio) onStopClick()
            else if (!uiState.isActiveModelDownloaded) onOpenModelsTab()
            else onSpeakClick()
          },
          enabled = isBusyAudio || !isLoadingEngine,
          shape = RoundedCornerShape(18.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = if (isBusyAudio) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            contentColor = if (isBusyAudio) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
          ),
          modifier = Modifier
            .weight(1f)
            .height(56.dp)
            .testTag("speak_primary_button"),
        ) {
          when {
            isLoadingEngine -> {
              CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.5.dp,
                color = MaterialTheme.colorScheme.onPrimary,
              )
              Spacer(modifier = Modifier.width(10.dp))
              Text(
                text = "Loading Phonon…",
                style = MaterialTheme.typography.titleMedium,
              )
            }
            isBusyAudio -> {
              Icon(
                imageVector = Icons.Rounded.Stop,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = stringResource(R.string.action_stop),
                style = MaterialTheme.typography.titleMedium,
              )
            }
            !uiState.isActiveModelDownloaded -> {
              Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "Get Model to Speak",
                style = MaterialTheme.typography.titleMedium,
              )
            }
            else -> {
              Icon(
                imageVector = Icons.Rounded.VolumeUp,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = if (canSpeak) "Speak On-Device" else "Type Text to Speak",
                style = MaterialTheme.typography.titleMedium,
              )
            }
          }
        }

        val lastClip = uiState.lastClip
        if (lastClip != null) {
          FilledTonalIconButton(
            onClick = onReplayLastClick,
            modifier = Modifier
              .size(56.dp)
              .testTag("replay_last_button"),
          ) {
            Icon(
              imageVector = if (isPlayingLast) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
              contentDescription = stringResource(R.string.action_replay),
            )
          }

          FilledTonalIconButton(
            onClick = { onShareClipClick(lastClip) },
            modifier = Modifier
              .size(56.dp)
              .testTag("share_last_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Share,
              contentDescription = stringResource(R.string.action_share),
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}

@Composable
private fun QuickModelOnboardingCard(
  recommendedModel: PhononModelSpec,
  downloadState: ModelDownloadState,
  onDownloadClick: () -> Unit,
  onCancelClick: () -> Unit,
  onBrowseAllClick: () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.GraphicEq,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(20.dp),
        )
        Text(
          text = "FASTEST FOR PHONES · ${recommendedModel.approxSizeMb} MB · OPEN",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
        )
      }

      Text(
        text = "Download ${recommendedModel.name}",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )

      Text(
        text = "Quantized 8-bit Gradium Phonon checkpoint (Apache 2.0, no Hugging Face key needed). Works offline & as an Android system TTS engine.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      when (downloadState) {
        is ModelDownloadState.Downloading -> {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LinearProgressIndicator(
              progress = { downloadState.progress },
              modifier = Modifier
                .fillMaxWidth()
                .height(8.dp),
              color = MaterialTheme.colorScheme.primary,
              trackColor = MaterialTheme.colorScheme.surface,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "${downloadState.currentFile} · ${formatBytes(downloadState.downloadedBytes)} / ${formatBytes(downloadState.totalBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              TextButton(
                onClick = onCancelClick,
                modifier = Modifier.testTag("onboarding_cancel_download"),
              ) {
                Text(stringResource(R.string.action_cancel))
              }
            }
          }
        }

        else -> {
          if (downloadState is ModelDownloadState.Failed) {
            Text(
              text = downloadState.reason,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.error,
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Button(
              onClick = onDownloadClick,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("onboarding_download_31m"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Download,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Download 31M (${recommendedModel.approxSizeMb} MB)")
            }
            OutlinedButton(
              onClick = onBrowseAllClick,
              modifier = Modifier
                .height(48.dp)
                .testTag("onboarding_browse_models"),
            ) {
              Text("All 17")
            }
          }
        }
      }
    }
  }
}
