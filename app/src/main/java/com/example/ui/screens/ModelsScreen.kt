package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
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

@Composable
fun ModelsScreen(
  uiState: PhononUiState,
  initialSubTab: Int = 0,
  onDownloadModel: (PhononModelSpec) -> Unit,
  onCancelModelDownload: (PhononModelSpec) -> Unit,
  onActivateModel: (PhononModelSpec) -> Unit,
  onDeleteModel: (PhononModelSpec) -> Unit,
  onSaveHfToken: (String) -> Unit,
  onRefreshVoices: () -> Unit,
  onSelectOrDownloadVoice: (PhononVoiceSpec) -> Unit,
  onDeleteVoice: (PhononVoiceSpec) -> Unit,
  modifier: Modifier = Modifier,
) {
  var selectedSubTab by rememberSaveable(initialSubTab) { mutableIntStateOf(initialSubTab) }
  var voiceSearch by rememberSaveable { mutableStateOf("") }
  var showTokenDialog by rememberSaveable { mutableStateOf(false) }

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
      // Storage summary + HF Token shortcut card
      item {
        StorageOverviewCard(
          storageUsedBytes = uiState.storageUsedBytes,
          freeSpaceBytes = uiState.freeSpaceBytes,
          installedModelsCount = uiState.downloadedModels.size,
          hasHfToken = uiState.settings.hfToken.isNotBlank(),
          onConfigureTokenClick = { showTokenDialog = true },
        )
      }

      // Segmented switch between Models & Catalog Voices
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
        items(PhononCatalog.models, key = { it.id }) { spec ->
          val state = uiState.modelStates[spec.id] ?: ModelDownloadState.NotDownloaded
          val isActive = uiState.settings.activeModelId == spec.id && state is ModelDownloadState.Downloaded
          ModelCard(
            spec = spec,
            downloadState = state,
            isActive = isActive,
            hasHfToken = uiState.settings.hfToken.isNotBlank(),
            onDownload = {
              if (spec.isGated && uiState.settings.hfToken.isBlank()) {
                showTokenDialog = true
              } else {
                onDownloadModel(spec)
              }
            },
            onCancel = { onCancelModelDownload(spec) },
            onActivate = { onActivateModel(spec) },
            onDelete = { onDeleteModel(spec) },
          )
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

  if (showTokenDialog) {
    HfTokenDialog(
      currentToken = uiState.settings.hfToken,
      onDismiss = { showTokenDialog = false },
      onSave = { token ->
        onSaveHfToken(token)
        showTokenDialog = false
      },
    )
  }
}

@Composable
private fun StorageOverviewCard(
  storageUsedBytes: Long,
  freeSpaceBytes: Long,
  installedModelsCount: Int,
  hasHfToken: Boolean,
  onConfigureTokenClick: () -> Unit,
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
              text = "On-Device Storage",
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
            text = "$installedModelsCount READY",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "31M is open. Add an HF token only for gated 40M models.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.weight(1f),
        )
        TextButton(
          onClick = onConfigureTokenClick,
          modifier = Modifier.testTag("configure_hf_token_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Key,
            contentDescription = stringResource(R.string.cd_hf_token),
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(if (hasHfToken) "HF Token Set" else "HF Token")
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
      // Badges row
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (spec.isPhoneRecommended && !spec.isGated) {
          BadgePill(
            text = "BEST FOR PHONE",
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
            text = if (hasHfToken) "GATED · READY" else "HF TOKEN",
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
              imageVector = Icons.Rounded.Download,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              if (spec.isGated && !hasHfToken) {
                "Set HF Token to Download"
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
  containerColor: androidx.compose.ui.graphics.Color,
  contentColor: androidx.compose.ui.graphics.Color,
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
private fun HfTokenDialog(
  currentToken: String,
  onDismiss: () -> Unit,
  onSave: (String) -> Unit,
) {
  var tokenInput by rememberSaveable { mutableStateOf(currentToken) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Hugging Face Read Token") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "Phonon 31M English is open and needs no token. For gated Phonon 40M multilingual models, accept the CC BY-NC 4.0 terms on Hugging Face and paste a read token here. Stored locally on your device.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = tokenInput,
          onValueChange = { tokenInput = it },
          label = { Text("hf_…") },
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
        onClick = { onSave(tokenInput) },
        modifier = Modifier.testTag("save_hf_token_button"),
      ) {
        Text("Save")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}
