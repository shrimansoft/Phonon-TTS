package com.example.ui

import android.app.Application
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.PhononCatalog
import com.example.data.PhononDownloadRepository
import com.example.data.PhononPreferences
import com.example.data.PhononSettings
import com.example.data.model.EngineStatus
import com.example.data.model.ModelDownloadState
import com.example.data.model.PhononModelSpec
import com.example.data.model.PhononVoiceSpec
import com.example.data.model.SavedClip
import com.example.data.model.SynthesisMetrics
import com.example.data.model.VoiceDownloadState
import com.example.engine.PhononRuntimeEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PhononUiState(
  val textInput: String = PhononCatalog.models.first().sampleText,
  val settings: PhononSettings = PhononSettings(),
  val modelStates: Map<String, ModelDownloadState> = emptyMap(),
  val voices: List<PhononVoiceSpec> = PhononCatalog.curatedCatalogVoices,
  val voiceStates: Map<String, VoiceDownloadState> = emptyMap(),
  val isRefreshingVoices: Boolean = false,
  val engineStatus: EngineStatus = EngineStatus.NoModel,
  val waveformBars: List<Float> = List(PhononRuntimeEngine.WAVEFORM_BAR_COUNT) { 0.08f },
  val metrics: SynthesisMetrics = SynthesisMetrics(),
  val savedClips: List<SavedClip> = emptyList(),
  val lastClip: SavedClip? = null,
  val playingClipId: String? = null,
  val clipProgress: Float = 0f,
  val storageUsedBytes: Long = 0L,
  val freeSpaceBytes: Long = 0L,
  val snackbarMessage: String? = null,
) {
  val activeModel: PhononModelSpec
    get() = PhononCatalog.modelById(settings.activeModelId) ?: PhononCatalog.models.first()

  val activeVoice: PhononVoiceSpec
    get() = voices.find { it.id == settings.activeVoiceId } ?: PhononCatalog.builtInDefaultVoice

  val downloadedModels: List<PhononModelSpec>
    get() = PhononCatalog.models.filter { modelStates[it.id] is ModelDownloadState.Downloaded }

  val downloadedVoices: List<PhononVoiceSpec>
    get() = voices.filter { voice ->
      voice.isBuiltInDefault || voiceStates[voice.id] is VoiceDownloadState.Downloaded
    }

  val hasAnyDownloadedModel: Boolean
    get() = downloadedModels.isNotEmpty()

  val isActiveModelDownloaded: Boolean
    get() = modelStates[activeModel.id] is ModelDownloadState.Downloaded
}

class PhononViewModel(application: Application) : AndroidViewModel(application) {

  private val preferences = PhononPreferences(application)
  private val repository = PhononDownloadRepository(application)
  private val downloadJobs = mutableMapOf<String, Job>()

  private val engine = PhononRuntimeEngine(
    context = application,
    repository = repository,
    onClipSaved = { clip ->
      viewModelScope.launch {
        preferences.addSavedClip(clip)
        refreshStorageStats()
      }
    },
  )

  private val _uiState = MutableStateFlow(
    PhononUiState(
      modelStates = repository.getInitialModelStates(),
      voiceStates = PhononCatalog.curatedCatalogVoices.associate { it.id to repository.getVoiceState(it) },
      storageUsedBytes = repository.totalStorageUsedBytes(),
      freeSpaceBytes = repository.availableDeviceBytes(),
    ),
  )
  val uiState: StateFlow<PhononUiState> = _uiState.asStateFlow()

  init {
    observeFlows()
    autoLoadInstalledModel()
  }

