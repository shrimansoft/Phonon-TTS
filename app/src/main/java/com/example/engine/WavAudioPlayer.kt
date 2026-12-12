package com.example.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

object WavEncoder {
  fun writeWavFile(
    outputFile: File,
    pcm16Data: ByteArray,
    sampleRate: Int = 24000,
    channels: Int = 1,
    bitsPerSample: Int = 16,
  ) {
    val byteRate = sampleRate * channels * bitsPerSample / 8
    val blockAlign = channels * bitsPerSample / 8
    val dataSize = pcm16Data.size
    val chunkSize = 36 + dataSize

    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
      put("RIFF".toByteArray(Charsets.US_ASCII))
      putInt(chunkSize)
      put("WAVE".toByteArray(Charsets.US_ASCII))
      put("fmt ".toByteArray(Charsets.US_ASCII))
      putInt(16) // PCM subchunk size
      putShort(1) // PCM format
      putShort(channels.toShort())
      putInt(sampleRate)
      putInt(byteRate)
      putShort(blockAlign.toShort())
      putShort(bitsPerSample.toShort())
      put("data".toByteArray(Charsets.US_ASCII))
      putInt(dataSize)
    }

    outputFile.parentFile?.mkdirs()
    FileOutputStream(outputFile).use { fos ->
      fos.write(header.array())
      fos.write(pcm16Data)
      fos.flush()
    }
  }
}

class NativePcmAudioPlayer {

  @Volatile
  private var streamTrack: AudioTrack? = null

  @Volatile
  private var playbackTrack: AudioTrack? = null

  @Volatile
  private var stopClipPlaybackFlag = false

  private val pcmAccumulator = ByteArrayOutputStream()
  private var activeSampleRate: Int = 24000

  fun beginStream(sampleRate: Int, speed: Float) {
    stopAll()
    activeSampleRate = sampleRate
    pcmAccumulator.reset()

    val minBuf = AudioTrack.getMinBufferSize(
      sampleRate,
      AudioFormat.CHANNEL_OUT_MONO,
      AudioFormat.ENCODING_PCM_16BIT,
    ).coerceAtLeast(sampleRate / 2)

    val track = AudioTrack.Builder()
      .setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_MEDIA)
          .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
          .build(),
      )
      .setAudioFormat(
        AudioFormat.Builder()
          .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
          .setSampleRate(sampleRate)
          .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
          .build(),
      )
      .setBufferSizeInBytes(minBuf * 2)
      .setTransferMode(AudioTrack.MODE_STREAM)
      .build()

    runCatching {
      track.playbackParams = PlaybackParams().setSpeed(speed.coerceIn(0.65f, 1.6f))
    }
    track.play()
    streamTrack = track
  }

  fun writeStreamChunk(pcm16Bytes: ByteArray) {
    pcmAccumulator.write(pcm16Bytes)
    val track = streamTrack ?: return
    if (track.state == AudioTrack.STATE_INITIALIZED) {
      track.write(pcm16Bytes, 0, pcm16Bytes.size)
    }
  }

  fun finishStreamAndGetPcm(): ByteArray {
    val bytes = pcmAccumulator.toByteArray()
    val track = streamTrack
    if (track != null) {
      runCatching {
        if (track.state == AudioTrack.STATE_INITIALIZED) {
          track.stop()
        }
        track.release()
      }
      streamTrack = null
    }
    return bytes
  }

  fun playWavFileBlocking(
    wavFile: File,
    speed: Float,
    onProgress: (progress: Float, rms: Float) -> Unit,
  ) {
    stopAll()
    stopClipPlaybackFlag = false
    if (!wavFile.exists() || wavFile.length() <= 44L) return

    val allBytes = wavFile.readBytes()
    val header = ByteBuffer.wrap(allBytes, 0, 44).order(ByteOrder.LITTLE_ENDIAN)
    val sampleRate = header.getInt(24).takeIf { it in 8000..96000 } ?: 24000
    val pcmBytes = allBytes.copyOfRange(44, allBytes.size)
    if (pcmBytes.isEmpty()) return

    val minBuf = AudioTrack.getMinBufferSize(
      sampleRate,
      AudioFormat.CHANNEL_OUT_MONO,
      AudioFormat.ENCODING_PCM_16BIT,
    ).coerceAtLeast(4096)

    val track = AudioTrack.Builder()
      .setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_MEDIA)
          .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
          .build(),
      )
      .setAudioFormat(
        AudioFormat.Builder()
          .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
          .setSampleRate(sampleRate)
          .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
          .build(),
      )
      .setBufferSizeInBytes(minBuf * 2)
      .setTransferMode(AudioTrack.MODE_STREAM)
      .build()

    runCatching {
      track.playbackParams = PlaybackParams().setSpeed(speed.coerceIn(0.65f, 1.6f))
    }
    track.play()
    playbackTrack = track

    val chunkBytes = ((sampleRate * 2) * 0.06f).toInt().coerceAtLeast(1024) and 0x7FFFFFFE
    var offset = 0
    try {
      while (offset < pcmBytes.size && !stopClipPlaybackFlag) {
        val len = minOf(chunkBytes, pcmBytes.size - offset)
        val written = track.write(pcmBytes, offset, len)
        if (written <= 0) break
        val rms = computePcm16Rms(pcmBytes, offset, len)
        offset += len
        onProgress((offset.toFloat() / pcmBytes.size.toFloat()).coerceIn(0f, 1f), rms)
      }
      if (!stopClipPlaybackFlag) {
        onProgress(1f, 0f)
      }
    } finally {
      runCatching {
        if (track.state == AudioTrack.STATE_INITIALIZED) {
          track.stop()
        }
        track.release()
      }
      if (playbackTrack === track) {
        playbackTrack = null
      }
    }
  }

  fun stopAll() {
    stopClipPlaybackFlag = true
    streamTrack?.let { track ->
      runCatching {
        if (track.state == AudioTrack.STATE_INITIALIZED) {
          track.pause()
          track.flush()
          track.stop()
        }
        track.release()
      }
    }
    streamTrack = null

    playbackTrack?.let { track ->
      runCatching {
        if (track.state == AudioTrack.STATE_INITIALIZED) {
          track.pause()
          track.flush()
          track.stop()
        }
        track.release()
      }
    }
    playbackTrack = null
  }

  private fun computePcm16Rms(bytes: ByteArray, offset: Int, length: Int): Float {
    val samples = length / 2
    if (samples <= 0) return 0f
    var sumSq = 0.0
    var i = offset
    val end = offset + samples * 2
    while (i < end) {
      val lo = bytes[i].toInt() and 0xFF
      val hi = bytes[i + 1].toInt()
      val sample = ((hi shl 8) or lo).toFloat() / 32768f
      sumSq += (sample * sample).toDouble()
      i += 2
    }
    return sqrt(sumSq / samples).toFloat().coerceIn(0f, 1f)
  }
}
