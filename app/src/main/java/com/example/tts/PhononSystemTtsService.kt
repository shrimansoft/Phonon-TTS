package com.example.tts

import android.media.AudioFormat
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeechService
import com.example.PhononApplication
import com.example.data.PhononCatalog
import com.example.data.model.PhononModelSpec
import com.example.engine.SystemTtsStreamReceiver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class PhononSystemTtsService : TextToSpeechService() {

  private val app: PhononApplication
    get() = application as PhononApplication

  @Volatile
  private var currentLang: String = "en"

  override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?): Int {
    val norm = PhononCatalog.normalizeLangCode(lang)
    val repo = app.repository
    val matchingModels = modelsSupportingLanguage(norm)
    if (matchingModels.isEmpty()) return TextToSpeech.LANG_NOT_SUPPORTED
    return if (matchingModels.any { repo.isModelDownloaded(it) }) {
      TextToSpeech.LANG_AVAILABLE
    } else {
      TextToSpeech.LANG_MISSING_DATA
    }
  }

  override fun onGetLanguage(): Array<String> {
    val iso3 = PhononCatalog.iso1ToIso3Locale[currentLang]?.substringBefore('-') ?: "eng"
    val country = PhononCatalog.iso1ToIso3Locale[currentLang]?.substringAfter('-', "USA") ?: "USA"
    return arrayOf(iso3, country, "")
  }

  override fun onLoadLanguage(lang: String?, country: String?, variant: String?): Int {
    val norm = PhononCatalog.normalizeLangCode(lang)
    val avail = onIsLanguageAvailable(lang, country, variant)
    if (avail == TextToSpeech.LANG_AVAILABLE) {
      currentLang = norm
    }
    return avail
  }

  override fun onStop() {
    app.engine.stopPlaybackAndSynthesis()
  }

  override fun onSynthesizeText(request: SynthesisRequest?, callback: SynthesisCallback?) {
    if (request == null || callback == null) return
    val text = request.charSequenceText?.toString()?.trim().orEmpty()
    if (text.isEmpty()) {
      callback.start(24000, AudioFormat.ENCODING_PCM_16BIT, 1)
      callback.done()
      return
    }

    val requestedLang = PhononCatalog.normalizeLangCode(request.language)
    val repo = app.repository
    val settings = runBlocking { app.preferences.settingsFlow.first() }

    val modelSpec = resolveBestInstalledModel(requestedLang, settings.activeModelId)
    if (modelSpec == null) {
      callback.error()
      return
    }

    val voiceId = if (
      settings.activeVoiceId == PhononCatalog.DEFAULT_VOICE_ID ||
      repo.voiceFile(settings.activeVoiceId).exists()
    ) {
      settings.activeVoiceId
    } else {
      PhononCatalog.DEFAULT_VOICE_ID
    }

    val effectiveLang = if (modelSpec.supportedLanguages.any { it.equals(requestedLang, ignoreCase = true) }) {
      requestedLang
    } else {
      modelSpec.defaultLang
    }

    var started = false
    app.engine.synthesizeForSystemServiceBlocking(
      spec = modelSpec,
      languageCode = effectiveLang,
      text = text,
      voiceId = voiceId,
      temperature = settings.temperature,
      accelMode = settings.accelerationMode,
      cpuThreads = settings.cpuThreads,
      warmupEnabled = settings.warmupEnabled,
      receiver = object : SystemTtsStreamReceiver {
        override fun onAudioStart(sampleRate: Int) {
          started = true
          callback.start(sampleRate, AudioFormat.ENCODING_PCM_16BIT, 1)
        }

        override fun onPcmChunk(pcm16Bytes: ByteArray) {
          if (!started) {
            started = true
            callback.start(24000, AudioFormat.ENCODING_PCM_16BIT, 1)
          }
          val maxChunk = callback.maxBufferSize.coerceAtLeast(1024)
          var offset = 0
          while (offset < pcm16Bytes.size) {
            val len = minOf(maxChunk, pcm16Bytes.size - offset)
            val status = callback.audioAvailable(pcm16Bytes, offset, len)
            if (status != TextToSpeech.SUCCESS) break
            offset += len
          }
        }

        override fun onComplete() {
          if (!started) {
            callback.start(24000, AudioFormat.ENCODING_PCM_16BIT, 1)
          }
          callback.done()
        }

        override fun onError(message: String) {
          callback.error()
        }
      },
    )
  }

  private fun modelsSupportingLanguage(normLang: String): List<PhononModelSpec> {
    return PhononCatalog.models.filter { spec ->
      spec.supportedLanguages.any { it.equals(normLang, ignoreCase = true) }
    }
  }

  private fun resolveBestInstalledModel(requestedLang: String, preferredId: String): PhononModelSpec? {
    val repo = app.repository
    val matching = modelsSupportingLanguage(requestedLang).filter { repo.isModelDownloaded(it) }
    if (matching.isNotEmpty()) {
      // Prefer user's active model if it supports the requested language, else fastest/dedicated model
      matching.find { it.id == preferredId }?.let { return it }
      if (requestedLang == "en") {
        matching.find { it.id == "phonon-31m-en" }?.let { return it }
      }
      matching.find { it.supportedLanguages.size == 1 }?.let { return it }
      return matching.first()
    }
    // Fallback to active downloaded model or any downloaded model
    PhononCatalog.modelById(preferredId)?.takeIf { repo.isModelDownloaded(it) }?.let { return it }
    return PhononCatalog.models.firstOrNull { repo.isModelDownloaded(it) }
  }
}
