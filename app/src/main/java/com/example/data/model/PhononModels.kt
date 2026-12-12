package com.example.data.model

data class PhononModelSpec(
  val id: String,
  val name: String,
  val shortName: String,
  val repoId: String,
  val defaultLang: String,
  val supportedLanguages: List<String>,
  val paramLabel: String,
  val quantLabel: String,
  val approxSizeMb: Int,
  val license: String,
  val isGated: Boolean,
  val isPhoneRecommended: Boolean,
  val tagline: String,
  val sampleText: String,
  val weightFileName: String = "model.q8.gguf",
) {
  val requiredFiles: List<String>
    get() = listOf(
      "config.json",
      "tokenizer.json",
      "default-voice.safetensors",
      weightFileName,
    )
}

data class PhononVoiceSpec(
  val id: String,
  val name: String,
  val remotePath: String,
  val language: String,
  val locale: String,
  val gender: String,
  val description: String,
  val isBuiltInDefault: Boolean = false,
  val approxSizeKb: Int = 256,
)

sealed interface ModelDownloadState {
  data object NotDownloaded : ModelDownloadState
  data class Downloading(
    val progress: Float,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val currentFile: String,
  ) : ModelDownloadState
  data class Downloaded(val sizeBytes: Long) : ModelDownloadState
  data class Failed(val reason: String) : ModelDownloadState
}

sealed interface VoiceDownloadState {
  data object BuiltIn : VoiceDownloadState
  data object NotDownloaded : VoiceDownloadState
  data object Downloading : VoiceDownloadState
  data class Downloaded(val sizeBytes: Long) : VoiceDownloadState
  data class Failed(val reason: String) : VoiceDownloadState
}

data class SavedClip(
  val id: String,
  val text: String,
  val modelId: String,
  val modelName: String,
  val voiceName: String,
  val fileName: String,
  val durationMs: Long,
  val fileSizeBytes: Long,
  val sampleRate: Int,
  val createdAtMs: Long,
)

sealed interface EngineStatus {
  data object NoModel : EngineStatus
  data object Idle : EngineStatus
  data class LoadingRuntime(val detail: String) : EngineStatus
  data class LoadingModel(val modelName: String) : EngineStatus
  data class Ready(
    val modelId: String,
    val modelName: String,
    val sampleRate: Int,
  ) : EngineStatus
  data class Synthesizing(
    val modelName: String,
    val ttfaMs: Long?,
    val generatedAudioMs: Long,
    val rtf: Float?,
  ) : EngineStatus
  data class Error(val message: String) : EngineStatus
}

data class SynthesisMetrics(
  val ttfaMs: Long? = null,
  val totalSynthMs: Long? = null,
  val audioDurationMs: Long = 0L,
  val sampleRate: Int = 24000,
) {
  val realTimeFactor: Float?
    get() {
      val synth = totalSynthMs ?: return null
      if (synth <= 0L || audioDurationMs <= 0L) return null
      return audioDurationMs.toFloat() / synth.toFloat()
    }
}
