package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.SavedClip
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.phononDataStore by preferencesDataStore(name = "phonon_tts_prefs")

data class PhononSettings(
  val activeModelId: String = "phonon-31m-en",
  val activeVoiceId: String = PhononCatalog.DEFAULT_VOICE_ID,
  val selectedLang: String = "en",
  val temperature: Float = 0.30f,
  val playbackSpeed: Float = 1.0f,
  val accelerationMode: String = "auto", // "auto", "webgpu", "cpu"
  val cpuThreads: Int = 0, // 0 = auto optimal
  val warmupEnabled: Boolean = true,
  val hfToken: String = "",
  val darkThemeOverride: Boolean? = null,
)

class PhononPreferences(private val context: Context) {

  private object Keys {
    val ACTIVE_MODEL_ID = stringPreferencesKey("active_model_id")
    val ACTIVE_VOICE_ID = stringPreferencesKey("active_voice_id")
    val SELECTED_LANG = stringPreferencesKey("selected_lang")
    val TEMPERATURE = floatPreferencesKey("temperature")
    val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
    val ACCELERATION_MODE = stringPreferencesKey("acceleration_mode")
    val CPU_THREADS = intPreferencesKey("cpu_threads")
    val WARMUP_ENABLED = booleanPreferencesKey("warmup_enabled")
    val HF_TOKEN = stringPreferencesKey("hf_token")
    val DARK_THEME_OVERRIDE = stringPreferencesKey("dark_theme_override")
    val SAVED_CLIPS_JSON = stringPreferencesKey("saved_clips_json")
  }

  val settingsFlow: Flow<PhononSettings> = context.phononDataStore.data.map { prefs ->
    val darkStr = prefs[Keys.DARK_THEME_OVERRIDE]
    PhononSettings(
      activeModelId = prefs[Keys.ACTIVE_MODEL_ID] ?: "phonon-31m-en",
      activeVoiceId = prefs[Keys.ACTIVE_VOICE_ID] ?: PhononCatalog.DEFAULT_VOICE_ID,
      selectedLang = prefs[Keys.SELECTED_LANG] ?: "en",
      temperature = prefs[Keys.TEMPERATURE] ?: 0.30f,
      playbackSpeed = prefs[Keys.PLAYBACK_SPEED] ?: 1.0f,
      accelerationMode = prefs[Keys.ACCELERATION_MODE] ?: "auto",
      cpuThreads = prefs[Keys.CPU_THREADS] ?: 0,
      warmupEnabled = prefs[Keys.WARMUP_ENABLED] ?: true,
      hfToken = prefs[Keys.HF_TOKEN] ?: "",
      darkThemeOverride = when (darkStr) {
        "dark" -> true
        "light" -> false
        else -> null
      },
    )
  }

  val savedClipsFlow: Flow<List<SavedClip>> = context.phononDataStore.data.map { prefs ->
    decodeClips(prefs[Keys.SAVED_CLIPS_JSON] ?: "[]")
  }

  suspend fun setActiveModel(modelId: String, defaultLang: String) {
    context.phononDataStore.edit { prefs ->
      prefs[Keys.ACTIVE_MODEL_ID] = modelId
      prefs[Keys.SELECTED_LANG] = defaultLang
    }
  }

  suspend fun setActiveVoice(voiceId: String) {
    context.phononDataStore.edit { it[Keys.ACTIVE_VOICE_ID] = voiceId }
  }

  suspend fun setSelectedLang(lang: String) {
    context.phononDataStore.edit { it[Keys.SELECTED_LANG] = lang }
  }

  suspend fun setTemperature(temperature: Float) {
    context.phononDataStore.edit { it[Keys.TEMPERATURE] = temperature.coerceIn(0.05f, 1.0f) }
  }

  suspend fun setPlaybackSpeed(speed: Float) {
    context.phononDataStore.edit { it[Keys.PLAYBACK_SPEED] = speed.coerceIn(0.50f, 2.00f) }
  }

  suspend fun setAccelerationMode(mode: String) {
    val clean = when (mode) {
      "webgpu", "cpu" -> mode
      else -> "auto"
    }
    context.phononDataStore.edit { it[Keys.ACCELERATION_MODE] = clean }
  }

  suspend fun setCpuThreads(threads: Int) {
    context.phononDataStore.edit { it[Keys.CPU_THREADS] = threads.coerceIn(0, 6) }
  }

  suspend fun setWarmupEnabled(enabled: Boolean) {
    context.phononDataStore.edit { it[Keys.WARMUP_ENABLED] = enabled }
  }

  suspend fun setHfToken(token: String) {
    context.phononDataStore.edit { it[Keys.HF_TOKEN] = token.trim() }
  }

  suspend fun setDarkThemeOverride(isDark: Boolean?) {
    context.phononDataStore.edit { prefs ->
      if (isDark == null) {
        prefs.remove(Keys.DARK_THEME_OVERRIDE)
      } else {
        prefs[Keys.DARK_THEME_OVERRIDE] = if (isDark) "dark" else "light"
      }
    }
  }

  suspend fun addSavedClip(clip: SavedClip) {
    context.phononDataStore.edit { prefs ->
      val current = decodeClips(prefs[Keys.SAVED_CLIPS_JSON] ?: "[]").toMutableList()
      current.removeAll { it.id == clip.id }
      current.add(0, clip)
      prefs[Keys.SAVED_CLIPS_JSON] = encodeClips(current.take(60))
    }
  }

  suspend fun removeSavedClip(clipId: String) {
    context.phononDataStore.edit { prefs ->
      val current = decodeClips(prefs[Keys.SAVED_CLIPS_JSON] ?: "[]")
        .filterNot { it.id == clipId }
      prefs[Keys.SAVED_CLIPS_JSON] = encodeClips(current)
    }
  }

  private fun encodeClips(clips: List<SavedClip>): String {
    val array = JSONArray()
    clips.forEach { clip ->
      array.put(
        JSONObject().apply {
          put("id", clip.id)
          put("text", clip.text)
          put("modelId", clip.modelId)
          put("modelName", clip.modelName)
          put("voiceName", clip.voiceName)
          put("fileName", clip.fileName)
          put("durationMs", clip.durationMs)
          put("fileSizeBytes", clip.fileSizeBytes)
          put("sampleRate", clip.sampleRate)
          put("createdAtMs", clip.createdAtMs)
        },
      )
    }
    return array.toString()
  }

  private fun decodeClips(raw: String): List<SavedClip> {
    return runCatching {
      val array = JSONArray(raw)
      buildList {
        for (i in 0 until array.length()) {
          val obj = array.getJSONObject(i)
          add(
            SavedClip(
              id = obj.getString("id"),
              text = obj.getString("text"),
              modelId = obj.optString("modelId", "phonon-31m-en"),
              modelName = obj.optString("modelName", "Phonon 31M"),
              voiceName = obj.optString("voiceName", "Reuben"),
              fileName = obj.getString("fileName"),
              durationMs = obj.optLong("durationMs", 0L),
              fileSizeBytes = obj.optLong("fileSizeBytes", 0L),
              sampleRate = obj.optInt("sampleRate", 24000),
              createdAtMs = obj.optLong("createdAtMs", 0L),
            ),
          )
        }
      }
    }.getOrDefault(emptyList())
  }
}