  private fun observeFlows() {
    viewModelScope.launch {
      preferences.settingsFlow.collectLatest { settings ->
        _uiState.update { it.copy(settings = settings) }
      }
    }
    viewModelScope.launch {
      preferences.savedClipsFlow.collectLatest { clips ->
        val existingClips = clips.filter { repository.clipFile(it.fileName).exists() }
        _uiState.update { state ->
          state.copy(
            savedClips = existingClips,
            lastClip = state.lastClip ?: existingClips.firstOrNull(),
          )
        }
      }
    }
    viewModelScope.launch {
      engine.engineStatus.collectLatest { status ->
        _uiState.update { it.copy(engineStatus = status) }
      }
    }
    viewModelScope.launch {
      engine.waveformBars.collectLatest { bars ->
        _uiState.update { it.copy(waveformBars = bars) }
      }
    }
    viewModelScope.launch {
      engine.metrics.collectLatest { metrics ->
        _uiState.update { it.copy(metrics = metrics) }
      }
    }
    viewModelScope.launch {
      engine.playingClipId.collectLatest { clipId ->
        _uiState.update { it.copy(playingClipId = clipId) }
      }
    }
    viewModelScope.launch {
      engine.clipProgress.collectLatest { progress ->
        _uiState.update { it.copy(clipProgress = progress) }
      }
    }
    viewModelScope.launch {
      engine.lastClip.collectLatest { clip ->
        if (clip != null) {
          _uiState.update { it.copy(lastClip = clip) }
        }
      }
    }
  }

  private fun autoLoadInstalledModel() {
    viewModelScope.launch {
      val settings = preferences.settingsFlow.first()
      val preferred = PhononCatalog.modelById(settings.activeModelId)
      val toLoad = when {
        preferred != null && repository.isModelDownloaded(preferred) -> preferred
        else -> PhononCatalog.models.firstOrNull { repository.isModelDownloaded(it) }
      }
      if (toLoad != null) {
        if (toLoad.id != settings.activeModelId) {
          preferences.setActiveModel(toLoad.id, toLoad.defaultLang)
        }
        val lang = if (toLoad.supportedLanguages.any { it.equals(settings.selectedLang, ignoreCase = true) }) {
          settings.selectedLang
        } else {
          toLoad.defaultLang
        }
        engine.loadModel(toLoad, lang)
      } else {
        engine.setNoModelState()
      }
    }
  }

  fun updateTextInput(text: String) {
    _uiState.update { it.copy(textInput = text) }
  }

  fun clearSnackbar() {
    _uiState.update { it.copy(snackbarMessage = null) }
  }

  fun showMessage(msg: String) {
    _uiState.update { it.copy(snackbarMessage = msg) }
  }

  fun toggleDarkTheme(currentlyDark: Boolean) {
    viewModelScope.launch {
      preferences.setDarkThemeOverride(!currentlyDark)
    }
  }

  fun updateTemperature(value: Float) {
    viewModelScope.launch {
      preferences.setTemperature(value)
    }
  }

  fun updatePlaybackSpeed(value: Float) {
    viewModelScope.launch {
      preferences.setPlaybackSpeed(value)
    }
  }

  fun saveHfToken(token: String) {
    viewModelScope.launch {
      preferences.setHfToken(token)
      showMessage(
        if (token.isBlank()) "Hugging Face token cleared."
        else "Hugging Face token saved on device.",
      )
    }
  }

  fun selectLanguage(langCode: String) {
    val normalized = langCode.lowercase()
    val state = _uiState.value
    if (state.settings.selectedLang == normalized) return
    viewModelScope.launch {
      preferences.setSelectedLang(normalized)
      val active = state.activeModel
      if (repository.isModelDownloaded(active)) {
        engine.loadModel(active, normalized)
      }
    }
  }

  fun selectVoice(voice: PhononVoiceSpec) {
    val voiceState = _uiState.value.voiceStates[voice.id]
    if (!voice.isBuiltInDefault && voiceState !is VoiceDownloadState.Downloaded) {
      downloadVoice(voice, autoSelect = true)
      return
    }
    viewModelScope.launch {
      preferences.setActiveVoice(voice.id)
    }
  }

