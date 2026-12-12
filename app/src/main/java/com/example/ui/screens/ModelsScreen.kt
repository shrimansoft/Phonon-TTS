package com.example.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SettingsVoice
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.PhononCatalog
import com.example.data.model.ModelDownloadState
import com.example.data.model.PhononModelSpec
import com.example.data.model.PhononVoiceSpec
import com.example.data.model.VoiceDownloadState
import com.example.ui.PhononUiState
import com.example.ui.components.formatBytes

private enum class ModelFilter(val label: String) {
  All("All (17)"),
  Open("Open 31M"),
  Multilingual("Multilingual"),
  Languages40M("40M Languages"),
  Installed("Installed"),
}

@Composable
fun ModelsScreen(
  uiState: PhononUiState,
  initialSubTab: Int = 0,
  onRequestDownloadModel: (PhononModelSpec) -> Unit,
  onCancelModelDownload: (PhononModelSpec) -> Unit,
  onActivateModel: (PhononModelSpec) -> Unit,
  onDeleteModel: (PhononModelSpec) -> Unit,
  onSaveHfToken: (String, PhononModelSpec?) -> Unit,
  onDismissGatedPrompt: () -> Unit,
  onOpenSystemTtsSettings: () -> Unit,
  onRefreshVoices: () -> Unit,
  onSelectOrDownloadVoice: (PhononVoiceSpec) -> Unit,
  onDeleteVoice: (PhononVoiceSpec) -> Unit,
  modifier: Modifier = Modifier,
) {
  var selectedSubTab by rememberSaveable(initialSubTab) { mutableIntStateOf(initialSubTab) }
  var modelFilter by rememberSaveable { mutableStateOf(ModelFilter.All) }
  var modelSearch by rememberSaveable { mutableStateOf("") }
  var voiceSearch by rememberSaveable { mutableStateOf("") }
  var showManualTokenDialog by rememberSaveable { mutableStateOf(false) }

  val filteredModels = remember(modelFilter, modelSearch, uiState.modelStates) {
    val q = modelSearch.trim().lowercase()
    PhononCatalog.models.filter { spec ->
      val matchesFilter = when (modelFilter) {
        ModelFilter.All -> true
        ModelFilter.Open -> !spec.isGated
        ModelFilter.Multilingual -> spec.supportedLanguages.size > 1
        ModelFilter.Languages40M -> spec.isGated && spec.supportedLanguages.size == 1
        ModelFilter.Installed -> uiState.modelStates[spec.id] is ModelDownloadState.Downloaded
      }
      val matchesQuery = q.isEmpty() ||
        spec.name.lowercase().contains(q) ||
        spec.repoId.lowercase().contains(q) ||
        spec.supportedLanguages.any { it.lowercase().contains(q) } ||
        spec.tagline.lowercase().contains(q)
      matchesFilter && matchesQuery
    }
  }

  val filteredVoices = remember(uiState.voices, voiceSearch) {
    val q = voiceSearch.trim().lowercase()
    if (q.isEmpty()) uiState.voices
    else uiState.voices.filter { v ->
      v.name.lowercase().contains(q) ||
        v.locale.lowercase().contains(q) ||
        v.language.lowercase().contains(q) ||
        v.description.lowercase().contains(q) ||
        v.gender.lowercase().contains(q)
    }
  }

  Column(
    modifier = modifier.fillMaxSize(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    LazyColumn(
      modifier = Modifier
        .widthIn(max = 680.dp)
        .fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Storage overview + System TTS engine shortcut + HF Key status
      item {
        StorageAndSystemTtsCard(
          storageUsedBytes = uiState.storageUsedBytes,
          freeSpaceBytes = uiState.freeSpaceBytes,
          installedModelsCount = uiState.downloadedModels.size,
          hasHfToken = uiState.settings.hfToken.isNotBlank(),
          onConfigureTokenClick = { showManualTokenDialog = true },
          onOpenSystemTtsClick = onOpenSystemTtsSettings,
        )
      }

      // Segmented switch between Models (17) & Catalog Voices
      item {
        SingleChoiceSegmentedButtonRow(
          modifier = Modifier.fillMaxWidth(),
        ) {
          SegmentedButton(
            selected = selectedSubTab == 0,
            onClick = { selectedSubTab = 0 },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            modifier = Modifier.testTag("subtab_models"),
          ) {
            Text("Models (${PhononCatalog.models.size})")
          }
          SegmentedButton(
            selected = selectedSubTab == 1,
            onClick = { selectedSubTab = 1 },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            modifier = Modifier.testTag("subtab_voices"),
          ) {
            Text("Voices (${uiState.voices.size})")
          }
        }
      }

      if (selectedSubTab == 0) {
        // Model search + filter chips for all 17 models
        item {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = modelSearch,
              onValueChange = { modelSearch = it },
              modifier = Modifier
                .fillMaxWidth()
                .testTag("model_search_input"),
              singleLine = true,
              placeholder = { Text("Search 15 languages (Japanese, Hindi, Arabic, French…)") },
              leadingIcon = {
                Icon(
                  imageVector = Icons.Outlined.Search,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
              },
              trailingIcon = {
                if (modelSearch.isNotEmpty()) {
                  IconButton(onClick = { modelSearch = "" }) {
                    Icon(
                      imageVector = Icons.Rounded.Close,
                      contentDescription = stringResource(R.string.action_clear),
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              },
              shape = MaterialTheme.shapes.medium,
            )

            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              ModelFilter.entries.forEach { filter ->
                val label = if (filter == ModelFilter.Installed) {
                  "Installed (${uiState.downloadedModels.size})"
                } else {
                  filter.label
                }
                FilterChip(
                  selected = modelFilter == filter,
                  onClick = { modelFilter = filter },
                  label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                  modifier = Modifier.testTag("model_filter_${filter.name.lowercase()}"),
                )
              }
            }
          }
        }

        if (filteredModels.isEmpty()) {
          item {
            Surface(
              shape = MaterialTheme.shapes.large,
              color = MaterialTheme.colorScheme.surface,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text = "No matching Phonon models",
                  style = MaterialTheme.typography.titleMedium,
                )
                Text(
                  text = "Try clearing your search or switching back to All (17).",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        } else {
          items(filteredModels, key = { it.id }) { spec ->
            val state = uiState.modelStates[spec.id] ?: ModelDownloadState.NotDownloaded
            val isActive = uiState.settings.activeModelId == spec.id && state is ModelDownloadState.Downloaded
            ModelCard(
              spec = spec,
              downloadState = state,
              isActive = isActive,
              hasHfToken = uiState.settings.hfToken.isNotBlank(),
              onDownload = { onRequestDownloadModel(spec) },
              onCancel = { onCancelModelDownload(spec) },
              onActivate = { onActivateModel(spec) },
              onDelete = { onDeleteModel(spec) },
            )
          }
        }
      } else {
        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = voiceSearch,
              onValueChange = { voiceSearch = it },
              modifier = Modifier
                .weight(1f)
                .testTag("voice_search_input"),
              singleLine = true,
              placeholder = { Text("Search voices, accent, gender…") },
              leadingIcon = {
                Icon(
                  imageVector = Icons.Outlined.Search,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
              },
              trailingIcon = {
                if (voiceSearch.isNotEmpty()) {
                  IconButton(onClick = { voiceSearch = "" }) {
                    Icon(
                      imageVector = Icons.Rounded.Close,
                      contentDescription = stringResource(R.string.action_clear),
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              },
              shape = MaterialTheme.shapes.medium,
            )

            FilledTonalButton(
              onClick = onRefreshVoices,
              enabled = !uiState.isRefreshingVoices,
              modifier = Modifier
                .height(54.dp)
                .testTag("sync_voices_button"),
            ) {
              if (uiState.isRefreshingVoices) {
                CircularProgressIndicator(
                  modifier = Modifier.size(18.dp),
                  strokeWidth = 2.dp,
                )
              } else {
                Icon(
                  imageVector = Icons.Outlined.Refresh,
                  contentDescription = stringResource(R.string.cd_refresh_voices),
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        }

        items(filteredVoices, key = { it.id }) { voice ->
          val voiceState = uiState.voiceStates[voice.id]
            ?: if (voice.isBuiltInDefault) VoiceDownloadState.BuiltIn else VoiceDownloadState.NotDownloaded
          val isSelected = uiState.activeVoice.id == voice.id
          VoiceCard(
            voice = voice,
            voiceState = voiceState,
            isSelected = isSelected,
            onSelectOrDownload = { onSelectOrDownloadVoice(voice) },
            onDelete = { onDeleteVoice(voice) },
          )
        }
      }

      item { Spacer(modifier = Modifier.height(16.dp)) }
    }
  }

  val gatedSpec = uiState.gatedModelPrompt
  if (gatedSpec != null) {
    GatedLicenseTokenDialog(
      spec = gatedSpec,
      currentToken = uiState.settings.hfToken,
      onDismiss = onDismissGatedPrompt,
      onSaveAndDownload = { token -> onSaveHfToken(token, gatedSpec) },
    )
  } else if (showManualTokenDialog) {
    GatedLicenseTokenDialog(
      spec = null,
      currentToken = uiState.settings.hfToken,
      onDismiss = { showManualTokenDialog = false },
      onSaveAndDownload = { token ->
        onSaveHfToken(token, null)
        showManualTokenDialog = false
      },
    )
  }
}

@Composable
private fun StorageAndSystemTtsCard(
  storageUsedBytes: Long,
  freeSpaceBytes: Long,
  installedModelsCount: Int,
  hasHfToken: Boolean,
  onConfigureTokenClick: () -> Unit,
  onOpenSystemTtsClick: () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.Storage,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
          )
          Column {
            Text(
              text = "On-Device Models & System TTS",
              style = MaterialTheme.typography.titleMedium,
            )
            Text(
              text = "${formatBytes(storageUsedBytes)} used · ${formatBytes(freeSpaceBytes)} free",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        Surface(
          shape = RoundedCornerShape(100.dp),
          color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
          Text(
            text = "$installedModelsCount INSTALLED",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FilledTonalButton(
          onClick = onOpenSystemTtsClick,
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
          modifier = Modifier
            .weight(1f)
            .height(44.dp)
            .testTag("open_system_tts_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.SettingsVoice,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text("System TTS Engine", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        OutlinedButton(
          onClick = onConfigureTokenClick,
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
          modifier = Modifier
            .height(44.dp)
            .testTag("configure_hf_token_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Key,
            contentDescription = stringResource(R.string.cd_hf_token),
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(if (hasHfToken) "HF Key Set" else "HF Key")
        }
      }
    }
  }
}

@Composable
private fun ModelCard(
  spec: PhononModelSpec,
  downloadState: ModelDownloadState,
  isActive: Boolean,
  hasHfToken: Boolean,
  onDownload: () -> Unit,
  onCancel: () -> Unit,
  onActivate: () -> Unit,
  onDelete: () -> Unit,
) {
  val borderColor = when {
    isActive -> MaterialTheme.colorScheme.secondary
    spec.isPhoneRecommended && !spec.isGated -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    else -> MaterialTheme.colorScheme.outlineVariant
  }

  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(if (isActive) 1.5.dp else 1.dp, borderColor),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (spec.isPhoneRecommended && !spec.isGated) {
          BadgePill(
            text = "FASTEST · OPEN",
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            leadingIcon = {
              Icon(
                imageVector = Icons.Outlined.PhoneAndroid,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
              )
            },
          )
        }
        BadgePill(
          text = "${spec.paramLabel} · ${spec.quantLabel}",
          containerColor = MaterialTheme.colorScheme.surfaceVariant,
          contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        BadgePill(
          text = "~${spec.approxSizeMb} MB",
          containerColor = MaterialTheme.colorScheme.surfaceVariant,
          contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (spec.isGated) {
          BadgePill(
            text = if (hasHfToken) "CC BY-NC · KEY SET" else "CC BY-NC · HF KEY",
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            leadingIcon = {
              Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                modifier = Modifier.size(11.dp),
              )
            },
          )
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = spec.name,
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = "${spec.repoId} · ${spec.license} · ${spec.supportedLanguages.joinToString("/")}",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = spec.tagline,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      when (downloadState) {
        is ModelDownloadState.Downloading -> {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LinearProgressIndicator(
              progress = { downloadState.progress },
              modifier = Modifier
                .fillMaxWidth()
                .height(8.dp),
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
                onClick = onCancel,
                modifier = Modifier.testTag("cancel_model_${spec.id}"),
              ) {
                Text(stringResource(R.string.action_cancel))
              }
            }
          }
        }

        is ModelDownloadState.Downloaded -> {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (isActive) {
              FilledTonalButton(
                onClick = onActivate,
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("active_model_${spec.id}"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.CheckCircle,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Active · ${formatBytes(downloadState.sizeBytes)}")
              }
            } else {
              Button(
                onClick = onActivate,
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("load_model_${spec.id}"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.GraphicEq,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Use Model (${formatBytes(downloadState.sizeBytes)})")
              }
            }
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(
              onClick = onDelete,
              modifier = Modifier
                .size(48.dp)
                .testTag("delete_model_${spec.id}"),
            ) {
              Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = stringResource(R.string.action_delete),
                tint = MaterialTheme.colorScheme.error,
              )
            }
          }
        }

        is ModelDownloadState.Failed -> {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = downloadState.reason,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.error,
            )
            OutlinedButton(
              onClick = onDownload,
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("retry_model_${spec.id}"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Download,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Retry Download (~${spec.approxSizeMb} MB)")
            }
          }
        }

        ModelDownloadState.NotDownloaded -> {
          Button(
            onClick = onDownload,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("download_model_${spec.id}"),
          ) {
            Icon(
              imageVector = if (spec.isGated && !hasHfToken) Icons.Outlined.Key else Icons.Rounded.Download,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              if (spec.isGated && !hasHfToken) {
                "Add HF Key & Download (~${spec.approxSizeMb} MB)"
              } else {
                "Download (~${spec.approxSizeMb} MB)"
              },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun VoiceCard(
  voice: PhononVoiceSpec,
  voiceState: VoiceDownloadState,
  isSelected: Boolean,
  onSelectOrDownload: () -> Unit,
  onDelete: () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(
      width = if (isSelected) 1.5.dp else 1.dp,
      color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
    ),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.size(42.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.RecordVoiceOver,
          contentDescription = null,
          tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(10.dp),
        )
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = voice.name,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${voice.locale} · ${voice.gender}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Text(
          text = voice.description,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }

      when (voiceState) {
        VoiceDownloadState.Downloading -> {
          CircularProgressIndicator(
            modifier = Modifier.size(24.dp),
            strokeWidth = 2.5.dp,
          )
        }

        VoiceDownloadState.BuiltIn, is VoiceDownloadState.Downloaded -> {
          Row(verticalAlignment = Alignment.CenterVertically) {
            if (isSelected) {
              FilledTonalButton(
                onClick = onSelectOrDownload,
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier
                  .height(40.dp)
                  .testTag("voice_selected_${voice.id}"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Check,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Active")
              }
            } else {
              OutlinedButton(
                onClick = onSelectOrDownload,
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier
                  .height(40.dp)
                  .testTag("voice_use_${voice.id}"),
              ) {
                Text("Use")
              }
            }
            if (!voice.isBuiltInDefault) {
              IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("voice_delete_${voice.id}"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.DeleteOutline,
                  contentDescription = stringResource(R.string.action_delete),
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
          }
        }

        VoiceDownloadState.NotDownloaded, is VoiceDownloadState.Failed -> {
          FilledTonalButton(
            onClick = onSelectOrDownload,
            contentPadding = PaddingValues(horizontal = 12.dp),
            modifier = Modifier
              .height(40.dp)
              .testTag("voice_download_${voice.id}"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Download,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text("~${voice.approxSizeKb} KB")
          }
        }
      }
    }
  }
}

@Composable
private fun BadgePill(
  text: String,
  containerColor: Color,
  contentColor: Color,
  leadingIcon: (@Composable () -> Unit)? = null,
) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = containerColor,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      if (leadingIcon != null) {
        leadingIcon()
      }
      Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = contentColor,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun GatedLicenseTokenDialog(
  spec: PhononModelSpec?,
  currentToken: String,
  onDismiss: () -> Unit,
  onSaveAndDownload: (String) -> Unit,
) {
  var tokenInput by rememberSaveable(spec?.id) { mutableStateOf(currentToken) }
  val context = LocalContext.current

  val openUrl: (String) -> Unit = { url ->
    runCatching {
      context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = if (spec != null) "Unlock ${spec.name}" else "Hugging Face Key (CC BY-NC 4.0)",
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = if (spec != null) {
            "${spec.repoId} is licensed under CC BY-NC 4.0 (non-commercial) and gated on Hugging Face. Accept the license on Hugging Face, then paste your free Read token below."
          } else {
            "Phonon 31M English is open (Apache 2.0) and needs no key. All Phonon 40M models use the CC BY-NC 4.0 license and require a free Hugging Face Read token after accepting their terms."
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (spec != null) {
          OutlinedButton(
            onClick = { openUrl(PhononCatalog.huggingFaceUrl(spec.repoId)) },
            modifier = Modifier
              .fillMaxWidth()
              .testTag("open_hf_license_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("1. Accept CC BY-NC 4.0 on Hugging Face")
          }
        }

        OutlinedButton(
          onClick = { openUrl(PhononCatalog.HF_TOKENS_URL) },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("open_hf_tokens_page_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Key,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(if (spec != null) "2. Create / Copy Read Token" else "Open Hugging Face Tokens")
        }

        OutlinedTextField(
          value = tokenInput,
          onValueChange = { tokenInput = it },
          label = { Text("Hugging Face Read Key (hf_…)") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("hf_token_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onSaveAndDownload(tokenInput) },
        enabled = spec == null || tokenInput.isNotBlank(),
        modifier = Modifier.testTag("save_hf_token_button"),
      ) {
        Text(if (spec != null) "Save Key & Download" else "Save Key")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}
