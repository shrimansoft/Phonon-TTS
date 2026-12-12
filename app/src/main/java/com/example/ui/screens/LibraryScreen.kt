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
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.SavedClip
import com.example.ui.PhononUiState
import com.example.ui.components.formatBytes
import com.example.ui.components.formatClipTimestamp
import com.example.ui.components.formatDurationShort

@Composable
fun LibraryScreen(
  uiState: PhononUiState,
  onPlayOrStopClip: (SavedClip) -> Unit,
  onShareClip: (SavedClip) -> Unit,
  onLoadTextToSpeak: (String) -> Unit,
  onDeleteClip: (SavedClip) -> Unit,
  onGoToSpeak: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier.fillMaxSize(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    if (uiState.savedClips.isEmpty()) {
      EmptyClipsState(
        onGoToSpeak = onGoToSpeak,
        modifier = Modifier
          .widthIn(max = 520.dp)
          .fillMaxSize()
          .padding(32.dp),
      )
    } else {
      LazyColumn(
        modifier = Modifier
          .widthIn(max = 680.dp)
          .fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        items(uiState.savedClips, key = { it.id }) { clip ->
          val isPlaying = uiState.playingClipId == clip.id
          SavedClipCard(
            clip = clip,
            isPlaying = isPlaying,
            progress = if (isPlaying) uiState.clipProgress else 0f,
            onPlayOrStop = { onPlayOrStopClip(clip) },
            onShare = { onShareClip(clip) },
            onLoadText = { onLoadTextToSpeak(clip.text) },
            onDelete = { onDeleteClip(clip) },
          )
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
      }
    }
  }
}

@Composable
private fun SavedClipCard(
  clip: SavedClip,
  isPlaying: Boolean,
  progress: Float,
  onPlayOrStop: () -> Unit,
  onShare: () -> Unit,
  onLoadText: () -> Unit,
  onDelete: () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(
      width = if (isPlaying) 1.5.dp else 1.dp,
      color = if (isPlaying) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant,
    ),
    modifier = Modifier.testTag("saved_clip_card_${clip.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        FilledTonalIconButton(
          onClick = onPlayOrStop,
          modifier = Modifier
            .size(48.dp)
            .testTag("play_clip_${clip.id}"),
        ) {
          Icon(
            imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
            contentDescription = stringResource(
              if (isPlaying) R.string.cd_stop_clip else R.string.cd_play_clip,
            ),
            tint = if (isPlaying) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
          )
        }

        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = clip.text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${clip.modelName} · ${clip.voiceName.substringBefore(" (")} · ${formatDurationShort(clip.durationMs)} · ${formatBytes(clip.fileSizeBytes)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (isPlaying) {
        LinearProgressIndicator(
          progress = { progress },
          modifier = Modifier
            .fillMaxWidth()
            .height(5.dp),
          color = MaterialTheme.colorScheme.secondary,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "${clip.sampleRate / 1000} kHz WAV · ${formatClipTimestamp(clip.createdAtMs)}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = onLoadText,
            modifier = Modifier.testTag("edit_clip_text_${clip.id}"),
          ) {
            Icon(
              imageVector = Icons.Outlined.EditNote,
              contentDescription = stringResource(R.string.cd_copy_text),
              modifier = Modifier.size(20.dp),
            )
          }
          IconButton(
            onClick = onShare,
            modifier = Modifier.testTag("share_clip_${clip.id}"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Share,
              contentDescription = stringResource(R.string.cd_share_clip),
              modifier = Modifier.size(20.dp),
            )
          }
          IconButton(
            onClick = onDelete,
            modifier = Modifier.testTag("delete_clip_${clip.id}"),
          ) {
            Icon(
              imageVector = Icons.Outlined.DeleteOutline,
              contentDescription = stringResource(R.string.cd_delete_clip),
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun EmptyClipsState(
  onGoToSpeak: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier,
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
      modifier = Modifier.size(72.dp),
    ) {
      Icon(
        imageVector = Icons.Outlined.GraphicEq,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(18.dp),
      )
    }
    Spacer(modifier = Modifier.height(18.dp))
    Text(
      text = stringResource(R.string.empty_clips_title),
      style = MaterialTheme.typography.headlineSmall,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
      text = stringResource(R.string.empty_clips_body),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(22.dp))
    Button(
      onClick = onGoToSpeak,
      modifier = Modifier
        .height(48.dp)
        .testTag("empty_clips_go_speak"),
    ) {
      Text("Start Speaking")
    }
  }
}