  fun downloadModel(spec: PhononModelSpec) {
    if (downloadJobs[spec.id]?.isActive == true) return

    val job = viewModelScope.launch {
      _uiState.update { state ->
        state.copy(
          modelStates = state.modelStates + (
            spec.id to ModelDownloadState.Downloading(
              progress = 0.01f,
              downloadedBytes = 0L,
              totalBytes = spec.approxSizeMb.toLong() * 1024L * 1024L,
              currentFile = spec.requiredFiles.first(),
            )
          ),
        )
      }

      val result = repository.downloadModel(
        spec = spec,
        hfToken = _uiState.value.settings.hfToken,
        onProgress = { progress ->
          _uiState.update { state ->
            state.copy(modelStates = state.modelStates + (spec.id to progress))
          }
        },
      )

      result.fold(
        onSuccess = { totalBytes ->
          _uiState.update { state ->
            state.copy(
              modelStates = state.modelStates + (spec.id to ModelDownloadState.Downloaded(totalBytes)),
              snackbarMessage = "${spec.name} downloaded and ready on device.",
            )
          }
          refreshStorageStats()
          activateModel(spec)
        },
        onFailure = { error ->
          if (error is CancellationException) {
            _uiState.update { state ->
              state.copy(modelStates = state.modelStates + (spec.id to ModelDownloadState.NotDownloaded))
            }
          } else {
            val reason = error.message ?: "Download interrupted. Check your connection and retry."
            _uiState.update { state ->
              state.copy(
                modelStates = state.modelStates + (spec.id to ModelDownloadState.Failed(reason)),
                snackbarMessage = reason,
              )
            }
          }
        },
      )
    }
    downloadJobs[spec.id] = job
  }

  fun cancelModelDownload(spec: PhononModelSpec) {
    repository.cancelModelDownload(spec.id)
    downloadJobs.remove(spec.id)?.cancel()
    _uiState.update { state ->
      state.copy(modelStates = state.modelStates + (spec.id to ModelDownloadState.NotDownloaded))
    }
  }

  fun activateModel(spec: PhononModelSpec) {
    if (!repository.isModelDownloaded(spec)) {
      downloadModel(spec)
      return
    }
    viewModelScope.launch {
      preferences.setActiveModel(spec.id, spec.defaultLang)
      engine.loadModel(spec, spec.defaultLang)
    }
  }

  fun deleteModel(spec: PhononModelSpec) {
    viewModelScope.launch {
      val wasActive = _uiState.value.settings.activeModelId == spec.id
      if (wasActive) {
        engine.stopPlaybackAndSynthesis()
      }
      repository.deleteModel(spec)
      _uiState.update { state ->
        state.copy(
          modelStates = state.modelStates + (spec.id to ModelDownloadState.NotDownloaded),
          snackbarMessage = "Removed ${spec.name} from device storage.",
        )
      }
      refreshStorageStats()

      if (wasActive) {
        val fallback = PhononCatalog.models.firstOrNull { repository.isModelDownloaded(it) }
        if (fallback != null) {
          activateModel(fallback)
        } else {
          engine.setNoModelState()
        }
      }
    }
  }

  fun refreshVoiceCatalog() {
    if (_uiState.value.isRefreshingVoices) return
    viewModelScope.launch {
      _uiState.update { it.copy(isRefreshingVoices = true) }
      val result = repository.fetchRemoteVoiceCatalog(_uiState.value.settings.hfToken)
      result.fold(
        onSuccess = { remoteVoices ->
          _uiState.update { state ->
            state.copy(
              isRefreshingVoices = false,
              voices = remoteVoices,
              voiceStates = remoteVoices.associate { v -> v.id to repository.getVoiceState(v) },
              snackbarMessage = "Synced ${remoteVoices.size} voices from gradium/phonon-voices.",
            )
          }
        },
        onFailure = { err ->
          _uiState.update { state ->
            state.copy(
              isRefreshingVoices = false,
              snackbarMessage = err.message ?: "Could not sync voice catalog right now.",
            )
          }
        },
      )
    }
  }

  fun downloadVoice(voice: PhononVoiceSpec, autoSelect: Boolean = false) {
    if (voice.isBuiltInDefault) return
    viewModelScope.launch {
      _uiState.update { state ->
        state.copy(voiceStates = state.voiceStates + (voice.id to VoiceDownloadState.Downloading))
      }
      val result = repository.downloadVoice(voice, _uiState.value.settings.hfToken)
      result.fold(
        onSuccess = { sizeBytes ->
          _uiState.update { state ->
            state.copy(
              voiceStates = state.voiceStates + (voice.id to VoiceDownloadState.Downloaded(sizeBytes)),
              snackbarMessage = "Voice ${voice.name} downloaded.",
            )
          }
          refreshStorageStats()
          if (autoSelect) {
            preferences.setActiveVoice(voice.id)
          }
        },
        onFailure = { err ->
          val msg = err.message ?: "Could not download voice ${voice.name}."
          _uiState.update { state ->
            state.copy(
              voiceStates = state.voiceStates + (voice.id to VoiceDownloadState.Failed(msg)),
              snackbarMessage = msg,
            )
          }
        },
      )
    }
  }

