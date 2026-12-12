package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.EngineStatus
import com.example.data.model.SynthesisMetrics
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun EngineStatusPill(
  status: EngineStatus,
  modifier: Modifier = Modifier,
) {
  val infinite = rememberInfiniteTransition(label = "status_pulse")
  val pulseAlpha by infinite.animateFloat(
    initialValue = 0.35f,
    targetValue = 1.0f,
    animationSpec = infiniteRepeatable(
      animation = tween(750),
      repeatMode = RepeatMode.Reverse,
    ),
    label = "pulse_alpha",
  )

  val (label, dotColor, isPulsing) = when (status) {
    is EngineStatus.NoModel -> Triple("MODEL NEEDED", MaterialTheme.colorScheme.tertiary, false)
    is EngineStatus.Idle -> Triple("IDLE", MaterialTheme.colorScheme.outline, false)
    is EngineStatus.LoadingRuntime -> Triple("BOOTING WASM", MaterialTheme.colorScheme.tertiary, true)
    is EngineStatus.LoadingModel -> Triple("LOADING WEIGHTS", MaterialTheme.colorScheme.tertiary, true)
    is EngineStatus.Ready -> Triple("ON-DEVICE READY", MaterialTheme.colorScheme.secondary, false)
    is EngineStatus.Synthesizing -> Triple("STREAMING LIVE", MaterialTheme.colorScheme.primary, true)
    is EngineStatus.Error -> Triple("ENGINE ERROR", MaterialTheme.colorScheme.error, false)
  }

  val animatedDot by animateColorAsState(targetValue = dotColor, label = "dot_color")

  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(100.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Box(
        modifier = Modifier
          .size(8.dp)
          .clip(CircleShape)
          .background(animatedDot.copy(alpha = if (isPulsing) pulseAlpha else 1f)),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
fun AcousticWaveformDeck(
  waveformBars: List<Float>,
  engineStatus: EngineStatus,
  metrics: SynthesisMetrics,
  activeModelShortName: String,
  activeVoiceName: String,
  runtimeBackend: String,
  isPlayingClip: Boolean,
  modifier: Modifier = Modifier,
) {
  val isLive = engineStatus is EngineStatus.Synthesizing || isPlayingClip
  val barPrimary = if (engineStatus is EngineStatus.Synthesizing) {
    MaterialTheme.colorScheme.primary
  } else if (isPlayingClip) {
    MaterialTheme.colorScheme.secondary
  } else {
    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f)
  }

  val barSecondary = MaterialTheme.colorScheme.secondary
  val gridLineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
  val bgTop = MaterialTheme.colorScheme.surface
  val bgBottom = MaterialTheme.colorScheme.surfaceContainerLow

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(
      width = if (isLive) 1.5.dp else 1.dp,
      color = if (isLive) barPrimary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
    ),
    tonalElevation = 1.dp,
  ) {
    Column(
      modifier = Modifier
        .background(Brush.verticalGradient(listOf(bgTop, bgBottom)))
        .padding(16.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        EngineStatusPill(status = engineStatus)
        Text(
          text = "$activeModelShortName · ${activeVoiceName.substringBefore(" (")}",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Live acoustic oscilloscope bar deck
      val animatedLevels = waveformBars.mapIndexed { idx, level ->
        val animated by animateFloatAsState(
          targetValue = level.coerceIn(0.06f, 1.0f),
          animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
          ),
          label = "bar_$idx",
        )
        animated
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(74.dp),
      ) {
        val midY = size.height / 2f
        // Studio acoustic reference grid lines
        drawLine(
          color = gridLineColor,
          start = Offset(0f, midY),
          end = Offset(size.width, midY),
          strokeWidth = 1.dp.toPx(),
        )
        drawLine(
          color = gridLineColor.copy(alpha = 0.35f),
          start = Offset(0f, size.height * 0.22f),
          end = Offset(size.width, size.height * 0.22f),
          strokeWidth = 0.75.dp.toPx(),
        )
        drawLine(
          color = gridLineColor.copy(alpha = 0.35f),
          start = Offset(0f, size.height * 0.78f),
          end = Offset(size.width, size.height * 0.78f),
          strokeWidth = 0.75.dp.toPx(),
        )

        val count = animatedLevels.size.coerceAtLeast(1)
        val slotWidth = size.width / count
        val barWidth = (slotWidth * 0.56f).coerceIn(2.dp.toPx(), 7.dp.toPx())
        val corner = CornerRadius(barWidth / 2f, barWidth / 2f)

        animatedLevels.forEachIndexed { index, amplitude ->
          val barHeight = (amplitude * (size.height * 0.88f)).coerceAtLeast(4.dp.toPx())
          val x = index * slotWidth + (slotWidth - barWidth) / 2f
          val y = midY - barHeight / 2f
          val color = when {
            !isLive -> barPrimary
            index >= count - 6 -> barPrimary
            amplitude > 0.72f -> barPrimary
            else -> lerpColor(barSecondary, barPrimary, index.toFloat() / count.toFloat())
          }
          drawRoundRect(
            color = color,
            topLeft = Offset(x, y),
            size = Size(barWidth, barHeight),
            cornerRadius = corner,
          )
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      // Precision mono DSP telemetry row
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        TelemetryChip(
          label = "ENGINE",
          value = runtimeBackend,
        )
        TelemetryChip(
          label = "TTFA",
          value = metrics.ttfaMs?.let { "${it}ms" } ?: "--",
        )
        TelemetryChip(
          label = "AUDIO",
          value = if (metrics.audioDurationMs > 0L) formatDurationShort(metrics.audioDurationMs) else "--",
        )
        TelemetryChip(
          label = "SPEED",
          value = metrics.realTimeFactor?.let { String.format(Locale.US, "%.1fx", it) } ?: "${metrics.sampleRate / 1000}kHz",
        )
      }
    }
  }
}

@Composable
private fun TelemetryChip(
  label: String,
  value: String,
) {
  Column(horizontalAlignment = Alignment.Start) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(2.dp))
    Text(
      text = value,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

private fun lerpColor(start: Color, end: Color, fraction: Float): Color {
  val t = fraction.coerceIn(0f, 1f)
  return Color(
    red = start.red + (end.red - start.red) * t,
    green = start.green + (end.green - start.green) * t,
    blue = start.blue + (end.blue - start.blue) * t,
    alpha = start.alpha + (end.alpha - start.alpha) * t,
  )
}

fun formatBytes(bytes: Long): String {
  if (bytes <= 0L) return "0 B"
  val kb = bytes / 1024.0
  val mb = kb / 1024.0
  val gb = mb / 1024.0
  return when {
    gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
    mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
    kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
    else -> "$bytes B"
  }
}

fun formatDurationShort(ms: Long): String {
  if (ms <= 0L) return "0.0s"
  val totalSeconds = ms / 1000.0
  return if (totalSeconds < 60.0) {
    String.format(Locale.US, "%.1fs", totalSeconds)
  } else {
    val mins = (ms / 60000L).toInt()
    val secs = ((ms % 60000L) / 1000L).toInt()
    String.format(Locale.US, "%d:%02d", mins, secs)
  }
}

fun formatClipTimestamp(epochMs: Long): String {
  if (epochMs <= 0L) return ""
  val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
  return fmt.format(Date(epochMs))
}
