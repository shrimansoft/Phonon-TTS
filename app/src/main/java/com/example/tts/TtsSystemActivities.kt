package com.example.tts

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import com.example.PhononApplication
import com.example.data.PhononCatalog

class CheckVoiceDataActivity : Activity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val repo = (application as PhononApplication).repository

    val available = ArrayList<String>()
    val unavailable = ArrayList<String>()

    PhononCatalog.iso1ToIso3Locale.forEach { (iso1, iso3Locale) ->
      val hasDownloaded = PhononCatalog.models.any { spec ->
        spec.supportedLanguages.any { it.equals(iso1, ignoreCase = true) } &&
          repo.isModelDownloaded(spec)
      }
      if (hasDownloaded) {
        available.add(iso3Locale)
      } else {
        unavailable.add(iso3Locale)
      }
    }

    val result = Intent().apply {
      putStringArrayListExtra(TextToSpeech.Engine.EXTRA_AVAILABLE_VOICES, available)
      putStringArrayListExtra(TextToSpeech.Engine.EXTRA_UNAVAILABLE_VOICES, unavailable)
    }
    setResult(TextToSpeech.Engine.CHECK_VOICE_DATA_PASS, result)
    finish()
  }
}

class GetSampleTextActivity : Activity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val requestedLang = intent?.getStringExtra("language")
    val sample = PhononCatalog.sampleTextForLang(requestedLang ?: "en")
    val result = Intent().apply {
      putExtra(TextToSpeech.Engine.EXTRA_SAMPLE_TEXT, sample)
    }
    setResult(RESULT_OK, result)
    finish()
  }
}