  fun deleteVoice(voice: PhononVoiceSpec) {
    if (voice.isBuiltInDefault) return
    viewModelScope.launch {
      repository.deleteVoice(voice.id)
      if (_uiState.value.settings.activeVoiceId == voice.id) {
        preferences.setActiveVoice(PhononCatalog.DEFAULT_VOICE_ID)
      }
      _uiState.update { state ->
        state.copy(
          voiceStates = state.voiceStates + (voice.id to VoiceDownloadState.NotDownloaded),
          snackbarMessage = "Removed voice ${voice.name}.",
        )
      }
      refreshStorageStats()
    }
  }

  fun speakCurrentText() {
    val state = _uiState.value
    val text = state.textInput.trim()
    if (text.isEmpty()) {
      showMessage("Enter some text to speak first.")
      return
    }
    if (!state.isActiveModelDownloaded) {
      showMessage("Download a Phonon model first to run on-device speech.")
      return
    }
    val voice = state.activeVoice
    val voiceIdToUse = if (voice.isBuiltInDefault || state.voiceStates[voice.id] is VoiceDownloadState.Downloaded) {
      voice.id
    } else {
      PhononCatalog.DEFAULT_VOICE_ID
    }
    engine.synthesize(
      text = text,
      voiceId = voiceIdToUse,
      voiceName = voice.name,
      temperature = state.settings.temperature,
      playbackSpeed = state.settings.playbackSpeed,
    )
  }

  fun stopAudio() {
    engine.stopPlaybackAndSynthesis()
  }

  fun replayLastClip() {
    val clip = _uiState.value.lastClip ?: return
    engine.playClip(clip, _uiState.value.settings.playbackSpeed)
  }

  fun playOrStopClip(clip: SavedClip) {
    engine.playClip(clip, _uiState.value.settings.playbackSpeed)
  }

  fun deleteClip(clip: SavedClip) {
    viewModelScope.launch {
      if (_uiState.value.playingClipId == clip.id) {
        engine.stopPlaybackAndSynthesis()
      }
      repository.clipFile(clip.fileName).delete()
      preferences.removeSavedClip(clip.id)
      _uiState.update { state ->
        state.copy(
          lastClip = if (state.lastClip?.id == clip.id) null else state.lastClip,
          snackbarMessage = "Deleted audio clip.",
        )
      }
      refreshStorageStats()
    }
  }

  fun buildShareIntent(clip: SavedClip): Intent? {
    val file = repository.clipFile(clip.fileName)
    if (!file.exists()) {
      showMessage("Audio file is no longer available.")
      return null
    }
    val uri = FileProvider.getUriForFile(
      getApplication(),
      "${BuildConfig.APPLICATION_ID}.fileprovider",
      file,
    )
    return Intent(Intent.ACTION_SEND).apply {
      type = "audio/wav"
      putExtra(Intent.EXTRA_STREAM, uri)
      putExtra(Intent.EXTRA_SUBJECT, "Phonon TTS — ${clip.voiceName}")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  }

  fun retryLoadActiveModel() {
    val state = _uiState.value
    val active = state.activeModel
    if (repository.isModelDownloaded(active)) {
      engine.loadModel(active, state.settings.selectedLang)
    }
  }

  private fun refreshStorageStats() {
    _uiState.update { state ->
      state.copy(
        storageUsedBytes = repository.totalStorageUsedBytes(),
        freeSpaceBytes = repository.availableDeviceBytes(),
      )
    }
  }

  override fun onCleared() {
    super.onCleared()
    downloadJobs.values.forEach { it.cancel() }
    engine.destroy()
  }
}
